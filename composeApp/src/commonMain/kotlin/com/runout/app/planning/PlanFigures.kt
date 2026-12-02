package com.runout.app.planning

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.runout.engine.model.ExperienceLevel
import com.runout.engine.model.PlayerProfile
import com.runout.engine.planner.PlanEvaluator
import com.runout.engine.planner.PlanGlance
import com.runout.engine.planner.PlanSeries
import com.runout.engine.planner.PlannedShotStep
import com.runout.engine.planner.RollingPlanState
import com.runout.engine.planner.RunoutEstimate
import com.runout.engine.planner.RunoutOdds
import com.runout.engine.planner.SeriesStep
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.job
import kotlinx.coroutines.withContext

/**
 * One series of the plan on screen: each shot's figures for one profile ([steps], in playing order) and the run-out
 * estimate of the same shots, which is `null` while it is still being worked out.
 */
internal data class SeriesFigures(val steps: List<SeriesStep>, val estimate: RunoutEstimate?) {
    val runoutChance: Double?
        get() = estimate?.positionAware

    /** The figures of shot number [stepNumber], or `null`. */
    fun forStep(stepNumber: Int): SeriesStep? = steps.firstOrNull { it.stepNumber == stepNumber }

    /** The averages and the run-out chance, as the card shows them. */
    fun summary(): PlanGlance.Series = PlanGlance.Series.of(
        makes = steps.map { it.makeProbability },
        positions = steps.map { it.positionChance },
        runoutChance = runoutChance,
    )

    companion object {
        fun of(series: PlanSeries): SeriesFigures = SeriesFigures(series.steps, series.estimate)

        /** The plan's own steps as a series: for the profile they were planned with. */
        fun ofPlan(steps: List<PlannedShotStep>, estimate: RunoutEstimate?): SeriesFigures =
            SeriesFigures(steps.map(::seriesStepOf), estimate)
    }
}

private fun seriesStepOf(step: PlannedShotStep): SeriesStep = SeriesStep(
    stepNumber = step.stepNumber,
    targetBallNumber = step.targetBall.number,
    makeProbability = step.uncertainty.makeProbability,
    positionChance = step.positionChance,
    scratchProbability = step.uncertainty.scratchProbability,
    landingSpreadRadiusMeters = step.uncertainty.landingSpreadRadiusMeters,
    nominalNextMake = step.nominalNextMake,
    expectedNextMake = step.expectedNextMake,
)

/**
 * What the plan-at-a-glance card and the plan breakdown show for the plan on screen: the [steps] of its window (the shot
 * on the table and every shot planned after it) and, as far as they are worked out, the [level] series (the plan played
 * with the player's setup profile), the player's own [you] series (only once their stats are unlocked), and the run-out
 * chance of every skill level ([levelChances]). A part that is `null` is still being worked out; the card never waits on
 * a later part for an earlier one.
 *
 * @property experience The skill level the player chose at setup; its chance is the level series' own.
 */
internal data class PlanFigures(
    val steps: List<PlannedShotStep>,
    val level: SeriesFigures?,
    val you: SeriesFigures?,
    val levelChances: Map<ExperienceLevel, Double>?,
    val experience: ExperienceLevel,
) {
    /** The card's sums: `null` until the level series is known. */
    val glance: PlanGlance? by lazy(LazyThreadSafetyMode.NONE) {
        level?.let {
            PlanGlance.of(
                makes = it.steps.map { step -> step.makeProbability },
                positions = it.steps.map { step -> step.positionChance },
                levelRunoutChance = it.runoutChance,
                coversWholeRack = it.estimate?.coversWholeRack,
                you = you?.summary(),
                levelChances = levelChances,
            )
        }
    }
}

/** What a [PlanFigures] is worked out for: the window of a plan, the estimate already known for it and the two profiles. */
internal class PlanFiguresRequest(
    val plan: RollingPlanState,
    val estimate: RunoutEstimate?,
    val levelProfile: PlayerProfile,
    val youProfile: PlayerProfile?,
) {
    val steps: List<PlannedShotStep> = plan.window?.steps.orEmpty()
    val plannedWith: PlayerProfile = plan.profile
}

