package com.runout.app.planning

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.runout.engine.math.Vec2
import com.runout.engine.model.GameRulesState
import com.runout.engine.model.PlayerProfile
import com.runout.engine.model.TableLayout
import com.runout.engine.planner.FallbackAdvice
import com.runout.engine.planner.FallbackShotAdvisor
import com.runout.engine.planner.OneShotPlanner
import com.runout.engine.planner.RollingPlanState
import com.runout.engine.planner.RollingRunoutPlanner
import com.runout.engine.planner.RunoutEstimate
import com.runout.engine.planner.RunoutOdds
import com.runout.engine.planner.RunoutPlan
import com.runout.engine.planner.ShotRecommendation
import com.runout.engine.planner.StepOverride
import kotlin.concurrent.Volatile
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.job
import kotlinx.coroutines.withContext

/**
 * One request to the rolling planner. Every command maps to one [RollingRunoutPlanner] call.
 */
internal sealed interface PlanCommand {
    /** Plan again from [layout] and [rules]: a new table, game, player or a moved ball. */
    data class Restart(
        val layout: TableLayout,
        val rules: GameRulesState,
        val profile: PlayerProfile,
        val horizon: Int,
        val deepAnalysis: Boolean,
        val fullRack: Boolean = false,
    ) : PlanCommand

    /**
     * Show [horizon] shots, the deep analysis or, with [fullRack], a five-shot window that the session then extends
     * to the end of the rack, from the current focus; accepted shots are kept.
     */
    data class Horizon(val horizon: Int, val deepAnalysis: Boolean, val fullRack: Boolean = false) : PlanCommand

    /** Override the focused step (`null` returns it to the planner's own choice). */
    data class Edit(val override: StepOverride?) : PlanCommand

    /** Take the first shot of [plan], one of the other routes on offer, as the focused step. Not an edit. */
    data class ChooseAlternative(val plan: RunoutPlan) : PlanCommand

    /**
     * A command that asks for the cue ball to stop at a chosen spot. Not a planner call of its own: the session works the
     * stroke out and plans it as the focused step's edit, see [applyStopCommand].
     */
    sealed interface Stop : PlanCommand

    /**
     * Stop the cue ball at [target] on the focused shot, with the plan's own object ball and pocket: the stroke that gets
     * nearest is applied as the step's edit when it reaches the spot.
     */
    data class ChooseStop(val target: Vec2) : Stop

    /**
     * Apply way number [index] of the result that was worked out for [target] (see [ChosenStopResult.candidates]). It does
     * nothing when that is no longer the result on screen.
     */
    data class PickStop(val index: Int, val target: Vec2) : Stop

    /** Accept the focused step and move on. */
    data object Advance : PlanCommand

    /** Reopen the previously accepted step. */
    data object Back : PlanCommand
}

/** Adds the next shot to an incomplete full-rack window; see [extendPlanWindow]. */
internal typealias PlanExtender = (RollingPlanState, () -> Boolean) -> RollingPlanState

/**
 * Adds one more shot to the full-rack window of [state] ([RollingRunoutPlanner.extendWindow] with one step). When
 * [shouldStop] trips the search is abandoned and [state] comes back as it was. Blocking: call from a background
 * dispatcher.
 */
internal fun extendPlanWindow(state: RollingPlanState, shouldStop: () -> Boolean): RollingPlanState =
    RollingRunoutPlanner.extendWindow(state, 1, shouldStop)

/** Works out the position-aware run-out estimate of a plan's window; see [estimatePlanWindow]. */
internal typealias RunoutEstimator = (RollingPlanState, () -> Boolean) -> RunoutEstimate?

/**
 * The position-aware run-out estimate of the window of [state] ([RunoutOdds.estimateWindow]), or `null` when there is no
 * window or [shouldStop] tripped (an interrupted estimate is never returned part-way). Blocking: call from a background
 * dispatcher.
 */
internal fun estimatePlanWindow(state: RollingPlanState, shouldStop: () -> Boolean): RunoutEstimate? =
    RunoutOdds.estimateWindow(state, shouldStop)

/** Runs one [PlanCommand]; see [applyPlanCommand]. */
internal typealias PlanCommandRunner = (RollingPlanState?, PlanCommand, () -> Boolean) -> RollingPlanState?

