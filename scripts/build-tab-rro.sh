#!/bin/sh
# Builds one of the Galaxy Tab One UI 9.5 overlays (static RROs with no code) the way
# build-tab-s9-fe-brightness-rro.sh does: switcher/overlays/<dir> -> switcher/assets/<name>.apk.
# Usage: scripts/build-tab-rro.sh <overlay dir name> <asset name>
#   scripts/build-tab-rro.sh tab_desktop OneOSTabDesktop
#   scripts/build-tab-rro.sh tab_settings OneOSTabSettings
#   scripts/build-tab-rro.sh tab_no_cutout OneOSTabNoCutout
#   scripts/build-tab-rro.sh tab_no_aod OneOSTabNoAod
#   scripts/build-tab-rro.sh tab_s8_lcd_brightness OneOSTabS8LcdBrightness
#   scripts/build-tab-rro.sh tab_s8u_fingerprint OneOSTabS8uFingerprint
set -e
[ $# -eq 2 ] || { echo "usage: $0 <overlay dir> <asset name>" >&2; exit 2; }
R=$(cd "$(dirname "$0")/.." && pwd); OUT="$R/switcher/assets/$2.apk"
SDK=${ANDROID_HOME:-/opt/android-sdk}; BT=$(ls -d "$SDK"/build-tools/* | sort -V | tail -1)
AJ=$(ls "$SDK"/platforms/*/android.jar | sort -V | tail -1)
RRO=$R/switcher/overlays/$1; W=$(mktemp -d); trap 'rm -rf "$W"' EXIT
[ -f "$RRO/AndroidManifest.xml" ] || { echo "no overlay at $RRO" >&2; exit 2; }
"$BT/aapt2" compile --dir "$RRO/res" -o "$W/res.zip"
"$BT/aapt2" link -o "$W/u.apk" -I "$AJ" --manifest "$RRO/AndroidManifest.xml" --min-sdk-version 35 --target-sdk-version 36 "$W/res.zip"
"$BT/zipalign" -p -f 4 "$W/u.apk" "$W/a.apk"
"$BT/apksigner" sign --ks "${KEYSTORE:-$HOME/.android/debug.keystore}" --ks-pass pass:android --ks-key-alias androiddebugkey --key-pass pass:android --out "$OUT" "$W/a.apk"
rm -f "$OUT.idsig"
echo "built $OUT"
