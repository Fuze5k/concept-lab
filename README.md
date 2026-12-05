# Concept Lab

A spatial explainer for PICO OS 6. Ask for something you want to understand, such as how a heat pump or a lock works.
A frontier model designs a small 3D model of it from simple parts; the app places it on your table, and you step
through how it works, pull parts out, and read what each one does.

Built for the PICO Space Program "Build with AI" competition (Android track, Kotlin PICO Spatial SDK).

**Status:** the app builds, installs and runs on the PICO emulator (6.3.0). Library, step viewer, part cards and the live
"Ask anything" screen are checked there; evidence screenshots are in `evidence/` of the notes repository and in the demo video.
Pinching a 3D part with a hand is wired (`detectSpatialTapGesture`) but only the on-panel part chips could be driven on the
emulator; there was no headset.

## How it works

```
topic ─► SceneGenerator ─► frontier model ─► JSON (conceptlab/1) ─► SceneValidator ─► renderer
                                   ▲                                     │ issues
                                   └──────── one repair round ◄──────────┘
```

- `spec/FORMAT.md` - the scene format. Primitive parts, flows (dots moving along paths), steps with highlights and moves.
- `core/` - pure Kotlin (no Android, no SDK): model classes, `SceneValidator`, `SceneParser`, `StepState`, `FlowPath`,
  `Reducer` (app state), `SceneGenerator` and `AnthropicClient` (live mode). Unit-tested on the JVM.
- `concepts/` - six explainers that ship in the app so it works with no key and no network: heat pump, pin tumbler lock,
  four-stroke engine, greenhouse effect, hydroelectric dam, neural network.
- `tools/` - `validate.py` (same rules as the Kotlin validator), `build_concepts.py` (generates the six scenes),
  `make_invalid.py` (24 deliberately broken scenes), `preview.py` (a flat sketch of any scene for a layout check).

The validator is the only gate between model output and the renderer. A scene that breaks a rule is sent back to the model
once with the exact list of problems; a second failure is shown as an error and never rendered.

## Live mode and keys

Live mode calls the Anthropic Messages API directly from the device with a key the user pastes into the app. The key stays in
memory and is never written to a file or a log. The bundled explainers need no key.

## Build, install, run (PICO emulator)

You need the PICO Spatial SDK toolchain (`@picoxr/pico-cli`, PICO emulator 6.x), Android SDK platform 35 and JDK 17+.

```bash
cd app && ./gradlew :app:assembleDebug        # app/app/build/outputs/apk/debug/app-debug.apk
adb install -r app/app/build/outputs/apk/debug/app-debug.apk
adb shell monkey -p com.conceptlab.app -c android.intent.category.LAUNCHER 1
```

`tools/run-emulator.sh` does the three steps and saves a spatial screenshot. The release APK is attached to the GitHub release.

## Try it (testing instructions for judges)

1. Launch Concept Lab. A window opens with the library and a slowly turning 3D model.
2. Press any explainer (for example "How a heat pump warms a house"). Use Next / Back to step through; parts that matter in a
   step stay lit, the rest dim, and dots show what flows where.
3. Press a "Look at" chip (or pinch the part on a headset) to read what the part does.
4. Library > "Ask anything": the three "How a ... works" sample buttons open scenes Claude generated earlier, no key needed.
5. To generate a new one, type a topic, paste an Anthropic API key into the second field and press "Build it". It takes 45 s to
   about 2.5 minutes. The key is held in memory only: it is not saved, logged or sent anywhere except `api.anthropic.com`.
   A reply that breaks the format rules is sent back once with the exact problems and never drawn if it still fails.

## Build and test the core

```bash
cd core
gradle test          # 12 tests: validator vs fixtures, parser, step state, repair loop, reducer
```

```bash
python3 tools/validate.py concepts/*.json
python3 tools/validate.py --expect-invalid tests/invalid/*.json
```

## AI tools used

Written with Claude Code (Claude Sonnet 5.5) driving the PICO CLI. Live mode uses the Claude API. See PROMPTLOG.md.

## Licence

MIT, see LICENSE.
