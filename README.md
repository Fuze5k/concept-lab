# Concept Lab

![The table with six machines and the glass dome](docs/table.jpg)

[Video, under 3 minutes](https://youtu.be/IgtBHTicJbQ) | [APK for the PICO emulator](https://github.com/Fuze5k/concept-lab/releases/tag/v2.0) | [Prompt log](PROMPTLOG.md) | [Scene format](spec/FORMAT.md)

Machines you work with your hands, on a table in your room, for PICO OS 6. Each one first runs as a whole, then it is yours. Turn the gold
key: five pins line up, the bolt draws back, a door opens. Stop an engine and crank it until it fires again. Let a watch run down, wind it, hold
its balance and time stands still. Or open the glass dome and replay a recorded answer: Claude described a mechanism, the app checks
its mechanics, refuses it if it would not work, and builds it for you to turn. You can also type your own question with your own Anthropic key; in
version 2 that request has been tested only against a local stand-in server, not yet against the paid API.

Built for the PICO Space Program "Build with AI" competition (native track, Kotlin and the PICO Spatial SDK).

**Status:** runs on the PICO emulator 6.3.0, driven there with the emulated controller. It has never run on a headset. The table comes up in
front of the player, 39 cm below the eyes as the head tracker reports them, and can be moved by its brass knob; it does not look for a real table. The sounds are made by a script and play in the app; nobody has
judged them on a headset yet. The live request to Claude was last used against the real service in the first version; version 2 has been
tested against a local stand-in server only.

## What stands on the table

| Thing | What the hand does | Made by |
| --- | --- | --- |
| Pin tumbler lock | watch it open once; take a key; turn the right one | shapes and motion in Kotlin, `core/lock` |
| Four-stroke engine | turn the wheel, or touch a stroke on the dial; stop it and crank it until it fires | shapes and motion in Kotlin, `core/engine` |
| Inside of a watch | let it run down, wind it with the key; hold or turn the balance | shapes and motion in Kotlin, `core/watch` |
| Steam locomotive drive | turn a wheel; piston, valve and rods follow, steam enters where the valve lets it | Claude, `concepts/steam.json` |
| Windmill | turn the sails; two pairs of wheels drive the millstone | Claude, `concepts/windmill.json` |
| Music box | crank it: the pins on the drum pluck the tune | Claude, `concepts/musicbox.json` |
| Glass dome | type a question, or replay a recorded answer | becomes whatever Claude answers |

Every machine turns round by its wooden base (drag it, or click it to see the back). The brass knob on the right moves the table up, down, sideways and
nearer.

**Recorded or live?** The three machines by Claude on the table and three of the four replays in the dome (sewing machine, car in a bend, zipper) are
recorded first replies of Claude Sonnet 5.6, unedited; their label and first card say so. The fourth, the gearbox, is a recorded correction: the first
answer is refused and shown with the faulty part in red, then Claude's second answer takes its place. A replay runs the recorded text through the same check and
the same workshop as a live answer, only the waiting is shorter. A machine built for your own question says "Built live"; the last two
of those stay on the table for the next visit.

![A refused answer: the faulty fork in red until the correction comes](docs/refused-gearbox.jpg)

## How a question becomes a machine

```
question ─► Claude ─► JSON (conceptlab/2) ─► SceneCheck ─► SceneModel ─► the table
              ▲                                  │ faults, in words
              └────── at most two corrections ◄──┘
```

- `spec/FORMAT.md` is the scene format and at the same time the main part of the prompt, so the two cannot drift apart. Parts are turned,
  cut from sheet, bent from tube or wound; gears, sprockets and chains are real; one part drives the next.
- `SceneCheck` works out the mechanics before anything moves: a gear driven by a gear must mesh with it (centre distance, tooth size, plane, parallel
  axles), gears that touch must run together whoever turns them, chains must fit their wheels, rods must keep their length (to 1.5 mm, at 73 positions of every step), a part that Claude says is inside a housing must stay there, a
  sound needs a part that moves at that moment, and every part must touch something that stands (by bounding boxes, as the machine is first drawn).
- **What it does not check:** gears at right angles to each other; other parts passing through each other; whether a flow agrees
  with the valve in its way; whether a part with its own timetable (a valve flap, a tooth of the music box) moves
  for a reason that can be seen; whether the explanation is right.
- `SceneModel` turns the description into shapes and motion; `ScenePlayer` lets the hand drive it.
- An answer with wrong mechanics is shown standing still, the part to blame in red, while Claude corrects it. After two corrections that still fail the app
  says why and offers another try.
- `SceneModel.force` finds the way of the force from the hand through gears, chains and rods; the app sends a light along it. Parts that only follow a
  timetable come last, in the order in which they begin to move: the plan does not say what moves them.

**How often does it work?** Two groups of answers, both in the repository with their exact requests (`spec/requests/`).

- *While the format grew:* eleven first replies to nine questions (`spec/replies/`, `concepts/musicbox.json`). Five were refused at first, each time because this
  program was too narrow or wrong, and it was the program that was corrected. All eleven pass today as Claude wrote them. That tests the program; it is
  no forecast. (Beside them lies one correction, `musicbox-silent-corrected.json`,
  that Claude wrote before we saw that our own limit was at fault.)
- *With the check frozen* (commit bcb9159, 25 December 2026): six new questions, chosen before any answer was seen (`spec/measured/`). **Three passed
  at the first reply** (toilet cistern, windmill, typewriter), the **other three after one correction** (elevator brake, gearbox, piano key). Six is a small
  number, and passing means what the check can see, not that an engineer has signed it.
- *After that* a strict reader found that the check had passed the windmill while our program turned one of its flat gears about the wrong axis, and that
  gears on separate timetables were not compared. We corrected the program and made the check stricter: all answers above gave the same result again, the
  gearbox with its nine gears included. Locomotive and heart were then asked again, because flows can now be tied to a valve; both passed at the first reply.

All of these came from Claude Sonnet 5.6 as a subagent of Claude Code that saw only the app's own request, not through the paid API.

## Try it (about four minutes)

1. Start Concept Lab. The machines come up on the table one after another.
2. **Lock:** pick it and watch it open once (or click a key at once). Click the steel key: it will not turn. Then the gold one; at "Now turn it" drag
   the key's bow down.
3. "Back to the table". **Engine:** it runs. Drag its wooden base to see the back, touch a colour on the dial, then "Let it run", "Stop it", and drag the
   gold wheel round until it fires again.
4. **Watch:** it beats and runs down after about fifteen seconds. Turn the gold key clockwise, about a turn. When it ticks, click or drag the big swinging wheel.
5. **Music box:** drag the crank. Slow or backwards, the tune follows your hand. "Part by part" explains it, "Follow the force" shows what drives what.
6. **Ask anything:** pick the dome, choose "Gearbox, corrected once": the first answer is refused, the part to blame stands in red, the correction follows. With your own Anthropic key you can type a question instead.

## Code

- `core/` is plain Kotlin without Android or the SDK: geometry, the lock, the engine, the watch, scenes, the API client.
- `app/` is the PICO app: `room/` (table, light, sound, gestures, cards), `lock/`, `engine/`, `watch/`, `ask/`.
- `tools/preview.sh OUT lock|engine|watch|scene FILE.json` draws any of it offline, without the emulator; `check FILE.json` prints the faults.
- `tools/build.sh test` builds the APK and runs the tests (45: the engine through all 720 degrees, forty swings of the escapement with no tooth
  inside a stone, every legal gear, every recorded reply in `spec/replies` and `concepts`, broken replies, the API stream against a local stand-in server). The answers in
  `spec/measured` can be checked with `tools/preview.sh OUT check spec/measured/*.json`.
- `tools/release.sh` builds the release APK and proves that the debug build's remote control is not in it.
- `tools/hand.py` points, clicks and drags with the emulator's controller; `tools/make_sounds.py` and `tools/make_studio.py` make the
  sounds and the light map from nothing, `tools/make_icon.py` the icon.

## Your key

"Ask anything" calls the Anthropic Messages API directly from the device with a key that the player types in. It is held in memory only: not
saved, not logged, sent nowhere but `api.anthropic.com`. "Stop asking" closes the connection. The first two scenes took 18,000 and 30,000 output tokens; at the price of
December 2026 that is about 0.20 to 0.30 dollars and probably two to four minutes (estimated, a live request of version 2 has not been timed), more
when corrections are needed. Everything else works without a key
and without a network.

## Build and run (PICO emulator)

You need the PICO Spatial SDK toolchain (`@picoxr/pico-cli`, emulator 6.x), Android SDK platform 35 and JDK 17 or newer.

Set ANDROID_HOME to your Android SDK, or write `sdk.dir=...` into `app/local.properties`. The filming scripts need `pico-cli` on the PATH, or its path in
PICO_CLI.

```bash
cd app && ./gradlew :app:assembleRelease      # app/app/build/outputs/apk/release/app-release.apk
adb install -r app/build/outputs/apk/release/app-release.apk
adb shell am start -n com.conceptlab.app/.platform.LaunchActivity
```

The release APK is signed with the building machine's debug key: it is meant for side-loading, not for a store.

## AI tools

Version 1 was written with Claude Code (Claude Sonnet 5.5), version 2 with Claude Code (Claude Opus 5.6). The bundled scenes were
written by Claude Sonnet 5.6 as a subagent of Claude Code. The live mode is set to ask the same model through the Anthropic API; version 2 has not
yet been run against the paid API. See `PROMPTLOG.md`.
