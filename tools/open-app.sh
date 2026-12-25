#!/usr/bin/env bash
# Starts the app so that the system's own menu does not lie over it (it does when the app comes up while the menu is still opening).
# Clears the app's log first. Uses ANDROID_SERIAL. PROP: commands for the debug build, else none.
adb shell "setprop debug.conceptlab '${PROP:-none=1}'"
top() { adb shell dumpsys activity activities | grep topResumedActivity; }
for _ in 1 2 3 4 5; do
  adb shell am force-stop com.conceptlab.app; adb shell input keyevent KEYCODE_HOME; sleep 4
  adb logcat -c
  adb shell am start -n com.conceptlab.app/.platform.LaunchActivity >/dev/null 2>&1
  for _ in $(seq 1 40); do sleep 2; now="$(top)"; grep -q com.conceptlab.app <<<"$now" && break; done
  sleep 5; now="$(top)"
  if grep -q com.conceptlab.app <<<"$now" && ! grep -qE "systemui|launcher" <<<"$now"; then exit 0; fi
done
echo "the app does not come to the front: $now" >&2; exit 1
