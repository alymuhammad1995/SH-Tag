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

echo "== aapt2 compile"
$BT/aapt2 compile --dir app/src/main/res -o build/res/resources.zip

echo "== aapt2 link"
$BT/aapt2 link -o build/out/base.apk -I "$JAR" \
  --manifest app/src/main/AndroidManifest.xml --java build/gen \
  -A app/src/main/assets \
  --min-sdk-version 24 --target-sdk-version 34 \
  --version-code 1 --version-name 1.0 \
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
$BT/zipalign -f 4 build/out/unsigned.apk build/out/aligned.apk
if [ ! -f release.keystore ]; then
  keytool -genkeypair -v -keystore release.keystore -alias aly -keyalg RSA -keysize 2048 -validity 10000 \
    -storepass alytag2026 -keypass alytag2026 -dname "CN=Aly Audio Tagger, O=Aly, C=EG" > /dev/null 2>&1
fi
$BT/apksigner sign --ks release.keystore --ks-pass pass:alytag2026 --key-pass pass:alytag2026 \
  --out build/out/AudioTagger-1.0.apk build/out/aligned.apk
$BT/apksigner verify --print-certs build/out/AudioTagger-1.0.apk | head -4
ls -l build/out/AudioTagger-1.0.apk
sha256sum build/out/AudioTagger-1.0.apk
