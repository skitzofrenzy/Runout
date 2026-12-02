package com.runout.app.ui

import com.runout.engine.math.Vec2
import com.runout.engine.model.Ball
import com.runout.engine.model.GameRulesState
import com.runout.engine.model.GameType
import com.runout.engine.model.PlayerProfile
import com.runout.engine.model.PocketId
import com.runout.engine.model.TableLayout
import com.runout.engine.model.TableSpec
import com.runout.engine.physics.GhostBallAiming
import com.runout.engine.planner.MultiShotPlanner
import com.runout.engine.planner.OneShotPlanner
import com.runout.engine.planner.PlannedShotStep
import kotlin.math.PI
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/**
 * The lines the table draws for the object ball and the balls it moves. Ball 1 is potted into the foot-right corner past
 * ball 2, which is grazed (0.3 mm inside contact, a kiss) or just missed (2 mm outside contact).
 */
class ShotPathLinesTest {

    private val table = TableSpec.nineFootPool()
    private val r = table.ballRadiusMeters
    private val rules = GameRulesState(gameType = GameType.NINE_BALL)
    private val pocket = table.pockets.first { it.id == PocketId.FOOT_RIGHT }
    private val cue = Ball(0, Vec2(1.20, 0.50), r)
    private val one = Ball(1, Vec2(1.90, 0.85), r)
    private val nine = Ball(9, Vec2(0.40, 0.30), r)

    private fun layout(offsetFromContactMeters: Double): TableLayout {
        val dir = GhostBallAiming.computeAimGeometry(cue, one, pocket, emptyList(), table = table).objectBallDirection
        val two = Ball(2, one.position + dir * 0.20 + Vec2(-dir.y, dir.x) * (2.0 * r + offsetFromContactMeters), r)
        return TableLayout(table, listOf(cue, one, two, nine))
    }

    private val kiss = layout(-0.0003)
    private val nearMiss = layout(0.002)

    private fun planned(layout: TableLayout): PlannedShotStep {
        val step = MultiShotPlanner.planRunout(layout, rules, PlayerProfile(), horizonShots = 1).first().steps.first()
        assertEquals(1, step.targetBall.id)
        assertEquals(pocket.id, step.pocketId)
        return step
    }

    private fun angleDegrees(a: Vec2, b: Vec2): Double = abs(a.angleTo(b)) * 180.0 / PI

    @Test
    fun aKissedObjectBallIsDrawnBendingWhereItMeetsTheOtherBall() {
        val step = planned(kiss)
        val line = objectBallLine(step)
        val simulated = assertNotNull(step.uncertainty.postShotSimulation?.targetBallTrajectory)
        assertEquals(simulated.sampledPoints, line.points, "the drawn line is the simulated path")
        assertTrue(line.endsInPocket && !line.stopsShort, "the kiss still pots, so the line ends in the hole")

        val twoStart = kiss.balls.first { it.id == 2 }.position
        val contactIndex = line.points.indices.minBy { abs(line.points[it].distanceTo(twoStart) - 2.0 * r) }
        val contact = line.points[contactIndex]
        assertTrue(abs(contact.distanceTo(twoStart) - 2.0 * r) < 0.001, "a point of the line where ball 1 touches ball 2")
        val before = contact - line.points.first()
        val after = line.points.drop(contactIndex + 1).first { it.distanceTo(contact) > 0.05 } - contact
        assertTrue(angleDegrees(before, after) > 1.0, "the line turns at the contact (${angleDegrees(before, after)} degrees)")

        // Ball 2 is drawn moving like any ball the cue ball bumps: the step's moved balls, with the simulated path.
        val two = assertNotNull(step.disturbedBalls.firstOrNull { it.ballId == 2 }, "ball 2 moves")
        assertEquals(twoStart, two.drawPoints().first())
        assertTrue(two.drawPoints().last().distanceTo(twoStart) > 0.005)
    }

    @Test
    fun aNearMissIsDrawnStraightAlongTheAim() {
        val step = planned(nearMiss)
        val line = objectBallLine(step)
        assertEquals(step.uncertainty.postShotSimulation?.targetBallTrajectory?.sampledPoints, line.points)
        assertTrue(line.endsInPocket)
        // Straight from ball 1 along the aim until the pocket: no turn where ball 2 stands.
        val aim = step.compensatedAim.geometricAim
        val twoStart = nearMiss.balls.first { it.id == 2 }.position
        assertTrue(line.points.all { it.distanceTo(twoStart) > 2.0 * r })
        assertTrue(angleDegrees(aim.objectBallDirection, line.points[1] - line.points[0]) < 0.1)
        assertTrue(step.disturbedBalls.none { it.ballId == 2 })
    }

    @Test
    fun aStepWithoutASimulationKeepsTheStraightPotLine() {
        val step = planned(nearMiss)
        val bare = step.copy(uncertainty = step.uncertainty.copy(postShotSimulation = null))
        val line = objectBallLine(bare)
        assertEquals(listOf(step.targetBall.position, step.pocketCenter), line.points)
        assertFalse(line.endsInPocket)
        assertFalse(line.stopsShort)
    }

    @Test
    fun theShotOverlayDrawsTheSimulatedStrokeWhenTheShotCarriesIt() {
        // A kiss on the line: the one-shot planner simulates the stroke and the table draws that simulation.
        val shot = OneShotPlanner.rankShots(kiss, rules).single { it.targetBall.id == 1 && it.pocket.id == pocket.id }
        val simulation = assertNotNull(shot.postShotSimulation)
        val line = assertNotNull(objectBallLine(shot, table))
        assertEquals(simulation.targetBallTrajectory?.sampledPoints, line.points)
        assertEquals(simulation.cueBallTrajectory, recommendedCueBallPath(shot))
        assertEquals(simulation.disturbedBalls, movedBalls(shot))
    }

    @Test
    fun withoutASimulationTheShotOverlayKeepsTheStraightLineToTheAimPoint() {
        val clear = TableLayout(table, listOf(cue, one, nine))
        val shot = OneShotPlanner.rankShots(clear, rules).first { it.targetBall.id == 1 && it.pocket.id == pocket.id }
        assertEquals(null, shot.postShotSimulation)
        val line = assertNotNull(objectBallLine(shot, table))
        assertEquals(listOf(shot.aim.objectBallPos, shot.aim.pocketAimPos), line.points)
        assertFalse(line.endsInPocket)
        assertEquals(shot.cueBallPaths[shot.recommendedSpin], recommendedCueBallPath(shot))
        assertTrue(movedBalls(shot).isEmpty())

        // The ranking the app draws from simulates every recommended stroke.
        val simulated = OneShotPlanner.rankShots(clear, rules, simulateRecommendedStroke = true)
        assertTrue(simulated.isNotEmpty() && simulated.all { it.postShotSimulation != null })
    }
}
