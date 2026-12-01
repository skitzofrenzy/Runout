package com.runout.engine.planner

import com.runout.engine.math.Vec2
import com.runout.engine.model.Ball
import com.runout.engine.model.CushionId
import com.runout.engine.model.GameRulesState
import com.runout.engine.model.PlayerProfile
import com.runout.engine.model.PocketSpec
import com.runout.engine.model.TableLayout
import com.runout.engine.physics.AimGeometry
import com.runout.engine.physics.CueBallEventKind
import com.runout.engine.physics.CueBallSpinPreset
import com.runout.engine.physics.PocketEntry
import com.runout.engine.physics.SpinPhysics
import com.runout.engine.physics.TipOffset
import kotlin.math.roundToInt

/**
 * One stroke that brings the cue ball to rest near a chosen spot, for the focused shot's own object ball and pocket.
 *
 * [achievedRest] is where the planner would continue from after this stroke (see [RestTargetSolver]); [missMeters] is its
 * distance from the target. [makeProbability] is the chance the player pots the ball with this stroke, as
 * [ExecutionErrorModel.makeProbability] gives it for the planner's own strokes. [family] is the spin state the cue ball
 * has when it meets the object ball ([CueBallSpinPreset.DRAW], [CueBallSpinPreset.STUN] or
 * [CueBallSpinPreset.FOLLOW]), which depends on the speed and the distance as well as on the [tip]. [cushions] are the
 * cushions the cue ball meets between the object ball and its rest, in order; a cue ball in a corner meets two at once,
 * so the list can be one longer than the number of rebounds. [finalHeading] is the unit direction the cue ball is moving
 * in as it comes to rest, or `null` when its path ends in less than a millimetre; it tells a stop that falls short of the
 * target from one that runs past it.
 */
data class RestTargetCandidate(
    val tip: TipOffset,
    val speedUnits: Double,
    val achievedRest: Vec2,
    val missMeters: Double,
    val makeProbability: Double,
    val family: CueBallSpinPreset,
    val cushions: List<CushionId>,
    val finalHeading: Vec2? = null,
)

/**
 * What [RestTargetSolver.solve] found: up to the requested number of [candidates], the best first, and whether the best
 * one reaches the target ([RestTargetSolver.REACHABLE_MISS_METERS]). [candidates] is empty when no stroke pots the ball
 * as planned, and when the search was [stopped]. [simulations] counts the table simulations the search ran (a debug
 * figure for benchmarks; the nine of an execution-error evaluation are counted in full).
 */
data class RestTargetResult(
    val candidates: List<RestTargetCandidate>,
    val reachable: Boolean,
    val simulations: Int = 0,
    val stopped: Boolean = false,
)

