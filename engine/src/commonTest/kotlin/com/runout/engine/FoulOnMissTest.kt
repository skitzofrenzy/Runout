package com.runout.engine

import com.runout.engine.math.Vec2
import com.runout.engine.model.Ball
import com.runout.engine.model.GameRulesState
import com.runout.engine.model.GameType
import com.runout.engine.model.PlayerProfile
import com.runout.engine.model.PocketId
import com.runout.engine.model.TableLayout
import com.runout.engine.model.TableSpec
import com.runout.engine.physics.GhostBallAiming
import com.runout.engine.physics.TipOffset
import com.runout.engine.planner.AdvanceRefusalKind
import com.runout.engine.planner.ExecutionErrorModel
import com.runout.engine.planner.MultiShotPlanner
import com.runout.engine.planner.RollingPlanState
import com.runout.engine.planner.RollingRunoutPlanner
import com.runout.engine.planner.RunoutOdds
import com.runout.engine.planner.StepOverride
import com.runout.engine.rules.MissKind
import kotlin.math.PI
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.test.fail

/**
 * What a planned pot's misses are under the rules, from the simulations of its execution-error cloud: legal (a ball
 * reaches a cushion or a jaw facing after the contact, or a ball drops) or a foul (no cushion, a scratch), how the
 * planner counts a foul miss, and how the step bar names a stroke that fouls as set.
 */
class FoulOnMissTest {
    private val table = TableSpec.nineFootPool()
    private val r = table.ballRadiusMeters
    private val footRight = table.pocketById(PocketId.FOOT_RIGHT)

    /** A player whose cue line wanders enough that the cloud's cue-line points miss a long pot. */
    private val wayward = PlayerProfile(aimErrorStdRad = 0.012)

    /** A long straight pot into the foot-right pocket: the object ball 1.4 m up the table, the cue ball 0.5 m behind it. */
    private class LongPot(val layout: TableLayout, val objectBall: Ball)

    private fun longPot(): LongPot {
        val objectBall = Ball(number = 3, position = Vec2(1.40, 0.635), radiusMeters = r)
        val toPocket = (footRight.mouthCenter - objectBall.position).normalized()
        val cueBall = Ball(number = 0, position = objectBall.position - toPocket * 0.50, radiusMeters = r)
        return LongPot(TableLayout(table, listOf(cueBall, objectBall)), objectBall)
    }

    private fun evaluate(pot: LongPot, speedMps: Double, profile: PlayerProfile = PlayerProfile()) =
        ExecutionErrorModel.evaluateShotUncertainty(
            layout = pot.layout,
            targetBall = pot.objectBall,
            pocket = footRight,
            aim = GhostBallAiming.computeAimGeometry(pot.layout.cueBall()!!, pot.objectBall, footRight, pot.layout.balls, table = table),
            cueSpeedMps = speedMps,
            tip = TipOffset(),
            playerProfile = profile,
        )

    @Test
    fun aPotWhoseMissesRunTheObjectBallIntoACushionMissesLegally() {
        val result = evaluate(longPot(), speedMps = 2.0, profile = wayward)

        val misses = result.landingCloudMissKinds.filterNotNull()
        assertTrue(misses.isNotEmpty(), "the cue-line points of the cloud must miss: ${result.landingCloudMissKinds}")
        assertTrue(misses.all { it == MissKind.LEGAL }, "a firm miss carries the ball into the rail by the pocket: $misses")
        assertEquals(0.0, assertNotNull(result.foulOnMissProbability))
        assertEquals(MissKind.LEGAL, result.nominalMissKind)
        assertNull(result.landingCloudMissKinds[0], "the nominal stroke pots the ball")
    }

