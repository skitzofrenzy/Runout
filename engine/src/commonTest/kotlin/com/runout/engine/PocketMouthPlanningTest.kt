package com.runout.engine

import com.runout.engine.math.Vec2
import com.runout.engine.model.Ball
import com.runout.engine.model.GameRulesState
import com.runout.engine.model.GameType
import com.runout.engine.model.PocketId
import com.runout.engine.model.PocketSpec
import com.runout.engine.model.TableLayout
import com.runout.engine.model.TableSpec
import com.runout.engine.physics.GhostBallAiming
import com.runout.engine.physics.PocketGeometry
import com.runout.engine.planner.HeatZoneGenerator
import com.runout.engine.planner.MultiShotPlanner
import com.runout.engine.planner.OneShotPlanner
import com.runout.engine.snooker.SnookerStrategyPlanner
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/**
 * Planner and snooker legality on the playing surface ([com.runout.engine.physics.PlayingSurface]): a ghost ball or a
 * resting cue ball in a pocket's mouth is legal where the simulation lets a ball sit, and not where it overlaps a
 * facing, a jaw tip or the cushion noses beside the pocket, or where the cue ball's line to it meets a jaw.
 */
class PocketMouthPlanningTest {

    private val table = TableSpec.nineFootPool()
    private val r = table.ballRadiusMeters
    private val surface = table.playingSurface

    private fun ball(number: Int, x: Double, y: Double, radius: Double = r) = Ball(number, Vec2(x, y), radius)

    /**
     * Object ball 1 on the head rail near the corner, 75 mm along it: shot up the rail to HEAD_RIGHT its ghost ball
     * lies behind it, down the rail in HEAD_LEFT's mouth (y below a ball radius, off the cushion-nose rectangle).
     */
    private val railBall = ball(1, 0.03, 0.075)

    @Test
    fun aGhostBallInACornerMouthIsAcceptedAndThePlannerFindsThePot() {
        // The cue ball rests on the same shelf, below the object ball.
        val cue = ball(0, 0.02, 0.01)
        assertTrue(surface.contains(cue.position, r) && surface.contains(railBall.position, r))

        val aim = GhostBallAiming.computeAimGeometry(cue, railBall, table.pocketById(PocketId.HEAD_RIGHT), table = table)

        assertFalse(table.isWithinPlayableBounds(aim.ghostBallCenter, r), "the ghost is off the nose rectangle")
        assertTrue(surface.contains(aim.ghostBallCenter, r), "and in the mouth")
        assertTrue(abs(aim.cutAngleRadians) < GhostBallAiming.DEFAULT_MAX_CUT_ANGLE_RAD)
        assertTrue(aim.isCutPossible && aim.isCueToGhostClear && aim.isShotPlayable)

        val shots = OneShotPlanner.rankShots(TableLayout(table, listOf(cue, railBall)), GameRulesState(GameType.NINE_BALL))
        val pot = shots.firstOrNull { it.pocket.id == PocketId.HEAD_RIGHT }
        assertNotNull(pot, "the planner finds the pot up the rail")
        assertTrue(pot.makeProbability > 0.0)
        assertEquals(aim.ghostBallCenter, pot.aim.ghostBallCenter)
    }

    @Test
    fun aGhostBallOverlappingAFacingIsRejected() {
        // Shot up and away from the end rail, the ghost lies 10 mm off the end rail at y = 50 mm: its centre is within
        // a ball radius of the far jaw's facing, which runs back into the cushion from the tip at y = 80.8 mm.
        val dir = Vec2(0.5, 0.866).normalized()
        val ghost = Vec2(0.010, 0.050)
        val objectBall = Ball(1, ghost + dir * (2.0 * r), r)
        val cue = ball(0, 0.017, 0.011)
        assertTrue(surface.contains(objectBall.position, r) && surface.contains(cue.position, r))

        val aim = GhostBallAiming.computeAimGeometryToPoint(cue, objectBall, objectBall.position + dir * 1.0, table = table)

        assertEquals(ghost.x, aim.ghostBallCenter.x, 1e-9)
        assertEquals(ghost.y, aim.ghostBallCenter.y, 1e-9)
        assertTrue(abs(aim.cutAngleRadians) < GhostBallAiming.DEFAULT_MAX_CUT_ANGLE_RAD, "the cut is not what rules it out")
        assertFalse(surface.contains(aim.ghostBallCenter, r))
        assertFalse(aim.isCutPossible)
        assertFalse(aim.isShotPlayable)
    }

