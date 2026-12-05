# Prompt log (AI-assisted work)

Tools: Claude Code (model: Claude Sonnet 5.5), `@picoxr/pico-cli` 0.7.0. Entries are written as the work happens;
the full chat history can be provided on request.

## 2026-11-29 - research
Task given to the agent: read the official rules and the PICO developer material, check whether a Mac can run the emulator,
and propose ideas. The agent read the rules page, the program site, the setup guides and the public plugin repository,
installed pico-cli locally and ran `emulator doctor`, then compared three ideas against the four judging criteria and picked Concept Lab.

## 2026-12-05 - core without the SDK
Task: build everything that does not need the PICO SDK first.
- Designed the `conceptlab/1` JSON format so that a model can generate scenes and a program can check them.
- Wrote a Python validator and, separately, a Kotlin validator; wrote 24 broken fixtures and made both pass the same files.
- Wrote a generator script for six explainers (geometry arithmetic by script, text by hand), then looked at a flat
  sketch of every step to check the layout. The neural network and the lock needed the most arithmetic.
- Wrote the model client, the repair loop, the app state reducer and 12 JVM tests; all pass.
- A first validator run caught a bug in the agent's own output (edge thickness under the 5 mm minimum); fixed in the generator.
