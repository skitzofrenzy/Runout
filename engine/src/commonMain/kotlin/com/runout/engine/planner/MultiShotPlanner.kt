package com.runout.engine.planner

import com.runout.engine.math.Vec2
import com.runout.engine.model.Ball
import com.runout.engine.model.EightBallGroup
import com.runout.engine.model.GameRulesState
import com.runout.engine.model.GameType
import com.runout.engine.model.PlayerProfile
import com.runout.engine.model.PocketId
import com.runout.engine.model.PocketSpec
import com.runout.engine.model.TableLayout
import com.runout.engine.model.TableSpec
import com.runout.engine.physics.AimGeometry
import com.runout.engine.physics.DisplacedBallPath
import com.runout.engine.physics.GhostBallAiming
import com.runout.engine.physics.PocketEntry
import com.runout.engine.physics.PostShotTableSimulation
import com.runout.engine.physics.SpinCompensatedAim
import com.runout.engine.physics.SpinPhysics
import com.runout.engine.physics.TableCollisionSimulator
import com.runout.engine.physics.TipOffset
import com.runout.engine.rules.RuleSet
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Plain-language difficulty bucket paired with a shot's make or position probability.
 */
enum class ShotDifficultyTier(val label: String) {
    EASY("Easy"),
    MEDIUM("Medium"),
    HARD("Hard"),
    ;

    companion object {
        fun fromProbability(probability: Double): ShotDifficultyTier = when {
            probability >= 0.65 -> EASY
            probability >= 0.35 -> MEDIUM
            else -> HARD
        }
    }
}

/**
 * One planned shot inside a [RunoutPlan]: the target and pocket, the spin-compensated aim, the recommended speed
 * (player scale `1..10` and SI m/s), the recommended tip contact point, the execution-error evaluation,
 * the position probability (`null` on the final winning ball and on a shot that does not pot), and the score used
 * for ranking.
 *
 * [positionSuccessProbability] is the probability that the cue ball does not scratch and that the next shot, played
 * from where this shot leaves the cue ball (averaged over the landing cloud), is made.
 *
 * [positionHoldProbability] is the share of the next shot's chance that survives this shot's execution error: the best
 * next-shot make probability ([HeatZoneGenerator.shotQuality] over the legal next balls and pockets) averaged over the
 * non-scratching points of the landing cloud, divided by its value at the nominal landing, at most 1. It is 1 on a shot
 * that ends the rack or has no next shot. [RunoutPlan.cumulativeRunoutProbability] multiplies it in for every step but
 * the last.
 *
 * [positionChance] is the cue-ball control of the shot: the weighted share ([ExecutionErrorModel.SIGMA_WEIGHTS]) of the
 * landing cloud where the cue ball does not scratch and the best next pot (the same next-shot make probability as
 * [positionHoldProbability], over the legal next balls and pockets) keeps at least [MultiShotPlanner.POSITION_KEEP_SHARE]
 * of its make probability from the nominal landing. It does not depend on how hard that next pot is: an easy and a hard
 * next ball held equally well give the same value. When the nominal landing leaves no next pot at all it is `0` (there is
 * no position to hold). It is worked out in the same pass as [positionHoldProbability] and is `null` exactly when
 * [positionSuccessProbability] is: on the shot that ends the rack and on a shot that does not pot as planned.
 *
 * The next-shot figures behind it, `null` on the same shots: [nextBallNumber] is the ball of the best next pot from the
 * nominal landing, [nominalNextMake] its make probability there, and [expectedNextMake] the best next make probability
 * averaged over the non-scratching points of the landing cloud (the numerator of [positionHoldProbability]).
 *
 * The pot's window at the planned speed, `null` when the planned stroke does not bring the object ball to the pocket's
 * mouth ([ExecutionErrorModel.potWindowFigures]): [aimMarginLowRad] and [aimMarginHighRad] are the signed cue-line angles
 * either side of the aim line at which the ball stops dropping (`null` both when the aim line itself is outside every
 * pocketing interval), [pocketWindowRad] the angular width of the pocket's entry window seen from the object ball at
 * its arrival speed, [windowShadowShare] the share of that window other balls' shadows cover and
 * [shadowingBallNumbers] the balls that cast them. They are worked out for the steps of the plans returned, not for every
 * stroke searched.
 *
 * [legalAsPlanned] is true when the nominal simulation pots the target in the intended pocket, drops no other ball,
 * does not scratch and has no ball meet a cushion faster than the table's hard-shot limit
 * ([TableSpec.hardShotLimitMps]). The planner only returns such steps unless the caller asked for a first shot that need not be
 * ([MultiShotPlanner.planRunout]'s `allowHighScratchFirstShot`).
 *
 * What a miss of the step would be under the rules (a legal miss or a foul, and the share of fouls among the simulated
 * misses) is in [uncertainty]: [ShotUncertaintyResult.foulOnMissProbability] and [ShotUncertaintyResult.nominalMissKind].
 * [stepScore] counts a foul miss as worse than a legal one ([MultiShotPlanner.foulMissFactor]).
 */
data class PlannedShotStep(
    val stepNumber: Int,
    val targetBall: Ball,
    val pocketId: PocketId,
    val pocketCenter: Vec2,
    val compensatedAim: SpinCompensatedAim,
    val recommendedSpeedScale: Int,
    val cueSpeedMps: Double,
    val recommendedTip: TipOffset,
    val uncertainty: ShotUncertaintyResult,
    val breakoutOpportunity: BreakoutOpportunity? = null,
    val stepScore: Double,
    val resultingLayout: TableLayout? = null,
    val disturbedBalls: List<DisplacedBallPath> = emptyList(),
    val positionSuccessProbability: Double? = null,
    val recommendedSpeedUnits: Double = recommendedSpeedScale.toDouble(),
    val positionHoldProbability: Double = 1.0,
    val legalAsPlanned: Boolean = true,
    val positionChance: Double? = null,
    val nextBallNumber: Int? = null,
    val nominalNextMake: Double? = null,
    val expectedNextMake: Double? = null,
    val aimMarginLowRad: Double? = null,
    val aimMarginHighRad: Double? = null,
    val pocketWindowRad: Double? = null,
    val windowShadowShare: Double? = null,
    val shadowingBallNumbers: List<Int> = emptyList(),
) {
    val makeDifficulty: ShotDifficultyTier
        get() = ShotDifficultyTier.fromProbability(uncertainty.makeProbability)

    val positionDifficulty: ShotDifficultyTier?
        get() = positionSuccessProbability?.let { ShotDifficultyTier.fromProbability(it) }
}

/**
 * A multi-shot position-play plan: the ordered shots, the probability of executing all of them, the ranking
 * score, the heat zone for the balls after the first shot, the problem balls on the initial layout and
 * plain-English explanations of the advice.
 *
 * [cumulativeRunoutProbability] is the probability of playing every step as planned, for steps `1..n` with make
 * probability `m_i`, scratch probability `s_i` and position hold `h_i` ([PlannedShotStep.positionHoldProbability]):
 *
 * > P = m_1 (1 - s_1) x h_1 x m_2 (1 - s_2) x h_2 x ... x m_n (1 - s_n)
 *
 * that is P(make 1 without a scratch) x P(position held for shot 2 | made) x P(make 2 | nominal position) x ... The
 * hold of the last step is left out: it is about a shot after the plan. Each `m_i` is evaluated from the nominal
 * landing of the shot before; `h_i` is the share of the next shot's chance kept over the landing cloud, so it is not a
 * second make probability. Without the hold terms this is the product of makes, which it never exceeds.
 *
 * [searchStopped] is true when the search was asked to stop ([MultiShotPlanner.planRunout]'s `shouldStop`) before it
 * finished: the plan is complete as far as it goes and its steps chain from the table, but it is the best of what had
 * been searched, and [nextBallHeatZone] is not built.
 */
data class RunoutPlan(
    val steps: List<PlannedShotStep>,
    val cumulativeRunoutProbability: Double,
    val expectedValueScore: Double,
    val nextBallHeatZone: HeatZoneMap?,
    val problemBalls: List<ProblemBallReport>,
    val explanationReasons: List<String>,
    val searchStopped: Boolean = false,
)

/**
 * What [MultiShotPlanner.planRunoutWithStatus] found: the ranked [plans] and whether the search was [stopped] before it
 * finished (then the plans are the best complete ones found so far, possibly none).
 */
data class RunoutSearchResult(
    val plans: List<RunoutPlan>,
    val stopped: Boolean,
)

/**
 * Self-play comparison of the beam-search planner with a greedy one-shot baseline over a set of racks.
 */
data class SelfPlayBenchmarkResult(
    val rackCount: Int,
    val beamPlannerRunoutRate: Double,
    val greedyBaselineRunoutRate: Double,
    val relativeImprovementFraction: Double,
)

/**
 * Expectimax beam-search run-out planner.
 *
 * Every ply enumerates legal target balls, unobstructed pockets, and a coarse grid of speeds and cue-tip offsets; the
 * best strokes of each target-pocket pair are then refined in half speed steps, one quarter step toward the better
 * side of the best of those and one vertical tip step, while the plan improves. Each candidate is simulated with the
 * spin-compensated aim and the execution-error model and moves the cue ball to its simulated resting place. A plan is scored as
 *
 * > value = product of P(make and no scratch) x product of hold x product of control x product of foul miss x leave
 *
 * The first two products, without the last step's hold, are the plan's reported probability
 * ([RunoutPlan.cumulativeRunoutProbability]); the ranking value adds the last step's hold, control, foul miss and the
 * leave.
 *
 * - **P(make)** comes from [ExecutionErrorModel.makeProbability]: a real probability for this player.
 * - **control** ([controlFactor]) is how hard the stroke is to play as asked, each cause counted once: cue-ball
 *   routes of two or more cushions, tip offsets toward the miscue limit, and very hard or very soft speeds. Side
 *   spin, cut and distance are not in it; they are in P(make).
 * - **hold** is the share of the next shot's make probability the player keeps over the landing cloud (speed and aim
 *   error) compared with the nominal landing.
 * - **foul miss** ([foulMissFactor]) counts what a miss hands the opponent: any miss ends the run, but a foul miss also
 *   gives the opponent ball in hand, so a shot whose misses are fouls is worth less than an equal one whose misses are
 *   legal.
 * - **leave** is the value of the last landing. Inside the horizon it is the next shot's best make probability; at the
 *   end of the horizon it is a one-shot look ahead ([leafValue]): the best next pot times the leave it gives on the
 *   ball after (rotation games: the next ball in order; 8-ball: the best remaining ball). In 8-ball the leave also
 *   carries a rack term for problem balls still tied up on the table the shot leaves ([rackFactor]).
 *
 * Only the best `beamWidth` states survive each ply. Shots that do not pot, or whose nominal cue ball scratches, are
 * only searched when the caller allows them for the first shot, and then always rank below plans that pot.
 *
 * **Pruning that cannot change the result.** A child's value is at most its parent's value without the leave times the
 * make probability of its shot (every other factor is at most 1). Target-pocket pairs are expanded in order of an upper
 * bound on their make probability ([ExecutionErrorModel.makeProbabilityUpperBound], at the cue-line spread of the slowest
 * stroke the pair may be tried with); once `beamWidth` legal children
 * of the ply are known, a pair whose bound cannot reach the weakest of them is skipped, and so is a stroke whose own
 * make probability (computed before its nine simulations) cannot. Such a child could never survive the ply. A stroke
 * whose nominal simulation is not legal, or whose landing cloud reaches the scratch limit, stops before the rest of its
 * simulations.
 *
 * Next-shot, look-ahead and position-hold values use [HeatZoneGenerator.shotQuality], the stroke-free make
 * probability at the player's aim error at the reference stroke speed, because no stroke has been chosen for those
 * shots yet; the shots of the plan use
 * [ExecutionErrorModel.makeProbability].
 */
