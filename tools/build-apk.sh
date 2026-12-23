#!/bin/bash
# Builds Bayan without Gradle: aapt2 -> javac -> d8 -> zipalign -> apksigner.
#
# The signing key is NOT in this repository. Point the script at it:
#
#   BAYAN_KEYSTORE=/path/to/bayan-release.jks BAYAN_KEYSTORE_PASS=... \
#     bash tools/build-apk.sh Bayan-1.2.apk
#
# Optional: ANDROID_SDK, VERSION_CODE, VERSION_NAME, BAYAN_KEY_ALIAS.
set -e
cd "$(dirname "$0")/.."
ROOT="$PWD"
SDK="${ANDROID_SDK:-/usr/lib/android-sdk}"
BT="$SDK/build-tools/35.0.0"
JAR="$SDK/platforms/android-35/android.jar"
OUT="$ROOT/build"
APK="${1:-$ROOT/Bayan-1.2.apk}"
VERSION_CODE="${VERSION_CODE:-3}"
VERSION_NAME="${VERSION_NAME:-1.2}"
KEYSTORE="${BAYAN_KEYSTORE:?set BAYAN_KEYSTORE to the signing keystore}"
KEY_ALIAS="${BAYAN_KEY_ALIAS:-bayan}"
: "${BAYAN_KEYSTORE_PASS:?set BAYAN_KEYSTORE_PASS to the keystore password}"

rm -rf "$OUT"
mkdir -p "$OUT/gen" "$OUT/classes" "$OUT/res" "$OUT/dex"

# 1. resources
"$BT/aapt2" compile --dir app/src/main/res -o "$OUT/res.zip"

# 2. manifest (aapt2 wants the package attribute on the manifest)
sed 's|<manifest xmlns:android="http://schemas.android.com/apk/res/android">|<manifest xmlns:android="http://schemas.android.com/apk/res/android" package="com.ahmed.bayan">|' \
  app/src/main/AndroidManifest.xml > "$OUT/AndroidManifest.xml"

"$BT/aapt2" link -o "$OUT/base.apk" -I "$JAR" \
  --manifest "$OUT/AndroidManifest.xml" --java "$OUT/gen" \
  --min-sdk-version 26 --target-sdk-version 35 \
  --version-code "$VERSION_CODE" --version-name "$VERSION_NAME" "$OUT/res.zip"

# 3. java
find app/src/main/java "$OUT/gen" -name '*.java' > "$OUT/sources.txt"
javac -source 11 -target 11 -Xlint:-options -cp "$JAR" -d "$OUT/classes" @"$OUT/sources.txt"

# 4. dex
"$BT/d8" --min-api 26 --lib "$JAR" --output "$OUT/dex" $(find "$OUT/classes" -name '*.class')

# 5. package + align + sign
cp "$OUT/base.apk" "$OUT/unaligned.apk"
(cd "$OUT/dex" && "$BT/aapt" add "$OUT/unaligned.apk" classes.dex >/dev/null)
"$BT/zipalign" -f 4 "$OUT/unaligned.apk" "$OUT/aligned.apk"
BAYAN_KEYSTORE_PASS="$BAYAN_KEYSTORE_PASS" "$BT/apksigner" sign \
  --ks "$KEYSTORE" --ks-key-alias "$KEY_ALIAS" \
  --ks-pass env:BAYAN_KEYSTORE_PASS --key-pass env:BAYAN_KEYSTORE_PASS \
  --out "$APK" "$OUT/aligned.apk"
"$BT/apksigner" verify "$APK"
echo "BUILT $APK"
