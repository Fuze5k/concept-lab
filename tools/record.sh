#!/usr/bin/env bash
# Records the emulator's own view while a command runs. Usage: tools/record.sh OUT.mp4 command [args...]
# Writes the app's log with epoch times next to it (OUT.log) for the sound track. SIZE=1080x1080 keeps a busy Mac moving.
set -uo pipefail
here="$(cd "$(dirname "$0")/.." && pwd)"
export PATH="$PATH:$HOME/Library/Android/sdk/platform-tools"
"$here/tools/emulator.sh" free || exit 1
export ANDROID_SERIAL="$("$here/tools/emulator.sh" serial)"
out="$1"; shift
adb logcat -G 16M; adb logcat -c
adb shell "date +%s.%N" >"${out%.mp4}.start"
# detached: other work on this Mac restarts the adb server now and then, which would end a recording that hangs on it
adb shell "rm -f /data/local/tmp/lock.mp4; nohup screenrecord --size ${SIZE:-1080x1080} --bit-rate 16M --time-limit 0 /data/local/tmp/lock.mp4 >/dev/null 2>&1 &"
sleep 2
"$@"
adb shell pkill -INT screenrecord; sleep 3
adb pull -q /data/local/tmp/lock.mp4 "$out" >/dev/null; adb shell rm -f /data/local/tmp/lock.mp4
adb logcat -v epoch -d -s ConceptLab >"${out%.mp4}.log"