object MultiShotPlanner {
    private const val MAX_CUT_ANGLE_RAD: Double = HeatZoneGenerator.MAX_HEAT_CUT_ANGLE_RAD
    private const val MAX_SCRATCH_PROBABILITY: Double = 0.45
    private const val LEAVE_FLOOR: Double = 0.05
    private const val MAX_RETURNED_PLANS: Int = 5
    private const val SELF_PLAY_MAX_SHOTS: Int = 4
    private const val SELF_PLAY_HORIZON: Int = 3
    private const val GREEDY_SPEED_SCALE: Int = 8
    private const val LANDING_CLEARANCE_FACTOR: Double = 2.0
    private const val DISTINCT_LANDING_METERS: Double = 0.25

    /** Other cue-ball routes kept per target-pocket pair, besides the best, on the first ply and on later plies before the last. */
    private const val PLY1_ALTERNATIVE_ROUTES: Int = 2
    private const val DEEP_PLY_ALTERNATIVE_ROUTES: Int = 1
    private const val VALUE_EPSILON: Double = 1e-12

    /** Plans within this fraction of each other count as equally good when choosing a stroke. */
    private const val NEAR_TIE_FRACTION: Double = 0.002

    /** Lag speed: among equally good strokes the one closest to it is preferred. */
    private const val COMFORTABLE_SPEED_UNITS: Double = 5.0

    /** Cells of the lazily filled next-shot and leaf caches (about 5 cm on a 9 ft table). */
    private const val CACHE_COLS: Int = 48
    private const val CACHE_ROWS: Int = 24

    /**
     * Coarse speed grids on the shared rolling-distance scale (`0..10`), denser across the position-play band
     * (`1..6`) and capped at each player's [PlayerProfile.maxSuggestedSpeedUnits] (the controlled-speed ceiling).
     */
    private val PLY1_SPEED_UNITS: List<Double> = listOf(2.0, 3.0, 4.0, 5.0, 6.0, 7.5, 8.5, 9.5)
    private val DEEP_PLY_SPEED_UNITS: List<Double> = listOf(3.5, 5.5, 7.0, 8.5)

    /** First-ply tips: the graded planner set. Deeper plies use its centre-line tips and its two mild follow-side tips. */
    private val PLY1_TIPS: List<TipOffset> = TipOffset.gradedPlannerCandidates()
    private val DEEP_PLY_TIPS: List<TipOffset> = PLY1_TIPS.filter {
        it.sideRatio == 0.0 || (abs(it.sideRatio) == 0.16 && it.verticalRatio == 0.20)
    }

    /** Speed refinement walks in half units first, then takes one quarter step toward the better side of where it ended. */
    private const val REFINE_SPEED_STEP: Double = 0.5
    private const val REFINE_FINE_SPEED_STEP: Double = PlayerProfile.SPEED_UNIT_STEP
    private const val REFINE_TIP_STEP: Double = 0.09
    private const val REFINE_MAX_SPEED_STEPS: Int = 6
    private const val REFINE_MIN_SPEED: Double = 0.5
    private const val REFINE_MAX_SPEED: Double = 9.5

    /** Strokes tried from a leaf for the leave on the ball after the next one: centre, follow and draw, lag and firm. */
    private val LEAF_SPEED_UNITS: List<Double> = listOf(5.0, 7.5)
    private val LEAF_TIPS: List<TipOffset> = listOf(
        TipOffset(sideRatio = 0.0, verticalRatio = 0.0),
        TipOffset(sideRatio = 0.0, verticalRatio = 0.30),
        TipOffset(sideRatio = 0.0, verticalRatio = -0.30),
    )
    private const val LEAF_SHOTS_EXPANDED: Int = 2
    private const val LEAF_MAX_CUSHIONS: Int = 2

    // Control factor.
    private const val TWO_CUSHION_FACTOR: Double = 0.90
    private const val THREE_CUSHION_FACTOR: Double = 0.80
    private const val EXTRA_CUSHION_STEP: Double = 0.05
    private const val MIN_CUSHION_FACTOR: Double = 0.60
    private const val COMFORTABLE_TIP_RATIO: Double = 0.25
    private const val TIP_AT_LIMIT_PENALTY: Double = 0.20
    private const val POWER_SPEED_UNITS: Double = 8.0
    private const val POWER_PENALTY_PER_UNIT: Double = 0.05
    private const val SOFT_SPEED_UNITS: Double = 1.5
    private const val SOFT_PENALTY_PER_UNIT: Double = 0.04

    // Eight-ball rack term.
    private const val UNRESOLVED_PROBLEM_FACTOR: Double = 0.85

    /**
     * The share of a step's value a foul miss costs beyond a legal miss, per unit of miss chance ([foulMissFactor]).
     *
     * A miss ends the run whether it is legal or a foul, so the run-out chance itself is the same. What differs is the
     * table the opponent gets: after a legal miss, the balls where the miss left them (a missed pot often leaves a shot,
     * but not always a good one, and the cue ball where it stopped); after a foul, ball in hand anywhere on the table
     * ([com.runout.engine.rules.FoulRules.ballInHandArea]), from which the opponent picks the easiest shot and position on
     * every ball. The value is how much of the step that extra is taken to be worth: a quarter. It is a modelling value,
     * not a measurement (nothing measured gives the gain from ball in hand over an average missed pot for a player of a
     * given standard). It is sized against the control factor: a shot all of whose misses are fouls, made half the time,
     * loses an eighth of its value, a little more than a two-cushion route ([TWO_CUSHION_FACTOR]), and a 90 % pot loses
     * 2.5 %, so the term separates shots of equal make and only outweighs a few points of make probability.
     */
    const val FOUL_MISS_PENALTY: Double = 0.25

    /**
     * The share of the next pot's make probability from the planned landing that a point of the landing cloud must keep
     * to count as position held ([PlannedShotStep.positionChance]). A cue ball that stops where the next pot is still
     * within a fifth of what the plan leaves has the position the plan meant; one that leaves it a good deal harder
     * does not.
     */
    const val POSITION_KEEP_SHARE: Double = 0.80

    /**
     * The factor that lowers a step's value for its foul misses: `1 - f (1 - m) p`, with `m` the step's
     * [makeProbability], `f` its [foulOnMissProbability] (the share of its misses that are fouls; `0` when none of the
     * step's simulations misses, since then nothing says what a miss would do) and `p` [FOUL_MISS_PENALTY]. The value is
     * a product of per-step factors, so the step's value is lowered by `f (1 - m) p` of itself. Between two steps of
     * equal make probability the one with fewer foul misses has the larger factor; a step with only legal misses keeps
     * its value.
     */
    fun foulMissFactor(makeProbability: Double, foulOnMissProbability: Double?): Double {
        val foulShare = (foulOnMissProbability ?: 0.0).coerceIn(0.0, 1.0)
        val miss = 1.0 - makeProbability.coerceIn(0.0, 1.0)
        return 1.0 - foulShare * miss * FOUL_MISS_PENALTY
    }

    /**
     * Up to five ranked plans from [layout], each opening with a different target and pocket; see
     * [planRunoutWithStatus] for the parameters.
     */
    fun planRunout(
        layout: TableLayout,
        rulesState: GameRulesState = GameRulesState(),
        playerProfile: PlayerProfile = PlayerProfile(),
        horizonShots: Int = 3,
        deepAnalysis: Boolean = false,
        customFirstShotTip: TipOffset? = null,
        customFirstShotSpeedScale: Int? = null,
        customFirstShotTargetBallNumber: Int? = null,
        customFirstShotPocketId: PocketId? = null,
        allowHighScratchFirstShot: Boolean = false,
        customFirstShotSpeedUnits: Double? = null,
        firstStepNumber: Int = 1,
        ruleSet: RuleSet = RuleSet.WPA,
        customFirstShotTargetBallId: Int? = null,
        shouldStop: () -> Boolean = { false },
    ): List<RunoutPlan> = planRunoutWithStatus(
        layout = layout,
        rulesState = rulesState,
        playerProfile = playerProfile,
        horizonShots = horizonShots,
        deepAnalysis = deepAnalysis,
        customFirstShotTip = customFirstShotTip,
        customFirstShotSpeedScale = customFirstShotSpeedScale,
        customFirstShotTargetBallNumber = customFirstShotTargetBallNumber,
        customFirstShotTargetBallId = customFirstShotTargetBallId,
        customFirstShotPocketId = customFirstShotPocketId,
        allowHighScratchFirstShot = allowHighScratchFirstShot,
        customFirstShotSpeedUnits = customFirstShotSpeedUnits,
        firstStepNumber = firstStepNumber,
        ruleSet = ruleSet,
        shouldStop = shouldStop,
    ).plans

