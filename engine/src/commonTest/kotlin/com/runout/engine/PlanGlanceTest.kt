package com.runout.engine

import com.runout.engine.PlannerScenarios.layout
import com.runout.engine.math.Vec2
import com.runout.engine.model.Ball
import com.runout.engine.model.EightBallGroup
import com.runout.engine.model.ExperienceLevel
import com.runout.engine.model.GameRulesState
import com.runout.engine.model.GameType
import com.runout.engine.model.PlayerProfile
import com.runout.engine.model.PocketId
import com.runout.engine.model.ShaftType
import com.runout.engine.model.TableLayout
import com.runout.engine.physics.PocketEntry
import com.runout.engine.physics.TipOffset
import com.runout.engine.planner.ExecutionErrorModel
import com.runout.engine.planner.MultiShotPlanner
import com.runout.engine.planner.PlanEvaluator
import com.runout.engine.planner.PlanGlance
import com.runout.engine.planner.RollingRunoutPlanner
import com.runout.engine.planner.RunoutOdds
import com.runout.engine.planner.ShotUncertaintyResult
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * The figures of the plan summary: the position chance of a shot (cue-ball control), a plan played again with another
 * profile, the run-out chance of each skill level, the per-shot averages and the other shots on offer at the focus.
 */
class PlanGlanceTest {
    private val table = PlannerScenarios.table
    private val r = PlannerScenarios.r
    private val nineBall = GameRulesState(GameType.NINE_BALL)
    private val solids = GameRulesState(GameType.EIGHT_BALL, EightBallGroup.SOLIDS)
    private val openEight = GameRulesState(GameType.EIGHT_BALL, EightBallGroup.OPEN)
    private val profile = PlayerProfile()
    private val weights = ExecutionErrorModel.SIGMA_WEIGHTS

    /** Tables and rules the planner has a plan for, over the three games' rules. */
    private val racks: List<Pair<TableLayout, GameRulesState>> = listOf(
        PlannerScenarios.openThree to nineBall,
        PlannerScenarios.naturalAngle to nineBall,
        PlannerScenarios.rightSide to nineBall,
        PlannerScenarios.photoOne to nineBall,
        PlannerScenarios.keyBall to solids,
        PlannerScenarios.stopShot to nineBall,
    )

    private fun plan(layout: TableLayout, rules: GameRulesState, horizon: Int = 3, player: PlayerProfile = profile) =
        assertNotNull(MultiShotPlanner.planRunout(layout, rules, player, horizonShots = horizon).firstOrNull(), "a plan")

    // ---------------------------------------------------------------------------------------------
    // Position chance
    // ---------------------------------------------------------------------------------------------

    /** The centre of the next-shot cache cell `(col, row)` of the planner (48 x 24 cells over the table). */
    private fun cellCentre(col: Int, row: Int) =
        Vec2((col + 0.5) * table.lengthMeters / 48, (row + 0.5) * table.widthMeters / 24)

    /** A table after a shot: the cue ball at [cue] and the 9 a fair pot into the foot-right corner. */
    private fun after(cue: Vec2): TableLayout = TableLayout(
        table,
        listOf(Ball(0, cue, r), Ball(9, Vec2(2.20, 1.00), r)),
    )

    /** A real execution-error result, to copy with a hand-made landing cloud. */
    private val someUncertainty: ShotUncertaintyResult by lazy {
        plan(PlannerScenarios.openThree, nineBall, horizon = 1).steps.first().uncertainty
    }

    private fun cloud(points: List<Vec2>, scratched: List<Boolean>): ShotUncertaintyResult =
        someUncertainty.copy(landingCloud = points, landingCloudScratched = scratched)

