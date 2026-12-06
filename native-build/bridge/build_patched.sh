#!/bin/bash
# Builds "Panta": the PixelBoard APK with Gboard's Japanese engine replaced by Mozkey.
#  1. PixelBoard-main/build output (output/PixelBoard.apk) must exist.
#  2. Adds MozkeyBridge (dex), libmozkey.so and mozc.data, and injects bind() into MozcJni.
set -euo pipefail
export PYTHONIOENCODING=utf-8 PYTHONUTF8=1
HERE="$(cd "$(dirname "$0")" && pwd -W)"
ROOT="$HERE/../.."
PB="$ROOT/PixelBoard-main/PixelBoard-main"
SDK="${ANDROID_SDK_ROOT:-${ANDROID_HOME:-$HOME/AppData/Local/Android/Sdk}}"
BT="$SDK/build-tools/36.1.0"
PATCHER="$PB/tools/patcher.jar"
OUT="$HERE/out"
VERSION="${1:-}"
APK_NAME="Panta${VERSION:+-$VERSION}.apk"
APP_ICON_SVG="$ROOT/branding/icon_science_c.svg"
ZENZ_LIB="$HERE/../zenz/libzenz.so"
ZENZ_MODEL="$ROOT/mozkey-main/mozkey-main/src/win32/installer/zenz_runtime/models/zenz-v3.2-small-Q5_K_M.gguf"
rm -rf "$OUT/classes" "$OUT/tool" "$OUT/dex" "$OUT/apk" "$OUT/res" "$OUT/icon" "$OUT/appicon" "$OUT/theme" \
  "$OUT/unsigned.apk" "$OUT/aligned.apk" "$OUT/AndroidManifest.xml" "$OUT/AndroidManifest.patched.xml" \
  "$OUT/libmozkey.so"
mkdir -p "$OUT/classes" "$OUT/tool" "$OUT/dex"

