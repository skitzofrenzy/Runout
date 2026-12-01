# Roadmap

Milestones are ordered so that each one ships something usable on its own. Sizes are relative (S, M, L, XL) rather than dates, because this is a part-time project.

**Where it stands:** Milestones 0 to 5 are built: the code and its unit tests exist. Milestone 6, the player loop, is in progress: its table updates, recorded shots (fouls and ball in hand included), drill guide, run-out chances, stats, what a miss costs in the plan and plans that use the player's own recorded numbers are built. Built is not validated: the app has been walked through on one Android phone, but nothing has been run on a real table photo, iOS has not been built, and Milestone 2's accuracy target has not been measured on real photos. The [handover](handover.md) lists what runs on sample data.

## Milestone 0: Research and engine prototype *(done)* · M

Goal: prove the core maths before building UI.

- Research notes in [research/](research/) and architecture decision in [adr/](adr/0001-cross-platform-kmp-compose.md).
- Kotlin Multiplatform Gradle project with a `composeApp` module (Compose Multiplatform for Android and iOS, plus `iosApp` Swift entry sources, `Info.plist`, and configuration; `.xcodeproj` generation pending macOS) and a pure KMP `engine` module (`commonMain`) that has no platform or UI dependencies, so physics and planning can be unit-tested on the JVM.
- Continuous integration (GitHub Actions): build, unit tests and lint on pushes to `main` and `feature/**` and on pull requests.
- Engine: table and ball model, ghost-ball aiming, cut angle, cue ball paths for stun, follow and draw (90° and 30° rules).
- A one-shot-ahead planner that ranks the legal shots on a layout.
- A minimal screen that draws a layout and the recommended shot lines.

**Done when:** the engine takes a table layout and returns a ranked list of shots with aim lines, covered by unit tests that run in CI.

## Milestone 1: MVP *(built)* · L

- Table editor: choose a table size and drag balls into place.
- Game setup: 8-ball (solids or stripes), 9-ball and 10-ball; drag to match ball colours to numbers.
- Shot lines: aim line, ghost ball, cut angle, and the cue ball path for stun, follow and draw.
- Basic position play: recommend the next shot and show where the cue ball goes.
- Player profile: a questionnaire for speed and spin scales.
- Rules and FAQ: searchable and offline. It has since grown a Fouls & Legal Shots section: what makes a shot legal in 8, 9 and 10-Ball and every standard foul, each citing the WPA rule and noting where league rules differ (39 entries in all).

**Done when:** a player can set up a layout by hand and get a sensible shot recommendation with lines.

## Milestone 2: Photo detection *(built; accuracy target not yet measured)* · L

- Capture screen with a framing guide.
- Table detection and perspective correction, with draggable corners as a fallback.
- Ball detection and identification.
- Game type suggestion, always confirmed by the player.
- Confirm/correct screen that reuses the Milestone 1 table editor.

**Done when** (proposed targets): on a held-out set of real table photos, ball centres are within 1 cm of the true position (median) and photos need no more than one correction on average.

**Status:** the capture, detection and confirm screens are built and unit-tested on synthetic frames, but this target has not been measured, because no held-out set of real photos exists yet. Far-rail positions from low-angle photos can be 7–9 cm out. The milestone is therefore built, not met.

## Milestone 3: Strategy *(built)* · XL

