package com.runout.engine.planner

import com.runout.engine.math.Vec2
import com.runout.engine.model.Ball
import com.runout.engine.model.EightBallGroup
import com.runout.engine.model.ExperienceLevel
import com.runout.engine.model.GameRulesState
import com.runout.engine.model.GameType
import com.runout.engine.model.PlayerProfile
import com.runout.engine.model.ShaftType
import com.runout.engine.model.TableLayout
import com.runout.engine.physics.GhostBallAiming
import com.runout.engine.physics.SpinPhysics
import com.runout.engine.physics.TipOffset
import kotlin.math.max
import kotlin.math.round
import kotlin.math.sqrt
import kotlin.random.Random

/**
 * The run-out chance of a plan, first order: [nominal] is the product of the steps' make probabilities along the
 * planned table states, [positionAware] is `m1 * E_1 * ... * E_(n-1)` ([RunoutOdds.estimate]).
 *
 * [perStep] holds the `n` factors in that order (`m1`, then each `E_i`); [shotsCovered] is `n`. When the plan's last
 * shot does not end the rack ([coversWholeRack] false) the numbers cover that many shots only, not the whole rack.
 *
 * [foulShareOfMisses] is the share of the run's misses that are fouls, which hand the opponent ball in hand where a
 * legal miss leaves the table as it lies: each step's miss chance (the chance of reaching it times `1 - ` its factor in
 * [perStep]) weighted by its [ShotUncertaintyResult.foulOnMissProbability]. A step none of whose simulations misses has
 * no foul share and is left out; `null` when no step has one. A miss ends the run either way, so it does not change
 * [positionAware].
 */
data class RunoutEstimate(
    val nominal: Double,
    val positionAware: Double,
    val perStep: List<Double>,
    val coversWholeRack: Boolean,
    val shotsCovered: Int = perStep.size,
    val foulShareOfMisses: Double? = null,
)

/**
 * How the shots of a simulated run are chosen, each time from the table the last shot really left.
 *
 * - [RANK_SHOTS]: the best-ranked pot of [OneShotPlanner.rankShots] (its score includes a term for the leave); about
 *   1 to 3 ms a shot.
 * - [ONE_SHOT_LOOKAHEAD]: the first step of [MultiShotPlanner.planRunout] with a one-shot horizon, which also weighs the
 *   leave by the best pot after it; 25 to 70 ms a shot.
 */
enum class RePlanPolicy { RANK_SHOTS, ONE_SHOT_LOOKAHEAD }

/**
 * Result of playing a rack [trialsRun] times ([RunoutOdds.simulate]): [successes] of them cleared it, so [rate] is
 * `successes / trialsRun` and [standardError] `sqrt(p (1 - p) / N)`. [failureShotHistogram] counts the trials that ended
 * at each shot (index `k` is shot `k + 1`: a miss, a foul, or a table with no pot to play); [foulEndings] is how many of
 * the failed trials ended with a foul ([ExecutedOutcome.missKind]), which gives the opponent ball in hand; [stopped] is
 * true when the run was stopped before every trial was played. Results of disjoint trial ranges add ([plus]) to the
 * result of the whole range.
 */
data class SimulatedRunout(
    val successes: Int,
    val trialsRun: Int,
    val failureShotHistogram: List<Int>,
    val stopped: Boolean,
    val foulEndings: Int = 0,
) {
    val rate: Double
        get() = if (trialsRun == 0) 0.0 else successes.toDouble() / trialsRun

    val standardError: Double
        get() = if (trialsRun == 0) 0.0 else sqrt(rate * (1.0 - rate) / trialsRun)

    operator fun plus(other: SimulatedRunout): SimulatedRunout {
        val size = max(failureShotHistogram.size, other.failureShotHistogram.size)
        return SimulatedRunout(
            successes = successes + other.successes,
            trialsRun = trialsRun + other.trialsRun,
            failureShotHistogram = List(size) { failureShotHistogram.getOrElse(it) { 0 } + other.failureShotHistogram.getOrElse(it) { 0 } },
            stopped = stopped || other.stopped,
            foulEndings = foulEndings + other.foulEndings,
        )
    }

    /** The share of the failed trials that ended with a foul, `null` when no trial failed. */
    val foulShareOfFailures: Double?
        get() {
            val failures = trialsRun - successes
            return if (failures <= 0) null else foulEndings.toDouble() / failures
        }
}

