package com.runout.app.ui

import com.runout.app.planning.ChosenStopOutcome
import com.runout.app.planning.ChosenStopResult
import com.runout.app.planning.NextBallLeave
import com.runout.app.planning.PlannerStroke
import com.runout.engine.math.Vec2
import com.runout.engine.model.CushionId
import com.runout.engine.physics.CueBallSpinPreset
import com.runout.engine.physics.TipOffset
import com.runout.engine.planner.RestTargetCandidate
import kotlin.math.PI

/** The spot the fixtures ask the cue ball to stop at. */
internal val stopSpot = Vec2(1.0, 1.0)

/** Where the planner's own stroke stops in the fixtures. */
internal val plannerRest = Vec2(1.5, 0.8)

/** The planner's own stroke: speed 7, a little draw, by default. */
internal fun plannerStroke(
    speed: Double = 7.0,
    height: Double = -0.10,
    side: Double = 0.0,
    family: CueBallSpinPreset = CueBallSpinPreset.DRAW,
) = PlannerStroke(speed, TipOffset(sideRatio = side, verticalRatio = height), family, plannerRest)

/** One stroke the search offered: by default draw at speed 6.25, off the right long and foot cushions, 4 cm from the spot. */
internal fun stopCandidate(
    speed: Double = 6.25,
    height: Double = -0.30,
    side: Double = 0.0,
    family: CueBallSpinPreset = CueBallSpinPreset.DRAW,
    cushions: List<CushionId> = listOf(CushionId.RIGHT, CushionId.FOOT),
    miss: Double = 0.04,
    make: Double = 0.88,
    rest: Vec2 = stopSpot,
    heading: Vec2? = Vec2(1.0, 0.0),
) = RestTargetCandidate(
    tip = TipOffset(sideRatio = side, verticalRatio = height),
    speedUnits = speed,
    achievedRest = rest,
    missMeters = miss,
    makeProbability = make,
    family = family,
    cushions = cushions,
    finalHeading = heading,
)

/** The next shot as a leave leaves it. */
internal fun nextLeave(ball: Int, centimetres: Double, cutDegrees: Double, make: Double) =
    NextBallLeave(ball, centimetres / 100.0, cutDegrees * PI / 180.0, make)

/** A result for the focused step with the given strokes; by default one reached stroke with a better leave than the plan's. */
internal fun chosenStopResult(
    candidates: List<RestTargetCandidate> = listOf(stopCandidate()),
    outcome: ChosenStopOutcome = ChosenStopOutcome.APPLIED,
    appliedIndex: Int? = if (outcome == ChosenStopOutcome.APPLIED) 0 else null,
    stroke: PlannerStroke? = plannerStroke(),
    plannerLeave: NextBallLeave? = nextLeave(4, 85.0, 32.0, 0.86),
    appliedLeave: NextBallLeave? = nextLeave(4, 40.0, 15.0, 0.94),
) = ChosenStopResult(
    stepNumber = 1,
    target = stopSpot,
    outcome = outcome,
    candidates = candidates,
    appliedIndex = appliedIndex,
    appliedSpeedMps = 1.43,
    plannerStroke = stroke,
    plannerLeave = plannerLeave,
    appliedLeave = if (outcome == ChosenStopOutcome.APPLIED) appliedLeave else null,
    usualTopSpeedUnits = 9.5,
    focusOverride = null,
    focusEdited = false,
)
