package com.runout.engine

import com.runout.engine.math.Vec2
import com.runout.engine.model.Ball
import com.runout.engine.model.PocketId
import com.runout.engine.model.PocketKind
import com.runout.engine.model.PocketPreset
import com.runout.engine.model.PocketSpec
import com.runout.engine.model.TableLayout
import com.runout.engine.model.TableSpec
import com.runout.engine.physics.BallMotion
import com.runout.engine.physics.BallMotionPhase
import com.runout.engine.physics.BallState
import com.runout.engine.physics.CueBallSpinPreset
import com.runout.engine.physics.CueBallTrajectory
import com.runout.engine.physics.CushionContact
import com.runout.engine.physics.GhostBallAiming
import com.runout.engine.physics.MotionPhysics
import com.runout.engine.physics.PocketGeometry
import com.runout.engine.physics.TableCollisionSimulator
import com.runout.engine.physics.TipOffset
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Pockets with a real mouth: the facings and the fall edge per preset, the shelf a slow ball can stop on, the drop
 * when the centre passes the fall edge, rebounds off a facing and rattles between the two, all checked against the
 * numbers of `docs/research/physics.md` (Pockets: mouth, shelf and fall edge).
 */
class PocketMouthTest {

    private val table = TableSpec.nineFootPool()
    private val r = table.ballRadiusMeters
    private val g = MotionPhysics.GRAVITY_M_S2
    private val headLeft = table.pocketById(PocketId.HEAD_LEFT)
    private val sideLeft = table.pocketById(PocketId.SIDE_LEFT)

    private fun mm(meters: Double) = meters * 1000.0
    private fun deg(rad: Double) = rad * 180.0 / PI

    private fun trace(state: BallState, onTable: TableSpec = table, maxCushions: Int = Int.MAX_VALUE): CueBallTrajectory =
        TableCollisionSimulator.traceCueBall(onTable, state, onTable.ballRadiusMeters, CueBallSpinPreset.STUN, 0.0, 0.0, maxCushions = maxCushions)

    /** Distance from [p] to [facing]. */
    private fun distanceToFacing(p: Vec2, facing: PocketGeometry.Facing): Double {
        val rel = p - facing.tip
        val s = rel.dot(facing.direction).coerceIn(0.0, facing.lengthMeters)
        return (rel - facing.direction * s).length()
    }

    private fun pocketOf(spec: TableSpec, kind: PocketKind): PocketSpec = spec.pockets.first { it.kind == kind }

    @Test
    fun throatWidthPerPresetMatchesThePhysicsNote() {
        // Throat m - 2 (c / sin(alpha)) sin(theta) with c = 50.8 mm, in mm: corner and side per preset.
        val expected = mapOf(
            PocketPreset.TOURNAMENT to (94.19 to 101.67),
            PocketPreset.PRO_CUT to (90.80 to 99.78),
            PocketPreset.BAR_BOX to (106.92 to 113.04),
        )
        for ((preset, throats) in expected) {
            val spec = TableSpec.nineFootPool(pocketPreset = preset)
            assertEquals(throats.first, mm(PocketGeometry.throatWidth(pocketOf(spec, PocketKind.CORNER))), 0.01, "$preset corner")
            assertEquals(throats.second, mm(PocketGeometry.throatWidth(pocketOf(spec, PocketKind.SIDE))), 0.01, "$preset side")
        }
        val snooker = TableSpec.fullSizeSnooker()
        assertEquals(86.6, mm(pocketOf(snooker, PocketKind.CORNER).mouthWidthMeters), 1e-9)
        assertEquals(105.0, mm(pocketOf(snooker, PocketKind.SIDE).mouthWidthMeters), 1e-9)
        assertEquals(72.82, mm(PocketGeometry.throatWidth(pocketOf(snooker, PocketKind.CORNER))), 0.01)
        assertEquals(87.09, mm(PocketGeometry.throatWidth(pocketOf(snooker, PocketKind.SIDE))), 0.01)
        // The facing itself: 82.5 mm for a Tournament corner, 52.4 mm for a Tournament side.
        assertEquals(82.51, mm(PocketGeometry.facingLength(headLeft)), 0.01)
        assertEquals(52.36, mm(PocketGeometry.facingLength(sideLeft)), 0.01)
        // Every throat is wider than the ball, so a ball cannot wedge between the facings.
        for (spec in PocketPreset.entries.map { TableSpec.nineFootPool(pocketPreset = it) } + snooker) {
            for (pocket in spec.pockets) {
                assertTrue(PocketGeometry.throatWidth(pocket) > 2.0 * spec.ballRadiusMeters, "${spec.pocketPreset} ${pocket.id}")
            }
        }
    }

