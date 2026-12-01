package com.runout.engine

import com.runout.engine.PlannerScenarios.layout
import com.runout.engine.math.Vec2
import com.runout.engine.model.Ball
import com.runout.engine.model.EightBallGroup
import com.runout.engine.model.GameRulesState
import com.runout.engine.model.GameType
import com.runout.engine.model.PlayerProfile
import com.runout.engine.model.PocketId
import com.runout.engine.model.TableLayout
import com.runout.engine.physics.GhostBallAiming
import com.runout.engine.physics.TipOffset
import com.runout.engine.planner.ExecutedOutcome
import com.runout.engine.planner.ExecutionErrorModel
import com.runout.engine.planner.FallbackAdvice
import com.runout.engine.planner.FallbackKind
import com.runout.engine.planner.FallbackShotAdvisor
import com.runout.engine.planner.MultiShotPlanner
import com.runout.engine.planner.PottedBall
import com.runout.engine.planner.RePlanPolicy
import com.runout.engine.planner.RollingRunoutPlanner
import com.runout.engine.planner.RunoutOdds
import com.runout.engine.planner.Stroke
import com.runout.engine.planner.StrokeSampler
import kotlin.math.abs
import kotlin.math.sqrt
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Run-out chance (position-aware estimate and simulated rate), the stroke sampler and the safety success.
 *
 * Every Monte-Carlo test has a fixed seed, so a run is reproducible. The statistical bounds are stated where they are
 * used: a sample standard deviation of `n` normal draws has a standard error of `sigma / sqrt(2 n)` (0.71 % at
 * `n = 10,000`), and a rate of `N` trials one of `sqrt(p (1 - p) / N)` (at most 1.1 % at `N = 2,000`).
 */
class RunoutOddsTest {
    private val nineBall = GameRulesState(GameType.NINE_BALL)
    private val profile = PlayerProfile()
    private val r = PlannerScenarios.r

    /** The cue ball and the 9: a pot to the foot-right pocket of moderate difficulty. */
    private val oneBall: TableLayout = layout(0 to (0.83 to 0.47), 9 to (1.68 to 0.83))

    private val threeBall: TableLayout = layout(0 to (0.80 to 0.87), 1 to (1.71 to 0.76), 2 to (1.20 to 0.30), 9 to (0.36 to 0.49))

    private fun strokeFor(layout: TableLayout, ball: Int, pocket: PocketId, speedMps: Double, tip: TipOffset = TipOffset()): Stroke {
        val cue = assertNotNull(layout.cueBall())
        val target = assertNotNull(layout.ballByNumber(ball))
        val aim = GhostBallAiming.computeAimGeometry(cue, target, layout.table.pockets.first { it.id == pocket }, layout.balls, table = layout.table)
        return Stroke(target, aim, speedMps, tip)
    }

    private fun sd(values: List<Double>): Double {
        val mean = values.average()
        return sqrt(values.sumOf { (it - mean) * (it - mean) } / (values.size - 1))
    }

    // ---------------------------------------------------------------------------------------------
    // Position-aware estimate
    // ---------------------------------------------------------------------------------------------

    @Test
    fun aOneBallRackEstimateIsTheFirstShotsMakeProbability() {
        val plan = MultiShotPlanner.planRunout(oneBall, nineBall, profile, horizonShots = 1).first()
        val make = plan.steps.first().uncertainty.makeProbability
        val estimate = assertNotNull(RunoutOdds.estimate(plan, oneBall, nineBall, profile))
        assertEquals(make, estimate.positionAware, 1e-12)
        assertEquals(make, estimate.nominal, 1e-12)
        assertEquals(listOf(make), estimate.perStep)
        assertTrue(estimate.coversWholeRack, "The 9 is the game ball")
        assertEquals(1, estimate.shotsCovered)
    }

    @Test
    fun theEstimateOfAWindowThatStopsShortSaysSo() {
        val plan = MultiShotPlanner.planRunout(threeBall, nineBall, profile, horizonShots = 1).first()
        val estimate = assertNotNull(RunoutOdds.estimate(plan, threeBall, nineBall, profile))
        assertFalse(estimate.coversWholeRack)
        assertEquals(1, estimate.shotsCovered)
        assertEquals(plan.steps.first().uncertainty.makeProbability, estimate.positionAware, 1e-12)
    }

