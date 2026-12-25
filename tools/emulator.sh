#!/usr/bin/env bash
# The shared PICO emulator, used politely. Usage: tools/emulator.sh start|stop|serial|free|front
#   start  a throwaway (read-only) boot without sound: nothing done there is kept, the everyday device stays as it is
#   free   succeeds only when the app named in BUSY_APP is not running there
#   stop   only a boot that this script started, and only when it is free
set -euo pipefail
export PICO_HOME="${PICO_HOME:-$HOME/Library/PICO/sdk}" PATH="$PATH:$HOME/Library/Android/sdk/platform-tools"
mine="${TMPDIR:-/tmp}/concept-lab-emulator.pid"
pid() { pgrep -f "PICO Emulator.app/Contents/MacOS/qemu-system|qemu-system.* -avd Pico_Concept" | head -1; }
serial() {
  for s in $(adb devices | awk '/^emulator-[0-9]+[[:space:]]+device/{print $1}'); do
    if [ "$(adb -s "$s" emu avd name 2>/dev/null | head -1 | tr -d '\r')" = "Pico_Concept" ]; then echo "$s"; return 0; fi
  done
  return 1
}
muted() { adb -s "$1" shell dumpsys audio | awk '/- STREAM_MUSIC:/{f=1} f && /Muted:/{print $2; exit}' | tr -d '\r'; }
free() {
  local s; s="$(serial)" || return 0
  [ -n "${BUSY_APP:-}" ] || return 0
  if [ -n "$(adb -s "$s" shell pidof "$BUSY_APP" 2>/dev/null | tr -d '\r')" ]; then echo "$BUSY_APP is running on the emulator: hands off" >&2; return 1; fi
}
case "${1:-}" in
  start)
    if pid >/dev/null && [ -n "$(pid)" ]; then echo "the PICO emulator is already running (not started here)" >&2; exit 1; fi
    sdk="$PICO_HOME/6.3/emulator/system-images"
    ANDROID_AVD_HOME="$HOME/.pico/avd" ANDROID_HOME="$sdk" ANDROID_SDK_ROOT="$sdk" AEMU_TEST_SERVER_UI_CONTROL=1 \
      nohup "$PICO_HOME/6.3/emulator/emulator" -avd Pico_Concept -no-audio -read-only >"${TMPDIR:-/tmp}/concept-lab-emulator.log" 2>&1 </dev/null &
    disown
    for _ in $(seq 1 150); do
      if s="$(serial)" && [ "$(adb -s "$s" shell getprop sys.boot_completed 2>/dev/null | tr -d '\r')" = "1" ]; then
        pid >"$mine"
        for _ in 1 2 3 4 5; do [ "$(muted "$s")" = "true" ] && break; adb -s "$s" shell input keyevent 164; sleep 2; done
        [ "$(muted "$s")" = "true" ] || { echo "not muted" >&2; exit 1; }
        echo "booted $s, muted"; exit 0
      fi
      sleep 3
    done
    echo "boot timed out" >&2; exit 1 ;;
  stop)
    [ -f "$mine" ] && [ "$(cat "$mine")" = "$(pid)" ] || { echo "not started here: left alone" >&2; exit 1; }
    free && adb -s "$(serial)" emu kill && rm -f "$mine" ;;
  free) free ;;
  serial) serial ;;
  front) adb -s "$(serial)" shell dumpsys activity activities | grep -o "topResumedActivity.*" | head -1 ;;
  *) echo "usage: $0 start|stop|serial|free|front" >&2; exit 2 ;;
esac
