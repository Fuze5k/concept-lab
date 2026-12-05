#!/usr/bin/env bash
# Build the debug APK, install it on the running PICO emulator, launch it and save a spatial screenshot.
# Usage: tools/run-emulator.sh [out.png]   (emulator started with: pico-cli emulator start --avd Pico_Concept)
set -euo pipefail
here="$(cd "$(dirname "$0")/.." && pwd)"
pico="$(cd "$here/.." && pwd)"
export PICO_HOME="${PICO_HOME:-$HOME/Library/PICO/sdk}" PATH="$PATH:$HOME/Library/Android/sdk/platform-tools"
(cd "$here/app" && ./gradlew :app:assembleDebug -q)
adb install -r "$here/app/app/build/outputs/apk/debug/app-debug.apk" >/dev/null
adb shell am force-stop com.conceptlab.app
adb logcat -c
adb shell monkey -p com.conceptlab.app -c android.intent.category.LAUNCHER 1 >/dev/null 2>&1
sleep "${WAIT:-10}"
out="${1:-$pico/evidence/run.png}"
"$pico/.tools/node_modules/.bin/pico-cli" capture screenshot --spatial --size 1920x1080 -o "$out" --replace | tail -1
adb logcat -d -s AndroidRuntime:E ConceptLab:V | tail -20