    /**
     * Every point of the cloud that stays in the nominal landing's cell keeps the next pot exactly, and every scratching
     * point loses it: the position chance is the weight of the first, the hold is 1 and the expected next make is the
     * nominal one.
     */
    @Test
    fun thePositionChanceIsTheWeightOfTheCloudThatHoldsTheNextPot() {
        val nominal = cellCentre(30, 11)
        val near = listOf(Vec2(0.0, 0.0), Vec2(0.01, 0.0), Vec2(-0.01, 0.0), Vec2(0.0, 0.01), Vec2(0.0, -0.01))
            .map { nominal + it }
        val far = List(4) { Vec2(0.5 + 0.1 * it, 0.3) }
        val scratched = listOf(false, false, false, true, false, true, true, true, true)
        val layout = after(nominal)
        val probe = MultiShotPlanner.PositionProbe(profile, PocketEntry.Cache.shared(table))
        val figures = assertNotNull(probe.figures(cloud(near + far, scratched), layout, listOf(layout.ballByNumber(9)!!)))
        assertTrue(figures.nominalNext > 0.0, "the 9 is a pot from the landing")
        assertEquals(9, figures.nextBallNumber)
        // Points 0, 1, 2 and 4 hold; point 3 and the four far points scratch.
        assertEquals(weights[0] + weights[1] + weights[2] + weights[4], figures.positionChance, 1e-12)
        assertEquals(figures.nominalNext, figures.expectedNext, 1e-12)
        assertEquals(1.0, figures.hold, 1e-12)
    }

    /**
     * With the next-shot value of each landing point known (each read from a one-point cloud), the position chance is the
     * weight of the points that do not scratch and keep at least 80 % of the nominal value, and the expected next make
     * is the weighted mean over the points that do not scratch.
     */
    @Test
    fun aPointHoldsPositionWhenItKeepsEightyPercentOfTheNextPot() {
        val nominal = cellCentre(30, 11)
        val points = listOf(nominal) + List(8) { k -> nominal + Vec2(-0.03 * (k + 1) * (k + 1), 0.06 * ((k % 3) - 1)) }
        val scratched = listOf(false, false, false, false, false, false, false, true, false)
        val probe = MultiShotPlanner.PositionProbe(profile, PocketEntry.Cache.shared(table))
        fun valueAt(p: Vec2): Double {
            val layout = after(p)
            return probe.figures(cloud(listOf(p), listOf(false)), layout, listOf(layout.ballByNumber(9)!!))!!.nominalNext
        }
        val values = points.map(::valueAt)
        val q0 = values[0]
        assertTrue(q0 > 0.0)
        val expectedChance = points.indices.filter { !scratched[it] && values[it] >= 0.8 * q0 }.sumOf { weights[it] }
        val held = points.indices.filter { !scratched[it] }
        val expectedNext = held.sumOf { weights[it] * values[it] } / held.sumOf { weights[it] }
        val layout = after(nominal)
        val figures = assertNotNull(probe.figures(cloud(points, scratched), layout, listOf(layout.ballByNumber(9)!!)))
        assertEquals(expectedChance, figures.positionChance, 1e-12)
        assertEquals(expectedNext, figures.expectedNext, 1e-12)
        assertTrue(values.any { it < 0.8 * q0 } && values.drop(1).any { it >= 0.8 * q0 }, "the fixture tests both sides of the bar: $values")
    }

    @Test
    fun aLandingWithNoNextPotHasNoPositionToHold() {
        val nominal = cellCentre(30, 11)
        val probe = MultiShotPlanner.PositionProbe(profile, PocketEntry.Cache.shared(table))
        val figures = assertNotNull(probe.figures(cloud(List(9) { nominal }, List(9) { false }), after(nominal), emptyList()))
        assertEquals(0.0, figures.nominalNext)
        assertEquals(0.0, figures.positionChance)
        assertEquals(1.0, figures.hold)
    }