    /**
     * Searches [horizonShots] shots ahead (`1..5`), or with [deepAnalysis] as many shots as there are object balls,
     * at most six, with a wider beam. The `customFirstShot*` arguments pin the first shot's tip, speed (player units;
     * [customFirstShotSpeedScale] is the older whole-number form, kept for source compatibility, and
     * [customFirstShotSpeedUnits] wins when both are given), target or pocket. The target is pinned by
     * [customFirstShotTargetBallId] ([com.runout.engine.model.Ball.id], one ball even where a number is on the table
     * twice) or, when that is `null`, by [customFirstShotTargetBallNumber]. [allowHighScratchFirstShot] also searches
     * a first shot that does not pot as planned or scratches (it then ranks below every plan that does).
     * [firstStepNumber] numbers the steps from a later shot. [ruleSet] is the rule set a miss is judged under (a legal
     * miss or a foul, [ShotUncertaintyResult.foulOnMissProbability]).
     *
     * [shouldStop] is polled while the search runs: once per ply, per node, per target-pocket pair and per stroke (a
     * stroke costs up to nine table simulations). When it returns true the search returns at once with the best complete
     * plans found so far (possibly none), marked [RunoutPlan.searchStopped], and [RunoutSearchResult.stopped] set. The
     * plans of the ply that was interrupted are included, although not every state of that ply was expanded. When it
     * never returns true the result is the same as without it. The planner keeps no clock: a time budget is the
     * caller's to implement in [shouldStop].
     */
    fun planRunoutWithStatus(
        layout: TableLayout,
        rulesState: GameRulesState = GameRulesState(),
        playerProfile: PlayerProfile = PlayerProfile(),
        horizonShots: Int = 3,
        deepAnalysis: Boolean = false,
        customFirstShotTip: TipOffset? = null,
        customFirstShotSpeedScale: Int? = null,
        customFirstShotTargetBallNumber: Int? = null,
        customFirstShotPocketId: PocketId? = null,
        allowHighScratchFirstShot: Boolean = false,
        customFirstShotSpeedUnits: Double? = null,
        firstStepNumber: Int = 1,
        ruleSet: RuleSet = RuleSet.WPA,
        customFirstShotTargetBallId: Int? = null,
        shouldStop: () -> Boolean = { false },
    ): RunoutSearchResult {
        if (layout.cueBall() == null) return RunoutSearchResult(emptyList(), stopped = false)
        val objectBallCount = layout.balls.count { it.number != 0 }
        if (objectBallCount == 0) return RunoutSearchResult(emptyList(), stopped = false)

        val maxDepth = if (deepAnalysis) objectBallCount.coerceIn(1, 6) else horizonShots.coerceIn(1, 5)
        val beamWidth = if (deepAnalysis) 9 else 6

        val resolvedCustomSpeedUnits = when {
            customFirstShotSpeedUnits != null -> PlayerProfile.snapSpeedUnits(customFirstShotSpeedUnits)
            customFirstShotSpeedScale != null -> customFirstShotSpeedScale.coerceIn(
                PlayerProfile.MIN_SPEED_SCALE,
                PlayerProfile.MAX_SPEED_SCALE,
            ).toDouble()
            else -> null
        }

        val initialProblemBalls = ProblemBallAnalyzer.analyzeProblemBalls(layout, rulesState)
        val context = SearchContext(
            windows = PocketEntry.Cache.shared(layout.table),
            profile = playerProfile,
            customTip = customFirstShotTip,
            customSpeedUnits = resolvedCustomSpeedUnits,
            customTargetBallId = customFirstShotTargetBallId,
            customTargetBallNumber = customFirstShotTargetBallNumber.takeIf { customFirstShotTargetBallId == null },
            customPocketId = customFirstShotPocketId,
            allowHighScratchFirstShot = allowHighScratchFirstShot,
            firstStepNumber = firstStepNumber,
            ruleSet = ruleSet,
            shouldStop = shouldStop,
        )

        val root = SearchNode(
            layout = layout,
            rules = rulesState,
            steps = emptyList(),
            cumulativeProbability = 1.0,
            bonusFactor = 1.0,
            leaveFactor = 1.0,
            terminal = false,
        )

        val finished = mutableListOf<SearchNode>()
        var beam = listOf(root)

        for (ply in 1..maxDepth) {
            if (context.stopRequested()) break
            val children = mutableListOf<SearchNode>()
            val bound = PlyBound(beamWidth)
            for (node in beam) {
                if (context.stopRequested()) break
                var expansion = expand(node, ply, ply == maxDepth, context, bound)
                if (expansion.children.isEmpty() && expansion.pruned && !context.stopped) {
                    // Whether this state is a dead end depends on the shots that were skipped: look at them after all.
                    expansion = expand(node, ply, ply == maxDepth, context, PlyBound(0))
                }
                if (expansion.children.isEmpty()) {
                    if (node.steps.isNotEmpty() && !context.stopped) {
                        finished += node.copy(leaveFactor = LEAVE_FLOOR, notes = emptyList())
                    }
                } else {
                    children += expansion.children
                }
            }
            if (context.stopped) {
                // Keep the complete plans this ply had found, one shot longer than the beam they grew from.
                finished += children.sortedWith(NODE_ORDER).take(beamWidth)
                break
            }
            if (children.isEmpty()) {
                beam = emptyList()
                break
            }
            val survivors = children.sortedWith(NODE_ORDER).take(beamWidth)
            finished += survivors.filter { it.terminal }
            beam = survivors.filter { !it.terminal }
        }
        finished += beam.filter { it.steps.isNotEmpty() }
        val stopped = context.stopped

        val ranked = finished
            .filter { it.steps.isNotEmpty() }
            .sortedWith(NODE_ORDER)
        val seenFirstShots = HashSet<Pair<Int, PocketId>>()
        val selected = mutableListOf<SearchNode>()
        for (node in ranked) {
            val first = node.steps.first()
            if (seenFirstShots.add(first.targetBall.id to first.pocketId)) {
                selected += node
                if (selected.size >= MAX_RETURNED_PLANS) break
            }
        }

        val plans = selected.map { node ->
            buildPlan(
                node = node,
                initialLayout = layout,
                initialRules = rulesState,
                playerProfile = playerProfile,
                problemBalls = initialProblemBalls,
                stopped = stopped,
                windows = context.windows,
            )
        }
        return RunoutSearchResult(plans, stopped)
    }

    /**
     * Returns all pockets on [layout] into which [targetBall] currently has an unobstructed playable cut.
     */
    fun playablePocketsForTarget(layout: TableLayout, targetBall: Ball): List<PocketId> {
        val cue = layout.cueBall() ?: return emptyList()
        return layout.table.pockets
            .filter { pocket -> playableAim(layout, cue, targetBall, pocket) != null }
            .map { it.id }
    }

    fun evaluateAgainstGreedyBaseline(
        racks: List<Pair<TableLayout, GameRulesState>>,
        playerProfile: PlayerProfile = PlayerProfile(),
    ): SelfPlayBenchmarkResult {
        if (racks.isEmpty()) {
            return SelfPlayBenchmarkResult(
                rackCount = 0,
                beamPlannerRunoutRate = 0.0,
                greedyBaselineRunoutRate = 0.0,
                relativeImprovementFraction = 0.0,
            )
        }
        var beamTotal = 0.0
        var greedyTotal = 0.0
        for ((rackLayout, rackRules) in racks) {
            beamTotal += simulateBeamPolicy(rackLayout, rackRules, playerProfile)
            greedyTotal += simulateGreedyPolicy(rackLayout, rackRules, playerProfile)
        }
        val beamRate = beamTotal / racks.size
        val greedyRate = greedyTotal / racks.size
        return SelfPlayBenchmarkResult(
            rackCount = racks.size,
            beamPlannerRunoutRate = beamRate,
            greedyBaselineRunoutRate = greedyRate,
            relativeImprovementFraction = (beamRate - greedyRate) / greedyRate.coerceAtLeast(1e-6),
        )
    }

    // ---------------------------------------------------------------------------------------------
    // Search
    // ---------------------------------------------------------------------------------------------

    /**
     * A partial plan. [cumulativeProbability] is [RunoutPlan.cumulativeRunoutProbability] of its steps (makes, scratches
     * and the holds of all steps but the last); [pendingHold] is the last step's hold, which becomes part of the
     * probability once another step follows; [bonusFactor] is the product of the steps' control and foul-miss factors
     * ([foulMissFactor]). [legal] is false once a
     * step does not pot or scratches (only possible when the caller allows such a first shot); [notes] are explanations
     * that belong to the plan ending at this node.
     */
    private data class SearchNode(
        val layout: TableLayout,
        val rules: GameRulesState,
        val steps: List<PlannedShotStep>,
        val cumulativeProbability: Double,
        val bonusFactor: Double,
        val leaveFactor: Double,
        val terminal: Boolean,
        val legal: Boolean = true,
        val notes: List<String> = emptyList(),
        val pendingHold: Double = 1.0,
    ) {
        /** The value without the leave: an upper bound on the value of any plan that extends this one. */
        val prefixValue: Double
            get() = cumulativeProbability * pendingHold * bonusFactor

        val value: Double
            get() = prefixValue * leaveFactor
    }

    /** The children of one state, and whether a pair or stroke was skipped because it could not survive the ply. */
    private class Expansion(val children: List<SearchNode>, val pruned: Boolean)

    /**
     * The `size` best values among the legal children of a ply so far; a child whose value cannot reach [threshold]
     * cannot survive the ply. A size of `0` never prunes.
     */
    private class PlyBound(private val size: Int) {
        private val best = ArrayList<Double>(size + 1)

        fun offer(node: SearchNode) {
            if (size <= 0 || !node.legal) return
            val v = node.value
            if (best.size == size && v <= best.last()) return
            val at = best.indexOfFirst { it < v }.let { if (it < 0) best.size else it }
            best.add(at, v)
            if (best.size > size) best.removeAt(best.size - 1)
        }

        /** The value a child needs to have a chance of surviving; `0` until the ply has [size] legal children. */
        val threshold: Double
            get() = if (size > 0 && best.size == size) best.last() else 0.0

        /** Whether a child whose value is at most [upperBound] can be skipped. */
        fun excludes(upperBound: Double): Boolean = upperBound * (1.0 + PRUNE_MARGIN) < threshold
    }

    /** Relative margin kept when pruning, so that rounding never removes a child that would tie for a place. */
    private const val PRUNE_MARGIN: Double = 1e-9

    private val NODE_ORDER: Comparator<SearchNode> = compareByDescending<SearchNode> { it.legal }
        .thenByDescending { it.value }
        .thenBy { it.steps.firstOrNull()?.targetBall?.number ?: 0 }
        .thenBy { it.steps.firstOrNull()?.pocketId?.ordinal ?: 0 }

    /** A leaf's value with the shot behind it, for the explanation of the plan's last step. */
    private class LeafResult(val value: Double, val note: String?)

    /** The best next pot from a cue-ball position: its make probability and its ball (`0` when there is no pot). */
    private class NextShot(val probability: Double, val ballNumber: Int) {
        companion object {
            val NONE = NextShot(0.0, 0)
        }
    }

    /** Next-shot values of one table and set of targets, by cache cell; `NaN` where not worked out yet. */
    private class NextShotGrid {
        val probability = DoubleArray(CACHE_COLS * CACHE_ROWS) { Double.NaN }
        val ball = IntArray(CACHE_COLS * CACHE_ROWS)
    }

    /**
     * What a shot's landing cloud gives for the next shot: the best next pot from the nominal landing ([nextBallNumber],
     * `0` when there is none, and [nominalNext]), the best next make probability averaged over the non-scratching points
     * ([expectedNext]), the share of the nominal value that keeps ([hold], [PlannedShotStep.positionHoldProbability]) and
     * the cue-ball control ([positionChance], [PlannedShotStep.positionChance]).
     */
    internal class PositionFigures(
        val nextBallNumber: Int,
        val nominalNext: Double,
        val expectedNext: Double,
        val hold: Double,
        val positionChance: Double,
    )

