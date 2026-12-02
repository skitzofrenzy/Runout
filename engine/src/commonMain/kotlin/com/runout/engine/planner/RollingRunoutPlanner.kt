package com.runout.engine.planner

import com.runout.engine.model.Ball
import com.runout.engine.model.EightBallGroup
import com.runout.engine.model.GameRulesState
import com.runout.engine.model.GameType
import com.runout.engine.model.PlayerProfile
import com.runout.engine.model.PocketId
import com.runout.engine.model.TableLayout
import com.runout.engine.physics.PocketEntry
import com.runout.engine.physics.PostShotTableSimulation
import com.runout.engine.physics.TipOffset
import com.runout.engine.rules.LegalShotRules
import com.runout.engine.rules.MissKind
import com.runout.engine.rules.RuleSet
import kotlin.math.roundToInt

/**
 * What the user changed on one planned shot. A `null` field leaves that choice to the planner.
 *
 * @property tip Cue-tip contact point.
 * @property speedUnits Stroke speed on the 20-point `0.5..10.0` scale.
 * @property pocketId Pocket the object ball is aimed at.
 * @property targetBallNumber Object ball to pot (only meaningful where the rules allow a choice): its printed number.
 * @property targetBallId [com.runout.engine.model.Ball.id] of that ball, which tells it from another ball of the same
 *   number. When set the planner pins this ball; when `null` it pins a ball printed [targetBallNumber].
 */
data class StepOverride(
    val tip: TipOffset? = null,
    val speedUnits: Double? = null,
    val pocketId: PocketId? = null,
    val targetBallNumber: Int? = null,
    val targetBallId: Int? = null,
) {
    /** True when no choice is overridden. */
    val isEmpty: Boolean
        get() = tip == null && speedUnits == null && pocketId == null && targetBallNumber == null && targetBallId == null

    companion object {
        /** An override that pins every choice of [step], so re-planning reproduces that shot. */
        fun of(step: PlannedShotStep): StepOverride = StepOverride(
            tip = step.recommendedTip,
            speedUnits = step.recommendedSpeedUnits,
            pocketId = step.pocketId,
            targetBallNumber = step.targetBall.number,
            targetBallId = step.targetBall.id,
        )
    }
}

/**
 * What the user sees at one focus: the planned window, the other first shots on offer and the already-shown steps
 * that changed on the last re-plan ([updatedStepNumbers] for a different target or pocket, [refinedStepNumbers]
 * for the same target and pocket with a different tip or speed). [focusOverride] is the override the window's first step
 * was planned with: the user's edit, or the pinned choices of a reopened step in a view kept for stepping forward. A view
 * that comes back brings it back with it. [windowComplete] remembers whether a full-rack window had already reached
 * the end of the rack or a stop reason at this focus.
 */
data class RollingView(
    val window: RunoutPlan?,
    val alternatives: List<RunoutPlan>,
    val updatedStepNumbers: Set<Int>,
    val refinedStepNumbers: Set<Int> = emptySet(),
    val focusOverride: StepOverride? = null,
    val windowComplete: Boolean = true,
)

/**
 * A focused step as the planner showed it before the user's first edit of it, kept so that resetting the step brings
 * back exactly that, however near another stroke came in a fresh search. [view] is what was on screen at the focus
 * (window, other routes, change marks, window completeness and any pinned choices); [horizon], [deepAnalysis] and
 * [fullRack] are the settings that window was planned with, so a reset after a settings change knows which part of it
 * still fits.
 */
data class EditOrigin(
    val view: RollingView,
    val horizon: Int,
    val deepAnalysis: Boolean,
    val fullRack: Boolean,
)

/**
 * Memo of planner results for the rolling plan, keyed by table, rules, horizon and override.
 *
 * The cache is immutable: adding a result returns a new cache. It never takes part in state equality, so two
 * [RollingPlanState]s that differ only in what they remember are equal. At most [MAX_ENTRIES] results are kept;
 * the oldest are dropped first.
 */
class PlanCache private constructor(private val entries: Map<PlanKey, List<RunoutPlan>>) {

    /** Number of remembered results. */
    val size: Int
        get() = entries.size

    internal operator fun get(key: PlanKey): List<RunoutPlan>? = entries[key]

    internal fun with(key: PlanKey, plans: List<RunoutPlan>): PlanCache {
        val next = LinkedHashMap(entries)
        next.remove(key)
        next[key] = plans
        while (next.size > MAX_ENTRIES) next.remove(next.keys.first())
        return PlanCache(next)
    }

    override fun equals(other: Any?): Boolean = other is PlanCache

    override fun hashCode(): Int = 0

    override fun toString(): String = "PlanCache(${entries.size} entries)"

    companion object {
        const val MAX_ENTRIES: Int = 16

        /** A cache with no results. */
        val EMPTY: PlanCache = PlanCache(emptyMap())
    }
}

internal data class PlanKey(
    val layout: TableLayout,
    val rules: GameRulesState,
    val profile: PlayerProfile,
    val horizon: Int,
    val deepAnalysis: Boolean,
    val override: StepOverride?,
    val allowNonPotting: Boolean,
)

/**
 * Session state of a rolling run-out plan.
 *
 * The user walks a plan shot by shot. Shots already accepted are frozen in [acceptedSteps]; [window] always holds
 * the next [horizon] shots from the current focus (fewer near the end of the rack), planned from the table the
 * last accepted shot leaves. Step numbers count from the base table, so accepted steps and the window form one
 * gap-free sequence ([allSteps]).
 *
 * Use [RollingRunoutPlanner] to move between states; every operation returns a new state.
 *
 * @property baseLayout Table the session started from (or was last rebased onto).
 * @property baseRules Rules state that goes with [baseLayout].
 * @property profile Player model used for every search.
 * @property horizon Number of shots shown from the focus (`1..5`; ignored when [deepAnalysis] or [fullRack] is set).
 * @property deepAnalysis When set, the window holds as many shots as the table has object balls, at most six (a
 * longer rack is not planned to its end), and advancing only moves the focus until those run out. Exclusive with
 * [fullRack] (full rack wins).
 * @property acceptedSteps Frozen shots from the base to the focus. Never re-planned.
 * @property focusOverride The override that produced the focused step, or `null` when the planner chose it: the
 * user's edit, or the pinned choices of a step reopened with [RollingRunoutPlanner.back] or taken with
 * [RollingRunoutPlanner.chooseAlternative]. A step marked as edited always has its override here.
 * @property window Planned steps from the focus onward, or `null` when the rack is complete or no shot exists.
 * @property alternatives Plans that start with a different target or pocket at the focus.
 * @property updatedStepNumbers Numbers of already-shown steps whose target ball or pocket changed on the last
 * re-plan (a route change).
 * @property refinedStepNumbers Numbers of already-shown steps that kept their target and pocket but got a different
 * tip or speed on the last re-plan (a stroke refinement).
 * @property userEditedStepNumbers Numbers (counted from the base) of steps the user explicitly overrode. Unlike
 * [focusOverride], which [RollingRunoutPlanner.back] also fills with the reopened step's own choices, this only
 * changes through [RollingRunoutPlanner.setOverride] and [RollingRunoutPlanner.clearOverride]; accepted steps keep
 * their mark.
 * @property editOrigins For a step marked in [userEditedStepNumbers], by step number: the step as the planner showed it
 * before its first edit, so that [RollingRunoutPlanner.clearOverride] can bring back exactly that. They live here, not
 * in [cache], so that no number of later searches can push them out; there is at most one per marked step, so never
 * more than the plan is long. An accepted step keeps its origin with its mark, so that it can be reset after
 * [RollingRunoutPlanner.back]; a step has none when its mark came without one. The table, rules or player changing
 * ([RollingRunoutPlanner.rebase], [RollingRunoutPlanner.start]) drops them all; marks that are pruned take their origins
 * with them.
 * @property refusalReason Why the last [RollingRunoutPlanner.acceptAndAdvance] was refused, or `null`.
 * @property earlierViews One view per accepted step: what was shown at that focus before it was accepted.
 * @property laterViews Views of later foci, kept after stepping back so that accepting again restores them.
 * @property cache Memo of planner results.
 * @property fullRack When set, the window starts with a 5-shot look-ahead and [RollingRunoutPlanner.extendWindow]
 * chains further steps until the rack is complete, no legal shot remains, or a step cannot be accepted.
 * @property windowComplete True when the window has reached the end of the rack or a stop reason; always true when
 * [fullRack] is false.
 */
data class RollingPlanState(
    val baseLayout: TableLayout,
    val baseRules: GameRulesState,
    val profile: PlayerProfile,
    val horizon: Int,
    val deepAnalysis: Boolean = false,
    val acceptedSteps: List<PlannedShotStep> = emptyList(),
    val focusOverride: StepOverride? = null,
    val window: RunoutPlan? = null,
    val alternatives: List<RunoutPlan> = emptyList(),
    val updatedStepNumbers: Set<Int> = emptySet(),
    val refinedStepNumbers: Set<Int> = emptySet(),
    val userEditedStepNumbers: Set<Int> = emptySet(),
    val editOrigins: Map<Int, EditOrigin> = emptyMap(),
    val refusalReason: String? = null,
    val earlierViews: List<RollingView> = emptyList(),
    val laterViews: List<RollingView> = emptyList(),
    val cache: PlanCache = PlanCache.EMPTY,
    val fullRack: Boolean = false,
    val windowComplete: Boolean = true,
) {
    /** True when the user explicitly overrode the focused step (not merely reopened it with [back]). */
    val isFocusEdited: Boolean
        get() = (focusIndex + 1) in userEditedStepNumbers

    /**
     * True when the edit state is self-consistent: a focused step marked as edited has the override that produced it
     * in [focusOverride], so that resetting it can re-plan to the planner's own choice. Every function of
     * [RollingRunoutPlanner] preserves this.
     */
    val isEditStateConsistent: Boolean
        get() = !isFocusEdited || focusOverride != null

    /**
     * The first step the planner picks at the focus when nothing is forced, for a "default" marker: the focused step
     * itself when no override is active, otherwise the result remembered from planning without it, or `null` when that
     * is not known (call [RollingRunoutPlanner.withDefaultFocusStep] to compute it).
     */
    val defaultFocusStep: PlannedShotStep?
        get() = if (focusOverride == null) focusStep else RollingRunoutPlanner.cachedDefaultFocusStep(this)

    /** Zero-based index of the focused step, equal to the number of accepted steps. */
    val focusIndex: Int
        get() = acceptedSteps.size

    /** Table at the focus: the one the last accepted shot leaves, or [baseLayout]. */
    val focusLayout: TableLayout
        get() = acceptedSteps.lastOrNull()?.resultingLayout ?: baseLayout

    /** Rules at the focus, with every accepted target applied (an accepted solid assigns the 8-ball group). */
    val focusRules: GameRulesState
        get() = acceptedSteps.fold(baseRules) { rules, step ->
            MultiShotPlanner.rulesAfterPotting(rules, step.targetBall)
        }

    /** True once the game ball has been pocketed (as target or extra ball on a legal hit) or no legal ball remains. */
    val isRackComplete: Boolean
        get() {
            val last = acceptedSteps.lastOrNull() ?: return false
            return RollingRunoutPlanner.isRackCompleteAfter(last, focusLayout, focusRules, baseRules.gameType)
        }

    /** The step the user is looking at, or `null` when there is none. */
    val focusStep: PlannedShotStep?
        get() = window?.steps?.firstOrNull()

    /** Accepted steps followed by the window steps, numbered `1..n` from the base. */
    val allSteps: List<PlannedShotStep>
        get() = acceptedSteps + window?.steps.orEmpty()

    /** True when the focus can step back to the previously accepted shot. */
    val canGoBack: Boolean
        get() = acceptedSteps.isNotEmpty()

    /** True when [RollingRunoutPlanner.acceptAndAdvance] would be accepted. */
    val canAdvance: Boolean
        get() = RollingRunoutPlanner.advanceRefusal(this) == null
}