/**
 * How well a fallback safety works ([RunoutOdds.safetySuccess]): [legalRate] is the share of sampled executions that were
 * a legal hit, [successRate] the share that were also left with no direct pot worth taking for the incoming player
 * (so `successRate <= legalRate`), out of [samplesRun] samples; [stopped] is true when the run was stopped early.
 */
data class SafetySuccess(
    val successRate: Double,
    val legalRate: Double,
    val samplesRun: Int,
    val stopped: Boolean = false,
)

/**
 * Run-out chances, shown live or computed on demand.
 *
 * **Position-aware estimate** ([estimate]). The plan's nominal chance is the product of its steps' make probabilities,
 * which assumes every shot leaves the cue ball exactly where the plan put it. The estimate follows the position error
 * one shot ahead: `P = m1 * E_1 * ... * E_(n-1)`, `m1` the first shot's make probability and `E_i` the make
 * probability of the best pot from where shot `i` may leave the cue ball, averaged over that shot's 9-point landing
 * cloud with the weights [ExecutionErrorModel.SIGMA_WEIGHTS]: at each cloud point the cue ball is put there, the other
 * balls are where the plan has them after shot `i`, and the make probability is the largest [ShotRecommendation.makeProbability]
 * of [OneShotPlanner.rankShots] for the legal balls under the rules after shot `i`. A cloud point where the cue ball
 * scratches, or from which no legal pot exists, counts 0. The position error is not compounded: each `E_i` starts from
 * the planned table, not from the table the error of the shot before would have left. A shot after the last one of
 * the window is not looked at, and the last shot's scratch chance is not in the estimate (it is the product of makes,
 * as in the spec of the number). Every miss ends the run, but a foul miss also hands the opponent ball in hand; the
 * estimate reports the share of its misses that are fouls ([RunoutEstimate.foulShareOfMisses]). Cost: up to nine
 * [OneShotPlanner.rankShots] calls (1 to 3 ms each) for each shot but the last, so tens of milliseconds a shot; the search is stoppable and an interrupted estimate is `null`, never partial.
 *
 * **Simulated rate** ([simulate]). The rack is played `N` times from the given table: each shot is chosen by a
 * [RePlanPolicy], its executed stroke is drawn by [StrokeSampler], the whole table is simulated, and the trial goes on only
 * when the shot was a legal pot and no foul (a scratch, a first contact the rules do not allow, a wrong ball in
 * 8-ball, a ball off the table under the table's hard-shot limit, no ball reaching a cushion after a miss). The trials
 * that end with a foul are counted ([SimulatedRunout.foulEndings]). Opponent, safeties, ball in hand and pushes are
 * not modelled: it is the chance of running the rack if the player plays every ball.
 */
object RunoutOdds {
    /**
     * Policy used when none is asked for. On the ten-ball racks of `PlannerBenchmarkTest` the lookahead policy's rate is
     * closer to the plan's position-aware estimate (mean absolute difference 0.08 against 0.18 for ranking alone, which
     * plays the leave poorly) and 100 racks take about 3 to 10 seconds on a laptop (one thread).
     */
    val DEFAULT_POLICY: RePlanPolicy = RePlanPolicy.ONE_SHOT_LOOKAHEAD

    /** Default number of simulated racks. */
    const val DEFAULT_TRIALS: Int = 100

    /** Default number of sampled safeties. */
    const val DEFAULT_SAFETY_SAMPLES: Int = 32

    private const val OVERLAP_TOLERANCE_METERS: Double = 1e-4

    // ---------------------------------------------------------------------------------------------
    // Position-aware estimate
    // ---------------------------------------------------------------------------------------------

