package com.runout.engine.rules

import com.runout.engine.math.Vec2
import com.runout.engine.model.Ball
import com.runout.engine.model.GameType
import com.runout.engine.model.TableLayout
import com.runout.engine.model.TableSpec
import com.runout.engine.profile.FoulKind
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class FoulRulesTest {
    private val table = TableSpec.nineFootPool()
    private val radius = table.ballRadiusMeters

    private fun layoutOf(vararg balls: Ball) = TableLayout(table, balls.toList())

    private fun ball(number: Int, x: Double, y: Double) = Ball(number, Vec2(x, y), radius)

    @Test
    fun wpaGivesBallInHandAnywhereAndRespotsTheNineAndTenButLosesTheRackWithTheEight() {
        assertEquals(BallInHandArea.ANYWHERE, FoulRules.ballInHandArea())
        assertTrue(FoulRules.respotsGameBall(GameType.NINE_BALL))
        assertTrue(FoulRules.respotsGameBall(GameType.TEN_BALL))
        assertFalse(FoulRules.respotsGameBall(GameType.EIGHT_BALL))
        assertTrue(FoulRules.losesRack(GameType.EIGHT_BALL))
        assertFalse(FoulRules.losesRack(GameType.NINE_BALL))
        assertFalse(FoulRules.losesRack(GameType.TEN_BALL))
    }

    @Test
    fun theNineGoesBackOnTheFootSpotWhenItIsFree() {
        val before = layoutOf(ball(0, 0.7, 0.6), ball(7, 1.5, 0.4), ball(9, 2.0, 0.9))
        val after = layoutOf(ball(7, 1.5, 0.4), ball(0, 1.1, 0.5))

        val aftermath = FoulRules.aftermath(GameType.NINE_BALL, FoulKind.OTHER, before, after)

        assertTrue(aftermath.gameBallRespotted)
        assertFalse(aftermath.rackLost)
        assertEquals(9, aftermath.gameBallNumber)
        assertEquals(table.footSpot(), aftermath.layout.ballByNumber(9)?.position)
        assertEquals(listOf(0, 7, 9), aftermath.layout.balls.map { it.number })
        assertFalse(aftermath.layout.hasOverlappingBalls())
    }

    @Test
    fun theTenGoesBackOnTheFootSpotInTenBall() {
        val before = layoutOf(ball(0, 0.7, 0.6), ball(10, 2.0, 0.9))
        val after = layoutOf(ball(0, 0.7, 0.6))

        val aftermath = FoulRules.aftermath(GameType.TEN_BALL, FoulKind.OTHER, before, after)

        assertTrue(aftermath.gameBallRespotted)
        assertEquals(10, aftermath.gameBallNumber)
        assertEquals(table.footSpot(), aftermath.layout.ballByNumber(10)?.position)
    }

    @Test
    fun aCoveredFootSpotTakesTheBallAsCloseBehindItAsItFits() {
        val foot = table.footSpot()
        // A ball sits on the spot, and another touches it from behind on the line to the foot cushion.
        val blocker = ball(5, foot.x, foot.y)
        val behind = ball(6, foot.x + 2 * radius, foot.y)
        val before = layoutOf(ball(0, 0.7, 0.6), blocker, behind, ball(9, 2.0, 0.9))
        val after = layoutOf(ball(0, 0.7, 0.6), blocker, behind)

        val aftermath = FoulRules.aftermath(GameType.NINE_BALL, FoulKind.OTHER, before, after)

        val nine = assertNotNull(aftermath.layout.ballByNumber(9)).position
        assertEquals(foot.y, nine.y, 1e-12)
        assertTrue(nine.x > behind.position.x + 2 * radius - 1e-9, "behind the ball that is behind the spot")
        assertEquals(behind.position.x + 2 * radius, nine.x, 1e-3, "and no further back than it needs to be")
        assertFalse(aftermath.layout.hasOverlappingBalls())
    }

    @Test
    fun aBallOffTheLineDoesNotMoveTheRespot() {
        val foot = table.footSpot()
        // A ball two ball-widths off the line never touches a ball on it.
        val aside = ball(4, foot.x + 0.05, foot.y + 4 * radius)
        val before = layoutOf(ball(0, 0.7, 0.6), aside, ball(9, 2.0, 0.9))
        val after = layoutOf(ball(0, 0.7, 0.6), aside)

        assertEquals(foot, FoulRules.aftermath(GameType.NINE_BALL, FoulKind.OTHER, before, after).layout.ballByNumber(9)?.position)
    }

    @Test
    fun aCueBallOnTheFootSpotAlsoMakesWayForTheNine() {
        val foot = table.footSpot()
        val cue = ball(0, foot.x, foot.y)
        val before = layoutOf(ball(0, 0.7, 0.6), ball(9, 2.0, 0.9))
        val after = layoutOf(cue)

        val nine = assertNotNull(FoulRules.aftermath(GameType.NINE_BALL, FoulKind.OTHER, before, after).layout.ballByNumber(9)).position
        assertTrue(nine.distanceTo(cue.position) >= 2 * radius)
        assertTrue(nine.x > foot.x)
    }

    @Test
    fun withNoRoomBehindTheSpotTheBallGoesInFrontOfIt() {
        val foot = table.footSpot()
        // The line is full from the foot spot to the foot cushion: balls touching, the last one against the cushion.
        val wall = generateSequence(foot.x) { it + 2 * radius }
            .takeWhile { it <= table.lengthMeters - radius + 1e-9 }
            .mapIndexed { i, x -> ball(20 + i, x, foot.y) }
            .toList()
        val before = TableLayout(table, wall + ball(9, 1.0, 0.3))
        val after = TableLayout(table, wall)

        val nine = assertNotNull(FoulRules.aftermath(GameType.NINE_BALL, FoulKind.OTHER, before, after).layout.ballByNumber(9)).position
        assertTrue(nine.x < foot.x, "in front of the foot spot, the only side with room")
        assertFalse(TableLayout(table, wall + Ball(9, nine, radius)).hasOverlappingBalls())
    }

    @Test
    fun aLayoutWithNoRoomAnywhereOnTheLineGivesNoRespot() {
        // Balls shoulder to shoulder from cushion to cushion on the foot spot's line.
        val full = generateSequence(radius) { it + 2 * radius }
            .takeWhile { it <= table.lengthMeters - radius + 1e-9 }
            .mapIndexed { i, x -> ball(20 + i, x, table.footSpot().y) }
            .toList()
        assertNull(FoulRules.gameBallRespot(TableLayout(table, full)))
    }

    @Test
    fun theEightOnAFoulLosesTheRackAndIsNotPutBack() {
        val before = layoutOf(ball(0, 0.7, 0.6), ball(3, 1.5, 0.4), ball(8, 2.0, 0.9))
        val after = layoutOf(ball(0, 1.0, 0.5), ball(3, 1.5, 0.4))

        val aftermath = FoulRules.aftermath(GameType.EIGHT_BALL, FoulKind.OTHER, before, after)

        assertTrue(aftermath.rackLost)
        assertFalse(aftermath.gameBallRespotted)
        assertNull(aftermath.layout.ballByNumber(8))
    }

    @Test
    fun aGameBallThatStayedOnTheTableChangesNothing() {
        val before = layoutOf(ball(0, 0.7, 0.6), ball(9, 2.0, 0.9))
        val after = layoutOf(ball(0, 1.0, 0.5), ball(9, 2.0, 0.9))

        val aftermath = FoulRules.aftermath(GameType.NINE_BALL, FoulKind.OTHER, before, after)

        assertFalse(aftermath.gameBallRespotted)
        assertFalse(aftermath.rackLost)
        assertEquals(after, aftermath.layout)
        assertEquals(BallInHandArea.ANYWHERE, aftermath.ballInHand)
    }

    @Test
    fun aGameBallThatWasNeverOnTheTableIsNotConjured() {
        val before = layoutOf(ball(0, 0.7, 0.6), ball(3, 2.0, 0.9))
        val after = layoutOf(ball(0, 1.0, 0.5), ball(3, 2.0, 0.9))

        assertFalse(FoulRules.aftermath(GameType.EIGHT_BALL, FoulKind.OTHER, before, after).rackLost)
        assertNull(FoulRules.aftermath(GameType.NINE_BALL, FoulKind.OTHER, before, after).layout.ballByNumber(9))
    }

    @Test
    fun aScratchTakesTheCueBallOffTheTableEvenWhenTheBallsWereEnteredWithItOnIt() {
        val before = layoutOf(ball(0, 0.7, 0.6), ball(3, 1.5, 0.4), ball(9, 2.0, 0.9))
        val after = layoutOf(ball(0, 1.1, 0.5), ball(3, 1.5, 0.4), ball(9, 2.0, 0.9))

        val scratch = FoulRules.aftermath(GameType.NINE_BALL, FoulKind.SCRATCH, before, after)
        val other = FoulRules.aftermath(GameType.NINE_BALL, FoulKind.OTHER, before, after)

        assertNull(scratch.layout.cueBall())
        assertEquals(listOf(3, 9), scratch.layout.balls.map { it.number })
        assertNotNull(other.layout.cueBall(), "any other foul leaves the cue ball where it stopped")
    }

    @Test
    fun aMadeNineWithAScratchGoesBackOnTheSpotAndTheCueBallComesOff() {
        val before = layoutOf(ball(0, 0.7, 0.6), ball(9, 2.0, 0.9))
        val after = layoutOf(ball(0, 1.1, 0.5))

        val aftermath = FoulRules.aftermath(GameType.NINE_BALL, FoulKind.SCRATCH, before, after)

        assertEquals(listOf(9), aftermath.layout.balls.map { it.number })
        assertTrue(aftermath.gameBallRespotted)
    }

    @Test
    fun aNineOrTenPottedOnAFoulInEightBallIsAnOrdinaryBall() {
        val before = layoutOf(ball(0, 0.7, 0.6), ball(8, 1.2, 0.3), ball(9, 2.0, 0.9))
        val after = layoutOf(ball(0, 1.0, 0.5), ball(8, 1.2, 0.3))

        val aftermath = FoulRules.aftermath(GameType.EIGHT_BALL, FoulKind.OTHER, before, after)

        assertFalse(aftermath.rackLost, "the 8 is still on the table")
        assertNull(aftermath.layout.ballByNumber(9))
    }
}
