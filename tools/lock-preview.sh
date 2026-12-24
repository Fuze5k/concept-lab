#!/usr/bin/env bash
# Draws the lock's parts and states offline (no SDK, no emulator). Usage: tools/lock-preview.sh OUT_DIR
# Uses the Kotlin compiler that Gradle has already fetched for the app.
set -euo pipefail
here="$(cd "$(dirname "$0")/.." && pwd)"
cache="$HOME/.gradle/caches/modules-2/files-2.1"
jar() { find "$cache/$1" -name "$2" | head -1; }
tool="$(jar org.jetbrains.kotlin/kotlin-compiler-embeddable/2.1.20 '*-2.1.20.jar'):$(jar org.jetbrains.kotlin/kotlin-stdlib/2.1.20 'kotlin-stdlib-2.1.20.jar')"
for x in kotlin-script-runtime kotlin-reflect kotlin-daemon-embeddable; do tool="$tool:$(jar org.jetbrains.kotlin/$x '*.jar')"; done
tool="$tool:$(jar org.jetbrains.kotlinx/kotlinx-coroutines-core-jvm '*[0-9].jar'):$(jar org.jetbrains/annotations '*[0-9].jar'):$(jar org.jetbrains.intellij.deps/trove4j '*.jar')"
out="${TMPDIR:-/tmp}/lock-preview-classes"
rm -rf "$out"; mkdir -p "$out"
std="$(jar org.jetbrains.kotlin/kotlin-stdlib/2.1.20 'kotlin-stdlib-2.1.20.jar')"
java -cp "$tool" org.jetbrains.kotlin.cli.jvm.K2JVMCompiler -nowarn -no-stdlib -no-reflect -cp "$std" -d "$out" \
  "$here"/core/src/main/kotlin/dev/conceptlab/core/lock/*.kt "$here/core/src/test/kotlin/dev/conceptlab/core/lock/LockPreview.kt"
java -Djava.awt.headless=true -cp "$out:$std" dev.conceptlab.core.lock.LockPreviewKt "$1"