/**
 * The inverse of position play on one shot: given where the player wants the cue ball to stop, the strokes that get it
 * nearest, with the object ball and the pocket fixed to the step's.
 *
 * **The objective.** A stroke is a speed on the quarter-step scale of [PlayerProfile.SPEED_UNIT_STEP] and a [TipOffset]
 * within the miscue limit. Its rest is simulated exactly as the planner simulates a candidate stroke
 * ([MultiShotPlanner.nominalStroke]: the spin-compensated aim, the nominal [com.runout.engine.physics.TableCollisionSimulator]
 * run, [MultiShotPlanner.legalAsPlanned]: the object ball drops in the step's pocket, no other ball drops, the cue ball does
 * not scratch and no ball meets a cushion faster than the table's hard-shot limit). The rest is then settled the way
 * [MultiShotPlanner] settles it before it plans the next shot ([MultiShotPlanner.settledCuePosition]: held to the cloth, and
 * the simulation's own position when the mean would sit within two radii of another ball), so a chosen stroke continues
 * from the point the planner itself would use. The miss is the distance from that rest to the target.
 *
 * **The search.** Three stages, all on nominal simulations (one table simulation per stroke):
 *
 * 1. A global grid: every half speed unit from `0` to `10` against the planner's graded tip set
 *    ([TipOffset.gradedPlannerCandidates]), plus the step's own stroke. Nothing here assumes the miss is smooth: contacts
 *    with cushions and balls and the aim compensation make it jump from one stroke to the next.
 * 2. A compass (pattern) search from each of the ten nearest grid strokes of different route or speed: from the seed, poll the
 *    speed one step up and down and the tip's side and height one step either way, move to the best neighbour that
 *    lowers the miss, and when none does halve the tip step (`0.08` down to `0.0025` of the ball radius) and drop the speed
 *    step from half to quarter units. Golden-section search, the precedent in
 *    [com.runout.engine.profile.EffectiveSpeedRatioEstimator], needs one variable that is unimodal in the bracket; here
 *    there are three, one of them on a quarter-unit lattice (a speed between two marks cannot be played), and the miss
 *    can jump between routes, so a derivative-free polling search that only ever compares simulated rests is the safer
 *    choice. The distance a quarter step of speed moves the rest is far larger than 3 cm on a long run, so the tip
 *    (height especially) is what closes the gap, within the miscue limit.
 * 3. The best strokes (see below) are evaluated in full with [MultiShotPlanner.evaluateShot], the planner's own
 *    evaluation: it gives the make probability and drops a stroke whose cue ball scratches too often to be played.
 *
 * Speeds run up to unit `10`, above the player's [PlayerProfile.maxSuggestedSpeedUnits]: a stroke chosen by the player
 * is evaluated, not clamped, and its harder speed shows in its make probability. A stroke that makes a ball meet a
 * cushion faster than the table's hard-shot limit is not legal as planned and never returned.
 *
 * **The ranking.** When the nearest stroke reaches the target ([REACHABLE_MISS_METERS]), every stroke that reaches it counts
 * as a way to get there and the likeliest pot wins: those strokes are ordered by make probability, to a whole percent (the
 * figure the player is shown; strokes with the same percent are equally likely, so the nearer comes first), and the strokes
 * that stop beyond the reach follow by miss. When nothing reaches, the nearest stop comes first; those within
 * [TIE_BREAK_METERS] of it count as equally near and are ordered by make probability in the same way, and the rest follow by
 * miss. Up to `maxResults` are returned, each of a different route: a route is the spin family together with the cushions
 * the cue ball meets (none, one, two...), so that the player sees genuinely different ways to the spot, and a second stroke
 * of the same route is never returned. A route that stops farther than [REACHABLE_MISS_METERS] beyond the first's miss (the
 * reach itself when the first one reaches) is not a way to get there and is left out, so fewer than `maxResults` may come
 * back. Every legal stroke the search simulated is ranked, the grid's as well as the compass search's, so a gentle stroke
 * that stops a few centimetres from the spot is considered however many nearer ones there are.
 *
 * The objective is the nominal rest of the stroke. The spread of where an imperfect stroke ends
 * ([ShotUncertaintyResult.landingCloud]) is not part of it.
 *
 * [REACHABLE_MISS_METERS] and [TIE_BREAK_METERS] are user-experience choices, not physics: the first is how close a
 * stop must be to count as having got there, the second, for a spot nothing reaches, how much nearer than another a stroke
 * has to be before its make probability stops mattering.
 *
 * The search is deterministic. [solve] polls `shouldStop` before every simulation and returns an empty, [RestTargetResult.stopped]
 * result as soon as it says so.
 */
object RestTargetSolver {
    /** A stroke whose rest is within this distance of the target counts as reaching it, in metres (a user-experience choice). */
    const val REACHABLE_MISS_METERS: Double = 0.10

    /**
     * When no stroke reaches the target, strokes whose misses differ from the nearest's by no more than this are ranked by
     * make probability instead, in metres (a user-experience choice).
     */
    const val TIE_BREAK_METERS: Double = 0.03

    /** The global grid's tips: the planner's graded set. */
    private val GRID_TIPS: List<TipOffset> = TipOffset.gradedPlannerCandidates()

    /** The global grid's speed step, and the first step of the compass search, in speed units. */
    private const val COARSE_SPEED_STEP: Double = 0.5

    /** The number of grid strokes the compass search starts from: the nearest, each of a different route or speed. */
    private const val SEED_COUNT: Int = 10

    private const val INITIAL_TIP_STEP: Double = 0.08
    private const val MIN_TIP_STEP: Double = 0.0025
    private const val FINE_SPEED_STEP: Double = PlayerProfile.SPEED_UNIT_STEP

    /** A move must lower the miss by at least this much, in metres. */
    private const val MIN_IMPROVEMENT_METERS: Double = 1e-4

    /** Bound on the moves of one compass search, which the shrinking steps already end well before. */
    private const val MAX_MOVES: Int = 40

    /** Strokes evaluated in full and dropped before the search for alternatives gives up. */
    private const val MAX_REJECTED_FINALISTS: Int = 8

    /** Table simulations of one [MultiShotPlanner.evaluateShot]: the nominal one and the eight of the execution-error cloud. */
    private const val FULL_EVALUATION_SIMULATIONS: Int = 9

    /** Tip coordinates are kept on this grid so that equal strokes are recognised, in ball radii. */
    private const val TIP_GRID: Double = 10000.0