    /**
     * The estimate for [plan] played from [startLayout] under [rules]; see [estimate] for [steps].
     */
    fun estimate(
        plan: RunoutPlan,
        startLayout: TableLayout,
        rules: GameRulesState,
        profile: PlayerProfile,
        shouldStop: () -> Boolean = { false },
    ): RunoutEstimate? = estimate(plan.steps, startLayout, rules, profile, shouldStop)

    /**
     * The estimate for the rolling plan's window, from its focus: the window's steps, the table at the focus and the
     * rules there. `null` when there is no window.
     */
    fun estimateWindow(state: RollingPlanState, shouldStop: () -> Boolean = { false }): RunoutEstimate? {
        val window = state.window ?: return null
        return estimate(window.steps, state.focusLayout, state.focusRules, state.profile, shouldStop)
    }

    /**
     * The estimate for [steps] (the shots of a plan or window, in order) played from [startLayout] under [rules], or
     * `null` when [steps] is empty or [shouldStop] returned true before it was done (poll once per cloud point; nothing
     * partial is returned, so nothing interrupted can be remembered). [RunoutEstimate.coversWholeRack] is true when the
     * last step ends the rack (the game ball dropped, or no legal ball is left).
     */
    fun estimate(
        steps: List<PlannedShotStep>,
        startLayout: TableLayout,
        rules: GameRulesState,
        profile: PlayerProfile,
        shouldStop: () -> Boolean = { false },
    ): RunoutEstimate? {
        if (steps.isEmpty()) return null
        var nominal = 1.0
        for (step in steps) nominal *= step.uncertainty.makeProbability.coerceIn(0.0, 1.0)
        val perStep = ArrayList<Double>(steps.size)
        perStep += steps.first().uncertainty.makeProbability.coerceIn(0.0, 1.0)

        var before = startLayout
        var rulesBefore = rules
        var lastAfter = startLayout
        var lastRules = rules
        for ((index, step) in steps.withIndex()) {
            val after = layoutAfter(step, before)
            val rulesAfter = MultiShotPlanner.rulesAfterPotting(rulesBefore, step.targetBall)
            if (index < steps.lastIndex) {
                perStep += expectedNextMake(step, after, rulesAfter, profile, shouldStop) ?: return null
            }
            before = after
            rulesBefore = rulesAfter
            lastAfter = after
            lastRules = rulesAfter
        }
        var positionAware = 1.0
        for (factor in perStep) positionAware *= factor
        val whole = RollingRunoutPlanner.isRackCompleteAfter(steps.last(), lastAfter, lastRules, rules.gameType)
        return RunoutEstimate(
            nominal = nominal.coerceIn(0.0, 1.0),
            positionAware = positionAware.coerceIn(0.0, 1.0),
            perStep = perStep,
            coversWholeRack = whole,
            foulShareOfMisses = foulShareOfMisses(steps, perStep),
        )
    }

    // ---------------------------------------------------------------------------------------------
    // Run-out chance by skill level
    // ---------------------------------------------------------------------------------------------

    /**
     * The level chance at or above which a level is taken to run a plan out: more often than not. The lowest level that
     * reaches it is the plan's likely level ([likelyLevel]).
     */
    const val LIKELY_LEVEL_THRESHOLD: Double = 0.50

    /**
     * The starting profile of [level]: the setup questionnaire's answers for that level with a standard shaft and the
     * middle ratings for speed control and spin.
     */
    fun levelProfile(level: ExperienceLevel): PlayerProfile =
        PlayerProfile.fromQuestionnaire(level, ShaftType.STANDARD, speedControlRating = 3, spinRating = 3)

