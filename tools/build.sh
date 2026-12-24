#!/usr/bin/env bash
# Builds the debug app, politely on a shared Mac. Usage: tools/build.sh [test]
set -uo pipefail
cd "$(dirname "$0")/../app"
nice -n 5 ./gradlew ${1:+:app:testDebugUnitTest} :app:assembleDebug -q --max-workers=6 2>&1 | grep -vE "^w: |^$|warning:" | head -40
[ -z "${1:-}" ] || grep -ho 'testsuite name="[^"]*" tests="[0-9]*" skipped="[0-9]*" failures="[0-9]*"' app/build/test-results/testDebugUnitTest/*.xml
