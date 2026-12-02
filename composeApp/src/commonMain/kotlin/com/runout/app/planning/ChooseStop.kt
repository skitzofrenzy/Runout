package com.runout.app.planning

import com.runout.engine.math.Vec2
import com.runout.engine.model.GameRulesState
import com.runout.engine.model.PlayerProfile
import com.runout.engine.model.TableLayout
import com.runout.engine.model.TableSpec
import com.runout.engine.physics.CueBallSpinPreset
import com.runout.engine.physics.SpinPhysics
import com.runout.engine.planner.PlannedShotStep
import com.runout.engine.planner.RestTargetResult
import com.runout.engine.planner.RestTargetSolver
import com.runout.engine.planner.RollingPlanState
import com.runout.engine.planner.StepOverride
import kotlin.coroutines.cancellation.CancellationException
import kotlin.math.abs

/** Looks for the strokes that stop the cue ball at a spot; see [solveChosenStop]. */
internal typealias StopSolver = (
    layout: TableLayout,
    rules: GameRulesState,
    profile: PlayerProfile,
    step: PlannedShotStep,
    target: Vec2,
    shouldStop: () -> Boolean,
) -> RestTargetResult

/**
 * The strokes that bring the cue ball to rest nearest [target] on [step]'s shot from [layout], up to
 * [MAX_WAYS_TO_GET_THERE] of them ([RestTargetSolver.solve]). Blocking: call from a background dispatcher.
 */
internal fun solveChosenStop(
    layout: TableLayout,
    rules: GameRulesState,
    profile: PlayerProfile,
    step: PlannedShotStep,
    target: Vec2,
    shouldStop: () -> Boolean,
): RestTargetResult = RestTargetSolver.solve(layout, rules, profile, step, target, MAX_WAYS_TO_GET_THERE, shouldStop)

/** The most strokes a request for a stop offers (the owner's choice: up to three ways to get there). */
internal const val MAX_WAYS_TO_GET_THERE: Int = 3

/** What a stop command left behind: the plan to show and the results of the stop requests, by step number. */
internal class StopStep(val state: RollingPlanState?, val results: Map<Int, ChosenStopResult>)

/**
 * Runs the stop command [command] against [state] and the [results] known so far. A stop is not a planner call of its
 * own: it works out a stroke ([solve]) and then plans the chosen one as the focused step's edit through [replan], so the
 * edit mark, Reset, Next and the Played record all work as for any other edit.
 *
 * - [PlanCommand.ChooseStop]: the strokes for the spot are searched for the focused step's own object ball and pocket,
 *   and the best is applied when it reaches the spot ([RestTargetSolver.REACHABLE_MISS_METERS]). When none does, or the
 *   search fails, [state] is returned as it is, with a result that says so.
 * - [PlanCommand.PickStop]: another reachable stroke of the result the pick was made from is applied. It is ignored when
 *   that result is no longer the one on screen (a newer spot, an edit since), or the stroke does not reach the spot.
 *
 * [shouldStop] is polled by the search and the re-plan; when it trips, [state] and [results] come back as they were.
 * [wasStopped] says so for the timing line. Blocking: call from a background dispatcher.
 */
internal fun applyStopCommand(
    state: RollingPlanState?,
    command: PlanCommand.Stop,
    results: Map<Int, ChosenStopResult>,
    solve: StopSolver,
    replan: PlanCommandRunner,
    shouldStop: () -> Boolean,
    wasStopped: () -> Boolean = { false },
): StopStep {
    val unchanged = StopStep(state, results)
    if (state == null || state.isRackComplete) return unchanged
    val step = state.focusStep ?: return unchanged
    val run = StopRun(state, step, replan, shouldStop, wasStopped)
    return when (command) {
        is PlanCommand.ChooseStop -> chooseStop(run, command.target, results, solve)
        is PlanCommand.PickStop -> pickStop(run, command, results)
    }
}

private class StopRun(
    val state: RollingPlanState,
    val step: PlannedShotStep,
    val replan: PlanCommandRunner,
    val shouldStop: () -> Boolean,
    val wasStopped: () -> Boolean,
) {
    val stepNumber: Int get() = state.focusIndex + 1
}