    /**
     * The run-out chance of [steps] (a plan or window from [startLayout] under [rules]) for each [ExperienceLevel]: the
     * position-aware estimate of the same shots, with the same strokes, played by the level's starting profile
     * ([levelProfile], through [PlanEvaluator.evaluate]). `null` when [steps] is empty or [shouldStop] fired before
     * every level was done; nothing partial is returned.
     *
     * [ownSeries], the player's own level series (the plan played with the player's setup profile), stands in for its
     * level ([PlayerProfile.experienceLevel]): that level's chance is its run-out chance, so the level chances and the
     * level series always agree, and that level is not played again. [plannedWith] and [planEstimate] are passed on to
     * [PlanEvaluator.evaluate], so a level whose starting profile planned the steps is not played again either.
     *
     * **Ordering.** A better level never gets a lower chance on the same shots. Each level's own estimate nearly always
     * keeps that order by itself (a smaller error gives a larger make probability and a tighter landing cloud), but the
     * estimate is first order (nine landing points a shot), and the player's own profile may differ from its level's
     * starting one in shaft and ratings, so near-equal chances can come out a hair the wrong way round. The chances are
     * therefore made monotone outward from the level that is kept as it is ([ownSeries]' level, else the middle level):
     * a level below it gets at most the chance of the level above it, a level above it at least the chance of the level
     * below it. [rawEstimateByLevel] gives the estimates before that.
     */
    fun estimateByLevel(
        steps: List<PlannedShotStep>,
        startLayout: TableLayout,
        rules: GameRulesState,
        shouldStop: () -> Boolean = { false },
        ownSeries: PlanSeries? = null,
        plannedWith: PlayerProfile? = null,
        planEstimate: RunoutEstimate? = null,
    ): Map<ExperienceLevel, Double>? {
        val raw = rawEstimateByLevel(steps, startLayout, rules, shouldStop, ownSeries, plannedWith, planEstimate) ?: return null
        return monotoneByLevel(raw, ownSeries?.profile?.experienceLevel ?: ExperienceLevel.INTERMEDIATE)
    }

    /**
     * Each level's run-out chance of [steps] as [estimateByLevel] works it out, before it is made monotone; `null` when
     * stopped or [steps] is empty.
     */
    fun rawEstimateByLevel(
        steps: List<PlannedShotStep>,
        startLayout: TableLayout,
        rules: GameRulesState,
        shouldStop: () -> Boolean = { false },
        ownSeries: PlanSeries? = null,
        plannedWith: PlayerProfile? = null,
        planEstimate: RunoutEstimate? = null,
    ): Map<ExperienceLevel, Double>? {
        if (steps.isEmpty()) return null
        val chances = LinkedHashMap<ExperienceLevel, Double>()
        for (level in ExperienceLevel.entries) {
            if (shouldStop()) return null
            val own = ownSeries?.takeIf { it.profile.experienceLevel == level }
            chances[level] = own?.runoutChance
                ?: PlanEvaluator.evaluate(
                    steps, startLayout, rules, levelProfile(level), shouldStop, plannedWith, planEstimate,
                )?.runoutChance
                ?: return null
        }
        return chances
    }

    /**
     * [chances] (one per level) made monotone in the level, outward from [anchor], which keeps its own chance: going
     * down from it each level is capped at the chance of the level above, going up each is raised to the chance of the
     * level below. Chances already in order are returned as they are.
     */
    fun monotoneByLevel(chances: Map<ExperienceLevel, Double>, anchor: ExperienceLevel): Map<ExperienceLevel, Double> {
        val levels = ExperienceLevel.entries
        val values = DoubleArray(levels.size) { chances[levels[it]] ?: 0.0 }
        for (i in anchor.ordinal - 1 downTo 0) values[i] = minOf(values[i], values[i + 1])
        for (i in anchor.ordinal + 1 until levels.size) values[i] = maxOf(values[i], values[i - 1])
        return levels.withIndex().associate { (i, level) -> level to values[i] }
    }

    /**
     * The lowest level whose chance in [chances] is at least [LIKELY_LEVEL_THRESHOLD]: the level that runs the shots out
     * more often than not. `null` when no level does.
     */
    fun likelyLevel(chances: Map<ExperienceLevel, Double>): ExperienceLevel? =
        ExperienceLevel.entries.firstOrNull { (chances[it] ?: 0.0) >= LIKELY_LEVEL_THRESHOLD }

