#!/usr/bin/env bash
# Draws exhibits and generated scenes offline (no SDK, no emulator). Usage: tools/preview.sh OUT_DIR lock|engine|scene FILE.json...
# Uses the Kotlin compiler that Gradle has already fetched for the app; recompiles only when a source file is newer.
set -euo pipefail
here="$(cd "$(dirname "$0")/.." && pwd)"
cache="$HOME/.gradle/caches/modules-2/files-2.1"
jar() { find "$cache/$1" -name "$2" | grep -v sources | sort | head -1; }
std="$(jar org.jetbrains.kotlin/kotlin-stdlib/2.1.20 'kotlin-stdlib-2.1.20.jar')"
json="$(jar org.jetbrains.kotlinx/kotlinx-serialization-json-jvm '*[0-9].jar'):$(jar org.jetbrains.kotlinx/kotlinx-serialization-core-jvm '*[0-9].jar')"
out="${TMPDIR:-/tmp}/concept-lab-preview"
if [ ! -f "$out/done" ] || [ -n "$(find "$here/core/src" -name '*.kt' -newer "$out/done" | head -1)" ]; then
  tool="$(jar org.jetbrains.kotlin/kotlin-compiler-embeddable/2.1.20 '*-2.1.20.jar'):$std"
  for x in kotlin-script-runtime kotlin-reflect kotlin-daemon-embeddable; do tool="$tool:$(jar org.jetbrains.kotlin/$x '*.jar')"; done
  tool="$tool:$(jar org.jetbrains.kotlinx/kotlinx-coroutines-core-jvm '*[0-9].jar'):$(jar org.jetbrains/annotations '*[0-9].jar'):$(jar org.jetbrains.intellij.deps/trove4j '*.jar')"
  rm -rf "$out"; mkdir -p "$out"
  plugin="$(jar org.jetbrains.kotlin/kotlin-serialization-compiler-plugin-embeddable/2.1.20 '*.jar')"
  java -cp "$tool" org.jetbrains.kotlin.cli.jvm.K2JVMCompiler -nowarn -no-stdlib -no-reflect -Xplugin="$plugin" -cp "$std:$json" -d "$out" \
    "$here/core/src/main/kotlin" "$here/core/src/test/kotlin/dev/conceptlab/core/preview"
  touch "$out/done"
fi
java -Djava.awt.headless=true -cp "$out:$std:$json" dev.conceptlab.core.preview.MainKt "$@"
