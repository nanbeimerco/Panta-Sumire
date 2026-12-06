package dev.mozkey.bridge;

import android.content.Context;
import android.util.Log;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;

/**
 * Runs Gboard's Japanese input on Mozkey.
 *
 * A patch calls {@link #bind()} at the start of Gboard's MozcJni loader. It extracts Mozkey's
 * native library and dictionary from the APK assets and registers Mozkey's JNI implementations on
 * MozcJni, so that Gboard's own engine is never initialized.
 */
public final class MozkeyBridge {
    private static final String TAG = "MozkeyBridge";
    private static final String MOZC_JNI = "com.google.android.apps.inputmethod.libs.mozc.session.MozcJni";
    private static volatile boolean bound;

    private MozkeyBridge() {}

    public static synchronized void bind() {
        if (bound) return;
        try {
            Context context = (Context) Class.forName("android.app.ActivityThread")
                .getMethod("currentApplication").invoke(null);
            if (context == null) {
                Log.e(TAG, "no application context yet");
                return;
            }
            File dir = new File(context.getNoBackupFilesDir(), "mozkey");
            if (!dir.isDirectory() && !dir.mkdirs()) throw new IllegalStateException("mkdir " + dir);
            File lib = extract(context, "mozkey/libmozkey.so", new File(dir, "libmozkey.so"));
            File data = extract(context, "mozkey/mozc.data", new File(dir, "mozc.data"));
            File profile = new File(context.getFilesDir(), "mozkey_profile");
            if (!profile.isDirectory()) profile.mkdirs();
            if (TRACE) traceDir = context.getExternalFilesDir(null);  // trace.log goes there (readable over adb)
            System.load(lib.getAbsolutePath());
            Class<?> target = Class.forName(MOZC_JNI, false, MozkeyBridge.class.getClassLoader());
            bound = nativeBind(target, data.getAbsolutePath(), profile.getAbsolutePath());
            Log.i(TAG, "bound Mozkey engine: " + bound);
            if (bound) {
                Settings.attach(context);
                prepareZenz(context, dir);
            }
        } catch (Throwable t) {
            Log.e(TAG, "could not bind Mozkey engine; Gboard's own engine stays in use", t);
        }
    }

    /**
     * Zenz (in-process llama.cpp) runs from files: the model is large, so it is unpacked off the
     * main thread; the engine reports zenz unavailable until then.
     */
    private static void prepareZenz(Context context, File dir) {
        new Thread(() -> {
            try {
                File lib = extract(context, "mozkey/libzenz.so", new File(dir, "libzenz.so"));
                File model = extract(context, "mozkey/zenz.gguf", new File(dir, "zenz.gguf"));
                nativeSetZenzRuntime(lib.getAbsolutePath(), model.getAbsolutePath(), 4);
                trace("zenz runtime ready");
            } catch (Throwable t) {
                trace("zenz runtime unavailable: " + t);
            }
        }, "mozkey-zenz-setup").start();
    }

    /** Settings for the engine: "config_field=value" lines (see {@link Settings}). */
    static void setSettings(String text) {
        if (bound) nativeSetSettings(text.getBytes(java.nio.charset.StandardCharsets.UTF_8));
    }

    /** Delay (ms) of a command the engine wants run later, or -1; reads once. */
    static int takeCallbackDelay() {
        return bound ? nativeTakeCallbackDelay() : -1;
    }

    /** The next cursor move Gboard reports runs the engine's delayed command. */
    static void requestCallback(boolean on) {
        if (bound) nativeRequestCallback(on);
    }

    private static native void nativeSetSettings(byte[] text);

    private static native void nativeSetZenzRuntime(String libPath, String modelPath, int threads);

    private static native int nativeTakeCallbackDelay();

    private static native void nativeRequestCallback(boolean on);

    /** Copies an asset to [out] unless it was already copied from this install of the APK. */
    private static File extract(Context context, String asset, File out) throws Exception {
        long installed = context.getPackageManager()
            .getPackageInfo(context.getPackageName(), 0).lastUpdateTime;
        File stamp = new File(out.getPath() + ".stamp");
        if (out.isFile() && stamp.isFile() && readStamp(stamp) == installed) return out;
        File tmp = new File(out.getPath() + ".tmp");
        try (InputStream in = context.getAssets().open(asset); OutputStream os = new FileOutputStream(tmp)) {
            byte[] buf = new byte[1 << 16];
            int n;
            while ((n = in.read(buf)) > 0) os.write(buf, 0, n);
        }
        out.delete();
        if (!tmp.renameTo(out)) throw new IllegalStateException("rename " + tmp);
        try (OutputStream os = new FileOutputStream(stamp)) {
            os.write(Long.toString(installed).getBytes("UTF-8"));
        }
        return out;
    }

