package com.runout.engine

import com.runout.engine.PlannerScenarios.assertPlanInvariants
import com.runout.engine.PlannerScenarios.describe
import com.runout.engine.math.Vec2
import com.runout.engine.model.Ball
import com.runout.engine.model.EightBallGroup
import com.runout.engine.model.ExperienceLevel
import com.runout.engine.model.GameRulesState
import com.runout.engine.model.GameType
import com.runout.engine.model.PlayerProfile
import com.runout.engine.model.TableLayout
import com.runout.engine.planner.FallbackKind
import com.runout.engine.planner.FallbackShotAdvisor
import com.runout.engine.planner.MultiShotPlanner
import com.runout.engine.planner.PlanEvaluator
import com.runout.engine.planner.RePlanPolicy
import com.runout.engine.planner.RestTargetSolver
import com.runout.engine.planner.RollingPlanState
import com.runout.engine.planner.RollingRunoutPlanner
import com.runout.engine.planner.RunoutOdds
import com.runout.engine.planner.RunoutPlan
import kotlin.math.abs
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.TimeSource

/**
 * Measurements of the run-out planner, printed to the test output: wall time of a 3-shot plan on a nine-ball rack, a
 * photo layout, an 8-ball table with five solids left and a 15-ball table, and of deep analysis; how quickly a stop
 * request is honoured; how often a rolling plan changes a step it has already shown; and the self-play comparison
 * with the greedy baseline. Timings are not asserted (they depend on the machine); what is asserted holds on any
 * machine: the plans keep their invariants, and a stop request ends the search with consistent plans.
 */
class PlannerBenchmarkTest {

    private val table = PlannerScenarios.table
    private val nineBall = GameRulesState(GameType.NINE_BALL)
    private val tenBall = GameRulesState(GameType.TEN_BALL)
    private val openEight = GameRulesState(GameType.EIGHT_BALL, EightBallGroup.OPEN)
    private val solids = PlannerScenarios.solids

    private fun layoutFrom(numbers: List<Int>, xy: DoubleArray): TableLayout = TableLayout(
        table,
        numbers.mapIndexed { i, n -> Ball(number = n, position = Vec2(xy[2 * i], xy[2 * i + 1]), radiusMeters = table.ballRadiusMeters) },
    )

    /** Cue ball and balls 1-9 spread over the table. */
    private val nineBallRacks: List<TableLayout> = listOf(
        doubleArrayOf(1.28, 1.02, 1.59, 1.02, 1.13, 0.77, 1.44, 0.38, 2.28, 0.99, 2.14, 0.35, 2.27, 0.60, 0.78, 0.76, 0.41, 0.30, 1.76, 0.39),
        doubleArrayOf(0.71, 0.99, 0.62, 0.72, 0.85, 0.32, 1.46, 0.27, 1.55, 0.90, 0.99, 0.59, 2.20, 0.59, 1.29, 0.70, 1.89, 0.72, 2.27, 1.07),
        doubleArrayOf(1.53, 0.59, 1.81, 0.46, 1.95, 1.01, 2.14, 0.44, 0.86, 0.77, 0.55, 0.85, 0.48, 0.26, 2.25, 0.78, 1.25, 0.55, 0.25, 0.99),
        doubleArrayOf(0.65, 0.38, 0.35, 1.04, 1.90, 0.48, 1.66, 0.65, 1.45, 0.29, 1.82, 0.95, 1.13, 0.25, 0.66, 0.68, 2.24, 0.60, 1.30, 0.97),
        doubleArrayOf(0.62, 0.43, 0.57, 0.85, 1.61, 0.62, 2.04, 0.93, 2.29, 0.57, 1.46, 0.88, 0.33, 0.50, 0.29, 0.88, 1.02, 0.97, 1.18, 0.67),
        doubleArrayOf(1.69, 0.91, 2.03, 0.71, 1.97, 0.99, 2.28, 0.53, 1.11, 0.29, 0.56, 0.53, 0.77, 0.34, 1.16, 0.61, 0.61, 0.89, 1.35, 0.95),
        doubleArrayOf(1.43, 0.30, 2.05, 0.96, 1.47, 1.03, 0.97, 0.70, 0.27, 0.77, 0.79, 0.35, 1.17, 0.49, 0.75, 1.02, 2.12, 0.64, 1.53, 0.74),
    ).map { layoutFrom((0..9).toList(), it) } + listOf(PlannerScenarios.photoOne, PlannerScenarios.photoTwo, PlannerScenarios.photoThree)

