package com.runout.engine.profile

import com.runout.engine.model.PlayerProfile
import com.runout.engine.model.ShaftType
import com.runout.engine.physics.PocketEntry
import com.runout.engine.planner.CueLineInterval
import com.runout.engine.planner.ExecutionErrorModel
import kotlin.math.abs
import kotlin.math.sqrt
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * The make probability is built from pieces a caller can reuse (the cue-line angle intervals that pot the ball, the speed
 * nodes, the normal mass of the intervals); these tests pin that the pieces put together are the make probability.
 */
class MakeProbabilityNodesTest {
    private val profiles = listOf(
        PlayerProfile(aimErrorStdRad = 0.0015, speedAccuracySlope = 0.0),
        PlayerProfile(aimErrorStdRad = 0.0025, speedAccuracySlope = 0.5),
        PlayerProfile(aimErrorStdRad = 0.0059, speedAccuracySlope = 1.0),
        PlayerProfile(aimErrorStdRad = 0.004, speedAccuracySlope = 1.25),
    )

    @Test
    fun theMakeProbabilityIsTheMassOfTheNodesIntervalsOver200RandomShots() {
        val shots = SyntheticShots.random(200, seed = 20260101)
        var positive = 0
        for ((i, shot) in shots.withIndex()) {
            val profile = profiles[i % profiles.size]
            val table = shot.layout.table
            val cueRadius = shot.layout.cueBall()!!.radiusMeters
            val make = ExecutionErrorModel.makeProbability(
                table, shot.target, cueRadius, shot.pocket, shot.geometricAim, shot.speedMps, shot.tip, profile, shot.layout.balls,
            )
            val nodes = ExecutionErrorModel.makeSpeedNodes(
                table, shot.target, cueRadius, shot.pocket, shot.geometricAim, shot.speedMps, shot.tip,
                ExecutionErrorModel.speedErrorFraction(profile), shot.layout.balls,
            )
            val sigma = ExecutionErrorModel.cueLineErrorStdRad(profile, shot.geometricAim, shot.speedMps, shot.tip, table)
            assertEquals(make, ExecutionErrorModel.makeProbabilityOfNodes(nodes, sigma), 1e-12, "shot $i")
            // The same, node by node, from the pieces.
            var total = 0.0
            for (node in nodes) total += node.weight * ExecutionErrorModel.cueLineIntervalMass(node.intervals, sigma)
            assertEquals(make, total.coerceIn(0.0, 1.0), 1e-12, "shot $i by hand")
            if (make > 0.0) positive++
        }
        assertTrue(positive > 50, "the shots include makeable ones ($positive)")
    }

    @Test
    fun theDirectionalProbabilityIsTheMassOfItsIntervals() {
        for ((i, shot) in SyntheticShots.random(100, seed = 5).withIndex()) {
            val r = shot.layout.table.ballRadiusMeters
            val sigma = 0.002 + 0.0005 * (i % 7)
            val window = PocketEntry.window(shot.layout.table, shot.geometricAim.objectBallPos, shot.pocket, r, 0.8)
            val direct = ExecutionErrorModel.directionalMakeProbability(
                shot.geometricAim, shot.pocket, r, r, window, sigma, shot.layout.balls,
            )
            val intervals = ExecutionErrorModel.directionalCueLineIntervals(
                shot.geometricAim, shot.pocket, r, r, window, shot.layout.balls,
            )
            assertEquals(direct, ExecutionErrorModel.cueLineIntervalMass(intervals, sigma), 1e-15, "shot $i")
        }
    }

    @Test
    fun theMassOfASymmetricIntervalIsTheNormalProbability() {
        // P(|X| < 1.6449 sigma) = 0.90.
        val sigma = 0.003
        val mass = ExecutionErrorModel.cueLineIntervalMass(listOf(CueLineInterval(-1.6449 * sigma, 1.6449 * sigma)), sigma)
        assertEquals(0.90, mass, 1e-4)
        // Two intervals add; an empty list has no mass; the error is held at its floor.
        val two = ExecutionErrorModel.cueLineIntervalMass(
            listOf(CueLineInterval(-sigma, 0.0), CueLineInterval(0.0, sigma)), sigma,
        )
        assertEquals(0.6827, two, 1e-4)
        assertEquals(0.0, ExecutionErrorModel.cueLineIntervalMass(emptyList(), sigma))
        assertEquals(1.0, ExecutionErrorModel.cueLineIntervalMass(listOf(CueLineInterval(-1.0, 1.0)), 0.0), 1e-9)
    }

    @Test
    fun sideSpinJudgementIsZeroWithoutSideSpinAndAddsInQuadratureWithIt() {
        val shots = SyntheticShots.random(100, seed = 9)
        var withSide = 0
        for (shot in shots) {
            val table = shot.layout.table
            val profile = profiles[1]
            val judgement = ExecutionErrorModel.sideSpinJudgementRad(
                ShaftType.STANDARD, shot.geometricAim, shot.speedMps, shot.tip, table,
            )
            val base = profile.cueLineSpreadAt(shot.speedMps)
            val total = ExecutionErrorModel.cueLineErrorStdRad(profile, shot.geometricAim, shot.speedMps, shot.tip, table)
            if (abs(shot.tip.clampedSideRatio) < 1e-9) {
                assertEquals(0.0, judgement)
                assertEquals(base, total)
            } else {
                withSide++
                assertTrue(judgement > 0.0)
                assertEquals(sqrt(base * base + judgement * judgement), total, 1e-15)
            }
        }
        assertTrue(withSide > 10)
    }

    @Test
    fun theSpeedNodesAreTheThreePointRuleAndASpeedThatCannotReachTheBallLeavesItOut() {
        assertEquals(3, ExecutionErrorModel.SPEED_NODE_COUNT)
        assertEquals(1.0, (0 until 3).sumOf { ExecutionErrorModel.speedNodeWeight(it) }, 1e-12)
        assertEquals(2.0, ExecutionErrorModel.speedNodeSpeedMps(2.0, 0, 0.1), 1e-12)
        assertEquals(2.0 * (1.0 + sqrt(3.0) * 0.1), ExecutionErrorModel.speedNodeSpeedMps(2.0, 1, 0.1), 1e-12)
        assertEquals(0.05, ExecutionErrorModel.speedNodeSpeedMps(0.1, 2, 0.9), 1e-12)
        // A stroke too soft for the object ball to reach the pocket has no nodes and so no make probability.
        val shot = SyntheticShots.random(60, seed = 3).first { it.speedUnits >= 5.0 }
        val table = shot.layout.table
        val soft = ExecutionErrorModel.makeSpeedNodes(
            table, shot.target, table.ballRadiusMeters, shot.pocket, shot.geometricAim, 0.04, shot.tip, 0.1, shot.layout.balls,
        )
        assertTrue(soft.isEmpty())
        assertEquals(0.0, ExecutionErrorModel.makeProbabilityOfNodes(soft, 0.003))
    }
}
