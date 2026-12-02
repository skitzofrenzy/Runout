# ADR 0012: Speed–accuracy law and the per-table hard-shot limit

- **Status:** Accepted *(extends [ADR-0008](0008-aim-error-make-probability-and-blocker-shadows.md): the cue-line error now depends on stroke speed)*
- **Date:** 2026-11-29

## Context

The make probability of ADR-0008 used one cue-line error whatever the speed of the stroke, so a harder stroke was never less likely to drop than a soft one, and the planners could prefer a hard stroke for position at no cost. Real players are less accurate the harder they hit, and on some tables hard shots jump off at a cushion. The model has no airborne physics (a ball pressed down by a cushion at its nose height does not hop), so it cannot predict jumping.

## Options Considered

- **Option A — Keep a speed-independent error:** Simple, but the advice drifts toward hard strokes.
- **Option B — A speed-dependent error and simulated airborne balls:** Needs a 3D model and measurements that are not available.
- **Option C — A linear speed–accuracy law, and a hard-shot limit that the player reports for the table (Selected):** One estimated parameter, and the planner avoids strokes the player says jump on that table.

## Decision

- **Law.** `cueLineSpreadAt(v) = σ · ((1 − β) + β · v / v_ref)`, σ the player's aim error (the spread at v_ref = 2.0 m/s), β = 0.5 by default, floor 1e-4 rad. It follows Schmidt, Zelaznik, Hawkins, Frank and Quinn (1979), *Psychological Review* 86(5):415–451, who found that the spread of rapid aimed movements grows linearly with speed. **β is an estimate**: no pool-specific value is known, and the player's own shots replace it when fitted. `cueLineErrorStdRad` starts from it (side spin still adds in quadrature); the speed error stays a fixed fraction of the speed. Skill-level anchors are unchanged because they are defined at v_ref.
- **Pruning stays exact.** `makeProbabilityUpperBound` takes the smallest spread any stroke of the search can have (the slowest stroke, including the refinement floor), checked by a property test over 23,940 strokes for β in {0, 0.5, 1}.
- **Ceiling.** Planners never suggest a stroke above `maxControlledSpeedMps`; a speed the player chooses is evaluated, not clamped.
- **Hard-shot limit.** `TableSpec.hardShotLimitMps` (null = none, above 0.3 m/s) is set from the table feedback sheet ("Sometimes jump", with a speed). The simulator reports the fastest cushion contact of any ball (`maxCushionImpactSpeedMps`), and a stroke whose nominal simulation exceeds the limit is rejected like a scratch: in the run-out search, the one-shot ranking and the fallback advice, and refused with a message when the player edits a rolling plan. Sampled runs count such a ball as a foul. The limit is the player's input, not a prediction.

## Consequences

- **Positive:** recommendations shift toward softer strokes; make probability, landing cloud and sampled strokes share one error model; a table with no limit plans exactly as before.
- **Known limits:** β is an estimate and weakly identified from play; the cue-line error is evaluated at the nominal speed, not coupled to the three speed-error nodes; the perturbed strokes of the landing cloud are not checked against the limit; a limit set too low leaves no plan. The analytic make probability and the simulated pot rate disagree by up to about ±25 points on single-ball tests, which is an open model gap ([strategy engine](../research/strategy-engine.md#run-out-chance-simulated-rate-and-safety-success)).

## Code References

- `engine/src/commonMain/kotlin/com/runout/engine/model/PlayerProfile.kt` (`cueLineSpreadAt`, `speedAccuracySlope`, `REFERENCE_STROKE_SPEED_MPS`, `maxControlledSpeedMps`)
- `engine/src/commonMain/kotlin/com/runout/engine/planner/ExecutionErrorModel.kt` (`cueLineErrorStdRad`, `makeProbabilityUpperBound`)
- `engine/src/commonMain/kotlin/com/runout/engine/model/TableSpec.kt` (`hardShotLimitMps`, `ballLeavesTable`), `engine/src/commonMain/kotlin/com/runout/engine/physics/TableCollisionSimulator.kt` (`maxCushionImpactSpeedMps`)
- `engine/src/commonMain/kotlin/com/runout/engine/planner/MultiShotPlanner.kt`, `OneShotPlanner.kt`, `FallbackShotAdvisor.kt`, `RollingRunoutPlanner.kt`
- `composeApp/src/commonMain/kotlin/com/runout/app/planning/TableFeedbackEffects.kt`