/**
 * Rolling run-out planning: accept the focused shot and the window slides forward with a full horizon planned from
 * the table that shot leaves.
 *
 * With a 3-shot horizon on a 9-ball rack the first window is balls 1-3; accepting shot 1 plans balls 2-4, then
 * 3-5. The focused step can be overridden and everything after it is re-fitted. Stepping back reopens the previous
 * step, and moving a ball rebases the session.
 *
 * Every function is `state -> state`: no coroutines, no hidden state. One or two [MultiShotPlanner.planRunout]
 * calls run per action, so call from a background thread.
 *
 * ### Stopping a search
 * Every operation that searches takes `shouldStop`, polled by the underlying search (see
 * [MultiShotPlanner.planRunoutWithStatus]). When it returns true the operation gives up: the incoming state is
 * returned unchanged (for [start], which has none, the session with no window), and nothing the interrupted search
 * found is remembered in the [PlanCache].
 *
 * ### Stability
 * When a shot is accepted, the steps that were already shown are kept unless the fresh plan is clearly better.
 * The kept alternative is the best plan from the new table whose first shot is the previously shown next shot
 * (same target, pocket, tip and speed). The fresh plan replaces it only if its
 * [RunoutPlan.expectedValueScore] is at least [UPDATE_THRESHOLD_FRACTION] higher.
 *
 * The steps that then differ from what was shown are reported in two sets: [RollingPlanState.updatedStepNumbers]
 * for a different target ball or pocket (a route change) and [RollingPlanState.refinedStepNumbers] for the same
 * target and pocket with a different tip or speed (a stroke refinement). The same split applies when an edit
 * re-fits the later steps.
 *
 * ### User edits
 * [RollingPlanState.userEditedStepNumbers] records which steps the user overrode, so a UI can mark them. The
 * override that [back] loads for a step that was not edited is not an edit. A step that was edited keeps its mark and
 * its own override across [back] and [acceptAndAdvance], so resetting it ([clearOverride]) always returns to the
 * planner's own choice.
 *
 * The first edit of a step also keeps the step as the planner showed it ([RollingPlanState.editOrigins]), outside the
 * size-limited memo. Resetting the step brings that back as it was: the same stroke even where a fresh search would
 * pick a near-tied one, the same window and later steps, the same other routes. When the horizon or full-rack setting
 * has changed since, the kept window is cut to the new length or, where the new setting wants more shots, extended with a
 * search from the table it leaves, and only that part is planned afresh. The origin stays when the step is accepted
 * and reopened with [back]; it is dropped with the edit mark and when the table, rules or player change. A reset
 * without one plans the focus again.
 *
 * ### Other operations
 * [withHorizon] changes the number of shots shown (and turns full-rack mode off), [withFullRack] toggles full-rack
 * planning, [extendWindow] progressively chains later shots onto a full-rack window, [chooseAlternative] takes one of
 * the other first shots on offer without calling it an edit, and [withDefaultFocusStep] fills in the planner's own
 * first step at an edited focus.
 */
object RollingRunoutPlanner {
    /** Relative score gain a fresh plan needs before it replaces steps the user has already seen. */
    const val UPDATE_THRESHOLD_FRACTION: Double = 0.05

    /** Largest horizon the underlying search honours outside deep analysis. */
    const val MAX_HORIZON: Int = 5

    /**
     * Starts a session on [layout]: the window is the planner's plan of [horizon] shots from the base table.
     *
     * When [fullRack] is true, [deepAnalysis] is cleared and [horizon] is ignored (taken as [MAX_HORIZON]): this
     * returns the initial 5-shot window and sets [RollingPlanState.windowComplete] so the caller knows whether to
     * call [extendWindow] to chain further shots to the end of the rack. Each later step is planned with a full
     * 5-shot look-ahead from the planned table; position errors are not compounded across steps.
     */
    fun start(
        layout: TableLayout,
        rules: GameRulesState = GameRulesState(),
        profile: PlayerProfile = PlayerProfile(),
        horizon: Int = 3,
        deepAnalysis: Boolean = false,
        fullRack: Boolean = false,
        shouldStop: () -> Boolean = { false },
    ): RollingPlanState {
        val state = RollingPlanState(
            baseLayout = layout,
            baseRules = rules,
            profile = profile,
            horizon = horizon.coerceIn(1, MAX_HORIZON),
            deepAnalysis = if (fullRack) false else deepAnalysis,
            fullRack = fullRack,
            windowComplete = true,
        )
        return replanFocus(state, override = null, previousSteps = emptyList(), compareFrom = 0, shouldStop) ?: state
    }

    /**
     * Why the focused step cannot be accepted, in words, or `null` when it can: [advanceRefusalReason] as the step bar
     * prints it.
     */
    fun advanceRefusal(state: RollingPlanState): String? = advanceRefusalReason(state)?.let(::refusalMessage)

    /**
     * Why the focused step cannot be accepted, or `null` when it can: the rack is complete, there is no planned shot, the
     * cue ball stops short of the ball, the shot misses (with no ball reaching a cushion, a foul; or legally), the cue
     * ball scratches, the ball drops in a pocket other than the planned one, a ball meets a cushion faster than the
     * table's hard-shot limit ([com.runout.engine.model.TableSpec.hardShotLimitMps]), or another ball drops that makes
     * the shot a foul or a loss. [AdvanceRefusal.isFoul] says when what the step does is a foul; a miss is judged under
     * [ruleSet].
     *
     * A forced shot (an override the planner found no clean plan for) is shown so that the user can see what it
     * does. It is accepted when the nominal simulation plays as planned, or in rotation games (9-ball and 10-ball)
     * when it pots the legal target in the planned pocket without scratching and also drops another ball.
     */
    fun advanceRefusalReason(state: RollingPlanState, ruleSet: RuleSet = RuleSet.WPA): AdvanceRefusal? {
        if (state.isRackComplete) return AdvanceRefusal(AdvanceRefusalKind.RACK_COMPLETE)
        val step = state.focusStep ?: return AdvanceRefusal(AdvanceRefusalKind.NO_PLANNED_SHOT)
        return stepAdvanceRefusal(step, state.focusRules, ruleSet)
    }

    /**
     * The step bar's sentence for [refusal]: a foul or a legal miss is named as such, the other refusals say what the
     * shot does. A ball over the hard-shot limit keeps its own words, since the limit says a ball may jump, not that it
     * does.
     */
    private fun refusalMessage(refusal: AdvanceRefusal): String {
        val ball = refusal.ballNumber
        val change = "Change the shot before moving on."
        return when (refusal.kind) {
            AdvanceRefusalKind.RACK_COMPLETE -> "The rack is already complete."
            AdvanceRefusalKind.NO_PLANNED_SHOT -> "There is no planned shot at this step."
            AdvanceRefusalKind.CUE_BALL_STOPS_SHORT ->
                "Foul at this speed: the cue ball stops short of ball #$ball. $change"
            AdvanceRefusalKind.MISS_NO_CUSHION ->
                "Foul as set: no ball reaches a cushion after ball #$ball. $change"
            AdvanceRefusalKind.SCRATCH -> "Foul as set: the cue ball scratches. $change"
            AdvanceRefusalKind.MISS_LEGAL -> "This shot misses ball #$ball (a legal miss). $change"
            else -> if (!refusal.potsBall) {
                "This shot does not pot ball #$ball. $change"
            } else {
                when (refusal.kind) {
                    AdvanceRefusalKind.OVER_HARD_SHOT_LIMIT ->
                        "A ball hits a cushion faster than this table allows. $change"
                    AdvanceRefusalKind.WRONG_POCKET ->
                        "Ball #$ball drops in the ${refusal.pocketId?.displayName} pocket, not the " +
                            "${refusal.plannedPocketId?.displayName} pocket of the plan. $change"
                    AdvanceRefusalKind.DROPS_EIGHT_BALL ->
                        "This shot also drops the 8-ball, which loses the game. $change"
                    AdvanceRefusalKind.DROPS_OPPONENT_BALL ->
                        "This shot also drops ball #${refusal.otherBallNumber}, one of your opponent's, which hands them a " +
                            "ball. $change"
                    AdvanceRefusalKind.NO_RESULTING_TABLE -> "This shot has no resulting table to continue from."
                    else -> "This shot drops another ball or does not play as planned. $change"
                }
            }
        }
    }

