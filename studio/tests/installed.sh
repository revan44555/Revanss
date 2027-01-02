#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
export PATH="${BT:-$ANDROID_HOME/build-tools/35.0.0}:$PATH"
tmp=$(mktemp -d build/installed-XXXXXXXX)
mkdir -p "$tmp/res/values" "$tmp/res/values-de"
echo '<resources><string name="title">Play game</string></resources>' >"$tmp/res/values/a.xml"
echo '<resources><string name="title">Spielen</string></resources>' >"$tmp/res/values-de/a.xml"
cat >"$tmp/AndroidManifest.xml" <<'XML'
<manifest xmlns:android="http://schemas.android.com/apk/res/android" package="tr.revanss.installed" android:versionCode="1">
<uses-sdk android:minSdkVersion="26" android:targetSdkVersion="35"/>
<application android:hasCode="false" android:appCategory="game" android:label="@string/title">
<activity android:name="android.app.Activity" android:exported="true">
<intent-filter><action android:name="android.intent.action.MAIN"/><category android:name="android.intent.category.LAUNCHER"/></intent-filter>
</activity></application></manifest>
XML
aapt2 compile --dir "$tmp/res" -o "$tmp/res.zip"
aapt2 link --manifest "$tmp/AndroidManifest.xml" -I "${ANDROID_JAR:-$ANDROID_HOME/platforms/android-35/android.jar}" --split "$tmp/de.apk:de" -o "$tmp/base.apk" "$tmp/res.zip"
mkdir -p "$tmp/feature/assets"
echo 'asset' > "$tmp/feature/assets/episode.txt"
cat >"$tmp/feature/AndroidManifest.xml" <<'XML'
<manifest xmlns:android="http://schemas.android.com/apk/res/android" package="tr.revanss.installed" android:versionCode="1" split="episode" android:isFeatureSplit="true">
<application android:hasCode="false"/>
</manifest>
XML
aapt2 link --manifest "$tmp/feature/AndroidManifest.xml" -A "$tmp/feature/assets" -I "${ANDROID_JAR:-$ANDROID_HOME/platforms/android-35/android.jar}" -o "$tmp/episode.apk"
for file in base de episode; do
  apksigner sign --ks build/debug.jks --ks-pass pass:android "$tmp/$file.apk"
done
adb install-multiple -r "$tmp/base.apk" "$tmp/de.apk" "$tmp/episode.apk"