echo "== bridge dex (release)"
javac -encoding UTF-8 -source 11 -target 11 -classpath "$SDK/platforms/android-36/android.jar" -d "$OUT/classes" \
  "$HERE"/java/dev/mozkey/bridge/*.java 2>&1 | grep -v "warning" || true
java -cp "$BT/lib/d8.jar" com.android.tools.r8.D8 --release --min-api 26 --output "$OUT/dex" "$OUT"/classes/dev/mozkey/bridge/*.class

echo "== injector"
javac -encoding UTF-8 -classpath "$PATCHER" -d "$OUT/tool" "$HERE/tool/InjectBridge.java" "$HERE/tool/AddSettingsActivity.java" "$HERE/tool/AddSettingsEntry.java" "$HERE/tool/AddTheme.java" "$HERE/tool/RebrandApp.java"

echo "== patch dex"
mkdir -p "$OUT/apk"
python -I - "$PB/output/PixelBoard.apk" "$OUT/apk" <<'PY'
import sys, zipfile
z = zipfile.ZipFile(sys.argv[1])
for n in z.namelist():
    if n.startswith('classes') and n.endswith('.dex'):
        open(f"{sys.argv[2]}/{n}", 'wb').write(z.read(n))
PY
TARGETS=""
for f in "$OUT"/apk/classes*.dex; do
  if java -cp "$PATCHER;$OUT/tool" InjectBridge "$f" "$f.patched"; then TARGETS="$TARGETS,$(basename "$f")"; fi
done
case "$TARGETS" in *classes*) ;; *) echo "nothing patched"; exit 1;; esac
echo "patched $TARGETS"

echo "== manifest"
python -I - "$PB/output/PixelBoard.apk" "$OUT/AndroidManifest.xml" <<'PY2'
import sys, zipfile
open(sys.argv[2], 'wb').write(zipfile.ZipFile(sys.argv[1]).read('AndroidManifest.xml'))
PY2
java -cp "$PATCHER;$OUT/tool" AddSettingsActivity "$OUT/AndroidManifest.xml" "$OUT/AndroidManifest.patched.xml"

echo "== settings entry"
mkdir -p "$OUT/res" "$OUT/icon"
"$BT/aapt2.exe" compile -o "$OUT/icon/res.zip" --dir "$HERE/icon/res"
"$BT/aapt2.exe" link --min-sdk-version 26 -o "$OUT/icon/icon.apk" -I "$SDK/platforms/android-36/android.jar"   --manifest "$HERE/icon/AndroidManifest.xml" "$OUT/icon/res.zip"
# Gboard's settings lists are the res/*.xml files that name PixelBoard's Advanced settings activity.
SETTINGS_XML=$(python -I - "$PB/output/PixelBoard.apk" "$OUT/icon/icon.apk" "$OUT/res" <<'PY2'
import sys, zipfile
z = zipfile.ZipFile(sys.argv[1])
open(sys.argv[3] + '/resources.arsc', 'wb').write(z.read('resources.arsc'))
open(sys.argv[3] + '/mozkey_settings_icon.xml', 'wb').write(
    zipfile.ZipFile(sys.argv[2]).read('res/drawable/mozkey_settings_icon.xml'))
k = 'GboardPatchesSettingsActivity'
for n in z.namelist():
    if n.startswith('res/') and n.endswith('.xml'):
        d = z.read(n)
        if k.encode() in d or k.encode('utf-16-le') in d:
            open(sys.argv[3] + '/' + n.replace('/', '_'), 'wb').write(d)
            print(n)
PY2
)
ENTRY_ARGS=()
for n in $(echo "$SETTINGS_XML" | tr -d '\r'); do f="$OUT/res/${n//\//_}"; ENTRY_ARGS+=("$f" "$f.new"); done
java -cp "$PATCHER;$OUT/tool" AddSettingsEntry "$OUT/res/resources.arsc" "$OUT/res/resources.arsc.new"   res/mozkey_settings_icon.xml "${ENTRY_ARGS[@]}"

echo "== Science theme"
# Science Tokyo's palette as a built-in color theme: its style sheets, and the picker's two arrays
# (theme specs; spec/title pairs).
python -I "$HERE/theme/make_theme.py" "$PB/output/PixelBoard.apk" "$OUT/theme"
java -cp "$PATCHER;$OUT/tool" AddTheme "$OUT/res/resources.arsc.new" "$OUT/res/resources.arsc.theme"   "assets:theme_package_metadata_color_science.binarypb" "Science" 0x7f03004a 0x7f03000a
mv -f "$OUT/res/resources.arsc.theme" "$OUT/res/resources.arsc.new"

echo "== Panta branding & icon"
mkdir -p "$OUT/appicon/res/drawable"
python "$HERE/icon/make_app_icon.py" "$APP_ICON_SVG" "$OUT/appicon"
cp "$OUT/appicon/drawable/panta_ic_monochrome.xml" "$OUT/appicon/res/drawable/panta_ic_monochrome.xml"
cp "$OUT/appicon/drawable/panta_ic_adaptive.xml" "$OUT/appicon/res/drawable/panta_ic_adaptive.xml"
"$BT/aapt2.exe" compile -o "$OUT/appicon/res.zip" --dir "$OUT/appicon/res"
"$BT/aapt2.exe" link --min-sdk-version 26 -o "$OUT/appicon/mono.apk" -I "$SDK/platforms/android-36/android.jar" --manifest "$HERE/icon/AndroidManifest.xml" "$OUT/appicon/res.zip"
python -I - "$OUT/appicon/mono.apk" "$OUT/appicon/res_cWf.xml" "$OUT/appicon/res_adaptive.xml" <<'PY3'
import sys, zipfile
z = zipfile.ZipFile(sys.argv[1])
open(sys.argv[2], 'wb').write(z.read('res/drawable/panta_ic_monochrome.xml'))
open(sys.argv[3], 'wb').write(z.read('res/drawable/panta_ic_adaptive.xml'))
PY3
java -cp "$PATCHER;$OUT/tool" RebrandApp \
  "$OUT/AndroidManifest.patched.xml" "$OUT/AndroidManifest.rebrand.xml" \
  "$OUT/res/resources.arsc.new" "$OUT/res/resources.arsc.rebrand"
mv -f "$OUT/AndroidManifest.rebrand.xml" "$OUT/AndroidManifest.patched.xml"
mv -f "$OUT/res/resources.arsc.rebrand" "$OUT/res/resources.arsc.new"

echo "== strip libmozkey.so"
STRIP="$(ls "$SDK"/ndk/*/toolchains/llvm/prebuilt/*/bin/llvm-strip* 2>/dev/null | head -n 1 || true)"
cp "$HERE/libmozkey.so" "$OUT/libmozkey.so"
if [ -n "$STRIP" ]; then
  "$STRIP" --strip-unneeded "$OUT/libmozkey.so"
fi

echo "== assemble"
python - "$PB/output/PixelBoard.apk" "$OUT/unsigned.apk" "$OUT/apk" "$TARGETS" \
  "$OUT/dex/classes.dex" "$OUT/libmozkey.so" "$HERE/mozc.data" "$PB/input/gboard.apk" "$PB/tools" "$BT/aapt2.exe"   "$OUT/AndroidManifest.patched.xml" "$ZENZ_LIB" "$ZENZ_MODEL" "$OUT/res" "$OUT/theme" "$OUT/appicon" <<'PY'
import sys, zipfile, re, os
src, dst, patched_dir, targets, bridge, lib, data, stock, tools, aapt2, manifest, zlib, zmodel, resdir, themedir, appicon_dir = sys.argv[1:]
# Same restoration as PixelBoard's build.sh: undo binary XML damage done by the resource encoder.
sys.path.insert(0, tools)
import sanitize_apk_resources as sz
preserved = sz.PRESERVED_XML_PATTERNS | sz.resolve_target_resource_paths(stock, aapt2)
restore = {}
with zipfile.ZipFile(stock) as zs, zipfile.ZipFile(src) as zo:
    stock_names = set(zs.namelist())
    for n in zo.namelist():
        if not n.endswith('.xml') or n not in stock_names or n in preserved:
            continue
        d = zo.read(n)
        if any(m.lower() in d.lower() for m in sz.PIXELBOARD_MARKERS):
            continue
        sd = zs.read(n)
        if d != sd:
            restore[n] = sd
print('restored stock xml:', len(restore))
icon_overrides = {
    'res/cuu.webp': os.path.join(appicon_dir, 'mipmaps', 'bg_108.webp'),
    'res/Tcw.webp': os.path.join(appicon_dir, 'mipmaps', 'bg_162.webp'),
    'res/3b_.webp': os.path.join(appicon_dir, 'mipmaps', 'bg_216.webp'),
    'res/JN5.webp': os.path.join(appicon_dir, 'mipmaps', 'bg_324.webp'),
    'res/uRn.webp': os.path.join(appicon_dir, 'mipmaps', 'bg_432.webp'),
    'res/eRH.webp': os.path.join(appicon_dir, 'mipmaps', 'fg_108.webp'),
    'res/FKo.webp': os.path.join(appicon_dir, 'mipmaps', 'fg_162.webp'),
    'res/EJy.webp': os.path.join(appicon_dir, 'mipmaps', 'fg_216.webp'),
    'res/ZCC.webp': os.path.join(appicon_dir, 'mipmaps', 'fg_324.webp'),
    'res/aQv.webp': os.path.join(appicon_dir, 'mipmaps', 'fg_432.webp'),
    'res/cWf.xml': os.path.join(appicon_dir, 'res_cWf.xml'),
    'res/Ki_.xml': os.path.join(appicon_dir, 'res_adaptive.xml'),
    'res/31D.xml': os.path.join(appicon_dir, 'res_adaptive.xml'),
}
zin = zipfile.ZipFile(src)
names = zin.namelist()
dexes = [n for n in names if re.fullmatch(r'classes\d*\.dex', n)]
nxt = f"classes{len(dexes) + 1}.dex"
with zipfile.ZipFile(dst, 'w', compresslevel=6) as zout:
    for info in zin.infolist():
        if info.filename.startswith('META-INF/') and info.filename.split('/')[-1].upper().endswith(('.SF', '.RSA', '.EC', '.MF')):
            continue
        if info.filename.startswith('assets/dexopt/'):
            continue
        if info.filename in targets.split(','):
            buf = open(f"{patched_dir}/{info.filename}.patched", 'rb').read()
        else:
            buf = restore.get(info.filename) or zin.read(info.filename)
        if info.filename == 'AndroidManifest.xml':
            buf = open(manifest, 'rb').read()
        replaced = os.path.join(resdir, info.filename.replace('/', '_') + '.new')
        if info.filename == 'resources.arsc':
            replaced = os.path.join(resdir, 'resources.arsc.new')
        if os.path.exists(replaced):
            buf = open(replaced, 'rb').read()
        if info.filename in icon_overrides:
            buf = open(icon_overrides[info.filename], 'rb').read()
        zout.writestr(info, buf, compress_type=info.compress_type)
    zout.write(bridge, nxt, compress_type=zipfile.ZIP_DEFLATED)
    zout.write(lib, 'assets/mozkey/libmozkey.so', compress_type=zipfile.ZIP_DEFLATED)
    zout.write(data, 'assets/mozkey/mozc.data', compress_type=zipfile.ZIP_DEFLATED)
    zout.write(os.path.join(resdir, 'mozkey_settings_icon.xml'), 'res/mozkey_settings_icon.xml',
               compress_type=zipfile.ZIP_DEFLATED)
    zout.write(zlib, 'assets/mozkey/libzenz.so', compress_type=zipfile.ZIP_DEFLATED)
    zout.write(zmodel, 'assets/mozkey/zenz.gguf', compress_type=zipfile.ZIP_DEFLATED)
    for n in sorted(os.listdir(themedir)):
        zout.write(os.path.join(themedir, n), 'assets/theme/' + n, compress_type=zipfile.ZIP_DEFLATED)
print('added', nxt)
PY
"$BT/zipalign.exe" -f -P 16 4 "$OUT/unsigned.apk" "$OUT/aligned.apk"
java -jar "$BT/lib/apksigner.jar" sign --ks "$PB/tools/patcher-data/pixelboard.keystore" --ks-key-alias pixelboard \
  --ks-pass pass:pixelboard --key-pass pass:pixelboard --out "$OUT/$APK_NAME" "$OUT/aligned.apk"
ls -la "$OUT/$APK_NAME"