    @Test
    fun aSoftPotWhoseMissesStopShortWithTheCueBallShortTooIsANoCushionFoul() {
        val result = evaluate(longPot(), speedMps = 0.35)

        assertEquals(ExecutionErrorModel.SIGMA_WEIGHTS.size, result.landingCloudMissKinds.size)
        assertTrue(result.landingCloudMissKinds.all { it == MissKind.NO_CUSHION }, "${result.landingCloudMissKinds}")
        assertEquals(1.0, assertNotNull(result.foulOnMissProbability), 1e-12)
        assertEquals(MissKind.NO_CUSHION, result.nominalMissKind)
        val nominal = assertNotNull(result.postShotSimulation)
        assertEquals(0, nominal.cueBallTrajectory.cushionContacts, "the cue ball stops short of every cushion")
        assertEquals(0.0, nominal.maxCushionImpactSpeedMps)
    }

    @Test
    fun aMissWhoseCueBallDrawsBackIntoAPocketIsAScratch() {
        // A firm draw stroke whose ball runs to the head cushion, nowhere near the head-left pocket it is meant for,
        // while the cue ball draws straight back into the foot-right pocket behind it.
        val line = Vec2(-1.0, -0.3).normalized()
        val objectBall = Ball(number = 1, position = footRight.holeCenter + line * 0.50, radiusMeters = r)
        val cueBall = Ball(number = 0, position = objectBall.position - line * 0.20, radiusMeters = r)
        val layout = TableLayout(table, listOf(cueBall, objectBall))
        val aim = GhostBallAiming.computeAimGeometryToPoint(cueBall, objectBall, objectBall.position + line, layout.balls, table = table)
        val result = ExecutionErrorModel.evaluateShotUncertainty(
            layout, objectBall, table.pocketById(PocketId.HEAD_LEFT), aim, 2.5, TipOffset(verticalRatio = -0.5),
        )

        assertTrue(result.landingCloudMissKinds.all { it != null }, "no point of the cloud pots the ball")
        assertEquals(MissKind.SCRATCH, result.nominalMissKind)
        assertEquals(MissKind.SCRATCH, result.landingCloudMissKinds[0])
        assertTrue(assertNotNull(result.foulOnMissProbability) >= 0.5, "${result.landingCloudMissKinds}")
    }

    @Test
    fun aCueLineThatMeetsABallTheRulesDoNotAllowFirstIsAWrongBallFirstMiss() {
        // Ball 2 sits just clear of the planned cue line, so the cloud's turned cue lines can meet it before ball 1.
        val axis = footRight.axisIntoPocket
        val across = axis.rotate(PI / 2.0)
        val one = Ball(number = 1, position = footRight.mouthCenter - axis * 0.30, radiusMeters = r)
        val cueBall = Ball(number = 0, position = one.position - axis * 1.0, radiusMeters = r)
        val two = Ball(number = 2, position = cueBall.position + axis * 0.80 + across * (2.0 * r + 0.004), radiusMeters = r)
        val layout = TableLayout(table, listOf(cueBall, one, two))
        val aim = GhostBallAiming.computeAimGeometry(cueBall, one, footRight, layout.balls, table = table)
        fun evaluate(legal: Set<Int>) = ExecutionErrorModel.evaluateShotUncertainty(
            layout, one, footRight, aim, 1.5, TipOffset(), wayward, legalFirstBallNumbers = legal,
        )

        val rotation = evaluate(setOf(1))
        assertTrue(MissKind.WRONG_BALL_FIRST in rotation.landingCloudMissKinds, "${rotation.landingCloudMissKinds}")
        assertTrue(rotation.landingCloudMissKinds[0] != MissKind.WRONG_BALL_FIRST, "the planned line is clear")
        val eitherBall = evaluate(setOf(1, 2))
        assertTrue(MissKind.WRONG_BALL_FIRST !in eitherBall.landingCloudMissKinds, "ball 2 is a legal first ball too")
        val unjudged = ExecutionErrorModel.evaluateShotUncertainty(layout, one, footRight, aim, 1.5, TipOffset(), wayward)
        assertTrue(MissKind.WRONG_BALL_FIRST !in unjudged.landingCloudMissKinds, "no legal set, no first-ball judgement")
    }

