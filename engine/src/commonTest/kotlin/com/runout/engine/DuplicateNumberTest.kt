package com.runout.engine

import com.runout.engine.math.Vec2
import com.runout.engine.model.Ball
import com.runout.engine.model.EightBallGroup
import com.runout.engine.model.GameRulesState
import com.runout.engine.model.GameType
import com.runout.engine.model.PlayerProfile
import com.runout.engine.model.PocketId
import com.runout.engine.model.TableLayout
import com.runout.engine.model.TableSpec
import com.runout.engine.physics.GhostBallAiming
import com.runout.engine.physics.TableCollisionSimulator
import com.runout.engine.physics.TipOffset
import com.runout.engine.physics.computeAimGeometry
import com.runout.engine.planner.ExecutedOutcome
import com.runout.engine.planner.MultiShotPlanner
import com.runout.engine.planner.PlanningPauseReason
import com.runout.engine.planner.PlanningReadinessValidator
import com.runout.engine.planner.PottedBall
import com.runout.engine.planner.RollingRunoutPlanner
import com.runout.engine.planner.RunoutOdds
import com.runout.engine.planner.StepOverride
import com.runout.engine.planner.StrokeSampler
import com.runout.engine.profile.BallSpot
import com.runout.engine.profile.FoulKind
import com.runout.engine.profile.LayoutSnapshot
import com.runout.engine.rules.FoulRules
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Two balls with one printed number (a spare from another set on a public table): each keeps its own id, the simulation
 * and the aim check see both, potting one leaves the other, and the readiness check says which games cannot plan them.
 */
class DuplicateNumberTest {
    private val table = TableSpec.nineFootPool()
    private val r = table.ballRadiusMeters

    private fun ball(number: Int, x: Double, y: Double, id: Int = number) = Ball(number, Vec2(x, y), r, id = id)

    /** A spot [inset] metres from the mouth of [pocket], toward the middle of the table. */
    private fun nearPocket(pocket: PocketId, inset: Double = 0.18): Vec2 {
        val mouth = table.pocketById(pocket).mouthCenter
        val centre = Vec2(table.lengthMeters / 2.0, table.widthMeters / 2.0)
        return mouth + (centre - mouth).normalized() * inset
    }

    // ---- the model -------------------------------------------------------------------------------------------------

    @Test
    fun anIdDefaultsToTheNumberAndATwinMovesAlone() {
        val three = ball(3, 1.0, 0.5)
        assertEquals(3, three.id)
        val twin = ball(3, 1.5, 0.5, id = Ball.FIRST_DUPLICATE_ID)
        val layout = TableLayout(table, listOf(ball(0, 0.5, 0.5), three, twin))

        assertTrue(layout.hasDistinctIds())
        assertEquals(listOf(3), layout.repeatedNumbers())
        assertEquals(2, layout.ballsNumbered(3).size)
        assertEquals(twin, layout.ballById(Ball.FIRST_DUPLICATE_ID))

        val moved = layout.withBallPosition(Ball.FIRST_DUPLICATE_ID, Vec2(2.0, 0.8))
        assertEquals(Vec2(1.0, 0.5), moved.ballById(3)?.position, "the first 3 stays where it was")
        assertEquals(Vec2(2.0, 0.8), moved.ballById(Ball.FIRST_DUPLICATE_ID)?.position)
        assertEquals(2, layout.withoutBall(3).balls.size)
        assertFalse(TableLayout(table, listOf(three, three.copy(position = Vec2(2.0, 0.5)))).hasDistinctIds())
    }

    // ---- physics and aim -------------------------------------------------------------------------------------------