    /** The cue ball of the 1 scratches at one point of the landing cloud (weight 0.12), and that point counts 0. */
    @Test
    fun aLandingCloudThatPartlyScratchesLowersTheEstimateBelowTheNominalProduct() {
        // The cue ball is moved a few centimetres at a time from where the scratch first showed until the planner's first
        // shot has part of its landing cloud in a pocket: which spot does that depends on the stroke the planner prefers.
        val offsets = listOf(0.0, 0.02, -0.02, 0.04, -0.04, 0.06, -0.06)
        val (two, plan) = assertNotNull(
            offsets.flatMap { dx -> offsets.map { dy -> dx to dy } }.asSequence().map { (dx, dy) ->
                val table = layout(0 to (0.8045 + dx to 0.8692 + dy), 1 to (1.7073 to 0.7637), 9 to (0.3569 to 0.4883))
                table to MultiShotPlanner.planRunout(table, nineBall, profile, horizonShots = 2).first()
            }.firstOrNull { (_, p) -> p.steps.size == 2 && p.steps.first().uncertainty.landingCloudScratched.any { it } },
            "Precondition: a cue-ball spot near the first one where part of the cloud scratches",
        )
        assertEquals(2, plan.steps.size)
        val first = plan.steps.first().uncertainty
        val estimate = assertNotNull(RunoutOdds.estimate(plan, two, nineBall, profile))
        val product = plan.steps.fold(1.0) { acc, step -> acc * step.uncertainty.makeProbability }
        assertEquals(product, estimate.nominal, 1e-12)
        assertTrue(estimate.positionAware < estimate.nominal - 0.05, "aware ${estimate.positionAware} vs nominal ${estimate.nominal}")
        assertEquals(2, estimate.perStep.size)
        assertEquals(first.makeProbability, estimate.perStep[0], 1e-12)
        // The second factor cannot exceed the share of the cloud that does not scratch, whatever the next pot.
        val unscratched = ExecutionErrorModel.SIGMA_WEIGHTS.withIndex().filter { !first.landingCloudScratched[it.index] }.sumOf { it.value }
        assertTrue(estimate.perStep[1] <= unscratched + 1e-12)
        assertTrue(estimate.coversWholeRack, "The 9 is the last ball")
    }

    @Test
    fun aFullRackWindowCoversTheWholeRackAndAStopRequestGivesNoEstimate() {
        var state = RollingRunoutPlanner.start(threeBall, nineBall, profile, fullRack = true)
        while (!state.windowComplete) state = RollingRunoutPlanner.extendWindow(state, maxNewSteps = 5)
        val window = assertNotNull(state.window)
        val estimate = assertNotNull(RunoutOdds.estimateWindow(state))
        assertTrue(estimate.coversWholeRack)
        assertEquals(window.steps.size, estimate.perStep.size)
        assertTrue(estimate.positionAware in 0.0..1.0 && estimate.nominal in 0.0..1.0)
        assertNull(RunoutOdds.estimate(window, threeBall, nineBall, profile, shouldStop = { true }), "A stopped estimate is not partial")
        assertNull(RunoutOdds.estimate(emptyList(), threeBall, nineBall, profile))
        assertEquals(estimate, RunoutOdds.estimateWindow(state), "The estimate is deterministic")
    }

    // ---------------------------------------------------------------------------------------------
    // Stroke sampler
    // ---------------------------------------------------------------------------------------------

