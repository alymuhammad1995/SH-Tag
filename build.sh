#!/bin/bash
# Builds وسوم الأغاني (Audio Tagger) without Gradle: aapt2, javac, d8, zipalign, apksigner.
#
#   ./build.sh [--out PATH] [--version 1.0] [--version-code 1]
#
# Needs JAVA_HOME (JDK 17) and an Android SDK with build-tools;34.0.0 and platforms;android-34.
# Set ANDROID_SDK_ROOT, or keep the SDK at ~/android-sdk.
# Signing uses $KEYSTORE with $KS_PASS and $KEY_ALIAS; without a keystore the build signs with a
# throwaway one it generates in build/, which is fine for testing and useless for distribution.
set -e

OUT=build/out/AudioTagger.apk
VERSION=1.0
VCODE=1
while [ $# -gt 0 ]; do
  case "$1" in
    --out) OUT="$2"; shift 2;;
    --version) VERSION="$2"; shift 2;;
    --version-code) VCODE="$2"; shift 2;;
    *) echo "unknown option: $1" >&2; exit 2;;
  esac
done

SDK="${ANDROID_SDK_ROOT:-$HOME/android-sdk}"
BT="$SDK/build-tools/34.0.0"
JAR="$SDK/platforms/android-34/android.jar"
[ -f "$JAR" ] || { echo "android.jar not found under $SDK" >&2; exit 1; }
export PATH="$JAVA_HOME/bin:$PATH"

# The tag engine: an Android-friendly fork of jaudiotagger (java.io based, no java.nio.file).
JAR_LIB=libs/jaudiotagger-android.jar
if [ ! -f "$JAR_LIB" ]; then
  mkdir -p libs
  echo "== fetching the tag library"
  curl -sSL -o "$JAR_LIB" \
    https://jitpack.io/com/github/Adonai/jaudiotagger/2.3.14/jaudiotagger-2.3.14.jar
fi

rm -rf build/res build/gen build/classes build/dex build/out
mkdir -p build/res build/gen build/classes build/dex build/out

echo "== aapt2 compile"
"$BT/aapt2" compile --dir app/src/main/res -o build/res/resources.zip

echo "== aapt2 link"
"$BT/aapt2" link -o build/out/base.apk -I "$JAR" \
  --manifest app/src/main/AndroidManifest.xml --java build/gen \
  --min-sdk-version 24 --target-sdk-version 34 \
  --version-code "$VCODE" --version-name "$VERSION" \
  build/res/resources.zip

echo "== javac"
find app/src/main/java core/src build/gen -name '*.java' > build/sources.txt
javac -source 8 -target 8 -nowarn -encoding UTF-8 \
  -classpath "$JAR:$JAR_LIB" -d build/classes @build/sources.txt

echo "== dex"
jar cf build/app.jar -C build/classes .
"$BT/d8" --lib "$JAR" --min-api 24 --release --output build/dex build/app.jar "$JAR_LIB"

echo "== package"
python3 - <<'PY'
import zipfile, shutil
shutil.copy("build/out/base.apk", "build/out/unsigned.apk")
z = zipfile.ZipFile("build/out/unsigned.apk", "a", zipfile.ZIP_DEFLATED)
z.write("build/dex/classes.dex", "classes.dex")
z.close()
PY

echo "== align + sign"
"$BT/zipalign" -f 4 build/out/unsigned.apk build/out/aligned.apk
KS="${KEYSTORE:-build/local.keystore}"
if [ ! -f "$KS" ]; then
  echo "   no keystore given, making a throwaway one"
  keytool -genkeypair -v -keystore "$KS" -alias "${KEY_ALIAS:-local}" -keyalg RSA -keysize 2048 \
    -validity 10000 -storepass "${KS_PASS:-localpass}" -keypass "${KS_PASS:-localpass}" \
    -dname "CN=Audio Tagger, O=Aly, C=EG" > /dev/null 2>&1
fi
"$BT/apksigner" sign --ks "$KS" --ks-key-alias "${KEY_ALIAS:-local}" \
  --ks-pass "pass:${KS_PASS:-localpass}" --key-pass "pass:${KS_PASS:-localpass}" \
  --out "$OUT" build/out/aligned.apk

"$BT/apksigner" verify --print-certs "$OUT" | head -3
echo
echo "APK: $OUT"
ls -l "$OUT"
sha256sum "$OUT"