    /**
     * Why [step] (played under [rules]) cannot be accepted to continue the plan, or `null` when it can; a miss is judged
     * under [ruleSet]. Shared by [advanceRefusalReason] and full-rack window chaining ([extendWindow]).
     */
    private fun stepAdvanceRefusal(
        step: PlannedShotStep,
        rules: GameRulesState,
        ruleSet: RuleSet = RuleSet.WPA,
    ): AdvanceRefusal? {
        val simulation = step.uncertainty.postShotSimulation
        val pots = step.uncertainty.targetBallPotted
        fun refusal(kind: AdvanceRefusalKind) = AdvanceRefusal(kind, step.targetBall.number, pots)
        val scratches = step.uncertainty.nominalTrajectory.hitsScratchPocket != null ||
            simulation?.cueBallTrajectory?.hitsScratchPocket != null
        val overLimit = simulation != null && simulation.resultingLayout.table.ballLeavesTable(simulation)
        return when {
            simulation?.cueBallStoppedBeforeImpact == true -> refusal(AdvanceRefusalKind.CUE_BALL_STOPS_SHORT)
            !pots -> missRefusal(step, simulation, scratches, overLimit, ruleSet)
            scratches -> refusal(AdvanceRefusalKind.SCRATCH)
            overLimit -> refusal(AdvanceRefusalKind.OVER_HARD_SHOT_LIMIT)
            else -> forcedShotRefusal(step, rules)
                ?: if (step.resultingLayout == null) refusal(AdvanceRefusalKind.NO_RESULTING_TABLE) else null
        }
    }

    /**
     * Why [step], whose nominal [simulation] reaches the ball but does not pot it in the planned pocket, cannot be
     * accepted, in the order the shot card reads them: no ball reaches a cushion after the contact (a foul), the cue
     * ball goes in (a foul), the ball drops in another pocket, a ball meets a cushion over the hard-shot limit, and
     * otherwise a legal miss. What the miss is comes from [LegalShotRules.missKind] under [ruleSet].
     */
    private fun missRefusal(
        step: PlannedShotStep,
        simulation: PostShotTableSimulation?,
        scratches: Boolean,
        overLimit: Boolean,
        ruleSet: RuleSet,
    ): AdvanceRefusal {
        val ball = step.targetBall.number
        if (simulation == null) {
            val kind = if (scratches) AdvanceRefusalKind.SCRATCH else AdvanceRefusalKind.NOT_AS_PLANNED
            return AdvanceRefusal(kind, ball, potsBall = false)
        }
        val droppedIn = simulation.targetBallTrajectory?.pocketedIn
        val kind = when (LegalShotRules.missKind(simulation, simulation.resultingLayout.table, ruleSet = ruleSet)) {
            MissKind.NO_CUSHION -> AdvanceRefusalKind.MISS_NO_CUSHION
            MissKind.SCRATCH -> AdvanceRefusalKind.SCRATCH
            else -> when {
                scratches -> AdvanceRefusalKind.SCRATCH
                droppedIn != null && droppedIn != step.pocketId -> AdvanceRefusalKind.WRONG_POCKET
                overLimit -> AdvanceRefusalKind.OVER_HARD_SHOT_LIMIT
                else -> AdvanceRefusalKind.MISS_LEGAL
            }
        }
        return AdvanceRefusal(
            kind = kind,
            ballNumber = ball,
            potsBall = false,
            pocketId = droppedIn.takeIf { kind == AdvanceRefusalKind.WRONG_POCKET },
            plannedPocketId = step.pocketId.takeIf { kind == AdvanceRefusalKind.WRONG_POCKET },
        )
    }

    /**
     * True once potting [step] leaves [nextLayout] and [nextRules] with the rack complete (the game ball was
     * pocketed as target or extra ball on a legal hit, or no legal target remains).
     */
    internal fun isRackCompleteAfter(
        step: PlannedShotStep,
        nextLayout: TableLayout,
        nextRules: GameRulesState,
        gameType: GameType,
    ): Boolean {
        val endBall = gameType.requiredEndBallNumber
        val endBallPocketed = step.targetBall.number == endBall ||
            step.uncertainty.postShotSimulation?.disturbedBalls.orEmpty()
                .any { it.ballNumber == endBall && it.pocketedIn != null }
        return endBallPocketed || nextRules.legalTargetBalls(nextLayout).isEmpty()
    }

    /**
     * Why [step], which pots its target ball and does not scratch, is still not a shot the plan can continue from, or
     * `null`. Read from the nominal simulation of the step.
     *
     * - The target ball drops in a pocket other than the step's own: the plan (and the table it leaves) is for another
     *   pocket.
     * - Eight-ball, any ball dropping with the target besides the target itself, other than a ball of the shooter's
     *   own group: the 8-ball loses the game when it goes down with a group ball, and an opponent's ball hands the
     *   opponent a ball (a foul under some rule sets, and a plan that leaves them one is not a run-out). The shooter's
     *   group is the target's group, or, when the 8 is the target, the assigned group; when it cannot be told, any
     *   extra ball counts against the shot. Own-group balls dropping together are given no specific reason, but a
     *   step the planner flags as not legal as planned is still refused by the general one.
     * - Nine-ball and ten-ball (call-shot is not modelled): an extra ball dropping on a legal hit (target potted in
     *   its planned pocket, no scratch) is legal, so the plan continues from the simulated table with every pocketed
     *   ball removed, or ends the rack if the money ball dropped. Any other step flagged as not
     *   [PlannedShotStep.legalAsPlanned] is still refused with the general message.
     */
    private fun forcedShotRefusal(step: PlannedShotStep, rules: GameRulesState): AdvanceRefusal? {
        val simulation = step.uncertainty.postShotSimulation
        val target = step.targetBall
        val pots = step.uncertainty.targetBallPotted
        if (simulation != null) {
            val droppedIn = simulation.targetBallTrajectory?.pocketedIn
            if (droppedIn != null && droppedIn != step.pocketId) {
                return AdvanceRefusal(
                    AdvanceRefusalKind.WRONG_POCKET,
                    target.number,
                    pots,
                    pocketId = droppedIn,
                    plannedPocketId = step.pocketId,
                )
            }
            if (rules.gameType == GameType.EIGHT_BALL) {
                eightBallExtraDropRefusal(simulation, target, rules)?.let { (kind, other) ->
                    return AdvanceRefusal(kind, target.number, pots, otherBallNumber = other)
                }
            }
        }
        return if (step.legalAsPlanned || isLegalRotationExtraDrop(simulation, step, rules)) {
            null
        } else {
            AdvanceRefusal(AdvanceRefusalKind.NOT_AS_PLANNED, target.number, pots)
        }
    }

    /**
     * True when [rules] is a rotation game (9-ball, or 10-ball since call-shot is not modelled) and [simulation] shows
     * a legal hit that pots the target in its planned pocket without scratching while also dropping another ball.
     */
    private fun isLegalRotationExtraDrop(
        simulation: PostShotTableSimulation?,
        step: PlannedShotStep,
        rules: GameRulesState,
    ): Boolean {
        if (rules.gameType != GameType.NINE_BALL && rules.gameType != GameType.TEN_BALL) return false
        if (simulation == null || !simulation.targetBallPotted || simulation.cueBallStoppedBeforeImpact) return false
        if (simulation.cueBallTrajectory.hitsScratchPocket != null) return false
        val droppedIn = simulation.targetBallTrajectory?.pocketedIn
        if (droppedIn != null && droppedIn != step.pocketId) return false
        return simulation.disturbedBalls.any { it.pocketedIn != null }
    }

    /** The refusal for an extra ball dropping in 8-ball, with the opponent's ball that dropped, or `null`. */
    private fun eightBallExtraDropRefusal(
        simulation: PostShotTableSimulation,
        target: Ball,
        rules: GameRulesState,
    ): Pair<AdvanceRefusalKind, Int?>? {
        val ownIsSolid: Boolean? = when {
            target.isSolid -> true
            target.isStripe -> false
            else -> when (rules.eightBallGroup) {
                EightBallGroup.SOLIDS -> true
                EightBallGroup.STRIPES -> false
                else -> null
            }
        }
        val extra = simulation.disturbedBalls.filter { it.pocketedIn != null }.map { it.ballNumber }.sorted()
        for (number in extra) {
            when {
                number == 8 -> return AdvanceRefusalKind.DROPS_EIGHT_BALL to null
                ownIsSolid == null || (number in 1..7) != ownIsSolid ->
                    return AdvanceRefusalKind.DROPS_OPPONENT_BALL to number
            }
        }
        return null
    }

    /**
     * "Next": accepts the focused step and plans a full horizon from the table it leaves.
     *
     * If the step cannot be accepted (see [advanceRefusal]) the state is returned unchanged except for
     * [RollingPlanState.refusalReason]. After the game ball the window is `null` and
     * [RollingPlanState.isRackComplete] is true. In deep analysis the window already holds the shots after the
     * accepted one (up to six in all), so only the focus moves: the remaining steps are kept as they are, the
     * window's probability is recomputed from them ([RunoutPlan.cumulativeRunoutProbability] has the definition), its
     * score and explanations still describe the whole original plan, and the table is searched again only once the
     * steps run out. In full-rack mode the fresh 5-shot window obeys the same stability rule as usual, any later steps
     * from the previous window that remain consistent on an unchanged table are kept, and
     * [RollingPlanState.windowComplete] tells the caller whether to call [extendWindow]. Stepping back and accepting
     * again, without an edit in between, restores exactly what was shown.
     */
    fun acceptAndAdvance(state: RollingPlanState, shouldStop: () -> Boolean = { false }): RollingPlanState {
        val refusal = advanceRefusal(state)
        if (refusal != null) return state.copy(refusalReason = refusal)
        val window = state.window ?: return state.copy(refusalReason = "There is no planned shot at this step.")
        val accepted = window.steps.first()
        // advanceRefusal guarantees a resulting layout.
        val newLayout = accepted.resultingLayout ?: return state
        val currentView = viewOf(state, keepPins = false)

        val advanced = state.copy(
            acceptedSteps = state.acceptedSteps + accepted,
            focusOverride = null,
            window = null,
            alternatives = emptyList(),
            updatedStepNumbers = emptySet(),
            refinedStepNumbers = emptySet(),
            refusalReason = null,
            earlierViews = state.earlierViews + currentView,
            laterViews = state.laterViews.dropLast(1),
            windowComplete = true,
        )
        if (advanced.isRackComplete) return advanced

        val restored = state.laterViews.lastOrNull()
        if (restored != null) {
            return advanced.copy(
                focusOverride = restored.focusOverride,
                window = restored.window,
                alternatives = restored.alternatives,
                updatedStepNumbers = restored.updatedStepNumbers,
                refinedStepNumbers = restored.refinedStepNumbers,
                windowComplete = restored.windowComplete,
            )
        }

        val tail = window.steps.drop(1)
        if (state.deepAnalysis && tail.isNotEmpty()) {
            return advanced.copy(
                window = window.copy(steps = tail, cumulativeRunoutProbability = cumulativeProbability(tail)),
                windowComplete = true,
            )
        }
        return slideWindow(advanced, newLayout, previousTail = tail, previousWindow = window, shouldStop) ?: state
    }

