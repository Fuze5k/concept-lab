# Concept Lab

Machines you can take in your hands, on a table in your room, for PICO OS 6. Turn the gold key: five pins line up, the bolt draws back, a
door opens. Crank a cold engine until it fires. Wind a watch, then hold its balance and time stands still. Or ask how something works:
Claude describes a real mechanism, the app works out its mechanics, and it stands on the table for you to turn.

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
| Steam locomotive drive | turn a wheel; piston, valve and rods follow | Claude, `concepts/steam.json` |
| The heart: two pumps in one | crank it and hear lub-dub | Claude, `concepts/heart.json` |
| Music box | crank it: the pins on the drum pluck the tune | Claude, `concepts/musicbox.json` |
| Glass dome | type a question, or replay a recorded answer | becomes whatever Claude answers |

**Recorded or live?** The three machines by Claude on the table and the three replays in the dome (sewing machine, car in a bend, zipper) are
recorded first replies of Claude Sonnet 5.6, unedited; their label and first card say so. A replay runs the recorded text through the same check and
the same workshop as a live answer, only the waiting is shorter. A machine built for your own question says "Built live".

## How a question becomes a machine

```
question ─► Claude ─► JSON (conceptlab/2) ─► SceneCheck ─► SceneModel ─► the table
              ▲                                  │ faults, in words
              └────── at most two corrections ◄──┘
```

- `spec/FORMAT.md` is the scene format and at the same time the main part of the prompt, so the two cannot drift apart. Parts are turned,
  cut from sheet, bent from tube or wound; gears, sprockets and chains are real; one part drives the next.
- `SceneCheck` works out the mechanics before anything is drawn: gears must mesh (centre distance and tooth size), chains must fit their
  wheels, rods must keep their length through the whole turn, a piston must stay in its cylinder, a sound needs a part that moves at that
  moment, and nothing may hang in the air.
- `SceneModel` turns the description into shapes and motion; `ScenePlayer` lets the hand drive it.
- A scene that still has faults after two corrections is never drawn. The app shows what the check found and offers another try.
- `SceneModel.force` finds the way of the force from the hand through gears, chains and rods; the app sends a light along it.

**How often does it work?** Eleven first replies to ten questions were recorded while the format grew (`concepts/`, `spec/replies/`, the exact
requests in `spec/requests/`). All eleven pass today as Claude wrote them. Five were refused at first, each time because this program was too
narrow or wrong, and it was the program that was corrected. That makes the eleven a fair test of the program and no forecast for a new question.

## Try it (about four minutes)

1. Start Concept Lab. The machines come up on the table one after another.
2. **Lock:** pick it, click the steel key (it will not turn), then the gold one. At "Now turn it" drag the key's bow down.
3. "Back to the table". **Engine:** drag the gold wheel round until it fires, then touch a colour on the dial.
4. **Watch:** turn the gold key clockwise, about a turn. When it ticks, click or drag the big swinging wheel.
5. **Music box:** drag the crank. Slow or backwards, the tune follows your hand. "Follow the force" shows what drives what.
6. **Ask anything:** pick the dome, choose "Sewing machine" under "No key?". With your own Anthropic key you can type a question instead.

## Code

- `core/` is plain Kotlin without Android or the SDK: geometry, the lock, the engine, the watch, scenes, the API client.
- `app/` is the PICO app: `room/` (table, light, sound, gestures, cards), `lock/`, `engine/`, `watch/`, `ask/`.
- `tools/preview.sh OUT lock|engine|watch|scene FILE.json` draws any of it offline, without the emulator; `check FILE.json` prints the faults.
- `tools/build.sh test` builds the APK and runs the tests (40: the engine through all 720 degrees, forty swings of the escapement with no tooth
  inside a stone, every legal gear, every recorded reply, broken replies, the API stream).
- `tools/release.sh` builds the release APK and proves that the debug build's remote control is not in it.
- `tools/hand.py` points, clicks and drags with the emulator's controller; `tools/make_sounds.py` and `tools/make_studio.py` make the
  sounds and the light map from nothing.

## Your key

"Ask anything" calls the Anthropic Messages API directly from the device with a key that the player types in. It is held in memory only: not
saved, not logged, sent nowhere but `api.anthropic.com`. The first two scenes took 18,000 and 30,000 output tokens; at the price of
December 2026 that is about 0.20 to 0.30 dollars and two to four minutes, more when corrections are needed. Everything else works without a key
and without a network.

## Build and run (PICO emulator)

You need the PICO Spatial SDK toolchain (`@picoxr/pico-cli`, emulator 6.x), Android SDK platform 35 and JDK 17 or newer.

```bash
cd app && ./gradlew :app:assembleRelease      # app/app/build/outputs/apk/release/app-release.apk
adb install -r app/build/outputs/apk/release/app-release.apk
adb shell am start -n com.conceptlab.app/.platform.LaunchActivity
```

The release APK is signed with the building machine's debug key: it is meant for side-loading, not for a store.

## AI tools

Version 1 was written with Claude Code (Claude Sonnet 5.5), version 2 with Claude Code (Claude Opus 5.6). The bundled scenes and the live mode
use Claude Sonnet 5.6. See `PROMPTLOG.md`.
