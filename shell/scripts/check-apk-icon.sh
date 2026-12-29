#!/usr/bin/env bash
# Check the packaged application, not just the source manifest: v2.0.3 shipped without an icon.
set -euo pipefail
apk=${1:?usage: check-apk-icon.sh path/to/app.apk}
aapt2=$(find "${ANDROID_HOME:?ANDROID_HOME must point to the Android SDK}/build-tools" -name aapt2 -type f | sort -V | tail -n 1)
[[ -x $aapt2 ]] || { echo "Missing Android build-tools/aapt2" >&2; exit 77; }
badging=$("$aapt2" dump badging "$apk")
icon=$(awk -F"'" '/^application: / {for (i=1; i<NF; i++) if ($i ~ / icon=$/) print $(i+1)}' <<<"$badging")
# AAPT2 shortens resource paths in release builds (e.g. res/BW.xml). Follow the APK reference.
if [[ $icon != res/*.xml ]]; then
  echo "Missing adaptive launcher icon in $apk (application icon: '$icon')" >&2
  exit 1
fi
manifest=$("$aapt2" dump xmltree --file AndroidManifest.xml "$apk")
grep -q ':roundIcon(.*)=@0x' <<<"$manifest" || { echo "Missing roundIcon in $apk" >&2; exit 1; }
tree=$("$aapt2" dump xmltree --file "$icon" "$apk")
for layer in adaptive-icon background foreground monochrome; do
  grep -q "E: $layer " <<<"$tree" || { echo "Missing $layer in $icon" >&2; exit 1; }
done
echo "[apk-icon] PASS $apk: $icon (adaptive, round, monochrome)"