private fun chooseStop(
    run: StopRun,
    target: Vec2,
    results: Map<Int, ChosenStopResult>,
    solve: StopSolver,
): StopStep {
    val state = run.state
    val searched: RestTargetResult? = try {
        PlannerTiming.measure(
            op = PlannerTiming.OP_STOP_SOLVE,
            balls = state.focusLayout.objectBalls().size,
            horizon = state.horizon,
            deepAnalysis = state.deepAnalysis,
            fullRack = state.fullRack,
            stopped = run.wasStopped,
        ) {
            solve(state.focusLayout, state.focusRules, state.profile, run.step, target, run.shouldStop)
        }
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (failure: Exception) {
        null
    }
    if (searched != null && (searched.stopped || run.wasStopped())) return StopStep(state, results)
    val pick = plannerPick(state)
    val base = ChosenStopResult(
        stepNumber = run.stepNumber,
        target = target,
        outcome = ChosenStopOutcome.NOT_REACHED,
        candidates = searched?.candidates.orEmpty(),
        appliedIndex = null,
        appliedSpeedMps = null,
        plannerStroke = pick.stroke,
        plannerLeave = leaveOf(pick.next),
        appliedLeave = null,
        usualTopSpeedUnits = state.profile.maxSuggestedSpeedUnits,
        focusOverride = state.focusOverride,
        focusEdited = state.isFocusEdited,
    )
    return when {
        searched == null -> StopStep(state, results + (run.stepNumber to base.copy(outcome = ChosenStopOutcome.FAILED)))
        !searched.reachable || searched.candidates.isEmpty() -> StopStep(state, results + (run.stepNumber to base))
        else -> apply(run, results, base, index = 0)
    }
}

private fun pickStop(run: StopRun, command: PlanCommand.PickStop, results: Map<Int, ChosenStopResult>): StopStep {
    val result = results[run.stepNumber]
    if (result == null || !result.holdsFor(run.state) || result.target != command.target || !result.canPick(command.index)) {
        return StopStep(run.state, results)
    }
    return apply(run, results, result, command.index)
}

/**
 * Plans candidate [index] of [base] as the focused step's edit and records it as the applied one. When the planner does
 * not take the override as it is, nothing is applied and the failure is recorded.
 */
private fun apply(run: StopRun, results: Map<Int, ChosenStopResult>, base: ChosenStopResult, index: Int): StopStep {
    val state = run.state
    val step = run.step
    val candidate = base.candidates[index]
    val override = StepOverride(
        tip = candidate.tip,
        speedUnits = candidate.speedUnits,
        pocketId = step.pocketId,
        targetBallNumber = step.targetBall.number,
        targetBallId = step.targetBall.id,
    )
    val planned: RollingPlanState? = PlannerTiming.measure(
        op = PlannerTiming.OP_STOP_REPLAN,
        balls = state.focusLayout.objectBalls().size,
        horizon = state.horizon,
        deepAnalysis = state.deepAnalysis,
        fullRack = state.fullRack,
        stopped = run.wasStopped,
    ) {
        run.replan(state, PlanCommand.Edit(override), run.shouldStop)
    }
    if (run.wasStopped()) return StopStep(state, results)
    val focus = planned?.focusStep
    if (planned == null || focus == null || planned.focusOverride != override) {
        return StopStep(state, results + (run.stepNumber to base.copy(outcome = ChosenStopOutcome.FAILED, appliedIndex = null)))
    }
    val result = base.copy(
        outcome = ChosenStopOutcome.APPLIED,
        appliedIndex = index,
        appliedSpeedMps = focus.cueSpeedMps,
        appliedLeave = leaveOf(planned.window?.steps?.getOrNull(1)),
        focusOverride = planned.focusOverride,
        focusEdited = planned.isFocusEdited,
    )
    return StopStep(planned, results + (run.stepNumber to result))
}

/**
 * Keeps of [results] what [state] still shows: the focused step's result while [ChosenStopResult.holdsFor] says so, and
 * the applied result of any other step whose edit is still in place, so that stepping back onto it brings the result
 * with it. Everything else (a spot that was not reached, a stroke an edit replaced, a reset step) is dropped.
 */
internal fun pruneStopResults(results: Map<Int, ChosenStopResult>, state: RollingPlanState?): Map<Int, ChosenStopResult> {
    if (state == null || results.isEmpty()) return emptyMap()
    val focus = state.focusIndex + 1
    val kept = results.filter { (number, result) ->
        if (number == focus) {
            result.holdsFor(state)
        } else {
            result.outcome == ChosenStopOutcome.APPLIED && result.focusEdited && number in state.userEditedStepNumbers
        }
    }
    return if (kept.size == results.size) results else kept
}

/** The planner's own stroke at the focus of a state, and the shot it plans after it. */
private class PlannerPick(val stroke: PlannerStroke?, val next: PlannedShotStep?)

/**
 * The step as the planner showed it before the player's first edit, and the shot after it: the window at the focus, or,
 * when the focused step is edited, the one kept for resetting it ([RollingPlanState.editOrigins]). A step edited without
 * one falls back to the planner's remembered own choice, which has no next shot.
 */
private fun plannerPick(state: RollingPlanState): PlannerPick {
    val window = if (state.isFocusEdited) state.editOrigins[state.focusIndex + 1]?.view?.window else state.window
    val step = window?.steps?.firstOrNull() ?: state.defaultFocusStep
    return PlannerPick(step?.let { strokeOf(it, state.focusLayout.table) }, window?.steps?.getOrNull(1))
}

private fun strokeOf(step: PlannedShotStep, table: TableSpec): PlannerStroke {
    val arrival = SpinPhysics.computePreImpactCueState(
        cueSpeedMps = step.cueSpeedMps,
        tip = step.recommendedTip,
        cueToGhostDistanceMeters = step.compensatedAim.geometricAim.cueToGhostDistanceMeters,
        table = table,
    )
    val family: CueBallSpinPreset = RestTargetSolver.familyOf(arrival.state)
    val rest = step.resultingLayout?.cueBall()?.position ?: step.uncertainty.nominalLandingPosition
    return PlannerStroke(step.recommendedSpeedUnits, step.recommendedTip, family, rest)
}

/** The leave that [next], the shot planned after a stop, is played from. */
private fun leaveOf(next: PlannedShotStep?): NextBallLeave? {
    val aim = next?.compensatedAim?.geometricAim ?: return null
    return NextBallLeave(
        ballNumber = next.targetBall.number,
        distanceMeters = aim.cueBallPos.distanceTo(aim.objectBallPos),
        cutAngleRadians = abs(aim.cutAngleRadians),
        makeProbability = next.uncertainty.makeProbability,
    )
}