    @Test
    fun sampledCueLineAnglesHaveTheConfiguredSpreadAtTheStrokesSpeed() {
        // n = 10,000: the standard error of a sample standard deviation is 0.71 %, so the 3 % band is four of them.
        for (speed in listOf(1.0, 3.0)) {
            val stroke = strokeFor(oneBall, 9, PocketId.FOOT_RIGHT, speed)
            val sigma = ExecutionErrorModel.cueLineErrorStdRad(profile, stroke.aim, speed, stroke.tip, oneBall.table)
            assertEquals(profile.cueLineSpreadAt(speed), sigma, 1e-15, "A centre-ball stroke has the player's spread at its speed")
            val random = Random(42)
            val draws = List(10_000) { StrokeSampler.sampleDetailed(stroke, profile, oneBall.table, random) }
            val errors = draws.map { it.cueLineErrorRad }
            assertEquals(sigma, sd(errors), 0.03 * sigma, "spread at $speed m/s")
            assertTrue(abs(errors.average()) < 4.0 * sigma / sqrt(10_000.0), "no bias")
            // The turn of the played line is the drawn error, exactly.
            for (draw in draws.take(50)) {
                assertEquals(draw.cueLineErrorRad, stroke.aim.aimDirection.angleTo(draw.stroke.aim.aimDirection), 1e-9)
            }
        }
    }

    @Test
    fun aHarderStrokeIsSampledWithAWiderCueLineSpread() {
        val soft = strokeFor(oneBall, 9, PocketId.FOOT_RIGHT, 1.0)
        val hard = strokeFor(oneBall, 9, PocketId.FOOT_RIGHT, 3.0)
        val random = Random(7)
        val softSd = sd(List(4_000) { StrokeSampler.sampleDetailed(soft, profile, oneBall.table, random).cueLineErrorRad })
        val hardSd = sd(List(4_000) { StrokeSampler.sampleDetailed(hard, profile, oneBall.table, random).cueLineErrorRad })
        val expected = profile.cueLineSpreadAt(3.0) / profile.cueLineSpreadAt(1.0)
        // Two sample standard deviations of 4,000 draws each: 1.1 % apiece, so 6 % of the ratio is far outside the noise.
        assertEquals(expected, hardSd / softSd, 0.06 * expected)
        assertTrue(hardSd > softSd)
    }

    @Test
    fun sampledSpeedsAndTipOffsetsHaveTheConfiguredSpread() {
        val stroke = strokeFor(oneBall, 9, PocketId.FOOT_RIGHT, 2.0, TipOffset(sideRatio = 0.30, verticalRatio = 0.20))
        val random = Random(99)
        val draws = List(10_000) { StrokeSampler.sampleDetailed(stroke, profile, oneBall.table, random) }
        val speedFraction = ExecutionErrorModel.speedErrorFraction(profile)
        assertEquals(speedFraction, sd(draws.map { it.speedFactor }), 0.03 * speedFraction)
        assertEquals(1.0, draws.map { it.speedFactor }.average(), 4.0 * speedFraction / sqrt(10_000.0))
        assertEquals(StrokeSampler.TIP_SPREAD_RATIO, sd(draws.map { it.sideTipError }), 0.03 * StrokeSampler.TIP_SPREAD_RATIO)
        assertEquals(StrokeSampler.TIP_SPREAD_RATIO, sd(draws.map { it.verticalTipError }), 0.03 * StrokeSampler.TIP_SPREAD_RATIO)
        for (draw in draws.take(50)) {
            assertEquals(stroke.tip.sideRatio + draw.sideTipError, draw.stroke.tip.sideRatio, 1e-12)
            assertEquals(stroke.tip.verticalRatio + draw.verticalTipError, draw.stroke.tip.verticalRatio, 1e-12)
            assertEquals(stroke.cueSpeedMps * draw.speedFactor, draw.stroke.cueSpeedMps, 1e-12)
        }
        // With side spin the cue-line spread includes the misjudged share of the allowance for it.
        val sigma = ExecutionErrorModel.cueLineErrorStdRad(profile, stroke.aim, 2.0, stroke.tip, oneBall.table)
        assertTrue(sigma > profile.cueLineSpreadAt(2.0))
        assertEquals(sigma, sd(draws.map { it.cueLineErrorRad }), 0.03 * sigma)
    }

    @Test
    fun theSamplerIsDeterministicForASeed() {
        val stroke = strokeFor(oneBall, 9, PocketId.FOOT_RIGHT, 1.5)
        fun draw(seed: Int) = StrokeSampler.sample(stroke, profile, oneBall.table, Random(seed))
        assertEquals(draw(5), draw(5))
        assertTrue(draw(5) != draw(6))
    }