    @Test
    fun theFallEdgeLiesAtTheShelfDepthOnTheAxisAndRecedesTowardTheFacings() {
        for (spec in PocketPreset.entries.map { TableSpec.nineFootPool(pocketPreset = it) } + TableSpec.fullSizeSnooker()) {
            val preset = assertNotNull(spec.pocketPreset)
            for (pocket in spec.pockets) {
                val corner = pocket.kind == PocketKind.CORNER
                val shelf = if (corner) preset.cornerShelfMeters else preset.sideShelfMeters
                val radius = if (corner) preset.cornerHoleRadiusMeters else preset.sideHoleRadiusMeters
                val edge = PocketGeometry.fallEdgePoint(pocket)
                assertEquals(shelf, (edge - pocket.mouthCenter).dot(pocket.axisIntoPocket), 1e-12)
                assertEquals(radius, edge.distanceTo(pocket.holeCenter), 1e-12)
                // A centre a hundredth of a millimetre short of the edge is on the shelf; one past it has dropped.
                assertFalse(PocketGeometry.isPastFallEdge(edge - pocket.axisIntoPocket * 1e-5, pocket), "${spec.pocketPreset} ${pocket.id}")
                assertTrue(PocketGeometry.isPastFallEdge(edge + pocket.axisIntoPocket * 1e-5, pocket), "${spec.pocketPreset} ${pocket.id}")
                // Both facings end on the fall edge, short of the back of the cushion.
                for (tip in listOf(pocket.jawTipA, pocket.jawTipB)) {
                    val facing = PocketGeometry.facing(pocket, tip)
                    assertTrue(facing.reachesFallEdge)
                    assertEquals(radius, facing.end.distanceTo(pocket.holeCenter), 1e-9)
                    assertTrue(facing.lengthMeters > 0.0 && facing.lengthMeters < PocketGeometry.facingLength(pocket))
                }
            }
        }
        // Tournament corner: the edge is 12.7 mm short of the corner of the nose rectangle (m/2 - 44.5 mm).
        assertEquals(12.65, mm(PocketGeometry.fallEdgePoint(headLeft).length()), 0.01)
        // Tournament side: 4.8 mm behind the nose line.
        assertEquals(-4.8, mm(PocketGeometry.fallEdgePoint(sideLeft).y), 1e-9)
        // The arc recedes toward the facings: 16 mm farther back 45 mm off a corner's axis, 19 mm 51 mm off a side's.
        fun recession(pocket: PocketSpec, offAxis: Double): Double {
            val rh = pocket.holeRadiusMeters
            return rh - sqrt(rh * rh - offAxis * offAxis)
        }
        assertEquals(16.4, mm(recession(headLeft, 0.045)), 0.1)
        assertEquals(19.6, mm(recession(sideLeft, 0.051)), 0.1)
    }

