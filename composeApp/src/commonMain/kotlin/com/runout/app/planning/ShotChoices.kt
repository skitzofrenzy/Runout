package com.runout.app.planning

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import com.runout.engine.model.GameRulesState
import com.runout.engine.model.PlayerProfile
import com.runout.engine.model.PocketId
import com.runout.engine.model.TableLayout
import com.runout.engine.planner.CandidateShot
import com.runout.engine.planner.RollingPlanState
import com.runout.engine.planner.RollingRunoutPlanner
import com.runout.engine.planner.RunoutEstimate
import com.runout.engine.planner.RunoutOdds
import com.runout.engine.planner.StepOverride
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.job
import kotlinx.coroutines.withContext

/**
 * A shot the player can play at the focus: a ball and the pocket it would go into. Two balls can carry one printed number
 * (twins in 8-ball), so a shot is told apart by the ball's id, never by its number.
 */
internal data class ChoiceKey(val ballId: Int, val pocketId: PocketId)

/** How far the figures of a [ShotChoice] are worked out. */
internal enum class ChoiceFigures {
    /** Only the stroke-free make chance is known; position and the planner's score are still being worked out. */
    PENDING,

    /** The planner's stroke for the shot is known: its make chance, position chance and score. */
    WORKED,

    /** The planner has no stroke that pots this ball into this pocket as planned: the shot is not on offer. */
    UNPLAYABLE,
}

/**
 * One shot on offer at the focus, with the figures worked out so far. [runout] is the run-out chance of the plan that is
 * pinned to this shot (Pro only), `null` until it is worked out.
 */
internal data class ShotChoice(
    val shot: CandidateShot,
    val figures: ChoiceFigures = ChoiceFigures.PENDING,
    val runout: RunoutEstimate? = null,
) {
    val key: ChoiceKey get() = ChoiceKey(shot.targetBallId, shot.pocketId)
    val ballId: Int get() = shot.targetBallId
    val ballNumber: Int get() = shot.targetBallNumber
    val pocketId: PocketId get() = shot.pocketId
    val make: Double get() = shot.makeProbability

    /** The position chance: `null` while it is worked out and on the last ball of the rack (see [figures]). */
    val position: Double? get() = shot.positionChance
    val isPlanChoice: Boolean get() = shot.isPlanChoice
    val isOnTable: Boolean get() = shot.isOnTable
}

/** A [choice] with the plan it was worked out from: the plan on screen as choosing the shot would leave it. */
internal class PinnedShot(val choice: ShotChoice, val plan: RollingPlanState)

/** What the player has asked to see, which decides which shots get their figures worked out. */
internal sealed interface ChoiceDemand {
    /** How many shots are worked out for this demand, in the stroke-free make chance's order (the plan's own two always are). */
    val evaluationLimit: Int

    /** The most rows this demand shows. */
    val rowLimit: Int

    fun matches(shot: CandidateShot): Boolean

    /** Nothing is open: only the list of shots is kept, which is what lights up the pockets. */
    data object None : ChoiceDemand {
        override val evaluationLimit: Int = 0
        override val rowLimit: Int = 0
        override fun matches(shot: CandidateShot): Boolean = false
    }

    /** The pocket chooser is open on [pocketId]. */
    data class Pocket(val pocketId: PocketId) : ChoiceDemand {
        override val evaluationLimit: Int = POCKET_EVALUATION_LIMIT
        override val rowLimit: Int = POCKET_ROWS
        override fun matches(shot: CandidateShot): Boolean = shot.pocketId == pocketId
    }

    /** The breakdown's Other shots block is showing: every pocket. */
    data object All : ChoiceDemand {
        override val evaluationLimit: Int = ALL_EVALUATION_LIMIT
        override val rowLimit: Int = ALL_ROWS
        override fun matches(shot: CandidateShot): Boolean = true
    }

