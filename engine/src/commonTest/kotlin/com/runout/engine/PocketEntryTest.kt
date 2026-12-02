package com.runout.engine

import com.runout.engine.math.Vec2
import com.runout.engine.model.Ball
import com.runout.engine.model.PlayerProfile
import com.runout.engine.model.PocketId
import com.runout.engine.model.PocketPreset
import com.runout.engine.model.PocketSpec
import com.runout.engine.model.TableLayout
import com.runout.engine.model.TableSpec
import com.runout.engine.physics.BallMotion
import com.runout.engine.physics.BallState
import com.runout.engine.physics.CueBallSpinPreset
import com.runout.engine.physics.GhostBallAiming
import com.runout.engine.physics.PocketEntry
import com.runout.engine.physics.PocketGeometry
import com.runout.engine.physics.TableCollisionSimulator
import com.runout.engine.physics.TipOffset
import com.runout.engine.planner.ExecutionErrorModel
import kotlin.math.PI
import kotlin.math.abs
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
 * The entry window of the make probability ([PocketEntry.window]) against the table simulation, which decides what
 * drops by the same rule: the centre over the fall edge, the facings and tips as walls, a ball that stops on the shelf
 * left on the table.
 */
class PocketEntryTest {
    private fun deg(rad: Double) = rad * 180.0 / PI

    /**
     * Width, in degrees, of the directions from [from] at which a single ball rolled at [pocket] (arriving at the mouth
     * line at [arrival]) drops in the full simulation, from a sweep at [steps] lines across the mouth span.
     */
    private fun simulatedWidthDeg(table: TableSpec, from: Vec2, pocket: PocketSpec, arrival: Double, steps: Int = 2_000): Double {
        val r = table.ballRadiusMeters
        val span = PocketEntry.mouthSpan(from, pocket)
        val arc = assertNotNull(span.arcs.firstOrNull())
        val motion = BallMotion(table.cloth)
        var dropped = 0
        for (k in 0 until steps) {
            val u = span.direction(arc.lo + arc.width * (k + 0.5) / steps)
            val toMouth = assertNotNull(PocketEntry.distanceToMouthLine(from, u, pocket))
            val speed = sqrt(arrival * arrival + 2.0 * motion.rollingDeceleration * toMouth)
            val trace = TableCollisionSimulator.traceCueBall(table, BallState.rolling(from, u * speed), r, CueBallSpinPreset.STUN, 0.0, 0.0)
            if (trace.hitsScratchPocket == pocket.id) dropped++
        }
        return deg(arc.width) * dropped / steps
    }

    @Test
    fun theWindowWidthMatchesASimulatedSweepForEveryPreset() {
        val tables = PocketPreset.entries.filter { it != PocketPreset.SNOOKER }.map { TableSpec.nineFootPool().withPocketPreset(it) } +
            TableSpec.fullSizeSnooker()
        val report = StringBuilder("entry window against a simulated sweep (degrees):")
        for (table in tables) {
            val r = table.ballRadiusMeters
            for (id in listOf(PocketId.HEAD_LEFT, PocketId.SIDE_LEFT)) {
                val pocket = table.pocketById(id)
                // On the pocket's axis and 30 degrees off it, 1 m from the mouth.
                for (off in listOf(0.0, 30.0)) {
                    val along = (-pocket.axisIntoPocket).rotate(off * PI / 180.0)
                    val from = pocket.mouthCenter + along * 1.0
                    for (arrival in listOf(0.4, 1.6)) {
                        val model = deg(PocketEntry.window(table, from, pocket, r, arrival).widthRadians)
                        val simulated = simulatedWidthDeg(table, from, pocket, arrival)
                        report.append(" ${table.pocketPreset} $id ${off.toInt()}° ${arrival}m/s ${"%.3f".format(model)}/${"%.3f".format(simulated)};")
                        assertEquals(simulated, model, 0.2, "${table.pocketPreset} $id at $off° and $arrival m/s")
                    }
                }
            }
        }
        println(report)
    }