    @Test
    fun theAimCheckSeesATwinOfTheTargetOnTheCueLine() {
        val cue = ball(0, 0.6, 0.635)
        val target = ball(3, 1.6, 0.635)
        val twin = ball(3, 1.1, 0.635, id = 103)
        val aim = GhostBallAiming.computeAimGeometryToPoint(
            cueBall = cue,
            objectBall = target,
            targetPoint = Vec2(table.lengthMeters, 0.635),
            otherBalls = listOf(cue, target, twin),
            table = table,
        )
        assertFalse(aim.isCueToGhostClear, "the twin of the target lies on the cue line")

        val clear = GhostBallAiming.computeAimGeometryToPoint(
            cueBall = cue,
            objectBall = target,
            targetPoint = Vec2(table.lengthMeters, 0.635),
            otherBalls = listOf(cue, target),
            table = table,
        )
        assertTrue(clear.isCueToGhostClear)
    }

    @Test
    fun theFirstBallMetIsTheTwinWhenItLiesBeforeTheIntendedBall() {
        val cue = ball(0, 0.6, 0.635)
        val target = ball(3, 1.6, 0.635)
        val twin = ball(3, 1.1, 0.635, id = 103)
        val layout = TableLayout(table, listOf(cue, target, twin))
        val first = StrokeSampler.ballMetFirst(layout, cue, Vec2(1.0, 0.0), intendedId = 3, distanceToIntended = 1.0 - 2 * r)
        assertEquals(103, first?.ball?.id)
    }

    @Test
    fun theSimulationMovesATwinThatTheTargetRunsInto() {
        val cue = ball(0, 0.6, 0.635)
        val target = ball(3, 1.2, 0.635)
        val twin = ball(3, 1.5, 0.635, id = 103)
        val layout = TableLayout(table, listOf(cue, target, twin))
        val aim = GhostBallAiming.computeAimGeometryToPoint(cue, target, Vec2(table.lengthMeters, 0.635), table = table)

        val sim = TableCollisionSimulator.simulatePostImpact(layout, target, aim, 2.5, TipOffset(), recordMotion = true)

        val hit = sim.disturbedBalls.firstOrNull { it.ballId == 103 }
        assertNotNull(hit, "the twin is simulated and moves when the target strikes it")
        assertEquals(3, hit.ballNumber)
        assertEquals(3, sim.resultingLayout.balls.size)
        assertEquals(setOf(0, 3, 103), sim.resultingLayout.balls.map { it.id }.toSet())
        val contact = sim.motion?.events?.firstOrNull { it.otherBallId == 103 || it.ballId == 103 && it.otherBallId != null }
        assertNotNull(contact, "the contact with the twin is recorded by its id")
    }

    @Test
    fun pottingOneTwinLeavesTheOtherOnTheTable() {
        val pocket = table.pocketById(PocketId.FOOT_RIGHT)
        val target = Ball(3, nearPocket(PocketId.FOOT_RIGHT, 0.30), r)
        val direction = (pocket.mouthCenter - target.position).normalized()
        val cue = Ball(0, target.position - direction * 0.5, r)
        val twin = ball(3, 0.5, 0.3, id = 103)
        val layout = TableLayout(table, listOf(cue, target, twin))
        val aim = computeAimGeometry(cue, target, pocket, layout.balls, table = table)

        val sim = TableCollisionSimulator.simulatePostImpact(layout, target, aim, 1.6, TipOffset())

        assertTrue(sim.targetBallPotted)
        assertNull(sim.resultingLayout.ballById(3), "the potted 3 is gone")
        assertEquals(twin.position, sim.resultingLayout.ballById(103)?.position, "the other 3 stays where it was")
    }

    // ---- rules, readiness and the planner ---------------------------------------------------------------------------

    @Test
    fun inEightBallATwinCountsInItsGroupAndTheEightWaitsForBoth() {
        val layout = TableLayout(
            table,
            listOf(ball(0, 1.27, 0.635), ball(3, 0.6, 0.4), ball(3, 1.9, 0.9, id = 103), ball(8, 1.6, 0.3), ball(12, 0.9, 1.0)),
        )
        val solids = GameRulesState(GameType.EIGHT_BALL, EightBallGroup.SOLIDS)
        assertEquals(setOf(3, 103), solids.legalTargetBalls(layout).map { it.id }.toSet())
        assertEquals(listOf(103), solids.legalTargetBalls(layout.withoutBall(3)).map { it.id })
        assertEquals(listOf(8), solids.legalTargetBalls(layout.withoutBall(3).withoutBall(103)).map { it.number })
    }