    /** [RunoutEstimate.foulShareOfMisses] of [steps], whose make factors are [perStep]. */
    private fun foulShareOfMisses(steps: List<PlannedShotStep>, perStep: List<Double>): Double? {
        var reached = 1.0
        var missed = 0.0
        var fouled = 0.0
        for ((index, step) in steps.withIndex()) {
            val make = perStep[index].coerceIn(0.0, 1.0)
            val foulShare = step.uncertainty.foulOnMissProbability
            if (foulShare != null) {
                val miss = reached * (1.0 - make)
                missed += miss
                fouled += miss * foulShare
            }
            reached *= make
        }
        return if (missed > 0.0) (fouled / missed).coerceIn(0.0, 1.0) else null
    }

    /** The table [step] leaves: its own, else the simulation's, else [before] without the target ball. */
    private fun layoutAfter(step: PlannedShotStep, before: TableLayout): TableLayout =
        step.resultingLayout
            ?: step.uncertainty.postShotSimulation?.resultingLayout
            ?: TableLayout(before.table, before.balls.filter { it.number != step.targetBall.number })

    /**
     * `E_i` for [step]: the best make probability of the next shot, averaged over the landing cloud of [step]. `null`
     * when [shouldStop] fired.
     */
    private fun expectedNextMake(
        step: PlannedShotStep,
        after: TableLayout,
        rulesAfter: GameRulesState,
        profile: PlayerProfile,
        shouldStop: () -> Boolean,
    ): Double? {
        val uncertainty = step.uncertainty
        val weights = ExecutionErrorModel.SIGMA_WEIGHTS
        val cloud = uncertainty.landingCloud
        if (cloud.isEmpty()) {
            return bestNextMake(after, uncertainty.nominalLandingPosition, rulesAfter, profile, shouldStop)
        }
        val cue = after.cueBall() ?: return 0.0
        val others = after.balls.filter { !it.isCueBall }
        val memo = HashMap<Pair<Long, Long>, Double>()
        var nominalValue: Double? = null
        var total = 0.0
        for ((k, point) in cloud.withIndex()) {
            val weight = weights.getOrElse(k) { 0.0 }
            if (uncertainty.landingCloudScratched.getOrElse(k) { false }) continue
            val key = quantised(point.x) to quantised(point.y)
            val cached = memo[key]
            val value = if (cached != null) {
                cached
            } else {
                val overlaps = others.any { it.position.distanceTo(point) < cue.radiusMeters + it.radiusMeters - OVERLAP_TOLERANCE_METERS }
                val computed = if (overlaps) {
                    // A cue ball cannot stop inside a ball; the perturbed shot's other balls moved differently from the
                    // planned ones, so use the planned landing.
                    nominalValue ?: bestNextMake(after, cloud[0], rulesAfter, profile, shouldStop) ?: return null
                } else {
                    bestNextMake(after, point, rulesAfter, profile, shouldStop) ?: return null
                }
                memo[key] = computed
                computed
            }
            if (k == 0) nominalValue = value
            total += weight * value
        }
        return total.coerceIn(0.0, 1.0)
    }

    private fun quantised(meters: Double): Long = round(meters * 1e6).toLong()

    /** The best make probability among the legal pots with the cue ball at [cuePosition], or `null` when stopped. */
    private fun bestNextMake(
        after: TableLayout,
        cuePosition: Vec2,
        rulesAfter: GameRulesState,
        profile: PlayerProfile,
        shouldStop: () -> Boolean,
    ): Double? {
        if (shouldStop()) return null
        val moved = TableLayout(after.table, after.balls.map { if (it.isCueBall) it.copy(position = cuePosition) else it })
        return OneShotPlanner.rankShots(moved, rulesAfter, playerProfile = profile).maxOfOrNull { it.makeProbability } ?: 0.0
    }

    // ---------------------------------------------------------------------------------------------
    // Simulated run-out rate
    // ---------------------------------------------------------------------------------------------