    private class SearchContext(
        /** Entry windows of the table being planned, shared by every shot of the search. */
        val windows: PocketEntry.Cache,
        val profile: PlayerProfile,
        val customTip: TipOffset?,
        val customSpeedUnits: Double?,
        val customTargetBallId: Int?,
        val customTargetBallNumber: Int?,
        val customPocketId: PocketId?,
        val allowHighScratchFirstShot: Boolean,
        val firstStepNumber: Int,
        val ruleSet: RuleSet,
        private val shouldStop: () -> Boolean,
    ) {
        /** True once [shouldStop] has returned true; it stays true. */
        var stopped: Boolean = false
            private set

        fun stopRequested(): Boolean {
            if (!stopped && shouldStop()) stopped = true
            return stopped
        }

        private val problemCache = HashMap<String, List<ProblemBallReport>>()
        private val nextShotCache = HashMap<String, NextShotGrid>()
        private val leafCache = HashMap<String, Array<LeafResult?>>()

        fun problemBalls(layout: TableLayout, rules: GameRulesState, signature: String): List<ProblemBallReport> {
            val key = signature + "|" + rules.gameType + "|" + rules.eightBallGroup
            return problemCache.getOrPut(key) { ProblemBallAnalyzer.analyzeProblemBalls(layout, rules) }
        }

        private fun cellOf(layout: TableLayout, point: Vec2): Int {
            val table = layout.table
            val col = ((point.x / table.lengthMeters) * CACHE_COLS).toInt().coerceIn(0, CACHE_COLS - 1)
            val row = ((point.y / table.widthMeters) * CACHE_ROWS).toInt().coerceIn(0, CACHE_ROWS - 1)
            return row * CACHE_COLS + col
        }

        private fun cellCentre(layout: TableLayout, cell: Int): Vec2 {
            val table = layout.table
            val col = cell % CACHE_COLS
            val row = cell / CACHE_COLS
            return Vec2((col + 0.5) * table.lengthMeters / CACHE_COLS, (row + 0.5) * table.widthMeters / CACHE_ROWS)
        }

        /**
         * Where to evaluate a cue ball resting at [point]: the centre of its cache cell when a cue ball can rest there
         * (so the value can be shared), else [point] itself (not cached).
         */
        private fun evaluationPoint(layout: TableLayout, point: Vec2, cueRadius: Double): Pair<Vec2, Int?> {
            val cell = cellOf(layout, point)
            val centre = cellCentre(layout, cell)
            return if (canRestAt(layout, centre, cueRadius)) centre to cell else point to null
        }

        /**
         * Best make probability, over [targets] and pockets, of the next shot from a cue ball resting at [point] on
         * [layout] (whose own cue ball is ignored); `0` where a cue ball cannot rest.
         */
        fun nextShotProbability(
            layout: TableLayout,
            signature: String,
            targets: List<Ball>,
            point: Vec2,
            cueRadius: Double,
        ): Double = nextShot(layout, signature, targets, point, cueRadius).probability

        /** [nextShotProbability] with the ball of that best pot (`0` when there is none). */
        fun nextShot(
            layout: TableLayout,
            signature: String,
            targets: List<Ball>,
            point: Vec2,
            cueRadius: Double,
        ): NextShot {
            if (targets.isEmpty() || !canRestAt(layout, point, cueRadius)) return NextShot.NONE
            val (at, cell) = evaluationPoint(layout, point, cueRadius)
            val key = signature + "|" + targets.joinToString(",") { it.id.toString() }
            val grid = nextShotCache.getOrPut(key) { NextShotGrid() }
            if (cell != null && !grid.probability[cell].isNaN()) return NextShot(grid.probability[cell], grid.ball[cell])
            val value = bestPot(layout, targets, at, cueRadius)
            if (cell != null) {
                grid.probability[cell] = value.probability
                grid.ball[cell] = value.ballNumber
            }
            return value
        }

        private fun bestPot(layout: TableLayout, targets: List<Ball>, at: Vec2, cueRadius: Double): NextShot {
            val cue = Ball(number = 0, position = at, radiusMeters = cueRadius)
            // Only the best pot counts: shots whose bound cannot beat the best so far are not worked out.
            class Candidate(val aim: AimGeometry, val pocket: PocketSpec, val bound: Double, val ballNumber: Int)
            val candidates = ArrayList<Candidate>()
            for (target in targets) {
                for (pocket in layout.table.pockets) {
                    val aim = playableAim(layout, cue, target, pocket, windows) ?: continue
                    candidates += Candidate(
                        aim, pocket, HeatZoneGenerator.shotQualityUpperBound(aim, pocket, profile.aimErrorStdRad), target.number,
                    )
                }
            }
            candidates.sortByDescending { it.bound }
            var best = 0.0
            var bestBall = 0
            for (candidate in candidates) {
                if (candidate.bound <= best) break
                val p = HeatZoneGenerator.shotQuality(candidate.aim, candidate.pocket, profile.aimErrorStdRad, layout.balls, windows)
                if (p > best) {
                    best = p
                    bestBall = candidate.ballNumber
                }
            }
            return NextShot(best, bestBall)
        }

        /** [leafValue], cached per table signature and cell. */
        fun leaf(layout: TableLayout, rules: GameRulesState, signature: String, point: Vec2, cueRadius: Double): LeafResult {
            if (!canRestAt(layout, point, cueRadius)) return LeafResult(0.0, null)
            val (at, cell) = evaluationPoint(layout, point, cueRadius)
            val key = signature + "|" + rules.gameType + "|" + rules.eightBallGroup
            val grid = leafCache.getOrPut(key) { arrayOfNulls(CACHE_COLS * CACHE_ROWS) }
            if (cell != null) grid[cell]?.let { return it }
            val value = leafValue(layout, rules, at, cueRadius, this)
            if (cell != null) grid[cell] = value
            return value
        }
    }

    private fun canRestAt(layout: TableLayout, point: Vec2, cueRadius: Double): Boolean =
        layout.table.playingSurface.contains(point, cueRadius) &&
            layout.balls.none { !it.isCueBall && it.position.distanceTo(point) < LANDING_CLEARANCE_FACTOR * cueRadius }

    private fun layoutSignature(layout: TableLayout): String =
        layout.balls
            .filter { !it.isCueBall }
            .sortedBy { it.id }
            .joinToString(",") { b ->
                val gx = (b.position.x * 200.0).roundToInt()
                val gy = (b.position.y * 200.0).roundToInt()
                "${b.id}:${b.number}@${gx}_$gy"
            }

    /**
     * One-shot look ahead from a cue ball at [at] on [layout]: for the best [LEAF_SHOTS_EXPANDED] next pots, the make
     * probability times the leave it gives on the ball after it (the best of a small set of centre, follow and draw
     * strokes, each traced among the other balls and charged for cushions like [controlFactor]). When the next ball
     * is the last one, its make probability alone.
     */
    private fun leafValue(
        layout: TableLayout,
        rules: GameRulesState,
        at: Vec2,
        cueRadius: Double,
        context: SearchContext,
    ): LeafResult {
        val table = layout.table
        val profile = context.profile
        val cue = Ball(number = 0, position = at, radiusMeters = cueRadius)
        class NextPot(val target: Ball, val pocket: PocketSpec, val aim: AimGeometry, val probability: Double)

        // Only the best LEAF_SHOTS_EXPANDED pots are expanded: a shot whose bound is below the one that many found so far
        // cannot be among them, and is not worked out.
        val candidates = ArrayList<NextPot>()
        for (target in rules.legalTargetBalls(layout)) {
            for (pocket in table.pockets) {
                val aim = playableAim(layout, cue, target, pocket, context.windows) ?: continue
                candidates += NextPot(target, pocket, aim, HeatZoneGenerator.shotQualityUpperBound(aim, pocket, profile.aimErrorStdRad))
            }
        }
        candidates.sortByDescending { it.probability }
        val pots = ArrayList<NextPot>()
        for (candidate in candidates) {
            if (pots.size >= LEAF_SHOTS_EXPANDED &&
                candidate.probability < pots.sortedByDescending { it.probability }[LEAF_SHOTS_EXPANDED - 1].probability
            ) {
                break
            }
            val p = HeatZoneGenerator.shotQuality(
                candidate.aim, candidate.pocket, profile.aimErrorStdRad, layout.balls, context.windows,
            )
            if (p > 0.0) pots += NextPot(candidate.target, candidate.pocket, candidate.aim, p)
        }
        if (pots.isEmpty()) return LeafResult(0.0, null)
        pots.sortWith(
            compareByDescending<NextPot> { it.probability }
                .thenBy { it.target.id }
                .thenBy { it.pocket.id.ordinal },
        )

        var best = LeafResult(0.0, null)
        for (pot in pots.take(LEAF_SHOTS_EXPANDED)) {
            val after = TableLayout(table, layout.balls.filter { it.id != pot.target.id && !it.isCueBall })
            val ballsAfter = if (isGameOver(rules, pot.target)) {
                emptyList()
            } else {
                rulesAfterPotting(rules, pot.target).legalTargetBalls(after)
            }
            if (ballsAfter.isEmpty()) {
                if (pot.probability > best.value) best = LeafResult(pot.probability, null)
                continue
            }
            val afterSignature = layoutSignature(after)
            var bestLeave = 0.0
            var bestCushions = 0
            for (speedUnits in suggestedSpeeds(LEAF_SPEED_UNITS, profile)) {
                val speed = profile.speedForUnits(speedUnits)
                for (tip in LEAF_TIPS) {
                    val pre = SpinPhysics.computePreImpactCueState(speed, tip, pot.aim.cueToGhostDistanceMeters, table)
                    if (pre.state == SpinPhysics.ImpactSpinState.STOPPED_SHORT) continue
                    val path = SpinPhysics.traceCueBallPathWithSpin(
                        aim = pot.aim,
                        cueSpeedMps = speed,
                        tip = tip,
                        table = table,
                        ballRadiusMeters = cueRadius,
                        maxBounces = LEAF_MAX_CUSHIONS,
                        obstacleBalls = after.balls,
                    )
                    if (path.hitsScratchPocket != null) continue
                    val stop = path.points.lastOrNull() ?: continue
                    val next = context.nextShotProbability(after, afterSignature, ballsAfter, stop, cueRadius)
                    val leave = (LEAVE_FLOOR + (1.0 - LEAVE_FLOOR) * next) * cushionFactor(path.cushionContacts)
                    if (leave > bestLeave) {
                        bestLeave = leave
                        bestCushions = path.cushionContacts
                    }
                }
            }
            val value = pot.probability * bestLeave.coerceAtLeast(LEAVE_FLOOR)
            if (value > best.value) {
                val after1 = ballsAfter.joinToString(" or ") { "#${it.number}" }
                val route = when (bestCushions) {
                    0 -> "with no cushion"
                    1 -> "off one cushion"
                    else -> "off $bestCushions cushions"
                }
                best = LeafResult(
                    value,
                    "Ball #${pot.target.number} is then a ${percent(pot.probability)}% pot into the " +
                        "${pot.pocket.id.displayName} pocket, with a route $route to $after1.",
                )
            }
        }
        return best
    }

    /**
     * One simulated stroke. [pruned] marks a stroke that was skipped because its make probability cannot reach the
     * ply's bound; it then carries no [uncertainty] (and nothing else may be read from it).
     */
    internal class ShotEvaluation(
        val compensatedAim: SpinCompensatedAim,
        private val result: ShotUncertaintyResult?,
        val cueSpeedMps: Double,
        val legal: Boolean,
        val pruned: Boolean = false,
    ) {
        val uncertainty: ShotUncertaintyResult
            get() = checkNotNull(result) { "A pruned stroke has no evaluation" }

        val stepProbability: Double
            get() = (uncertainty.makeProbability * (1.0 - uncertainty.scratchProbability)).coerceIn(0.0, 1.0)
    }