    @Test
    fun aCueBallLineThroughAJawTipIsRejectedAndOneBetweenTheJawsIsNot() {
        // A ball on the foot rail just beside SIDE_LEFT's mouth, shot away from the rail: its ghost is in the mouth.
        val pocket = table.pocketById(PocketId.SIDE_LEFT)
        val dir = Vec2(0.957, 0.29).normalized()
        val objectBall = ball(1, pocket.mouthCenter.x + 0.09, r)
        val target = objectBall.position + dir * 1.0

        val inMouth = ball(0, pocket.jawTipA.x + 0.025, 0.020)
        val fromMouth = GhostBallAiming.computeAimGeometryToPoint(inMouth, objectBall, target, table = table)
        assertTrue(surface.contains(fromMouth.ghostBallCenter, r))
        assertFalse(table.isWithinPlayableBounds(fromMouth.ghostBallCenter, r), "the ghost is off the nose rectangle")
        assertTrue(fromMouth.isCutPossible)
        assertTrue(fromMouth.isCueToGhostClear, "a line that stays between the jaws")

        // From the table side, low along the cloth: the cue ball would meet the near jaw tip first.
        val fromTable = ball(0, pocket.jawTipA.x - 0.35, 0.062)
        val aim = GhostBallAiming.computeAimGeometryToPoint(fromTable, objectBall, target, table = table)
        assertEquals(fromMouth.ghostBallCenter, aim.ghostBallCenter)
        assertTrue(abs(aim.cutAngleRadians) < GhostBallAiming.DEFAULT_MAX_CUT_ANGLE_RAD)
        assertTrue(aim.isCutPossible, "the ghost is legal")
        assertFalse(aim.isCueToGhostClear, "but the cue ball's line to it is not")
        assertFalse(aim.isShotPlayable)
    }

    @Test
    fun aHeatMapCellInAMouthIsScored() {
        val cue = ball(0, 1.0, 0.6)
        val layout = TableLayout(table, listOf(cue, railBall))
        // 127 x 64 cells of about 20 mm: the first cell's centre is at (10 mm, 10 mm), on the shelf of HEAD_LEFT.
        val map = HeatZoneGenerator.computeForNextBalls(layout, listOf(1), cols = 127, rows = 64)

        val shelfCell = map.cells.first { it.col == 0 && it.row == 0 }
        assertTrue(surface.contains(shelfCell.centerMeters, r), "the cell is on the shelf")
        assertFalse(table.isWithinPlayableBounds(shelfCell.centerMeters, r), "off the nose rectangle")
        assertTrue(shelfCell.value > 0.0, "a cue ball there has a shot at ball 1 up the rail: ${shelfCell.value}")
        // A cell past the fall edge would be a lost ball; a map has none, as centres lie on the nose rectangle.
        assertTrue(map.cells.all { it.value in 0.0..1.0 })
    }

