#!/usr/bin/env bash
# Records the emulator's spatial view while a command runs. Usage: tools/lock-record.sh OUT.mp4 command [args...]
# Writes the app's own log with epoch times next to it (OUT.log) for the sound track.
set -uo pipefail
here="$(cd "$(dirname "$0")/.." && pwd)"
export PICO_HOME="${PICO_HOME:-$HOME/Library/PICO/sdk}" PATH="$PATH:$HOME/Library/Android/sdk/platform-tools"
"$here/tools/emulator.sh" free || exit 1
export ANDROID_SERIAL="$("$here/tools/emulator.sh" serial)"
cli="$here/../.tools/node_modules/.bin/pico-cli"
out="$1"; shift
session="lock-$(date +%s)"
adb logcat -c
"$cli" capture record start --device "$ANDROID_SERIAL" --session "$session" -o "$out" -t 120 2>&1 | tail -1
"$@"
"$cli" capture record stop --session "$session" 2>&1 | tail -1
adb logcat -v epoch -d -s ConceptLab >"${out%.mp4}.log"