/**
 * Plays the plan on screen again with other players' errors ([PlanEvaluator]) and sums the result up for the card. Every
 * function blocks: call them from a background dispatcher, each with a [shouldStop] that says when the plan on screen has
 * moved on. A stopped function returns `null`, never a part-way result.
 */
internal object PlanFiguresCalculator {
    /**
     * What is known at once, without playing anything again: the plan's own figures stand for the level series (and the
     * you series) of the profile the plan was planned with.
     */
    fun initial(request: PlanFiguresRequest): PlanFigures = PlanFigures(
        steps = request.steps,
        level = ownFiguresFor(request, request.levelProfile),
        you = request.youProfile?.let { ownFiguresFor(request, it) },
        levelChances = null,
        experience = request.levelProfile.experienceLevel,
    )

    private fun ownFiguresFor(request: PlanFiguresRequest, profile: PlayerProfile): SeriesFigures? =
        if (request.plannedWith == profile) SeriesFigures.ofPlan(request.steps, request.estimate) else null

    /** The level series: the plan played with the setup profile; instant when the plan was planned with it. */
    fun levelSeries(request: PlanFiguresRequest, shouldStop: () -> Boolean): PlanSeries? = evaluate(request, request.levelProfile, shouldStop)

    /** The player's own series, or `null` while the stats are locked ([PlanFiguresRequest.youProfile]) or when stopped. */
    fun youSeries(request: PlanFiguresRequest, shouldStop: () -> Boolean): PlanSeries? =
        request.youProfile?.let { evaluate(request, it, shouldStop) }

    /**
     * The run-out chance of each skill level for the same shots. [levelSeries] stands in for the player's own level, so
     * the card and the breakdown agree.
     */
    fun levelChances(
        request: PlanFiguresRequest,
        levelSeries: PlanSeries,
        shouldStop: () -> Boolean,
    ): Map<ExperienceLevel, Double>? {
        val window = request.plan
        return RunoutOdds.estimateByLevel(
            steps = request.steps,
            startLayout = window.focusLayout,
            rules = window.focusRules,
            shouldStop = shouldStop,
            ownSeries = levelSeries,
            plannedWith = request.plannedWith,
            planEstimate = request.estimate,
        )
    }

    private fun evaluate(request: PlanFiguresRequest, profile: PlayerProfile, shouldStop: () -> Boolean): PlanSeries? {
        if (request.steps.isEmpty()) return null
        val window = request.plan
        return PlanEvaluator.evaluate(
            steps = request.steps,
            startLayout = window.focusLayout,
            rules = window.focusRules,
            profile = profile,
            shouldStop = shouldStop,
            plannedWith = request.plannedWith,
            planEstimate = request.estimate,
        )
    }
}

/**
 * The figures worked out for a few plans, so stepping back to a plan the player has already seen (or a plan that comes back
 * after a re-plan that changed nothing) shows its figures at once, and a part that is already known is never worked out
 * again when only another part changes (the player's own series arriving). A plan is told apart by its window itself
 * (`===`), the profile it was planned with and the level profile; the player's own series is kept with the profile it was
 * played with.
 */
internal class PlanFiguresCache(private val capacity: Int = 6) {
    private class Entry(
        val window: Any,
        val plannedWith: PlayerProfile,
        val levelProfile: PlayerProfile,
        val youProfile: PlayerProfile?,
        val figures: PlanFigures,
    )

    private val entries = ArrayList<Entry>()

    /** What is known for [request]: the cached parts and, for the rest, the plan's own figures where they stand in. */
    fun resume(request: PlanFiguresRequest): PlanFigures {
        val initial = PlanFiguresCalculator.initial(request)
        val window = request.plan.window ?: return initial
        val index = entries.indexOfFirst { it.window === window && it.plannedWith == request.plannedWith && it.levelProfile == request.levelProfile }
        if (index < 0) return initial
        val hit = entries.removeAt(index)
        entries += hit
        val you = if (hit.youProfile == request.youProfile) hit.figures.you ?: initial.you else initial.you
        return hit.figures.copy(level = hit.figures.level ?: initial.level, you = you)
    }

