#!/bin/bash
set -e
export JAVA_HOME=$HOME/jdk-17.0.21.1+2
export PATH=$JAVA_HOME/bin:$PATH
SDK=$HOME/android-sdk
BT=$SDK/build-tools/34.0.0
JAR=$SDK/platforms/android-34/android.jar
LIBS=$(ls libs/*.jar | paste -sd: -)
cd "$(dirname "$0")"
rm -rf build/out build/res build/gen build/classes build/dex
mkdir -p build/res build/gen build/classes build/dex build/out

VERSION_NAME=$(grep -m1 'android:versionName' app/src/main/AndroidManifest.xml | sed 's/.*versionName="\([^"]*\)".*/\1/')
VERSION_CODE=$(grep -m1 'android:versionCode' app/src/main/AndroidManifest.xml | sed 's/.*versionCode="\([^"]*\)".*/\1/')
echo "== build id"
BUILD_ID=$(git -C "$(dirname "$0")" rev-parse --short HEAD 2>/dev/null || true)
if [ -z "$BUILD_ID" ]; then
  # No commit to read: use a hash of the sources themselves, so the id still names this exact tree.
  BUILD_ID=$(find app/src/main core/src -type f \( -name '*.java' -o -name '*.xml' -o -name '*.ttf' \) -print0 \
    | sort -z | xargs -0 cat | sha256sum | cut -c1-7)
fi
cat > app/src/main/res/values/build_info.xml <<XMLEOF
<?xml version="1.0" encoding="utf-8"?>
<resources>
    <string name="build_id">$BUILD_ID</string>
</resources>
XMLEOF
echo "== aapt2 compile (version $VERSION_NAME, code $VERSION_CODE, build $BUILD_ID)"
$BT/aapt2 compile --dir app/src/main/res -o build/res/resources.zip

echo "== aapt2 link"
$BT/aapt2 link -o build/out/base.apk -I "$JAR" \
  --manifest app/src/main/AndroidManifest.xml --java build/gen \
  -A app/src/main/assets \
  --min-sdk-version 24 --target-sdk-version 34 \
  --version-code "$VERSION_CODE" --version-name "$VERSION_NAME" \
  build/res/resources.zip

echo "== javac"
find app/src/main/java core/src build/gen -name '*.java' > build/sources.txt
javac -source 8 -target 8 -nowarn -encoding UTF-8 -classpath "$JAR:$LIBS" -d build/classes @build/sources.txt

echo "== dex"
jar cf build/app.jar -C build/classes .
$BT/d8 --lib "$JAR" --min-api 24 --release --output build/dex build/app.jar $(ls libs/*.jar)

echo "== package"
python3 - <<'PY'
import zipfile, shutil
shutil.copy("build/out/base.apk", "build/out/unsigned.apk")
z = zipfile.ZipFile("build/out/unsigned.apk", "a", zipfile.ZIP_DEFLATED)
z.write("build/dex/classes.dex", "classes.dex")
z.close()
print("dex added")
PY

echo "== align + sign"
# The artifact carries the app's own name, the version from the manifest and the commit it came from.
APP_NAME="SH-Tag"
VERSION_NAME=$(grep -m1 'android:versionName' app/src/main/AndroidManifest.xml | sed 's/.*versionName="\([^"]*\)".*/\1/')
HASH="$BUILD_ID"
OUT="build/out/${APP_NAME}-${VERSION_NAME}-${HASH}.apk"
$BT/zipalign -f 4 build/out/unsigned.apk build/out/aligned.apk
if [ ! -f release.keystore ]; then
  keytool -genkeypair -v -keystore release.keystore -alias aly -keyalg RSA -keysize 2048 -validity 10000 \
    -storepass alytag2026 -keypass alytag2026 -dname "CN=Aly Audio Tagger, O=Aly, C=EG" > /dev/null 2>&1
fi
$BT/apksigner sign --ks release.keystore --ks-pass pass:alytag2026 --key-pass pass:alytag2026 \
  --out "$OUT" build/out/aligned.apk
$BT/apksigner verify --print-certs "$OUT" | head -4
ls -l "$OUT"
sha256sum "$OUT"
echo "artifact: $OUT"