    @Test
    fun aBallOnTheCueLineIsTheFirstContactAndAStrokeThatStopsShortStrikesNothing() {
        val clear = layout(0 to (0.60 to 0.635), 1 to (1.60 to 0.635))
        val blocked = layout(0 to (0.60 to 0.635), 9 to (1.00 to 0.635), 1 to (1.60 to 0.635))
        val stroke = strokeFor(clear, 1, PocketId.FOOT_LEFT, 1.5)

        val outcome = StrokeSampler.simulateExecuted(blocked, nineBall, stroke)
        assertEquals(9, outcome.firstContactBall, "The 9 stands in the way")
        assertFalse(outcome.legalFirstContact, "In nine-ball the lowest ball is the only legal first contact")

        val legal = StrokeSampler.simulateExecuted(clear, nineBall, stroke)
        assertEquals(1, legal.firstContactBall)
        assertTrue(legal.legalFirstContact)

        val short = StrokeSampler.simulateExecuted(clear, nineBall, stroke.copy(cueSpeedMps = 0.05))
        assertNull(short.firstContactBall, "The cue ball stops before the ball")
        assertTrue(short.potted.isEmpty())
    }

    /**
     * A table limit at the nominal stroke's own cushion speed: a sampled stroke that is harder meets a cushion faster
     * than the limit, which is a ball off the table and a foul; one that is softer is not.
     */
    @Test
    fun strokesAboveTheTablesHardShotLimitAreFouls() {
        val fast = strokeFor(oneBall, 9, PocketId.FOOT_RIGHT, 3.0, TipOffset(sideRatio = 0.0, verticalRatio = 0.5))
        val unlimited = StrokeSampler.simulateExecuted(oneBall, nineBall, fast)
        val nominalCushionSpeed = assertNotNull(unlimited.simulation).maxCushionImpactSpeedMps
        assertTrue(nominalCushionSpeed > 0.5, "Precondition: a power stroke meets a cushion hard ($nominalCushionSpeed m/s)")
        assertFalse(unlimited.ballLeavesTable)

        val limited = oneBall.copy(table = oneBall.table.withHardShotLimit(nominalCushionSpeed))
        val random = Random(2024)
        val samples = 400
        var over = 0
        var overButPotted = 0
        repeat(samples) {
            val sample = StrokeSampler.sample(fast, profile, limited.table, random)
            val outcome = StrokeSampler.simulateExecuted(limited, nineBall, sample)
            val speed = assertNotNull(outcome.simulation).maxCushionImpactSpeedMps
            assertEquals(speed > nominalCushionSpeed, outcome.ballLeavesTable)
            val verdict = RunoutOdds.judge(nineBall, limited, outcome)
            if (outcome.ballLeavesTable) {
                over++
                assertFalse(verdict.continues, "A ball off the table is a foul")
                if (outcome.potted.isNotEmpty()) overButPotted++
            }
        }
        // The harder half of the samples: the speed error alone puts about half of the strokes above the nominal one.
        assertTrue(over in (samples / 5)..(samples * 4 / 5), "$over of $samples samples are over the limit")
        assertTrue(overButPotted > 0, "Some of the strokes over the limit would have potted the ball")

        val strict = oneBall.copy(table = oneBall.table.withHardShotLimit(0.4))
        repeat(20) {
            val sample = StrokeSampler.sample(fast, profile, strict.table, random)
            assertTrue(StrokeSampler.simulateExecuted(strict, nineBall, sample).ballLeavesTable)
        }
    }

    // ---------------------------------------------------------------------------------------------
    // Rules of a simulated run
    // ---------------------------------------------------------------------------------------------

    private fun outcome(
        layout: TableLayout,
        first: Int?,
        legal: Boolean = true,
        potted: List<Int> = emptyList(),
        scratch: Boolean = false,
        off: Boolean = false,
    ) = ExecutedOutcome(
        firstContactBall = first,
        legalFirstContact = legal,
        potted = potted.map { PottedBall(it, PocketId.FOOT_LEFT) },
        cueBallScratched = scratch,
        cushionAfterContact = true,
        ballLeavesTable = off,
        resultingLayout = layout,
        simulation = null,
    )