    /** A last stretch of the cue ball's path shorter than this has no direction worth reporting, in metres. */
    private const val MIN_HEADING_SEGMENT_METERS: Double = 1e-3

    /** The unit direction of the last stretch of [path] longer than [MIN_HEADING_SEGMENT_METERS], or `null` when it has none. */
    internal fun finalHeading(path: List<Vec2>): Vec2? {
        val last = path.lastOrNull() ?: return null
        val before = path.asReversed().firstOrNull { it.distanceTo(last) > MIN_HEADING_SEGMENT_METERS } ?: return null
        return (last - before).normalized()
    }

    /**
     * The strokes, best first, that bring the cue ball nearest [target] on [step]'s shot from [layout] (the layout the
     * step is played from, with the cue ball on it).
     *
     * [step] fixes the object ball and the pocket; [rules] decide whether that ball is a legal target (when it is not,
     * nothing is returned). [profile] gives the speed scale, the shaft and the make probability. Up to [maxResults]
     * strokes of different routes come back (see [RestTargetSolver]); [RestTargetResult.reachable] says whether the best of
     * them stops within [REACHABLE_MISS_METERS] of [target]. When no stroke does, the best is still the nearest stop.
     */
    fun solve(
        layout: TableLayout,
        rules: GameRulesState,
        profile: PlayerProfile,
        step: PlannedShotStep,
        target: Vec2,
        maxResults: Int = 3,
        shouldStop: () -> Boolean = { false },
    ): RestTargetResult {
        val cue = layout.cueBall() ?: return RestTargetResult(emptyList(), reachable = false)
        val targetBall = layout.ballByNumber(step.targetBall.number)
            ?: return RestTargetResult(emptyList(), reachable = false)
        if (rules.legalTargetBalls(layout).none { it.number == targetBall.number }) {
            return RestTargetResult(emptyList(), reachable = false)
        }
        val pocket = layout.table.pockets.firstOrNull { it.id == step.pocketId }
            ?: return RestTargetResult(emptyList(), reachable = false)
        val aim = MultiShotPlanner.playableAim(layout, cue, targetBall, pocket)
            ?: return RestTargetResult(emptyList(), reachable = false)
        if (maxResults <= 0) return RestTargetResult(emptyList(), reachable = false)

        return Search(layout, profile, cue, targetBall, pocket, aim, target, shouldStop).run(step, maxResults)
    }

    /**
     * [items] in the order the solver offers them. When the nearest is within [REACHABLE_MISS_METERS], those within it come
     * first, ordered by [make] to a whole percent (the figure the player sees: strokes that show the same percent are
     * equally likely) with the smaller miss first among equals, then the rest by miss. When none is, the order is by miss,
     * except that those within [TIE_BREAK_METERS] of the nearest come first, ordered by [make] in the same way.
     * [make] is called once for each item of the first group only.
     */
    internal fun <T> orderByMissThenMake(items: List<T>, miss: (T) -> Double, make: (T) -> Double): List<T> {
        val byMiss = items.sortedBy(miss)
        val best = byMiss.firstOrNull() ?: return emptyList()
        val bestMiss = miss(best)
        val cap = if (bestMiss <= REACHABLE_MISS_METERS) REACHABLE_MISS_METERS else bestMiss + TIE_BREAK_METERS
        val groupCount = byMiss.indexOfFirst { miss(it) > cap }.let { if (it < 0) byMiss.size else it }
        val group = byMiss.subList(0, groupCount)
            .map { it to (make(it) * 100.0).roundToInt() }
            .sortedWith(compareByDescending<Pair<T, Int>> { it.second }.thenBy { miss(it.first) })
            .map { it.first }
        return group + byMiss.subList(groupCount, byMiss.size)
    }

    /** The spin family of a stroke from the cue ball's state when it meets the object ball. */
    fun familyOf(state: SpinPhysics.ImpactSpinState): CueBallSpinPreset = when (state) {
        SpinPhysics.ImpactSpinState.BACKSPIN_DRAW -> CueBallSpinPreset.DRAW
        SpinPhysics.ImpactSpinState.STUN_SLIDE -> CueBallSpinPreset.STUN
        SpinPhysics.ImpactSpinState.PARTIAL_FORWARD_ROLL,
        SpinPhysics.ImpactSpinState.NATURAL_FORWARD_ROLL,
        -> CueBallSpinPreset.FOLLOW
        // A cue ball that stops short never reaches the object ball, so no legal stroke has this state.
        SpinPhysics.ImpactSpinState.STOPPED_SHORT -> CueBallSpinPreset.STUN
    }