    private fun expand(
        node: SearchNode,
        ply: Int,
        isLastPly: Boolean,
        context: SearchContext,
        bound: PlyBound,
    ): Expansion {
        val none = Expansion(emptyList(), pruned = false)
        val cue = node.layout.cueBall() ?: return none
        val table = node.layout.table
        val legalTargets = node.rules.legalTargetBalls(node.layout)
        val legalFirstBallNumbers = legalTargets.mapTo(HashSet()) { it.number }
        val targets = legalTargets.let { legal ->
            if (ply == 1 && context.customTargetBallId != null) {
                legal.filter { it.id == context.customTargetBallId }
            } else if (ply == 1 && context.customTargetBallNumber != null) {
                legal.filter { it.number == context.customTargetBallNumber }
            } else {
                legal
            }
        }
        if (targets.isEmpty()) return none

        val signature = layoutSignature(node.layout)
        val problemBalls = context.problemBalls(node.layout, node.rules, signature)
        val speedPinned = ply == 1 && context.customSpeedUnits != null
        val tipPinned = ply == 1 && context.customTip != null
        val speeds = when {
            speedPinned -> listOfNotNull(context.customSpeedUnits)
            ply == 1 -> suggestedSpeeds(PLY1_SPEED_UNITS, context.profile)
            else -> suggestedSpeeds(DEEP_PLY_SPEED_UNITS, context.profile)
        }
        val maxRefineSpeed = minOf(REFINE_MAX_SPEED, context.profile.maxSuggestedSpeedUnits)
        // Refinement walks down to REFINE_MIN_SPEED from any grid speed, so the slowest stroke tried is below the grid.
        val slowestSpeedUnits = if (speedPinned) speeds.min() else minOf(speeds.min(), REFINE_MIN_SPEED)
        val slowestSpread = context.profile.cueLineSpreadAt(context.profile.speedForUnits(slowestSpeedUnits))
        val tips = when {
            tipPinned -> listOfNotNull(context.customTip)
            ply == 1 -> PLY1_TIPS
            else -> DEEP_PLY_TIPS
        }
        val pockets = if (ply == 1 && context.customPocketId != null) {
            table.pockets.filter { it.id == context.customPocketId }
        } else {
            table.pockets
        }

        // Target-pocket pairs with an upper bound on their make probability, most promising first, so that the ply's
        // bound on surviving values rises early.
        class PairCandidate(val target: Ball, val pocket: PocketSpec, val aim: AimGeometry, val makeBound: Double)
        val pairs = ArrayList<PairCandidate>()
        for (target in targets) {
            for (pocket in pockets) {
                val aim = playableAim(node.layout, cue, target, pocket, context.windows) ?: continue
                val makeBound = ExecutionErrorModel.makeProbabilityUpperBound(
                    aim, pocket, target.radiusMeters, cue.radiusMeters, slowestSpread,
                )
                pairs += PairCandidate(target, pocket, aim, makeBound)
            }
        }
        pairs.sortWith(
            compareByDescending<PairCandidate> { it.makeBound }
                .thenBy { it.target.id }
                .thenBy { it.pocket.id.ordinal },
        )

        val prefix = node.prefixValue
        var pruned = false
        val children = mutableListOf<SearchNode>()
        for (pair in pairs) {
            if (context.stopRequested()) break
            val target = pair.target
            val pocket = pair.pocket
            val aim = pair.aim
            if (bound.excludes(prefix * pair.makeBound)) {
                pruned = true
                continue
            }
            // Once the ply has a bar to clear, the bound from the pair's own entry windows (dearer, and tighter than the
            // mouth span's) may still rule the pair out before any stroke of it is tried.
            if (bound.threshold > 0.0 && bound.excludes(
                    prefix * ExecutionErrorModel.makeProbabilityUpperBound(
                        aim, pocket, target.radiusMeters, cue.radiusMeters, slowestSpread, context.windows,
                    ),
                )
            ) {
                pruned = true
                continue
            }
            val tried = HashMap<Pair<Double, TipOffset>, SearchNode?>()
            fun stroke(speedUnits: Double, tip: TipOffset): SearchNode? {
                val key = speedUnits to tip
                if (key in tried) return tried[key]
                if (context.stopRequested()) return null
                val child = when (
                    val outcome = buildChild(
                        node, ply, isLastPly, cue, target, pocket, aim, speedUnits, tip, problemBalls, context, bound,
                        legalFirstBallNumbers,
                    )
                ) {
                    is StrokeOutcome.Child -> outcome.node
                    StrokeOutcome.Pruned -> {
                        pruned = true
                        null
                    }
                    StrokeOutcome.Rejected -> null
                }
                tried[key] = child
                return child
            }
            for (speedUnits in speeds) for (tip in tips) stroke(speedUnits, tip)
            if (context.stopped) {
                // Keep what this pair has found so far, unrefined.
                tried.values.filterNotNull().sortedWith(NODE_ORDER).firstOrNull()?.let { children += it }
                break
            }
            run {
                val coarse = tried.values.filterNotNull().sortedWith(NODE_ORDER)
                if (coarse.isEmpty()) return@run
                val primary = refine(simplestNearBest(coarse), speedPinned, tipPinned, maxRefineSpeed, ::stroke)
                children += primary
                bound.offer(primary)
                // Before the last ply, also keep other cue-ball routes (for example holding short versus rolling off a rail):
                // when the next pot is easy from all of them, only the plies after can tell them apart.
                val alternatives = when {
                    isLastPly || (ply == 1 && (speedPinned || tipPinned)) -> 0
                    ply == 1 -> PLY1_ALTERNATIVE_ROUTES
                    else -> DEEP_PLY_ALTERNATIVE_ROUTES
                }
                val landings = mutableListOf(landingOf(primary))
                for (candidate in coarse) {
                    if (landings.size > alternatives) break
                    if (landings.any { landingOf(candidate).distanceTo(it) < DISTINCT_LANDING_METERS }) continue
                    val refined = refine(candidate, speedPinned = false, tipPinned = false, maxSpeedUnits = maxRefineSpeed, stroke = ::stroke)
                    val route = if (landings.none { landingOf(refined).distanceTo(it) < DISTINCT_LANDING_METERS }) refined else candidate
                    children += route
                    bound.offer(route)
                    landings += landingOf(route)
                }
            }
        }
        // Children in the order of the legal targets and the table's pockets, as if the pairs had been expanded in that
        // order: the beam's sort is stable, so this decides between children of exactly equal value.
        val targetOrder = targets.withIndex().associate { (i, b) -> b.id to i }
        val pocketOrder = pockets.withIndex().associate { (i, p) -> p.id to i }
        val ordered = children.sortedWith(
            compareBy<SearchNode> { targetOrder[it.steps.last().targetBall.id] ?: Int.MAX_VALUE }
                .thenBy { pocketOrder[it.steps.last().pocketId] ?: Int.MAX_VALUE },
        )
        return Expansion(ordered, pruned)
    }

    private fun landingOf(node: SearchNode): Vec2 =
        node.layout.cueBall()?.position ?: node.steps.last().uncertainty.nominalLandingPosition

    /** A pace closer to [COMFORTABLE_SPEED_UNITS] first, then a tip closer to the centre: the simpler of two strokes. */
    private val SIMPLER_STROKE: Comparator<SearchNode> =
        compareBy<SearchNode> { abs(it.steps.last().recommendedSpeedUnits - COMFORTABLE_SPEED_UNITS) }
        .thenBy { it.steps.last().recommendedTip.magnitudeRatio }

    /**
     * Whether [candidate] should replace [current] as the stroke of a step: it is clearly better (by more than
     * [NEAR_TIE_FRACTION]), or it is a simpler stroke ([SIMPLER_STROKE]) whose plan is within [NEAR_TIE_FRACTION] of
     * [bestValue], the best value seen for this shot. When two strokes do equally well a player plays the one at a more
     * comfortable pace and closer to centre ball.
     */
    private fun preferable(candidate: SearchNode, current: SearchNode, bestValue: Double): Boolean {
        if (candidate.legal != current.legal) return candidate.legal
        if (candidate.value > current.value * (1.0 + NEAR_TIE_FRACTION) + VALUE_EPSILON) return true
        return candidate.value >= bestValue * (1.0 - NEAR_TIE_FRACTION) && SIMPLER_STROKE.compare(candidate, current) < 0
    }

    /** The simplest stroke among [ranked] (best first) whose plan is within [NEAR_TIE_FRACTION] of the best. */
    private fun simplestNearBest(ranked: List<SearchNode>): SearchNode {
        val first = ranked.first()
        return ranked
            .filter { it.legal == first.legal && it.value >= first.value * (1.0 - NEAR_TIE_FRACTION) }
            .minWith(SIMPLER_STROKE.thenByDescending { it.value })
    }

    /** Candidate speeds from [grid] capped at the player's controlled-speed ceiling ([PlayerProfile.maxControlledSpeedMps]). */
    private fun suggestedSpeeds(grid: List<Double>, profile: PlayerProfile): List<Double> =
        profile.suggestedSpeedUnits(grid)

    /**
     * Hill-climbs the stroke of [seed]'s last step: speed in [REFINE_SPEED_STEP] steps in each direction while the plan
     * improves ([preferable]), then one [REFINE_FINE_SPEED_STEP] from the best speed so found toward whichever neighbour
     * half step did better, so that the stroke can sit on any quarter mark of the speed scale, then one
     * [REFINE_TIP_STEP] of the vertical tip either way. [stroke] evaluates (and remembers) a stroke.
     */
    private fun refine(
        seed: SearchNode,
        speedPinned: Boolean,
        tipPinned: Boolean,
        maxSpeedUnits: Double,
        stroke: (Double, TipOffset) -> SearchNode?,
    ): SearchNode {
        if (!seed.legal) return seed
        var best = seed
        var bestValue = seed.value
        if (!speedPinned) {
            for (direction in intArrayOf(1, -1)) {
                var current = best
                var steps = 0
                while (steps < REFINE_MAX_SPEED_STEPS) {
                    val last = current.steps.last()
                    val next = last.recommendedSpeedUnits + direction * REFINE_SPEED_STEP
                    if (next < REFINE_MIN_SPEED || next > maxSpeedUnits) break
                    val candidate = stroke(next, last.recommendedTip) ?: break
                    bestValue = maxOf(bestValue, candidate.value)
                    if (!preferable(candidate, current, bestValue)) break
                    current = candidate
                    steps++
                }
                if (preferable(current, best, bestValue)) best = current
            }
            // The half steps on either side of the best speed are already evaluated: the plan can only be better between
            // the best speed and the better of them, so one quarter step that way is all the speed scale's step needs.
            val last = best.steps.last()
            val toward = intArrayOf(1, -1)
                .filter { last.recommendedSpeedUnits + it * REFINE_SPEED_STEP in REFINE_MIN_SPEED..maxSpeedUnits }
                .mapNotNull { direction ->
                    stroke(last.recommendedSpeedUnits + direction * REFINE_SPEED_STEP, last.recommendedTip)
                        ?.let { direction to it.value }
                }
                .maxByOrNull { it.second }
                ?.first
            if (toward != null) {
                val candidate = stroke(last.recommendedSpeedUnits + toward * REFINE_FINE_SPEED_STEP, last.recommendedTip)
                if (candidate != null) {
                    bestValue = maxOf(bestValue, candidate.value)
                    if (preferable(candidate, best, bestValue)) best = candidate
                }
            }
        }
        if (!tipPinned) {
            val last = best.steps.last()
            for (delta in doubleArrayOf(REFINE_TIP_STEP, -REFINE_TIP_STEP)) {
                val vertical = ((last.recommendedTip.verticalRatio + delta) * 100.0).roundToInt() / 100.0
                val tip = last.recommendedTip.copy(verticalRatio = vertical)
                if (!tip.isWithinMiscueLimit) continue
                val candidate = stroke(last.recommendedSpeedUnits, tip) ?: continue
                bestValue = maxOf(bestValue, candidate.value)
                if (preferable(candidate, best, bestValue)) best = candidate
            }
        }
        return best
    }