/**
 * Runs [command] against [state]. A [PlanCommand.Restart] rebases the running session onto the new table and rules
 * (keeping its memo of planner results) when the player is the same, and starts a fresh session otherwise or when
 * none exists; the horizon of the command is used either way. A [PlanCommand.Stop] is no planner call of its own and
 * changes nothing here: the session runs it with [applyStopCommand]. [shouldStop] is polled by the planner: when it
 * returns true the search is abandoned and the state comes back unchanged (see [RollingRunoutPlanner]). Blocking: call
 * from a background dispatcher.
 */
internal fun applyPlanCommand(
    state: RollingPlanState?,
    command: PlanCommand,
    shouldStop: () -> Boolean = { false },
): RollingPlanState? = when (command) {
    is PlanCommand.Restart -> {
        val horizon = command.horizon.coerceIn(1, RollingRunoutPlanner.MAX_HORIZON)
        if (state != null && state.profile == command.profile) {
            val deep = command.deepAnalysis && !command.fullRack
            val resized = if (
                state.horizon != horizon || state.deepAnalysis != deep || state.fullRack != command.fullRack
            ) {
                state.copy(horizon = horizon, deepAnalysis = deep, fullRack = command.fullRack)
            } else {
                state
            }
            val rebased = RollingRunoutPlanner.rebase(resized, command.layout, command.rules, shouldStop)
            // A stopped search gives back what it was given: hand on the state the caller passed in.
            if (rebased === resized) state else rebased
        } else {
            RollingRunoutPlanner.start(
                layout = command.layout,
                rules = command.rules,
                profile = command.profile,
                horizon = horizon,
                deepAnalysis = command.deepAnalysis,
                fullRack = command.fullRack,
                shouldStop = shouldStop,
            )
        }
    }
    is PlanCommand.Horizon -> state?.let {
        if (command.fullRack) {
            RollingRunoutPlanner.withFullRack(it, true, shouldStop)
        } else {
            RollingRunoutPlanner.withHorizon(it, command.horizon, command.deepAnalysis, shouldStop)
        }
    }
    is PlanCommand.Edit -> state?.let { RollingRunoutPlanner.setOverride(it, command.override, shouldStop) }
    is PlanCommand.ChooseAlternative -> state?.let { RollingRunoutPlanner.chooseAlternative(it, command.plan) }
    // A stop also produces a result for the screens, so the session runs it (see applyStopCommand); it is no planner call.
    is PlanCommand.Stop -> state
    PlanCommand.Advance -> state?.let { RollingRunoutPlanner.acceptAndAdvance(it, shouldStop) }
    PlanCommand.Back -> state?.let { RollingRunoutPlanner.back(it, shouldStop) }
}

/**
 * The fallback advice for [state]: a combination, kick or safety from [FallbackShotAdvisor] when the planner has no
 * shot at the focus, or only one whose make chance is below [FallbackShotAdvisor.DIRECT_POT_FLOOR]; `null` when the
 * focused shot is a reasonable pot, the rack is complete or the user has edited the focused step. The advisor makes the
 * final call. A separate read, not a planner command. Blocking: call from a background dispatcher.
 */
internal fun fallbackAdviceFor(state: RollingPlanState?): FallbackAdvice? {
    if (state == null || state.isRackComplete || state.isFocusEdited) return null
    val makeChance = state.focusStep?.uncertainty?.makeProbability
    if (makeChance != null && makeChance >= FallbackShotAdvisor.DIRECT_POT_FLOOR) return null
    return FallbackShotAdvisor.advise(state.focusLayout, state.focusRules, state.profile)
}

/**
 * True when the focused step is the user's edit and the controls that undo it ("Reset step", the sandbox panel's reset) should
 * be on offer; the planner's own answer, so every screen agrees.
 */
internal val RollingPlanState.showsFocusEdit: Boolean
    get() = isFocusEdited && !isRackComplete

