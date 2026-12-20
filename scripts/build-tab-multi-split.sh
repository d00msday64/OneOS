#!/bin/sh
# framework_patched_oneui8_tab.jar for the oneui95-a16 set (unofficial, Tab S8, 2026-12-09): the set's
# framework_patched_oneui8.jar with two Galaxy Tab patches (switcher/patches/tab_multi_split):
#  - TabMultiSplit: CoreRune's multi-split flags set on a tablet (three apps in split screen)
#  - TabOpticalFp: the in-display fingerprint sensor registered as optical, not ultrasonic (pad8test22)
# Needs Java 21, the Android build tools (zipalign) and smali-dexlib2 + guava jars (Gradle's cache has them).
# Usage: scripts/build-tab-multi-split.sh <framework_patched_oneui8.jar> <out.jar>
set -e
[ $# -eq 2 ] || { echo "usage: $0 <framework_patched_oneui8.jar> <out.jar>" >&2; exit 2; }
R=$(cd "$(dirname "$0")/.." && pwd); IN=$1; OUT=$2
BASE=81306bc88200ae32921220308252d90dc1cc6919ab3f39fbb44a8971da124b40
[ "$(shasum -a 256 "$IN" | cut -d' ' -f1)" = "$BASE" ] || { echo "$IN is not the set's framework_patched_oneui8.jar" >&2; exit 1; }
SDK=${ANDROID_HOME:-/opt/android-sdk}; BT=$(ls -d "$SDK"/build-tools/* | sort -V | tail -1)
G=${GRADLE_USER_HOME:-$HOME/.gradle}/caches/modules-2/files-2.1
CP=$(find "$G/com.android.tools.smali" -name 'smali-dexlib2-*.jar' | sort | tail -1):$(find "$G/com.google.guava/guava" -name 'guava-3*-jre.jar' | sort | tail -1)
P="$R/switcher/patches/tab_multi_split"
W=$(mktemp -d); trap 'rm -rf "$W"' EXIT
(cd "$W" && unzip -q "$(realpath "$IN")" 'classes*.dex')
set --
done_ms=0; done_fp=0
for d in "$W"/classes*.dex; do
    n=$(basename "$d"); cur=$d; i=0
    for patch in TabMultiSplit TabOpticalFp; do
        i=$((i + 1)); rc=0
        java -cp "$CP" "$P/$patch.java" "$cur" "$W/$n.$i" || rc=$?
        if [ $rc -eq 0 ]; then
            cur="$W/$n.$i"
            [ $patch = TabMultiSplit ] && done_ms=$((done_ms + 1)) || done_fp=$((done_fp + 1))
        elif [ $rc -ne 3 ]; then exit 1; fi
    done
    [ "$cur" = "$d" ] || set -- "$@" "$n" "$cur"
done
[ $done_ms -eq 1 ] || { echo "CoreRune patched in $done_ms dex files, expected 1" >&2; exit 1; }
[ $done_fp -eq 1 ] || { echo "HidlFingerprintSensorConfig patched in $done_fp dex files, expected 1" >&2; exit 1; }
python3 -I "$P/repack_jar.py" "$IN" "$W/u.jar" "$@"
"$BT/zipalign" -p -f 4 "$W/u.jar" "$OUT"
echo "built $OUT: $(shasum -a 256 "$OUT" | cut -d' ' -f1)"
