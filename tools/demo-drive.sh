#!/usr/bin/env bash
# Drives the app on the running PICO emulator while the screen is recorded, and logs when each action happened.
# Usage: tools/demo-drive.sh OUT.mp4 LOG.txt   (needs `secret` with the entry anthropic-api-key; the key never reaches the log)
set -uo pipefail
here="$(cd "$(dirname "$0")/.." && pwd)"
export PICO_HOME="${PICO_HOME:-$HOME/Library/PICO/sdk}" PATH="$PATH:$HOME/Library/Android/sdk/platform-tools"
P="$here/../.tools/node_modules/.bin/pico-cli"
out="$1"; log="$2"; : > "$log"
act() { "$P" interact act --package com.conceptlab.app --format json "$@" 2>&1 | grep -o '"performed":[a-z]*' | head -1; }
mark() { echo "$(( $(date +%s) - t0 )) $*" >> "$log"; }

adb shell am force-stop com.conceptlab.app
adb shell monkey -p com.conceptlab.app -c android.intent.category.LAUNCHER 1 >/dev/null 2>&1
sleep 10
"$P" capture record start --session "${SESSION:-demo}" -o "$out" -t 600 >/dev/null 2>&1
t0=$(date +%s)
mark library; sleep 7
act --text "How a heat pump warms a house" --action click >/dev/null; mark heatpump-open; sleep 6
for i in 2 3 4 5; do
  act --text "Next" --action click >/dev/null; mark "step$i"; sleep 2
  if [ "$i" = 2 ]; then act --text "Compressor" --action click >/dev/null; mark part-card; sleep 2; fi
  sleep 4
done
act --text "Library" --action click >/dev/null; mark library2; sleep 3
if [ "${STAGE:-all}" = tour ]; then mark end; "$P" capture record stop --session "${SESSION:-demo}" >/dev/null 2>&1; echo finished >> "$log"; exit 0; fi
act --text "Ask anything: Claude builds a new one" --action click >/dev/null; mark live-open; sleep 3
act --text "How does a zipper work?" --role EditText --action set_text --arguments '{"ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE":"How a zipper works"}' >/dev/null; mark topic-typed; sleep 2
secret run anthropic-api-key=KEY -- bash -c "'$P' interact act --package com.conceptlab.app --text 'Anthropic API key (memory only)' --role EditText --action set_text --arguments \"{\\\"ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE\\\":\\\"\$KEY\\\"}\" --format json >/dev/null 2>&1"; mark key-typed; sleep 3
act --text "Build it" --action click >/dev/null; mark build-click
for i in $(seq 1 60); do
  sleep 5
  if ! "$P" interact query --package com.conceptlab.app --format json --compact 2>/dev/null | grep -q 'Designing'; then mark build-done; break; fi
done
sleep 8
for i in 2 3; do act --text "Next" --action click >/dev/null; mark "live-step$i"; sleep 7; done
mark end
"$P" capture record stop --session "${SESSION:-demo}" >/dev/null 2>&1
echo finished >> "$log"