    /** [RunoutPlan.cumulativeRunoutProbability] of [steps]: every step's make and no scratch, every hold but the last. */
    private fun cumulativeProbability(steps: List<PlannedShotStep>): Double {
        var product = 1.0
        steps.forEachIndexed { index, step ->
            product *= step.uncertainty.makeProbability * (1.0 - step.uncertainty.scratchProbability)
            if (index < steps.lastIndex) product *= step.positionHoldProbability
        }
        return product.coerceIn(0.0, 1.0)
    }

    /**
     * "Prev": reopens the last accepted step. The view shown before it was accepted comes back. For a step that was
     * not edited its own choices become the focus override, so nothing changes until the user edits; a step that was
     * edited comes back as the edit it was (mark and override), so resetting it works as before. The view that was
     * focused is kept, with its override, so accepting again restores it. Does nothing at the first step.
     */
    fun back(state: RollingPlanState, shouldStop: () -> Boolean = { false }): RollingPlanState {
        val reopened = state.acceptedSteps.lastOrNull() ?: return state
        val earlier = state.earlierViews.lastOrNull()
        val wasEdited = state.acceptedSteps.size in state.userEditedStepNumbers
        val override = if (wasEdited) earlier?.focusOverride ?: StepOverride.of(reopened) else StepOverride.of(reopened)
        val stepped = state.copy(
            acceptedSteps = state.acceptedSteps.dropLast(1),
            focusOverride = override,
            refusalReason = null,
            earlierViews = state.earlierViews.dropLast(1),
            laterViews = state.laterViews + viewOf(state, keepPins = true),
        )
        if (earlier == null) {
            // Nothing was kept of the step reopened, so it is planned afresh, and the views of the steps after it are
            // gone: their edit marks (and kept steps) go with them, or accepting again would show the planner's own
            // shot under an "edited" mark.
            val number = stepped.focusIndex + 1
            val keptMarks = stepped.userEditedStepNumbers.filterTo(HashSet()) { it <= number }
            return replanFocus(
                stepped.copy(
                    laterViews = emptyList(),
                    userEditedStepNumbers = keptMarks,
                    editOrigins = stepped.editOrigins.filterKeys { it in keptMarks },
                ),
                override = stepped.focusOverride,
                previousSteps = emptyList(),
                compareFrom = 1,
                shouldStop = shouldStop,
            ) ?: state
        }
        return stepped.copy(
            window = earlier.window,
            alternatives = earlier.alternatives,
            updatedStepNumbers = earlier.updatedStepNumbers,
            refinedStepNumbers = earlier.refinedStepNumbers,
            windowComplete = earlier.windowComplete,
        )
    }

    /**
     * Re-plans from the focus with [override] as the first shot; later steps re-fit around it. An override that
     * pots nothing is still shown (so the user can see why), but cannot be accepted. An empty override clears it:
     * the focus returns to the planner's own choice and loses its edit mark, whatever override it held, including
     * a step that is marked as edited whose override is not at hand.
     *
     * The first edit of a step keeps the step as it was shown ([RollingPlanState.editOrigins]); clearing an edited step
     * that has one brings that back as it was, without a search when the horizon, deep-analysis and full-rack settings
     * are unchanged since; after a change only the part of the window that the kept one does not cover is planned
     * afresh. A step without one is planned again.
     *
     * In full-rack mode, the fresh 5-shot window keeps any later steps from the previous window that remain
     * consistent on an unchanged table; otherwise they are dropped and [RollingPlanState.windowComplete] becomes
     * `false` so [extendWindow] can rebuild them.
     */
    fun setOverride(
        state: RollingPlanState,
        override: StepOverride?,
        shouldStop: () -> Boolean = { false },
    ): RollingPlanState {
        val normalised = override?.takeUnless { it.isEmpty }
        if (state.isRackComplete) return state
        val number = state.focusIndex + 1
        val resetsEdit = normalised == null && state.isFocusEdited
        if (normalised == state.focusOverride && state.window != null && !resetsEdit) {
            val unmarked = if (normalised == null) state.userEditedStepNumbers - number else state.userEditedStepNumbers
            return state.copy(refusalReason = null, userEditedStepNumbers = unmarked)
        }
        val origin = state.editOrigins[number]
        if (resetsEdit && origin != null) return restoreEditOrigin(state, origin, shouldStop) ?: state
        val firstEdit = normalised != null && number !in state.userEditedStepNumbers
        val origins = if (firstEdit && state.window != null) {
            state.editOrigins + (number to originOf(state))
        } else {
            state.editOrigins
        }
        val marked = if (normalised == null) {
            state.userEditedStepNumbers - number
        } else {
            state.userEditedStepNumbers + number
        }
        // Steps after the focus are discarded with the restored future, and so are their marks and origins.
        val keptMarks = marked.filterTo(HashSet()) { it <= number }
        return replanFocus(
            state.copy(
                laterViews = emptyList(),
                refusalReason = null,
                userEditedStepNumbers = keptMarks,
                editOrigins = origins.filterKeys { it in keptMarks },
            ),
            override = normalised,
            previousSteps = state.window?.steps.orEmpty(),
            compareFrom = 1,
            shouldStop = shouldStop,
            previousWindow = state.window,
            preserveConsistentTail = state.fullRack,
        ) ?: state
    }

    /** Drops the override on the focused step and returns to the planner's own choice. */
    fun clearOverride(state: RollingPlanState, shouldStop: () -> Boolean = { false }): RollingPlanState =
        setOverride(state, null, shouldStop)

    /**
     * Changes the number of shots shown ([horizon], `1..`[MAX_HORIZON]) or switches deep analysis, and turns
     * full-rack mode off. The accepted steps stay, the window is planned again from the current focus, and the views
     * kept for stepping forward are dropped, as are the views kept for stepping back (they were planned with the old
     * horizon; [back] plans the reopened step afresh). An override on the focus, whether the user's edit or pinned
     * choices, is kept, so a horizon change does not undo an edit. Nothing changes when all settings are already in
     * force.
     */
    fun withHorizon(
        state: RollingPlanState,
        horizon: Int,
        deepAnalysis: Boolean = state.deepAnalysis,
        shouldStop: () -> Boolean = { false },
    ): RollingPlanState {
        val coerced = horizon.coerceIn(1, MAX_HORIZON)
        if (coerced == state.horizon && deepAnalysis == state.deepAnalysis && !state.fullRack) return state
        val number = state.focusIndex + 1
        val keptMarks = state.userEditedStepNumbers.filterTo(HashSet()) { it <= number }
        val resized = state.copy(
            horizon = coerced,
            deepAnalysis = deepAnalysis,
            fullRack = false,
            windowComplete = true,
            earlierViews = emptyList(),
            laterViews = emptyList(),
            refusalReason = null,
            userEditedStepNumbers = keptMarks,
            editOrigins = state.editOrigins.filterKeys { it in keptMarks },
        )
        if (resized.isRackComplete) return resized
        return replanFocus(
            resized,
            override = state.focusOverride,
            previousSteps = state.window?.steps.orEmpty(),
            compareFrom = 0,
            shouldStop = shouldStop,
        ) ?: state
    }

    /**
     * Turns full-rack planning on or off while keeping accepted steps and any focus override.
     *
     * When [fullRack] is true, [RollingPlanState.deepAnalysis] is cleared and [RollingPlanState.horizon] is ignored
     * (taken as [MAX_HORIZON]): this returns the fresh 5-shot focus window, and [RollingPlanState.windowComplete]
     * indicates whether to call [extendWindow] to chain further shots to the end of the rack. Each later step in the
     * chain is planned with a full 5-shot look-ahead from the planned table; position errors are not compounded across
     * steps.
     *
     * When [fullRack] is false, the window is re-planned at [RollingPlanState.horizon] with
     * [RollingPlanState.windowComplete] set to true. Views kept for stepping back or forward are dropped, as in
     * [withHorizon]. Returns [state] unchanged when already in the requested mode or when [shouldStop] fires.
     */
    fun withFullRack(
        state: RollingPlanState,
        fullRack: Boolean,
        shouldStop: () -> Boolean = { false },
    ): RollingPlanState {
        val effectiveDeep = if (fullRack) false else state.deepAnalysis
        if (fullRack == state.fullRack && effectiveDeep == state.deepAnalysis) return state
        val number = state.focusIndex + 1
        val keptMarks = state.userEditedStepNumbers.filterTo(HashSet()) { it <= number }
        val updated = state.copy(
            fullRack = fullRack,
            deepAnalysis = effectiveDeep,
            windowComplete = true,
            earlierViews = emptyList(),
            laterViews = emptyList(),
            refusalReason = null,
            userEditedStepNumbers = keptMarks,
            editOrigins = state.editOrigins.filterKeys { it in keptMarks },
        )
        if (updated.isRackComplete) return updated
        return replanFocus(
            updated,
            override = state.focusOverride,
            previousSteps = state.window?.steps.orEmpty(),
            compareFrom = 0,
            shouldStop = shouldStop,
        ) ?: state
    }