    @Test
    fun aSoftPotThatHangsIsAMissAndLeavesTheBallInTheMouth() {
        val table = TableSpec.nineFootPool()
        val r = table.ballRadiusMeters
        val pocket = table.pocketById(PocketId.HEAD_LEFT)
        val axis = pocket.axisIntoPocket
        val objectBall = Ball(1, pocket.mouthCenter - axis * 0.30, r)
        val cue = Ball(0, objectBall.position - axis * 0.40, r)
        val layout = TableLayout(table, listOf(cue, objectBall))
        val aim = GhostBallAiming.computeAimGeometry(cue, objectBall, pocket, layout.balls, table = table)
        // The softest stroke at which the simulated object ball gets past the mouth line: it dies on the 44.5 mm shelf.
        var speed = 0.20
        var simulation = TableCollisionSimulator.simulatePostImpact(layout, objectBall, aim, speed, TipOffset())
        fun restOf(sim: com.runout.engine.physics.PostShotTableSimulation): Vec2? = sim.resultingLayout.ballByNumber(1)?.position
        while (!simulation.targetBallPotted && (restOf(simulation)!! - pocket.mouthCenter).dot(axis) <= 0.0) {
            speed += 0.002
            simulation = TableCollisionSimulator.simulatePostImpact(layout, objectBall, aim, speed, TipOffset())
        }
        assertFalse(simulation.targetBallPotted, "a ball that dies on the shelf does not drop")
        val rest = assertNotNull(restOf(simulation))
        assertTrue((rest - pocket.mouthCenter).dot(axis) > 0.0, "it rests past the mouth line, in the jaws: $rest")
        assertFalse(PocketGeometry.isPastFallEdge(rest, pocket))
        // The make model agrees: the ball reaches the mouth line, too slowly to cross the shelf.
        val arrival = assertNotNull(
            ExecutionErrorModel.potArrivalSpeedMps(table, aim, speed, TipOffset(), ExecutionErrorModel.mouthDistanceMeters(aim, pocket)),
        )
        assertTrue(arrival * arrival < 2.0 * table.cloth.rollingResistanceMuR * 9.80665 * pocket.shelfDepthMeters, "arrival $arrival m/s")
        val steady = PlayerProfile(aimErrorStdRad = 1e-4)
        val make = ExecutionErrorModel.makeProbability(table, objectBall, r, pocket, aim, speed, TipOffset(), steady, layout.balls)
        // Only the speed error's firmer node can carry the ball over the edge.
        assertTrue(make < 1.0 / 6.0 + 1e-9, "make probability of the hanging pot $make")
    }

    @Test
    fun noLineOutsideTheMouthSpanGoesInAndCanPotSeesRailShots() {
        val table = TableSpec.nineFootPool()
        val r = table.ballRadiusMeters
        val corner = table.pocketById(PocketId.HEAD_LEFT)
        for (deg in listOf(1.0, 5.0, 20.0, 45.0)) {
            val a = deg * PI / 180.0
            val from = corner.mouthCenter + Vec2(cos(a), sin(a)) * 0.9
            val span = PocketEntry.mouthSpan(from, corner)
            val arc = assertNotNull(span.arcs.firstOrNull())
            for (v in PocketEntry.ARRIVAL_SPEED_KNOTS_MPS) {
                val window = PocketEntry.window(table, from, corner, r, v)
                for (w in window.arcs) {
                    assertTrue(w.lo >= arc.lo - 1e-12 && w.hi <= arc.hi + 1e-12, "at $deg° and $v m/s: ${window.arcs} outside $arc")
                }
            }
        }
        // A ball frozen on the rail: no straight line, but the planners still see the pot.
        val frozen = Vec2(1.0, r)
        assertFalse(PocketGeometry.entryWindow(frozen, corner, r).isOpen)
        assertTrue(PocketEntry.canPot(frozen, corner, r, table))
        assertFalse(PocketEntry.canPot(frozen, corner, r))
        assertNull(PocketEntry.window(table, corner.holeCenter, corner, r, 1.0).arcs.firstOrNull())
        assertEquals(0.0, abs(PocketEntry.knotsFor(0.0).third))
    }
}