    @Test
    fun theReadinessCheckPlansEightBallTwinsAndBlocksWhatEachGameCannotPlan() {
        val cue = ball(0, 1.27, 0.635)
        fun readiness(game: GameType, vararg balls: Ball) = PlanningReadinessValidator.evaluate(
            TableLayout(table, listOf(*balls)),
            GameRulesState(game, if (game == GameType.EIGHT_BALL) EightBallGroup.SOLIDS else EightBallGroup.OPEN),
        )
        val threes = arrayOf(cue, ball(3, 0.6, 0.4), ball(3, 1.9, 0.9, id = 103))

        assertTrue(readiness(GameType.EIGHT_BALL, *threes, ball(8, 1.6, 0.3)).isReady, "8-ball plans two 3s")

        val twoEights = readiness(GameType.EIGHT_BALL, cue, ball(8, 1.6, 0.3), ball(8, 0.8, 0.9, id = 108))
        assertEquals(listOf(PlanningPauseReason.DUPLICATE_END_BALL), twoEights.pauseReasons)
        assertEquals("Two 8s on the table", twoEights.headline)
        assertEquals(listOf(8), twoEights.blockingRepeatedNumbers)

        val nineBallThrees = readiness(GameType.NINE_BALL, *threes, ball(9, 1.6, 0.3))
        assertFalse(nineBallThrees.isReady, "9-ball needs each number once")
        assertEquals(listOf(PlanningPauseReason.DUPLICATE_ROTATION_NUMBER), nineBallThrees.pauseReasons)
        assertEquals("Two 3s on the table", nineBallThrees.headline)

        val tenBallThrees = readiness(GameType.TEN_BALL, *threes, ball(10, 1.6, 0.3))
        assertEquals(listOf(PlanningPauseReason.DUPLICATE_ROTATION_NUMBER), tenBallThrees.pauseReasons)

        val twoNines = readiness(GameType.NINE_BALL, cue, ball(9, 1.6, 0.3), ball(9, 0.8, 0.9, id = 109))
        assertEquals(listOf(PlanningPauseReason.DUPLICATE_END_BALL), twoNines.pauseReasons)

        val twoCues = readiness(GameType.EIGHT_BALL, cue, ball(0, 0.4, 0.4, id = 100), ball(8, 1.6, 0.3))
        assertEquals(listOf(PlanningPauseReason.DUPLICATE_CUE_BALL), twoCues.pauseReasons)
        assertEquals("Two cue balls on the table", twoCues.headline)

        assertEquals(
            emptyList(),
            PlanningReadinessValidator.blockingRepeatedNumbers(TableLayout(table, threes.toList()), GameType.EIGHT_BALL),
        )
    }