    private fun medianMillis(runs: Int, warmUp: Int = 3, block: () -> Unit): Long {
        repeat(warmUp) { block() }
        val times = (1..runs).map {
            val mark = TimeSource.Monotonic.markNow()
            block()
            mark.elapsedNow().inWholeMilliseconds
        }.sorted()
        return times[times.size / 2]
    }

    @Test
    fun reportsThreeShotPlanWallTime() {
        val cases = listOf(
            Triple("nine-ball rack", nineBallRacks.first(), nineBall),
            Triple("nine-ball photo layout", PlannerScenarios.photoOne, nineBall),
            Triple("eight-ball (5 solids left)", PlannerScenarios.keyBall, solids),
            Triple("open 15-ball table", PlannerScenarios.openFifteen, openEight),
            Triple("15-ball table, solids", PlannerScenarios.openFifteen, solids),
        )
        val report = StringBuilder("benchmark: 3-shot planRunout median ms:")
        for ((name, layout, rules) in cases) {
            val ms = medianMillis(5) { MultiShotPlanner.planRunout(layout, rules, PlayerProfile(), horizonShots = 3) }
            report.append(" $name = $ms;")
            val plans = MultiShotPlanner.planRunout(layout, rules, PlayerProfile(), horizonShots = 3)
            assertTrue(plans.isNotEmpty(), "$name has a plan")
            for (plan in plans) assertPlanInvariants(plan, layout, rules, "$name: ${describe(plan)}")
        }
        println(report)
    }

    @Test
    fun reportsDeepAnalysisWallTime() {
        val cases = listOf(
            Triple("nine-ball rack", nineBallRacks.first(), nineBall),
            Triple("15-ball table, solids", PlannerScenarios.openFifteen, solids),
            Triple("open 15-ball table", PlannerScenarios.openFifteen, openEight),
        )
        val report = StringBuilder("benchmark: deep analysis median ms:")
        for ((name, layout, rules) in cases) {
            val ms = medianMillis(3, warmUp = 1) { MultiShotPlanner.planRunout(layout, rules, PlayerProfile(), deepAnalysis = true) }
            val plans = MultiShotPlanner.planRunout(layout, rules, PlayerProfile(), deepAnalysis = true)
            report.append(" $name = $ms (${plans.firstOrNull()?.steps?.size ?: 0} shots);")
            assertTrue(plans.isNotEmpty(), "$name has a plan")
            for (plan in plans) assertPlanInvariants(plan, layout, rules, "$name: ${describe(plan)}")
        }
        println(report)
    }