    /**
     * Progressively extends a full-rack window by up to [maxNewSteps] additional shots.
     *
     * Each later step is planned with a full 5-shot look-ahead ([MAX_HORIZON]) from the nominal table and rules left
     * by the previous step (derived with the same rules as [acceptAndAdvance]), taking that plan's first step.
     * Position errors are not compounded across steps in the chain; each step assumes the nominal landing of the shot
     * before it.
     *
     * Extension stops — and [RollingPlanState.windowComplete] becomes `true` — once the rack is complete, no legal
     * direct pot remains from the resulting table, or the last step cannot be accepted (see [advanceRefusal]).
     *
     * Returns [state] unchanged when [RollingPlanState.fullRack] is false, [RollingPlanState.windowComplete] is
     * already true, or [maxNewSteps] is not positive. If [shouldStop] fires during an extension search, [state] is
     * returned unchanged and nothing from the interrupted call is written to [RollingPlanState.cache].
     */
    fun extendWindow(
        state: RollingPlanState,
        maxNewSteps: Int = 1,
        shouldStop: () -> Boolean = { false },
    ): RollingPlanState {
        if (!state.fullRack || state.windowComplete || maxNewSteps <= 0) return state
        val initialWindow = state.window
        if (state.isRackComplete || initialWindow == null || initialWindow.steps.isEmpty()) {
            return state.copy(windowComplete = true)
        }

        val steps = initialWindow.steps.toMutableList()
        var cache = state.cache
        val extraExplanationLines = mutableListOf<String>()

        var rulesBeforeLast = state.focusRules
        for (i in 0 until steps.lastIndex) {
            rulesBeforeLast = MultiShotPlanner.rulesAfterPotting(rulesBeforeLast, steps[i].targetBall)
        }
        var lastStep = steps.last()
        var tailState = nextTableAfter(lastStep, rulesBeforeLast, state.baseRules.gameType)
        var reachedEnd = tailState == null

        var added = 0
        while (!reachedEnd && added < maxNewSteps) {
            val next = tailState ?: break
            val searched = search(
                cache = cache,
                layout = next.layout,
                rules = next.rules,
                state = state,
                override = null,
                shouldStop = shouldStop,
            )
            if (searched.stopped) return state
            cache = searched.cache

            val extensionPlan = searched.plans.firstOrNull()
            if (extensionPlan == null || extensionPlan.steps.isEmpty()) {
                reachedEnd = true
                break
            }

            val stepOffset = state.focusIndex + steps.size
            val renumberedExtension = renumber(extensionPlan, stepOffset)
            val nextStep = renumberedExtension.steps.first()
            steps += nextStep
            extraExplanationLines += firstStepExplanationLines(renumberedExtension, nextStep, next.rules)
            added++

            rulesBeforeLast = next.rules
            lastStep = nextStep
            tailState = nextTableAfter(lastStep, rulesBeforeLast, state.baseRules.gameType)
            if (tailState == null) reachedEnd = true
        }

        if (added == 0) {
            return state.copy(windowComplete = true, cache = cache)
        }

        val newCumulative = cumulativeProbability(steps)
        val newScore = minOf(initialWindow.expectedValueScore, newCumulative * steps.last().positionHoldProbability)
        val updatedReasons = appendStepExplanations(
            existingReasons = initialWindow.explanationReasons,
            extraLines = extraExplanationLines,
            stepCount = steps.size,
            cumulativeProbability = newCumulative,
        )
        val updatedWindow = initialWindow.copy(
            steps = steps,
            cumulativeRunoutProbability = newCumulative,
            expectedValueScore = newScore,
            explanationReasons = updatedReasons,
        )
        return state.copy(
            window = updatedWindow,
            windowComplete = reachedEnd,
            cache = cache,
        )
    }

    /**
     * Makes [plan], one of [RollingPlanState.alternatives], the window. The step is not marked as edited and nothing
     * is searched: the plan is already computed. Its first shot becomes the focus override (pinned) so that later
     * operations, such as a horizon change, keep it; [clearOverride] returns to the planner's own choice. The
     * previous window joins the alternatives. The state is returned unchanged when [plan] is not on offer.
     *
     * In full-rack mode, any later steps of the previous window that remain consistent on an unchanged table are kept;
     * otherwise they are dropped and [RollingPlanState.windowComplete] tells the caller whether to call [extendWindow].
     */
    fun chooseAlternative(state: RollingPlanState, plan: RunoutPlan): RollingPlanState {
        val first = plan.steps.firstOrNull() ?: return state
        if (state.isRackComplete || plan !in state.alternatives) return state
        val number = state.focusIndex + 1
        val keptMarks = state.userEditedStepNumbers.filterTo(HashSet()) { it < number }
        val candidates = listOfNotNull(state.window) + state.alternatives
        val chosen = if (state.fullRack) {
            attachConsistentTail(
                fresh = plan,
                previousSteps = state.window?.steps.orEmpty(),
                previousWindow = state.window,
                focusIndex = state.focusIndex,
                focusRules = state.focusRules,
                gameType = state.baseRules.gameType,
            )
        } else {
            plan
        }
        val changes = changedSteps(state.window?.steps.orEmpty(), chosen.steps, 1)
        val complete = computeWindowComplete(
            fullRack = state.fullRack,
            isRackComplete = false,
            focusRules = state.focusRules,
            gameType = state.baseRules.gameType,
            window = chosen,
        )
        return state.copy(
            focusOverride = StepOverride.of(first),
            window = chosen,
            alternatives = alternativesTo(chosen, candidates),
            updatedStepNumbers = changes.routeChanged,
            refinedStepNumbers = changes.strokeRefined,
            // The focus is no longer the user's edit; steps after it go with the discarded future.
            userEditedStepNumbers = keptMarks,
            editOrigins = state.editOrigins.filterKeys { it in keptMarks },
            laterViews = emptyList(),
            refusalReason = null,
            windowComplete = complete,
        )
    }

    /**
     * Makes sure [RollingPlanState.defaultFocusStep] is known: when the focus carries an override and the planner's own
     * plan without it is not remembered, it is planned now (one search). The returned state equals [state] apart
     * from its memo.
     */
    fun withDefaultFocusStep(state: RollingPlanState, shouldStop: () -> Boolean = { false }): RollingPlanState {
        if (state.focusOverride == null || state.isRackComplete) return state
        if (cachedDefaultFocusStep(state) != null) return state
        val searched = search(state.cache, state.focusLayout, state.focusRules, state, override = null, shouldStop)
        return if (searched.stopped) state else state.copy(cache = searched.cache)
    }

    /** The planner's own first step at the focus, if its plan without an override is in the memo. */
    internal fun cachedDefaultFocusStep(state: RollingPlanState): PlannedShotStep? {
        if (state.isRackComplete) return null
        val key = PlanKey(
            state.focusLayout, state.focusRules, state.profile,
            effectiveHorizon(state), effectiveDeepAnalysis(state),
            override = null, allowNonPotting = false,
        )
        val plan = state.cache[key]?.firstOrNull() ?: return null
        return renumber(plan, state.focusIndex).steps.firstOrNull()
    }

    /**
     * The user moved a ball: every accepted step is dropped and [newLayout] becomes the base table. [rules]
     * defaults to the rules at the current focus, so an 8-ball group assigned by an accepted shot is kept.
     */
    fun rebase(
        state: RollingPlanState,
        newLayout: TableLayout,
        rules: GameRulesState = state.focusRules,
        shouldStop: () -> Boolean = { false },
    ): RollingPlanState = replanFocus(
        state.copy(
            baseLayout = newLayout,
            baseRules = rules,
            acceptedSteps = emptyList(),
            focusOverride = null,
            window = null,
            alternatives = emptyList(),
            updatedStepNumbers = emptySet(),
            refinedStepNumbers = emptySet(),
            userEditedStepNumbers = emptySet(),
            editOrigins = emptyMap(),
            refusalReason = null,
            earlierViews = emptyList(),
            laterViews = emptyList(),
            windowComplete = true,
        ),
        override = null,
        previousSteps = emptyList(),
        compareFrom = 0,
        shouldStop = shouldStop,
    ) ?: state

    // ---------------------------------------------------------------------------------------------
    // Other shots at the focus
    // ---------------------------------------------------------------------------------------------

    /**
     * The direct pots the player may play instead of the focused step, at once and without a search: every legal ball
     * at the focus ([GameRulesState.legalTargetBalls]: the player's group, or the 8 once it is cleared, in 8-ball; the
     * lowest ball in 9-ball and 10-ball) into [pocketId], or into any pocket when it is `null`, whose make probability is
     * above `0`. The make probability here is the stroke-free one the planner gives a next shot
     * ([CandidateShot.makeProbability]); [evaluateCandidate] replaces it with that of the planner's stroke. Sorted by it,
     * best first; the planner's own pick at the focus ([RollingPlanState.defaultFocusStep]) and the focused step are
     * marked (at a focus with an override the pick is only known once [withDefaultFocusStep] has worked it out). Empty
     * when the rack is complete.
     */
    fun quickCandidateShots(state: RollingPlanState, pocketId: PocketId? = null): List<CandidateShot> {
        if (state.isRackComplete) return emptyList()
        val layout = state.focusLayout
        val cue = layout.cueBall() ?: return emptyList()
        val windows = PocketEntry.Cache.shared(layout.table)
        val planChoice = state.defaultFocusStep
        val onTable = state.focusStep
        val pockets = layout.table.pockets.filter { pocketId == null || it.id == pocketId }
        val result = ArrayList<CandidateShot>()
        for (target in state.focusRules.legalTargetBalls(layout)) {
            for (pocket in pockets) {
                val aim = MultiShotPlanner.playableAim(layout, cue, target, pocket, windows) ?: continue
                val make = HeatZoneGenerator.shotQuality(aim, pocket, state.profile.aimErrorStdRad, layout.balls, windows)
                if (make <= 0.0) continue
                result += CandidateShot(
                    targetBallNumber = target.number,
                    pocketId = pocket.id,
                    makeProbability = make,
                    positionChance = null,
                    isPlanChoice = planChoice != null && planChoice.isPair(target.id, pocket.id),
                    isOnTable = onTable != null && onTable.isPair(target.id, pocket.id),
                    targetBallId = target.id,
                )
            }
        }
        return result.sortedWith(
            compareByDescending<CandidateShot> { it.makeProbability }
                .thenBy { it.targetBallNumber }
                .thenBy { it.targetBallId }
                .thenBy { it.pocketId.ordinal },
        )
    }

