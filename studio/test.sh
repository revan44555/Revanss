#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")"
BT=${BT:-${ANDROID_HOME}/build-tools/35.0.0}
ANDROID_JAR=${ANDROID_JAR:-${ANDROID_HOME}/platforms/android-35/android.jar}
export PATH="$BT:$PATH"
./build.sh
work=$(mktemp -d build/test-XXXXXXXX)
mkdir -p "$work"/{values,values-tr}
javac -encoding UTF-8 --release 8 -Xlint:-options -cp build/apksig.jar:build/arsclib.jar -d "$work/classes" src/tr/revanss/{AndroidData,Scanner,Hermes,ReactText,TextFiles,Scan,Unit,Store,Quality,Translation,MemoryReader,Export,Terminology,Language,Localize,Repack,GameBuild,LocalFlow,SplitMerge}.java tests/*.java
run_test() { java -ea -cp "build/apksig.jar:build/arsclib.jar:$work/classes" "tr.revanss.$@"; }
run_test ScannerTest build/revanss.apk
run_test TerminologyTest
run_test TranslationTest
run_test HermesTest
run_test HermesWriteTest
run_test ReactTextTest
run_test ExportTest "$work/values-tr/check.xml"
aapt2 compile "$work/values-tr/check.xml" -o "$work"
echo '<resources><string name="score">Score: %1$d</string></resources>' > "$work/values/score.xml"
aapt2 compile --dir res -o "$work/base.zip"
aapt2 compile "$work/values/score.xml" -o "$work"
aapt2 link -I "$ANDROID_JAR" --manifest AndroidManifest.xml -o "$work/input.apk" "$work/base.zip" "$work/values_score.arsc.flat"
run_test WorkflowTest "$work"
unzip -p "$work/TR.zip" res/values-tr/revanss.xml > "$work/values-tr/output.xml"
aapt2 compile "$work/values-tr/output.xml" -o "$work"
aapt2 link -I "$ANDROID_JAR" --manifest AndroidManifest.xml -o "$work/localized.apk" "$work/base.zip" "$work/values_score.arsc.flat" "$work/values-tr_output.arsc.flat"
aapt2 dump resources "$work/localized.apk" | grep -F 'Puan: %1$d'
bash tests/scan-apk.sh
run_test LocalizeTest "$work/input.apk" "$work/tr-test.apk"
aapt2 dump resources "$work/tr-test.apk" | grep -F 'Yeni Puan: %1$d'
run_test RepackTest build/revanss.apk "$work/repacked.apk"
zipalign -c -P 16 4 "$work/repacked.apk"
bash demo/build.sh
if [[ ! -f build/local.p12 ]]; then
    keytool -genkeypair -keystore build/local.p12 -storetype PKCS12 -alias local -storepass android -dname 'CN=Revanss Local Test' -keyalg RSA -keysize 2048 -validity 10000
fi
mkdir -p "$work/assets"
echo '{"text":"Open the door","id":42}' > "$work/assets/dialogue.json"
cp build/game.apk "$work/story.apk"
(cd "$work" && zip -q story.apk assets/dialogue.json)
run_test GameTest build/local.p12 "$work/story.apk"
run_test BuildIntegrationTest build/local.p12 "$work"
run_test LocalFlowTest
CORE_CLASSES="$work/classes" bash tests/splits.sh
bash tests/code-module.sh
zipalign -c -P 16 4 build/game-tr.apk
apksigner verify -v build/game-tr.apk
aapt2 dump resources build/game-tr.apk > "$work/game-table"
while IFS=$'\t' read -r key translation; do
    grep -Fq "(tr) \"$translation\"" "$work/game-table"
done < demo/translations.tsv
echo 'Game translations OK'