    /**
     * A stop request raised part-way through the worst case measured here (deep analysis of the open 15-ball table) ends
     * the search quickly, with plans that are consistent from the table onward. The bound asserted (one second) is far
     * above what is measured, so that a slow machine cannot fail it; the measured latency is printed.
     */
    @Test
    fun aStopRequestIsHonouredQuickly() {
        val layout = PlannerScenarios.openFifteen
        MultiShotPlanner.planRunout(layout, openEight, PlayerProfile(), horizonShots = 1)
        val latencies = ArrayList<Long>()
        for (stopAfterMs in listOf(20L, 150L, 400L)) {
            val start = TimeSource.Monotonic.markNow()
            var requestedAt: TimeSource.Monotonic.ValueTimeMark? = null
            val result = MultiShotPlanner.planRunoutWithStatus(
                layout, openEight, PlayerProfile(), deepAnalysis = true,
                shouldStop = {
                    val due = start.elapsedNow().inWholeMilliseconds >= stopAfterMs
                    if (due && requestedAt == null) requestedAt = TimeSource.Monotonic.markNow()
                    due
                },
            )
            val requested = requestedAt ?: continue
            val latency = requested.elapsedNow().inWholeMilliseconds
            latencies += latency
            assertTrue(result.stopped, "The result says it was stopped")
            assertTrue(latency < 1000, "Stop honoured within a second (took $latency ms after $stopAfterMs ms)")
            for (plan in result.plans) {
                assertTrue(plan.searchStopped)
                assertPlanInvariants(plan, layout, openEight, "stopped after $stopAfterMs ms: ${describe(plan)}")
            }
        }
        println("benchmark: stop latency (ms from the request to the return), deep analysis of the open 15-ball table: $latencies")
        assertTrue(latencies.isNotEmpty(), "At least one stop request fell inside the search")
    }

    @Test
    fun reportsHowOftenARollingPlanChangesAShownStep() {
        var advances = 0
        var refined = 0
        var updated = 0
        var focusRefined = 0
        var focusUpdated = 0
        for (layout in nineBallRacks) {
            var state = RollingRunoutPlanner.start(layout, nineBall, PlayerProfile(), horizon = 3)
            repeat(4) {
                if (!state.canAdvance) return@repeat
                state = RollingRunoutPlanner.acceptAndAdvance(state)
                if (state.window == null) return@repeat
                advances++
                if (state.refinedStepNumbers.isNotEmpty()) refined++
                if (state.updatedStepNumbers.isNotEmpty()) updated++
                val focus = state.focusIndex + 1
                if (focus in state.refinedStepNumbers) focusRefined++
                if (focus in state.updatedStepNumbers) focusUpdated++
            }
        }
        println(
            "benchmark: rolling plan over ${nineBallRacks.size} racks: $advances advances, " +
                "$refined with a refined step, $updated with an updated step, " +
                "shot now to be played: $focusRefined with a different stroke, $focusUpdated with a different ball or pocket",
        )
        assertTrue(advances >= nineBallRacks.size, "Every rack advances at least once ($advances advances)")
        assertTrue(focusRefined <= advances && focusUpdated <= advances)
    }

    @Test
    fun reportsSelfPlayAgainstTheGreedyBaseline() {
        fun l(vararg xy: Double) = layoutFrom(listOf(0, 1, 2, 3), xy)
        val racks = listOf(
            l(0.60, 0.635, 1.20, 0.40, 1.60, 0.90, 2.00, 0.50),
            l(0.55, 0.30, 1.00, 0.75, 1.45, 0.35, 1.95, 0.95),
            l(2.00, 0.30, 1.55, 0.60, 1.05, 0.95, 0.60, 0.45),
            l(0.70, 1.00, 1.30, 0.80, 1.75, 0.45, 2.15, 0.85),
        ).map { it to nineBall }
        val result = MultiShotPlanner.evaluateAgainstGreedyBaseline(racks)
        println(
            "benchmark: self-play over ${result.rackCount} racks: beam ${result.beamPlannerRunoutRate}, " +
                "greedy ${result.greedyBaselineRunoutRate}, relative ${result.relativeImprovementFraction}",
        )
        assertEquals(racks.size, result.rackCount)
        assertTrue(result.beamPlannerRunoutRate in 0.0..1.0 && result.greedyBaselineRunoutRate in 0.0..1.0)
    }

