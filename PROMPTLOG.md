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

## 2026-12-05 night - the app on the emulator
Task: turn the core into a spatial app and see it run.
- The agent installed the PICO emulator (user approved the terms), created a project from the CLI template and built the viewer.
- It read the SDK through `javap` and compiler errors (the aars are obfuscated), found the right calls for meshes, materials and
  entities, and fixed three wrong guesses (property vs setter names, a Stage that shows no 2D panel, a view that was created before
  its state existed).
- Each change was built, installed with `adb`, driven with `pico-cli interact act` and judged from `pico-cli capture screenshot --spatial`.

## 2026-12-06 - live mode, part cards, polish
- Added the "Ask anything" screen: topic and key fields, one Messages API call, the validator gate and a repair round. The key is held
  in memory only. Tested on the emulator with a real key through `secret run`, so the key never appeared in the chat or a file.
- Generated "How a zipper works" twice (48 s and about 2.5 min); both results passed the validator and rendered.
- Judged screenshots: text was too small for a 1080p capture, the model hung over the panel edge and the nav buttons scrolled out of
  view; fixed all three, then recorded the demo by script (`tools/demo-drive.sh`) so the footage is the real app on the emulator.
- Added a rule found by reasoning, not by a crash: a model answer that arrives after the user left the live screen is dropped (test added).
