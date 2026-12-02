package com.runout.app.planning

import com.runout.engine.math.Vec2
import com.runout.engine.model.Ball
import com.runout.engine.model.GameRulesState
import com.runout.engine.model.GameType
import com.runout.engine.model.PocketId
import com.runout.engine.model.PlayerProfile
import com.runout.engine.model.TableLayout
import com.runout.engine.model.TableSpec
import com.runout.engine.physics.PocketGeometry
import com.runout.engine.planner.RollingRunoutPlanner
import com.runout.engine.profile.FoulKind
import com.runout.engine.rules.BallInHandArea
import com.runout.engine.rules.FoulRules
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class BallInHandTest {
    private val table = TableSpec.nineFootPool()
    private val radius = table.ballRadiusMeters

    private fun ball(number: Int, x: Double, y: Double) = Ball(number, Vec2(x, y), radius)

    private fun tableOf(vararg balls: Ball) = TableLayout(table, balls.toList())

    @Test
    fun theCueBallStartsOnTheHeadSpotAfterAScratch() {
        val afterScratch = tableOf(ball(3, 1.6, 0.4), ball(9, 2.0, 0.9))

        val placement = BallInHandPlacement.start(afterScratch, BallInHandArea.ANYWHERE)

        assertEquals(table.headSpot(), assertNotNull(placement.layout.cueBall()).position)
        assertEquals(listOf(0, 3, 9), placement.layout.balls.map { it.number }.sorted())
    }

    @Test
    fun theCueBallStartsOnTheNearestFreePointWhenABallCoversTheHeadSpot() {
        val head = table.headSpot()
        val afterScratch = tableOf(ball(3, head.x, head.y))

        val cue = assertNotNull(BallInHandPlacement.start(afterScratch, BallInHandArea.ANYWHERE).layout.cueBall())

        assertTrue(cue.position.distanceTo(head) >= 2 * radius - 1e-9)
        assertTrue(cue.position.distanceTo(head) < 0.3, "still near the head spot")
        assertFalse(BallInHandPlacement.start(afterScratch, BallInHandArea.ANYWHERE).layout.hasOverlappingBalls())
    }

    @Test
    fun theCueBallStartsWhereItStoppedWhenItIsStillOnTheTable() {
        val stopped = tableOf(ball(0, 1.3, 0.5), ball(3, 1.6, 0.4))

        val placement = BallInHandPlacement.start(stopped, BallInHandArea.ANYWHERE)

        assertEquals(stopped, placement.layout)
    }

    @Test
    fun onlyTheCueBallMovesAndEveryOtherBallStaysWhereItWas() {
        val before = BallInHandPlacement.start(tableOf(ball(3, 1.6, 0.4), ball(9, 2.0, 0.9)), BallInHandArea.ANYWHERE)

        val moved = before.moveCueBall(Vec2(1.2, 0.7))

        assertEquals(Vec2(1.2, 0.7), moved.layout.cueBall()?.position)
        for (number in listOf(3, 9)) {
            assertEquals(before.layout.ballByNumber(number), moved.layout.ballByNumber(number), "ball $number")
        }
    }

    @Test
    fun theCueBallCannotBePlacedOnAnotherBallOrOffTheCloth() {
        val placed = BallInHandPlacement.start(tableOf(ball(3, 1.6, 0.4)), BallInHandArea.ANYWHERE).moveCueBall(Vec2(1.0, 0.5))

        val onTopOfBall3 = placed.moveCueBall(Vec2(1.6 + radius, 0.4))
        assertEquals(placed.layout, onTopOfBall3.layout, "an overlapping spot leaves the cue ball where it was")

        val pastTheCushion = placed.moveCueBall(Vec2(-1.0, 9.0)).layout.cueBall()?.position
        assertEquals(radius, pastTheCushion?.x ?: -1.0, 1e-9)
        assertEquals(table.widthMeters - radius, pastTheCushion?.y ?: -1.0, 1e-9)
    }

    @Test
    fun theCueBallCanBePlacedOnAShelfAndNotPastItsFallEdge() {
        val placement = BallInHandPlacement.start(tableOf(ball(3, 1.6, 0.4)), BallInHandArea.ANYWHERE)
        for (id in listOf(PocketId.HEAD_LEFT, PocketId.SIDE_RIGHT, PocketId.FOOT_RIGHT)) {
            val pocket = table.pocketById(id)
            val onShelf = pocket.mouthCenter + pocket.axisIntoPocket * (0.5 * pocket.shelfDepthMeters)
            assertEquals(onShelf, placement.moveCueBall(onShelf).layout.cueBall()?.position, "$id: on the shelf")

            val pastEdge = pocket.mouthCenter + pocket.axisIntoPocket * (pocket.shelfDepthMeters + 0.020)
            val dropped = placement.moveCueBall(pastEdge).layout.cueBall()?.position
            assertNotNull(dropped)
            assertTrue(table.playingSurface.contains(dropped, radius), "$id: past the fall edge goes back onto the surface")
            assertTrue(dropped.distanceTo(PocketGeometry.fallEdgePoint(pocket)) < 1e-5, "$id: back at the fall edge")
        }
    }

    @Test
    fun aCueBallBehindTheHeadStringCanSitOnAHeadEndShelf() {
        val pocket = table.pocketById(PocketId.HEAD_LEFT)
        val onShelf = pocket.mouthCenter + pocket.axisIntoPocket * (0.5 * pocket.shelfDepthMeters)
        val placement = BallInHandPlacement.start(tableOf(ball(3, 1.8, 0.4)), BallInHandArea.BEHIND_HEAD_STRING)

        assertEquals(onShelf, placement.moveCueBall(onShelf).layout.cueBall()?.position)
    }

    @Test
    fun aRuleSetThatNeedsTheCueBallBehindTheHeadStringKeepsItThere() {
        val head = table.headSpot()
        val placement = BallInHandPlacement.start(tableOf(ball(3, 1.8, 0.4)), BallInHandArea.BEHIND_HEAD_STRING)

        val dragged = placement.moveCueBall(Vec2(1.5, 0.3)).layout.cueBall()?.position

        assertEquals(head.x, dragged?.x)
        assertEquals(0.3, dragged?.y)
        val behind = placement.moveCueBall(Vec2(0.4, 0.3)).layout.cueBall()?.position
        assertEquals(Vec2(0.4, 0.3), behind)
    }

    @Test
    fun theStateHoldsOnlyWhileTheTableInUseIsTheTableTheFoulLeft() {
        val layout = tableOf(ball(3, 1.6, 0.4), ball(9, 2.0, 0.9))
        val rules = GameRulesState(GameType.NINE_BALL)
        val aftermath = FoulRules.aftermath(GameType.NINE_BALL, FoulKind.SCRATCH, layout, layout)
        val state = BallInHandState(FoulKind.SCRATCH, aftermath, rules)

        assertTrue(state.isFor(aftermath.layout, rules))
        assertFalse(state.isFor(aftermath.layout.withBallPosition(3, Vec2(1.7, 0.4)), rules), "a ball moved")
        assertFalse(state.isFor(aftermath.layout, GameRulesState(GameType.TEN_BALL)), "the game changed")
    }

    @Test
    fun theTableWithTheCueBallWhereThePlayerPutItIsTheNewStartOfThePlan() {
        val layout = tableOf(ball(0, 0.7, 0.635), ball(1, 1.9, 0.5), ball(2, 2.2, 0.9))
        val rules = GameRulesState(GameType.NINE_BALL)
        val afterFoul = tableOf(ball(1, 1.9, 0.5), ball(2, 2.2, 0.9))
        val placed = BallInHandPlacement.start(afterFoul, BallInHandArea.ANYWHERE).moveCueBall(Vec2(1.2, 0.6))
        val session = TableSession(layout = layout, rules = rules).afterPlayedShot(placed.layout, rules)

        val plan = RollingRunoutPlanner.start(session.layout, session.rules, PlayerProfile(), horizon = 2)

        assertEquals(placed.layout, plan.baseLayout)
        assertTrue(plan.acceptedSteps.isEmpty(), "a new start, with no accepted shots")
        val step = assertNotNull(plan.focusStep, "a plan is made from the placed cue ball")
        assertEquals(Vec2(1.2, 0.6), step.compensatedAim.geometricAim.cueBallPos, "the shot starts where the cue ball was placed")
    }
}