    private static long readStamp(File stamp) {
        try (InputStream in = new java.io.FileInputStream(stamp)) {
            return Long.parseLong(new String(in.readAllBytes(), "UTF-8").trim());
        } catch (Exception e) {
            return -1;
        }
    }

    /** True once after Enter committed a sentence (the engine turned that Enter into SUBMIT). */
    static boolean takeEnterCommit() {
        if (!bound) return false;
        try {
            return nativeTakeEnterCommit();
        } catch (Throwable t) {
            return false;
        }
    }

    private static native boolean nativeTakeEnterCommit();

    /** Current sentence: per segment "value TAB reading TAB focused". */
    static String segments() {
        return bound ? utf8(nativeSegments()) : "";
    }

    /** Per segment "value TAB reading TAB gap TAB candidates(0x1f-separated)"; empty if not analyzable. */
    static String analyze() {
        return bound ? utf8(nativeAnalyze()) : "";
    }

    /** Picks [value] for segment [index] in Gboard's session; returns the new segments or "". */
    static String select(int index, String value) {
        return bound ? utf8(nativeSelect(index, value.getBytes(java.nio.charset.StandardCharsets.UTF_8))) : "";
    }

    private static String utf8(byte[] b) {
        return b == null ? "" : new String(b, java.nio.charset.StandardCharsets.UTF_8);
    }

    /** The next MOVE_CURSOR from Gboard focuses segment [index]. */
    static void requestFocus(int index) {
        if (bound) nativeRequestFocus(index);
    }

    private static native void nativeRequestFocus(int index);

    private static final boolean TRACE = false;
    private static File traceDir;

    /** A line in trace.log, beside the native bridge's (logcat drops lines on some devices). */
    static void trace(String line) {
        if (!TRACE) return;
        Log.i("MozkeyBridge", line);
        if (traceDir == null) return;
        try (FileOutputStream out = new FileOutputStream(new File(traceDir, "trace.log"), true)) {
            out.write((line + "\n").getBytes(java.nio.charset.StandardCharsets.UTF_8));
        } catch (java.io.IOException ignored) {
        }
    }

    /** Widen segment [index] by [amount] reading characters (narrow when negative), on the next poke. */
    static void requestResize(int index, int amount) {
        if (bound) nativeRequestResize(index, amount);
    }

    private static native void nativeRequestResize(int index, int amount);

    /** True while Shift-English (temporary ASCII) is active inside the sentence. */
    static boolean temporaryAscii() {
        return bound && nativeTemporaryAscii();
    }

    /** The next cursor move Gboard reports switches the engine back to hiragana. */
    static void requestHiragana(boolean on) {
        if (bound) nativeRequestHiragana(on);
    }

    /** The next cursor move Gboard reports fixes the sentence as it is (strip's check button). */
    static void requestSubmit(boolean on) {
        if (bound) nativeRequestSubmit(on);
    }

    /** Where Gboard's cursor is inside the sentence just rendered, or -1 for its end. */
    static int displayCursor() {
        return bound ? nativeDisplayCursor() : -1;
    }

    /** -1 / 1 when an arrow key fixed the sentence at its left / right edge; reads once. */
    static int takeEdgeMove() {
        return bound ? nativeTakeEdgeMove() : 0;
    }

    private static native int nativeTakeEdgeMove();

    private static native void nativeRequestSubmit(boolean on);

    private static native int nativeDisplayCursor();

    private static native boolean nativeTemporaryAscii();

    private static native void nativeRequestHiragana(boolean on);

    /** The user tapped at displayed [offset] in the open sentence. */
    static void tapCursor(int offset) {
        if (bound) nativeTapCursor(offset);
    }

    private static native void nativeTapCursor(int offset);

    private static native byte[] nativeSegments();

    private static native byte[] nativeAnalyze();

    private static native byte[] nativeSelect(int index, byte[] value);

    private static native boolean nativeBind(Class<?> target, String dataPath, String profileDir);
}
