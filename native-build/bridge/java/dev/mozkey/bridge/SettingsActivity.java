package dev.mozkey.bridge;

import android.animation.ValueAnimator;
import android.app.Activity;
import android.app.Dialog;
import android.content.Context;
import android.content.SharedPreferences;
import android.content.res.ColorStateList;
import android.content.res.Configuration;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.os.Bundle;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowInsets;
import android.view.WindowInsetsController;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import java.util.ArrayList;
import java.util.List;

/**
 * "Mozkey 設定", opened from the keyboard's settings list. Material 3 Expressive, built in code
 * (the bridge has no resources of its own): dynamic colour, a large title that hands over to the
 * top bar as the list scrolls, grouped rows whose shape morphs when pressed, M3 switches and
 * dialogs, and spring motion. Changes are saved at once and reach the keyboard right away.
 */
public final class SettingsActivity extends Activity {
    private Palette c;
    private LinearLayout list;
    private SharedPreferences prefs;
    private final List<Runnable> refreshers = new ArrayList<>();
    private final SharedPreferences.OnSharedPreferenceChangeListener onChange = (p, k) -> {
        for (Runnable r : refreshers) r.run();
    };

    @Override
    protected void onCreate(Bundle state) {
        setTheme(android.R.style.Theme_DeviceDefault_DayNight);
        requestWindowFeature(Window.FEATURE_NO_TITLE);
        super.onCreate(state);
        c = new Palette(this);
        prefs = Settings.prefs(this);
        Window w = getWindow();
        w.setDecorFitsSystemWindows(false);
        w.setStatusBarColor(Color.TRANSPARENT);
        w.setNavigationBarColor(Color.TRANSPARENT);
        w.setBackgroundDrawable(new ColorDrawable(c.background));
        setContentView(build());
        // Only after setContentView: the window has no decor view (and no controller) before.
        WindowInsetsController ic = w.getDecorView().getWindowInsetsController();
        if (ic != null) {
            int light = WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS
                | WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS;
            ic.setSystemBarsAppearance(c.dark ? 0 : light, light);
        }
        prefs.registerOnSharedPreferenceChangeListener(onChange);
    }

    @Override
    protected void onDestroy() {
        prefs.unregisterOnSharedPreferenceChangeListener(onChange);
        super.onDestroy();
    }

