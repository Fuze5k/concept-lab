#!/usr/bin/env bash
# One take for the clip: wrong key, then right key, both by the emulator's own pointer. Usage: tools/lock-take.sh OUT.mp4 [slow]
# slow = 4 runs the scene at a quarter of its speed, for a Mac that is too busy to film smoothly; make-lock-clip.py plays it back at 1x.
set -uo pipefail
here="$(cd "$(dirname "$0")/.." && pwd)"
export PATH="$PATH:$HOME/Library/Android/sdk/platform-tools"
"$here/tools/emulator.sh" free || exit 1
export ANDROID_SERIAL="$("$here/tools/emulator.sh" serial)"
slow="${2:-1}"
adb shell setprop debug.conceptlab "log=1,speed=$(python3 -c "print(1/$slow)")"
adb shell am force-stop com.conceptlab.app; adb logcat -c
adb shell am start -n com.conceptlab.app/.platform.LaunchActivity >/dev/null
for _ in $(seq 1 60); do adb logcat -d -s ConceptLab | grep -q "lock built" && break; sleep 1; done
sleep 3
tap="$here/tools/lock-tap.py"
python3 "$tap" 0.1,0.05 "${MODE:-eye_hand}" >/dev/null; sleep 1
play() {
  t() { sleep "$(python3 -c "print($1*$slow)")"; }
  until_phase() { for _ in $(seq 1 400); do adb logcat -d -s ConceptLab | grep -q "phase $1" && return; sleep 0.3; done; }
  # a controller that has not moved for a while only wakes up at the first click, so click until the app has heard it
  click() { for _ in 1 2 3 4; do python3 "$tap" "$1" "${MODE:-eye_hand}"; sleep 0.5; adb logcat -d -s ConceptLab | grep -q "tap on key_$1" && return; done; }
  t 2; click steel; until_phase STUCK; t 1.8; click gold; until_phase OPEN; t 4
}
export -f play; export tap slow
"$here/tools/lock-record.sh" "$1" bash -c play
grep -E "tap|phase|fps" "${1%.mp4}.log" | cut -c1-110
echo "slow=$slow" >>"${1%.mp4}.log"
