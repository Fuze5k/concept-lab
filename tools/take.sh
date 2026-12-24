#!/usr/bin/env bash
# One take for the clip: a visit to the table, all of it by the emulator's own pointer. Usage: tools/take.sh OUT.mp4 [slow] [lock engine zipper bicycle]
# slow = 4 runs the scene at a quarter of its speed, for a Mac that is too busy to film smoothly; make-clip.py plays it back at 1x.
set -uo pipefail
here="$(cd "$(dirname "$0")/.." && pwd)"
export PATH="$PATH:$HOME/Library/Android/sdk/platform-tools"
"$here/tools/emulator.sh" free || exit 1
export ANDROID_SERIAL="$("$here/tools/emulator.sh" serial)"
out="$1"; slow="${2:-1}"; shift; shift; visit="${*:-lock engine zipper bicycle}"
adb shell setprop debug.conceptlab "log=1,speed=$(python3 -c "print(1/$slow)")"
adb shell am force-stop com.conceptlab.app; adb logcat -c
adb shell am start -n com.conceptlab.app/.platform.LaunchActivity >/dev/null
for _ in $(seq 1 90); do adb logcat -d -s ConceptLab | grep -q "room built" && break; sleep 1; done
sleep 4
hand="$here/tools/hand.py"
play() {
  t() { sleep "$(python3 -c "print($1*$slow)")"; }
  count() { adb logcat -d -s ConceptLab | grep -c "$1"; }
  # waits until the app has said something once more than before
  heard() { for _ in $(seq 1 "${3:-300}"); do [ "$(count "$1")" -gt "$2" ] && return 0; sleep 0.15; done; return 1; }
  # a pointer that has rested only wakes up at its first click, so click until the app has heard it
  click() { local n; n=$(count "$2"); for _ in 1 2 3 4; do python3 "$hand" tap "$1" >/dev/null; for _ in 1 2 3 4 5 6 7 8; do [ "$(count "$2")" -gt "$n" ] && return; sleep 0.15; done; done; echo "not heard: $1"; }
  # the card's buttons go by their names: where they stand depends on the text above them
  press() { local n; n=$(count "$2"); for _ in 1 2 3; do "$here/../.tools/node_modules/.bin/pico-cli" interact act --package com.conceptlab.app --device "$ANDROID_SERIAL" --action click --text "$1" --format json >/dev/null 2>&1; heard "$2" "$n" 8 && return; done; echo "not pressed: $1"; }
  # the hand slows down with the scene
  pull() { python3 "$hand" drag "$1" "$2" "$3" "$4" "$(python3 -c "print($5*$slow)")" >/dev/null; }
  adb shell setprop debug.conceptlab "log=1,speed=$(python3 -c "print(1/$slow)"),mark=1"; heard "ConceptLab: mark" 0; t 3
  for place in $visit; do
    case $place in
      lock) click shelf_lock "on stage: lock"; t 1.6; click key_steel "tap on key_steel"; heard "card It will not turn" 0; t 2.2
        click key_gold "tap on key_gold"; heard "card Now turn it" 0; t 0.4; pull bow 0 -0.13 0.03 1.4; heard "card Open" 0; t 3.4; press "Put it back" "on stage: library" ;;
      engine) click shelf_engine "on stage: engine"; t 1.8; click dial_power "tap on dial_power"; heard "sound fire" 0; t 2.6
        pull wheel_right -0.06 -0.20 0 1.6; t 0.6; pull wheel_right -0.06 -0.20 0 1.4; t 1.6; click dial_exhaust "tap on dial_exhaust"; t 3; press "Put it back" "on stage: library" ;;
      zipper) click shelf_zipper "on stage: zipper"; t 2; pull pull 0 0.24 0 2.6; t 1; pull 0,1.74,-0.98 0 -0.17 0 1.8; t 0.8; press "Put it back" "on stage: library" ;;
      bicycle) click shelf_bicycle "on stage: bicycle"; t 2.4; pull crank 0.12 0.16 0 1.6; t 1.2; press Next "card 2"; t 3; press Next "card 3"; t 3.4 ;;
    esac
    t 1.4
  done
}
export -f play; export hand here slow visit
"$here/tools/record.sh" "$out" bash -c play
grep -E "tap|stage|card|fps" "${out%.mp4}.log" | cut -c1-110
echo "slow=$slow" >>"${out%.mp4}.log"