    @Test
    fun aPotWithNoSimulatedMissHasNoFoulShare() {
        // A short straight pot played by a steady player: every point of the cloud drops the ball.
        val objectBall = Ball(number = 1, position = footRight.mouthCenter - footRight.axisIntoPocket * 0.30, radiusMeters = r)
        val cueBall = Ball(number = 0, position = objectBall.position - footRight.axisIntoPocket * 0.30, radiusMeters = r)
        val result = evaluate(LongPot(TableLayout(table, listOf(cueBall, objectBall)), objectBall), speedMps = 1.2)

        assertTrue(result.landingCloudMissKinds.all { it == null }, "${result.landingCloudMissKinds}")
        assertNull(result.foulOnMissProbability)
        assertNull(result.nominalMissKind)
    }

    @Test
    fun theFoulShareIsTheWeightedShareOfTheCloudsMissesThatAreFouls() {
        // At this pace the cue-line misses still reach the rail by the pocket, but the slow points die short of it.
        val result = evaluate(longPot(), speedMps = 1.2, profile = wayward)
        val weights = ExecutionErrorModel.SIGMA_WEIGHTS
        val kinds = result.landingCloudMissKinds
        val missed = kinds.indices.filter { kinds[it] != null }
        assertTrue(missed.any { kinds[it]!!.isFoul } && missed.any { !kinds[it]!!.isFoul }, "a mix of misses: $kinds")
        val expected = missed.filter { kinds[it]!!.isFoul }.sumOf { weights[it] } / missed.sumOf { weights[it] }
        assertEquals(expected, assertNotNull(result.foulOnMissProbability), 1e-12)
        assertNull(kinds[0], "the planned stroke pots the ball")
        assertEquals(kinds.first { it != null }, result.nominalMissKind)
        assertEquals(MissKind.LEGAL, result.nominalMissKind, "the miss closest to the stroke is a cue-line miss: $kinds")
    }

    // ---- planner value ----------------------------------------------------------------------------------------------

    @Test
    fun withEqualMakeTheShotWhoseMissesAreLegalRanksAbove() {
        for (make in listOf(0.3, 0.6, 0.9)) {
            val legal = MultiShotPlanner.foulMissFactor(make, foulOnMissProbability = 0.0)
            val mixed = MultiShotPlanner.foulMissFactor(make, foulOnMissProbability = 0.5)
            val foul = MultiShotPlanner.foulMissFactor(make, foulOnMissProbability = 1.0)
            assertEquals(1.0, legal, "legal misses cost nothing")
            assertTrue(legal > mixed && mixed > foul, "make $make: $legal, $mixed, $foul")
        }
    }

    @Test
    fun theFoulMissFactorIsOneMinusTheFoulShareOfTheMissChanceTimesThePenalty() {
        val factor = MultiShotPlanner.foulMissFactor(makeProbability = 0.6, foulOnMissProbability = 0.75)
        assertEquals(1.0 - 0.75 * 0.4 * MultiShotPlanner.FOUL_MISS_PENALTY, factor, 1e-12)
        assertEquals(1.0, MultiShotPlanner.foulMissFactor(makeProbability = 0.6, foulOnMissProbability = null))
        assertEquals(1.0, MultiShotPlanner.foulMissFactor(makeProbability = 1.0, foulOnMissProbability = 1.0))
    }

    @Test
    fun aSureFoulMissCostsLessThanAFewPointsOfMakeProbability() {
        // The penalty separates shots of equal make; it does not make a much harder pot preferable.
        val easierButFoul = 0.80 * MultiShotPlanner.foulMissFactor(0.80, 1.0)
        val harderButLegal = 0.74 * MultiShotPlanner.foulMissFactor(0.74, 0.0)
        assertTrue(easierButFoul > harderButLegal, "$easierButFoul against $harderButLegal")
    }

    // ---- run-out estimate -------------------------------------------------------------------------------------------

