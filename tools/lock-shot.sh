#!/usr/bin/env bash
# A still of the emulator's spatial view. Usage: tools/lock-shot.sh OUT.png
set -euo pipefail
here="$(cd "$(dirname "$0")/.." && pwd)"
export PICO_HOME="${PICO_HOME:-$HOME/Library/PICO/sdk}" PATH="$PATH:$HOME/Library/Android/sdk/platform-tools"
"$here/../.tools/node_modules/.bin/pico-cli" capture screenshot --spatial --size 1920x1080 --device "$("$here/tools/emulator.sh" serial)" -o "$1" --replace | tail -1
