#!/usr/bin/env bash
# Build a controlled aapt2 fixture without installing or executing any APK.
set -euo pipefail
cd "$(dirname "$0")/.."
BT=${BT:-${ANDROID_HOME}/build-tools/35.0.0}
ANDROID_JAR=${ANDROID_JAR:-${ANDROID_HOME}/platforms/android-35/android.jar}
mkdir -p build
tmp=$(mktemp -d build/scan-XXXXXXXX)
mkdir -p "$tmp"/res/{values,values-tr,layout}
cat >"$tmp/AndroidManifest.xml" <<'XML'
<manifest xmlns:android="http://schemas.android.com/apk/res/android" package="tr.revanss">
    <uses-sdk android:minSdkVersion="26" android:targetSdkVersion="35"/>
    <application android:label="@string/title"/>
</manifest>
XML
cat >"$tmp/res/values/strings.xml" <<'XML'
<resources>
    <string name="title">Revanss Studio</string>
    <string name="play">Play game</string>
    <string name="score">%1$d points</string>
    <string name="rich"><b>Bold</b> headline</string>
    <string name="reference">@string/play</string>
    <string-array name="items"><item>Fire</item><item>Earth</item></string-array>
    <plurals name="cost"><item quantity="other">%d gems</item></plurals>
    <string name="emoji">Rocket 🚀</string>
    <string name="nonlatin">こんにちは</string>
</resources>
XML
cat >"$tmp/res/values-tr/strings.xml" <<'XML'
<resources><string name="title">Türkçe</string></resources>
XML
cat >"$tmp/res/layout/example.xml" <<'XML'
<TextView xmlns:android="http://schemas.android.com/apk/res/android" android:text="Start here" android:hint="Enter name"/>
XML
"$BT/aapt2" compile --dir "$tmp/res" -o "$tmp/resources.zip"
"$BT/aapt2" link -I "$ANDROID_JAR" --manifest "$tmp/AndroidManifest.xml" -o "$tmp/test.apk" "$tmp/resources.zip"
javac -encoding UTF-8 --release 8 -Xlint:-options -d "$tmp/classes" src/tr/revanss/{Scanner,Hermes,ReactText,TextFiles,AndroidData,Scan,Unit,Quality}.java tests/ScannerTest.java
java -cp "$tmp/classes" tr.revanss.ScannerTest "$tmp/test.apk" fixture