    /**
     * Plays the rack of [layout] [trials] times (trial `t` from `Random(seed + t)`, so the result is the same whenever
     * and wherever it is computed) and reports how many cleared it. See [simulateRange] to split the trials between
     * threads.
     */
    fun simulate(
        layout: TableLayout,
        rules: GameRulesState,
        profile: PlayerProfile,
        trials: Int = DEFAULT_TRIALS,
        seed: Long,
        policy: RePlanPolicy = DEFAULT_POLICY,
        shouldStop: () -> Boolean = { false },
        onProgress: (done: Int) -> Unit = {},
    ): SimulatedRunout = simulateRange(layout, rules, profile, 0, trials, seed, policy, shouldStop, onProgress)

    /**
     * Trials [fromTrial] until [toTrial] of [simulate]: results of consecutive ranges add up (`+`) to the result of the
     * whole. Trials are independent, so ranges may run on several threads. [shouldStop] is polled before every shot
     * (and by the multi-shot search inside it); a trial it interrupts is dropped, not counted, and the result is marked
     * [SimulatedRunout.stopped]. [onProgress] gets the number of trials of this range finished so far, after each.
     */
    fun simulateRange(
        layout: TableLayout,
        rules: GameRulesState,
        profile: PlayerProfile,
        fromTrial: Int,
        toTrial: Int,
        seed: Long,
        policy: RePlanPolicy = DEFAULT_POLICY,
        shouldStop: () -> Boolean = { false },
        onProgress: (done: Int) -> Unit = {},
    ): SimulatedRunout {
        val shots = layout.objectBalls().size.coerceAtLeast(1)
        val failures = IntArray(shots)
        var successes = 0
        var fouls = 0
        var played = 0
        var stopped = false
        // Every trial starts from the same table, so its first shot is planned once.
        var firstShot: PlannedStroke? = null
        for (trial in fromTrial until toTrial) {
            if (shouldStop()) {
                stopped = true
                break
            }
            val cached = firstShot
            val result = playTrial(layout, rules, profile, policy, Random(seed + trial), shouldStop, cached) { planned ->
                if (cached == null) firstShot = planned
            }
            if (result == null) {
                stopped = true
                break
            }
            played++
            if (result.cleared) successes++ else failures[(result.endedAtShot - 1).coerceIn(0, shots - 1)]++
            if (result.fouled) fouls++
            onProgress(played)
        }
        return SimulatedRunout(successes, played, failures.toList(), stopped, fouls)
    }

    private class PlannedStroke(val stroke: Stroke?, val interrupted: Boolean)

    private class TrialResult(val cleared: Boolean, val endedAtShot: Int, val fouled: Boolean = false)

    /** One rack, or `null` when [shouldStop] interrupted it. */
    private fun playTrial(
        layout: TableLayout,
        rules: GameRulesState,
        profile: PlayerProfile,
        policy: RePlanPolicy,
        random: Random,
        shouldStop: () -> Boolean,
        firstShot: PlannedStroke?,
        onFirstPlanned: (PlannedStroke) -> Unit,
    ): TrialResult? {
        var current = layout
        var currentRules = rules
        var shot = 0
        while (true) {
            if (shouldStop()) return null
            shot++
            if (current.cueBall() == null || currentRules.legalTargetBalls(current).isEmpty()) return TrialResult(false, shot)
            val planned = if (shot == 1 && firstShot != null) {
                firstShot
            } else {
                plan(policy, current, currentRules, profile, shouldStop).also {
                    if (shot == 1 && !it.interrupted) onFirstPlanned(it)
                }
            }
            if (planned.interrupted) return null
            val stroke = planned.stroke ?: return TrialResult(false, shot)
            val executed = StrokeSampler.sample(stroke, profile, current.table, random)
            val outcome = StrokeSampler.simulateExecuted(current, currentRules, executed)
            val verdict = judge(currentRules, current, outcome)
            if (!verdict.continues) return TrialResult(false, shot, fouled = outcome.missKind.isFoul)
            if (verdict.rackComplete) return TrialResult(true, shot)
            current = outcome.resultingLayout
            currentRules = verdict.rules
        }
    }