    private fun buildChild(
        node: SearchNode,
        ply: Int,
        isLastPly: Boolean,
        cue: Ball,
        target: Ball,
        pocket: PocketSpec,
        aim: AimGeometry,
        speedUnits: Double,
        tip: TipOffset,
        problemBalls: List<ProblemBallReport>,
        context: SearchContext,
        bound: PlyBound,
        legalFirstBallNumbers: Set<Int>,
    ): StrokeOutcome {
        val prefix = node.prefixValue
        val evaluation = evaluateShot(
            layout = node.layout,
            cue = cue,
            target = target,
            pocket = pocket,
            aim = aim,
            speedUnits = speedUnits,
            tip = tip,
            profile = context.profile,
            allowHighScratch = ply == 1 && context.allowHighScratchFirstShot,
            excludesMake = { make -> bound.excludes(prefix * make) },
            windows = context.windows,
            legalFirstBallNumbers = legalFirstBallNumbers,
            ruleSet = context.ruleSet,
        )
        if (evaluation == null) return StrokeOutcome.Rejected
        if (evaluation.pruned) return StrokeOutcome.Pruned
        val uncertainty = evaluation.uncertainty
        val stepProbability = evaluation.stepProbability
        val legal = evaluation.legal

        val breakout = truthfulBreakout(uncertainty, target, pocket, problemBalls, cue.radiusMeters)
        val advanced = advance(
            layout = node.layout,
            rules = node.rules,
            cue = cue,
            target = target,
            landingPosition = uncertainty.nominalLandingPosition,
            simulation = uncertainty.postShotSimulation,
        )
        val landing = advanced.layout.cueBall()?.position ?: uncertainty.nominalLandingPosition
        val gameWon = legal && advanced.nextTargets.isEmpty()
        val terminal = !legal || gameWon
        val stepsSoFar = node.steps

        var leaveFactor: Double
        var positionProbability: Double? = null
        var hold = 1.0
        var position: PositionFigures? = null
        val notes = ArrayList<String>()
        when {
            !legal -> leaveFactor = LEAVE_FLOOR
            gameWon -> leaveFactor = 1.0
            else -> {
                val afterSignature = layoutSignature(advanced.layout)
                val figures = positionFigures(
                    uncertainty, advanced.layout, afterSignature, advanced.nextTargets, landing, cue.radiusMeters, context,
                )
                position = figures
                val nominalNext = figures.nominalNext
                positionProbability = (figures.expectedNext * (1.0 - uncertainty.scratchProbability)).coerceIn(0.0, 1.0)
                hold = figures.hold
                val leave = if (isLastPly) {
                    val leaf = context.leaf(advanced.layout, advanced.rules, afterSignature, landing, cue.radiusMeters)
                    leaf.note?.let { notes += it }
                    leaf.value
                } else {
                    nominalNext
                }
                val (rack, rackNotes) = rackFactor(advanced, afterSignature, context)
                notes += rackNotes
                leaveFactor = (LEAVE_FLOOR + (1.0 - LEAVE_FLOOR) * leave) * rack
            }
        }

        val control = controlFactor(
            cushions = if (gameWon) 0 else uncertainty.nominalTrajectory.cushionContacts,
            tip = tip,
            speedUnits = speedUnits,
        )
        val foulMiss = foulMissFactor(uncertainty.makeProbability, uncertainty.foulOnMissProbability)
        val scaleInt = speedUnits.roundToInt().coerceIn(
            PlayerProfile.MIN_SPEED_SCALE,
            PlayerProfile.MAX_SPEED_SCALE,
        )

        val step = PlannedShotStep(
            stepNumber = context.firstStepNumber + ply - 1,
            targetBall = target,
            pocketId = pocket.id,
            pocketCenter = aim.pocketAimPos,
            compensatedAim = evaluation.compensatedAim,
            recommendedSpeedScale = scaleInt,
            cueSpeedMps = evaluation.cueSpeedMps,
            recommendedTip = tip,
            uncertainty = uncertainty,
            breakoutOpportunity = breakout,
            stepScore = stepProbability * control * foulMiss * hold,
            resultingLayout = advanced.layout,
            disturbedBalls = uncertainty.postShotSimulation?.disturbedBalls.orEmpty(),
            positionSuccessProbability = positionProbability,
            recommendedSpeedUnits = speedUnits,
            positionHoldProbability = hold,
            legalAsPlanned = legal,
            positionChance = position?.positionChance,
            nextBallNumber = position?.nextBallNumber?.takeIf { it != 0 },
            nominalNextMake = position?.nominalNext,
            expectedNextMake = position?.expectedNext,
        )

        return StrokeOutcome.Child(
            SearchNode(
                layout = advanced.layout,
                rules = advanced.rules,
                steps = stepsSoFar + step,
                // The previous step's hold joins the probability now that a step follows it.
                cumulativeProbability = node.cumulativeProbability * node.pendingHold * stepProbability,
                bonusFactor = node.bonusFactor * control * foulMiss,
                leaveFactor = leaveFactor,
                terminal = terminal,
                legal = node.legal && legal,
                notes = notes,
                pendingHold = hold,
            ),
        )
    }

    /** What evaluating one stroke gave: a child state, a shot that is not searched, or one skipped by the bound. */
    private sealed interface StrokeOutcome {
        class Child(val node: SearchNode) : StrokeOutcome
        data object Rejected : StrokeOutcome
        data object Pruned : StrokeOutcome
    }

    /**
     * The next-shot figures of a shot whose execution error is [uncertainty], played to [after] (the table it leaves,
     * whose cue ball is ignored) with the cue ball resting at [landing], when [nextTargets] are the legal balls next.
     *
     * The best next pot from the landing is the nominal value `q0`. Over the landing cloud (weights
     * [ExecutionErrorModel.SIGMA_WEIGHTS]), in one pass: the best next make probability averaged over the non-scratching
     * points (the expected value), its share of `q0` (the hold: at most 1, and 1 when the landing has no shot at all),
     * and the weight of the points that do not scratch and whose best next pot is at least [POSITION_KEEP_SHARE] of `q0`
     * (the position chance; `0` when `q0` is `0`). A point's weight counts against the position chance when it
     * scratches.
     */
    private fun positionFigures(
        uncertainty: ShotUncertaintyResult,
        after: TableLayout,
        signature: String,
        nextTargets: List<Ball>,
        landing: Vec2,
        cueRadius: Double,
        context: SearchContext,
    ): PositionFigures {
        val nominal = context.nextShot(after, signature, nextTargets, landing, cueRadius)
        val nominalNext = nominal.probability
        val cloud = uncertainty.landingCloud
        val holds = nominalNext > 0.0
        if (cloud.isEmpty()) {
            return PositionFigures(nominal.ballNumber, nominalNext, nominalNext, 1.0, if (holds) 1.0 else 0.0)
        }
        val keepAt = POSITION_KEEP_SHARE * nominalNext
        val weights = ExecutionErrorModel.SIGMA_WEIGHTS
        var weightSum = 0.0
        var valueSum = 0.0
        var cloudWeight = 0.0
        var heldWeight = 0.0
        for (i in cloud.indices) {
            val w = weights.getOrElse(i) { 1.0 / cloud.size }
            cloudWeight += w
            if (uncertainty.landingCloudScratched.getOrElse(i) { false }) continue
            weightSum += w
            val value = context.nextShotProbability(after, signature, nextTargets, cloud[i], cueRadius)
            valueSum += w * value
            if (holds && value >= keepAt * (1.0 - KEEP_TOLERANCE)) heldWeight += w
        }
        val expected = if (weightSum > 1e-12) valueSum / weightSum else 0.0
        val kept = if (nominalNext > 1e-6) (expected / nominalNext).coerceIn(0.0, 1.0) else 1.0
        val chance = if (cloudWeight > 1e-12) (heldWeight / cloudWeight).coerceIn(0.0, 1.0) else 0.0
        return PositionFigures(nominal.ballNumber, nominalNext, expected, kept, chance)
    }

    /** Relative slack on the position test, so that a point whose value equals the bar up to rounding passes. */
    private const val KEEP_TOLERANCE: Double = 1e-12

    /**
     * The next-shot figures ([PositionFigures]) of re-played shots, for one [profile]: the same next-shot values the
     * search uses for that profile (the same evaluation points and the same make probabilities), so a shot re-played
     * with the profile it was planned with gets back the figures of its step. Not thread-safe: keep one per caller.
     */
    internal class PositionProbe(profile: PlayerProfile, windows: PocketEntry.Cache) {
        private val context = SearchContext(
            windows = windows,
            profile = profile,
            customTip = null,
            customSpeedUnits = null,
            customTargetBallId = null,
            customTargetBallNumber = null,
            customPocketId = null,
            allowHighScratchFirstShot = false,
            firstStepNumber = 1,
            ruleSet = RuleSet.WPA,
            shouldStop = { false },
        )

        /**
         * The figures of a shot with [uncertainty] that leaves [after] (its cue ball where the cue ball rests) when
         * [nextTargets] are the legal balls next; `null` when [after] has no cue ball.
         */
        fun figures(uncertainty: ShotUncertaintyResult, after: TableLayout, nextTargets: List<Ball>): PositionFigures? {
            val cue = after.cueBall() ?: return null
            return positionFigures(
                uncertainty, after, layoutSignature(after), nextTargets, cue.position, cue.radiusMeters, context,
            )
        }
    }

    /**
     * How hard the stroke is to play as asked, each cause once: the cue ball's cushions on the way to position
     * ([cushionFactor]; the game-winning shot needs no position and passes 0), a tip offset beyond
     * [COMFORTABLE_TIP_RATIO] toward the miscue limit, and speeds above [POWER_SPEED_UNITS] or below
     * [SOFT_SPEED_UNITS].
     */
    private fun controlFactor(cushions: Int, tip: TipOffset, speedUnits: Double): Double {
        val tipShare = ((tip.magnitudeRatio - COMFORTABLE_TIP_RATIO) / (TipOffset.MAX_SAFE_OFFSET_RATIO - COMFORTABLE_TIP_RATIO))
            .coerceIn(0.0, 1.0)
        val tipFactor = 1.0 - TIP_AT_LIMIT_PENALTY * tipShare
        val speedFactor = when {
            speedUnits > POWER_SPEED_UNITS -> 1.0 - POWER_PENALTY_PER_UNIT * (speedUnits - POWER_SPEED_UNITS)
            speedUnits < SOFT_SPEED_UNITS -> 1.0 - SOFT_PENALTY_PER_UNIT * (SOFT_SPEED_UNITS - speedUnits)
            else -> 1.0
        }.coerceAtLeast(0.70)
        return cushionFactor(cushions) * tipFactor * speedFactor
    }

    /** Route complexity: none or one cushion is natural; two cost 10 %, three 20 %, then 5 % per cushion. */
    private fun cushionFactor(cushions: Int): Double = when {
        cushions <= 1 -> 1.0
        cushions == 2 -> TWO_CUSHION_FACTOR
        else -> (THREE_CUSHION_FACTOR - EXTRA_CUSHION_STEP * (cushions - 3)).coerceAtLeast(MIN_CUSHION_FACTOR)
    }

    /**
     * Eight-ball rack term on the leave, with its explanations: [UNRESOLVED_PROBLEM_FACTOR] for each ball of the
     * player's group (or the 8) that is still a problem ball on the table this shot leaves, so that a break-out played
     * now, while the rest of the group is still there to play after it, is worth more than one put off past the
     * horizon. `1` in rotation games and on an open table.
     */
    private fun rackFactor(
        advanced: AdvancedState,
        signature: String,
        context: SearchContext,
    ): Pair<Double, List<String>> {
        val rules = advanced.rules
        if (rules.gameType != GameType.EIGHT_BALL) return 1.0 to emptyList()
        if (rules.eightBallGroup != EightBallGroup.SOLIDS && rules.eightBallGroup != EightBallGroup.STRIPES) {
            return 1.0 to emptyList()
        }
        var factor = 1.0
        val notes = ArrayList<String>()
        for (problem in context.problemBalls(advanced.layout, rules, signature)) {
            factor *= UNRESOLVED_PROBLEM_FACTOR
            notes += "Ball #${problem.ballNumber} is still tied up when the plan ends; breaking it out earlier, while " +
                "other balls of the group are left to play, scores higher."
        }
        return factor to notes
    }

    /**
     * The break-out a shot really makes: a cue-ball path that passes a problem ball ([ProblemBallAnalyzer.checkTrajectoryBreakout])
     * and moves that ball or one of the balls tying it up in the simulation.
     */
    private fun truthfulBreakout(
        uncertainty: ShotUncertaintyResult,
        target: Ball,
        pocket: PocketSpec,
        problemBalls: List<ProblemBallReport>,
        cueRadius: Double,
    ): BreakoutOpportunity? {
        val breakout = ProblemBallAnalyzer.checkTrajectoryBreakout(
            trajectory = uncertainty.nominalTrajectory,
            shotTargetBallNumber = target.number,
            shotPocketId = pocket.id,
            problemBalls = problemBalls,
            ballRadiusMeters = cueRadius,
        ) ?: return null
        val report = problemBalls.firstOrNull { it.ballNumber == breakout.problemBallNumber } ?: return null
        val involved = report.blockingBallNumbers.toSet() + report.ballNumber
        val moved = uncertainty.postShotSimulation?.disturbedBalls.orEmpty().any { it.ballNumber in involved }
        return breakout.takeIf { moved }
    }

