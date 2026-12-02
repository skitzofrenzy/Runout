package com.runout.app.planning

import com.runout.engine.math.Vec2
import com.runout.engine.physics.CueBallSpinPreset
import com.runout.engine.physics.TipOffset
import com.runout.engine.planner.RestTargetCandidate
import com.runout.engine.planner.RestTargetSolver
import com.runout.engine.planner.RollingPlanState
import com.runout.engine.planner.StepOverride

/** How a request to stop the cue ball at a chosen spot ended. */
internal enum class ChosenStopOutcome {
    /** A stroke reaches the spot (within [RestTargetSolver.REACHABLE_MISS_METERS]) and is now the focused step's edit. */
    APPLIED,

    /** No stroke reaches the spot. Nothing was changed; [ChosenStopResult.closest] is the nearest stop that can be had. */
    NOT_REACHED,

    /** The search itself broke down. Nothing was changed and there is nothing to show but the failure. */
    FAILED,
}

/**
 * The planner's own stroke at the focused step as the player saw it before changing anything, for the comparison with
 * the chosen one: its speed on the quarter-step scale, its tip, the spin family it arrives with at the object ball (classified
 * as [RestTargetCandidate.family] is, so the two compare) and where the cue ball rests.
 */
internal data class PlannerStroke(
    val speedUnits: Double,
    val tip: TipOffset,
    val family: CueBallSpinPreset,
    val rest: Vec2,
)

/**
 * The next shot of a plan as the cue ball's stop leaves it: the ball, its centre-to-centre distance from the cue ball
 * (metres), the absolute cut angle of the pot (radians) and the player's chance to make it.
 */
internal data class NextBallLeave(
    val ballNumber: Int,
    val distanceMeters: Double,
    val cutAngleRadians: Double,
    val makeProbability: Double,
)

/**
 * What came of asking for the cue ball to stop at [target] on the focused step ([stepNumber], counted from the base
 * table): everything the shot card needs.
 *
 * - **The ways there.** [candidates] are the strokes the search offered, the best first, each with its speed, tip, spin
 *   family, cushions on the cue ball's route, make chance, where it stops and how far that is from [target]
 *   ([RestTargetCandidate.missMeters]). [appliedIndex] is the one that is the step's edit (`null` when nothing was
 *   applied); [applied] and [closest] read it. Only a candidate that reaches the spot can be applied, see [canPick].
 * - **How close.** [missMeters]: the applied stroke's distance from [target], or, when nothing was applied, the closest
 *   stop's. Not reached ([ChosenStopOutcome.NOT_REACHED]): [closest] is that stop, with its [RestTargetCandidate.finalHeading]
 *   for saying whether it falls short of the spot or runs past it. [candidates] is empty when no stroke pots the ball at all.
 * - **Against the planner.** [plannerStroke] is the planner's own stroke at this step; the applied stroke is [applied]
 *   (and [appliedSpeedMps] is its speed in m/s). Either is `null` when not known (a step reopened without its original).
 *   The comparison is always with the planner's stroke, never with an earlier chosen one.
 * - **The next ball.** [appliedLeave] and [plannerLeave] describe the next shot of the re-planned window and of the
 *   planner's own window; `null` when that window has no second shot (a one-shot horizon, the last ball of the rack).
 *   [plannerLeave] is also given when nothing was applied. The next ball may be another one than the planner's.
 * - **Speed.** [usualTopSpeedUnits] is the player's own ceiling: a stroke above it ([aboveUsualTopSpeed]) is offered, but
 *   the player is told it is harder than usual.
 *
 * [focusOverride] and [focusEdited] are the state of the focused step this result is about (the chosen stroke's override
 * and edit mark, or what the step held when nothing was applied); [holdsFor] is true only while the plan still shows it,
 * so any other edit, a reset or a restart ends it.
 */
internal data class ChosenStopResult(
    val stepNumber: Int,
    val target: Vec2,
    val outcome: ChosenStopOutcome,
    val candidates: List<RestTargetCandidate>,
    val appliedIndex: Int?,
    val appliedSpeedMps: Double?,
    val plannerStroke: PlannerStroke?,
    val plannerLeave: NextBallLeave?,
    val appliedLeave: NextBallLeave?,
    val usualTopSpeedUnits: Double,
    val focusOverride: StepOverride?,
    val focusEdited: Boolean,
) {
    /** The stroke that is the step's edit, or `null` when nothing was applied. */
    val applied: RestTargetCandidate?
        get() = appliedIndex?.let { candidates.getOrNull(it) }

    /** True when a stroke reaches the spot and is applied. */
    val reachable: Boolean
        get() = outcome == ChosenStopOutcome.APPLIED

    /** The nearest stop the search found when none reaches the spot, or `null`. */
    val closest: RestTargetCandidate?
        get() = if (outcome == ChosenStopOutcome.NOT_REACHED) candidates.firstOrNull() else null

    /** How far the stop is from [target], in metres: the applied stroke's, or else the closest one's; `null` when there is none. */
    val missMeters: Double?
        get() = (applied ?: closest)?.missMeters

    /** True when the applied stroke is harder than [usualTopSpeedUnits], the most the planner suggests to this player. */
    val aboveUsualTopSpeed: Boolean
        get() = applied?.let { it.speedUnits > usualTopSpeedUnits } ?: false

    /** The indices into [candidates] of the strokes that reach the spot, in order: the ways to get there. */
    val reachableIndices: List<Int>
        get() = candidates.indices.filter { reaches(candidates[it]) }

    /** True when candidate [index] can be applied now: it reaches the spot and is not the applied one. */
    fun canPick(index: Int): Boolean =
        outcome == ChosenStopOutcome.APPLIED && index != appliedIndex && candidates.getOrNull(index)?.let(::reaches) == true

    /** True while [state] shows exactly what this result was worked out for. */
    fun holdsFor(state: RollingPlanState): Boolean =
        state.focusIndex + 1 == stepNumber && state.isFocusEdited == focusEdited && state.focusOverride == focusOverride

    private fun reaches(candidate: RestTargetCandidate): Boolean =
        candidate.missMeters <= RestTargetSolver.REACHABLE_MISS_METERS
}