    /** The stroke [policy] plays from [layout], or none when the table has no pot. */
    private fun plan(
        policy: RePlanPolicy,
        layout: TableLayout,
        rules: GameRulesState,
        profile: PlayerProfile,
        shouldStop: () -> Boolean,
    ): PlannedStroke = when (policy) {
        RePlanPolicy.RANK_SHOTS -> {
            val best = OneShotPlanner.rankShots(layout, rules, playerProfile = profile).firstOrNull()
            val tip = best?.let {
                SpinPhysics.tipForImpactState(it.recommendedSpin, it.recommendedCueSpeedMps, it.aim.cueToGhostDistanceMeters, layout.table)
            }
            PlannedStroke(best?.let { Stroke(it.targetBall, it.aim, it.recommendedCueSpeedMps, tip ?: TipOffset()) }, false)
        }

        RePlanPolicy.ONE_SHOT_LOOKAHEAD -> {
            val found = MultiShotPlanner.planRunoutWithStatus(layout, rules, profile, horizonShots = 1, shouldStop = shouldStop)
            val step = found.plans.firstOrNull()?.steps?.firstOrNull()
            if (found.stopped) {
                PlannedStroke(null, true)
            } else {
                PlannedStroke(step?.let { Stroke(it.targetBall, it.compensatedAim.geometricAim, it.cueSpeedMps, it.recommendedTip) }, false)
            }
        }
    }

    /** What the rules make of an executed shot: whether the run goes on, whether the rack is cleared, and what follows. */
    internal class ShotVerdict(val continues: Boolean, val rackComplete: Boolean, val rules: GameRulesState)

    /**
     * Judges [outcome] of a shot played on [before] under [rules]. The run goes on only after a legal first contact with
     * no scratch and no ball off the table, and at least one legal pot. In rotation games (9-ball, 10-ball) any ball may
     * drop, and the game ball ends the rack. In 8-ball a ball of the other group dropping is a loss of the run, as is the
     * 8 before the group is cleared; on an open table the group is that of the ball struck if it dropped, else of the
     * lowest ball that did; the 8 dropping when it is the only legal target ends the rack.
     */
    internal fun judge(rules: GameRulesState, before: TableLayout, outcome: ExecutedOutcome): ShotVerdict {
        val stop = ShotVerdict(continues = false, rackComplete = false, rules = rules)
        if (outcome.firstContactBall == null || !outcome.legalFirstContact || outcome.cueBallScratched || outcome.ballLeavesTable) {
            return stop
        }
        val dropped = outcome.potted.map { it.ballNumber }
        if (dropped.isEmpty()) return stop
        if (rules.gameType != GameType.EIGHT_BALL) {
            val ends = rules.gameType.requiredEndBallNumber in dropped
            return ShotVerdict(continues = true, rackComplete = ends, rules = rules)
        }
        val legalNumbers = rules.legalTargetBalls(before).map { it.number }.toSet()
        if (8 in dropped) {
            return if (legalNumbers == setOf(8)) ShotVerdict(true, true, rules) else stop
        }
        val balls = dropped.mapNotNull { number -> before.ballByNumber(number) }
        val chosen: Ball = when (rules.eightBallGroup) {
            EightBallGroup.SOLIDS -> balls.firstOrNull { it.isSolid }
            EightBallGroup.STRIPES -> balls.firstOrNull { it.isStripe }
            EightBallGroup.OPEN -> balls.firstOrNull { it.number == outcome.firstContactBall }
                ?: balls.minByOrNull { it.number }
            else -> null
        } ?: return stop
        if (balls.any { it.isSolid != chosen.isSolid || it.isStripe != chosen.isStripe }) return stop
        return ShotVerdict(continues = true, rackComplete = false, rules = MultiShotPlanner.rulesAfterPotting(rules, chosen))
    }

    // ---------------------------------------------------------------------------------------------
    // Safety success
    // ---------------------------------------------------------------------------------------------