/**
 * Drops commands that a later one makes pointless, keeping the order of the rest: everything before the last
 * [PlanCommand.Restart] (a restart replaces the whole session) and all but the last of consecutive
 * [PlanCommand.Edit]s or consecutive [PlanCommand.Horizon]s (each carries the complete setting). An edit also replaces
 * the stop commands right before it (it sets the stroke itself), a [PlanCommand.ChooseStop] replaces the stop commands
 * right before it (a new spot), and a [PlanCommand.PickStop] replaces a pick right before it. A stop never replaces an
 * edit: it works from the step the edit leaves. Advance, Back and ChooseAlternative are never dropped.
 */
internal fun coalescePlanCommands(commands: List<PlanCommand>): List<PlanCommand> {
    val lastRestart = commands.indexOfLast { it is PlanCommand.Restart }
    val live = if (lastRestart > 0) commands.subList(lastRestart, commands.size) else commands
    val out = ArrayList<PlanCommand>(live.size)
    for (command in live) {
        when (command) {
            is PlanCommand.Edit -> out.dropTrailing { it is PlanCommand.Edit || it is PlanCommand.Stop }
            is PlanCommand.ChooseStop -> out.dropTrailing { it is PlanCommand.Stop }
            is PlanCommand.PickStop -> out.dropTrailing(limit = 1) { it is PlanCommand.PickStop }
            is PlanCommand.Horizon -> out.dropTrailing(limit = 1) { it is PlanCommand.Horizon }
            else -> Unit
        }
        out += command
    }
    return out
}

/** Removes the commands at the end of the list that satisfy [matches], at most [limit] of them. */
private inline fun MutableList<PlanCommand>.dropTrailing(limit: Int = Int.MAX_VALUE, matches: (PlanCommand) -> Boolean) {
    var dropped = 0
    while (dropped < limit && lastOrNull()?.let(matches) == true) {
        removeAt(lastIndex)
        dropped++
    }
}

/** An edit that has been requested but is not yet reflected in [RollingPlanSession.state]. */
internal data class PendingEdit(val override: StepOverride?)

/**
 * Holds the rolling plan for the Plan and fullscreen screens.
 *
 * Handlers call [submit]; a single consumer ([run]) applies the commands in order on [computeDispatcher], so no two
 * planner calls overlap and an accepted step is never accepted twice. Edits and restarts wait a short moment and
 * are merged (see [coalescePlanCommands]) so dragging a slider or a ball plans once, not on every frame. While any
 * command is outstanding [isBusy] is true and the screens keep Next and Prev disabled.
 *
 * In full-rack mode a command leaves a five-shot window that may stop short of the end of the rack. [run] then
 * publishes that window at once and keeps adding one shot at a time (see [isExtending]), publishing after each, until
 * the window is complete. A command submitted meanwhile trips the stop hook of the extension step in progress and is
 * handled next, so an extension never holds up a newer command.
 *
 * A search never outlives the request that started it: [clear], a newer restart and, for a batch of edits (or of
 * horizon changes) alone, a newer edit (or horizon change) trip the stop hook of the search in progress, which gives up
 * at its next check; its result is thrown away. A failure in the planner is caught: the previous plan stays on screen,
 * [hasFailed] is set until the next plan succeeds, and the session keeps working.
 *
 * A [PlanCommand.ChooseStop] asks for the cue ball to stop at a spot: the stroke that gets nearest is searched for and, when
 * it reaches the spot, planned as the focused step's edit (see [applyStopCommand] and [chosenStop]); a spot no stroke
 * reaches changes nothing. A stop interrupts the way an edit does: a newer spot (or edit) stops a batch of stops that is
 * still running, and a stop is never applied to a plan that a pending restart is about to replace.
 *
 * Every window that is published (a command's result and each extension) comes with its position-aware run-out estimate,
 * worked out on the compute dispatcher with the same stop rule as the search that made the window, so the estimate on
 * screen always belongs to the window beside it. A restart onto another table, rules or player drops it at once, and
 * [clear] too; an estimate that was interrupted is not published.
 *
 * All members must be used from the main thread.
 */