    /** What makes two strokes the same way to the spot: the spin family and the cushions on the cue ball's route. */
    private data class Route(val family: CueBallSpinPreset, val cushions: List<CushionId>)

    /** One simulated, legal stroke, with its rest and its miss. */
    private class Probe(
        val speedUnits: Double,
        val tip: TipOffset,
        val stroke: MultiShotPlanner.NominalStroke,
        val rest: Vec2,
        val missMeters: Double,
        val route: Route,
        val make: Lazy<Double>,
    )

    private data class StrokeKey(val speedUnits: Double, val sideGrid: Int, val verticalGrid: Int)

    private class Search(
        private val layout: TableLayout,
        private val profile: PlayerProfile,
        private val cue: Ball,
        private val targetBall: Ball,
        private val pocket: PocketSpec,
        private val aim: AimGeometry,
        private val target: Vec2,
        private val shouldStop: () -> Boolean,
    ) {
        private val tried = HashMap<StrokeKey, Probe?>()
        private val windows = PocketEntry.Cache.shared(layout.table)
        private var simulations = 0
        private var stopped = false

        private fun stopRequested(): Boolean {
            if (!stopped && shouldStop()) stopped = true
            return stopped
        }

        private fun key(speedUnits: Double, tip: TipOffset) = StrokeKey(
            speedUnits,
            (tip.sideRatio * TIP_GRID).roundToInt(),
            (tip.verticalRatio * TIP_GRID).roundToInt(),
        )

        /** The stroke ([speedUnits] snapped to the scale, [tip]) simulated once; `null` when it is not legal as planned or the search stopped. */
        private fun probe(speedUnits: Double, tip: TipOffset): Probe? {
            val snapped = PlayerProfile.snapSpeedUnits(speedUnits)
            val gridTip = TipOffset(
                sideRatio = (tip.sideRatio * TIP_GRID).roundToInt() / TIP_GRID,
                verticalRatio = (tip.verticalRatio * TIP_GRID).roundToInt() / TIP_GRID,
                elevationRadians = tip.elevationRadians,
            )
            if (!gridTip.isWithinMiscueLimit) return null
            val key = key(snapped, gridTip)
            if (key in tried) return tried[key]
            if (stopRequested()) return null
            val stroke = MultiShotPlanner.nominalStroke(layout, cue, targetBall, pocket, aim, snapped, gridTip, profile)
            if (stroke != null) simulations++
            val probe = stroke?.takeIf { it.legal }?.let { build(snapped, gridTip, it) }
            tried[key] = probe
            return probe
        }

        private fun build(speedUnits: Double, tip: TipOffset, stroke: MultiShotPlanner.NominalStroke): Probe? {
            val simulation = stroke.simulation
            val resting = simulation.resultingLayout.cueBall()?.position ?: return null
            val rest = MultiShotPlanner.settledCuePosition(simulation.resultingLayout, cue.radiusMeters, resting)
            val route = Route(
                familyOf(stroke.setup.impactState),
                cushionsOf(stroke),
            )
            return Probe(
                speedUnits = speedUnits,
                tip = tip,
                stroke = stroke,
                rest = rest,
                missMeters = rest.distanceTo(target),
                route = route,
                make = lazy(LazyThreadSafetyMode.NONE) {
                    ExecutionErrorModel.makeProbability(
                        windows = windows,
                        table = layout.table,
                        targetBall = targetBall,
                        cueBallRadiusMeters = cue.radiusMeters,
                        pocket = pocket,
                        aim = stroke.setup.compensatedAim.geometricAim,
                        cueSpeedMps = stroke.setup.cueSpeedMps,
                        tip = tip,
                        playerProfile = profile,
                        otherBalls = layout.balls,
                    )
                },
            )
        }

        private fun cushionsOf(stroke: MultiShotPlanner.NominalStroke): List<CushionId> =
            stroke.simulation.cueBallEvents
                .filter { it.kind == CueBallEventKind.CUSHION }
                .flatMap { CushionId.touchedAt(it.position, layout.table) }

        fun run(step: PlannedShotStep, maxResults: Int): RestTargetResult {
            // 1. Global grid, with the planner's own stroke.
            probe(step.recommendedSpeedUnits, step.recommendedTip)
            var speed = PlayerProfile.MIN_SPEED_UNITS
            while (speed <= PlayerProfile.MAX_SPEED_UNITS + 1e-9) {
                for (tip in GRID_TIPS) {
                    if (stopRequested()) return stoppedResult()
                    probe(speed, tip)
                }
                speed += COARSE_SPEED_STEP
            }
            if (stopRequested()) return stoppedResult()

            // 2. Compass search from the best stroke of each of the few best routes.
            val seeds = tried.values.filterNotNull()
                .sortedBy { it.missMeters }
                .distinctBy { it.route to it.speedUnits }
                .take(SEED_COUNT)
            for (seed in seeds) {
                refine(seed)
                if (stopRequested()) return stoppedResult()
            }

            // 3. Rank everything legal that was tried, and evaluate the finalists in full.
            val pool = tried.values.filterNotNull()
            val ordered = orderByMissThenMake(pool, { it.missMeters }, { it.make.value })
            val selected = ArrayList<RestTargetCandidate>()
            val usedRoutes = HashSet<Route>()
            var rejected = 0
            for (probe in ordered) {
                if (selected.size >= maxResults || rejected >= MAX_REJECTED_FINALISTS) break
                if (probe.route in usedRoutes) continue
                val first = selected.firstOrNull()
                if (first != null && probe.missMeters > alternativeLimit(first.missMeters)) break
                if (stopRequested()) return stoppedResult()
                val candidate = evaluateInFull(probe)
                if (candidate == null) {
                    rejected++
                    continue
                }
                selected += candidate
                usedRoutes += probe.route
            }
            val reachable = selected.firstOrNull()?.let { it.missMeters <= REACHABLE_MISS_METERS } ?: false
            return RestTargetResult(selected, reachable, simulations)
        }

        private fun alternativeLimit(firstMiss: Double): Double =
            if (firstMiss <= REACHABLE_MISS_METERS) REACHABLE_MISS_METERS else firstMiss + REACHABLE_MISS_METERS

        private fun stoppedResult() = RestTargetResult(emptyList(), reachable = false, simulations = simulations, stopped = true)

        /**
         * Compass search on the miss from [seed]. Every stroke it simulates is kept in [tried] and so joins the ranking.
         */
        private fun refine(seed: Probe) {
            var best = seed
            var speedStep = COARSE_SPEED_STEP
            var tipStep = INITIAL_TIP_STEP
            var moves = 0
            while (tipStep >= MIN_TIP_STEP - 1e-12 && moves < MAX_MOVES && !stopRequested()) {
                val neighbour = listOfNotNull(
                    probe(best.speedUnits + speedStep, best.tip),
                    probe(best.speedUnits - speedStep, best.tip),
                    probe(best.speedUnits, best.tip.copy(sideRatio = best.tip.sideRatio + tipStep)),
                    probe(best.speedUnits, best.tip.copy(sideRatio = best.tip.sideRatio - tipStep)),
                    probe(best.speedUnits, best.tip.copy(verticalRatio = best.tip.verticalRatio + tipStep)),
                    probe(best.speedUnits, best.tip.copy(verticalRatio = best.tip.verticalRatio - tipStep)),
                ).minByOrNull { it.missMeters }
                if (neighbour != null && neighbour.missMeters < best.missMeters - MIN_IMPROVEMENT_METERS) {
                    best = neighbour
                    moves++
                } else {
                    speedStep = maxOf(FINE_SPEED_STEP, speedStep / 2.0)
                    tipStep /= 2.0
                }
            }
        }

        /**
         * [probe] evaluated as the planner evaluates a stroke of a step ([MultiShotPlanner.evaluateShot]); `null` when the
         * planner would not keep it (its cue ball scratches too often).
         */
        private fun evaluateInFull(probe: Probe): RestTargetCandidate? {
            simulations += FULL_EVALUATION_SIMULATIONS
            val evaluation = MultiShotPlanner.evaluateShot(
                layout = layout,
                cue = cue,
                target = targetBall,
                pocket = pocket,
                aim = aim,
                speedUnits = probe.speedUnits,
                tip = probe.tip,
                profile = profile,
                windows = windows,
            ) ?: return null
            val uncertainty = evaluation.uncertainty
            val simulation = uncertainty.postShotSimulation ?: return null
            val rest = MultiShotPlanner.settledCuePosition(
                simulation.resultingLayout,
                cue.radiusMeters,
                uncertainty.nominalLandingPosition,
            )
            return RestTargetCandidate(
                tip = probe.tip,
                speedUnits = probe.speedUnits,
                achievedRest = rest,
                missMeters = rest.distanceTo(target),
                makeProbability = uncertainty.makeProbability,
                family = probe.route.family,
                cushions = probe.route.cushions,
                finalHeading = finalHeading(probe.stroke.simulation.cueBallTrajectory.sampledPoints),
            )
        }
    }
}