    companion object {
        /** A pocket's chooser shows at most this many rows. */
        const val POCKET_ROWS: Int = 4

        /** The planner works out this many shots of a pocket to pick the chooser's rows from. */
        const val POCKET_EVALUATION_LIMIT: Int = 8

        /** The breakdown's Other shots block shows at most this many shots. */
        const val ALL_ROWS: Int = 6

        /** The planner works out this many shots to pick the breakdown's from. */
        const val ALL_EVALUATION_LIMIT: Int = 12
    }
}

/** The rows to show for one [ChoiceDemand]; [workingOut] is true while some of the shots are still being worked out. */
internal class ChoiceRows(val rows: List<ShotChoice>, val workingOut: Boolean)

/**
 * Every shot on offer at the focus, in the order of their stroke-free make chance, each with what has been worked out for
 * it. Built from the plan's list of candidates and the figures that have landed ([ShotChoiceCache]).
 */
internal class ShotChoices(val all: List<ShotChoice>) {
    /** The pockets that at least one makable legal ball can be potted into, in pocket order. */
    val pockets: List<PocketId> = PocketId.entries.filter { pocket -> all.any { it.pocketId == pocket } }

    /** The shots into [pocket], in the order of the stroke-free make chance. */
    fun into(pocket: PocketId): List<ShotChoice> = all.filter { it.pocketId == pocket }

    /**
     * The shots to list for [demand], at most [limit] of them. Until every shot of the demand is worked out they stay in
     * the order of the stroke-free make chance (so the list does not reshuffle row by row); then they are sorted by the
     * planner's score, best first, and the shots the planner cannot play as planned are left out.
     */
    fun rows(demand: ChoiceDemand, limit: Int): ChoiceRows {
        val wanted = wantedFor(demand)
        val workingOut = wanted.any { it.figures == ChoiceFigures.PENDING }
        val live = wanted.filter { it.figures != ChoiceFigures.UNPLAYABLE }
        val ordered = if (workingOut) live else live.sortedWith(SCORE_ORDER)
        return ChoiceRows(ordered.take(limit), workingOut)
    }

    /** The shots the planner works out for [demand]: the best by the stroke-free make chance, and always the plan's two. */
    internal fun wantedFor(demand: ChoiceDemand): List<ShotChoice> {
        val matching = all.filter { demand.matches(it.shot) }
        val top = matching.take(demand.evaluationLimit).toSet()
        return matching.filter { it in top || it.isOnTable || it.isPlanChoice }
    }

    companion object {
        val Empty: ShotChoices = ShotChoices(emptyList())

        private val SCORE_ORDER: Comparator<ShotChoice> =
            compareByDescending<ShotChoice> { it.shot.score ?: 0.0 }
                .thenBy { it.ballNumber }
                .thenBy { it.ballId }
                .thenBy { it.pocketId.ordinal }
    }
}

/**
 * The shots the planner can work out for a plan on screen, one call at a time. Every function blocks: call them from a
 * background dispatcher, each with a [shouldStop] that says when the plan on screen has moved on.
 */
internal object ShotChoiceCalculator {
    /** The makable legal pots at the focus (into [pocketId], or any pocket), at once and with no search. */
    fun quick(plan: RollingPlanState, pocketId: PocketId? = null): List<CandidateShot> =
        RollingRunoutPlanner.quickCandidateShots(plan, pocketId)

    /**
     * [shot] with the figures of the stroke choosing it would play: [WORKED][ChoiceFigures.WORKED] when the plan pinned to it
     * ([pinnedPlan]) has a first step that pots this ball into this pocket as planned with a make chance above 0,
     * [UNPLAYABLE][ChoiceFigures.UNPLAYABLE] otherwise. `null` when [shouldStop] fired.
     */
    fun evaluate(plan: RollingPlanState, shot: CandidateShot, shouldStop: () -> Boolean): ShotChoice? =
        evaluatePinned(plan, shot, shouldStop)?.choice