    /**
     * On every planned step the position chance is there exactly when the old position figure is, lies in `0..1`, is at
     * most the chance of not scratching, and comes with the next-shot figures; on the last ball of the rack it is `null`.
     */
    @Test
    fun everyPlannedStepCarriesItsPositionChanceAndNextShotFigures() {
        for ((layout, rules) in racks) {
            for (plan in MultiShotPlanner.planRunout(layout, rules, profile, horizonShots = 3)) {
                for (step in plan.steps) {
                    val why = "${PlannerScenarios.describe(plan)} step ${step.stepNumber}"
                    assertEquals(step.positionSuccessProbability == null, step.positionChance == null, why)
                    val chance = step.positionChance ?: continue
                    assertTrue(chance in 0.0..1.0, why)
                    assertTrue(chance <= 1.0 - step.uncertainty.scratchProbability + 1e-12, why)
                    val nominal = assertNotNull(step.nominalNextMake, why)
                    val expected = assertNotNull(step.expectedNextMake, why)
                    if (nominal > 0.0) assertNotNull(step.nextBallNumber, why)
                    assertEquals(step.positionHoldProbability, if (nominal > 1e-6) minOf(1.0, expected / nominal) else 1.0, 1e-12, why)
                }
            }
        }
        val last = plan(layout(0 to (0.83 to 0.47), 9 to (1.68 to 0.83)), nineBall, horizon = 1).steps.single()
        assertNull(last.positionChance)
        assertNull(last.nextBallNumber)
    }

    // ---------------------------------------------------------------------------------------------
    // Pot window figures
    // ---------------------------------------------------------------------------------------------

    @Test
    fun aPlannedStepCarriesItsPotWindow() {
        for ((layout, rules) in racks) {
            val step = plan(layout, rules).steps.first()
            val why = PlannerScenarios.describe(step)
            val window = assertNotNull(step.pocketWindowRad, why)
            assertTrue(window > 0.0, why)
            val low = assertNotNull(step.aimMarginLowRad, why)
            val high = assertNotNull(step.aimMarginHighRad, why)
            assertTrue(low <= 0.0 && high >= 0.0 && high > low, why)
            val share = assertNotNull(step.windowShadowShare, why)
            assertTrue(share in 0.0..1.0, why)
            assertEquals(share > 0.0, step.shadowingBallNumbers.isNotEmpty(), why)
        }
    }

    /**
     * A ball beside the pot line near the pocket covers part of the window; the same pot without it is clear. The ball is
     * moved out from the pot line until the pot is playable and the ball still casts a shadow on the window.
     */
    @Test
    fun aBallBesideThePotLineShadowsPartOfTheWindow() {
        val cue = Ball(0, Vec2(1.60, 0.80), r)
        val target = Ball(1, Vec2(2.10, 1.00), r)
        val pocket = table.pockets.first { it.id == PocketId.FOOT_RIGHT }
        fun figures(balls: List<Ball>): ExecutionErrorModel.PotWindowFigures? {
            val tableLayout = TableLayout(table, balls)
            val aim = MultiShotPlanner.playableAim(tableLayout, cue, target, pocket) ?: return null
            return ExecutionErrorModel.potWindowFigures(table, target, r, pocket, aim, 2.0, TipOffset(), balls)
        }
        val clear = assertNotNull(figures(listOf(cue, target)))
        assertEquals(0.0, clear.windowShadowShare)
        assertTrue(clear.shadowingBallNumbers.isEmpty())
        val line = (pocket.holeCenter - target.position).normalized()
        val side = Vec2(-line.y, line.x)
        val partial = (0..60).asSequence()
            .map { k -> target.position + line * 0.20 + side * (1.6 * r + 0.001 * k) }
            .mapNotNull { at -> figures(listOf(cue, target, Ball(5, at, r))) }
            .firstOrNull { it.windowShadowShare > 0.0 && it.windowShadowShare < 1.0 }
        val blocked = assertNotNull(partial, "a ball beside the line casts a partial shadow somewhere")
        assertEquals(listOf(5), blocked.shadowingBallNumbers)
        assertEquals(clear.pocketWindowRad, blocked.pocketWindowRad, 1e-12)
    }

    // ---------------------------------------------------------------------------------------------
    // Plan played with another profile
    // ---------------------------------------------------------------------------------------------