    @Test
    fun aSlowBallRollingStraightInStopsOnTheShelfAndAFasterOneDrops() {
        // A rolling ball that crosses the mouth at v reaches an edge s behind it only if v > sqrt(2 muR g s):
        // 0.0934 m/s for a Tournament corner (s = 44.5 mm) with muR = 0.010.
        val muR = table.cloth.rollingResistanceMuR
        for (pocket in listOf(headLeft, sideLeft)) {
            val stopSpeed = sqrt(2.0 * muR * g * pocket.shelfDepthMeters)
            if (pocket == headLeft) assertEquals(0.0934, stopSpeed, 0.0001)
            val run = 0.30
            fun rollIn(speedAtMouth: Double): CueBallTrajectory {
                val start = pocket.mouthCenter - pocket.axisIntoPocket * run
                val v0 = sqrt(speedAtMouth * speedAtMouth + 2.0 * muR * g * run)
                return trace(BallState.rolling(start, pocket.axisIntoPocket * v0))
            }
            val short = rollIn(0.99 * stopSpeed)
            assertNull(short.hitsScratchPocket, "${pocket.id}: just under the stop speed it stays on the table")
            val rest = short.points.last()
            val depth = (rest - pocket.mouthCenter).dot(pocket.axisIntoPocket)
            assertTrue(depth > 0.0 && depth < pocket.shelfDepthMeters, "${pocket.id}: it rests on the shelf, ${mm(depth)} mm in")
            // At 0.99 of the stop speed it covers 0.98 of the shelf.
            assertEquals(0.99 * 0.99 * pocket.shelfDepthMeters, depth, 1e-6)
            assertTrue(table.playingSurface.contains(rest, r))
            assertEquals(0, short.cushionContacts)
            assertEquals(pocket.id, rollIn(1.01 * stopSpeed).hitsScratchPocket, "${pocket.id}: just over it drops")
        }
    }

    @Test
    fun aBallDropsWhenItsCentrePassesTheFallEdge() {
        for (pocket in listOf(headLeft, sideLeft)) {
            for (speed in listOf(0.5, 2.0, 5.0)) {
                val start = pocket.mouthCenter - pocket.axisIntoPocket * 0.4 + (pocket.jawTipB - pocket.jawTipA).normalized() * 0.005
                val path = trace(BallState.rolling(start, pocket.axisIntoPocket * speed))
                assertEquals(pocket.id, path.hitsScratchPocket, "${pocket.id} at $speed m/s")
                // The last points are where the centre met the fall edge and the hole centre.
                val dropAt = path.points[path.points.size - 2]
                assertEquals(pocket.holeRadiusMeters, dropAt.distanceTo(pocket.holeCenter), 1e-6)
                assertEquals(pocket.holeCenter, path.points.last())
                assertEquals(0, path.cushionContacts, "${pocket.id} at $speed m/s: straight in, it touches no facing")
            }
        }
    }

    @Test
    fun aFacingHitAtThirtyDegreesReboundsPerTheCushionModel() {
        // A ball rolling at 1 m/s meets a Tournament corner's facing 30° from its normal, a third of the way along it.
        val facing = PocketGeometry.facing(headLeft, headLeft.jawTipA)
        val contactCentre = facing.tip + facing.direction * (facing.lengthMeters / 3.0) + facing.inwardNormal * r
        val incoming = (-facing.inwardNormal).rotate(30.0 * PI / 180.0).let { v ->
            // Of the two 30° directions, take the one heading deeper into the pocket.
            if (v.dot(headLeft.axisIntoPocket) > 0.0) v else (-facing.inwardNormal).rotate(-30.0 * PI / 180.0)
        }
        val motion = BallMotion(table.cloth)
        val speedAtContact = 1.0
        val run = 0.05
        val v0 = sqrt(speedAtContact * speedAtContact + 2.0 * table.cloth.rollingResistanceMuR * g * run)
        val start = contactCentre - incoming * run
        assertTrue(table.playingSurface.contains(start, r))
        val path = trace(BallState.rolling(start, incoming * v0), maxCushions = 1)
        assertEquals(1, path.cushionContacts)
        val contact = path.points[1]
        assertEquals(0.0, contact.distanceTo(contactCentre), 1e-6)

        // The cushion model's answer for that arrival, and the path the cloth then gives it.
        val arriving = BallState.rolling(contactCentre, incoming * speedAtContact)
        val leaving = CushionContact.rebound(arriving, facing.inwardNormal, PocketGeometry.facingContactCloth(table.cloth))
        val departureFromNormal = deg(atan2(abs(leaving.velocity.dot(facing.direction)), leaving.velocity.dot(facing.inwardNormal)))
        // As off a cushion with the default cloth: 30° in leaves at about 27° from the normal.
        assertEquals(27.0, departureFromNormal, 1.0)
        assertEquals(BallMotionPhase.SLIDING, motion.phaseOf(leaving))
        // Every point the simulation recorded after the contact lies on that path.
        val after = path.sampledPoints.dropWhile { it.distanceTo(contact) > 1e-6 }.drop(1).take(6)
        assertTrue(after.isNotEmpty())
        val predicted = (0..4000).map { motion.advance(leaving, it * 0.0005).position }
        for (p in after) {
            val miss = predicted.minOf { it.distanceTo(p) }
            assertTrue(miss < 2e-4, "a point ${mm(miss)} mm off the cushion model's path")
        }
    }