    @Test
    fun aRotationRunGoesOnAfterAnyLegalPotAndEndsWithTheGameBall() {
        val table = layout(0 to (0.6 to 0.6), 1 to (1.0 to 0.6), 2 to (1.4 to 0.6), 9 to (1.8 to 0.6))
        fun judge(o: ExecutedOutcome) = RunoutOdds.judge(nineBall, table, o)
        assertTrue(judge(outcome(table, 1, potted = listOf(1))).continues)
        assertTrue(judge(outcome(table, 1, potted = listOf(2))).continues, "A combination counts")
        assertFalse(judge(outcome(table, 1)).continues, "A miss ends the run")
        assertFalse(judge(outcome(table, 1, potted = listOf(1), scratch = true)).continues)
        assertFalse(judge(outcome(table, 2, legal = false, potted = listOf(2))).continues, "Wrong ball first")
        assertFalse(judge(outcome(table, 1, potted = listOf(1), off = true)).continues, "A ball off the table")
        assertFalse(judge(outcome(table, null)).continues)
        val ends = judge(outcome(table, 1, potted = listOf(1, 9)))
        assertTrue(ends.continues && ends.rackComplete)
        val tenBall = GameRulesState(GameType.TEN_BALL)
        assertFalse(RunoutOdds.judge(tenBall, table, outcome(table, 1, potted = listOf(9))).rackComplete, "The 10 ends a ten-ball rack")
    }

    @Test
    fun anEightBallRunKeepsToTheGroupAndTheEightGoesLast() {
        val balls = listOf(
            Ball(0, Vec2(0.6, 0.6)), Ball(1, Vec2(1.0, 0.6)), Ball(2, Vec2(1.4, 0.6)),
            Ball(8, Vec2(1.8, 0.6)), Ball(9, Vec2(1.8, 0.9)), Ball(10, Vec2(2.0, 0.9)),
        )
        val table = TableLayout(PlannerScenarios.table, balls)
        val solids = GameRulesState(GameType.EIGHT_BALL, EightBallGroup.SOLIDS)
        val open = GameRulesState(GameType.EIGHT_BALL, EightBallGroup.OPEN)

        assertTrue(RunoutOdds.judge(solids, table, outcome(table, 1, potted = listOf(1))).continues)
        assertFalse(RunoutOdds.judge(solids, table, outcome(table, 1, potted = listOf(1, 9))).continues, "The other group's ball dropped")
        assertFalse(RunoutOdds.judge(solids, table, outcome(table, 1, potted = listOf(8))).continues, "The 8 before the group is cleared")
        assertFalse(RunoutOdds.judge(solids, table, outcome(table, 8, legal = false, potted = listOf(8))).continues)

        val assigned = RunoutOdds.judge(open, table, outcome(table, 9, potted = listOf(9)))
        assertTrue(assigned.continues)
        assertEquals(EightBallGroup.STRIPES, assigned.rules.eightBallGroup, "The group of the ball that dropped")
        assertFalse(RunoutOdds.judge(open, table, outcome(table, 1, potted = listOf(1, 9))).continues, "Both groups dropped")

        val clearedTable = TableLayout(PlannerScenarios.table, listOf(balls[0], balls[3], balls[4]))
        val win = RunoutOdds.judge(solids, clearedTable, outcome(clearedTable, 8, potted = listOf(8)))
        assertTrue(win.continues && win.rackComplete, "The 8 is the legal ball once the solids are gone")
        val unset = GameRulesState(GameType.EIGHT_BALL, EightBallGroup.UNSET)
        assertFalse(RunoutOdds.judge(unset, table, outcome(table, 1, potted = listOf(1))).continues)
    }

    // ---------------------------------------------------------------------------------------------
    // Simulated rate
    // ---------------------------------------------------------------------------------------------