    /** Played again with the profile that planned it, a plan gives back its own figures and its own run-out estimate. */
    @Test
    fun aPlanPlayedAgainWithItsOwnProfileGivesBackItsFigures() {
        for ((layout, rules) in racks) {
            val plan = plan(layout, rules)
            val series = assertNotNull(PlanEvaluator.evaluate(plan.steps, layout, rules, profile))
            val estimate = assertNotNull(RunoutOdds.estimate(plan, layout, rules, profile))
            assertEquals(plan.steps.size, series.steps.size)
            for ((step, figures) in plan.steps.zip(series.steps)) {
                assertEquals(step.uncertainty.makeProbability, figures.makeProbability, 1e-12)
                assertEquals(step.positionChance, figures.positionChance)
                assertEquals(step.uncertainty.scratchProbability, figures.scratchProbability, 1e-12)
            }
            assertEquals(estimate.positionAware, series.runoutChance, 1e-12)
            // Told the plan's profile, nothing is played again and the plan's own estimate is used.
            val same = assertNotNull(PlanEvaluator.evaluate(plan.steps, layout, rules, profile, plannedWith = profile, planEstimate = estimate))
            assertEquals(series.steps, same.steps)
            assertEquals(estimate, same.estimate)
        }
    }

    /** A steadier player makes the same stroke at least as often, and its landing cloud is no wider. */
    @Test
    fun aSteadierProfileMakesTheSameStrokesMoreOften() {
        val beginner = RunoutOdds.levelProfile(ExperienceLevel.BEGINNER)
        val advanced = RunoutOdds.levelProfile(ExperienceLevel.ADVANCED)
        for ((layout, rules) in racks) {
            val plan = plan(layout, rules)
            val low = assertNotNull(PlanEvaluator.evaluate(plan.steps, layout, rules, beginner))
            val high = assertNotNull(PlanEvaluator.evaluate(plan.steps, layout, rules, advanced))
            for ((b, a) in low.steps.zip(high.steps)) {
                assertTrue(a.makeProbability >= b.makeProbability - 1e-9, "step ${a.stepNumber}: ${a.makeProbability} < ${b.makeProbability}")
            }
            assertEquals(plan.steps.map { it.stepNumber }, low.steps.map { it.stepNumber })
        }
    }

    @Test
    fun anInterruptedEvaluationIsNullNeverPartial() {
        val (layout, rules) = racks[3]
        val plan = plan(layout, rules)
        val other = RunoutOdds.levelProfile(ExperienceLevel.BEGINNER)
        assertNull(PlanEvaluator.evaluate(plan.steps, layout, rules, other, shouldStop = { true }))
        var total = 0
        assertNotNull(PlanEvaluator.evaluate(plan.steps, layout, rules, other, shouldStop = { total++; false }))
        assertTrue(total > 3, "polled through the run ($total)")
        for (allowed in listOf(1, 2, total / 2, total - 1)) {
            var polls = 0
            val result = PlanEvaluator.evaluate(plan.steps, layout, rules, other, shouldStop = { ++polls > allowed })
            assertNull(result, "stopped after $allowed of $total polls")
        }
        assertNull(PlanEvaluator.evaluate(emptyList(), layout, rules, other))
    }

    // ---------------------------------------------------------------------------------------------
    // Level chances
    // ---------------------------------------------------------------------------------------------

