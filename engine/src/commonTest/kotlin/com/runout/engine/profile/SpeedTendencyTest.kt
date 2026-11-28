package com.runout.engine.profile

import com.runout.engine.math.Vec2
import com.runout.engine.physics.TableCollisionSimulator
import com.runout.engine.planner.ExecutionErrorModel
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.sqrt
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class SpeedTendencyTest {
    private val table = RecordFixtures.table

    /** Where the planned stroke of [shot] leaves the cue ball when played at [ratio] times its planned speed, `null` if it does not pot. */
    private fun restAt(shot: SyntheticShot, ratio: Double): Vec2? {
        val simulation = TableCollisionSimulator.simulatePostImpact(
            shot.layout, shot.target, shot.geometricAim, ratio * shot.speedMps, shot.tip,
        )
        if (!ExecutionErrorModel.pottedAsIntended(simulation, shot.pocket)) return null
        if (simulation.cueBallTrajectory.hitsScratchPocket != null) return null
        return simulation.resultingLayout.cueBall()?.position
    }

    /** How far the rest of [shot] moves over the speeds the estimator scans (potting ones only). */
    private fun travelOf(shot: SyntheticShot): Double {
        val rests = (0 until EffectiveSpeedRatioEstimator.SCAN_POINTS).mapNotNull {
            restAt(shot, EffectiveSpeedRatioEstimator.MIN_RATIO + 0.1 * it)
        }
        return rests.maxOf { a -> rests.maxOf { b -> a.distanceTo(b) } }
    }

    private fun identifiable(shots: List<SyntheticShot>): List<SyntheticShot> =
        shots.filter { travelOf(it) >= EffectiveSpeedRatioEstimator.MIN_REST_TRAVEL_METERS }

    /** Shots that pot both as planned and at [ratio] times the planned speed. */
    private fun shotsPottingAt(ratio: Double, count: Int, seed: Int): List<SyntheticShot> =
        identifiable(
            SyntheticShots.random(120, seed = seed, allowObstacles = false)
                .filter { restAt(it, 1.0) != null && restAt(it, ratio) != null },
        ).take(count)

    @Test
    fun recoversAHarderStrokeFromWhereTheCueBallStopped() {
        val truth = 1.234
        val shots = shotsPottingAt(truth, count = 8, seed = 7)
        assertTrue(shots.size >= 5, "the fixture needs a handful of shots")
        for (shot in shots) {
            val record = RecordFixtures.record(shot, made = true, actualRest = restAt(shot, truth))
            val result = assertNotNull(EffectiveSpeedRatioEstimator.estimate(record, table))
            assertEquals(truth, result.ratio, 0.02)
            assertTrue(result.residualMeters < 0.01, "residual ${result.residualMeters}")
        }
    }

    @Test
    fun recoversASofterStrokeAndTheExactlyPlannedOne() {
        for (truth in listOf(0.8, 1.0)) {
            for (shot in shotsPottingAt(truth, count = 4, seed = 11)) {
                val record = RecordFixtures.record(shot, made = true, actualRest = restAt(shot, truth))
                val result = assertNotNull(EffectiveSpeedRatioEstimator.estimate(record, table))
                assertEquals(truth, result.ratio, 0.02, "truth $truth")
            }
        }
    }

    @Test
    fun aRestHalfAMetreOffThePathGivesNoRatio() {
        val shots = shotsPottingAt(1.2, count = 6, seed = 7)
        assertTrue(shots.isNotEmpty())
        var checked = 0
        for (shot in shots) {
            val onPath = (0 until EffectiveSpeedRatioEstimator.SCAN_POINTS).mapNotNull {
                restAt(shot, EffectiveSpeedRatioEstimator.MIN_RATIO + 0.1 * it)
            }
            val sweep = (onPath.last() - onPath.first()).normalized()
            val sideways = Vec2(-sweep.y, sweep.x)
            val actual = restAt(shot, 1.2)!! + sideways * 0.5
            val record = RecordFixtures.record(shot, made = true, actualRest = actual)
            assertNull(EffectiveSpeedRatioEstimator.estimate(record, table), "rest 0.5 m off the path")
            checked++
        }
        assertTrue(checked >= 3, "enough shots were checked")
    }

    @Test
    fun aMissedShotOrOneWithoutARestGivesNoRatio() {
        val shot = shotsPottingAt(1.2, count = 1, seed = 7).single()
        val rest = restAt(shot, 1.2)
        assertNull(EffectiveSpeedRatioEstimator.estimate(RecordFixtures.record(shot, made = false, actualRest = rest), table))
        assertNull(EffectiveSpeedRatioEstimator.estimate(RecordFixtures.record(shot, made = null, actualRest = rest), table))
        assertNull(EffectiveSpeedRatioEstimator.estimate(RecordFixtures.record(shot, made = true, actualRest = null), table))
    }

    @Test
    fun aRestThatBarelyRespondsToSpeedGivesNoRatio() {
        val flat = SyntheticShots.random(120, seed = 11, allowObstacles = false)
            .filter { restAt(it, 1.0) != null && travelOf(it) < EffectiveSpeedRatioEstimator.MIN_REST_TRAVEL_METERS }
        assertTrue(flat.isNotEmpty(), "the pool has a centre-ball shot that leaves the cue ball close")
        for (shot in flat) {
            val record = RecordFixtures.record(shot, made = true, actualRest = restAt(shot, 1.0))
            assertNull(EffectiveSpeedRatioEstimator.estimate(record, table))
        }
    }

    // ---- Tendency over many shots ---------------------------------------------------------------------------------

    private fun obs(table: String, at: Long, ratio: Double, speed: Double = 2.0) =
        SpeedRatioObservation(table, at, ratio, speed)

    @Test
    fun medianAndNotchIntervalOfTheLastThirtyRatios() {
        // 40 shots: the oldest 10 at 0.7 (outside the window of 30), then 30 spread evenly around 1.10 in ln s.
        val old = (0 until 10).map { obs("A", it.toLong(), 0.7) }
        val recent = (0 until 30).map { i -> obs("A", 100L + i, exp(ln(1.10) + (i - 14.5) * 0.004)) }
        val tendency = SpeedTendency.fromObservations(old + recent)
        val overall = assertNotNull(tendency.overall)
        assertEquals(30, overall.count)
        assertEquals(1.10, overall.medianRatio, 1e-9)
        // The quartiles of 30 values spaced 0.004 are 14.5 * 0.004 apart; notch half-width 1.58 * IQR / sqrt(30).
        val half = 1.58 * (0.004 * 14.5) / sqrt(30.0)
        assertEquals(exp(ln(1.10) - half), overall.intervalLow, 1e-6)
        assertEquals(exp(ln(1.10) + half), overall.intervalHigh, 1e-6)
        assertTrue(overall.isNotable)
        assertEquals(40, tendency.accepted)
    }

    @Test
    fun fewerThanEightShotsOrASmallDeviationIsNotNotable() {
        val few = SpeedTendency.fromObservations((0 until 7).map { obs("A", it.toLong(), 1.2) }).overall
        assertTrue(!assertNotNull(few).isNotable)
        val small = SpeedTendency.fromObservations((0 until 12).map { obs("A", it.toLong(), 1.07) }).overall
        assertTrue(!assertNotNull(small).isNotable)
        val edge = SpeedTendency.fromObservations((0 until 12).map { obs("A", it.toLong(), 1.08) }).overall
        assertTrue(assertNotNull(edge).isNotable)
    }

    private fun noisyObservations(
        random: Random,
        tableKey: String,
        truthLn: Double,
        count: Int,
        sd: Double = 0.03,
    ): List<SpeedRatioObservation> = (0 until count).map { i ->
        // Box-Muller standard normal from the seeded generator.
        val u1 = 1.0 - random.nextDouble()
        val u2 = random.nextDouble()
        val z = sqrt(-2.0 * ln(u1)) * cos(2.0 * PI * u2)
        obs(tableKey, i.toLong(), exp(truthLn + sd * z))
    }

    @Test
    fun twoTablesWithFeedbackSplitThePlayerFromTheTable() {
        val random = Random(42)
        val playerLn = ln(1.1)
        val data = noisyObservations(random, "A", playerLn + 0.0, 40) +
            noisyObservations(random, "B", playerLn + ln(1.2), 40)
        val attribution = assertNotNull(
            SpeedTendency.fromObservations(data, feedback = mapOf("B" to TableSpeedFeel.FAST)).attribution,
        )
        assertTrue(attribution.separated)
        assertEquals(playerLn, ln(assertNotNull(attribution.playerRatio)), 0.03)
        assertEquals(0.0, ln(attribution.tableRatios.getValue("A")), 0.03)
        assertEquals(ln(1.2), ln(attribution.tableRatios.getValue("B")), 0.03)
    }

    @Test
    fun aCalibratedTableAnchorsThePlayerShare() {
        val random = Random(43)
        val playerLn = ln(1.1)
        val data = noisyObservations(random, "A", playerLn, 40) + noisyObservations(random, "B", playerLn + ln(1.2), 40)
        val attribution = assertNotNull(
            SpeedTendency.fromObservations(data, calibratedTableIds = setOf("A")).attribution,
        )
        assertEquals(playerLn, ln(assertNotNull(attribution.playerRatio)), 0.03)
        assertEquals(ln(1.2), ln(attribution.tableRatios.getValue("B")), 0.03)
    }

    @Test
    fun oneTableGivesTheCombinedValueAndAPlayerShareOnlyWhenItIsCalibrated() {
        val random = Random(44)
        val data = noisyObservations(random, "A", ln(1.15), 30)
        val plain = assertNotNull(SpeedTendency.fromObservations(data).attribution)
        assertTrue(!plain.separated)
        assertNull(plain.playerRatio)
        assertEquals(1.15, plain.tableRatios.getValue("A"), 0.02)

        val calibrated = assertNotNull(SpeedTendency.fromObservations(data, calibratedTableIds = setOf("A")).attribution)
        assertTrue(calibrated.separated)
        assertEquals(1.15, assertNotNull(calibrated.playerRatio), 0.03)
    }

    @Test
    fun aTableWithTooFewShotsStaysOutOfTheAttribution() {
        val random = Random(45)
        val data = noisyObservations(random, "A", ln(1.1), 30) + noisyObservations(random, "B", ln(1.3), 3)
        val attribution = assertNotNull(SpeedTendency.fromObservations(data).attribution)
        assertTrue(!attribution.separated, "one table with enough shots")
        assertTrue("B" !in attribution.tableRatios)
    }

    @Test
    fun recordsGoThroughTheEstimatorAndTheRejectedAreCounted() {
        val truth = 1.15
        val shots = shotsPottingAt(truth, count = 6, seed = 7)
        val good = shots.mapIndexed { i, s ->
            RecordFixtures.record(s, made = true, id = "g$i", atMs = i.toLong(), actualRest = restAt(s, truth))
        }
        val missed = RecordFixtures.record(shots[0], made = false, id = "m", atMs = 99L, actualRest = restAt(shots[0], truth))
        val elsewhere = RecordFixtures.record(shots[0], made = true, id = "e", atMs = 98L, actualRest = Vec2(0.1, 0.1))
        val tendency = SpeedTendency.of(good + missed + elsewhere, table)
        assertEquals(1, tendency.rejected, "only the made shot whose rest does not fit is rejected")
        assertEquals(6, tendency.accepted)
        val overall = assertNotNull(tendency.overall)
        assertEquals(truth, overall.medianRatio, 0.02)
    }
}