    /**
     * One ball, played with the policy that plays the planner's own stroke: the make probability is the analytic chance
     * of the pot (no other ball on the table, and the cue ball does not scratch). With 2,000 trials the standard error
     * is at most 1.1 % and the rate must lie within three of it. The make probability is an entry-window model and the
     * simulation a physical one, so the two are not the same everywhere (see
     * [theMakeModelAndTheSimulationAgreeToAFewPercentOnAverage]); this table is one where they agree.
     */
    @Test
    fun theSimulatedRateOfAOneBallRackIsTheMakeProbabilityWithinThreeStandardErrors() {
        val plan = MultiShotPlanner.planRunout(oneBall, nineBall, profile, horizonShots = 1).first()
        val step = plan.steps.first()
        assertEquals(0.0, step.uncertainty.scratchProbability, 1e-12, "Precondition: the cue ball does not scratch")
        val result = RunoutOdds.simulate(oneBall, nineBall, profile, trials = 2_000, seed = 11L, policy = RePlanPolicy.ONE_SHOT_LOOKAHEAD)
        val make = step.uncertainty.makeProbability
        assertEquals(2_000, result.trialsRun)
        assertEquals(sqrt(make * (1.0 - make) / 2_000), result.standardError, 0.003, "The standard error is that of the rate")
        assertTrue(abs(result.rate - make) <= 3.0 * result.standardError, "rate ${result.rate} vs make $make (se ${result.standardError})")
        assertEquals(listOf(2_000 - result.successes), result.failureShotHistogram, "One ball: every failure is the first shot")
    }

    /**
     * The analytic make probability against the simulated pot rate on 12 random one-ball racks (1,000 trials each): the
     * mean absolute difference is a few percent, not zero, and its bound here is a regression guard rather than a claim
     * of equality.
     */
    @Test
    fun theMakeModelAndTheSimulationAgreeToAFewPercentOnAverage() {
        val random = Random(5)
        var total = 0.0
        var count = 0
        while (count < 12) {
            val cue = Vec2(random.nextDouble(0.3, 2.2), random.nextDouble(0.3, 0.95))
            val ball = Vec2(random.nextDouble(0.3, 2.2), random.nextDouble(0.3, 0.95))
            if (cue.distanceTo(ball) < 0.4) continue
            val rack = layout(0 to (cue.x to cue.y), 9 to (ball.x to ball.y))
            val step = MultiShotPlanner.planRunout(rack, nineBall, profile, horizonShots = 1).firstOrNull()?.steps?.first() ?: continue
            val result = RunoutOdds.simulate(rack, nineBall, profile, 1_000, 3L, RePlanPolicy.ONE_SHOT_LOOKAHEAD)
            total += abs(result.rate - step.uncertainty.makeProbability)
            count++
        }
        val mean = total / count
        println("simulated pot rate against make probability, $count one-ball racks: mean absolute difference $mean")
        assertTrue(mean < 0.15, "mean absolute difference $mean")
    }

    @Test
    fun theSameSeedGivesTheSameResultAndADifferentSeedAnotherOne() {
        for (policy in RePlanPolicy.entries) {
            val trials = if (policy == RePlanPolicy.RANK_SHOTS) 60 else 8
            val a = RunoutOdds.simulate(threeBall, nineBall, profile, trials, seed = 17L, policy = policy)
            val b = RunoutOdds.simulate(threeBall, nineBall, profile, trials, seed = 17L, policy = policy)
            assertEquals(a, b, "$policy")
            assertEquals(trials, a.trialsRun)
            assertFalse(a.stopped)
            assertEquals(trials, a.successes + a.failureShotHistogram.sum())
        }
        val first = RunoutOdds.simulate(threeBall, nineBall, profile, 200, seed = 1L, policy = RePlanPolicy.RANK_SHOTS)
        val second = RunoutOdds.simulate(threeBall, nineBall, profile, 200, seed = 2L, policy = RePlanPolicy.RANK_SHOTS)
        assertTrue(first != second, "Other seeds draw other strokes")
    }

    @Test
    fun consecutiveTrialRangesMergeToTheWholeRun() {
        for ((policy, trials) in listOf(RePlanPolicy.RANK_SHOTS to 100, RePlanPolicy.ONE_SHOT_LOOKAHEAD to 10)) {
            val half = trials / 2
            val whole = RunoutOdds.simulate(threeBall, nineBall, profile, trials, seed = 31L, policy = policy)
            val low = RunoutOdds.simulateRange(threeBall, nineBall, profile, 0, half, 31L, policy)
            val high = RunoutOdds.simulateRange(threeBall, nineBall, profile, half, trials, 31L, policy)
            assertEquals(whole, low + high, "$policy")
            assertEquals(half, low.trialsRun)
            assertEquals(whole.rate, (low + high).rate)
        }
    }

