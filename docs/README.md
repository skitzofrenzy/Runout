# Runout documentation

Design notes and research for Runout. Nothing here is final: the notes change as the prototype answers open questions.

## Start here

- [Handover](handover.md): where the project stands, what has been decided and why, and what to do next.
- [Design guide](design_guide.md): UX/UI architecture, onboarding, navigation, progressive disclosure (`Simple` vs. `Pro`), visual tokens, and screen blueprints.
- [Roadmap](roadmap.md): milestones, what each one delivers, and what is not planned.
- [ADR-0001: Cross-platform KMP and Compose Multiplatform](adr/0001-cross-platform-kmp-compose.md): why Runout uses Kotlin Multiplatform and Compose Multiplatform for Android and iOS.
- [Legal documents](legal/README.md): terms of use, privacy policy, third-party notices and the store-form checklist.

## Research

| Note | Covers |
|---|---|
| [Feasibility](research/feasibility.md) | How hard each feature is, the main risks, and how to reduce them |
| [Computer vision](research/computer-vision.md) | Table detection, ball detection and identification, game type suggestion |
| [Physics](research/physics.md) | Ball, cloth and cushion model; spin effects; simulation method |
| [Strategy engine](research/strategy-engine.md) | Shot search, heat zones, problem balls |
| [Calibration](research/calibration.md) | Player profile, table calibration drills, table level |
| [Rules and content](research/rules-and-content.md) | Rule sources and licensing, FAQ, tutorials, extra tools |
| [References](research/references.md) | Books, papers and open-source projects |

## Conventions

These conventions are confirmed and implemented in the code.

- **Units:** SI inside the engine (metres, seconds, radians, kilograms). The UI converts to player-friendly units.
- **Table coordinates:** origin at the head-end left corner of the cushion-nose rectangle, measured at the cushion noses. The head end is the end you break from. *x* runs along the long side towards the foot end; *y* runs across the table.
- **Playing surface:** the slate a ball's centre can reach (`PlayingSurface`). It is the cushion-nose rectangle plus, at every pocket, the mouth between the jaw tips and the shelf behind it up to the fall edge, where a ball drops ([pockets](research/physics.md#pockets-mouth-shelf-and-fall-edge), [ADR-0014](adr/0014-pocket-mouth-facings-and-fall-edge.md)). Balls are placed, dragged and detected on it, so a ball can rest on a shelf. The nose rectangle stays the measuring frame: table coordinates, the lines drawn on the table and the heat-zone grid are laid out on it.
- **Ball numbering:** pool balls use their numbers (0 for the cue ball). Snooker balls use their colour names. A ball's printed number decides its colour, group, rotation order and whether it is the game ball; its `id` tells it from another ball of the same number and equals the number unless the number is on the table twice, when the second ball gets an id from 100 ([ADR-0015](adr/0015-ball-identity-separate-from-printed-number.md)).
- **Versions:** every user-facing release raises the version in `gradle.properties` (`runout.versionName` and `runout.versionCode`), in `iosApp/iosApp/Info.plist` and as a new top section of `CHANGELOG.md`, which the in-app What's New screen shows. A release that adds a feature or changes how one works raises the minor version (`0.3.0`); fixes and small tweaks raise the patch (`0.3.1`). The build number goes up by one every release.
- **Docs follow the code:** a change that alters a design described here updates the note in the same pull request.