    /**
     * On several racks a better level never has a lower run-out chance on the same plan, the levels' own estimates before
     * any ordering is applied are printed, and the likely level is the lowest one at 50 % or more.
     */
    @Test
    fun aBetterLevelNeverHasALowerChanceOnTheSamePlan() {
        var outOfOrder = 0
        var largest = 0.0
        val report = StringBuilder("level chances (raw B/I/A):")
        for ((layout, rules) in racks) {
            val plan = plan(layout, rules)
            val raw = assertNotNull(RunoutOdds.rawEstimateByLevel(plan.steps, layout, rules))
            val chances = assertNotNull(RunoutOdds.estimateByLevel(plan.steps, layout, rules))
            val b = chances.getValue(ExperienceLevel.BEGINNER)
            val i = chances.getValue(ExperienceLevel.INTERMEDIATE)
            val a = chances.getValue(ExperienceLevel.ADVANCED)
            assertTrue(b <= i && i <= a, "monotone: $chances")
            assertEquals(raw.getValue(ExperienceLevel.INTERMEDIATE), i, 0.0, "the middle level keeps its own chance")
            val rb = raw.getValue(ExperienceLevel.BEGINNER)
            val ri = raw.getValue(ExperienceLevel.INTERMEDIATE)
            val ra = raw.getValue(ExperienceLevel.ADVANCED)
            if (rb > ri || ri > ra) outOfOrder++
            largest = maxOf(largest, rb - ri, ri - ra)
            report.append(" ${f3(rb)}/${f3(ri)}/${f3(ra)};")
            val likely = RunoutOdds.likelyLevel(chances)
            val expected = ExperienceLevel.entries.firstOrNull { chances.getValue(it) >= 0.5 }
            assertEquals(expected, likely)
        }
        println("$report out of order before ordering: $outOfOrder of ${racks.size}, largest step back ${f3(largest)}")
        assertTrue(largest < 0.05, "the levels' own estimates are nearly in order (largest step back $largest)")
    }

    /** The player's own level series stands in for its level, so the level chances and the level series agree. */
    @Test
    fun thePlayersOwnLevelUsesTheLevelSeries() {
        val (layout, rules) = racks[1]
        val plan = plan(layout, rules)
        val setup = PlayerProfile.fromQuestionnaire(ExperienceLevel.ADVANCED, ShaftType.LOW_DEFLECTION, 5, 4)
        val levelSeries = assertNotNull(PlanEvaluator.evaluate(plan.steps, layout, rules, setup))
        val chances = assertNotNull(RunoutOdds.estimateByLevel(plan.steps, layout, rules, ownSeries = levelSeries))
        assertEquals(levelSeries.runoutChance, chances.getValue(ExperienceLevel.ADVANCED), 0.0)
        assertTrue(chances.getValue(ExperienceLevel.INTERMEDIATE) <= chances.getValue(ExperienceLevel.ADVANCED))
    }

    @Test
    fun theOrderingKeepsTheAnchorAndOnlyMovesWhatIsOutOfOrder() {
        val b = ExperienceLevel.BEGINNER
        val i = ExperienceLevel.INTERMEDIATE
        val a = ExperienceLevel.ADVANCED
        val inOrder = mapOf(b to 0.2, i to 0.5, a to 0.8)
        assertEquals(inOrder, RunoutOdds.monotoneByLevel(inOrder, i))
        assertEquals(mapOf(b to 0.5, i to 0.5, a to 0.8), RunoutOdds.monotoneByLevel(mapOf(b to 0.52, i to 0.5, a to 0.8), i))
        assertEquals(mapOf(b to 0.2, i to 0.5, a to 0.5), RunoutOdds.monotoneByLevel(mapOf(b to 0.2, i to 0.5, a to 0.49), i))
        assertEquals(mapOf(b to 0.2, i to 0.3, a to 0.3), RunoutOdds.monotoneByLevel(mapOf(b to 0.2, i to 0.4, a to 0.3), a))
    }

    @Test
    fun theLikelyLevelIsTheLowestAtHalfOrMore() {
        val b = ExperienceLevel.BEGINNER
        val i = ExperienceLevel.INTERMEDIATE
        val a = ExperienceLevel.ADVANCED
        assertEquals(b, RunoutOdds.likelyLevel(mapOf(b to 0.5, i to 0.7, a to 0.9)))
        assertEquals(i, RunoutOdds.likelyLevel(mapOf(b to 0.18, i to 0.52, a to 0.81)))
        assertEquals(a, RunoutOdds.likelyLevel(mapOf(b to 0.1, i to 0.4999, a to 0.5)))
        assertNull(RunoutOdds.likelyLevel(mapOf(b to 0.1, i to 0.2, a to 0.49)))
    }

