#!/usr/bin/env bash
# Stills of exact moments, frozen by the debug hook. Usage: tools/lock-stills.sh OUT_DIR PREFIX [idle|wrong|slide|line|turn|open ...]
set -uo pipefail
here="$(cd "$(dirname "$0")/.." && pwd)"
export PATH="$PATH:$HOME/Library/Android/sdk/platform-tools"
"$here/tools/emulator.sh" free || exit 1
export ANDROID_SERIAL="$("$here/tools/emulator.sh" serial)"
out="$1"; pre="$2"; shift 2; mkdir -p "$out"
set_() { adb shell "setprop debug.conceptlab '$1${EXTRA:+,$EXTRA}'"; }
fresh() { adb logcat -c; adb shell am force-stop com.conceptlab.app; set_ "x=1"; adb shell am start -n com.conceptlab.app/.platform.LaunchActivity >/dev/null
  for _ in $(seq 1 60); do adb logcat -d -s ConceptLab | grep -q "lock built" && break; sleep 1; done; sleep 2; }
at() { fresh; set_ "tap=$1#$RANDOM,hold=$2"; for _ in $(seq 1 30); do adb logcat -d -s ConceptLab | grep -q "phase ${2%%:*}" && break; sleep 0.5; done; sleep "${3:-3}"; "$here/tools/lock-shot.sh" "$out/$pre-$4.png"; }
for s in "$@"; do case "$s" in
  idle) fresh; "$here/tools/lock-shot.sh" "$out/$pre-idle.png" ;;
  slide) at steel SLIDING_IN:1.15 3 slide ;;
  wrong) at steel REFUSED:0.24 3 wrong ;;
  run) at gold LINING_UP:0.62 4 run ;;
  line) at gold LINING_UP:1.45 4 line ;;
  turn) at gold TURNING:0.55 4 turn ;;
  open) at gold OPEN:1.5 5 open ;;
esac; done
set_ "x=1"
