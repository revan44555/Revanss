#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
BT=${BT:-${ANDROID_HOME}/build-tools/35.0.0}
ANDROID_JAR=${ANDROID_JAR:-${ANDROID_HOME}/platforms/android-35/android.jar}
export PATH="$BT:$PATH"
if [[ ! -f build/apksig.jar || ! -f build/arsclib.jar || ! -f build/debug.jks ]]; then ./build.sh; fi
tmp=build/split-fixture
classes=$(mktemp -d build/split-classes-XXXXXXXX)
mkdir -p "$tmp"/{res/values,res/values-de,res/drawable-hdpi,lib/x86,assets,classes,variant}
cp="build/apksig.jar:build/arsclib.jar"
if [[ -n "${CORE_CLASSES:-}" ]]; then
    cp="$cp:$CORE_CLASSES"
    javac -encoding UTF-8 --release 8 -Xlint:-options -cp "$cp" -d "$classes" src/tr/revanss/SplitMerge.java tests/SplitTest.java
else
    javac -encoding UTF-8 --release 8 -Xlint:-options -sourcepath src -cp "$cp" -d "$classes" tests/SplitTest.java
fi
(
cd "$tmp"
cat > AndroidManifest.xml <<'XML'
<manifest xmlns:android="http://schemas.android.com/apk/res/android" package="tr.revanss.fixture" android:versionCode="37" android:versionName="1.2" android:requiredSplitTypes="base__abi">
 <uses-sdk android:minSdkVersion="26" android:targetSdkVersion="35"/>
 <application android:label="@string/title" android:hasCode="false" android:isSplitRequired="true">
  <meta-data android:name="com.android.vending.splits.required" android:value="true"/>
  <meta-data android:name="tr.revanss.keep" android:value="true"/>
 </application>
</manifest>
XML
echo '<resources><string name="title">Play game</string></resources>' >res/values/text.xml
echo '<resources><string name="title">Spielen</string></resources>' >res/values-de/text.xml
echo '<shape xmlns:android="http://schemas.android.com/apk/res/android" android:shape="oval"/>' >res/drawable-hdpi/circle.xml
aapt2 compile --dir res -o resources.zip
aapt2 link --manifest AndroidManifest.xml -I "$ANDROID_JAR" --split raw-de.apk:de --split raw-hdpi.apk:hdpi -o raw-base.apk resources.zip
echo 'Deutsch' > assets/language.txt
zip -q raw-de.apk assets/language.txt
echo 'Native path fixture only' > lib/x86/libfixture.so
echo 'Unexpected code entry fixture' >classes.dex
variant() {
  printf '<manifest xmlns:android="http://schemas.android.com/apk/res/android" package="%s" android:versionCode="%s" split="config.%s" android:splitTypes="base__abi"><application android:hasCode="false"/></manifest>' "$2" "$3" "${1/-/_}" > variant/AndroidManifest.xml
  if [[ "$1" == abi ]]; then sed -i 's|<application android:hasCode="false"/>|<application><meta-data android:name="com.android.vending.derived.apk.id" android:value="1"/></application>|' variant/AndroidManifest.xml; fi
  aapt2 link --manifest variant/AndroidManifest.xml -I "$ANDROID_JAR" -o "raw-$1.apk"
  zip -q "raw-$1.apk" "$4"
}
variant abi tr.revanss.fixture 37 lib/x86/libfixture.so
variant other-version tr.revanss.fixture 38 lib/x86/libfixture.so
variant other-package tr.revanss.another 37 lib/x86/libfixture.so
variant conflict tr.revanss.fixture 37 assets/language.txt
variant code tr.revanss.fixture 37 classes.dex
echo test > assets/story.txt
echo subtitle > assets/subtitle.txt
module() {
  printf '<manifest xmlns:android="http://schemas.android.com/apk/res/android" package="tr.revanss.fixture" android:versionCode="37" split="%s" %s><application android:hasCode="false"/></manifest>' "$1" "$2" > variant/AndroidManifest.xml
  aapt2 link --manifest variant/AndroidManifest.xml -I "$ANDROID_JAR" -o "raw-$1.apk"
  zip -q "raw-$1.apk" "$3"
}
module story 'android:isFeatureSplit="true"' assets/story.txt
module story.config.tr 'configForSplit="story"' assets/subtitle.txt
module extra 'android:isFeatureSplit="true"' classes.dex
module config.es 'configForSplit="base"' assets/subtitle.txt
for part in base de hdpi abi other-version other-package conflict code story story.config.tr extra config.es; do
  apksigner sign --min-sdk-version 26 --ks ../debug.jks --ks-pass pass:android --out "$part.apk" "raw-$part.apk"
done
if [[ ! -f other.jks ]]; then
  keytool -genkeypair -keystore other.jks -alias other -keyalg RSA -storepass android -keypass android -dname 'CN=Fixture' -validity 365
fi
apksigner sign --min-sdk-version 26 --ks other.jks --ks-pass pass:android --out other-signer.apk raw-de.apk
)
java -ea -cp "$classes:$cp" tr.revanss.SplitTest "$tmp"
aapt2 dump resources "$tmp/merged.apk" > "$tmp/table.txt"
aapt2 dump xmltree "$tmp/merged.apk" --file AndroidManifest.xml > "$tmp/manifest.txt"
grep -F '(de) "Spielen"' "$tmp/table.txt"
grep -F '(hdpi) (file) res/drawable-hdpi-v4/circle.xml' "$tmp/table.txt"
grep -F 'tr.revanss.keep' "$tmp/manifest.txt"
if grep -E 'isSplitRequired|requiredSplitTypes|vending.splits' "$tmp/manifest.txt"; then exit 1; fi
apksigner verify --verbose "$tmp/merged-tr.apk"
zipalign -c -P 16 4 "$tmp/merged-tr.apk"
aapt2 dump resources "$tmp/merged-tr.apk" > "$tmp/translated.txt"
grep -F '(tr) "Oyuna başla"' "$tmp/translated.txt"
grep -F '(de) "Spielen"' "$tmp/translated.txt"
apksigner verify --verbose "$tmp/merged-signed.apk"
zipalign -c -P 16 4 "$tmp/merged-signed.apk"