internal class RollingPlanSession(
    private val computeDispatcher: CoroutineDispatcher = Dispatchers.Default,
    private val extendStep: PlanExtender = ::extendPlanWindow,
    private val estimateRunout: RunoutEstimator = ::estimatePlanWindow,
    private val solveStop: StopSolver = ::solveChosenStop,
    private val runCommand: PlanCommandRunner = ::applyPlanCommand,
) {
    private class Queued(val generation: Int, val command: PlanCommand)

    private val queue = Channel<Queued>(Channel.UNLIMITED)

    // Read by the stop hook on the compute thread, written on the main thread only.
    @Volatile
    private var generation = 0

    @Volatile
    private var restartEpoch = 0

    @Volatile
    private var editEpoch = 0

    @Volatile
    private var horizonEpoch = 0

    // Counts the spots chosen ([PlanCommand.ChooseStop]); a newer one stops a batch of stops that is still running.
    @Volatile
    private var stopEpoch = 0

    // Counts every submit and clear; a window extension gives way as soon as it changes.
    @Volatile
    private var submissions = 0

    private var extending by mutableStateOf(false)

    private var outstanding by mutableIntStateOf(0)

    private var stopsOutstanding by mutableIntStateOf(0)

    private var steppingOutstanding by mutableIntStateOf(0)

    /** The last planned state, or `null` before the first plan and while planning is not possible. */
    var state: RollingPlanState? by mutableStateOf(null)
        private set

    // The estimate and the state it was worked out for; [runoutEstimate] only hands it out beside that very state.
    private var estimatedState: RollingPlanState? by mutableStateOf(null)
    private var estimatedValue: RunoutEstimate? by mutableStateOf(null)

    /**
     * The position-aware run-out chance of the window in [state] (see [RunoutOdds.estimate]), or `null` before the first
     * plan, after the table changed and until the next plan lands, or when the window has no shots.
     */
    val runoutEstimate: RunoutEstimate?
        get() {
            val current = state ?: return null
            return if (estimatedState === current) estimatedValue else null
        }

    // What the stop requests came to, by step number; see [chosenStop].
    private var chosenStops: Map<Int, ChosenStopResult> by mutableStateOf(emptyMap())

    /**
     * What the last request to stop the cue ball at a spot came to for the focused step, or `null` when there is none to
     * show: no request, a Reset, a restart, a different step in focus, another edit of the step since, or one still
     * waiting. A result whose stroke was applied (see [ChosenStopOutcome.APPLIED]) stays with its step while the edit
     * does, so it comes back when the player steps back onto that step.
     */
    val chosenStop: ChosenStopResult?
        get() {
            if (pendingEdit != null) return null
            val current = state ?: return null
            return chosenStops[current.focusIndex + 1]?.takeIf { it.holdsFor(current) }
        }

    /** True from a [PlanCommand.ChooseStop] or [PlanCommand.PickStop] until the planner has caught up with it. */
    val isChoosingStop: Boolean
        get() = stopsOutstanding > 0

    /** True from a Next or Prev ([PlanCommand.Advance], [PlanCommand.Back]) until the planner has caught up with it. */
    val isStepping: Boolean
        get() = steppingOutstanding > 0

    /** Direct pots from the focused table, for the single-shot views. */
    var rankedShots: List<ShotRecommendation> by mutableStateOf(emptyList())
        private set

    /** Advice beside or instead of the planned shot (see [fallbackAdviceFor]), or `null`. */
    var fallbackAdvice: FallbackAdvice? by mutableStateOf(null)
        private set

    /** True after the planner failed on the last request and until a request succeeds; the plan on screen is then the one before. */
    var hasFailed: Boolean by mutableStateOf(false)
        private set

    private var pendingEdit: PendingEdit? by mutableStateOf(null)

    // True from a submitted restart until the batch that carries it has run (or [clear]): the shots accepted in [state]
    // are about to be dropped.
    private var restartPending: Boolean by mutableStateOf(false)

    /**
     * The plan that goes with the table [layout] under [rules], or `null` while there is none to show.
     *
     * That is [state] when it was planned from that very table and rules, except while a restart is waiting and [state]
     * has accepted shots: the restart drops them, so the table at their focus is not the one the player asked for, and
     * neither the screen nor a dragged ball may start from it. A state with no accepted shots stays on screen while the
     * restart is planned, so the lines do not blink out when only the player or the plan length changed.
     */
    fun planFor(layout: TableLayout, rules: GameRulesState): RollingPlanState? {
        val current = state ?: return null
        if (current.baseLayout != layout || current.baseRules != rules) return null
        if (restartPending && current.acceptedSteps.isNotEmpty()) return null
        return current
    }

    /**
     * True while the session is adding later shots to a full-rack window that has not reached the end of the rack yet.
     * The plan on screen is valid meanwhile; it only grows.
     */
    val isExtending: Boolean
        get() = extending

    /** True from [submit] until the planner has caught up with every command. */
    val isBusy: Boolean
        get() = outstanding > 0

    /**
     * The override the user has asked for on the focused step, including one still being planned, or `null` when the
     * step is as the planner chose it. An override that only holds the choices a reopened step carried is not an
     * edit; in a planned state this is non-null exactly when [showsFocusEdit] is.
     */
    val editedOverride: StepOverride?
        get() {
            val pending = pendingEdit
            if (pending != null) return pending.override
            val current = state ?: return null
            return if (current.showsFocusEdit) current.focusOverride else null
        }

    /**
     * Queues [command]. A stop command is dropped while a restart is waiting: the spot was chosen on a plan that the
     * restart is about to replace, and means nothing on the new one.
     */
    fun submit(command: PlanCommand) {
        if (command is PlanCommand.Stop && restartPending) return
        submissions += 1
        when (command) {
            is PlanCommand.Restart -> {
                restartEpoch += 1
                restartPending = true
                pendingEdit = null
                chosenStops = emptyMap()
                val shown = state
                if (shown != null &&
                    (shown.baseLayout != command.layout || shown.baseRules != command.rules || shown.profile != command.profile)
                ) {
                    dropEstimate()
                }
            }
            is PlanCommand.Horizon -> horizonEpoch += 1
            is PlanCommand.Edit -> {
                editEpoch += 1
                pendingEdit = PendingEdit(command.override)
            }
            is PlanCommand.ChooseAlternative -> pendingEdit = null
            is PlanCommand.ChooseStop -> {
                stopEpoch += 1
                stopsOutstanding += 1
            }
            is PlanCommand.PickStop -> stopsOutstanding += 1
            PlanCommand.Advance, PlanCommand.Back -> steppingOutstanding += 1
        }
        outstanding += 1
        queue.trySend(Queued(generation, command))
    }

    /**
     * Changes the focused step: [transform] receives what the step holds so far (the user's last request, the choices
     * of a step reopened with Prev, or else the planner's own target and pocket, so that a tip or speed test keeps the
     * shot) and returns the new complete override. A target-and-pocket choice that is the planner's own pick is no
     * edit and resets the step.
     */
    fun edit(transform: (StepOverride) -> StepOverride) {
        val current = state ?: return
        val pick = current.defaultFocusStep ?: current.focusStep
        val pinned = StepOverride(
            targetBallNumber = pick?.targetBall?.number,
            pocketId = pick?.pocketId,
            targetBallId = pick?.targetBall?.id,
        )
        val pending = pendingEdit
        val base = if (pending != null) pending.override ?: pinned else current.focusOverride ?: pinned
        submit(PlanCommand.Edit(asEdit(transform(base), current)))
    }

    /** Returns the focused step to the planner's own choice. */
    fun resetFocusedStep() = submit(PlanCommand.Edit(null))

    /**
     * Asks for the cue ball to stop at [target] on the focused shot; see [PlanCommand.ChooseStop] and [chosenStop]. Call it
     * when the player lets go of the spot, never while it is dragged.
     */
    fun chooseStop(target: Vec2) = submit(PlanCommand.ChooseStop(target))

    /**
     * Applies way number [index] of [chosenStop] to get to its spot (see [ChosenStopResult.canPick]). Does nothing when
     * there is no result, [index] is out of range, or that stroke does not reach the spot or is already the applied one.
     */
    fun pickCandidate(index: Int) {
        val result = chosenStop ?: return
        if (result.canPick(index)) submit(PlanCommand.PickStop(index, result.target))
    }

    /** Takes [plan]'s first shot (an alternative route) as the focused step; it is not marked as an edit. */
    fun chooseAlternative(plan: RunoutPlan) = submit(PlanCommand.ChooseAlternative(plan))

    /** Shows [horizon] shots (or the deep analysis) from the focus, keeping the accepted shots. */
    fun setHorizon(horizon: Int, deepAnalysis: Boolean, fullRack: Boolean = false) =
        submit(PlanCommand.Horizon(horizon, deepAnalysis, fullRack))

    /** Forgets the plan and everything queued; a search in progress is stopped and its result discarded. */
    fun clear() {
        generation += 1
        submissions += 1
        extending = false
        while (queue.tryReceive().isSuccess) {
            // Drained: these commands belong to the discarded plan.
        }
        outstanding = 0
        stopsOutstanding = 0
        steppingOutstanding = 0
        chosenStops = emptyMap()
        state = null
        dropEstimate()
        rankedShots = emptyList()
        fallbackAdvice = null
        hasFailed = false
        pendingEdit = null
        restartPending = false
    }

    private fun dropEstimate() {
        estimatedState = null
        estimatedValue = null
    }

    /** Publishes [next] with its [estimate]. */
    private fun publish(next: RollingPlanState?, estimate: RunoutEstimate?) {
        state = next
        estimatedState = if (estimate != null) next else null
        estimatedValue = estimate
    }

    /**
     * The estimate of [window], or `null` when it was interrupted ([shouldStop] trips) or the estimator failed: the
     * estimate is an extra, so a failure here never fails the plan.
     */
    private fun estimateOrNull(window: RollingPlanState, shouldStop: () -> Boolean): RunoutEstimate? = try {
        estimateRunout(window, shouldStop)
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (failure: Exception) {
        null
    }

    /** A target-and-pocket pin equal to the planner's own pick is not an edit. */
    private fun asEdit(override: StepOverride, current: RollingPlanState): StepOverride? {
        if (override.tip != null || override.speedUnits != null) return override
        val pocket = override.pocketId ?: return null
        val pick = current.defaultFocusStep ?: return override
        val sameTarget = when {
            override.targetBallId != null -> override.targetBallId == pick.targetBall.id
            override.targetBallNumber != null -> override.targetBallNumber == pick.targetBall.number
            else -> true
        }
        return if (pocket == pick.pocketId && sameTarget) null else override
    }

    private class Landed(
        val state: RollingPlanState?,
        val rankedShots: List<ShotRecommendation>,
        val advice: FallbackAdvice?,
        val estimate: RunoutEstimate? = null,
        val stops: Map<Int, ChosenStopResult> = emptyMap(),
    )

    /** The consumer loop; run it from one `LaunchedEffect` for as long as the session lives. */
    suspend fun run() {
        // The search runs on another dispatcher, so it has to be told when this coroutine is cancelled (the screen
        // that runs the session left the composition): without it a search in progress would run to its end.
        val runJob = currentCoroutineContext().job
        for (first in queue) {
            val debounce = when (first.command) {
                is PlanCommand.Restart -> RESTART_DEBOUNCE_MILLIS
                is PlanCommand.Edit, is PlanCommand.ChooseStop -> EDIT_DEBOUNCE_MILLIS
                is PlanCommand.Horizon, is PlanCommand.PickStop, is PlanCommand.ChooseAlternative,
                PlanCommand.Advance, PlanCommand.Back,
                -> 0L
            }
            if (debounce > 0L) delay(debounce)
            val batch = arrayListOf(first)
            while (true) {
                batch += queue.tryReceive().getOrNull() ?: break
            }
            val batchGeneration = generation
            val submissionsAtStart = submissions
            val live = batch.filter { it.generation == batchGeneration }.map { it.command }
            if (live.isEmpty()) continue

            val commands = coalescePlanCommands(live)
            val startState = state
            val startStops = chosenStops
            val knownEstimate = if (estimatedState === startState) estimatedValue else null
            val knownRanked = rankedShots
            val knownAdvice = fallbackAdvice
            // What a newer request makes this batch pointless: a restart always; an edit (or a horizon change) only
            // when the batch holds nothing but edits (or horizon changes), since each carries its complete setting; a
            // batch of nothing but stops also a newer spot, which carries its own complete request.
            val restartAtStart = restartEpoch
            val editAtStart = editEpoch
            val horizonAtStart = horizonEpoch
            val stopAtStart = stopEpoch
            val onlyEdits = commands.all { it is PlanCommand.Edit }
            val onlyHorizons = commands.all { it is PlanCommand.Horizon }
            val onlyStops = commands.all { it is PlanCommand.Stop }
            var interrupted = false
            val shouldStop: () -> Boolean = {
                val stop = !runJob.isActive ||
                    generation != batchGeneration ||
                    restartEpoch != restartAtStart ||
                    (onlyEdits && editEpoch != editAtStart) ||
                    (onlyStops && (stopEpoch != stopAtStart || editEpoch != editAtStart)) ||
                    (onlyHorizons && horizonEpoch != horizonAtStart)
                if (stop) interrupted = true
                stop
            }
            try {
                val landed = withContext(computeDispatcher) {
                    var current = startState
                    var stops = startStops
                    for (command in commands) {
                        val before = current
                        if (command is PlanCommand.Stop) {
                            // Its search and its re-plan are timed on their own (see PlannerTiming.OP_STOP_SOLVE).
                            val done = applyStopCommand(before, command, stops, solveStop, runCommand, shouldStop) { interrupted }
                            current = done.state
                            stops = done.results
                        } else {
                            current = PlannerTiming.measure(
                                op = timingOp(command, before),
                                balls = timingBalls(command, before),
                                horizon = timingHorizon(command, before),
                                deepAnalysis = timingDeep(command, before),
                                fullRack = timingFullRack(command, before),
                                stopped = { interrupted },
                            ) {
                                runCommand(before, command, shouldStop)
                            }
                        }
                        if (interrupted) break
                    }
                    if (!interrupted && current != null) {
                        current = RollingRunoutPlanner.withDefaultFocusStep(current, shouldStop)
                    }
                    // A plan that the commands left as it was (a spot no stroke reaches) keeps what was worked out for it.
                    val unchanged = !interrupted && current != null && current === startState
                    val estimate = when {
                        interrupted || current == null -> null
                        unchanged && knownEstimate != null -> knownEstimate
                        else -> estimateOrNull(current, shouldStop)
                    }
                    if (interrupted) {
                        Landed(null, emptyList(), null)
                    } else if (unchanged) {
                        Landed(current, knownRanked, knownAdvice, estimate, stops)
                    } else {
                        Landed(current, current?.let { rank(it) }.orEmpty(), fallbackAdviceFor(current), estimate, stops)
                    }
                }
                val obsolete = interrupted || !runJob.isActive || batchGeneration != generation || restartEpoch != restartAtStart
                if (!obsolete) {
                    publish(landed.state, landed.estimate)
                    chosenStops = pruneStopResults(landed.stops, landed.state)
                    rankedShots = landed.rankedShots
                    fallbackAdvice = landed.advice
                    hasFailed = false
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                // Keep the plan that is on screen; the request that failed is dropped, with any edit waiting on it.
                if (batchGeneration == generation) {
                    hasFailed = true
                    pendingEdit = null
                }
            } finally {
                if (batchGeneration == generation) {
                    outstanding = (outstanding - live.size).coerceAtLeast(0)
                    stopsOutstanding = (stopsOutstanding - live.count { it is PlanCommand.Stop }).coerceAtLeast(0)
                    steppingOutstanding = (
                        steppingOutstanding - live.count { it == PlanCommand.Advance || it == PlanCommand.Back }
                        ).coerceAtLeast(0)
                    if (outstanding == 0) pendingEdit = null
                    // No restart came in while this batch ran, so the last one has been planned (or has failed, which
                    // leaves the plan before it on screen).
                    if (restartEpoch == restartAtStart) restartPending = false
                }
            }
            extendPublishedWindow(batchGeneration, submissionsAtStart)
        }
    }

    /**
     * Extends the full-rack window of the published [state] one shot at a time, publishing each, until it is complete
     * or anything has been submitted since [submissionsAtStart] (a command, or [clear]), which always wins: the step
     * in progress is stopped and its result thrown away. A failure leaves the shorter plan on screen as it is.
     */
    private suspend fun extendPublishedWindow(batchGeneration: Int, submissionsAtStart: Int) {
        val runJob = currentCoroutineContext().job
        val shouldStop = { !runJob.isActive || generation != batchGeneration || submissions != submissionsAtStart }
        try {
            while (!shouldStop()) {
                val current = state ?: break
                if (!current.fullRack || current.windowComplete) break
                extending = true
                var interrupted = false
                val stopHook = { shouldStop().also { if (it) interrupted = true } }
                var estimate: RunoutEstimate? = null
                val extended = withContext(computeDispatcher) {
                    val grown = PlannerTiming.measure(
                        op = "extend",
                        balls = current.focusLayout.objectBalls().size,
                        horizon = current.horizon,
                        fullRack = true,
                        stopped = { interrupted },
                    ) {
                        extendStep(current, stopHook)
                    }
                    // A search that gave up hands back the state it was given: nothing new to estimate.
                    if (grown !== current && !interrupted) estimate = estimateOrNull(grown, stopHook)
                    grown
                }
                if (interrupted || shouldStop()) break
                // A search that gives up hands back the state it was given; without progress the loop must end.
                if (extended === current) break
                publish(extended, estimate)
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            // The window so far is a valid plan: keep it and stop growing it (marked complete so the screens stop
            // saying the rest of the rack is being planned).
            val current = state
            if (current != null && !shouldStop()) {
                val kept = if (estimatedState === current) estimatedValue else null
                publish(current.copy(windowComplete = true), kept)
            }
        } finally {
            extending = false
        }
    }

    private fun timingOp(command: PlanCommand, before: RollingPlanState?): String = when (command) {
        is PlanCommand.Restart -> if (before == null) "start" else "restart"
        is PlanCommand.Horizon -> "horizon"
        is PlanCommand.Edit -> "edit"
        is PlanCommand.ChooseAlternative -> "alternative"
        is PlanCommand.Stop -> "stop"
        PlanCommand.Advance -> "advance"
        PlanCommand.Back -> "back"
    }

    private fun timingBalls(command: PlanCommand, before: RollingPlanState?): Int = when (command) {
        is PlanCommand.Restart -> command.layout.objectBalls().size
        is PlanCommand.Horizon, is PlanCommand.Edit, is PlanCommand.ChooseAlternative, is PlanCommand.Stop,
        PlanCommand.Advance, PlanCommand.Back,
        -> before?.focusLayout?.objectBalls()?.size ?: 0
    }

    private fun timingHorizon(command: PlanCommand, before: RollingPlanState?): Int = when (command) {
        is PlanCommand.Restart -> command.horizon.coerceIn(1, RollingRunoutPlanner.MAX_HORIZON)
        is PlanCommand.Horizon -> command.horizon.coerceIn(1, RollingRunoutPlanner.MAX_HORIZON)
        is PlanCommand.Edit, is PlanCommand.ChooseAlternative, is PlanCommand.Stop, PlanCommand.Advance, PlanCommand.Back ->
            before?.horizon ?: 0
    }

    private fun timingDeep(command: PlanCommand, before: RollingPlanState?): Boolean = when (command) {
        is PlanCommand.Restart -> command.deepAnalysis
        is PlanCommand.Horizon -> command.deepAnalysis
        is PlanCommand.Edit, is PlanCommand.ChooseAlternative, is PlanCommand.Stop, PlanCommand.Advance, PlanCommand.Back ->
            before?.deepAnalysis ?: false
    }

    private fun timingFullRack(command: PlanCommand, before: RollingPlanState?): Boolean = when (command) {
        is PlanCommand.Restart -> command.fullRack
        is PlanCommand.Horizon -> command.fullRack
        is PlanCommand.Edit, is PlanCommand.ChooseAlternative, is PlanCommand.Stop, PlanCommand.Advance, PlanCommand.Back ->
            before?.fullRack ?: false
    }

    private fun rank(current: RollingPlanState): List<ShotRecommendation> = OneShotPlanner.rankShots(
        layout = current.focusLayout,
        rulesState = current.focusRules,
        playerProfile = current.profile,
        cueSpeedUnitsOverride = if (current.isFocusEdited) current.focusOverride?.speedUnits else null,
        // The table draws a shot from this list when there is no plan: its paths are the simulated ones.
        simulateRecommendedStroke = true,
    )

    companion object {
        /** What the Plan screen says when the planner failed. */
        const val PLAN_FAILED_MESSAGE: String = "Couldn't plan this table. Move a ball or reset the table."

        private const val RESTART_DEBOUNCE_MILLIS = 150L
        private const val EDIT_DEBOUNCE_MILLIS = 60L
    }
}
