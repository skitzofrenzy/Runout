package com.runout.engine

import com.runout.engine.math.Vec2
import com.runout.engine.model.Ball
import com.runout.engine.model.TableLayout
import com.runout.engine.model.TableSpec
import com.runout.engine.physics.GhostBallAiming
import com.runout.engine.physics.TableCollisionSimulator
import com.runout.engine.physics.TipOffset
import kotlin.test.Test
import kotlin.test.assertTrue
import kotlin.time.TimeSource

/**
 * Wall time of the table simulation alone, printed to the test output: a fixed set of shots on a nine-ball table, every
 * ball sent at each of the six pockets at three speeds with three tips, so balls drop, rattle in the jaws, stop on the
 * shelves and run around the table. Timings are not asserted (they depend on the machine); the count of shots
 * simulated is.
 */
class SimulatorBenchmarkTest {

    private val table = TableSpec.nineFootPool()
    private val r = table.ballRadiusMeters

    private val layout = TableLayout(
        table,
        listOf(
            Ball(0, Vec2(0.64, 0.64), r), Ball(1, Vec2(1.28, 1.02), r), Ball(2, Vec2(1.59, 1.02), r),
            Ball(3, Vec2(1.13, 0.77), r), Ball(4, Vec2(1.44, 0.38), r), Ball(5, Vec2(2.28, 0.99), r),
            Ball(6, Vec2(2.14, 0.35), r), Ball(7, Vec2(2.27, 0.60), r), Ball(8, Vec2(0.78, 0.30), r),
            Ball(9, Vec2(1.76, 0.39), r),
        ),
    )

    /** Simulates every shot once; with [countEvents] it records the motion and returns the events instead of the shots. */
    private fun runAll(countEvents: Boolean = false): Int {
        val cue = layout.balls.first { it.isCueBall }
        var shots = 0
        var events = 0
        for (target in layout.balls.filter { !it.isCueBall }) {
            for (pocket in table.pockets) {
                val aim = GhostBallAiming.computeAimGeometry(cue, target, pocket, table = table)
                for (speed in listOf(0.8, 2.0, 4.5)) {
                    for (tip in listOf(TipOffset(), TipOffset(verticalRatio = 0.4), TipOffset(sideRatio = 0.3, verticalRatio = -0.3))) {
                        val simulation = TableCollisionSimulator.simulatePostImpact(layout, target, aim, speed, tip, recordMotion = countEvents)
                        events += simulation.motion?.events?.size ?: 0
                        shots++
                    }
                }
            }
        }
        return if (countEvents) events else shots
    }

    @Test
    fun reportsSimulationWallTime() {
        repeat(3) { runAll() }
        var shots = 0
        val times = (1..9).map {
            val mark = TimeSource.Monotonic.markNow()
            shots = runAll()
            mark.elapsedNow().inWholeMicroseconds
        }.sorted()
        val median = times[times.size / 2]
        val events = runAll(countEvents = true)
        println(
            "benchmark: simulator, $shots shots per run, $events events, median ${median / 1000} ms per run, " +
                "${median / shots} us per shot",
        )
        assertTrue(shots == 9 * 6 * 9)
    }
}