    /** Deterministic 10-ball rack: cue ball and balls 1-10 inside the 15 cm margin, at least 4R apart. */
    private fun tenBallRack(seed: Int): TableLayout {
        val random = Random(seed)
        val r = table.ballRadiusMeters
        val minDistance = 4.0 * r
        val placed = ArrayList<Ball>(11)
        for (number in 0..10) {
            while (true) {
                val position = Vec2(
                    random.nextDouble(0.15, table.lengthMeters - 0.15),
                    random.nextDouble(0.15, table.widthMeters - 0.15),
                )
                if (placed.none { it.position.distanceTo(position) < minDistance }) {
                    placed += Ball(number = number, position = position, radiusMeters = r)
                    break
                }
            }
        }
        return TableLayout(table, placed)
    }

    private data class WholeRackRun(
        val totalMs: Long,
        val advances: Int,
        val maxAdvanceMs: Long,
        val isRackComplete: Boolean,
    )

    private fun runWholeTenBallRack(layout: TableLayout, profile: PlayerProfile, label: String): WholeRackRun {
        val totalStart = TimeSource.Monotonic.markNow()
        var state = RollingRunoutPlanner.start(layout, tenBall, profile, horizon = 5)
        state.window?.let { window ->
            assertPlanInvariants(window, layout, tenBall, "$label whole-rack start: ${describe(window)}")
        }
        var advances = 0
        var maxAdvanceMs = 0L
        while (state.canAdvance && advances < 12) {
            val stepStart = TimeSource.Monotonic.markNow()
            state = RollingRunoutPlanner.acceptAndAdvance(state)
            val stepMs = stepStart.elapsedNow().inWholeMilliseconds
            if (stepMs > maxAdvanceMs) maxAdvanceMs = stepMs
            advances++
        }
        val totalMs = totalStart.elapsedNow().inWholeMilliseconds
        return WholeRackRun(
            totalMs = totalMs,
            advances = advances,
            maxAdvanceMs = maxAdvanceMs,
            isRackComplete = state.isRackComplete,
        )
    }

    private fun medianLong(values: List<Long>): Long {
        val sorted = values.sorted()
        return sorted[sorted.size / 2]
    }

