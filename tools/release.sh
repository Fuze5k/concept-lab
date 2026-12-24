#!/usr/bin/env bash
# Builds the release APK and proves that the debug hook is not in it. Usage: tools/release.sh
# The hook reads the system property "debug.conceptlab"; its name has to be in the debug build (else the search is blind) and absent here.
set -euo pipefail
cd "$(dirname "$0")/../app"
nice -n 5 ./gradlew :app:assembleDebug :app:assembleRelease -q --max-workers=6 2>&1 | grep -E "^e: |FAILED" || true
out=app/build/outputs/apk
has() { unzip -p "$1" 'classes*.dex' | strings -n 6 | grep -c -E "$2" || true; }
for word in 'debug\.conceptlab' 'android\.os\.SystemProperties'; do
  d=$(has $out/debug/app-debug.apk "$word"); r=$(has $out/release/app-release.apk "$word")
  echo "$word: debug build $d, release build $r"
  [ "$d" -gt 0 ] && [ "$r" = 0 ] || { echo "HOOK FOUND, or the search is blind" >&2; exit 1; }
done
if unzip -p $out/release/app-release.apk 'classes*.dex' 'assets/*' | strings | grep -q -E 'sk-ant-[A-Za-z0-9]'; then echo "A KEY IS IN THE APK" >&2; exit 1; fi
aapt="$(ls -d "$HOME"/Library/Android/sdk/build-tools/*/ | tail -1)"
"$aapt/aapt2" dump badging $out/release/app-release.apk | grep -E "^package|application-debuggable" || true
"$aapt/apksigner" verify --print-certs $out/release/app-release.apk 2>/dev/null | grep -E "SHA-256|DN" | head -2
ls -l $out/release/app-release.apk | awk '{print $5" bytes"}'; shasum -a 256 $out/release/app-release.apk