    /**
     * [evaluate], with the plan pinned to [shot] that its figures were read from (so a run-out chance for it need not plan
     * it again). The shot's make chance, position chance and step are those of the pinned plan's first step, exactly what
     * the step shows once the shot is chosen; its score is that of the pinned plan's window, which is how the shots are
     * ranked. The shot on the table is read from the plan on screen. A shot the pin plays as set but not as planned (the
     * ball is not potted in that pocket, or a foul is made) is not on offer, unless it is the shot on the table.
     */
    fun evaluatePinned(plan: RollingPlanState, shot: CandidateShot, shouldStop: () -> Boolean): PinnedShot? {
        val pinned = pinnedPlan(plan, shot, shouldStop) ?: return null
        val step = pinned.focusStep
        val plays = step != null &&
            step.targetBall.id == shot.targetBallId &&
            step.pocketId == shot.pocketId &&
            (step.legalAsPlanned || shot.isOnTable) &&
            step.uncertainty.makeProbability > 0.0
        if (step == null || !plays) return PinnedShot(ShotChoice(shot, ChoiceFigures.UNPLAYABLE), pinned)
        val full = shot.copy(
            makeProbability = step.uncertainty.makeProbability,
            positionChance = step.positionChance,
            score = pinned.window?.expectedValueScore,
            step = step,
        )
        return PinnedShot(ShotChoice(full, ChoiceFigures.WORKED), pinned)
    }

    /**
     * The plan on screen as choosing [shot] leaves it: planned again from the focus with what [chooseActionFor] makes of the
     * choice (the path the plan session takes when the player chooses), so its first step is the stroke the choice will
     * play. The shot on the table is the plan itself. `null` when [shouldStop] fired.
     */
    fun pinnedPlan(plan: RollingPlanState, shot: CandidateShot, shouldStop: () -> Boolean): RollingPlanState? {
        val replanned = when (val action = chooseActionFor(plan, shot, toggleSamePocket = false, editedPocket = null)) {
            ChooseAction.None -> plan
            ChooseAction.Reset -> RollingRunoutPlanner.setOverride(plan, null, shouldStop)
            is ChooseAction.Pocket -> RollingRunoutPlanner.setOverride(plan, pocketSwitch(plan, action.pocketId), shouldStop)
            is ChooseAction.Pin -> RollingRunoutPlanner.setOverride(plan, action.override, shouldStop)
        }
        return if (shouldStop()) null else replanned
    }

    /** What a pocket choice asks the plan session for: the step's own choices (or the planner's pick) with [pocketId] and any stroke the player set. */
    private fun pocketSwitch(plan: RollingPlanState, pocketId: PocketId?): StepOverride {
        val pick = plan.defaultFocusStep ?: plan.focusStep
        val own = StepOverride(
            targetBallNumber = pick?.targetBall?.number,
            pocketId = pick?.pocketId,
            targetBallId = pick?.targetBall?.id,
        )
        return (plan.focusOverride ?: own).copy(pocketId = pocketId)
    }

    /**
     * The run-out chance of the plan that is pinned to [shot]: the plan on screen planned again with the shot as its first
     * shot ([pinnedPlan], the path a choice takes), or [pinned] when that plan is already at hand, and that window's
     * position-aware estimate (the path of the recommended line). The planner's own pick is planned with no override.
     * `null` when [shouldStop] fired or the window has no shots.
     */
    fun runout(
        plan: RollingPlanState,
        shot: CandidateShot,
        pinned: RollingPlanState? = null,
        shouldStop: () -> Boolean,
    ): RunoutEstimate? {
        val replanned = pinned ?: pinnedPlan(plan, shot, shouldStop) ?: return null
        return RunoutOdds.estimateWindow(replanned, shouldStop)
    }

    /**
     * The stroke the figures of [shot] depend on besides the table: the focused step's for the shot on the table, the
     * planner's pick's for the planner's own choice, what the player has asked of the step ([RollingPlanState.focusOverride],
     * which a pocket switch keeps) for another pocket of the focused step's ball, none for any other shot.
     */
    fun strokeTag(plan: RollingPlanState, shot: CandidateShot): StepOverride? = when {
        shot.isOnTable -> plan.focusStep?.let(StepOverride::of)
        shot.isPlanChoice -> plan.defaultFocusStep?.let(StepOverride::of)
        shot.targetBallId == plan.focusStep?.targetBall?.id -> plan.focusOverride
        else -> null
    }
}

