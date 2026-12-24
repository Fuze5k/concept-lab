#!/usr/bin/env bash
# A still of an exact moment, frozen by the debug hook (Tuning.kt). Usage: tools/still.sh OUT.png SECONDS "open=lock,tap=key_gold,hold=LINING_UP:0.62"
# Restarts the app, so every still starts from the library. SECONDS is how long to wait after the commands.
set -uo pipefail
here="$(cd "$(dirname "$0")/.." && pwd)"
export PATH="$PATH:$HOME/Library/Android/sdk/platform-tools"
"$here/tools/emulator.sh" free || exit 1
export ANDROID_SERIAL="$("$here/tools/emulator.sh" serial)"
adb logcat -c; adb shell "setprop debug.conceptlab 'x=1'"; adb shell am force-stop com.conceptlab.app
adb shell am start -n com.conceptlab.app/.platform.LaunchActivity >/dev/null
for _ in $(seq 1 80); do adb logcat -d -s ConceptLab | grep -q "room built" && break; sleep 0.5; done
sleep 1; adb shell "setprop debug.conceptlab '$3'"; sleep "$2"
"$here/tools/shot.sh" "$1"