    /**
     * [candidate] (from [quickCandidateShots]) with the planner's stroke for it: a one-shot search from the focus with
     * the candidate's ball and pocket pinned ([MultiShotPlanner.planRunoutWithStatus], `horizonShots = 1`, so its score
     * weighs the leave by the best pot after it). For the focused step's own ball and pocket the step's stroke is pinned
     * too, and for the planner's own pick at an edited focus the pick's stroke, so their figures are exactly those of the
     * step shown. The result has the stroke's make probability, its position chance, the search's score and the step;
     * a candidate with no stroke that plays as planned is returned with [CandidateShot.step] `null` and its quick make
     * probability (unless it is the focused step itself, whose forced stroke is evaluated as it is shown). `null` when
     * [shouldStop] fired.
     */
    fun evaluateCandidate(
        state: RollingPlanState,
        candidate: CandidateShot,
        shouldStop: () -> Boolean = { false },
    ): CandidateShot? {
        val ball = candidate.targetBallId
        val pocket = candidate.pocketId
        val focus = state.focusStep
        val pick = state.defaultFocusStep
        val pinned = when {
            focus != null && focus.isPair(ball, pocket) -> StepOverride.of(focus)
            pick != null && pick.isPair(ball, pocket) -> StepOverride.of(pick)
            else -> StepOverride(pocketId = pocket, targetBallNumber = candidate.targetBallNumber, targetBallId = ball)
        }
        fun run(allowNonPotting: Boolean): RunoutSearchResult = MultiShotPlanner.planRunoutWithStatus(
            layout = state.focusLayout,
            rulesState = state.focusRules,
            playerProfile = state.profile,
            horizonShots = 1,
            customFirstShotTip = pinned.tip,
            customFirstShotSpeedUnits = pinned.speedUnits,
            customFirstShotTargetBallId = ball,
            customFirstShotPocketId = pocket,
            allowHighScratchFirstShot = allowNonPotting,
            firstStepNumber = state.focusIndex + 1,
            shouldStop = shouldStop,
        )
        var found = run(allowNonPotting = false)
        if (found.stopped) return null
        if (found.plans.isEmpty() && candidate.isOnTable) {
            found = run(allowNonPotting = true)
            if (found.stopped) return null
        }
        val plan = found.plans.firstOrNull() ?: return candidate.copy(step = null, score = null)
        val step = plan.steps.first()
        return candidate.copy(
            makeProbability = step.uncertainty.makeProbability,
            positionChance = step.positionChance,
            score = plan.expectedValueScore,
            step = step,
        )
    }

    /**
     * The other shots at the focus with the planner's figures: [quickCandidateShots] into [pocketId] (or any pocket),
     * each through [evaluateCandidate], keeping those whose stroke pots with a make probability above `0`. Sorted by the
     * planner's score, best first, with the planner's own pick and the focused step marked. `null` when [shouldStop]
     * fired; nothing partial is returned. Costs one one-shot search per candidate (of one ball and pocket each); a caller
     * that wants the rows to fill in one by one calls [quickCandidateShots] and then [evaluateCandidate] itself.
     */
    fun candidateShots(
        state: RollingPlanState,
        pocketId: PocketId? = null,
        shouldStop: () -> Boolean = { false },
    ): List<CandidateShot>? {
        val evaluated = ArrayList<CandidateShot>()
        for (candidate in quickCandidateShots(state, pocketId)) {
            if (shouldStop()) return null
            val full = evaluateCandidate(state, candidate, shouldStop) ?: return null
            if (full.step != null && full.makeProbability > 0.0) evaluated += full
        }
        return evaluated.sortedWith(
            compareByDescending<CandidateShot> { it.score ?: 0.0 }
                .thenBy { it.targetBallNumber }
                .thenBy { it.targetBallId }
                .thenBy { it.pocketId.ordinal },
        )
    }

    private fun PlannedShotStep.isPair(ballId: Int, pocket: PocketId): Boolean =
        targetBall.id == ballId && pocketId == pocket

    // ---------------------------------------------------------------------------------------------
    // Internals
    // ---------------------------------------------------------------------------------------------

    /** The plans of one [search]; when [stopped] they are partial and [cache] is the cache without them. */
    private class Searched(val plans: List<RunoutPlan>, val cache: PlanCache, val stopped: Boolean = false)

    private class NextTable(val layout: TableLayout, val rules: GameRulesState)

    private const val TABLE_MATCH_TOLERANCE_METERS: Double = 1e-6

    private fun effectiveHorizon(state: RollingPlanState): Int =
        if (state.fullRack) MAX_HORIZON else state.horizon

    private fun effectiveDeepAnalysis(state: RollingPlanState): Boolean =
        if (state.fullRack) false else state.deepAnalysis

    /**
     * Derives the table and rules that follow [step] (played under [rulesBefore]), using the same acceptability and
     * rack-completion checks as [acceptAndAdvance]. Returns `null` when [step] cannot be accepted or completes the
     * rack.
     */
    private fun nextTableAfter(
        step: PlannedShotStep,
        rulesBefore: GameRulesState,
        gameType: GameType,
    ): NextTable? {
        if (stepAdvanceRefusal(step, rulesBefore) != null) return null
        val nextLayout = step.resultingLayout ?: return null
        val nextRules = MultiShotPlanner.rulesAfterPotting(rulesBefore, step.targetBall)
        if (isRackCompleteAfter(step, nextLayout, nextRules, gameType)) return null
        return NextTable(nextLayout, nextRules)
    }

    private fun computeWindowComplete(
        fullRack: Boolean,
        isRackComplete: Boolean,
        focusRules: GameRulesState,
        gameType: GameType,
        window: RunoutPlan?,
    ): Boolean {
        if (!fullRack || isRackComplete) return true
        val steps = window?.steps ?: return true
        if (steps.isEmpty()) return true
        var rulesBeforeLast = focusRules
        for (i in 0 until steps.lastIndex) {
            rulesBeforeLast = MultiShotPlanner.rulesAfterPotting(rulesBeforeLast, steps[i].targetBall)
        }
        return nextTableAfter(steps.last(), rulesBeforeLast, gameType) == null
    }

    /**
     * In full-rack mode, appends any steps of [previousSteps] beyond [fresh]'s length that remain consistent with the
     * table and rules left by [fresh]: the seam step targets the same ball and pocket and leaves an unchanged table
     * and rules state, and each carried-over step starts from the exact ball positions it was planned on. Otherwise
     * the later steps are dropped so [extendWindow] can rebuild them.
     */
    private fun attachConsistentTail(
        fresh: RunoutPlan,
        previousSteps: List<PlannedShotStep>,
        previousWindow: RunoutPlan?,
        focusIndex: Int,
        focusRules: GameRulesState,
        gameType: GameType,
    ): RunoutPlan {
        val prefixLen = fresh.steps.size
        if (prefixLen == 0 || previousSteps.size <= prefixLen) return fresh

        var rulesBeforeFreshLast = focusRules
        for (i in 0 until prefixLen - 1) {
            rulesBeforeFreshLast = MultiShotPlanner.rulesAfterPotting(rulesBeforeFreshLast, fresh.steps[i].targetBall)
        }
        val freshSeam = fresh.steps.last()
        val afterFresh = nextTableAfter(freshSeam, rulesBeforeFreshLast, gameType) ?: return fresh

        var rulesBeforePrevLast = focusRules
        for (i in 0 until prefixLen - 1) {
            rulesBeforePrevLast = MultiShotPlanner.rulesAfterPotting(rulesBeforePrevLast, previousSteps[i].targetBall)
        }
        val prevSeam = previousSteps[prefixLen - 1]
        val afterPrev = nextTableAfter(prevSeam, rulesBeforePrevLast, gameType) ?: return fresh

        if (freshSeam.targetBall.id != prevSeam.targetBall.id ||
            freshSeam.pocketId != prevSeam.pocketId ||
            afterFresh.rules != afterPrev.rules ||
            !sameTable(afterFresh.layout, afterPrev.layout)
        ) {
            return fresh
        }

        val keptTail = mutableListOf<PlannedShotStep>()
        var currentLayout = afterFresh.layout
        var currentRules = afterFresh.rules
        for (j in prefixLen until previousSteps.size) {
            val candidate = previousSteps[j]
            if (!stepMatchesTable(candidate, currentLayout, currentRules)) break
            val renumberedStep = candidate.copy(stepNumber = focusIndex + prefixLen + keptTail.size + 1)
            keptTail += renumberedStep
            val next = nextTableAfter(renumberedStep, currentRules, gameType) ?: break
            currentLayout = next.layout
            currentRules = next.rules
        }
        if (keptTail.isEmpty()) return fresh

        val combinedSteps = fresh.steps + keptTail
        val newCumulative = cumulativeProbability(combinedSteps)
        val newScore = minOf(fresh.expectedValueScore, newCumulative * combinedSteps.last().positionHoldProbability)
        val carriedExplanations = extractStepExplanations(previousWindow?.explanationReasons.orEmpty(), keptTail)
        val updatedReasons = appendStepExplanations(
            existingReasons = fresh.explanationReasons,
            extraLines = carriedExplanations,
            stepCount = combinedSteps.size,
            cumulativeProbability = newCumulative,
        )
        return fresh.copy(
            steps = combinedSteps,
            cumulativeRunoutProbability = newCumulative,
            expectedValueScore = newScore,
            explanationReasons = updatedReasons,
        )
    }

    private fun sameTable(a: TableLayout, b: TableLayout): Boolean {
        if (a.table != b.table || a.balls.size != b.balls.size) return false
        val byId = b.balls.associateBy { it.id }
        for (ball in a.balls) {
            val other = byId[ball.id] ?: return false
            if (ball.number != other.number) return false
            if (ball.radiusMeters != other.radiusMeters) return false
            if (ball.position.distanceTo(other.position) > TABLE_MATCH_TOLERANCE_METERS) return false
        }
        return true
    }

    private fun stepMatchesTable(step: PlannedShotStep, layout: TableLayout, rules: GameRulesState): Boolean {
        val cue = layout.cueBall() ?: return false
        val target = layout.ballById(step.targetBall.id) ?: return false
        if (rules.legalTargetBalls(layout).none { it.id == step.targetBall.id }) return false
        if (cue.position.distanceTo(step.compensatedAim.geometricAim.cueBallPos) > TABLE_MATCH_TOLERANCE_METERS) {
            return false
        }
        if (target.position.distanceTo(step.targetBall.position) > TABLE_MATCH_TOLERANCE_METERS) {
            return false
        }
        return true
    }

    private fun firstStepExplanationLines(
        renumberedExtension: RunoutPlan,
        step: PlannedShotStep,
        rulesBefore: GameRulesState,
    ): List<String> {
        var count = 2
        if (rulesBefore.gameType == GameType.EIGHT_BALL && step.targetBall.isEightBall) count++
        if (step.breakoutOpportunity != null) count++
        return renumberedExtension.explanationReasons.take(count)
    }