    /** Keeps [figures], what is known of [request] so far. */
    fun put(request: PlanFiguresRequest, figures: PlanFigures) {
        val window = request.plan.window ?: return
        entries.removeAll { it.window === window && it.plannedWith == request.plannedWith && it.levelProfile == request.levelProfile }
        entries += Entry(window, request.plannedWith, request.levelProfile, request.youProfile, figures)
        while (entries.size > capacity) entries.removeAt(0)
    }
}

/** Compares a window by identity (a plan's steps carry whole tables; comparing them value by value is no key). */
private class FiguresKey(val request: PlanFiguresRequest?) {
    override fun equals(other: Any?): Boolean {
        if (other !is FiguresKey) return false
        val a = request
        val b = other.request
        if (a == null || b == null) return a == null && b == null
        return a.plan.window === b.plan.window && a.plannedWith == b.plannedWith && a.estimate == b.estimate &&
            a.levelProfile == b.levelProfile && a.youProfile == b.youProfile
    }

    override fun hashCode(): Int = request?.let { 31 * it.levelProfile.hashCode() + (it.estimate?.hashCode() ?: 0) } ?: 0
}

/**
 * The figures of the plan on screen. What is known at once (the plan's own figures) is there in the same frame; the rest
 * is worked out on [dispatcher], one part at a time (the level series, the level chances, the player's own series), each
 * shown when it lands, and abandoned as soon as the plan on screen changes. A finished set is kept in a small cache per plan
 * and profile.
 *
 * @param plan The plan on screen, or `null` when there is none to sum up (no figures then).
 * @param estimate The run-out estimate the session worked out for [plan]'s window, or `null` while it is not ready.
 * @param levelProfile The player's setup profile: the level series.
 * @param youProfile The player's own profile (the setup profile with their fitted aim) once their stats are unlocked and
 * the fit is ready, else `null`.
 * @param wantsYou Whether the stats are unlocked, so the you series is expected.
 */
@Composable
internal fun rememberPlanFigures(
    plan: RollingPlanState?,
    estimate: RunoutEstimate?,
    levelProfile: PlayerProfile,
    youProfile: PlayerProfile?,
    wantsYou: Boolean,
    dispatcher: CoroutineDispatcher = Dispatchers.Default,
): PlanFigures? {
    val cache = remember { PlanFiguresCache() }
    val request = if (plan?.window?.steps?.isNotEmpty() == true) {
        PlanFiguresRequest(plan, estimate, levelProfile, youProfile)
    } else {
        null
    }
    val key = FiguresKey(request)
    var figures by remember(key) { mutableStateOf(request?.let(cache::resume)) }
    LaunchedEffect(key) {
        // Nothing is played again until the plan's own run-out estimate is in: the level series and the chances reuse it.
        if (request == null || request.estimate == null) return@LaunchedEffect
        var current = figures ?: return@LaunchedEffect
        var level = current.level?.takeIf { it.estimate != null }
        if (level == null) {
            val series = withContext(dispatcher) {
                val job = coroutineContext.job
                PlanFiguresCalculator.levelSeries(request) { !job.isActive }
            } ?: return@LaunchedEffect
            level = SeriesFigures.of(series)
            current = current.copy(level = level)
            figures = current
            cache.put(request, current)
        }
        val levelEstimate = level.estimate ?: return@LaunchedEffect
        if (current.levelChances == null) {
            val own = PlanSeries(request.levelProfile, level.steps, levelEstimate)
            val chances = withContext(dispatcher) {
                val job = coroutineContext.job
                PlanFiguresCalculator.levelChances(request, own) { !job.isActive }
            } ?: return@LaunchedEffect
            current = current.copy(levelChances = chances)
            figures = current
            cache.put(request, current)
        }
        if (wantsYou && request.youProfile != null && current.you?.estimate == null) {
            val series = withContext(dispatcher) {
                val job = coroutineContext.job
                PlanFiguresCalculator.youSeries(request) { !job.isActive }
            } ?: return@LaunchedEffect
            current = current.copy(you = SeriesFigures.of(series))
            figures = current
            cache.put(request, current)
        }
    }
    return figures
}
