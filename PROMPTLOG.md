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

## 2026-12-24 - version 2, on a branch: machines on a table
Tool: Claude Code with Claude Opus 5.6. Reason: a strict review of the submitted version found a flat panel, no light, no sound, and
mechanisms that were wrong (a rod that hung clear of its crank, gas that passed through the piston).
- Lock and engine: drawn and moved by plain Kotlin that is tested without a headset. The engine test walks all 720 degrees of the crank:
  the rod stays on both pins, valves never touch the piston, gas moves only through open valves.
- New scene format `conceptlab/2` (spec/FORMAT.md): turned parts, sawn-open shells, plates, gears, chains, tubes, springs, and motion that
  one part passes on to another. The checker works out the mechanics and refuses gears that do not mesh, rods that would stretch and parts
  that hang in the air; its messages go back to the model.
- The first two scenes, a zipper and a bicycle (now `spec/replies/zipper-first.json` and `spec/replies/bicycle.json`), were written by `claude-sonnet-5-6`, running as a subagent of
  Claude Code (reasoning effort high) on a subscription, not through the paid API that the app itself calls. Each agent could only read the
  request and write its answer; the exact requests are in `spec/requests/`. Both files are the first replies, unedited.
- Honest detail: the checker first refused both replies, one fault each. Both faults were in our own shape code (a chain wheel with a
  legal hole that could not be cut, a round bar's end that reached 5 mm too low), so the code was corrected and not the replies. A test now
  cuts every legal wheel. Two topics are a small sample: how often a first reply passes on other topics was not measured.
- The library became the table itself: the things stand on it, a glass dome takes new questions, and the answer grows out of it. Loading was
  measured: each mesh handed over while the renderer draws waits for it (4 to 12 s of standing still per machine on a busy computer), so shapes
  are now made and handed over beside the main thread.
- The live request now streams, asks for `claude-sonnet-5-6` with high effort and allows 48,000 tokens: the bundled scenes took 18,000 to
  30,000, the old limit of 8,000 would have cut them off. This request was tested against a local stand-in server, not the paid service.
- The panel version with its six explainers left version 2; it stays in the history and in release v0.1.0.

## 2026-12-25 - three machines that wait for a hand
- The watch: the agent designed an escapement whose wheel is not animated. Each step the program moves the fork with the balance's pin and lets the
  pushed wheel turn until a tooth meets a stone, with the same outlines that are drawn. First run of the test: 12.07 and 11.93 degrees per swing.
- After winding the watch, the agent compared the machines and found the engine had no such moment. Now it stands cold until it is cranked past the spark.
- Machines by Claude got a voice (`sounds` in the format, with a rule: a part can only be heard while it moves), a light that follows the force, and
  a card that says whether the answer was recorded or live. A failed check now shows its faults and offers another try.
- Nine more replies of `claude-sonnet-5-6`, made the same way as the first two (subagents of Claude Code that saw only the request, effort high):
  zipper again, sewing machine, umbrella, music box twice, heart, differential, click pen, locomotive. All are in the repository, unedited.
- What the check refused at first, and why. Music box: 19 and more keys in a motion, our limit of 16 was arbitrary (now 24; Claude's corrected second
  reply had passed too). Locomotive: our bevel cut deeper than the rail's 2 mm flange; then our check knew only upright cylinders, and this one lies.
  Differential: the same bevel on small sprockets; then chains were only understood when driven at a constant speed, and this one runs to and fro.
  With the first two scenes that makes five of eleven, all faults of the program. We found no reply with wrong mechanics that the check could name.
- The music box was asked a second time after sounds came into the format, because the first answer had none. The zipper was asked again after the
  prompt had been improved. The scenes on the table were chosen by looks from these eleven.
- The remote control for tests and stills moved into the debug build. `tools/release.sh` looks for its name in both builds.

## 2026-12-25, later - strangers, a strict judge, and the order of things
- Three fresh agents (Claude Sonnet) saw stills, first without words, then with them. They named the lock, watch and music box at once, found the table
  crowded, the words "plug" and "bolt" unclear and the failure card frightening. Two tiers on the table, plainer words and a reason in words followed.
- A strict judge (Claude Opus, its own reading of the code and the texts) gave 62 of 100 and found real faults: steam and blood flowed on in a machine that
  stood still, the light reached valves before pistons and never reached a wheel that a rod turns, a mistyped API key could have ended up in the log, a
  request could not be stopped, and several sentences in our texts said more than the code does. All of these were corrected, with tests where a test can see it.
- The owner of the project tried another app of ours and disliked that it explained part by part and showed the whole only at the end. So every machine now
  runs whole first: the lock opens once by itself, the engine arrives running, the watch beats until its spring is empty, Claude's machines have a first
  card for the whole. The cold start of the engine and the winding of the watch come after that, by the player's own hand.
- The watch had been kept going by a formula. Now each tooth gives the balance a push, friction takes it away, and an empty spring lets it stop.
- Machines turn round by their base, and a brass knob moves the table.
- Six new questions with a frozen check (see README): three of six first replies passed, the other three after one correction. The faults: a rule about rods
  not followed (elevator), a gear lever whose pin swung too far for its length (gearbox), a key that travels less than our smallest drive (piano).
- A second strict judge (Claude Opus again, fresh) gave 63 of 100 and found more: our program turned gears that lie flat about the wrong axis, so the windmill had
  passed with a tumbling stone nut; gears on separate timetables were never compared; steam ran through a shut valve; "Stop asking" did not stop a replay; a
  mistyped key was a trap; the switched-off engine kept a flame. All corrected; the check is stricter and every recorded answer was put through it again.
- Flows can now be tied to a valve (`open` in the format). Locomotive and heart were asked again with the new format, one reply each, both passed. The new
  locomotive is on the table; the windmill took the place of the heart, because it is the better machine to look at. Both hearts are in `spec/replies/`.
- The judge's best idea: show a correction. The gearbox's first answer (a fork whose link was too short for the way of its pin) now stands on the table with that
  part in red until the second answer comes.
