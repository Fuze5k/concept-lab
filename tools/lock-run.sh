#!/usr/bin/env bash
# Installs the debug build on the emulator (throwaway boot), opens the lock and takes a still. Usage: tools/lock-run.sh OUT.png
set -euo pipefail
here="$(cd "$(dirname "$0")/.." && pwd)"
export PICO_HOME="${PICO_HOME:-$HOME/Library/PICO/sdk}" PATH="$PATH:$HOME/Library/Android/sdk/platform-tools"
"$here/tools/emulator.sh" free
export ANDROID_SERIAL="$("$here/tools/emulator.sh" serial)"
adb install -r "$here/app/app/build/outputs/apk/debug/app-debug.apk" >/dev/null
adb shell am force-stop com.conceptlab.app
adb logcat -c
adb shell am start -n com.conceptlab.app/.platform.LaunchActivity >/dev/null
for _ in $(seq 1 60); do adb logcat -d -s ConceptLab | grep -q "lock built" && break; sleep 1; done
sleep "${WAIT:-4}"
"$here/tools/lock-shot.sh" "$1"
adb logcat -d -s ConceptLab AndroidRuntime:E | tail -"${LINES_SHOWN:-25}"