    @Test
    fun anInterruptedLevelEstimateIsNull() {
        val (layout, rules) = racks[0]
        val plan = plan(layout, rules)
        assertNull(RunoutOdds.estimateByLevel(plan.steps, layout, rules, shouldStop = { true }))
        var polls = 0
        assertNull(RunoutOdds.estimateByLevel(plan.steps, layout, rules, shouldStop = { ++polls > 6 }))
        assertNull(RunoutOdds.estimateByLevel(emptyList(), layout, rules))
    }

    // ---------------------------------------------------------------------------------------------
    // Averages
    // ---------------------------------------------------------------------------------------------

    @Test
    fun theAveragesOfAHandBuiltPlan() {
        val glance = PlanGlance.of(
            makes = listOf(0.90, 0.80, 0.70),
            positions = listOf(0.60, 0.50, null),
            levelRunoutChance = 0.42,
            coversWholeRack = true,
            levelChances = mapOf(ExperienceLevel.BEGINNER to 0.18, ExperienceLevel.INTERMEDIATE to 0.42, ExperienceLevel.ADVANCED to 0.71),
        )
        assertEquals(3, glance.shotsCounted)
        assertEquals(0.80, glance.level.averageMake!!, 1e-12)
        assertEquals(0.55, glance.level.averagePosition!!, 1e-12)
        assertEquals(2, glance.level.positionShots)
        assertEquals(0.42, glance.level.runoutChance)
        assertEquals(ExperienceLevel.ADVANCED, glance.likelyLevel)
        assertFalse(glance.lastBallOnly)
    }

    /** A window that stops short of the end of the rack: its last shot has a position, and it counts. */
    @Test
    fun theLastShotOfAWindowThatStopsShortCountsItsPosition() {
        val glance = PlanGlance.of(makes = listOf(0.9, 0.6), positions = listOf(0.8, 0.4), coversWholeRack = false)
        assertEquals(0.6, glance.level.averagePosition!!, 1e-12)
        assertEquals(2, glance.level.positionShots)
        assertNull(glance.likelyLevel, "level chances not worked out yet")
    }

    @Test
    fun onlyTheLastBallLeftHasNoAveragePosition() {
        val glance = PlanGlance.of(makes = listOf(0.87), positions = listOf(null), levelRunoutChance = 0.87, coversWholeRack = true)
        assertTrue(glance.lastBallOnly)
        assertNull(glance.level.averagePosition)
        assertEquals(0, glance.level.positionShots)
        assertEquals(0.87, glance.level.averageMake!!, 1e-12)
    }

    /** The glance of a real plan, from its level series and a player's own series of the same shots. */
    @Test
    fun theGlanceOfAPlanAveragesItsSeries() {
        val (layout, rules) = racks[3]
        val plan = plan(layout, rules)
        val level = assertNotNull(PlanEvaluator.evaluate(plan.steps, layout, rules, profile, plannedWith = profile))
        val you = assertNotNull(PlanEvaluator.evaluate(plan.steps, layout, rules, RunoutOdds.levelProfile(ExperienceLevel.BEGINNER)))
        val chances = assertNotNull(RunoutOdds.estimateByLevel(plan.steps, layout, rules))
        val glance = PlanGlance.of(level, you, chances)
        assertEquals(plan.steps.size, glance.shotsCounted)
        assertEquals(plan.steps.map { it.uncertainty.makeProbability }.average(), glance.level.averageMake!!, 1e-12)
        val positions = plan.steps.mapNotNull { it.positionChance }
        assertEquals(if (positions.isEmpty()) null else positions.average(), glance.level.averagePosition)
        assertEquals(level.runoutChance, glance.level.runoutChance)
        assertEquals(you.runoutChance, glance.you?.runoutChance)
        assertEquals(RunoutOdds.likelyLevel(chances), glance.likelyLevel)
    }

    // ---------------------------------------------------------------------------------------------
    // Other shots at the focus
    // ---------------------------------------------------------------------------------------------

