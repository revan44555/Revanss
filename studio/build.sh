#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")"
BT=${BT:-${ANDROID_HOME}/build-tools/35.0.0}
ANDROID_JAR=${ANDROID_JAR:-${ANDROID_HOME}/platforms/android-35/android.jar}
export PATH="$BT:$PATH"
mkdir -p build
if [[ ! -f build/apksig.jar ]]; then
    curl -fsSL --retry 3 https://dl.google.com/dl/android/maven2/com/android/tools/build/apksig/8.5.2/apksig-8.5.2.jar -o build/apksig.jar
fi
echo "c4f6fdf2148490296f422a7eb37647ea11d1c3b02f1f2349c33ce257f3c29b1f  build/apksig.jar" | sha256sum -c -
if [[ ! -f build/arsclib.jar ]]; then
    curl -fsSL --retry 3 https://repo.maven.apache.org/maven2/io/github/reandroid/ARSCLib/1.4.0/ARSCLib-1.4.0.jar -o build/arsclib.jar
fi
echo "0cc95b160ba4c731a5cadb455f32b79f4e64b4160bc5ec3e5183ea3676b385ce  build/arsclib.jar" | sha256sum -c -
tmp=$(mktemp -d build/job-XXXXXXXX)
aapt2 compile --dir res -o "$tmp/res.zip"
aapt2 link -A assets -I "$ANDROID_JAR" --manifest AndroidManifest.xml --java "$tmp/gen" -o "$tmp/base.apk" "$tmp/res.zip"
javac -encoding UTF-8 --release 8 -Xlint:-options -cp "$ANDROID_JAR:build/apksig.jar:build/arsclib.jar" -d "$tmp/classes" src/tr/revanss/*.java "$tmp/gen/tr/revanss/R.java"
jar cf "$tmp/classes.jar" -C "$tmp/classes" .
mkdir "$tmp/arsc"
unzip -q build/arsclib.jar 'com/*.class' -d "$tmp/arsc"
jar cf "$tmp/arsc.jar" -C "$tmp/arsc" com
d8 --min-api 26 --lib "$ANDROID_JAR" --output "$tmp" "$tmp/classes.jar" build/apksig.jar "$tmp/arsc.jar"
(cd "$tmp" && zip -q -0 base.apk classes*.dex)
zipalign -f -p 4 "$tmp/base.apk" "$tmp/aligned.apk"
if [[ ! -f build/debug.jks ]]; then
  keytool -genkeypair -keystore build/debug.jks -storepass android -keypass android -alias debug -keyalg RSA -keysize 2048 -validity 10000 -dname "CN=Android Debug"
fi
apksigner sign --ks build/debug.jks --ks-pass pass:android --out build/revanss.apk "$tmp/aligned.apk"
apksigner verify --verbose build/revanss.apk