    internal fun playableAim(
        layout: TableLayout,
        cue: Ball,
        target: Ball,
        pocket: PocketSpec,
        windows: PocketEntry.Cache? = null,
    ): AimGeometry? {
        val aim = GhostBallAiming.computeAimGeometry(
            cueBall = cue,
            objectBall = target,
            pocket = pocket,
            otherBalls = layout.balls,
            table = layout.table,
            windows = windows,
        )
        if (!aim.isShotPlayable) return null
        if (abs(aim.cutAngleRadians) > MAX_CUT_ANGLE_RAD) return null
        return aim
    }

    /**
     * Simulates one candidate stroke. Unless [allowHighScratch] is set, a shot is only kept when the nominal
     * simulation pots the target in the intended pocket, drops no other ball (no plan counts on a carom, and in 8-ball
     * an early 8 loses), the nominal cue ball does not scratch and no ball meets a cushion faster than the table's
     * hard-shot limit ([legalAsPlanned]), and the scratch probability stays
     * below [MAX_SCRATCH_PROBABILITY]; the simulations stop as soon as one of these fails. When [excludesMake] says the
     * stroke's make probability (computed before any simulation) cannot reach the search's bound, the stroke is
     * returned [ShotEvaluation.pruned] without being simulated; a stroke whose object-ball line touches another ball
     * ([ExecutionErrorModel.objectPathMeetsBall]) is not pruned that way, since its make probability is the
     * simulation's when the ball is kissed ([ExecutionErrorModel.strokeMakeProbability]). [windows] keeps the entry windows of the make
     * probability for the next stroke on the same table. [legalFirstBallNumbers] and [ruleSet] say how the misses of
     * the stroke's simulations are judged ([ExecutionErrorModel.evaluateShotUncertaintyIf]).
     */
    internal fun evaluateShot(
        layout: TableLayout,
        cue: Ball,
        target: Ball,
        pocket: PocketSpec,
        aim: AimGeometry,
        speedUnits: Double,
        tip: TipOffset,
        profile: PlayerProfile,
        allowHighScratch: Boolean = false,
        excludesMake: (Double) -> Boolean = { false },
        windows: PocketEntry.Cache = PocketEntry.Cache.shared(layout.table),
        legalFirstBallNumbers: Set<Int>? = null,
        ruleSet: RuleSet = RuleSet.WPA,
    ): ShotEvaluation? {
        val setup = setUpStroke(layout, cue, target, aim, speedUnits, tip, profile, allowHighScratch) ?: return null
        val cueSpeed = setup.cueSpeedMps
        val compensated = setup.compensatedAim
        // An object ball whose line touches another ball may be kissed: its make probability then comes from the simulation
        // (ExecutionErrorModel.strokeMakeProbability), so the closed form cannot rule the stroke out beforehand.
        val mayKiss = ExecutionErrorModel.objectPathMeetsBall(compensated.geometricAim, pocket, target, layout.balls)
        if (!mayKiss) {
            val make = ExecutionErrorModel.makeProbability(
                table = layout.table,
                targetBall = target,
                cueBallRadiusMeters = cue.radiusMeters,
                pocket = pocket,
                aim = compensated.geometricAim,
                cueSpeedMps = cueSpeed,
                tip = tip,
                playerProfile = profile,
                otherBalls = layout.balls,
                windows = windows,
            )
            if (excludesMake(make)) return ShotEvaluation(compensated, null, cueSpeed, legal = false, pruned = true)
        }
        val uncertainty = ExecutionErrorModel.evaluateShotUncertaintyIf(
            layout = layout,
            targetBall = target,
            pocket = pocket,
            aim = compensated.geometricAim,
            cueSpeedMps = cueSpeed,
            tip = tip,
            playerProfile = profile,
            keepNominal = { simulation -> allowHighScratch || legalAsPlanned(simulation, pocket, layout.table) },
            maxScratchProbability = if (allowHighScratch) Double.POSITIVE_INFINITY else MAX_SCRATCH_PROBABILITY,
            windows = windows,
            legalFirstBallNumbers = legalFirstBallNumbers,
            ruleSet = ruleSet,
        ) ?: return null
        val legal = uncertainty.postShotSimulation?.let { legalAsPlanned(it, pocket, layout.table) } ?: false
        if (!allowHighScratch && !legal) return null
        return ShotEvaluation(compensated, uncertainty, cueSpeed, legal)
    }

    /**
     * Whether the nominal [simulation] plays the shot as planned: the target drops in [pocket], no other ball drops, the
     * cue ball does not scratch and no ball meets a cushion faster than the table's hard-shot limit
     * ([TableSpec.ballLeavesTable]; a table with no limit never rejects a stroke for it).
     */
    internal fun legalAsPlanned(simulation: PostShotTableSimulation, pocket: PocketSpec, table: TableSpec): Boolean =
        ExecutionErrorModel.pottedAsIntended(simulation, pocket) &&
            simulation.cueBallTrajectory.hitsScratchPocket == null &&
            simulation.disturbedBalls.none { it.pocketedIn != null } &&
            !table.ballLeavesTable(simulation)

    /** What a stroke needs before it is simulated: its cue speed, the cue ball's spin state at contact and the compensated aim. */
    internal class StrokeSetup(
        val cueSpeedMps: Double,
        val impactState: SpinPhysics.ImpactSpinState,
        val compensatedAim: SpinCompensatedAim,
    )

    /**
     * The speed, the spin state at the object ball and the spin-compensated aim of the stroke ([speedUnits], [tip]) on
     * [aim]; `null` when the cue ball stops short of the object ball (unless [allowHighScratch]) or no compensated aim
     * exists.
     */
    internal fun setUpStroke(
        layout: TableLayout,
        cue: Ball,
        target: Ball,
        aim: AimGeometry,
        speedUnits: Double,
        tip: TipOffset,
        profile: PlayerProfile,
        allowHighScratch: Boolean = false,
    ): StrokeSetup? {
        val cueSpeed = profile.speedForUnits(speedUnits)
        val preImpact = SpinPhysics.computePreImpactCueState(
            cueSpeedMps = cueSpeed,
            tip = tip,
            cueToGhostDistanceMeters = aim.cueToGhostDistanceMeters,
            table = layout.table,
        )
        if (!allowHighScratch && preImpact.state == SpinPhysics.ImpactSpinState.STOPPED_SHORT) return null
        val compensated = SpinPhysics.solveCompensatedAim(
            aim,
            cue.radiusMeters,
            target.radiusMeters,
            cueSpeed,
            tip,
            profile.shaftType,
            layout.table,
        ) ?: return null
        return StrokeSetup(cueSpeed, preImpact.state, compensated)
    }

    /** One stroke's nominal simulation, and whether it is [legalAsPlanned]. */
    internal class NominalStroke(val setup: StrokeSetup, val simulation: PostShotTableSimulation, val legal: Boolean)

    /**
     * The nominal simulation of one stroke, the first part of what [evaluateShot] does, without the eight perturbed
     * simulations of its execution-error cloud. `null` when the stroke has no setup ([setUpStroke]), in which case no
     * simulation was run; otherwise the result says whether the simulation is [legalAsPlanned].
     */
    internal fun nominalStroke(
        layout: TableLayout,
        cue: Ball,
        target: Ball,
        pocket: PocketSpec,
        aim: AimGeometry,
        speedUnits: Double,
        tip: TipOffset,
        profile: PlayerProfile,
    ): NominalStroke? {
        val setup = setUpStroke(layout, cue, target, aim, speedUnits, tip, profile) ?: return null
        val simulation = TableCollisionSimulator.simulatePostImpact(
            layout = layout,
            targetBall = target,
            aim = setup.compensatedAim.geometricAim,
            cueSpeedMps = setup.cueSpeedMps,
            tip = tip,
        )
        return NominalStroke(setup, simulation, legalAsPlanned(simulation, pocket, layout.table))
    }

    // ---------------------------------------------------------------------------------------------
    // Rules and layout advance
    // ---------------------------------------------------------------------------------------------

    private class AdvancedState(
        val layout: TableLayout,
        val rules: GameRulesState,
        val nextTargets: List<Ball>,
    )

    // Correct only with one game ball on the table: a second one is refused before planning
    // (PlanningReadinessValidator), so potting the game ball always ends the rack.
    private fun isGameOver(rules: GameRulesState, target: Ball): Boolean = when (rules.gameType) {
        GameType.EIGHT_BALL -> target.number == 8
        GameType.NINE_BALL -> target.number == 9
        GameType.TEN_BALL -> target.number == 10
    }

    /**
     * Rules state after legally potting [target] (assigns the 8-ball group on an open table).
     */
    fun rulesAfterPotting(rules: GameRulesState, target: Ball): GameRulesState {
        if (rules.gameType != GameType.EIGHT_BALL || rules.eightBallGroup != EightBallGroup.OPEN) return rules
        return when {
            target.isSolid -> rules.copy(eightBallGroup = EightBallGroup.SOLIDS)
            target.isStripe -> rules.copy(eightBallGroup = EightBallGroup.STRIPES)
            else -> rules
        }
    }

    /**
     * Where the cue ball is taken to rest when a shot's landing mean is [landingPosition] and the balls are as in
     * [baseLayout] (the simulation's resulting layout): the mean held to the cloth, or the simulation's own cue
     * position when the mean would put the cue ball within [LANDING_CLEARANCE_FACTOR] radii of another ball. The layout
     * the planner continues from has the cue ball here.
     */
    internal fun settledCuePosition(baseLayout: TableLayout, cueRadius: Double, landingPosition: Vec2): Vec2 {
        val table = baseLayout.table
        val clampedMean = Vec2(
            landingPosition.x.coerceIn(cueRadius, (table.lengthMeters - cueRadius).coerceAtLeast(cueRadius)),
            landingPosition.y.coerceIn(cueRadius, (table.widthMeters - cueRadius).coerceAtLeast(cueRadius)),
        )
        val meanOverlapsObject = baseLayout.balls.any {
            !it.isCueBall && it.position.distanceTo(clampedMean) < LANDING_CLEARANCE_FACTOR * cueRadius
        }
        return if (!meanOverlapsObject) {
            clampedMean
        } else {
            baseLayout.cueBall()?.position ?: clampedMean
        }
    }

    private fun advance(
        layout: TableLayout,
        rules: GameRulesState,
        cue: Ball,
        target: Ball,
        landingPosition: Vec2,
        simulation: PostShotTableSimulation? = null,
    ): AdvancedState {
        val baseLayout = simulation?.resultingLayout ?: TableLayout(
            table = layout.table,
            balls = layout.balls.filter { it.id != target.id },
        )
        val finalCuePos = settledCuePosition(baseLayout, cue.radiusMeters, landingPosition)
        val nextBalls = baseLayout.balls.map { if (it.isCueBall) it.copy(position = finalCuePos) else it }
        val nextLayout = TableLayout(baseLayout.table, nextBalls)
        val targetPotted = simulation?.targetBallPotted != false && simulation?.cueBallStoppedBeforeImpact != true
        val nextRules = if (targetPotted) rulesAfterPotting(rules, target) else rules
        val nextTargets = when {
            !targetPotted -> emptyList()
            isGameOver(rules, target) -> emptyList()
            else -> nextRules.legalTargetBalls(nextLayout)
        }
        return AdvancedState(nextLayout, nextRules, nextTargets)
    }

    // ---------------------------------------------------------------------------------------------
    // Plan assembly and explanations
    // ---------------------------------------------------------------------------------------------

