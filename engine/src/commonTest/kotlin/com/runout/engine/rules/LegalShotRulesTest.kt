package com.runout.engine.rules

import com.runout.engine.math.Vec2
import com.runout.engine.model.Ball
import com.runout.engine.model.GameRulesState
import com.runout.engine.model.GameType
import com.runout.engine.model.PocketId
import com.runout.engine.model.TableLayout
import com.runout.engine.model.TableSpec
import com.runout.engine.physics.GhostBallAiming
import com.runout.engine.physics.PocketGeometry
import com.runout.engine.physics.PostShotTableSimulation
import com.runout.engine.physics.TableCollisionSimulator
import com.runout.engine.physics.TipOffset
import com.runout.engine.planner.Stroke
import com.runout.engine.planner.StrokeSampler
import com.runout.engine.profile.FoulKind
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class LegalShotRulesTest {
    private val table = TableSpec.nineFootPool()
    private val r = table.ballRadiusMeters

    /** A full-ball hit at [speedMps] that sends ball 1, at [objectAt], at [target], the cue ball [gap] behind it. */
    private fun fullHit(
        objectAt: Vec2,
        target: Vec2,
        speedMps: Double,
        gap: Double = 0.30,
        tip: TipOffset = TipOffset(),
    ): PostShotTableSimulation {
        val objectBall = Ball(1, objectAt, r)
        val direction = (target - objectAt).normalized()
        val cueBall = Ball(0, objectAt - direction * gap, r)
        val layout = TableLayout(table, listOf(cueBall, objectBall))
        val aim = GhostBallAiming.computeAimGeometryToPoint(cueBall, objectBall, target, layout.balls, table = table)
        return TableCollisionSimulator.simulatePostImpact(layout, objectBall, aim, speedMps, tip)
    }

    private fun distanceToSegment(p: Vec2, a: Vec2, b: Vec2): Double {
        val ab = b - a
        val t = ((p - a).dot(ab) / ab.lengthSquared()).coerceIn(0.0, 1.0)
        return p.distanceTo(a + ab * t)
    }

    @Test
    fun aMissThatOnlyMeetsAJawFacingIsLegalBecauseFacingsAreCushions() {
        // Ball 1 runs at the far facing of a side pocket from a steep angle, comes off it and stays in the jaws.
        val pocket = table.pocketById(PocketId.SIDE_LEFT)
        val farTip = if (pocket.jawTipA.x > pocket.jawTipB.x) pocket.jawTipA else pocket.jawTipB
        val facing = PocketGeometry.facing(pocket, farTip)
        val aimPoint = facing.tip + facing.direction * 0.005 + facing.inwardNormal * (0.5 * r)
        val simulation = fullHit(Vec2(table.lengthMeters / 2.0 - 0.25, 0.10), aimPoint, speedMps = 0.70)

        val path = assertNotNull(simulation.targetBallTrajectory)
        assertNull(path.pocketedIn, "the ball does not drop")
        val closest = path.points.drop(1).minOf { distanceToSegment(it, facing.tip, facing.end) }
        assertEquals(r, closest, 1e-3, "the ball meets the facing")
        assertEquals(0, simulation.cueBallTrajectory.cushionContacts, "the cue ball reaches no cushion")
        assertTrue(simulation.maxCushionImpactSpeedMps > 0.0, "the simulator counts the facing as a cushion contact")

        assertTrue(LegalShotRules.reachesCushionAfterContact(simulation, table))
        assertEquals(MissKind.LEGAL, LegalShotRules.missKind(simulation, table))
    }

    @Test
    fun aBallThatDiesOnAPocketShelfWithoutMeetingAFacingHasNotReachedACushion() {
        // Rolled straight down a corner pocket's axis, softly enough to stop on the shelf: no facing, no cushion.
        val pocket = table.pocketById(PocketId.FOOT_RIGHT)
        val axis = pocket.axisIntoPocket
        val start = pocket.mouthCenter - axis * 0.20
        val deepestRest = (0..80).map { 0.45 + it * 0.0025 }
            .map { fullHit(start, pocket.holeCenter, it, gap = 0.25) }
            .filter { it.targetBallTrajectory?.pocketedIn == null }
            .maxBy { (it.targetBallTrajectory!!.points.last() - pocket.mouthCenter).dot(axis) }
        val rest = deepestRest.targetBallTrajectory!!.points.last()

        assertTrue((rest - pocket.mouthCenter).dot(axis) > 0.0, "the ball rests past the mouth line, on the shelf")
        assertTrue(
            table.widthMeters - rest.y < r && table.lengthMeters - rest.x < r,
            "past the cushion lines, where the cushion is cut away by the mouth: $rest",
        )
        assertEquals(0.0, deepestRest.maxCushionImpactSpeedMps)
        assertFalse(LegalShotRules.reachesCushionAfterContact(deepestRest, table))
        assertEquals(MissKind.NO_CUSHION, LegalShotRules.missKind(deepestRest, table))
    }

    @Test
    fun aMissWhoseCueBallDrawsBackIntoAPocketIsAScratch() {
        // Ball 1 misses and runs to the head cushion; the cue ball draws straight back into the foot-right pocket.
        val corner = table.pocketById(PocketId.FOOT_RIGHT)
        val line = Vec2(-1.0, -0.3).normalized()
        val objectAt = corner.holeCenter + line * 0.50
        val simulation = fullHit(objectAt, objectAt + line, speedMps = 2.5, gap = 0.20, tip = TipOffset(verticalRatio = -0.5))

        assertNull(simulation.targetBallTrajectory?.pocketedIn)
        assertEquals(PocketId.FOOT_RIGHT, simulation.cueBallTrajectory.hitsScratchPocket)
        assertTrue(LegalShotRules.reachesCushionAfterContact(simulation, table), "ball 1 reaches the head cushion")
        assertEquals(MissKind.SCRATCH, LegalShotRules.missKind(simulation, table))
        assertEquals(FoulKind.SCRATCH, MissKind.SCRATCH.foul)
    }

    @Test
    fun aMissWhoseObjectBallRollsIntoACushionIsLegal() {
        val simulation = fullHit(Vec2(1.0, 0.40), Vec2(1.0, 0.0), speedMps = 1.2)

        assertNull(simulation.targetBallTrajectory?.pocketedIn)
        assertEquals(MissKind.LEGAL, LegalShotRules.missKind(simulation, table))
    }

    @Test
    fun theFoulsAreReadInTheOrderTheShotCardNamesThem() {
        fun kind(
            struck: Boolean = true,
            legalFirst: Boolean = true,
            pocketed: Boolean = false,
            cushion: Boolean = true,
            scratch: Boolean = false,
            offTable: Boolean = false,
        ) = LegalShotRules.missKind(struck, legalFirst, pocketed, cushion, scratch, offTable)

        assertEquals(MissKind.LEGAL, kind())
        assertEquals(MissKind.LEGAL, kind(pocketed = true, cushion = false), "a pocketed ball meets the cushion rule")
        assertEquals(MissKind.NO_CUSHION, kind(struck = false, legalFirst = false, cushion = false))
        assertEquals(MissKind.WRONG_BALL_FIRST, kind(legalFirst = false, cushion = false, scratch = true))
        assertEquals(MissKind.NO_CUSHION, kind(cushion = false, scratch = true))
        assertEquals(MissKind.SCRATCH, kind(scratch = true, offTable = true))
        assertEquals(MissKind.BALL_OFF_TABLE, kind(offTable = true))
        assertEquals(MissKind.SCRATCH, kind(pocketed = true, scratch = true), "a pot can still be a foul")
        assertTrue(MissKind.entries.filter { it != MissKind.LEGAL }.all { it.isFoul })
        assertFalse(MissKind.LEGAL.isFoul)
    }

    @Test
    fun anExecutedStrokeIsJudgedByTheSameRule() {
        val layout = TableLayout(table, listOf(Ball(0, Vec2(0.70, 0.40), r), Ball(1, Vec2(1.0, 0.40), r)))
        val objectBall = layout.ballByNumber(1)!!
        val aim = GhostBallAiming.computeAimGeometryToPoint(
            layout.cueBall()!!, objectBall, Vec2(1.5, 0.40), layout.balls, table = table,
        )
        val soft = StrokeSampler.simulateExecuted(layout, GameRulesState(GameType.NINE_BALL), Stroke(objectBall, aim, 0.5, TipOffset()))
        val firm = StrokeSampler.simulateExecuted(layout, GameRulesState(GameType.NINE_BALL), Stroke(objectBall, aim, 3.0, TipOffset()))

        assertEquals(MissKind.NO_CUSHION, soft.missKind, "a soft stroke leaves both balls in the open")
        assertFalse(soft.cushionAfterContact)
        assertEquals(MissKind.LEGAL, firm.missKind, "a firm one runs the ball into the foot cushion")
        assertEquals(soft.cushionAfterContact, LegalShotRules.reachesCushionAfterContact(soft.simulation!!, table))
    }
}