    @Test
    fun theEightBallPlannerPlaysBothTwinsBeforeTheEightAndKeepsEachTwin() {
        val layout = TableLayout(
            table,
            listOf(
                Ball(0, Vec2(1.27, 0.635), r),
                Ball(3, nearPocket(PocketId.FOOT_LEFT), r),
                Ball(3, nearPocket(PocketId.HEAD_RIGHT), r, id = 103),
                Ball(8, nearPocket(PocketId.SIDE_LEFT, 0.25), r),
            ),
        )
        val plans = MultiShotPlanner.planRunout(layout, GameRulesState(GameType.EIGHT_BALL, EightBallGroup.SOLIDS), horizonShots = 3)
        assertTrue(plans.isNotEmpty(), "a plan is found")
        for (plan in plans) {
            val firstEight = plan.steps.indexOfFirst { it.targetBall.number == 8 }
            if (firstEight >= 0) {
                assertEquals(
                    setOf(3, 103),
                    plan.steps.take(firstEight).map { it.targetBall.id }.toSet(),
                    "the 8 comes only after both 3s",
                )
            }
            val first = plan.steps.first()
            assertEquals(3, first.targetBall.number)
            // The table after the first pot still holds the other 3, with its own id.
            val after = assertNotNull(first.resultingLayout)
            val otherId = if (first.targetBall.id == 3) 103 else 3
            assertNull(after.ballById(first.targetBall.id))
            assertNotNull(after.ballById(otherId), "potting one 3 leaves the other")
        }
        // Plans that open on the two 3s into the same pocket are two different plans.
        val openers = plans.map { it.steps.first().targetBall.id to it.steps.first().pocketId }
        assertEquals(openers.size, openers.toSet().size)
    }

    @Test
    fun bothTwinsDroppingOnOneStrokeContinueTheRunInEightBall() {
        val before = TableLayout(
            table,
            listOf(ball(0, 1.27, 0.635), ball(3, 0.6, 0.4), ball(3, 0.7, 0.4, id = 103), ball(8, 1.6, 0.3)),
        )
        val outcome = ExecutedOutcome(
            firstContactBall = 3,
            legalFirstContact = true,
            potted = listOf(PottedBall(3, PocketId.FOOT_LEFT, 3), PottedBall(3, PocketId.FOOT_RIGHT, 103)),
            cueBallScratched = false,
            cushionAfterContact = true,
            ballLeavesTable = false,
            resultingLayout = before.withoutBall(3).withoutBall(103),
            simulation = null,
        )
        val verdict = RunoutOdds.judge(GameRulesState(GameType.EIGHT_BALL, EightBallGroup.OPEN), before, outcome)
        assertTrue(verdict.continues)
        assertFalse(verdict.rackComplete)
        assertEquals(EightBallGroup.SOLIDS, verdict.rules.eightBallGroup)
    }

    @Test
    fun aRespottedGameBallKeepsItsId() {
        val nine = ball(9, 1.9, 0.9, id = 109)
        val before = TableLayout(table, listOf(ball(0, 1.27, 0.635), ball(4, 0.6, 0.4), nine))
        val after = TableLayout(table, listOf(ball(0, 1.0, 0.5), ball(4, 0.6, 0.4)))
        val aftermath = FoulRules.aftermath(GameType.NINE_BALL, FoulKind.OTHER, before, after)
        assertTrue(aftermath.gameBallRespotted)
        assertEquals(109, aftermath.layout.ballByNumber(9)?.id)
    }

    // ---- a rolling override pinned to a twin ---------------------------------------------------------------------------

    private val twinLayout = TableLayout(
        table,
        listOf(
            Ball(0, Vec2(1.27, 0.635), r),
            Ball(3, nearPocket(PocketId.FOOT_LEFT), r),
            Ball(3, nearPocket(PocketId.HEAD_RIGHT), r, id = 103),
            Ball(8, nearPocket(PocketId.SIDE_LEFT, 0.25), r),
        ),
    )
    private val solids = GameRulesState(GameType.EIGHT_BALL, EightBallGroup.SOLIDS)