    @Test
    fun aBallEnteringOffLineRattlesBetweenBothFacings() {
        // A ball running down the head rail into the head-left corner, 5 degrees off the rail (50 degrees off the
        // pocket's axis), aimed 30 mm to the side of the middle of the mouth.
        val pocket = headLeft
        val across = (pocket.jawTipB - pocket.jawTipA).normalized()
        val off = -50.0 * PI / 180.0
        val direction = pocket.axisIntoPocket * cos(off) + across * sin(off)
        val start = pocket.mouthCenter - across * 0.030 - direction * 0.3
        val facingA = PocketGeometry.facing(pocket, pocket.jawTipA)
        val facingB = PocketGeometry.facing(pocket, pocket.jawTipB)
        fun facingsHit(path: CueBallTrajectory): List<String> = path.points.drop(1).mapNotNull {
            when {
                abs(distanceToFacing(it, facingA) - r) < 1e-6 -> "A"
                abs(distanceToFacing(it, facingB) - r) < 1e-6 -> "B"
                else -> null
            }
        }
        // At 1 m/s it goes from one facing to the other and back, and drops.
        val soft = trace(BallState.rolling(start, direction * 1.0))
        assertEquals(listOf("A", "B", "A"), facingsHit(soft))
        assertEquals(pocket.id, soft.hitsScratchPocket)
        // At 2.5 m/s it rattles between them and comes back out onto the table.
        val firm = trace(BallState.rolling(start, direction * 2.5))
        assertEquals(listOf("A", "B", "A", "B"), facingsHit(firm))
        assertNull(firm.hitsScratchPocket)
        assertTrue(table.playingSurface.contains(firm.points.last(), r))
    }

    @Test
    fun aBallOnTheShelfAtTheStartIsNotPotted() {
        val onShelf = PocketGeometry.fallEdgePoint(headLeft) - headLeft.axisIntoPocket * 0.005
        val corner = Vec2(r, r)
        for (p in listOf(onShelf, corner, sideLeft.mouthCenter)) {
            assertTrue(table.pockets.none { PocketGeometry.containsRestingBall(p, it, r) }, "$p is on the table")
            assertTrue(table.playingSurface.contains(p, r), "$p fits on the slate")
        }
        // A shot elsewhere on the table leaves both balls where they are.
        val cue = Ball(0, Vec2(1.20, 0.60), r)
        val objectBall = Ball(1, Vec2(1.60, 0.70), r)
        val shelfBall = Ball(2, onShelf, r)
        val cornerBall = Ball(3, Vec2(table.lengthMeters - r, r), r)
        val layout = TableLayout(table, listOf(cue, objectBall, shelfBall, cornerBall))
        val aim = GhostBallAiming.computeAimGeometryToPoint(cue, objectBall, Vec2(2.0, 0.9), table = table)
        val sim = TableCollisionSimulator.simulatePostImpact(layout, objectBall, aim, 0.8, TipOffset())
        assertTrue(sim.disturbedBalls.none { it.pocketedIn != null })
        assertEquals(onShelf, sim.resultingLayout.balls.first { it.number == 2 }.position)
        assertEquals(cornerBall.position, sim.resultingLayout.balls.first { it.number == 3 }.position)
        // A cue ball placed on the shelf is not a scratch either.
        val fromShelf = trace(BallState.rolling(onShelf, -headLeft.axisIntoPocket * 0.3))
        assertNull(fromShelf.hitsScratchPocket)
        // A ball whose centre is past the fall edge at the start is in the pocket.
        val past = PocketGeometry.fallEdgePoint(headLeft) + headLeft.axisIntoPocket * 0.002
        assertTrue(PocketGeometry.containsRestingBall(past, headLeft, r))
        assertEquals(headLeft.id, trace(BallState(past)).hitsScratchPocket)
    }
}