    @Test
    fun reportsTenBallAndFullRackWallTime() {
        val profile = PlayerProfile()
        val totalRacks = 8
        var skipped = 0
        val h1All = ArrayList<Long>()
        val h3All = ArrayList<Long>()
        val h5All = ArrayList<Long>()
        val deepAll = ArrayList<Long>()
        val wholeAll = ArrayList<Long>()
        val maxAdvanceAll = ArrayList<Long>()
        var completeCount = 0

        for (rackIndex in 1..totalRacks) {
            val seed = 1000 + rackIndex
            val layout = tenBallRack(seed)
            val probe = MultiShotPlanner.planRunout(layout, tenBall, profile, horizonShots = 1)
            if (probe.isEmpty()) {
                skipped++
                continue
            }

            var lastPlans: List<RunoutPlan> = emptyList()
            val h1Ms = medianMillis(3, warmUp = 1) {
                lastPlans = MultiShotPlanner.planRunout(layout, tenBall, profile, horizonShots = 1)
            }
            assertTrue(lastPlans.isNotEmpty(), "rack $rackIndex h1 has a plan")
            for (plan in lastPlans) assertPlanInvariants(plan, layout, tenBall, "rack $rackIndex h1: ${describe(plan)}")

            val h3Ms = medianMillis(3, warmUp = 1) {
                lastPlans = MultiShotPlanner.planRunout(layout, tenBall, profile, horizonShots = 3)
            }
            assertTrue(lastPlans.isNotEmpty(), "rack $rackIndex h3 has a plan")
            for (plan in lastPlans) assertPlanInvariants(plan, layout, tenBall, "rack $rackIndex h3: ${describe(plan)}")

            val h5Ms = medianMillis(3, warmUp = 1) {
                lastPlans = MultiShotPlanner.planRunout(layout, tenBall, profile, horizonShots = 5)
            }
            assertTrue(lastPlans.isNotEmpty(), "rack $rackIndex h5 has a plan")
            for (plan in lastPlans) assertPlanInvariants(plan, layout, tenBall, "rack $rackIndex h5: ${describe(plan)}")

            val deepMs = medianMillis(3, warmUp = 1) {
                lastPlans = MultiShotPlanner.planRunout(layout, tenBall, profile, deepAnalysis = true)
            }
            assertTrue(lastPlans.isNotEmpty(), "rack $rackIndex deep has a plan")
            for (plan in lastPlans) assertPlanInvariants(plan, layout, tenBall, "rack $rackIndex deep: ${describe(plan)}")

            // Whole rack: warm-up once, then take the median of 3 runs.
            runWholeTenBallRack(layout, profile, "rack $rackIndex")
            val wholeRuns = (1..3).map { runWholeTenBallRack(layout, profile, "rack $rackIndex") }
            val wholeTotalMs = medianLong(wholeRuns.map { it.totalMs })
            val wholeMaxAdvanceMs = medianLong(wholeRuns.map { it.maxAdvanceMs })
            val finalWhole = wholeRuns.last()
            val objectBallCount = layout.objectBalls().size
            assertTrue(
                finalWhole.advances <= objectBallCount,
                "rack $rackIndex advanced ${finalWhole.advances} times, exceeding $objectBallCount object balls",
            )

            h1All += h1Ms
            h3All += h3Ms
            h5All += h5Ms
            deepAll += deepMs
            wholeAll += wholeTotalMs
            maxAdvanceAll += wholeMaxAdvanceMs
            if (finalWhole.isRackComplete) completeCount++

            println(
                "benchmark: ten-ball rack $rackIndex (seed $seed): " +
                    "h1=${h1Ms}ms h3=${h3Ms}ms h5=${h5Ms}ms deep=${deepMs}ms " +
                    "whole=${wholeTotalMs}ms (advances=${finalWhole.advances} maxAdvance=${wholeMaxAdvanceMs}ms complete=${finalWhole.isRackComplete})",
            )
        }

        val measured = totalRacks - skipped
        assertTrue(measured > 0, "At least one 10-ball rack had a direct pot on the 1")
        println(
            "benchmark: ten-ball summary ($measured/$totalRacks racks, skipped=$skipped): " +
                "median ms h1=${medianLong(h1All)} h3=${medianLong(h3All)} h5=${medianLong(h5All)} " +
                "deep=${medianLong(deepAll)} whole=${medianLong(wholeAll)} maxAdvance=${medianLong(maxAdvanceAll)} " +
                "complete=$completeCount/$measured",
        )
    }

    /**
     * The stroke solver for a chosen stopping spot, on the ten-ball racks of [reportsTenBallAndFullRackWallTime]: for each
     * rack with a direct pot on the 1, the planner's first shot, and a target 0.30 m from where that shot leaves the cue
     * ball, toward the middle of the table. Prints the table simulations and the median milliseconds of one solve.
     * Timings are printed, not asserted.
     */
    @Test
    fun reportsRestTargetSolveCost() {
        val profile = PlayerProfile()
        val centre = Vec2(table.lengthMeters / 2.0, table.widthMeters / 2.0)
        val simulations = ArrayList<Int>()
        val millis = ArrayList<Long>()
        var skipped = 0
        for (rackIndex in 1..8) {
            val layout = tenBallRack(1000 + rackIndex)
            val step = MultiShotPlanner.planRunout(layout, tenBall, profile, horizonShots = 1).firstOrNull()?.steps?.first()
            if (step == null) {
                skipped++
                continue
            }
            val planned = PlannerScenarios.landing(step)
            val toCentre = centre - planned
            val target = if (toCentre.length() < 1e-6) planned else planned + toCentre.normalized() * 0.30
            var result = RestTargetSolver.solve(layout, tenBall, profile, step, target)
            val ms = medianMillis(5, warmUp = 2) { result = RestTargetSolver.solve(layout, tenBall, profile, step, target) }
            assertTrue(result.candidates.isNotEmpty() && !result.stopped, "rack $rackIndex has a stroke to the spot")
            simulations += result.simulations
            millis += ms
            println(
                "benchmark: rest-target solve, ten-ball rack $rackIndex: ${result.simulations} simulations, ${ms}ms, " +
                    "${result.candidates.size} strokes, best miss ${"%.3f".format(result.candidates.first().missMeters)} m (reachable=${result.reachable})",
            )
        }
        assertTrue(millis.isNotEmpty(), "At least one 10-ball rack had a direct pot on the 1")
        println(
            "benchmark: rest-target solve summary (${millis.size}/8 racks, skipped=$skipped): " +
                "median ${medianLong(simulations.map { it.toLong() })} simulations, median ms per solve=${medianLong(millis)} (max ${millis.max()})",
        )
    }