    @Test
    fun aStopRequestEndsTheRunWithTheTrialsPlayedSoFar() {
        for (policy in RePlanPolicy.entries) {
            var polls = 0
            var lastProgress = 0
            // A lookahead plan polls a few hundred times; the limits fall inside the run, in the middle of a trial.
            val limit = if (policy == RePlanPolicy.RANK_SHOTS) 150 else 2_500
            val result = RunoutOdds.simulate(
                threeBall, nineBall, profile, trials = 500, seed = 4L, policy = policy,
                shouldStop = { ++polls > limit },
                onProgress = { done -> lastProgress = done },
            )
            assertTrue(result.stopped, "$policy")
            assertTrue(result.trialsRun in 1 until 500, "$policy ran ${result.trialsRun} trials")
            assertEquals(result.trialsRun, lastProgress, "Progress counts the finished trials; an interrupted one is dropped")
            assertEquals(result.trialsRun, result.successes + result.failureShotHistogram.sum())
        }
        var done = 0
        val afterThree = RunoutOdds.simulate(
            threeBall, nineBall, profile, trials = 500, seed = 4L, policy = RePlanPolicy.RANK_SHOTS,
            shouldStop = { done >= 3 }, onProgress = { done = it },
        )
        assertTrue(afterThree.stopped)
        assertEquals(3, afterThree.trialsRun, "The three trials that finished are kept, the fourth is not started")
        val immediately = RunoutOdds.simulate(threeBall, nineBall, profile, 10, seed = 1L, shouldStop = { true })
        assertTrue(immediately.stopped)
        assertEquals(0, immediately.trialsRun)
        assertEquals(0.0, immediately.rate)
        assertEquals(0.0, immediately.standardError)
    }

    @Test
    fun progressIsReportedAfterEveryTrial() {
        val seen = ArrayList<Int>()
        RunoutOdds.simulate(threeBall, nineBall, profile, trials = 12, seed = 9L, policy = RePlanPolicy.RANK_SHOTS, onProgress = { seen += it })
        assertEquals((1..12).toList(), seen)
    }

    @Test
    fun aRackWithNoLegalBallFailsAtTheFirstShot() {
        val unset = GameRulesState(GameType.EIGHT_BALL, EightBallGroup.UNSET)
        val result = RunoutOdds.simulate(threeBall, unset, profile, trials = 5, seed = 1L)
        assertEquals(0, result.successes)
        assertEquals(5, result.failureShotHistogram[0])
    }

    @Test
    fun anEightBallRackIsPlayedToTheEightOrAFoul() {
        val rack = TableLayout(
            PlannerScenarios.table,
            listOf(Ball(0, Vec2(0.70, 0.55)), Ball(1, Vec2(1.60, 0.80)), Ball(8, Vec2(1.10, 0.35)), Ball(9, Vec2(2.10, 0.50))),
        )
        val result = RunoutOdds.simulate(
            rack, GameRulesState(GameType.EIGHT_BALL, EightBallGroup.SOLIDS), profile, trials = 60, seed = 2L, policy = RePlanPolicy.RANK_SHOTS,
        )
        assertEquals(60, result.trialsRun)
        assertEquals(60, result.successes + result.failureShotHistogram.sum())
        assertTrue(result.successes > 0, "A two-shot run-out is made now and then")
    }

    // ---------------------------------------------------------------------------------------------
    // Safety success
    // ---------------------------------------------------------------------------------------------

    /**
     * Ball 1 lies on the left long cushion with a blocker, the 9, standing between the cue ball and the 1's pots. The
     * advisor's safety there leaves the 1 hidden from every pocket.
     */
    private val hiddenBehindBlocker: TableLayout = layout(0 to (1.1747 to 0.9394), 1 to (1.0221 to r + 0.001), 9 to (1.0651 to 0.5013))

    /** The same table without the blocker: the same stroke now leaves the 1 open to a pot. */
    private val withoutBlocker: TableLayout = layout(0 to (1.1747 to 0.9394), 1 to (1.0221 to r + 0.001))