/** What choosing a shot does to the focused step (see [chooseActionFor]). */
internal sealed interface ChooseAction {
    /** Nothing changes: the shot is the one on the table. */
    data object None : ChooseAction

    /** Back to the planner's own choice, as Reset step does. */
    data object Reset : ChooseAction

    /** The step keeps its ball and takes [pocketId] (`null`: the planner's pocket), as the pocket chips do; the stroke set stays. */
    data class Pocket(val pocketId: PocketId?) : ChooseAction

    /** Another ball or pocket is pinned: the planner plans the stroke and the rest of the window from [override]. */
    data class Pin(val override: StepOverride) : ChooseAction
}

/**
 * What choosing [choice] at the focus of [plan] does. The planner's own choice is Reset step; the shot already on the table
 * changes nothing, unless [toggleSamePocket] says the player tapped the pocket the step already goes into, which gives the
 * pocket back to the planner when that pocket is the player's own ([editedPocket]); another pocket for the ball on the table
 * is a pocket switch; anything else pins the ball and the pocket together, the ball by its id (two balls can share a number).
 */
internal fun chooseActionFor(
    plan: RollingPlanState,
    choice: CandidateShot,
    toggleSamePocket: Boolean,
    editedPocket: PocketId?,
): ChooseAction {
    val focus = plan.focusStep
    return when {
        choice.isPlanChoice && plan.showsFocusEdit -> ChooseAction.Reset
        choice.isOnTable ->
            if (toggleSamePocket) ChooseAction.Pocket(if (editedPocket == choice.pocketId) null else choice.pocketId) else ChooseAction.None
        focus != null && choice.targetBallId == focus.targetBall.id -> ChooseAction.Pocket(choice.pocketId)
        else -> ChooseAction.Pin(
            StepOverride(pocketId = choice.pocketId, targetBallNumber = choice.targetBallNumber, targetBallId = choice.targetBallId),
        )
    }
}

/** What the worked-out figures of a table depend on: the table and rules at the focus, the player, and the plan's settings. */
internal data class ChoiceTableKey(
    val layout: TableLayout,
    val rules: GameRulesState,
    val profile: PlayerProfile,
    val focusIndex: Int,
    val horizon: Int,
    val deepAnalysis: Boolean,
    val fullRack: Boolean,
) {
    companion object {
        fun of(plan: RollingPlanState): ChoiceTableKey = ChoiceTableKey(
            layout = plan.focusLayout,
            rules = plan.focusRules,
            profile = plan.profile,
            focusIndex = plan.focusIndex,
            horizon = plan.horizon,
            deepAnalysis = plan.deepAnalysis,
            fullRack = plan.fullRack,
        )
    }
}

/**
 * The figures worked out for the shots of one table, so choosing a shot, opening the chooser again or expanding the row
 * again never works a shot out twice. The figures belong to the table at the focus ([ChoiceTableKey]); another table
 * forgets them. A shot's figures also depend on the stroke the plan holds for it when it is the shot on the table or the
 * planner's own pick ([ShotChoiceCalculator.strokeTag]), and are worked out again when that stroke changes. All access
 * is from the main thread.
 */
internal class ShotChoiceCache {
    private class Worked(val choice: ShotChoice, val tag: StepOverride?)

    private var table: ChoiceTableKey? = null
    private val worked = HashMap<ChoiceKey, Worked>()
    private val runouts = HashMap<ChoiceKey, RunoutEstimate>()
    private val pinnedPlans = HashMap<ChoiceKey, RollingPlanState>()

    /** Forgets everything unless [plan] is on the table the cache holds figures for. */
    fun adopt(plan: RollingPlanState) {
        val key = ChoiceTableKey.of(plan)
        if (key == table) return
        table = key
        worked.clear()
        runouts.clear()
        pinnedPlans.clear()
    }