    /**
     * The run-out chances on the ten-ball racks of [reportsTenBallAndFullRackWallTime]: for each rack the whole-rack plan's
     * nominal chance and position-aware estimate (with the time the estimate takes), and the simulated rate of 100 racks
     * played one thread with each re-planning policy (rate, standard error, time). The summary gives the mean absolute
     * difference between the estimate and each policy's rate, and the policy timings against the 10 s budget.
     * Timings are printed, not asserted.
     */
    @Test
    fun reportsRunoutOddsOnTenBallRacks() {
        val profile = PlayerProfile()
        val diffRank = ArrayList<Double>()
        val diffLookahead = ArrayList<Double>()
        val diffNominalRank = ArrayList<Double>()
        val diffNominalLookahead = ArrayList<Double>()
        val msRank = ArrayList<Long>()
        val msLookahead = ArrayList<Long>()
        val msEstimate = ArrayList<Long>()
        val msPerShotEstimate = ArrayList<Double>()
        var skipped = 0
        // Warm the code (and the JIT) up before anything is timed.
        for (policy in RePlanPolicy.entries) RunoutOdds.simulate(tenBallRack(1001), tenBall, profile, 10, seed = 1L, policy = policy)
        for (rackIndex in 1..8) {
            val layout = tenBallRack(1000 + rackIndex)
            if (MultiShotPlanner.planRunout(layout, tenBall, profile, horizonShots = 1).isEmpty()) {
                skipped++
                continue
            }
            var state = RollingRunoutPlanner.start(layout, tenBall, profile, fullRack = true)
            while (!state.windowComplete) state = RollingRunoutPlanner.extendWindow(state, maxNewSteps = 5)
            val estimateStart = TimeSource.Monotonic.markNow()
            val estimate = RunoutOdds.estimateWindow(state) ?: continue
            val estimateMs = estimateStart.elapsedNow().inWholeMilliseconds
            assertTrue(estimate.positionAware in 0.0..1.0 && estimate.nominal in 0.0..1.0)

            val rankStart = TimeSource.Monotonic.markNow()
            val rank = RunoutOdds.simulate(layout, tenBall, profile, 100, seed = 500L + rackIndex, policy = RePlanPolicy.RANK_SHOTS)
            val rankMs = rankStart.elapsedNow().inWholeMilliseconds
            val lookStart = TimeSource.Monotonic.markNow()
            val look = RunoutOdds.simulate(layout, tenBall, profile, 100, seed = 500L + rackIndex, policy = RePlanPolicy.ONE_SHOT_LOOKAHEAD)
            val lookMs = lookStart.elapsedNow().inWholeMilliseconds
            assertTrue(rank.rate in 0.0..1.0 && look.rate in 0.0..1.0)

            diffRank += abs(estimate.positionAware - rank.rate)
            diffLookahead += abs(estimate.positionAware - look.rate)
            diffNominalRank += abs(estimate.nominal - rank.rate)
            diffNominalLookahead += abs(estimate.nominal - look.rate)
            msRank += rankMs
            msLookahead += lookMs
            msEstimate += estimateMs
            msPerShotEstimate += estimateMs.toDouble() / estimate.shotsCovered
            println(
                "benchmark: run-out odds, ten-ball rack $rackIndex: ${estimate.shotsCovered} shots (whole rack=${estimate.coversWholeRack}) " +
                    "nominal=${"%.3f".format(estimate.nominal)} aware=${"%.3f".format(estimate.positionAware)} (${estimateMs}ms) | " +
                    "rank rate=${"%.2f".format(rank.rate)}+-${"%.2f".format(rank.standardError)} ${rankMs}ms | " +
                    "lookahead rate=${"%.2f".format(look.rate)}+-${"%.2f".format(look.standardError)} ${lookMs}ms",
            )
        }
        val measured = diffRank.size
        assertTrue(measured > 0, "At least one 10-ball rack had a direct pot on the 1")
        println(
            "benchmark: run-out odds summary ($measured/8 racks, skipped=$skipped): mean |aware - rate| rank=${"%.3f".format(diffRank.average())} " +
                "lookahead=${"%.3f".format(diffLookahead.average())}; mean |nominal - rate| rank=${"%.3f".format(diffNominalRank.average())} " +
                "lookahead=${"%.3f".format(diffNominalLookahead.average())}; median ms for 100 trials rank=${medianLong(msRank)} " +
                "lookahead=${medianLong(msLookahead)} (max ${msLookahead.max()}); estimate median ms=${medianLong(msEstimate)} " +
                "(${"%.1f".format(msPerShotEstimate.average())} ms per shot)",
        )
    }