    @Test
    fun theRunoutEstimateReportsTheFoulShareOfItsMisses() {
        val layout = PlannerScenarios.photoOne
        val rules = GameRulesState(GameType.NINE_BALL)
        val profile = PlayerProfile()
        val plan = MultiShotPlanner.planRunout(layout, rules, profile, horizonShots = 3).first()
        val estimate = assertNotNull(RunoutOdds.estimate(plan, layout, rules, profile))
        assertTrue(plan.steps.all { it.uncertainty.landingCloudMissKinds.size == ExecutionErrorModel.SIGMA_WEIGHTS.size })

        var reached = 1.0
        var missed = 0.0
        var fouled = 0.0
        for ((index, step) in plan.steps.withIndex()) {
            val make = estimate.perStep[index]
            step.uncertainty.foulOnMissProbability?.let { share ->
                missed += reached * (1.0 - make)
                fouled += reached * (1.0 - make) * share
            }
            reached *= make
        }
        if (missed > 0.0) {
            assertEquals(fouled / missed, assertNotNull(estimate.foulShareOfMisses), 1e-12)
        } else {
            assertNull(estimate.foulShareOfMisses)
        }
    }

    // ---- the step bar -----------------------------------------------------------------------------------------------

    /** The long pot as a 9-ball table with the 9 parked out of the way. */
    private fun longPotTable(): TableLayout {
        val pot = longPot()
        val one = pot.objectBall.copy(number = 1)
        val nine = Ball(number = 9, position = Vec2(0.30, 0.20), radiusMeters = r)
        return TableLayout(table, listOf(pot.layout.cueBall()!!, one, nine))
    }

    private fun softEdit(state: RollingPlanState, accept: (RollingPlanState) -> Boolean): RollingPlanState {
        val step = assertNotNull(state.focusStep)
        for (units in (2..16).map { it * 0.25 }) {
            val edited = RollingRunoutPlanner.setOverride(
                state,
                StepOverride(tip = step.recommendedTip, speedUnits = units, pocketId = step.pocketId, targetBallNumber = 1),
            )
            if (edited.focusStep != null && accept(edited)) return edited
        }
        fail("no soft edit of the long pot does what the test needs; refresh the fixture")
    }

    @Test
    fun aTooSoftEditIsRefusedAsANoCushionFoulAndNamesTheBall() {
        val state = RollingRunoutPlanner.start(longPotTable(), GameRulesState(GameType.NINE_BALL), PlayerProfile(), horizon = 1)
        val edited = softEdit(state) { s ->
            val sim = s.focusStep?.uncertainty?.postShotSimulation
            sim != null && !sim.cueBallStoppedBeforeImpact && s.focusStep?.uncertainty?.targetBallPotted == false
        }

        val reason = assertNotNull(RollingRunoutPlanner.advanceRefusalReason(edited))
        assertEquals(AdvanceRefusalKind.MISS_NO_CUSHION, reason.kind, "$reason")
        assertEquals(1, reason.ballNumber)
        assertTrue(reason.isFoul)
        assertEquals(MissKind.NO_CUSHION, edited.focusStep?.uncertainty?.nominalMissKind)
        assertEquals(
            "Foul as set: no ball reaches a cushion after ball #1. Change the shot before moving on.",
            RollingRunoutPlanner.advanceRefusal(edited),
        )
    }

    @Test
    fun aSoftEditThatNeverReachesTheBallIsRefusedAsAFoulAtThisSpeed() {
        val state = RollingRunoutPlanner.start(longPotTable(), GameRulesState(GameType.NINE_BALL), PlayerProfile(), horizon = 1)
        val edited = softEdit(state) { s -> s.focusStep?.uncertainty?.postShotSimulation?.cueBallStoppedBeforeImpact == true }

        val reason = assertNotNull(RollingRunoutPlanner.advanceRefusalReason(edited))
        assertEquals(AdvanceRefusalKind.CUE_BALL_STOPS_SHORT, reason.kind, "$reason")
        assertTrue(reason.isFoul)
        assertEquals(
            "Foul at this speed: the cue ball stops short of ball #1. Change the shot before moving on.",
            RollingRunoutPlanner.advanceRefusal(edited),
        )
    }

    @Test
    fun aRefusalForAStrokeThatPlaysAsPlannedIsNull() {
        val state = RollingRunoutPlanner.start(longPotTable(), GameRulesState(GameType.NINE_BALL), PlayerProfile(), horizon = 1)
        assertNull(RollingRunoutPlanner.advanceRefusalReason(state))
        assertNull(RollingRunoutPlanner.advanceRefusal(state))
    }
}
