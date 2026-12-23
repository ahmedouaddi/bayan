#!/bin/bash
# Hard check on a built APK: the accessibility service must point at its config.
# Fails the build when the meta-data resource is missing or resolves to nothing,
# which is the one packaging fault that hides the service from Settings.
set -e
APK="${1:?usage: tools/check-apk.sh path/to/Bayan.apk}"
SDK="${ANDROID_SDK:-/usr/lib/android-sdk}"
BT="$SDK/build-tools/35.0.0"

ID=$("$BT/aapt2" dump xmltree --file AndroidManifest.xml "$APK" \
  | grep -A3 'android:name(0x01010003)="android.accessibilityservice"' \
  | grep -o 'resource(0x01010025)=@0x[0-9a-fA-F]*' | head -1 | sed 's/.*@//')

if [ -z "$ID" ] || [ "$ID" = "0x0" ]; then
  echo "FAIL: meta-data android.accessibilityservice has no resource in $APK"
  exit 1
fi

if ! "$BT/aapt2" dump resources "$APK" | grep -qi "accessibility_service_config"; then
  echo "FAIL: xml/accessibility_service_config is not in the resource table of $APK"
  exit 1
fi

# Gradle renames resource files, so read the real path out of the table.
FILE=$("$BT/aapt2" dump resources "$APK" | grep -A2 "xml/accessibility_service_config" \
  | grep -o 'res/[^ ]*' | head -1)
if [ -z "$FILE" ]; then
  echo "FAIL: cannot find the config file name in $APK"
  exit 1
fi
if ! "$BT/aapt2" dump xmltree --file "$FILE" "$APK" | grep -q "accessibility-service"; then
  echo "FAIL: the config resource cannot be read back from $APK ($FILE)"
  exit 1
fi

echo "OK: android.accessibilityservice -> $ID, config present and readable"
