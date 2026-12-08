#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
: "${ANDROID_JAR:?Set ANDROID_JAR to the Android platform jar}"
: "${ANDROID_BUILD_TOOLS:?Set ANDROID_BUILD_TOOLS to the build-tools directory}"
: "${AMS_ANDROID_KEYSTORE:?Set AMS_ANDROID_KEYSTORE to the signing keystore}"
: "${AMS_ANDROID_STOREPASS:?Set AMS_ANDROID_STOREPASS to the keystore password}"
out="${1:-dist/android}"
mkdir -p "$out"
out="$(cd "$out" && pwd)"
work="$(mktemp -d)"
trap 'rm -rf "$work"' EXIT
mkdir -p "$work/assets" "$work/classes" "$work/dex"
npm run build
cp index.html "$work/assets/"
"$ANDROID_BUILD_TOOLS/aapt2" compile --dir android/res -o "$work/resources.zip"
"$ANDROID_BUILD_TOOLS/aapt2" link -I "$ANDROID_JAR" --manifest android/AndroidManifest.xml \
  -A "$work/assets" "$work/resources.zip" -o "$work/resources.apk"
if [[ -n "${ANDROID_ECJ_JAR:-}" ]]; then
  java -jar "$ANDROID_ECJ_JAR" -1.8 -classpath "$ANDROID_JAR" -d "$work/classes" android/src/MainActivity.java
else
  javac --release 8 -classpath "$ANDROID_JAR" -d "$work/classes" android/src/MainActivity.java
fi
(cd "$work/classes" && zip -qr "$work/classes.jar" .)
"$ANDROID_BUILD_TOOLS/d8" --min-api 29 --lib "$ANDROID_JAR" --output "$work/dex" "$work/classes.jar"
(cd "$work/dex" && zip -q "$work/resources.apk" classes.dex)
"$ANDROID_BUILD_TOOLS/zipalign" -f 4 "$work/resources.apk" "$work/aligned.apk"
"$ANDROID_BUILD_TOOLS/apksigner" sign --ks "$AMS_ANDROID_KEYSTORE" --ks-pass env:AMS_ANDROID_STOREPASS \
  --out "$out/AMS.apk" "$work/aligned.apk"
"$ANDROID_BUILD_TOOLS/apksigner" verify "$out/AMS.apk"
