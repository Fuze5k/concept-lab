# Concept Lab

A spatial explainer for PICO OS 6. Ask for something you want to understand, such as how a heat pump or a lock works.
A frontier model designs a small 3D model of it from simple parts; the app places it on your table, and you step
through how it works, pull parts out, and read what each one does.

Built for the PICO Space Program "Build with AI" competition (Android track, Kotlin PICO Spatial SDK).

**Status: work in progress.** The scene format, validator, the six bundled explainers, the model client and the app state logic
exist and are tested. The spatial app (panels and 3D renderer on the PICO Spatial SDK) is the next stage; see STATUS in the
earn repository notes. Nothing here has been run on the PICO emulator yet.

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
