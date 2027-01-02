#!/usr/bin/env bash
# Run after demo/build.sh. Use an actual D8 payload and an overlapping copy.
set -euo pipefail
cd "$(dirname "$0")/.."
export PATH="${BT:-$ANDROID_HOME/build-tools/35.0.0}:$PATH"
ANDROID_JAR=${ANDROID_JAR:-$ANDROID_HOME/platforms/android-35/android.jar}
work=$(mktemp -d build/module-XXXXXXXX)
mkdir "$work"/{classes,story,duplicate}
echo 'package tr.revanss.garden; public final class Episode { public static int number(){return 2;} }' > "$work/Episode.java"
javac --release 8 -Xlint:-options -d "$work/classes" "$work/Episode.java"
d8 --min-api 26 --lib "$ANDROID_JAR" --output "$work/story" "$work/classes/tr/revanss/garden/Episode.class"
unzip -p build/game.apk classes.dex > "$work/duplicate/classes.dex"
for module in story duplicate; do
  cat >"$work/AndroidManifest.xml" <<XML
<manifest xmlns:android="http://schemas.android.com/apk/res/android" package="tr.revanss.garden" android:versionCode="1" split="$module" android:isFeatureSplit="true">
<application android:hasCode="true"/></manifest>
XML
  aapt2 link -I "$ANDROID_JAR" --manifest "$work/AndroidManifest.xml" -o "$work/$module.apk"
  (cd "$work/$module" && zip -q "../$module.apk" classes.dex)
  apksigner sign --min-sdk-version 26 --ks build/debug.jks --ks-pass pass:android "$work/$module.apk"
done
cp=build/apksig.jar:build/arsclib.jar
javac --release 8 -Xlint:-options -encoding UTF-8 -sourcepath src -cp "$cp" -d "$work/classes" tests/CodeModuleTest.java
java -ea -cp "$cp:$work/classes" tr.revanss.CodeModuleTest "$work"
apksigner verify "$work/merged.apk"
zipalign -c -P 16 4 "$work/merged.apk"
cmp "$work/duplicate/classes.dex" <(unzip -p "$work/merged.apk" classes.dex)
cmp "$work/story/classes.dex" <(unzip -p "$work/merged.apk" classes2.dex)
echo "CodeModuleTest OK"