    /**
     * How well [advice], a [FallbackKind.SAFETY] for the table [layout], works.
     *
     * Over [samples] executions of the advised stroke (seeded: sample `s` uses `Random(seed + s)`, drawn by
     * [StrokeSampler]) the share where the hit is legal (a legal ball first, no scratch, no ball off the table, then a
     * ball dropped or some ball reaching a cushion) is [SafetySuccess.legalRate]. [SafetySuccess.successRate] is the share
     * that is also left with no direct pot worth taking: the incoming player, modelled at the same [profile], has a best
     * pot ([OneShotPlanner.rankShots] on the table the sample leaves, with the legal targets of his group) whose make
     * probability is below [FallbackShotAdvisor.DIRECT_POT_FLOOR]. The incoming player's targets are the other group in
     * 8-ball once the shooter has one, and as for the shooter otherwise. Cost: one table simulation and one ranking
     * (about 5 to 10 ms together) a sample. Polls [shouldStop] per sample.
     */
    fun safetySuccess(
        advice: FallbackAdvice,
        layout: TableLayout,
        rules: GameRulesState,
        profile: PlayerProfile,
        samples: Int = DEFAULT_SAFETY_SAMPLES,
        seed: Long,
        shouldStop: () -> Boolean = { false },
    ): SafetySuccess {
        require(advice.kind == FallbackKind.SAFETY) { "Safety success is defined for safeties, not ${advice.kind}." }
        val stroke = safetyStroke(advice, layout, profile) ?: return SafetySuccess(0.0, 0.0, 0)
        val incoming = incomingRules(rules)
        var legal = 0
        var succeeded = 0
        var run = 0
        var stopped = false
        for (s in 0 until samples) {
            if (shouldStop()) {
                stopped = true
                break
            }
            val executed = StrokeSampler.sample(stroke, profile, layout.table, Random(seed + s))
            val outcome = StrokeSampler.simulateExecuted(layout, rules, executed)
            run++
            if (outcome.missKind.isFoul) continue
            legal++
            val bestPot = OneShotPlanner.rankShots(outcome.resultingLayout, incoming, playerProfile = profile)
                .maxOfOrNull { it.makeProbability } ?: 0.0
            if (bestPot < FallbackShotAdvisor.DIRECT_POT_FLOOR) succeeded++
        }
        if (run == 0) return SafetySuccess(0.0, 0.0, 0, stopped)
        return SafetySuccess(succeeded.toDouble() / run, legal.toDouble() / run, run, stopped)
    }

    /** The rules the incoming player plays under: the other group in 8-ball once the shooter has one. */
    private fun incomingRules(rules: GameRulesState): GameRulesState = when {
        rules.gameType != GameType.EIGHT_BALL -> rules
        rules.eightBallGroup == EightBallGroup.SOLIDS -> rules.copy(eightBallGroup = EightBallGroup.STRIPES)
        rules.eightBallGroup == EightBallGroup.STRIPES -> rules.copy(eightBallGroup = EightBallGroup.SOLIDS)
        else -> rules
    }

    /**
     * The stroke [advice] describes: its target, the cue line to the ghost ball of its first line, its speed and tip.
     * `null` when the advice does not fit [layout].
     */
    private fun safetyStroke(advice: FallbackAdvice, layout: TableLayout, profile: PlayerProfile): Stroke? {
        val cue = layout.cueBall() ?: return null
        val target = advice.targetBallNumbers.firstOrNull()?.let { layout.ballByNumber(it) } ?: return null
        val ghost = advice.lines.firstOrNull { it.role == FallbackLineRole.CUE_BALL }?.to ?: return null
        val direction = (target.position - ghost).normalized()
        val aim = GhostBallAiming.computeAimGeometryToPoint(
            cueBall = cue,
            objectBall = target,
            targetPoint = target.position + direction,
            otherBalls = layout.balls,
            table = layout.table,
        )
        return Stroke(target, aim, profile.speedForUnits(advice.speedUnits), advice.tip)
    }
}