    private val STEP_HEADER = Regex("""^Step (\d+): pot ball """)

    private fun extractStepExplanations(reasons: List<String>, steps: List<PlannedShotStep>): List<String> {
        if (reasons.isEmpty() || steps.isEmpty()) return emptyList()
        val wanted = steps.map { it.stepNumber }.toSet()
        val result = mutableListOf<String>()
        var capturing = false
        for (line in reasons) {
            val match = STEP_HEADER.find(line)
            if (match != null) {
                capturing = match.groupValues[1].toInt() in wanted
            } else if (line.startsWith("Problem ball ") || line.startsWith("Best leave ") || line.startsWith("Plan covers ")) {
                capturing = false
            }
            if (capturing) result += line
        }
        return result
    }

    private fun appendStepExplanations(
        existingReasons: List<String>,
        extraLines: List<String>,
        stepCount: Int,
        cumulativeProbability: Double,
    ): List<String> {
        val body = if (existingReasons.lastOrNull()?.startsWith("Plan covers ") == true) {
            existingReasons.dropLast(1)
        } else {
            existingReasons
        }
        val percent = (cumulativeProbability * 100.0).roundToInt().coerceIn(0, 100)
        return body + extraLines + "Plan covers $stepCount shot(s) with $percent% combined success."
    }

    /**
     * What [state] shows at its focus. [keepPins] also keeps the pinned choices of a step that was reopened or
     * taken as an alternative; without it only the user's own edit is recorded, so that the views of accepted steps
     * do not change when a step is reopened and accepted again.
     */
    private fun viewOf(state: RollingPlanState, keepPins: Boolean): RollingView = RollingView(
        window = state.window,
        alternatives = state.alternatives,
        updatedStepNumbers = state.updatedStepNumbers,
        refinedStepNumbers = state.refinedStepNumbers,
        focusOverride = state.focusOverride.takeIf { keepPins || state.isFocusEdited },
        windowComplete = state.windowComplete,
    )

    /** [state]'s focus as it is shown now, with the settings its window was planned with. */
    private fun originOf(state: RollingPlanState): EditOrigin = EditOrigin(
        view = viewOf(state, keepPins = true),
        horizon = effectiveHorizon(state),
        deepAnalysis = effectiveDeepAnalysis(state),
        fullRack = state.fullRack,
    )

    /**
     * Resets the edited focus of [state] to [origin], the step as it was shown before its first edit. Returns `null`
     * when a search that was needed was stopped.
     *
     * With the settings the window was planned with still in force, the kept view comes back as it is and nothing is
     * searched. After a change of horizon, deep analysis or full rack, the planner's own plan at the focus is searched
     * (it says how many shots the window has now, and which other routes there are); the kept window is cut to that
     * length, or, if it is shorter, extended with a search from the table its last shot leaves. The shots the kept window
     * already has are not planned again.
     */
    private fun restoreEditOrigin(
        state: RollingPlanState,
        origin: EditOrigin,
        shouldStop: () -> Boolean,
    ): RollingPlanState? {
        val number = state.focusIndex + 1
        val view = origin.view
        val kept = view.window ?: return null
        val keptMarks = (state.userEditedStepNumbers - number).filterTo(HashSet()) { it < number }
        val restored = state.copy(
            focusOverride = view.focusOverride,
            window = kept,
            alternatives = view.alternatives,
            updatedStepNumbers = view.updatedStepNumbers,
            refinedStepNumbers = view.refinedStepNumbers,
            windowComplete = view.windowComplete,
            laterViews = emptyList(),
            refusalReason = null,
            userEditedStepNumbers = keptMarks,
            editOrigins = state.editOrigins.filterKeys { it in keptMarks },
        )
        val sameSettings = origin.horizon == effectiveHorizon(state) &&
            origin.deepAnalysis == effectiveDeepAnalysis(state) &&
            origin.fullRack == state.fullRack
        if (sameSettings) return restored

        val searched = search(state.cache, state.focusLayout, state.focusRules, state, override = null, shouldStop)
        if (searched.stopped) return null
        val numbered = searched.plans.map { renumber(it, state.focusIndex) }
        val wanted = numbered.firstOrNull()?.steps?.size?.takeIf { it > 0 }
            ?: return restored.copy(cache = searched.cache)
        val fitted = fitWindow(state, kept, wanted, searched.cache, shouldStop) ?: return null
        val changes = changedSteps(state.window?.steps.orEmpty(), fitted.window.steps, 1)
        return restored.copy(
            window = fitted.window,
            alternatives = alternativesTo(fitted.window, numbered),
            updatedStepNumbers = changes.routeChanged,
            refinedStepNumbers = changes.strokeRefined,
            cache = fitted.cache,
            windowComplete = computeWindowComplete(
                fullRack = state.fullRack,
                isRackComplete = state.isRackComplete,
                focusRules = state.focusRules,
                gameType = state.baseRules.gameType,
                window = fitted.window,
            ),
        )
    }

    private class Fitted(val window: RunoutPlan, val cache: PlanCache)

    /**
     * [kept], a window planned from the focus of [state], made [wanted] shots long: cut when it is longer; when it is
     * shorter, extended with the first steps of the best plan from the table its last shot leaves (as far as the rack
     * goes, and as long as that shot can be accepted). Its first shots are never planned again. Returns `null` when a
     * search was stopped.
     */
    private fun fitWindow(
        state: RollingPlanState,
        kept: RunoutPlan,
        wanted: Int,
        cache: PlanCache,
        shouldStop: () -> Boolean,
    ): Fitted? {
        val keptSteps = kept.steps
        if (keptSteps.size == wanted) return Fitted(kept, cache)
        if (keptSteps.size > wanted) {
            val steps = keptSteps.take(wanted)
            val cumulative = cumulativeProbability(steps)
            val reasons = appendStepExplanations(
                existingReasons = withoutStepsAfter(kept.explanationReasons, steps.last().stepNumber),
                extraLines = emptyList(),
                stepCount = steps.size,
                cumulativeProbability = cumulative,
            )
            val window = kept.copy(
                steps = steps,
                cumulativeRunoutProbability = cumulative,
                expectedValueScore = minOf(kept.expectedValueScore, cumulative * steps.last().positionHoldProbability),
                explanationReasons = reasons,
            )
            return Fitted(window, cache)
        }
        var rulesBeforeLast = state.focusRules
        for (i in 0 until keptSteps.lastIndex) {
            rulesBeforeLast = MultiShotPlanner.rulesAfterPotting(rulesBeforeLast, keptSteps[i].targetBall)
        }
        val next = nextTableAfter(keptSteps.last(), rulesBeforeLast, state.baseRules.gameType)
            ?: return Fitted(kept, cache)
        val searched = search(cache, next.layout, next.rules, state, override = null, shouldStop)
        if (searched.stopped) return null
        val tailPlan = searched.plans.firstOrNull()?.let { renumber(it, state.focusIndex + keptSteps.size) }
        val tail = tailPlan?.steps?.take(wanted - keptSteps.size).orEmpty()
        if (tailPlan == null || tail.isEmpty()) return Fitted(kept, searched.cache)
        val steps = keptSteps + tail
        val cumulative = cumulativeProbability(steps)
        val reasons = appendStepExplanations(
            existingReasons = kept.explanationReasons,
            extraLines = extractStepExplanations(tailPlan.explanationReasons, tail),
            stepCount = steps.size,
            cumulativeProbability = cumulative,
        )
        val window = kept.copy(
            steps = steps,
            cumulativeRunoutProbability = cumulative,
            expectedValueScore = minOf(kept.expectedValueScore, cumulative * steps.last().positionHoldProbability),
            explanationReasons = reasons,
        )
        return Fitted(window, searched.cache)
    }

    /** [reasons] without the lines of the steps numbered above [lastStepNumber]. */
    private fun withoutStepsAfter(reasons: List<String>, lastStepNumber: Int): List<String> {
        val result = mutableListOf<String>()
        var skipping = false
        for (line in reasons) {
            val match = STEP_HEADER.find(line)
            if (match != null) {
                skipping = match.groupValues[1].toInt() > lastStepNumber
            } else if (line.startsWith("Problem ball ") || line.startsWith("Best leave ") || line.startsWith("Plan covers ")) {
                skipping = false
            }
            if (!skipping) result += line
        }
        return result
    }

    /** Planner results for a table, from the cache when possible. */
    private fun search(
        cache: PlanCache,
        layout: TableLayout,
        rules: GameRulesState,
        state: RollingPlanState,
        override: StepOverride?,
        shouldStop: () -> Boolean,
    ): Searched {
        val horizon = effectiveHorizon(state)
        val deep = effectiveDeepAnalysis(state)
        var memo = cache
        var stopped = false
        fun run(allowNonPotting: Boolean): List<RunoutPlan> {
            val key = PlanKey(layout, rules, state.profile, horizon, deep, override, allowNonPotting)
            memo[key]?.let { return it }
            val result = MultiShotPlanner.planRunoutWithStatus(
                layout = layout,
                rulesState = rules,
                playerProfile = state.profile,
                horizonShots = horizon,
                deepAnalysis = deep,
                customFirstShotTip = override?.tip,
                customFirstShotSpeedUnits = override?.speedUnits,
                customFirstShotTargetBallNumber = override?.targetBallNumber,
                customFirstShotTargetBallId = override?.targetBallId,
                customFirstShotPocketId = override?.pocketId,
                allowHighScratchFirstShot = allowNonPotting,
                shouldStop = shouldStop,
            )
            // A partial result is never remembered: the next call with the same key must search properly.
            if (result.stopped) stopped = true else memo = memo.with(key, result.plans)
            return result.plans
        }
        var plans = run(allowNonPotting = false)
        // An edit that pots nothing still gets a window, so the user sees what the shot does.
        if (!stopped && plans.isEmpty() && override != null) plans = run(allowNonPotting = true)
        return Searched(plans, memo, stopped)
    }

