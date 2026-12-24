#!/usr/bin/env bash
# Builds the debug app, politely on a shared Mac. Usage: tools/build.sh [test]. Fails when the build or a test fails.
set -uo pipefail
cd "$(dirname "$0")/../app"
log="${TMPDIR:-/tmp}/concept-lab-build.log"
nice -n 5 ./gradlew ${1:+:app:testDebugUnitTest} :app:assembleDebug -q --max-workers=6 >"$log" 2>&1; code=$?
grep -E "^e: " "$log" | head -20
if [ -n "${1:-}" ]; then
  grep -ho 'testsuite name="[^"]*" tests="[0-9]*" skipped="[0-9]*" failures="[0-9]*"' app/build/test-results/testDebugUnitTest/*.xml
  grep -h "<failure" app/build/test-results/testDebugUnitTest/*.xml | cut -c1-170
fi
[ $code = 0 ] && echo "build ok" || { echo "BUILD FAILED"; exit 1; }
