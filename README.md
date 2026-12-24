# Concept Lab

Machines you can take in your hands, on a table in your room, for PICO OS 6. Pick the gold key and turn it: five pins line up, the plug
turns, the bolt draws back, the door opens. Crank a cold engine until it fires. Wind a watch, then hold its balance and time stands still. Or ask how something works: Claude
describes a real mechanism, the app works out its mechanics, and it stands on the table for you to turn.

Built for the PICO Space Program "Build with AI" competition (native track, Kotlin and the PICO Spatial SDK).

**Status:** runs on the PICO emulator 6.3.0, driven there with the emulated controller. It has never run on a headset. The table stands at
a fixed place in front of the player; it does not look for a real table. The sounds are made by a script and play in the app; nobody has
judged them on a headset yet. The live request to Claude was last used against the real service in the first version; version 2 has been
tested against a local stand-in server only.

## What stands on the table

| Thing | What the hand does | Made by |
| --- | --- | --- |
| Pin tumbler lock | take a key; turn the right one | shapes and motion in Kotlin, `core/lock` |
| Four-stroke engine | crank the cold engine until it fires; turn the wheel, or touch a stroke on the dial | shapes and motion in Kotlin, `core/engine` |
| Inside of a watch | wind it with the key; hold or turn the balance | shapes and motion in Kotlin, `core/watch` |
| Bicycle gears | turn any wheel; "Next" changes the gear | Claude, `concepts/bicycle.json` |
| Zipper | pull the slider up and down | Claude, `concepts/zipper.json` |
| Glass dome | type a question | becomes whatever Claude answers |

## How a question becomes a machine

```
question ─► Claude ─► JSON (conceptlab/2) ─► SceneCheck ─► SceneModel ─► the table
              ▲                                  │ faults, in words
              └────── at most two corrections ◄──┘
```

- `spec/FORMAT.md` is the scene format and at the same time the main part of the prompt, so the two cannot drift apart. Parts are turned,
  cut from sheet, bent from tube or wound; gears, sprockets and chains are real; one part drives the next.
- `SceneCheck` works out the mechanics before anything is drawn: gears must mesh (centre distance and tooth size), chains must fit their
  wheels, rods must keep their length through the whole turn, a piston must stay in its cylinder, and nothing may hang in the air.
- `SceneModel` turns the description into shapes and motion; `ScenePlayer` lets the hand drive it.
- A scene that still has faults after two corrections is reported and never drawn.

The two bundled scenes are the first replies of `claude-sonnet-5-6`, unedited. How they were made, and what was not measured, is in
`PROMPTLOG.md`; the exact requests are in `spec/requests/`.

## Code

- `core/` is plain Kotlin without Android or the SDK: geometry, the lock, the engine, the watch, scenes, the API client.
- `app/` is the PICO app: `room/` (table, light, sound, gestures, cards), `lock/`, `engine/`, `watch/`, `ask/`.
- `tools/preview.sh OUT lock|engine|watch|scene FILE.json` draws any of it offline, without the emulator; `check FILE.json` prints the faults.
- `tools/build.sh test` builds the APK and runs the tests (35: the engine through all 720 degrees, forty swings of the escapement with no tooth
  inside a stone, every legal gear, rollers in their gaps, broken replies, the API stream).
- `tools/hand.py` points, clicks and drags with the emulator's controller; `tools/make_sounds.py` and `tools/make_studio.py` make the
  sounds and the light map from nothing.

## Your key

"Ask anything" calls the Anthropic Messages API directly from the device with a key that the player types in. It is held in memory only: not
saved, not logged, sent nowhere but `api.anthropic.com`. The two bundled scenes took 18,000 to 30,000 output tokens each; at the price of
December 2026 that is about 0.20 to 0.30 dollars and two to four minutes, more when corrections are needed. Everything else works without a key
and without a network.

## Build and run (PICO emulator)

You need the PICO Spatial SDK toolchain (`@picoxr/pico-cli`, emulator 6.x), Android SDK platform 35 and JDK 17 or newer.

```bash
cd app && ./gradlew :app:assembleDebug        # app/app/build/outputs/apk/debug/app-debug.apk
adb install -r app/build/outputs/apk/debug/app-debug.apk
adb shell am start -n com.conceptlab.app/.platform.LaunchActivity
```

## AI tools

Version 1 was written with Claude Code (Claude Sonnet 5.5), version 2 with Claude Code (Claude Opus 5.6). The bundled scenes and the live mode
use Claude Sonnet 5.6. See `PROMPTLOG.md`.
