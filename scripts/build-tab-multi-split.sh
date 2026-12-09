#!/bin/sh
# framework_patched_oneui8_tab.jar for the oneui95-a16 set (unofficial, Tab S8, 2026-12-09): the set's
# framework_patched_oneui8.jar with CoreRune's multi-split flags set on a tablet (switcher/patches/tab_multi_split).
# Needs Java 21, the Android build tools (zipalign) and smali-dexlib2 + guava jars (Gradle's cache has them).
# Usage: scripts/build-tab-multi-split.sh <framework_patched_oneui8.jar> <out.jar>
set -e
[ $# -eq 2 ] || { echo "usage: $0 <framework_patched_oneui8.jar> <out.jar>" >&2; exit 2; }
R=$(cd "$(dirname "$0")/.." && pwd); IN=$1; OUT=$2
BASE=2c0255146b3e2b0268977050674dcf6d0971338e2dd1af247d8048d7297e97cc
[ "$(shasum -a 256 "$IN" | cut -d' ' -f1)" = "$BASE" ] || { echo "$IN is not the set's framework_patched_oneui8.jar" >&2; exit 1; }
SDK=${ANDROID_HOME:-/opt/android-sdk}; BT=$(ls -d "$SDK"/build-tools/* | sort -V | tail -1)
G=${GRADLE_USER_HOME:-$HOME/.gradle}/caches/modules-2/files-2.1
CP=$(find "$G/com.android.tools.smali" -name 'smali-dexlib2-*.jar' | sort | tail -1):$(find "$G/com.google.guava/guava" -name 'guava-3*-jre.jar' | sort | tail -1)
W=$(mktemp -d); trap 'rm -rf "$W"' EXIT
(cd "$W" && unzip -q "$(realpath "$IN")" 'classes*.dex')
for d in "$W"/classes*.dex; do
    n=$(basename "$d")
    rc=0; java -cp "$CP" "$R/switcher/patches/tab_multi_split/TabMultiSplit.java" "$d" "$W/out.dex" || rc=$?
    if [ $rc -eq 0 ]; then
        python3 -I "$R/switcher/patches/tab_multi_split/repack_jar.py" "$IN" "$n" "$W/out.dex" "$W/u.jar"
        "$BT/zipalign" -p -f 4 "$W/u.jar" "$OUT"
        echo "built $OUT ($n patched): $(shasum -a 256 "$OUT" | cut -d' ' -f1)"
        exit 0
    fi
    [ $rc -eq 3 ] || exit 1
done
echo "no dex defines CoreRune" >&2; exit 1
