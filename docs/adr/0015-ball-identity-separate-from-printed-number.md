# ADR 0015: Ball identity separate from the printed number (duplicate numbers on public tables)

- **Status:** Accepted
- **Date:** 2026-12-01

## Context

Public tables sometimes carry two balls with the same number, a spare from another set standing in for a lost ball. The photo confirm screen forced every number to appear once (picking a number another ball had swapped the two), because the rest of the app used the printed number as the ball's identity: the simulator, the aim check, the planners, the Played update, the stored working table and the shot records all found, removed or compared balls by number. With two balls of one number, potting one removed both, the twin of the target was left out of the collision simulation and the aim check, the saved working table was dropped at start, and a shot record could replay the other ball. The scan can also produce a twin on its own: a ball added by a tap when every number is in use keeps the number its colour suggests.

## Options Considered

- **Option A — Renumber duplicates in the confirm screen before planning:** No engine change, but a twin must take a free number, which changes its group in 8-ball when its own group is full and its turn in 9-ball and 10-ball, and the table then shows a number the ball does not carry.
- **Option B — A "plays as" alias beside the printed number:** Honest display, but the same failure when no free number of the right group exists.
- **Option C — A stable ball id beside the printed number, with game rules for duplicates (Selected):** The printed number keeps deciding colour, group, rotation order and the game ball; identity moves to an id.

## Decision

- **Model.** `Ball` has an `id`, unique within a `TableLayout` and defaulting to `number`. A ball whose number appears once has `id == number`; a second ball of a number gets an id from 100 (`Ball.FIRST_DUPLICATE_ID`). The cue ball is id 0. `TableLayout` gains `ballById`, `ballsNumbered`, `withoutBall`, `hasDistinctIds` and `repeatedNumbers`; `withBallPosition` moves the ball with that id only.
- **Identity by id, rules by number.** The simulator carries ids through (`DisplacedBallPath.ballId`, `ShotMotionEvent.ballId`, `BallStateAtTime.ballId`, `PottedBall.ballId`) and rebuilds the resulting table with them. Aim obstacles, the first ball met on a cue line, every planner's "table after the pot", lookups of a step's target, the beam's de-duplication of first shots, the rolling plan's pinned target (`StepOverride.targetBallId`, `CandidateShot.targetBallId`), the Played update and ball drags use the id. Legal targets, groups, the game ball, colours and labels use the number. A respotted game ball keeps its id.
- **Rules for duplicates.** Only 8-Ball and UK 8-ball (Blackball) plan a duplicate: it counts in its printed group, so two 3s are two solids and the 8 is on only when both are down. A second cue ball, a second game ball for the chosen game (the 8 in 8-Ball and Blackball, the 9 in 9-Ball, the 10 in 10-Ball), and in 9-Ball and 10-Ball any repeated number pause planning (`PlanningReadinessValidator`: `DUPLICATE_CUE_BALL`, `DUPLICATE_END_BALL`, `DUPLICATE_ROTATION_NUMBER`). Rotation games play the balls in number order, and choosing which of two 3s is "the" 3 has no rule to lean on. Snooker is unchanged.
- **Detection is unchanged.** The photo pipeline still gives each number at most once ([computer vision](../research/computer-vision.md)). In the review, choosing a number another ball has keeps both balls; **Swap instead** exchanges them on purpose. A conflict card lists the duplicates, going on asks **Keep duplicate numbers?** once for that set, a second cue ball blocks at once, and Step 3 judges the chosen game ([design guide §6](../design_guide.md#ball-numbers-and-duplicates)). Each reviewed ball keeps the id of the expected ball it matched in a photo update, so a twin stays itself after a shot.
- **Storage.** The working table's balls and the shot records' ball spots gain an optional `id`, and a record's planned shot a `targetBallId`, each written only where it differs from the number; a payload without them reads with ids equal to numbers, and a record that holds one number twice without ids reads with distinct ids (the first keeps the number). The working table refuses two balls with one id or two cue balls. No version changes and no database migration: the fields are additive, no reader gates on the version, and balls live in the JSON payloads ([ADR 0011](0011-on-device-shot-records-and-player-model.md)).

## Consequences

- **Positive:** tables with a duplicate ball plan correctly in 8-ball, survive a restart and record correctly; tables without duplicates behave and are stored exactly as before; the player model fits a shot at a twin with that twin's geometry.
- **Trade-offs and limits:** an identity site left on the number is wrong only on tables with duplicates, so tests run the simulation, the aim check and the 8-ball planner on twin layouts. An older build drops a stored working table that holds a duplicate. The "spare plays as the missing number" convention is not modelled, and 9-Ball and 10-Ball refuse duplicates rather than playing both balls of the lowest number. The Edit Balls tray cannot add a twin; it takes the second one off first. Display names a twin as "Ball #3 · 2" in the photo review only; the plan's texts say "#3".

## Code References

- `engine/src/commonMain/kotlin/com/runout/engine/model/` (`Ball.kt`, `TableLayout.kt`)
- `engine/src/commonMain/kotlin/com/runout/engine/physics/` (`TableCollisionSimulator.kt`, `GhostBallAiming.kt`, `ShotTimelineAnimator.kt`)
- `engine/src/commonMain/kotlin/com/runout/engine/planner/` (`MultiShotPlanner.kt`, `RollingRunoutPlanner.kt`, `OneShotPlanner.kt`, `RunoutOdds.kt`, `StrokeSampler.kt`, `FallbackShotAdvisor.kt`, `HeatZoneMap.kt`, `PlanningReadinessValidator.kt`)
- `engine/src/commonMain/kotlin/com/runout/engine/rules/FoulRules.kt`, `engine/src/commonMain/kotlin/com/runout/engine/profile/ShotAttemptRecord.kt`
- `composeApp/src/commonMain/kotlin/com/runout/app/ui/PhotoReviewDuplicates.kt`, `PhotoCaptureAndConfirmScreen.kt`
- `composeApp/src/commonMain/kotlin/com/runout/app/planning/TableUpdateSession.kt`, `composeApp/src/commonMain/kotlin/com/runout/app/ui/SampleLayouts.kt`
- `composeApp/src/commonMain/kotlin/com/runout/app/storage/` (`SavedWorkingTable.kt`, `db/dto/ShotAttemptDto.kt`)