    @Test
    fun anOverridePinnedToTheSecondTwinSurvivesReplansAndTargetsThatBallNotTheFirstThree() {
        val start = RollingRunoutPlanner.start(twinLayout, solids, PlayerProfile(), horizon = 2)
        val pin = StepOverride(targetBallNumber = 3, targetBallId = 103)

        val pinned = RollingRunoutPlanner.setOverride(start, pin)
        val target = assertNotNull(pinned.focusStep).targetBall
        assertEquals(103, target.id, "the second 3 is the target, not the first")
        assertEquals(3, target.number)
        assertEquals(pin, pinned.focusOverride)
        assertTrue(pinned.isFocusEdited)

        // A re-plan from the same focus (another horizon, deep analysis) keeps the pin and the target.
        val longer = RollingRunoutPlanner.withHorizon(pinned, 3)
        assertEquals(pin, longer.focusOverride)
        assertEquals(103, assertNotNull(longer.focusStep).targetBall.id)
        val deep = RollingRunoutPlanner.withHorizon(longer, 3, deepAnalysis = true)
        assertEquals(pin, deep.focusOverride)
        assertEquals(103, assertNotNull(deep.focusStep).targetBall.id)

        // An edit of the stroke on top of the pin keeps pointing at the same ball.
        val slower = RollingRunoutPlanner.setOverride(longer, pin.copy(speedUnits = 3.0))
        assertEquals(103, assertNotNull(slower.focusStep).targetBall.id)

        // The pin by id alone, with no number, finds the same ball.
        val byId = RollingRunoutPlanner.setOverride(start, StepOverride(targetBallId = 103))
        assertEquals(103, assertNotNull(byId.focusStep).targetBall.id)
    }

    @Test
    fun anOverridePinnedToTheFirstThreeTargetsItWhileTheTwinStaysOnTheTable() {
        val start = RollingRunoutPlanner.start(twinLayout, solids, PlayerProfile(), horizon = 2)

        val pinned = RollingRunoutPlanner.setOverride(start, StepOverride(targetBallNumber = 3, targetBallId = 3))
        assertEquals(3, assertNotNull(pinned.focusStep).targetBall.id)
        assertNotNull(pinned.focusLayout.ballById(103), "the other 3 is not touched by the pin")
    }

    @Test
    fun acceptingTheShotAtTheSecondTwinLeavesTheFirstAsTheNextTarget() {
        val start = RollingRunoutPlanner.start(twinLayout, solids, PlayerProfile(), horizon = 2)
        val pinned = RollingRunoutPlanner.setOverride(start, StepOverride(targetBallNumber = 3, targetBallId = 103))
        val step = assertNotNull(pinned.focusStep)
        assertEquals(103, step.targetBall.id)
        assertTrue(pinned.canAdvance, "the pinned shot pots, so it can be accepted")

        val accepted = RollingRunoutPlanner.acceptAndAdvance(pinned)

        assertEquals(listOf(103), accepted.acceptedSteps.map { it.targetBall.id })
        assertNull(accepted.focusLayout.ballById(103), "the 3 that was played is off the table")
        assertNotNull(accepted.focusLayout.ballById(3), "the other 3 is still there")
        assertEquals(3, assertNotNull(accepted.focusStep).targetBall.id, "and it is what the plan plays next")
    }

    // ---- records ----------------------------------------------------------------------------------------------------

    @Test
    fun aSnapshotKeepsIdsAndARecordWithoutThemGetsDistinctOnes() {
        val layout = TableLayout(table, listOf(ball(0, 1.0, 0.5), ball(3, 0.6, 0.4), ball(3, 1.9, 0.9, id = 103)))
        val snapshot = LayoutSnapshot.from(layout)
        assertEquals(listOf(0, 3, 103), snapshot.balls.map { it.id })
        assertEquals(layout.balls.map { it.id }, snapshot.toLayout(table).balls.map { it.id })
        assertEquals(Vec2(1.9, 0.9), snapshot.spotById(103)?.position)

        // Written before ids: two 3s with the number as id; the first keeps it.
        val legacy = LayoutSnapshot(listOf(BallSpot(0, 1.0, 0.5), BallSpot(3, 0.6, 0.4), BallSpot(3, 1.9, 0.9)))
        assertEquals(listOf(0, 3, Ball.FIRST_DUPLICATE_ID), legacy.withDistinctIds().balls.map { it.id })
        val unique = LayoutSnapshot(listOf(BallSpot(0, 1.0, 0.5), BallSpot(3, 0.6, 0.4)))
        assertEquals(unique, unique.withDistinctIds())
    }
}
