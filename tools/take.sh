#!/usr/bin/env bash
# One take for the clip: a visit to the table, all of it by the emulator's own pointer. Usage: tools/take.sh OUT.mp4 [slow] [lock engine watch steam windmill musicbox gearbox sewing table]
# slow = 4 runs the scene at a quarter of its speed, for a Mac that is too busy to film smoothly; make-clip.py plays it back at 1x.
set -uo pipefail
here="$(cd "$(dirname "$0")/.." && pwd)"
export PATH="$PATH:$HOME/Library/Android/sdk/platform-tools"
"$here/tools/emulator.sh" free || exit 1
export ANDROID_SERIAL="$("$here/tools/emulator.sh" serial)"
out="$1"; slow="${2:-1}"; shift; shift; visit="${*:-lock engine watch}"
PROP="log=1,speed=$(python3 -c "print(1/$slow)")" "$here/tools/open-app.sh" || exit 1
for _ in $(seq 1 240); do adb logcat -d -s ConceptLab | grep -q "room built" && break; sleep 1; done
sleep 4
# the recorder empties the log, so the places of the things are kept here
export SHELF="$(adb logcat -d -s ConceptLab | grep ': shelf ' | tail -1 | sed 's/.*: shelf //')"
hand="$here/tools/hand.py"
play() {
  t() { sleep "$(python3 -c "print($1*$slow)")"; }
  count() { adb logcat -d -s ConceptLab | grep -c "$1"; }
  # waits until the app has said something once more than before
  heard() { for _ in $(seq 1 "${3:-300}"); do [ "$(count "$1")" -gt "$2" ] && return 0; sleep 0.15; done; return 1; }
  # a pointer that has rested only wakes up at its first click, so click until the app has heard it
  click() { local n; n=$(count "$2"); for _ in 1 2 3 4; do python3 "$hand" tap "$1" >/dev/null; for _ in $(seq 1 30); do [ "$(count "$2")" -gt "$n" ] && return; sleep 0.15; done; done; echo "not heard: $1"; exit 1; }
  # the card's buttons go by their names: where they stand depends on the text above them
  press() { local n; n=$(count "$2"); for _ in 1 2 3; do "$here/../.tools/node_modules/.bin/pico-cli" interact act --package com.conceptlab.app --device "$ANDROID_SERIAL" --action click --text "$1" --format json >/dev/null 2>&1; heard "$2" "$n" 40 && return; done; echo "not pressed: $1"; }
  # the hand slows down with the scene; the emulator takes no drag of more than ten seconds
  # and is tried again when the app has not felt it
  drag() { local n; n=$(count "drag from"); for _ in 1 2 3; do python3 "$hand" "$@" >/dev/null; heard "drag from" "$n" 40 && return; done; echo "not felt: $*"; exit 1; }
  pull() { drag drag "$1" "$2" "$3" "$4" "$(python3 -c "print(min(9.4,$5*$slow))")"; }
  turn() { drag turn "$1" "$2" "$3" "$4" "$(python3 -c "print(min(9.4,$5*$slow))")"; }
  adb shell setprop debug.conceptlab "log=1,speed=$(python3 -c "print(1/$slow)"),mark=1"; heard "ConceptLab: mark" 0; t 3
  for place in $visit; do
    case $place in
      lock) click shelf_lock "on stage: lock"; heard "card Your turn" 0 900; t 1.2; click key_steel "tap on key_steel"; heard "card It will not turn" 0; t 2.2
        click key_gold "tap on key_gold"; heard "card Now turn it" 0; t 0.4; pull bow 0 -0.13 0.03 1.4; heard "card Open" 0; t 3.4; press "Back to the table" "on stage: library" ;;
      engine) click shelf_engine "on stage: engine"; t 6; click base "tap on base"; t 4; click base "tap on base"; t 2.4; click dial_power "tap on dial_power"; t 2.6; click dial_exhaust "tap on dial_exhaust"; t 2.4
        press "Let it run" "card"; t 1.2; press "Stop it" "card Stopped"; t 1.6; turn wheel_top 0 1.451 330 2.6; turn wheel_top 0 1.451 330 2.2; turn wheel_top 0 1.451 200 1.6; heard "sound start" 0; t 4; press "Back to the table" "on stage: library" ;;
      watch) click shelf_watch "on stage: watch"; heard "card It has run down" 0 900; t 1.4; turn key_top -0.1575 1.488 300 2.2; turn key_top -0.1575 1.488 200 1.5; heard "card It ticks" 0; t 3.2
        turn balance_right 0.1752 1.6307 -150 2; t 0.8; click balance "tap on watch_balance"; t 2.4; click balance "tap on watch_balance"; t 2; press "Back to the table" "on stage: library" ;;
      steam) click shelf_steam-locomotive-drive "on stage: steam"; t 5; turn mm:-40,142,-6 -40 92 400 3.6; t 1.5; press "Follow the force" "card null"; t 5; press "Part by part" "card Steam pushes"; t 3; press "Next step" "card Straight"; t 3; press "Back to the table" "on stage: library" ;;
      windmill) click shelf_windmill-flour "on stage: windmill"; t 6; turn mm:-50,420,88 -50 330 400 4; t 3; pull base 0.16 0 0 1.4; t 3; press "Back to the table" "on stage: library" ;;
      musicbox) click shelf_music-box "on stage: music"; t 8.6; pull mm:130,185,45 0 -0.13 0 3; t 0.4; pull mm:130,125,50 0 0.12 0 2; t 2; press "Back to the table" "on stage: library" ;;
      gearbox) click shelf_ask "on stage: ask"; t 1.5; press "Gearbox, corrected once" "ConceptLab: asking"; heard "refused: " 0 900; t 5; heard "asked:" 0 900; t 5; pull mm:50,420,0 -0.07 0 0 2.4; t 2.5; pull mm:20,420,0 0.07 0 0 2; t 2; press "Back to the table" "on stage: library" ;;
      sewing) click shelf_ask "on stage: ask"; t 1.5; press "Sewing machine" "ConceptLab: asking"; heard "asked:" 0 900; t 5; turn mm:135,368,8 135 330 400 3.2; t 4; press "Back to the table" "on stage: library" ;;
      table) t 3; pull knob 0 -0.08 0 1.4; t 1.5; pull 0.612,1.22,-1.08 0 0.09 0 1.4; t 2 ;;
    esac
    t 1.4
  done
}
export -f play; export hand here slow visit
"$here/tools/record.sh" "$out" bash -c play
grep -E "tap|stage|card|fps" "${out%.mp4}.log" | cut -c1-110
echo "slow=$slow" >>"${out%.mp4}.log"
