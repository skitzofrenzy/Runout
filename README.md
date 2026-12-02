# Runout

**An open-source pool and snooker trainer for Android and iOS: photo table detection, shot physics, and multi-shot position planning.**

![Status: Milestones 0–5 built, 6 in progress](https://img.shields.io/badge/status-milestones%200%E2%80%935%20built%2C%206%20in%20progress-yellow)
![Platform: Android | iOS](https://img.shields.io/badge/platform-Android%20%7C%20iOS-3DDC84)
![License: MIT](https://img.shields.io/badge/license-MIT-blue)

Take a photo of the table and confirm the layout. Runout then shows which ball to play next, where to aim, how much speed and spin to use, and where the cue ball should stop to set up the next shots.

> **Status: Milestones 0–5 built, Milestone 6 in progress, not yet released.** The engine (physics, planner, vision geometry, calibration math, snooker planner, shot statistics) and the Android and iOS app code for the six roadmap milestones exist and are unit-tested (607 engine and 467 app tests, all passing); Milestone 6, the player loop (table updates, recorded shots, drill guide, run-out chances, stats and training), is built, including plans that use your own recorded numbers. Several device features still run on bundled sample data: the break-speed meter does not open the microphone, table calibration and the tilt check use sample sessions and readings, and iOS photo import and the live camera view are not implemented. Settings, the practice log, saved tables and recorded shots are kept on the device; the table you were working on is not restored after a restart. There is no on-device ML detector and no Xcode project yet. Built is not validated: the Android app has been walked through on one phone, but not with real table photos, iOS has not been built, and the photo-detection accuracy target of Milestone 2 has not been measured on real photos (it needs a held-out set of real photos; the unit tests use synthetic frames). What is and is not done is listed in [`docs/handover.md`](docs/handover.md); the design notes are in [`docs/`](docs/README.md).

## Features

### Table and shot analysis

- **Photo to layout:** pick or take a photo (Android), and Runout fits the table box to the cushion noses and finds the balls with classical pixel processing; you confirm or correct the layout on screen. When all four sides of the table are clearly visible, the camera's height and angle are worked out from the table itself, which places balls near the far rail more closely. Accuracy on low camera angles is limited. iOS photo import is not implemented yet.
- **Game type detection:** suggests 8-ball, 9-ball, 10-ball or snooker from the balls on the table; you always confirm.
- **Ball setup:** choose solids or stripes, or drag to match your ball set's colours to numbers for 9-ball and 10-ball.
- **Shot lines:** aim line, ghost ball, cut angle, cue ball path and banks, adjusted for spin (throw, squirt and swerve). Every ball carries velocity and spin, so the cue ball's curve after contact, rail rebounds (a cushion model that follows the whole impact, with friction at the cushion and on the cloth) and pocket jaws come from one physics model. Tap a point on the cue-ball line to see what happens there.

### Strategy

- **Shot order:** plans 1 to 5 shots ahead (3 by default), the whole rack (**Full rack**: the first five shots at once, the rest added one by one), or in deep-analysis mode as many shots as there are balls, at most six. Beyond the plan only a one-shot look-ahead values where the cue ball stops. Runout walks through the plan one accepted shot at a time. A **Defaults** screen sets the plan length you start with.
- **Make probability:** the chance that an aim error of your skill level still drops the ball, from the pocket's real opening, reduced when another ball stands beside the path of the cue ball or the object ball, and falling as the stroke gets harder (by default a stroke twice as fast as a 2 m/s stroke has one and a half times the aim error). The skill-level defaults and that slope are estimates until you calibrate.
- **Run-out chance:** a line under the step bar shows your chance of potting every ball in the plan, allowing for where the cue ball really stops (Simple mode rounds it to 5 %); a suggested safety says how often it works; and in Pro you can play the rest of the rack 100 times with your own accuracy. The estimate is first-order and assumes you play every ball.
- **Heat zones:** shows where the cue ball should land to get position on the next ball (the one after it counts for a quarter as much).
- **Speed and spin advice:** given on one shared 0–10 speed scale defined by how far the ball rolls (speed 5 is a lag, two table lengths on a 9 ft table): in words and table lengths in Simple mode, in metres and m/s in Pro. Skill level sets the highest speed suggested.
- **Problem balls:** spots clusters and blocked balls, and suggests how and when to break them up.
- **No direct pot:** when no ball can be potted, one recommendation: a two-ball combination, a one-rail kick to hit, or a basic safety.

### Playing and training

- **Table updates:** turn on **Record what I played** in Defaults, and after each shot say whether it dropped and where the balls stopped, by dragging them or from a photo of the table (every ball keeps its number). The plan carries on from the real table. Each shot is kept only on your device, as ball numbers and positions, and **Delete my shot history** removes them.
- **How does this table play?:** tell Runout whether a table runs fast or slow, has tight or generous pockets, lively or dead cushions, or lets hard shots jump off. Plans then use those values for that table, which is saved on the device.
- **My Stats & Training:** from the shots you recorded, how often you make them against what the plan expected, by shot type, where the cue ball stops against the plan, whether your shots run long or short, the last miss with **Practise this shot**, and a training plan of up to three drills. Everything is worked out on your device.
- **Drill guide:** take or choose a photo of your own table (or, on Android, use the live camera view), set its corners, and see a drill or your current plan drawn on it: ball spots, the aim line, diamond lines and a 10 cm ruler. The live guide is set by hand and does not follow the phone.

### Calibration

- **Player profile:** a short questionnaire sets your skill level and cue type; the speed scale is the same for everyone.
- **Table calibration:** the fitting math for cloth speed, cushion rebound and throw from overhead video is implemented; the screen currently runs on bundled sample sessions, not recorded video.
- **Table level (advanced):** the tilt-sensor and slow-roll analysis is implemented; the screen uses sample readings, not the phone's sensor.

### Learning and tools

- **Rules and FAQ:** searchable, offline summaries (original text, not the official rules) for 8-ball (WPA/BCAPL, APA, and bar-rule comparisons), UK 8-ball (blackball), 9-ball, 10-ball, and snooker.
- **Tutorials and drills:** 8 guided tutorials (aiming, stance, speed control, spin/throw, 90°/30° rules, pattern play, safeties, break) that replay the simulated shot in real time, and 11 scored drills, each tagged with what it trains, that load onto the table planner or onto a photo of your own table.
- **Practice tools:** pool race and snooker scorekeeper, shot clock with per-rack extensions, and a practice log (kept on your device). The break-speed meter has its estimator and screen, but runs on sample audio; microphone capture is not implemented.

## Games

- **8-ball, 9-ball and 10-ball** come first, for every feature.
- **Snooker** gets shot lines and rules early. Its strategy comes last, because snooker is dominated by safety play and is much harder to plan.

## Roadmap

| Milestone | Delivers |
|---|---|
| 0. Research and engine prototype *(done)* | Design notes, project skeleton, shot geometry and a one-shot planner with tests |
| 1. MVP *(built)* | Manual table editor, shot lines, basic position play, rules and FAQ, player profile |
| 2. Photo detection *(built; accuracy target not yet measured on real photos)* | Table and ball detection, game type suggestion, confirm/correct screen |
| 3. Strategy *(built)* | Spin physics, execution-error model, multi-shot beam planner, heat zones, problem balls |
| 4. Calibration *(built)* | Video table calibration and table level check: fitting and analysis in the engine, screens on sample data |
| 5. Extras *(built)* | Snooker break & safety strategy, 8 tutorials, scored drills, practice log, scorekeeper, shot clock, break-speed estimator (sample audio only), UK 8-ball (blackball) & league variants |
| 6. The player loop *(in progress)* | Defaults and Full rack, recording what you played and updating the table by hand or photo, run-out and safety chances, table feedback, a drill guide over a photo or the live camera, My Stats & Training |

Details are in [docs/roadmap.md](docs/roadmap.md).

## Tech stack

Items marked *planned* are not in the project yet.

| Area | Choice |
|---|---|
| App and UI | Kotlin Multiplatform (KMP), Compose Multiplatform (Android and iOS) |
| Camera | Android photo picker, system camera picture and a CameraX live preview (drill guide); AVFoundation on iOS *(planned)* |
| Table and ball detection | Classical pixel processing in the engine (HSV cloth segmentation, cushion-nose fitting, ball blobs); OpenCV *(planned)* |
| Ball detection model | An Apache-2.0 object detector (YOLOX or EfficientDet-Lite) on LiteRT (Android) and CoreML / LiteRT (iOS) *(planned)* |
| Physics and planner | A pure Kotlin Multiplatform `engine` module (`commonMain`), unit-tested on the JVM; C++ only if profiling shows it's needed |
| Storage | Setup choices and Defaults in `SharedPreferences` / `NSUserDefaults`; Room KMP (SQLite) for recorded shots, saved tables, table notes and the practice log |

See [ADR-0001](docs/adr/0001-cross-platform-kmp-compose.md) for why Kotlin Multiplatform and Compose Multiplatform were chosen over Flutter and separate native apps. Everything runs on the phone, with no account or internet connection needed.

## Documentation

- [Docs index](docs/README.md)
- [Handover](docs/handover.md): current state, decisions and next steps
- [Design guide](docs/design_guide.md): UX/UI flows, `Simple` vs. `Pro` progressive disclosure, and mobile design system
- [Roadmap](docs/roadmap.md)
- Research: [feasibility](docs/research/feasibility.md), [computer vision](docs/research/computer-vision.md), [physics](docs/research/physics.md), [strategy engine](docs/research/strategy-engine.md), [calibration](docs/research/calibration.md), [rules and content](docs/research/rules-and-content.md), [references](docs/research/references.md)

## Fair play

Runout is for practice and training. Most league and tournament rules ban electronic aids during a match, so don't use it there.

## Contributing

The project is at an early stage. Ideas, research links and bug reports are welcome: open an issue. Table photos for the detection dataset are welcome too, if you took them yourself, no people are in the frame, and you're happy to share them under CC BY 4.0.

For code, please open an issue to discuss the change before sending a large pull request.

## Acknowledgements

The physics notes build on published work by Dr. Dave Alciatore and others, and on the open-source [pooltool](https://github.com/ekiefl/pooltool) simulator. See the [references](docs/research/references.md).

## License

[MIT](LICENSE) © 2026 skitzofrenzy

Terms of use, privacy policy and third-party notices: [docs/legal](docs/legal/README.md).