    /** The worked-out figures of [shot] on [plan], or `null` when there are none that still hold. */
    fun worked(plan: RollingPlanState, shot: CandidateShot): ShotChoice? = worked(plan, ChoiceTableKey.of(plan), shot)

    private fun worked(plan: RollingPlanState, key: ChoiceTableKey, shot: CandidateShot): ShotChoice? {
        if (table != key) return null
        val hit = worked[ChoiceKey(shot.targetBallId, shot.pocketId)] ?: return null
        if (hit.tag != ShotChoiceCalculator.strokeTag(plan, shot)) return null
        // The marks of the quick list are today's; the figures are the cached ones.
        val figures = hit.choice.shot.copy(isPlanChoice = shot.isPlanChoice, isOnTable = shot.isOnTable)
        return hit.choice.copy(shot = figures)
    }

    /** Keeps [choice] for [shot]; [pinned] is the plan its figures were read from, kept so its run-out chance is not planned again. */
    fun putWorked(plan: RollingPlanState, shot: CandidateShot, choice: ShotChoice, pinned: RollingPlanState? = null) {
        adopt(plan)
        val key = ChoiceKey(shot.targetBallId, shot.pocketId)
        worked[key] = Worked(choice, ShotChoiceCalculator.strokeTag(plan, shot))
        if (pinned != null) pinnedPlans[key] = pinned else pinnedPlans.remove(key)
    }

    /** The plan pinned to [shot] that its worked-out figures were read from, while those figures hold. */
    fun pinnedPlan(plan: RollingPlanState, shot: CandidateShot): RollingPlanState? {
        val key = ChoiceTableKey.of(plan)
        if (table != key) return null
        val choiceKey = ChoiceKey(shot.targetBallId, shot.pocketId)
        val hit = worked[choiceKey] ?: return null
        return if (hit.tag == ShotChoiceCalculator.strokeTag(plan, shot)) pinnedPlans[choiceKey] else null
    }

    fun runout(plan: RollingPlanState, key: ChoiceKey): RunoutEstimate? =
        if (table == ChoiceTableKey.of(plan)) runouts[key] else null

    fun putRunout(plan: RollingPlanState, key: ChoiceKey, estimate: RunoutEstimate) {
        adopt(plan)
        runouts[key] = estimate
    }

    /**
     * The shots of [quick] with what is known of each. [planRunout] is the run-out estimate of the plan on screen, which
     * stands for the shot on the table (not for the planner's own pick when the step on the table is an edit of it).
     */
    fun merge(plan: RollingPlanState, quick: List<CandidateShot>, planRunout: RunoutEstimate?): ShotChoices {
        val key = ChoiceTableKey.of(plan)
        val known = table == key
        val edited = plan.showsFocusEdit
        return ShotChoices(
            quick.map { shot ->
                val choiceKey = ChoiceKey(shot.targetBallId, shot.pocketId)
                val base = worked(plan, key, shot) ?: ShotChoice(shot)
                val runout = when {
                    shot.isOnTable && !(edited && shot.isPlanChoice) -> planRunout
                    known -> runouts[choiceKey]
                    else -> null
                }
                base.copy(runout = runout)
            },
        )
    }
}

/**
 * The shots on offer at the focus of [plan] ([ShotChoices]). The list of shots comes at once and lights up the pockets; the
 * planner's figures for the shots [demand] asks for (and, with [wantsRunout], their run-out chances) are worked out on
 * [dispatcher], one shot at a time, each shown when it lands, and abandoned as soon as the table at the focus changes. The
 * figures are kept per table ([ShotChoiceCache]).
 *
 * @param plan The plan on screen, or `null` when nothing can be chosen (no plan, or the balls are being moved).
 * @param demand What is open: nothing, a pocket's chooser or the breakdown's list.
 * @param wantsRunout Whether the run-out chance of each shot shown is wanted (Pro).
 * @param planRunout The run-out estimate of [plan]'s own window, for the shot on the table.
 */