    @Test
    fun theOtherShotsAreThoseTheRulesAllow() {
        // Nine-ball: the lowest ball only, so the choice is a pocket.
        val nine = RollingRunoutPlanner.start(PlannerScenarios.photoOne, nineBall, profile, horizon = 1)
        val nineShots = RollingRunoutPlanner.quickCandidateShots(nine)
        assertTrue(nineShots.isNotEmpty())
        assertTrue(nineShots.all { it.targetBallNumber == 2 }, "only the 2: $nineShots")
        // Eight-ball, solids: solids only, never the 8 while a solid is left.
        val eight = RollingRunoutPlanner.start(PlannerScenarios.keyBall, solids, profile, horizon = 1)
        val eightShots = RollingRunoutPlanner.quickCandidateShots(eight)
        assertTrue(eightShots.isNotEmpty())
        assertTrue(eightShots.all { it.targetBallNumber in 1..7 }, "solids only: $eightShots")
        // Open table: any group ball, never the 8.
        val open = RollingRunoutPlanner.start(PlannerScenarios.openFifteen, openEight, profile, horizon = 1)
        val openShots = RollingRunoutPlanner.quickCandidateShots(open)
        assertTrue(openShots.isNotEmpty())
        assertTrue(openShots.none { it.targetBallNumber == 8 })
        assertTrue(openShots.any { it.targetBallNumber in 1..7 } && openShots.any { it.targetBallNumber in 9..15 })
        // Group cleared: only the 8.
        val eightOnly = layout(0 to (1.50 to 0.70), 8 to (2.10 to 0.30), 10 to (2.30 to 1.05))
        val last = RollingRunoutPlanner.start(eightOnly, solids, profile, horizon = 1)
        assertTrue(RollingRunoutPlanner.quickCandidateShots(last).all { it.targetBallNumber == 8 })
        // Every candidate has a make chance above 0, and one pocket asked for means only that pocket.
        for (shots in listOf(nineShots, eightShots, openShots)) assertTrue(shots.all { it.makeProbability > 0.0 })
        val pocket = eightShots.first().pocketId
        assertTrue(RollingRunoutPlanner.quickCandidateShots(eight, pocket).all { it.pocketId == pocket })
    }

    /**
     * The evaluated list: sorted by the planner's score, every stroke pots with a make chance above 0, the planner's own
     * pick is marked once, and the focused step's row has exactly the step's make and position chance.
     */
    @Test
    fun theOtherShotsComeWithThePlannersFigures() {
        val state = RollingRunoutPlanner.start(PlannerScenarios.keyBall, solids, profile, horizon = 3)
        val focus = assertNotNull(state.focusStep)
        val shots = assertNotNull(RollingRunoutPlanner.candidateShots(state))
        assertTrue(shots.size >= 2, "several solids are makable: $shots")
        assertEquals(shots.sortedByDescending { it.score }, shots)
        assertTrue(shots.all { it.step != null && it.makeProbability > 0.0 && it.targetBallNumber in 1..7 })
        assertEquals(1, shots.count { it.isPlanChoice })
        val own = shots.single { it.isOnTable }
        assertTrue(own.isPlanChoice)
        assertEquals(focus.targetBall.number, own.targetBallNumber)
        assertEquals(focus.pocketId, own.pocketId)
        assertEquals(focus.uncertainty.makeProbability, own.makeProbability, 1e-12)
        assertEquals(focus.positionChance, own.positionChance)
        for (shot in shots) assertEquals(shot.step!!.positionChance, shot.positionChance)
    }

    @Test
    fun anInterruptedListOfOtherShotsIsNull() {
        val state = RollingRunoutPlanner.start(PlannerScenarios.keyBall, solids, profile, horizon = 1)
        assertNull(RollingRunoutPlanner.candidateShots(state, shouldStop = { true }))
        var polls = 0
        assertNull(RollingRunoutPlanner.candidateShots(state, shouldStop = { ++polls > 30 }))
        val first = RollingRunoutPlanner.quickCandidateShots(state).first()
        assertNull(RollingRunoutPlanner.evaluateCandidate(state, first, shouldStop = { true }))
    }

    private fun f3(v: Double): String = ((v * 1000.0).toInt() / 1000.0).toString()
}
