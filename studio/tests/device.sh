#!/usr/bin/env bash
# Run on a dedicated test emulator after ./test.sh
set -euo pipefail
cd "$(dirname "$0")/.."
BT=${BT:-${ANDROID_HOME}/build-tools/35.0.0}
ANDROID_JAR=${ANDROID_JAR:-${ANDROID_HOME}/platforms/android-35/android.jar}
export PATH="$BT:$PATH"
tmp=$(mktemp -d build/instrument-XXXXXXXX)
mkdir "$tmp/assets"
cp build/split-fixture/input.xapk build/game.apk demo/translations.tsv "$tmp/assets/"
aapt2 link -I "$ANDROID_JAR" --manifest tests/device/AndroidManifest.xml -A "$tmp/assets" -o "$tmp/test.apk"
javac --release 8 -Xlint:-options -encoding UTF-8 -cp "$ANDROID_JAR:build/apksig.jar:build/arsclib.jar" -d "$tmp/classes" src/tr/revanss/{AndroidData,Scanner,Hermes,ReactText,TextFiles,Scan,Unit,Store,Quality,Language,Localize,Repack,GameBuild,SplitMerge,LocalFlow,Installed,DeviceKey}.java tests/GameTest.java tests/device/DeviceRun.java
d8 --min-api 26 --lib "$ANDROID_JAR" --output "$tmp" "$tmp"/classes/tr/revanss/{GameTest,DeviceRun}.class
(cd "$tmp" && zip -q -0 test.apk classes.dex)
zipalign -f 4 "$tmp/test.apk" "$tmp/aligned.apk"
apksigner sign --ks build/debug.jks --ks-pass pass:android --out build/instrument.apk "$tmp/aligned.apk"
if [[ ${1:-} == compile ]]; then exit 0; fi
adb install -r build/revanss.apk
adb install -r build/instrument.apk
bash tests/installed.sh
adb shell am instrument -w tr.revanss.test/tr.revanss.DeviceRun | tee "$tmp/run.log"
grep -q IMPORT_OK "$tmp/run.log"
grep -q BUILD_OK "$tmp/run.log"
adb pull /sdcard/Android/data/tr.revanss/files/merged.apk build/device-merged.apk
apksigner verify --verbose build/device-merged.apk
zipalign -c -P 16 4 build/device-merged.apk
adb install -r build/device-merged.apk
adb pull /sdcard/Android/data/tr.revanss/files/tested.apk build/device-tr.apk
apksigner verify --verbose build/device-tr.apk
zipalign -c -P 16 4 build/device-tr.apk
adb install -r build/device-tr.apk
adb shell am start -W -n tr.revanss.garden/.Garden