    /** A table typed from a photo whose advice is a combination, not a safety. */
    private val photoNoPot: TableLayout = layout(
        0 to (1.9110 to 0.0905), 2 to (2.3144 to 1.1407), 3 to (2.4775 to 1.2216), 4 to (2.0251 to 0.2145),
        5 to (2.4734 to 0.3367), 6 to (2.3695 to 0.3696), 7 to (1.7781 to 0.8171), 8 to (0.5870 to 1.0030), 9 to (1.6620 to 0.5606),
    )

    private fun safetyAdvice(): FallbackAdvice {
        val advice = assertNotNull(FallbackShotAdvisor.advise(hiddenBehindBlocker, nineBall, profile))
        assertEquals(FallbackKind.SAFETY, advice.kind)
        return advice
    }

    @Test
    fun safetySuccessIsBetweenZeroAndOneNeverAboveTheLegalHitShareAndStable() {
        val advice = safetyAdvice()
        for (rack in listOf(hiddenBehindBlocker, withoutBlocker)) {
            val result = RunoutOdds.safetySuccess(advice, rack, nineBall, profile, seed = 3L)
            assertEquals(32, result.samplesRun)
            assertFalse(result.stopped)
            assertTrue(result.successRate in 0.0..1.0 && result.legalRate in 0.0..1.0)
            assertTrue(result.successRate <= result.legalRate + 1e-12)
            assertEquals(result, RunoutOdds.safetySuccess(advice, rack, nineBall, profile, seed = 3L), "A fixed seed gives a stable number")
        }
        val stopped = RunoutOdds.safetySuccess(advice, hiddenBehindBlocker, nineBall, profile, seed = 3L, shouldStop = { true })
        assertTrue(stopped.stopped)
        assertEquals(0, stopped.samplesRun)
    }

    @Test
    fun aSafetyThatHidesTheBallBehindABlockerScoresHigherThanOneThatLeavesAnOpenPot() {
        val advice = safetyAdvice()
        val hidden = RunoutOdds.safetySuccess(advice, hiddenBehindBlocker, nineBall, profile, seed = 3L)
        val open = RunoutOdds.safetySuccess(advice, withoutBlocker, nineBall, profile, seed = 3L)
        println("safety success, hidden behind the blocker: $hidden; the same stroke without the blocker: $open")
        assertTrue(hidden.successRate > open.successRate + 0.3, "hidden ${hidden.successRate} vs open ${open.successRate}")
        assertTrue(hidden.legalRate >= 0.9 && open.legalRate >= 0.9, "Both are legal hits")
    }

    @Test
    fun theAdvisorFillsTheSafetySuccessForASafetyOnly() {
        val advice = safetyAdvice()
        val filled = assertNotNull(advice.safetySuccess)
        assertEquals(filled, RunoutOdds.safetySuccess(advice, hiddenBehindBlocker, nineBall, profile, seed = 7_121L), "The advisor's seed is fixed")
        assertEquals(filled, assertNotNull(FallbackShotAdvisor.advise(hiddenBehindBlocker, nineBall, profile)).safetySuccess)

        val combination = assertNotNull(FallbackShotAdvisor.advise(photoNoPot, nineBall, profile))
        assertEquals(FallbackKind.COMBINATION, combination.kind)
        assertNull(combination.safetySuccess)
        assertFailsWith<IllegalArgumentException> { RunoutOdds.safetySuccess(combination, photoNoPot, nineBall, profile, seed = 1L) }
    }

    @Test
    fun aSafetyWhoseStrokeIsOverTheTablesLimitIsNeverALegalHit() {
        val advice = safetyAdvice()
        val limited = hiddenBehindBlocker.copy(table = hiddenBehindBlocker.table.withHardShotLimit(0.31))
        val result = RunoutOdds.safetySuccess(advice, limited, nineBall, profile, seed = 3L)
        assertEquals(0.0, result.legalRate, 1e-12, "A ball meeting a cushion faster than 0.31 m/s is a foul on every sample")
        assertEquals(0.0, result.successRate, 1e-12)
    }
}
