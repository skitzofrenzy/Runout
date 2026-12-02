package com.runout.engine.profile

import com.runout.engine.model.PlayerProfile
import com.runout.engine.planner.ExecutionErrorModel
import kotlin.math.abs
import kotlin.math.ln
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class AimErrorEstimatorTest {
    private val table = RecordFixtures.table
    private val shaft = com.runout.engine.model.ShaftType.STANDARD

    /**
     * [count] records whose made or missed outcome is drawn (seeded) from the make probability of a player with aim error
     * [sigma] and speed-accuracy slope [slope]. Shots are drawn at random and kept when that probability is neither
     * hopeless nor certain, so that every record carries information about the spread.
     */
    private fun drawRecords(count: Int, seed: Int, sigma: Double, slope: Double): List<ShotAttemptRecord> {
        val truth = PlayerProfile(aimErrorStdRad = sigma, speedAccuracySlope = slope)
        val random = Random(seed)
        val records = ArrayList<ShotAttemptRecord>(count)
        for (shot in SyntheticShots.random(count * 8, seed = seed)) {
            val p = ExecutionErrorModel.makeProbability(
                shot.layout.table, shot.target, shot.layout.cueBall()!!.radiusMeters, shot.pocket, shot.geometricAim,
                shot.speedMps, shot.tip, truth, shot.layout.balls,
            )
            if (p !in 0.08..0.95) continue
            records += RecordFixtures.record(shot, made = random.nextDouble() < p, id = "d${records.size}", plannedMake = p)
            if (records.size == count) break
        }
        check(records.size == count) { "only ${records.size} shots of $count were informative" }
        return records
    }

    @Test
    fun theFitRecoversTheSpreadWithinItsIntervalOver300Shots() {
        val records = drawRecords(300, seed = 1000, sigma = 0.003, slope = 0.5)
        val fit = assertNotNull(AimErrorEstimator.fit(records, questionnaireAimErrorStdRad = 0.0025))
        println("aim error fit: sigma=${fit.aimErrorStdRad} beta=${fit.speedAccuracySlope} " +
            "interval=${fit.aimErrorLowRad}..${fit.aimErrorHighRad} records=${fit.recordCount} made=${fit.madeCount}")
        assertEquals(300, fit.recordCount)
        assertTrue(fit.aimErrorLowRad <= 0.003 && 0.003 <= fit.aimErrorHighRad, "truth inside the 90 % interval")
        assertTrue(fit.aimErrorLowRad <= fit.aimErrorStdRad && fit.aimErrorStdRad <= fit.aimErrorHighRad)
        assertTrue(abs(ln(fit.aimErrorStdRad / 0.003)) < ln(1.35), "the MAP is within 35 % of the truth: ${fit.aimErrorStdRad}")
        assertTrue(!fit.lowAtGridEdge && !fit.highAtGridEdge)
    }

    @Test
    fun theIntervalCoversTheTruthAboutNineTimesInTen() {
        var covered = 0
        val runs = 20
        for (run in 0 until runs) {
            val records = drawRecords(300, seed = 1000 + run, sigma = 0.003, slope = 0.5)
            val fit = assertNotNull(AimErrorEstimator.fit(records, questionnaireAimErrorStdRad = 0.0025))
            println("seed ${1000 + run}: sigma=${fit.aimErrorStdRad} beta=${fit.speedAccuracySlope} " +
                "interval=${fit.aimErrorLowRad}..${fit.aimErrorHighRad}")
            if (fit.aimErrorLowRad <= 0.003 && 0.003 <= fit.aimErrorHighRad) covered++
        }
        println("90 % interval covered the true spread in $covered of $runs seeded draws")
        // Expected 18 of 20; a coverage this low would say the interval is not calibrated.
        assertTrue(covered >= 15, "covered $covered of $runs")
    }

    @Test
    fun aSteadierPlayerFitsASmallerSpreadThanAWilderOne() {
        val steady = AimErrorEstimator.fit(drawRecords(300, 31, 0.0015, 0.5), 0.0025)
        val wild = AimErrorEstimator.fit(drawRecords(300, 32, 0.006, 0.5), 0.0025)
        assertNotNull(steady)
        assertNotNull(wild)
        assertTrue(steady.aimErrorStdRad < wild.aimErrorStdRad, "${steady.aimErrorStdRad} < ${wild.aimErrorStdRad}")
    }

    @Test
    fun fewerThanTwentyMadeOrMissedRecordsGiveNoFit() {
        val records = drawRecords(30, seed = 5, sigma = 0.003, slope = 0.5)
        assertNull(AimErrorEstimator.fit(records.take(19), 0.0025))
        assertNotNull(AimErrorEstimator.fit(records.take(20), 0.0025))
        // Records the player skipped count for nothing.
        val skipped = records.take(19) + records.drop(19).map { it.copy(outcome = it.outcome.copy(made = null)) }
        assertNull(AimErrorEstimator.fit(skipped, 0.0025))
    }

    @Test
    fun theUsableRecordsAreTheOnesTheFitCountsAndTheFitUsesExactlyThem() {
        val records = drawRecords(25, seed = 6, sigma = 0.003, slope = 0.5)
        assertEquals(25, AimErrorEstimator.usableRecords(records).size)
        // A skipped question counts for nothing; so does a record whose target ball is no longer in its layout.
        val skipped = records[0].copy(outcome = records[0].outcome.copy(made = null))
        val missingTarget = records[1].copy(
            layoutBefore = LayoutSnapshot(records[1].layoutBefore.balls.filter { it.number != records[1].planned.targetBall }),
        )
        val mixed = listOf(skipped, missingTarget) + records.drop(2)
        val usable = AimErrorEstimator.usableRecords(mixed)
        assertEquals(23, usable.size)
        assertEquals(records.drop(2), usable)
        assertEquals(23, AimErrorEstimator.fit(mixed, 0.0025)?.recordCount)
        assertEquals(0, AimErrorEstimator.usableRecords(emptyList()).size)
    }

    @Test
    fun theProbabilityOfTheFitEqualsThePlannersOnEveryGridValue() {
        val shots = SyntheticShots.random(200, seed = 77)
        var compared = 0
        for ((i, shot) in shots.withIndex()) {
            val record = RecordFixtures.record(shot, made = true)
            val prepared = AimErrorEstimator.prepare(record, table, shaft) ?: continue
            val j = (i * 7) % AimErrorEstimator.SIGMA_STEPS
            val slope = AimErrorEstimator.SLOPES[i % AimErrorEstimator.SLOPES.size]
            val profile = PlayerProfile(aimErrorStdRad = AimErrorEstimator.sigmaAt(j), speedAccuracySlope = slope)
            val planner = ExecutionErrorModel.makeProbability(
                shot.layout.table, shot.target, shot.layout.cueBall()!!.radiusMeters, shot.pocket, shot.geometricAim,
                shot.speedMps, shot.tip, profile, shot.layout.balls,
            )
            assertEquals(planner, prepared.probability(j, profile), 1e-12, "shot $i")
            compared++
        }
        assertEquals(200, compared)
    }

    @Test
    fun theFitOf300RecordsIsFast() {
        val records = drawRecords(300, seed = 20260103, sigma = 0.003, slope = 0.5)
        // One run warms the code up; the second is the one timed.
        AimErrorEstimator.fit(records, 0.0025)
        val start = kotlin.time.TimeSource.Monotonic.markNow()
        val fit = AimErrorEstimator.fit(records, 0.0025)
        val millis = start.elapsedNow().inWholeMilliseconds
        println("aim error fit of 300 records (prepare and grid): $millis ms")
        assertNotNull(fit)
        assertTrue(millis < 2000, "took $millis ms")
    }
}