    private fun buildPlan(
        node: SearchNode,
        initialLayout: TableLayout,
        initialRules: GameRulesState,
        playerProfile: PlayerProfile,
        problemBalls: List<ProblemBallReport>,
        stopped: Boolean,
        windows: PocketEntry.Cache,
    ): RunoutPlan {
        val steps = withPotWindows(node.steps, initialLayout, windows)
        // A stopped search returns at once: the heat zone (a grid of make probabilities) is left out.
        val heatZone = if (stopped) null else buildHeatZone(steps, initialLayout, initialRules, playerProfile)
        val explanations = buildExplanations(steps, initialRules, problemBalls, heatZone, node)
        return RunoutPlan(
            steps = steps,
            cumulativeRunoutProbability = node.cumulativeProbability.coerceIn(0.0, 1.0),
            expectedValueScore = node.value.coerceAtLeast(0.0),
            nextBallHeatZone = heatZone,
            problemBalls = problemBalls,
            explanationReasons = explanations,
            searchStopped = stopped,
        )
    }

    /**
     * [steps] (a plan from [initialLayout]) with each step's pot window figures filled in
     * ([ExecutionErrorModel.potWindowFigures] at its planned stroke, on the table it is played from). No simulation is
     * run, so this costs little next to the search and is done only for the plans returned.
     */
    private fun withPotWindows(
        steps: List<PlannedShotStep>,
        initialLayout: TableLayout,
        windows: PocketEntry.Cache,
    ): List<PlannedShotStep> {
        var before = initialLayout
        return steps.map { step ->
            val layout = before
            before = step.resultingLayout ?: layout
            val pocket = layout.table.pockets.firstOrNull { it.id == step.pocketId } ?: return@map step
            val cueRadius = layout.cueBall()?.radiusMeters ?: layout.table.ballRadiusMeters
            val figures = ExecutionErrorModel.potWindowFigures(
                table = layout.table,
                targetBall = step.targetBall,
                cueBallRadiusMeters = cueRadius,
                pocket = pocket,
                aim = step.compensatedAim.geometricAim,
                cueSpeedMps = step.cueSpeedMps,
                tip = step.recommendedTip,
                otherBalls = layout.balls,
                windows = windows,
            ) ?: return@map step
            step.copy(
                aimMarginLowRad = figures.aimMarginLowRad,
                aimMarginHighRad = figures.aimMarginHighRad,
                pocketWindowRad = figures.pocketWindowRad,
                windowShadowShare = figures.windowShadowShare,
                shadowingBallNumbers = figures.shadowingBallNumbers,
            )
        }
    }

    private fun buildHeatZone(
        steps: List<PlannedShotStep>,
        initialLayout: TableLayout,
        initialRules: GameRulesState,
        playerProfile: PlayerProfile,
    ): HeatZoneMap? {
        val first = steps.firstOrNull() ?: return null
        val hypotheticalAfterFirst = if (first.uncertainty.targetBallPotted) {
            first.resultingLayout ?: TableLayout(
                initialLayout.table,
                initialLayout.balls.filter { it.id != first.targetBall.id },
            )
        } else {
            val base = first.resultingLayout ?: initialLayout
            TableLayout(base.table, base.balls.filter { it.id != first.targetBall.id })
        }
        val nextTargets = if (steps.size >= 2) {
            steps.drop(1).take(2).map { it.targetBall }
        } else if (isGameOver(initialRules, first.targetBall)) {
            emptyList()
        } else {
            rulesAfterPotting(initialRules, first.targetBall)
                .legalTargetBalls(hypotheticalAfterFirst)
                .take(2)
        }
        val targetNumbers = nextTargets.map { it.number }
        if (targetNumbers.isEmpty()) return null
        return HeatZoneGenerator.computeForNextBalls(
            layout = hypotheticalAfterFirst,
            targetBallNumbers = targetNumbers,
            targetBallIds = nextTargets.map { it.id },
            playerProfile = playerProfile,
            cols = 32,
            rows = 16,
            preferredPocketId = steps.getOrNull(1)?.pocketId,
        )
    }

    private fun percent(value: Double): Int = (value * 100.0).roundToInt().coerceIn(0, 100)

    private fun describeTip(tip: TipOffset): String = tip.describeSpinLabel(short = false).lowercase()

    private fun buildExplanations(
        steps: List<PlannedShotStep>,
        initialRules: GameRulesState,
        problemBalls: List<ProblemBallReport>,
        heatZone: HeatZoneMap?,
        node: SearchNode,
    ): List<String> {
        val reasons = mutableListOf<String>()
        var rules = initialRules
        for ((index, step) in steps.withIndex()) {
            val ballNumber = step.targetBall.number
            val pots = step.uncertainty.targetBallPotted && step.uncertainty.postShotSimulation?.cueBallStoppedBeforeImpact != true
            val posSummary = step.positionSuccessProbability?.let { posProb ->
                ", ${percent(posProb)}% position (${ShotDifficultyTier.fromProbability(posProb).label})"
            } ?: if (pots) ", final ball" else ""
            val speedLabel = PlayerProfile.formatSpeedUnits(step.recommendedSpeedUnits)
            reasons += "Step ${step.stepNumber}: pot ball #$ballNumber in the ${step.pocketId.displayName} pocket " +
                "at speed $speedLabel/10, ${percent(step.uncertainty.makeProbability)}% to make (${step.makeDifficulty.label})$posSummary."

            val nextStep = steps.getOrNull(index + 1)
            val spinText = describeTip(step.recommendedTip)
            val postSim = step.uncertainty.postShotSimulation
            reasons += when {
                postSim?.cueBallStoppedBeforeImpact == true ->
                    "Stroke is too soft (${speedLabel}/10): the cue ball stops short before reaching ball #$ballNumber."
                postSim != null && !step.uncertainty.targetBallPotted && postSim.targetBallTrajectory?.pocketedIn != null ->
                    "At speed ${speedLabel}/10 ball #$ballNumber drops in the " +
                        "${postSim.targetBallTrajectory.pocketedIn.displayName} pocket, not the ${step.pocketId.displayName}."
                !step.uncertainty.targetBallPotted ->
                    "Collision transfer at speed ${speedLabel}/10 leaves ball #$ballNumber short of the ${step.pocketId.displayName} pocket."
                nextStep != null && isGameOver(rules, nextStep.targetBall) ->
                    "Use $spinText to set up a clean, easy final shot on ball #${nextStep.targetBall.number}."
                nextStep != null ->
                    "Use $spinText so the cue ball lands in the high-percentage zone for ball #${nextStep.targetBall.number}."
                node.terminal ->
                    "Use $spinText; this is the last ball, so only a safe finish matters."
                else ->
                    "Use $spinText to keep the cue ball in a good zone for the next ball."
            }

            if (rules.gameType == GameType.EIGHT_BALL && step.targetBall.isEightBall) {
                reasons += "Your group is cleared at this point, so ball #8 becomes the legal target."
            }

            val breakout = step.breakoutOpportunity
            if (breakout != null) {
                val insurance = breakout.insuranceBallNumber
                reasons += if (insurance != null) {
                    "Step ${step.stepNumber} sends the cue ball into problem ball #${breakout.problemBallNumber}'s cluster " +
                        "to free it; ball #$insurance is the open insurance ball if it stays tied up."
                } else {
                    "Step ${step.stepNumber} sends the cue ball into problem ball #${breakout.problemBallNumber}'s cluster to free it."
                }
            }

            rules = rulesAfterPotting(rules, step.targetBall)
        }
        reasons += node.notes

        for (problem in problemBalls) {
            val causes = problem.reasons.joinToString(", ") {
                when (it) {
                    ProblemBallReason.NO_CLEAR_POCKET -> "no clear pocket"
                    ProblemBallReason.CLUSTERED_NEIGHBOURS ->
                        "clustered with ${problem.blockingBallNumbers.joinToString(", ") { n -> "#$n" }}"
                    ProblemBallReason.FROZEN_TO_RAIL -> "frozen to the rail"
                }
            }
            val insurance = problem.recommendedInsuranceBallNumber
            reasons += if (insurance != null) {
                "Problem ball #${problem.ballNumber}: $causes. Keep ball #$insurance available as insurance."
            } else {
                "Problem ball #${problem.ballNumber}: $causes. No open insurance ball is available."
            }
        }

        val best = heatZone?.bestLeaveCell()
        if (heatZone != null && best != null && best.value > 0.0) {
            reasons += "Best leave for ball #${heatZone.targetBallNumbers.first()} rates ${percent(best.value)}% " +
                "around x=${roundTo2(best.centerMeters.x)} m, y=${roundTo2(best.centerMeters.y)} m."
        }
        reasons += "Plan covers ${steps.size} shot(s) with ${percent(node.cumulativeProbability)}% combined success."
        return reasons
    }

    private fun roundTo2(value: Double): Double = (value * 100.0).roundToInt() / 100.0

    // ---------------------------------------------------------------------------------------------
    // Self-play
    // ---------------------------------------------------------------------------------------------

    private fun simulateBeamPolicy(
        initialLayout: TableLayout,
        initialRules: GameRulesState,
        profile: PlayerProfile,
    ): Double {
        var layout = initialLayout
        var rules = initialRules
        var probability = 1.0
        for (shot in 1..SELF_PLAY_MAX_SHOTS) {
            if (rules.legalTargetBalls(layout).isEmpty()) break
            val cue = layout.cueBall() ?: return 0.0
            val plan = planRunout(
                layout = layout,
                rulesState = rules,
                playerProfile = profile,
                horizonShots = SELF_PLAY_HORIZON,
            ).firstOrNull() ?: return 0.0
            val step = plan.steps.firstOrNull() ?: return 0.0
            probability *= (step.uncertainty.makeProbability * (1.0 - step.uncertainty.scratchProbability))
                .coerceIn(0.0, 1.0)
            val advanced = advance(
                layout,
                rules,
                cue,
                step.targetBall,
                step.uncertainty.nominalLandingPosition,
                step.uncertainty.postShotSimulation,
            )
            layout = advanced.layout
            rules = advanced.rules
            if (advanced.nextTargets.isEmpty()) break
        }
        return probability
    }

    private fun simulateGreedyPolicy(
        initialLayout: TableLayout,
        initialRules: GameRulesState,
        profile: PlayerProfile,
    ): Double {
        var layout = initialLayout
        var rules = initialRules
        var probability = 1.0
        val centerTip = TipOffset(sideRatio = 0.0, verticalRatio = 0.0)
        val windows = PocketEntry.Cache.shared(initialLayout.table)
        for (shot in 1..SELF_PLAY_MAX_SHOTS) {
            val targets = rules.legalTargetBalls(layout)
            if (targets.isEmpty()) break
            val cue = layout.cueBall() ?: return 0.0

            val greedySpeedUnits = minOf(GREEDY_SPEED_SCALE.toDouble(), profile.maxSuggestedSpeedUnits)
            var bestTarget: Ball? = null
            var bestEvaluation: ShotEvaluation? = null
            for (target in targets) {
                for (pocket in layout.table.pockets) {
                    val aim = playableAim(layout, cue, target, pocket, windows) ?: continue
                    val evaluation = evaluateShot(
                        layout, cue, target, pocket, aim, greedySpeedUnits, centerTip, profile, windows = windows,
                    ) ?: continue
                    val currentBest = bestEvaluation
                    if (currentBest == null || evaluation.stepProbability > currentBest.stepProbability) {
                        bestTarget = target
                        bestEvaluation = evaluation
                    }
                }
            }
            val chosenTarget = bestTarget ?: return 0.0
            val chosen = bestEvaluation ?: return 0.0
            probability *= chosen.stepProbability
            val advanced = advance(
                layout,
                rules,
                cue,
                chosenTarget,
                chosen.uncertainty.nominalLandingPosition,
                chosen.uncertainty.postShotSimulation,
            )
            layout = advanced.layout
            rules = advanced.rules
            if (advanced.nextTargets.isEmpty()) break
        }
        return probability
    }
}