    /**
     * The cost of the plan summary's slower figures on the ten-ball racks of [reportsTenBallAndFullRackWallTime], for the
     * 3-shot window from the table and for the whole-rack plan: the level series (the player's setup profile, here the
     * middle level's), the other two level chances ([RunoutOdds.estimateByLevel] with that series standing in for its
     * level) and one personal series ([PlanEvaluator.evaluate] with a profile that planned nothing, as a fitted profile
     * is), next to the plan's own run-out estimate. Also the other shots at the focus
     * ([RollingRunoutPlanner.candidateShots]) on the 3-shot window, and on two 8-ball tables, where every ball of the
     * group is on offer. Timings are printed, not asserted.
     */
    @Test
    fun reportsLevelChanceCost() {
        val profile = PlayerProfile()
        val fitted = PlayerProfile(aimErrorStdRad = 0.0030, speedAccuracySlope = 0.7)
        val levelProfile = RunoutOdds.levelProfile(ExperienceLevel.INTERMEDIATE)
        val window3 = ArrayList<Long>()
        val window3Estimate = ArrayList<Long>()
        val whole = ArrayList<Long>()
        val wholeEstimate = ArrayList<Long>()
        val wholePerShot = ArrayList<Double>()
        val candidates = ArrayList<Long>()
        val candidateCounts = ArrayList<Long>()
        fun measure(state: RollingPlanState): Pair<Long, Long> {
            val steps = state.window!!.steps
            val estimateMs = medianMillis(3, warmUp = 1) { RunoutOdds.estimateWindow(state)!! }
            val ms = medianMillis(3, warmUp = 1) {
                val levelSeries = PlanEvaluator.evaluate(steps, state.focusLayout, state.focusRules, levelProfile)!!
                RunoutOdds.estimateByLevel(steps, state.focusLayout, state.focusRules, ownSeries = levelSeries)!!
                PlanEvaluator.evaluate(steps, state.focusLayout, state.focusRules, fitted, plannedWith = profile)!!
            }
            return ms to estimateMs
        }
        for (rackIndex in 1..8) {
            val layout = tenBallRack(1000 + rackIndex)
            if (MultiShotPlanner.planRunout(layout, tenBall, profile, horizonShots = 1).isEmpty()) continue
            val three = RollingRunoutPlanner.start(layout, tenBall, profile, horizon = 3)
            val (ms3, est3) = measure(three)
            var full = RollingRunoutPlanner.start(layout, tenBall, profile, fullRack = true)
            while (!full.windowComplete) full = RollingRunoutPlanner.extendWindow(full, maxNewSteps = 5)
            val (msWhole, estWhole) = measure(full)
            val shots = full.window!!.steps.size
            var listed = 0
            val candidateMs = medianMillis(3, warmUp = 1) { listed = RollingRunoutPlanner.candidateShots(three)!!.size }
            window3 += ms3
            window3Estimate += est3
            whole += msWhole
            wholeEstimate += estWhole
            wholePerShot += msWhole.toDouble() / shots
            candidates += candidateMs
            candidateCounts += listed.toLong()
            println(
                "benchmark: level chances, ten-ball rack $rackIndex: 3-shot window ${ms3}ms (estimate ${est3}ms); " +
                    "whole rack ($shots shots) ${msWhole}ms (estimate ${estWhole}ms); other shots $listed in ${candidateMs}ms",
            )
        }
        assertTrue(window3.isNotEmpty(), "At least one 10-ball rack had a direct pot on the 1")
        for ((name, layout, rules) in listOf(
            Triple("eight-ball (5 solids left)", PlannerScenarios.keyBall, solids),
            Triple("open 15-ball table", PlannerScenarios.openFifteen, openEight),
        )) {
            val state = RollingRunoutPlanner.start(layout, rules, profile, horizon = 3)
            var listed = 0
            val quickMs = medianMillis(5, warmUp = 1) { listed = RollingRunoutPlanner.quickCandidateShots(state).size }
            var evaluated = 0
            val fullMs = medianMillis(3, warmUp = 1) { evaluated = RollingRunoutPlanner.candidateShots(state)!!.size }
            println("benchmark: other shots at the focus, $name: $listed listed in ${quickMs}ms, $evaluated evaluated in ${fullMs}ms")
        }
        println(
            "benchmark: level chances summary (${window3.size}/8 racks): level series + two levels + one personal series, " +
                "median ms 3-shot window=${medianLong(window3)} (max ${window3.max()}; plan's own estimate " +
                "${medianLong(window3Estimate)}), whole rack=${medianLong(whole)} (max ${whole.max()}; estimate " +
                "${medianLong(wholeEstimate)}; ${"%.1f".format(wholePerShot.average())} ms per shot); other shots at the " +
                "focus median ${medianLong(candidates)}ms (max ${candidates.max()}, median ${medianLong(candidateCounts)} shots)",
        )
    }

    /**
     * The cost of the safety success: the advisor's own time on a table whose advice is a safety (it now includes the
     * sampled executions), and the sampled executions alone, 32 of them. Timings are printed, not asserted.
     */
    @Test
    fun reportsSafetySuccessCost() {
        val profile = PlayerProfile()
        val r = table.ballRadiusMeters
        val safetyTable = TableLayout(
            table,
            listOf(
                Ball(0, Vec2(1.1747, 0.9394), r), Ball(1, Vec2(1.0221, r + 0.001), r), Ball(9, Vec2(1.0651, 0.5013), r),
            ),
        )
        val advice = FallbackShotAdvisor.advise(safetyTable, nineBall, profile)
        assertTrue(advice != null && advice.kind == FallbackKind.SAFETY && advice.safetySuccess != null)
        val adviceMs = medianMillis(5) { FallbackShotAdvisor.advise(safetyTable, nineBall, profile) }
        val successMs = medianMillis(9) { RunoutOdds.safetySuccess(advice!!, safetyTable, nineBall, profile, seed = 1L) }
        println(
            "benchmark: safety success on a hidden-ball table: advisor median ${adviceMs}ms in all, " +
                "32 sampled executions median ${successMs}ms (${advice!!.safetySuccess})",
        )
    }
}
