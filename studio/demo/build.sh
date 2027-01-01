#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
BT=${BT:-${ANDROID_HOME}/build-tools/35.0.0}
ANDROID_JAR=${ANDROID_JAR:-${ANDROID_HOME}/platforms/android-35/android.jar}
export PATH="$BT:$PATH"
mkdir -p build
tmp=$(mktemp -d build/game-XXXXXXXX)
OUT=${OUT:-build/game.apk}
aapt2 compile --dir "${RES_DIR:-demo/res}" -o "$tmp/res.zip"
aapt2 link -I "$ANDROID_JAR" --manifest demo/AndroidManifest.xml --java "$tmp/gen" -o "$tmp/base.apk" "$tmp/res.zip"
javac -encoding UTF-8 --release 8 -Xlint:-options -cp "$ANDROID_JAR" -d "$tmp/classes" demo/src/*.java "$tmp/gen/tr/revanss/garden/R.java"
jar cf "$tmp/classes.jar" -C "$tmp/classes" .
d8 --min-api 26 --lib "$ANDROID_JAR" --output "$tmp" "$tmp/classes.jar"
(cd "$tmp" && zip -q -0 base.apk classes*.dex)
zipalign -f -p 4 "$tmp/base.apk" "$tmp/aligned.apk"
if [[ ! -f build/debug.jks ]]; then
  keytool -genkeypair -keystore build/debug.jks -storepass android -keypass android -alias debug -keyalg RSA -keysize 2048 -validity 10000 -dname "CN=Android Debug"
fi
apksigner sign --ks build/debug.jks --ks-pass pass:android --out "$OUT" "$tmp/aligned.apk"
apksigner verify --verbose "$OUT"