    private int dp(float v) {
        return Math.round(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, getResources().getDisplayMetrics()));
    }

    // ---- screen ----

    private View build() {
        FrameLayout root = new FrameLayout(this);
        ScrollView scroll = new ScrollView(this);
        scroll.setClipToPadding(false);
        scroll.setOverScrollMode(View.OVER_SCROLL_IF_CONTENT_SCROLLS);
        list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        scroll.addView(list);
        root.addView(scroll, new FrameLayout.LayoutParams(-1, -1));

        // Top bar: back button and the small title, which fades in as the large one scrolls away.
        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setBackgroundColor(c.background);
        FrameLayout back = new FrameLayout(this);
        GradientDrawable backBg = new GradientDrawable();
        backBg.setShape(GradientDrawable.OVAL);
        backBg.setColor(c.surfaceHighest);
        back.setBackground(new RippleDrawable(ColorStateList.valueOf(c.pressed), backBg, null));
        ImageView arrow = new ImageView(this);
        arrow.setImageDrawable(new LucideIcon(LucideIcon.ARROW_LEFT, c.onSurface));
        back.addView(arrow, new FrameLayout.LayoutParams(dp(22), dp(22), Gravity.CENTER));
        back.setContentDescription("戻る");
        back.setOnClickListener(v -> finish());
        bar.addView(back, new LinearLayout.LayoutParams(dp(48), dp(48)));
        TextView small = new TextView(this);
        small.setText("Mozkey 設定");
        small.setTextColor(c.onSurface);
        small.setTextSize(TypedValue.COMPLEX_UNIT_SP, 22);
        small.setPadding(dp(12), 0, 0, 0);
        small.setAlpha(0f);
        bar.addView(small, new LinearLayout.LayoutParams(0, -2, 1f));
        root.addView(bar, new FrameLayout.LayoutParams(-1, -2, Gravity.TOP));

        TextView large = new TextView(this);
        large.setText("Mozkey 設定");
        large.setTextColor(c.onSurface);
        large.setTextSize(TypedValue.COMPLEX_UNIT_SP, 36);
        large.setPadding(dp(24), dp(28), dp(24), dp(20));
        list.addView(large);

        root.setOnApplyWindowInsetsListener((v, insets) -> {
            android.graphics.Insets bars =
                insets.getInsets(WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
            bar.setPadding(dp(8) + bars.left, bars.top + dp(8), dp(16) + bars.right, dp(8));
            scroll.setPadding(bars.left, bars.top + dp(64), bars.right, bars.bottom + dp(24));
            return WindowInsets.CONSUMED;
        });
        scroll.setOnScrollChangeListener((v, x, y, ox, oy) -> {
            float f = Math.max(0f, Math.min(1f, (y - dp(16)) / (float) dp(40)));
            small.setAlpha(f);
            large.setAlpha(1f - f);
            bar.setBackgroundColor(blend(c.background, c.surfaceHigh, Math.min(1f, y / (float) dp(56))));
        });

        for (Settings.Section s : Settings.SECTIONS) {
            TextView h = new TextView(this);
            h.setText(s.title);
            h.setTextColor(c.primary);
            h.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
            h.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
            h.setPadding(dp(28), dp(20), dp(28), dp(10));
            list.addView(h);
            for (int i = 0; i < s.items.size(); i++) {
                View row = row(s.items.get(i), i == 0, i == s.items.size() - 1);
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
                lp.setMargins(dp(16), i == 0 ? 0 : dp(2), dp(16), 0);
                list.addView(row, lp);
            }
        }
        return root;
    }

    // ---- rows ----

    private View row(Settings.Item item, boolean first, boolean last) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(20), dp(14), dp(16), dp(14));
        row.setMinimumHeight(dp(64));
        float outer = dp(24), inner = dp(4);
        GradientDrawable shape = new GradientDrawable();
        shape.setColor(c.surface);
        float[] rest = radii(first ? outer : inner, last ? outer : inner);
        shape.setCornerRadii(rest);
        row.setBackground(new RippleDrawable(ColorStateList.valueOf(c.pressed), shape, null));
        morphOnPress(row, shape, rest);

        LinearLayout texts = new LinearLayout(this);
        texts.setOrientation(LinearLayout.VERTICAL);
        TextView title = new TextView(this);
        title.setText(item.title);
        title.setTextColor(c.onSurface);
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 17);
        texts.addView(title);
        TextView summary = new TextView(this);
        summary.setTextColor(c.onSurfaceVariant);
        summary.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        summary.setPadding(0, dp(2), 0, 0);
        texts.addView(summary);
        row.addView(texts, new LinearLayout.LayoutParams(0, -2, 1f));

        Runnable refresh;
        switch (item.kind) {
            case BOOL: {
                M3Switch sw = new M3Switch(this, c);
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(52), dp(32));
                lp.setMarginStart(dp(16));
                row.addView(sw, lp);
                setText(summary, item.summary);
                sw.set(Boolean.parseBoolean(Settings.get(prefs, item)), false);
                row.setOnClickListener(v -> {
                    boolean on = !Boolean.parseBoolean(Settings.get(prefs, item));
                    sw.set(on, true);
                    prefs.edit().putBoolean(item.key, on).apply();
                });
                refresh = () -> sw.set(Boolean.parseBoolean(Settings.get(prefs, item)), true);
                break;
            }
            case CHOICE: {
                refresh = () -> setText(summary, labelOf(item, Settings.get(prefs, item)));
                row.setOnClickListener(v -> choiceDialog(item));
                break;
            }
            default: {
                refresh = () -> {
                    String s = flagsLabel(item, parse(Settings.get(prefs, item)));
                    setText(summary, item.summary == null ? s : item.summary + "\n" + s);
                };
                row.setOnClickListener(v -> flagsDialog(item));
                break;
            }
        }
        Runnable enable = () -> {
            boolean on = item.dependsOn == null || Settings.bool(this, item.dependsOn, false);
            row.setEnabled(on);
            row.animate().alpha(on ? 1f : 0.38f).setDuration(200).start();
        };
        refresh.run();
        enable.run();
        refreshers.add(refresh);
        refreshers.add(enable);
        return row;
    }

    private static float[] radii(float top, float bottom) {
        return new float[] {top, top, top, top, bottom, bottom, bottom, bottom};
    }

    /** Expressive shape morph: while pressed, every corner of the row rounds out. */
    private void morphOnPress(View row, GradientDrawable shape, float[] rest) {
        float pressedRadius = dp(28);
        ValueAnimator[] anim = new ValueAnimator[1];
        float[] now = rest.clone();
        row.setOnTouchListener((v, e) -> {
            int a = e.getActionMasked();
            if (a != MotionEvent.ACTION_DOWN && a != MotionEvent.ACTION_UP && a != MotionEvent.ACTION_CANCEL) return false;
            if (!v.isEnabled()) return false;
            boolean down = a == MotionEvent.ACTION_DOWN;
            float[] from = now.clone();
            if (anim[0] != null) anim[0].cancel();
            SegmentStrip.Spring spring = new SegmentStrip.Spring(down ? 0.8f : 0.6f, 700);
            ValueAnimator va = ValueAnimator.ofFloat(0f, 1f);
            va.setDuration(spring.durationMs());
            va.setInterpolator(spring);
            va.addUpdateListener(x -> {
                float f = (float) x.getAnimatedValue();
                for (int i = 0; i < 8; i++) now[i] = from[i] + ((down ? pressedRadius : rest[i]) - from[i]) * f;
                shape.setCornerRadii(now);
            });
            anim[0] = va;
            va.start();
            return false;
        });
    }

    private static void setText(TextView v, String text) {
        v.setText(text == null ? "" : text);
        v.setVisibility(text == null || text.isEmpty() ? View.GONE : View.VISIBLE);
    }

    // ---- dialogs ----

    private void choiceDialog(Settings.Item item) {
        int checked = indexOf(item.values, Settings.get(prefs, item));
        Sheet d = new Sheet(item.title);
        List<M3Mark> marks = new ArrayList<>();
        for (int i = 0; i < item.values.length; i++) {
            final int which = i;
            M3Mark radio = new M3Mark(this, c, false);
            radio.set(i == checked, false);
            marks.add(radio);
            d.option(item.labels[i], radio, () -> {
                for (int j = 0; j < marks.size(); j++) marks.get(j).set(j == which, true);
                prefs.edit().putString(item.key, item.values[which]).apply();
                d.content.postDelayed(d::dismissAnimated, 220);
            });
        }
        d.button("キャンセル", d::dismissAnimated);
        d.show();
    }

    private void flagsDialog(Settings.Item item) {
        int bits = parse(Settings.get(prefs, item));
        boolean[] on = new boolean[item.values.length];
        Sheet d = new Sheet(item.title);
        for (int i = 0; i < on.length; i++) {
            final int which = i;
            on[i] = (bits & parse(item.values[i])) != 0;
            M3Mark box = new M3Mark(this, c, true);
            box.set(on[i], false);
            d.option(item.labels[i], box, () -> {
                on[which] = !on[which];
                box.set(on[which], true);
            });
        }
        d.button("キャンセル", d::dismissAnimated);
        d.button("OK", () -> {
            int b = 0;
            for (int i = 0; i < on.length; i++) if (on[i]) b |= parse(item.values[i]);
            prefs.edit().putString(item.key, Integer.toString(b)).apply();
            d.dismissAnimated();
        });
        d.show();
    }

    /** An M3 basic dialog: 28dp corners, surface container high, headline, list, text buttons. */
    private final class Sheet extends Dialog {
        final LinearLayout content;
        final LinearLayout options;
        final LinearLayout buttons;

        Sheet(String title) {
            super(SettingsActivity.this);
            requestWindowFeature(Window.FEATURE_NO_TITLE);
            content = new LinearLayout(getContext());
            content.setOrientation(LinearLayout.VERTICAL);
            content.setPadding(0, dp(24), 0, dp(16));
            GradientDrawable bg = new GradientDrawable();
            bg.setColor(c.surfaceHigh);
            bg.setCornerRadius(dp(28));
            content.setBackground(bg);
            TextView h = new TextView(getContext());
            h.setText(title);
            h.setTextColor(c.onSurface);
            h.setTextSize(TypedValue.COMPLEX_UNIT_SP, 24);
            h.setPadding(dp(24), 0, dp(24), dp(16));
            content.addView(h);
            options = new LinearLayout(getContext());
            options.setOrientation(LinearLayout.VERTICAL);
            ScrollView sv = new ScrollView(getContext());
            sv.addView(options);
            content.addView(sv, new LinearLayout.LayoutParams(-1, -2));
            buttons = new LinearLayout(getContext());
            buttons.setOrientation(LinearLayout.HORIZONTAL);
            buttons.setGravity(Gravity.END);
            buttons.setPadding(dp(16), dp(12), dp(16), 0);
            content.addView(buttons);
            setContentView(content);
            Window w = getWindow();
            if (w != null) {
                w.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
                int width = Math.min(dp(560), getResources().getDisplayMetrics().widthPixels - dp(48));
                w.setLayout(width, ViewGroup.LayoutParams.WRAP_CONTENT);
                w.setDimAmount(0.32f);
            }
        }

        void option(String label, M3Mark mark, Runnable onTap) {
            LinearLayout r = new LinearLayout(getContext());
            r.setOrientation(LinearLayout.HORIZONTAL);
            r.setGravity(Gravity.CENTER_VERTICAL);
            r.setPadding(dp(24), 0, dp(24), 0);
            r.setMinimumHeight(dp(56));
            r.setBackground(new RippleDrawable(ColorStateList.valueOf(c.pressed), null, new ColorDrawable(Color.WHITE)));
            r.addView(mark, new LinearLayout.LayoutParams(dp(24), dp(24)));
            TextView t = new TextView(getContext());
            t.setText(label);
            t.setTextColor(c.onSurface);
            t.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
            t.setPadding(dp(16), 0, 0, 0);
            r.addView(t);
            r.setOnClickListener(v -> onTap.run());
            options.addView(r, new LinearLayout.LayoutParams(-1, -2));
        }

        void button(String label, Runnable onTap) {
            TextView b = new TextView(getContext());
            b.setText(label);
            b.setTextColor(c.primary);
            b.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
            b.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
            b.setGravity(Gravity.CENTER);
            b.setPadding(dp(16), 0, dp(16), 0);
            b.setMinWidth(dp(64));
            GradientDrawable mask = new GradientDrawable();
            mask.setColor(Color.WHITE);
            mask.setCornerRadius(dp(20));
            b.setBackground(new RippleDrawable(ColorStateList.valueOf(c.pressed), null, mask));
            b.setOnClickListener(v -> onTap.run());
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, dp(40));
            lp.setMarginStart(dp(8));
            buttons.addView(b, lp);
        }

        @Override
        public void show() {
            super.show();
            content.setScaleX(0.86f);
            content.setScaleY(0.86f);
            content.setAlpha(0f);
            SegmentStrip.Spring spring = new SegmentStrip.Spring(0.7f, 600);
            content.animate().scaleX(1f).scaleY(1f).alpha(1f)
                .setInterpolator(spring).setDuration(spring.durationMs()).start();
        }

        void dismissAnimated() {
            if (!isShowing()) return;
            content.animate().scaleX(0.92f).scaleY(0.92f).alpha(0f)
                .setInterpolator(new android.view.animation.AccelerateInterpolator())
                .setDuration(120).withEndAction(() -> {
                    if (isShowing()) dismiss();
                }).start();
        }
    }

    // ---- controls ----

    /** M3 switch: 52x32 track; the thumb grows from 16 to 24dp and shows a check when on. */
    static final class M3Switch extends View {
        private final Palette c;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final LucideIcon check;
        private final RectF r = new RectF();
        private float f;  // 0 off .. 1 on (overshoots with the spring)
        private boolean on;
        private ValueAnimator anim;

        M3Switch(Context ctx, Palette c) {
            super(ctx);
            this.c = c;
            check = new LucideIcon(LucideIcon.CHECK, c.onPrimaryContainer);
            setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        }

        void set(boolean value, boolean animate) {
            float target = value ? 1f : 0f;
            if (value == on && anim == null && f == target) return;
            on = value;
            if (anim != null) anim.cancel();
            if (!animate || !isAttachedToWindow()) {
                f = target;
                invalidate();
                return;
            }
            SegmentStrip.Spring spring = new SegmentStrip.Spring(0.55f, 900);
            ValueAnimator va = ValueAnimator.ofFloat(f, target);
            va.setDuration(spring.durationMs());
            va.setInterpolator(spring);
            va.addUpdateListener(a -> {
                f = (float) a.getAnimatedValue();
                invalidate();
            });
            va.addListener(new android.animation.AnimatorListenerAdapter() {
                @Override
                public void onAnimationEnd(android.animation.Animator a) {
                    if (anim == va) anim = null;
                }
            });
            anim = va;
            va.start();
        }

        @Override
        protected void onDraw(Canvas canvas) {
            float d = getResources().getDisplayMetrics().density;
            float w = getWidth(), h = getHeight();
            float k = Math.max(0f, Math.min(1f, f));
            r.set(0, 0, w, h);
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(blend(c.surfaceHighest, c.primary, k));
            canvas.drawRoundRect(r, h / 2, h / 2, paint);
            if (k < 1f) {
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth(2 * d);
                paint.setColor(c.outline);
                paint.setAlpha(Math.round(255 * (1f - k)));
                r.inset(d, d);
                canvas.drawRoundRect(r, h / 2 - d, h / 2 - d, paint);
                paint.setAlpha(255);
            }
            float radius = (8 + 4 * f) * d;
            float cx = (16 + 20 * f) * d;
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(blend(c.outline, c.onPrimary, k));
            canvas.drawCircle(cx, h / 2, radius, paint);
            if (k > 0.3f) {
                int s = Math.round(16 * d * Math.min(1f, (k - 0.3f) / 0.7f));
                check.setBounds(Math.round(cx - s / 2f), Math.round(h / 2 - s / 2f),
                    Math.round(cx + s / 2f), Math.round(h / 2 + s / 2f));
                check.draw(canvas);
            }
        }
    }

    /** M3 radio button (20dp ring, dot) or checkbox (18dp, 2dp corners, check). */
    static final class M3Mark extends View {
        private final Palette c;
        private final boolean box;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final LucideIcon check;
        private final RectF r = new RectF();
        private float f;
        private ValueAnimator anim;

        M3Mark(Context ctx, Palette c, boolean box) {
            super(ctx);
            this.c = c;
            this.box = box;
            check = new LucideIcon(LucideIcon.CHECK, c.onPrimary);
        }

        void set(boolean on, boolean animate) {
            float target = on ? 1f : 0f;
            if (anim != null) anim.cancel();
            if (!animate) {
                f = target;
                invalidate();
                return;
            }
            SegmentStrip.Spring spring = new SegmentStrip.Spring(0.5f, 900);
            anim = ValueAnimator.ofFloat(f, target);
            anim.setDuration(spring.durationMs());
            anim.setInterpolator(spring);
            anim.addUpdateListener(a -> {
                f = (float) a.getAnimatedValue();
                invalidate();
            });
            anim.start();
        }

        @Override
        protected void onDraw(Canvas canvas) {
            float d = getResources().getDisplayMetrics().density;
            float cx = getWidth() / 2f, cy = getHeight() / 2f;
            float k = Math.max(0f, Math.min(1f, f));
            int color = blend(c.onSurfaceVariant, c.primary, k);
            if (box) {
                float half = 9 * d;
                r.set(cx - half, cy - half, cx + half, cy + half);
                paint.setStyle(Paint.Style.FILL);
                paint.setColor(c.primary);
                paint.setAlpha(Math.round(255 * k));
                canvas.drawRoundRect(r, 2 * d, 2 * d, paint);
                paint.setAlpha(255);
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth(2 * d);
                paint.setColor(color);
                r.inset(d, d);
                canvas.drawRoundRect(r, d, d, paint);
                if (f > 0.05f) {
                    int s = Math.round(14 * d * Math.min(1.2f, f));
                    check.setBounds(Math.round(cx - s / 2f), Math.round(cy - s / 2f),
                        Math.round(cx + s / 2f), Math.round(cy + s / 2f));
                    check.draw(canvas);
                }
            } else {
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth(2 * d);
                paint.setColor(color);
                canvas.drawCircle(cx, cy, 9 * d, paint);
                if (f > 0.01f) {
                    paint.setStyle(Paint.Style.FILL);
                    canvas.drawCircle(cx, cy, 5 * d * f, paint);
                }
            }
        }
    }

    // ---- colour ----

    static int blend(int a, int b, float t) {
        t = Math.max(0f, Math.min(1f, t));
        int aa = Color.alpha(a), ar = Color.red(a), ag = Color.green(a), ab = Color.blue(a);
        return Color.argb(Math.round(aa + (Color.alpha(b) - aa) * t), Math.round(ar + (Color.red(b) - ar) * t),
            Math.round(ag + (Color.green(b) - ag) * t), Math.round(ab + (Color.blue(b) - ab) * t));
    }

    /** M3 colour roles from the system's dynamic palette (Material You), with baseline fallbacks. */
    static final class Palette {
        final boolean dark;
        final int background, surface, surfaceHigh, surfaceHighest;
        final int primary, onPrimary, onPrimaryContainer, onSurface, onSurfaceVariant, outline, pressed;

        Palette(Context ctx) {
            dark = (ctx.getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK)
                == Configuration.UI_MODE_NIGHT_YES;
            String m = dark ? "_dark" : "_light";
            background = sys(ctx, "system_surface_container" + m, dark ? 0xFF1E1F25 : 0xFFEEEDF4);
            surface = sys(ctx, (dark ? "system_surface_bright" : "system_surface_container_lowest") + m,
                dark ? 0xFF383940 : 0xFFFFFFFF);
            surfaceHigh = sys(ctx, "system_surface_container_high" + m, dark ? 0xFF292A2F : 0xFFE8E7EF);
            surfaceHighest = sys(ctx, "system_surface_container_highest" + m, dark ? 0xFF34343A : 0xFFE2E2E9);
            primary = sys(ctx, "system_primary" + m, dark ? 0xFFADC6FF : 0xFF415F91);
            onPrimary = sys(ctx, "system_on_primary" + m, dark ? 0xFF102F60 : 0xFFFFFFFF);
            onPrimaryContainer = sys(ctx, "system_on_primary_container" + m, dark ? 0xFFD6E3FF : 0xFF001B3E);
            onSurface = sys(ctx, "system_on_surface" + m, dark ? 0xFFE2E2E9 : 0xFF1A1B20);
            onSurfaceVariant = sys(ctx, "system_on_surface_variant" + m, dark ? 0xFFC4C6D0 : 0xFF44474F);
            outline = sys(ctx, "system_outline" + m, dark ? 0xFF8E9099 : 0xFF74777F);
            pressed = (onSurface & 0x00FFFFFF) | 0x1F000000;
        }

        private static int sys(Context ctx, String name, int fallback) {
            try {
                int id = ctx.getResources().getIdentifier(name, "color", "android");
                return id != 0 ? ctx.getColor(id) : fallback;
            } catch (Throwable t) {
                return fallback;
            }
        }
    }

    // ---- values ----

    private static int indexOf(String[] values, String v) {
        for (int i = 0; i < values.length; i++) if (values[i].equals(v)) return i;
        return -1;
    }

    private static String labelOf(Settings.Item item, String value) {
        int i = indexOf(item.values, value);
        return i >= 0 ? item.labels[i] : value;
    }

    private static int parse(String s) {
        try {
            return Integer.parseInt(s);
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    private static String flagsLabel(Settings.Item item, int bits) {
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < item.values.length; i++) {
            if ((bits & parse(item.values[i])) != 0) b.append(item.labels[i]).append(' ');
        }
        return b.length() == 0 ? "なし" : b.toString().trim();
    }

    static void open(Context ctx) {
        android.content.Intent i = new android.content.Intent(ctx, SettingsActivity.class);
        i.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK);
        ctx.startActivity(i);
    }
}