    @Test
    fun aSnookerRestEstimateInAMouthStaysAndOnePastTheFallEdgeComesBackToTheEdge() {
        val snooker = TableSpec.fullSizeSnooker()
        val radius = snooker.ballRadiusMeters
        for (pocket in snooker.pockets) {
            val edge = PocketGeometry.fallEdgePoint(pocket)
            val axis = pocket.axisIntoPocket
            // Half way between the mouth line and the fall edge, on the axis: on the shelf, off the inset rectangle
            // for a corner.
            val onShelf = pocket.mouthCenter + axis * (0.5 * pocket.shelfDepthMeters)
            assertEquals(onShelf, SnookerStrategyPlanner.restingSpot(onShelf, snooker, radius), "${pocket.id} stays")

            val past = edge + axis * 0.020
            val placed = SnookerStrategyPlanner.restingSpot(past, snooker, radius)
            assertEquals(0.0, hypot(placed.x - edge.x, placed.y - edge.y), 1e-3, "${pocket.id} comes back to the edge")
            assertTrue(snooker.playingSurface.contains(placed, radius), "${pocket.id} on the surface")
        }
        // A corner estimate on the shelf is outside the nose rectangle's inset, which the old clamp would have moved.
        val corner = snooker.pockets.first { it.id == PocketId.HEAD_LEFT }
        val shelf = corner.mouthCenter + corner.axisIntoPocket * (0.5 * corner.shelfDepthMeters)
        assertFalse(snooker.isWithinPlayableBounds(shelf, radius))
    }

    /** Half way between [pocket]'s mouth line and its fall edge, on its axis: a ball hanging in the jaws. */
    private fun shelfSpot(pocket: PocketSpec) = pocket.mouthCenter + pocket.axisIntoPocket * (0.5 * pocket.shelfDepthMeters)

    private fun shelfCases() = listOf(PocketId.HEAD_LEFT, PocketId.FOOT_RIGHT, PocketId.SIDE_LEFT, PocketId.SIDE_RIGHT)

    @Test
    fun aBallHangingOnAShelfIsPottedIntoThatPocketByTheOneShotPlanner() {
        for (id in shelfCases()) {
            val pocket = table.pocketById(id)
            val hanging = Ball(1, shelfSpot(pocket), r)
            val other = ball(2, 1.60, 0.70)
            val cue = ball(0, 1.00, 0.60)
            assertTrue(surface.contains(hanging.position, r), "$id: the shelf is on the surface")
            val layout = TableLayout(table, listOf(cue, hanging, other))

            val shots = OneShotPlanner.rankShots(layout, GameRulesState(GameType.NINE_BALL))

            val pot = shots.firstOrNull { it.targetBall.number == 1 && it.pocket.id == id }
            assertNotNull(pot, "$id: a pot of the ball on the shelf into its pocket")
            assertTrue(pot.makeProbability > 0.5, "$id: a ball in the jaws is an easy pot, was ${pot.makeProbability}")
            assertTrue(surface.contains(pot.aim.ghostBallCenter, r), "$id: the ghost ball is on the surface")
        }
    }

    @Test
    fun aBallHangingOnAShelfIsPartOfTheRunoutPlan() {
        for (id in shelfCases()) {
            val pocket = table.pocketById(id)
            val hanging = Ball(10, shelfSpot(pocket), r)
            val cue = ball(0, 1.00, 0.60)
            val layout = TableLayout(table, listOf(cue, ball(1, 1.60, 0.70), hanging))
            val rules = GameRulesState(GameType.TEN_BALL)

            val plans = MultiShotPlanner.planRunout(layout, rules, horizonShots = 3)

            val step = plans.flatMap { it.steps }.firstOrNull { it.targetBall.number == 10 }
            assertNotNull(step, "$id: ball 10 has a step in a plan")
            assertEquals(id, step.pocketId)
            assertTrue(step.uncertainty.makeProbability > 0.5, "$id: make ${step.uncertainty.makeProbability}")

            // With the ball on the shelf as the one to pot, the plan opens with it.
            val first = MultiShotPlanner.planRunout(
                TableLayout(table, listOf(cue, ball(1, shelfSpot(pocket).x, shelfSpot(pocket).y), ball(2, 1.60, 0.70))),
                GameRulesState(GameType.NINE_BALL),
                horizonShots = 2,
            )
            val opening = first.mapNotNull { it.steps.firstOrNull() }.firstOrNull { it.targetBall.number == 1 }
            assertNotNull(opening, "$id: a plan opens with the ball on the shelf")
            assertEquals(id, opening.pocketId)
            assertTrue(opening.uncertainty.makeProbability > 0.5)
        }
    }
}