@Composable
internal fun rememberShotChoices(
    plan: RollingPlanState?,
    demand: ChoiceDemand,
    wantsRunout: Boolean,
    planRunout: RunoutEstimate?,
    dispatcher: CoroutineDispatcher = Dispatchers.Default,
): ShotChoices {
    val cache = remember { ShotChoiceCache() }
    var quick by remember { mutableStateOf<List<CandidateShot>>(emptyList()) }
    // Counts what has landed, so what is built below follows the cache.
    var landed by remember { mutableIntStateOf(0) }
    val latestPlan by rememberUpdatedState(plan)
    val key = plan?.let(ShotChoiceKey::of)
    var quickFor by remember { mutableStateOf<ShotChoiceKey?>(null) }

    LaunchedEffect(key, demand, wantsRunout) {
        val current = latestPlan
        if (current == null || key == null) {
            quick = emptyList()
            quickFor = null
            return@LaunchedEffect
        }
        if (quickFor != key) {
            val list = withContext(dispatcher) { ShotChoiceCalculator.quick(current) }
            cache.adopt(current)
            quick = list
            quickFor = key
            landed++
        }
        val shots = cache.merge(current, quick, planRunout = null).wantedFor(demand)
        for (choice in shots) {
            if (cache.worked(current, choice.shot) != null) continue
            val worked = withContext(dispatcher) {
                val job = coroutineContext.job
                ShotChoiceCalculator.evaluatePinned(current, choice.shot) { !job.isActive }
            } ?: return@LaunchedEffect
            cache.putWorked(current, choice.shot, worked.choice, worked.plan)
            landed++
        }
        if (!wantsRunout || demand == ChoiceDemand.None) return@LaunchedEffect
        // The run-out chance is worked out for the rows that will be shown, once their order is known.
        val shown = cache.merge(current, quick, planRunout = null).rows(demand, demand.rowLimit)
        for (choice in shown.rows) {
            if (choice.isOnTable && !(current.showsFocusEdit && choice.isPlanChoice)) continue
            if (cache.runout(current, choice.key) != null) continue
            val estimate = withContext(dispatcher) {
                val job = coroutineContext.job
                ShotChoiceCalculator.runout(current, choice.shot, cache.pinnedPlan(current, choice.shot)) { !job.isActive }
            } ?: continue
            cache.putRunout(current, choice.key, estimate)
            landed++
        }
    }

    // Reading `landed` here is what brings the list up to date when a figure lands.
    val version = landed
    return remember(SameInstance(plan), SameInstance(quick), version, planRunout) {
        if (plan == null) ShotChoices.Empty else cache.merge(plan, quick, planRunout)
    }
}

/** Compares by identity: a plan carries whole tables and is no key to compare value by value. */
private class SameInstance(val value: Any?) {
    override fun equals(other: Any?): Boolean = other is SameInstance && other.value === value

    override fun hashCode(): Int = 0
}

/**
 * What the list of shots at a focus depends on: the table and rules there, the player, the plan's settings and the strokes
 * of the shot on the table and of the planner's pick. Compared by value, so a plan that grows (the rest of a full rack)
 * without moving the focus keeps what has been worked out.
 */
private data class ShotChoiceKey(
    val table: ChoiceTableKey,
    val onTable: StepOverride?,
    val onTableTarget: ChoiceKey?,
    val pick: StepOverride?,
    val pickTarget: ChoiceKey?,
) {
    companion object {
        fun of(plan: RollingPlanState): ShotChoiceKey {
            val focus = plan.focusStep
            val pick = plan.defaultFocusStep
            return ShotChoiceKey(
                table = ChoiceTableKey.of(plan),
                onTable = focus?.let(StepOverride::of),
                onTableTarget = focus?.let { ChoiceKey(it.targetBall.id, it.pocketId) },
                pick = pick?.let(StepOverride::of),
                pickTarget = pick?.let { ChoiceKey(it.targetBall.id, it.pocketId) },
            )
        }
    }
}