- Event-based physics with spin effects: throw, squirt, swerve and english off the cushion.
- Pockets with a mouth, a shelf, jaw facings and a fall edge (WPA equipment specifications where they give a number): a slow ball can stop on the shelf and a ball can rattle between the facings, and the make probability uses the same pocket as the simulation.
- An execution-error model built from the player profile.
- Misses judged under the WPA legal-shot rule from the simulations the planner already runs, so that of two equal pots the one whose misses are legal ranks first (a foul gives the opponent ball in hand). The run-out chance itself is unchanged.
- Multi-shot planner: 1–5 shots ahead (3 by default; beyond the horizon a one-shot look-ahead values the cue ball's stop), plus a deep-analysis mode of as many shots as there are balls, at most six.
- Heat zones for the next ball, with the one after it weighted at a quarter.
- Problem-ball detection and break-out suggestions.
- Speed and spin advice on one shared 0–10 speed scale, set by how far the ball rolls (speed 5 is a lag), so a speed means the same distance for every player and every screen.

**Done when:** in simulated racks with a fixed skill level, the planner runs out measurably more often than a greedy "easiest shot next" baseline.

## Milestone 4: Calibration *(built)* · L

- Overhead video ball tracking and fitting in the engine (the screens run on bundled sample sessions).
- Calibration drills for cloth speed, cushion rebound, cushion angle and throw.
- Table level check with the tilt sensor, and a slow-roll test.
- Saved table profiles (stored on the device).

**Done when:** parameters fitted from a calibration session predict held-out shots on the same table better than the defaults.

## Milestone 5: Extras *(built)*

- Snooker strategy: red-to-colour break building with WPBSA colour re-spotting, endgame colour clearance, and baulk-return safety / snooker-deficit scoring.
- Interactive tutorials and scored drills linked directly into the table planner.
- Tools: pool race and snooker scorekeeper (the pool race counts fouls in a row, with the WPA warning at two and the loss of the rack at three in 9-Ball and 10-Ball), shot clock with per-rack extensions, practice log, and an acoustic break-speed estimator (the screen runs on sample audio; live microphone capture is not implemented).
- Rule variants: UK eight-ball (blackball) and WPA/BCAPL vs. APA/bar-rule comparisons.

**Done when:** a player can evaluate snooker break and safety lines, launch interactive tutorials or scored drills directly on the table planner, track scores, shot clock, and drill logs offline, and estimate break speed from audio envelopes (sample audio for now).

## Milestone 6: The player loop *(in progress)*

Goal: close the loop between the plan and the real table. Play the shot, tell Runout what happened, and let the numbers show what to practise.

- Defaults screen: the plan length a new plan starts with (1 to 5 shots, or Full rack, which plans five shots at once and the rest of the rack one shot at a time), what the Next button does, and whether the run-out chance and safety success are shown.
- Record what I played: **Played ›** after a shot asks whether it dropped, then the table is updated by dragging the balls or from a photo of the table, and the plan carries on from the real table. An optional **Was it a foul?** row records a scratch, no cushion, wrong ball first, a ball off the table or another foul; a foul ends the run and gives ball in hand (Place the cue ball), puts the game ball back in 9-Ball and 10-Ball, and loses the rack on the 8 in 8-Ball. Each shot is kept on the device only, as ball numbers and positions plus the foul, and can be deleted in Defaults.
- Run-out chance on screen: a position-aware estimate under the step bar, a safety's success rate, and in Pro a simulated run-out rate played out 100 times on demand. The estimate is first-order and assumes every ball is played.
- Stroke speed and the table in the planner: the chance to pot falls as the stroke gets harder, suggested strokes stay within the skill level's highest speed, and a table can carry a hard-shot limit from the player's report. **How does this table play?** records that report (speed, pockets, rails, hard shots, a note) on the saved table.
- Drill guide: a drill, or the table and shot on the Plan tab, drawn over a photo of the player's own table (ball spots, aim line, diamond lines, a 10 cm ruler), or over the live camera view on Android.
- My Stats & Training: from the recorded shots, how often shots are made against what the plan expected by shot type, where the cue ball stops against the plan, the player's speed tendency, a personal aim-error estimate, the last miss with **Practise this shot**, and a training plan of up to three of 11 drills (also on Home from 20 shots).
- Realism work made along the way: a fuller cushion model, friction between the balls on follow and draw, swerve with english, a camera pose fitted to each photo, tutorials that replay the simulated shot in real time, and pockets with a real mouth, shelf and facings, drawn with the cloth running into the mouth up to the fall edge.
- Plans with the player's own numbers: with **Use my stats in plans** on (possible from 20 recorded shots), the planner uses the aim error and speed slope fitted to the recorded shots instead of the setup answers; **Speed advice** tells the player to play a touch softer or harder on a saved table where their shots clearly run long or short.
- What a miss costs: an **If it misses** line on the shot card says whether most misses of the shot would be fouls (Pro gives the share and the likeliest foul), and an edit that makes the shot a foul as played, such as a speed so soft that nothing reaches a cushion, is named as one.
- Choose where the cue ball stops: drag the focused shot's stop on the table and Runout finds the strokes on the same ball and pocket that stop the cue ball nearest that spot, with their speed, spin, cushion route, how close they get and the leave on the next ball compared with the plan. A stroke is applied only when it reaches the spot (within 10 cm); Pro offers up to three ways. Speeds move in quarter steps across the app.

**Done when:** a player can record the shots they play, keep the plan in step with the real table (by hand or by photo), see how the results compare with what the plan expected, set up the suggested drills on their own table, and get plans that use their own recorded numbers.

**Status:** the items above are built and unit-tested (the fouls, ball in hand, the miss line and the new pockets by unit and Compose UI tests, and walked through on an Android phone on 2026-12-01), and the earlier ones were walked through on an Android phone with built-in sample photos; plans with the player's own numbers and speed advice have been checked by tests and on the phone only up to the point where 20 recorded shots are needed. The photo update, the drill guide and the live camera have not been tried with real table photos, and the live guide does not follow a moving phone. The statistics have been checked on synthetic shots only.

## Not planned for now

| Idea | Why not |
|---|---|
| Live AR overlay | Plain cloth gives AR tracking little texture to lock onto, so the lines drift. Still photos are more accurate. Worth revisiting if tracking improves. The drill guide's live camera view is a hand-adjusted guide: the player sets its corners on the screen, and it does not track the table when the phone moves. |
| Detecting spin from video | Phone cameras can't reliably see a ball rotate. Spin is inferred from the ball's path instead. |
| Jump and massé shots | They need airborne, 3D physics. Out of scope until the basic model is solid. |
| Online features | The app is planned to work fully offline. |