    /**
     * Plans from the focus with [override] and replaces the window; used by start, edits, rebase and fallbacks.
     * Returns `null` when the search was stopped.
     */
    private fun replanFocus(
        state: RollingPlanState,
        override: StepOverride?,
        previousSteps: List<PlannedShotStep>,
        compareFrom: Int,
        shouldStop: () -> Boolean,
        previousWindow: RunoutPlan? = null,
        preserveConsistentTail: Boolean = false,
    ): RollingPlanState? {
        val searched = search(state.cache, state.focusLayout, state.focusRules, state, override, shouldStop)
        if (searched.stopped) return null
        val offset = state.focusIndex
        val numbered = searched.plans.map { renumber(it, offset) }
        val best = numbered.firstOrNull()
        val finalWindow = if (best != null && state.fullRack && preserveConsistentTail) {
            attachConsistentTail(
                fresh = best,
                previousSteps = previousSteps,
                previousWindow = previousWindow,
                focusIndex = offset,
                focusRules = state.focusRules,
                gameType = state.baseRules.gameType,
            )
        } else {
            best
        }
        val changes = if (finalWindow == null) StepChanges.NONE else changedSteps(previousSteps, finalWindow.steps, compareFrom)
        val complete = computeWindowComplete(
            fullRack = state.fullRack,
            isRackComplete = state.isRackComplete,
            focusRules = state.focusRules,
            gameType = state.baseRules.gameType,
            window = finalWindow,
        )
        return state.copy(
            focusOverride = override,
            window = finalWindow,
            alternatives = alternativesTo(finalWindow, numbered),
            updatedStepNumbers = changes.routeChanged,
            refinedStepNumbers = changes.strokeRefined,
            cache = searched.cache,
            windowComplete = complete,
        )
    }

    /**
     * Plans a full horizon from [newLayout] after a step was accepted, keeping the previously shown next shot
     * unless the fresh plan is at least [UPDATE_THRESHOLD_FRACTION] better.
     */
    private fun slideWindow(
        advanced: RollingPlanState,
        newLayout: TableLayout,
        previousTail: List<PlannedShotStep>,
        previousWindow: RunoutPlan,
        shouldStop: () -> Boolean,
    ): RollingPlanState? {
        val rules = advanced.focusRules
        val fresh = search(advanced.cache, newLayout, rules, advanced, override = null, shouldStop)
        if (fresh.stopped) return null
        val offset = advanced.focusIndex
        val freshPlans = fresh.plans.map { renumber(it, offset) }
        val best = freshPlans.firstOrNull()
            ?: return advanced.copy(cache = fresh.cache, windowComplete = true)

        var chosen = best
        var cache = fresh.cache
        val shown = previousTail.firstOrNull()
        if (shown != null && !sameChoice(best.steps.first(), shown)) {
            val kept = search(cache, newLayout, rules, advanced, override = StepOverride.of(shown), shouldStop)
            if (kept.stopped) return null
            cache = kept.cache
            val keptPlan = kept.plans.firstOrNull()?.let { renumber(it, offset) }
            if (keptPlan != null &&
                best.expectedValueScore < keptPlan.expectedValueScore * (1.0 + UPDATE_THRESHOLD_FRACTION)
            ) {
                chosen = keptPlan
            }
        }
        val finalWindow = if (advanced.fullRack) {
            attachConsistentTail(
                fresh = chosen,
                previousSteps = previousTail,
                previousWindow = previousWindow,
                focusIndex = offset,
                focusRules = rules,
                gameType = advanced.baseRules.gameType,
            )
        } else {
            chosen
        }
        val changes = changedSteps(previousTail, finalWindow.steps, 0)
        val complete = computeWindowComplete(
            fullRack = advanced.fullRack,
            isRackComplete = false,
            focusRules = rules,
            gameType = advanced.baseRules.gameType,
            window = finalWindow,
        )
        return advanced.copy(
            window = finalWindow,
            alternatives = alternativesTo(finalWindow, freshPlans),
            updatedStepNumbers = changes.routeChanged,
            refinedStepNumbers = changes.strokeRefined,
            cache = cache,
            windowComplete = complete,
        )
    }

    /** Plans from [candidates] that open with a different target or pocket than [chosen]. */
    private fun alternativesTo(chosen: RunoutPlan?, candidates: List<RunoutPlan>): List<RunoutPlan> {
        val first = chosen?.steps?.firstOrNull() ?: return emptyList()
        return candidates.filter { plan ->
            val other = plan.steps.firstOrNull()
            other != null && (other.targetBall.id != first.targetBall.id || other.pocketId != first.pocketId)
        }
    }

    private fun sameChoice(a: PlannedShotStep, b: PlannedShotStep): Boolean =
        a.targetBall.id == b.targetBall.id &&
            a.pocketId == b.pocketId &&
            a.recommendedTip == b.recommendedTip &&
            a.recommendedSpeedUnits == b.recommendedSpeedUnits

    private class StepChanges(val routeChanged: Set<Int>, val strokeRefined: Set<Int>) {
        companion object {
            val NONE = StepChanges(emptySet(), emptySet())
        }
    }

    /**
     * Compares the steps in [after], from index [from], with the step at the same index in [before]. A different
     * target ball or pocket is a route change; the same target and pocket with a different tip or speed is a
     * stroke refinement.
     */
    private fun changedSteps(
        before: List<PlannedShotStep>,
        after: List<PlannedShotStep>,
        from: Int,
    ): StepChanges {
        val route = HashSet<Int>()
        val stroke = HashSet<Int>()
        for (index in from until minOf(before.size, after.size)) {
            val old = before[index]
            val new = after[index]
            when {
                old.targetBall.id != new.targetBall.id || old.pocketId != new.pocketId ->
                    route += new.stepNumber
                !sameChoice(old, new) -> stroke += new.stepNumber
            }
        }
        return StepChanges(route, stroke)
    }

    private val STEP_REFERENCE = Regex("""\bStep (\d+)\b""")

    /** Shifts step numbers (and "Step n" mentions in the explanations) so they count from the base table. */
    private fun renumber(plan: RunoutPlan, offset: Int): RunoutPlan {
        if (offset == 0) return plan
        return plan.copy(
            steps = plan.steps.map { it.copy(stepNumber = it.stepNumber + offset) },
            explanationReasons = plan.explanationReasons.map { reason ->
                STEP_REFERENCE.replace(reason) { match -> "Step ${match.groupValues[1].toInt() + offset}" }
            },
        )
    }
}

/**
 * A direct pot the player may play at the focus instead of the planned shot ([RollingRunoutPlanner.quickCandidateShots],
 * [RollingRunoutPlanner.evaluateCandidate]).
 *
 * [makeProbability] is, until the candidate is evaluated ([step] `null`), the stroke-free make probability the planner
 * gives a next shot ([HeatZoneGenerator.shotQuality] at the player's aim error), and once it is, the make probability of
 * the planner's stroke ([PlannedShotStep.uncertainty]). [positionChance] is that stroke's
 * [PlannedShotStep.positionChance], `null` until evaluated and on the rack's last ball. [score] is the planner's score
 * of the candidate's one-shot plan ([RunoutPlan.expectedValueScore]), `null` until evaluated. [isPlanChoice] marks the
 * planner's own pick at the focus, [isOnTable] the ball and pocket of the focused step (the two differ after an edit).
 * Pin a candidate with `StepOverride(pocketId = pocketId, targetBallNumber = targetBallNumber, targetBallId =
 * targetBallId)` through [RollingRunoutPlanner.setOverride]. [targetBallId] is the ball's
 * [com.runout.engine.model.Ball.id] (equal to [targetBallNumber] unless that number is on the table twice).
 */
data class CandidateShot(
    val targetBallNumber: Int,
    val pocketId: PocketId,
    val makeProbability: Double,
    val positionChance: Double?,
    val isPlanChoice: Boolean,
    val isOnTable: Boolean,
    val score: Double? = null,
    val step: PlannedShotStep? = null,
    val targetBallId: Int = targetBallNumber,
)

/** The kind of an [AdvanceRefusal]. [isFoul] is true when what the step does is a foul (ball in hand to the opponent). */
enum class AdvanceRefusalKind(val isFoul: Boolean) {
    /** The rack is already complete. */
    RACK_COMPLETE(false),

    /** There is no planned shot at this step. */
    NO_PLANNED_SHOT(false),

    /** The cue ball stops before it reaches the ball: nothing is struck, a foul. */
    CUE_BALL_STOPS_SHORT(true),

    /** The shot misses the ball and no ball reaches a cushion after the contact: a foul. */
    MISS_NO_CUSHION(true),

    /** The cue ball goes in, whether the ball is potted or not: a foul. */
    SCRATCH(true),

    /** The ball drops in [AdvanceRefusal.pocketId], not the planned [AdvanceRefusal.plannedPocketId]. */
    WRONG_POCKET(false),

    /**
     * A ball meets a cushion faster than the table's hard-shot limit, so it may leave the table: counted as a ball off
     * the table, a foul, as [com.runout.engine.rules.MissKind.BALL_OFF_TABLE] and the run-out odds count it.
     */
    OVER_HARD_SHOT_LIMIT(true),

    /** The shot misses the ball, and a ball reaches a cushion: a legal miss. */
    MISS_LEGAL(false),

    /** 8-ball: the 8 drops with the target, which loses the game. */
    DROPS_EIGHT_BALL(false),

    /** 8-ball: [AdvanceRefusal.otherBallNumber], one of the opponent's balls (or of an undecided group), drops too. */
    DROPS_OPPONENT_BALL(false),

    /** Another ball drops, or the shot does not play as planned in some other way. */
    NOT_AS_PLANNED(false),

    /** The step has no table to continue from. */
    NO_RESULTING_TABLE(false),
}

/**
 * Why a planned step cannot be accepted to continue the plan ([RollingRunoutPlanner.advanceRefusalReason]), for the
 * app to word. [ballNumber] is the step's target ball (`null` when there is no step); [potsBall] is true when the
 * step's nominal simulation pots it in the planned pocket. [pocketId] and [plannedPocketId] are where the ball drops and
 * where the plan meant it to, for [AdvanceRefusalKind.WRONG_POCKET]; [otherBallNumber] is the opponent's ball of
 * [AdvanceRefusalKind.DROPS_OPPONENT_BALL].
 */
data class AdvanceRefusal(
    val kind: AdvanceRefusalKind,
    val ballNumber: Int? = null,
    val potsBall: Boolean = false,
    val pocketId: PocketId? = null,
    val plannedPocketId: PocketId? = null,
    val otherBallNumber: Int? = null,
) {
    /** True when what the step does is a foul, so the opponent would get ball in hand. */
    val isFoul: Boolean
        get() = kind.isFoul
}
