package com.runout.engine.profile

import com.runout.engine.model.ExperienceLevel
import com.runout.engine.model.PlayerProfile
import com.runout.engine.model.ShaftType
import com.runout.engine.planner.ExecutionErrorModel
import kotlin.math.abs
import kotlin.math.log2
import kotlin.math.pow
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class RunoutRatingTest {
    private val table = RecordFixtures.table
    private val shaft = ShaftType.STANDARD
    private val minute = 60_000L
    private val hour = 60 * minute
    private val day = 24 * hour

    /** 2026-12-02T00:00:00Z. */
    private val t0 = 1_796_169_600_000L

    private val questionnaire = 0.0021

    /**
     * [count] records, one every [stepMs] from [startMs], whose outcomes are drawn (seeded) from the make probability of a
     * player with aim error [sigma]; informative shots only.
     */
    private fun drawRecords(
        count: Int,
        seed: Int,
        sigma: Double = 0.003,
        startMs: Long = t0,
        stepMs: Long = 5 * minute,
        prefix: String = "d$seed-",
    ): List<ShotAttemptRecord> {
        val truth = PlayerProfile(aimErrorStdRad = sigma, speedAccuracySlope = 0.5)
        val random = Random(seed)
        val records = ArrayList<ShotAttemptRecord>(count)
        for (shot in SyntheticShots.random(count * 8, seed = seed)) {
            val p = ExecutionErrorModel.makeProbability(
                shot.layout.table, shot.target, shot.layout.cueBall()!!.radiusMeters, shot.pocket, shot.geometricAim,
                shot.speedMps, shot.tip, truth, shot.layout.balls,
            )
            if (p !in 0.08..0.95) continue
            val index = records.size
            records += RecordFixtures.record(
                shot, made = random.nextDouble() < p, id = "$prefix$index", atMs = startMs + index * stepMs, plannedMake = p,
            )
            if (records.size == count) break
        }
        check(records.size == count) { "only ${records.size} shots of $count were informative" }
        return records
    }

    private fun rate(
        records: List<ShotAttemptRecord>,
        now: Long = t0 + 30 * day,
        physics: Int = 1,
        shown: Int? = null,
        cache: RatingShotCache = RatingShotCache(),
    ): RatingResult = RunoutRating.compute(
        records, questionnaire, nowEpochMs = now, physicsVersion = physics, shownPhysicsVersion = shown, cache = cache,
    )

    // ---- the scale -----------------------------------------------------------------------------------------------

    @Test
    fun theAnchorsSitAtTheStartingProfiles() {
        assertEquals(500.0, RunoutRating.ratingForSpread(0.0021), 0.0)
        assertEquals(RunoutRating.ANCHOR_SPREAD_RAD, PlayerProfile.DEFAULT_AIM_ERROR_STD_RAD, 0.0)
        // The starting profiles of the three levels, from the questionnaire.
        fun start(level: ExperienceLevel) =
            PlayerProfile.fromQuestionnaire(level, ShaftType.STANDARD, 3, 3).aimErrorStdRad
        assertEquals(500.0, RunoutRating.ratingForSpread(start(ExperienceLevel.INTERMEDIATE)), 0.0)
        assertEquals(249.7, RunoutRating.ratingForSpread(start(ExperienceLevel.BEGINNER)), 0.0)
        assertEquals(631.8, RunoutRating.ratingForSpread(start(ExperienceLevel.ADVANCED)), 0.0)
        // Every halving of the spread adds 200, every doubling takes 200 off.
        assertEquals(300.0, RunoutRating.ratingForSpread(0.0042), 0.0)
        assertEquals(700.0, RunoutRating.ratingForSpread(0.00105), 0.0)
        assertEquals(861.5, RunoutRating.ratingForSpread(0.0006), 0.0)
    }

    @Test
    fun theScaleIsClampedAndRoundedToOneDecimal() {
        // 0.012 rad would be -2.9 on the scale.
        assertEquals(0.0, RunoutRating.ratingForSpread(0.012), 0.0)
        assertEquals(0.0, RunoutRating.ratingForSpread(10.0), 0.0)
        assertEquals(RunoutRating.MAX_RATING, RunoutRating.ratingForSpread(1e-9), 0.0)
        assertEquals(0.0, RunoutRating.ratingForSpread(Double.NaN), 0.0)
        assertEquals(12.3, RunoutRating.roundToTenth(12.34), 0.0)
        assertEquals(12.4, RunoutRating.roundToTenth(12.36), 0.0)
        assertEquals(7, RunoutRating.whole(6.5))
        assertEquals(6, RunoutRating.whole(6.49))
        assertEquals(999, RunoutRating.whole(999.9))
        assertEquals(0, RunoutRating.whole(0.0))
    }

    @Test
    fun theScaleIsStrictlyDecreasingInTheSpreadAndItsInverseRoundTrips() {
        var last = Double.POSITIVE_INFINITY
        for (j in 0 until AimErrorEstimator.SIGMA_STEPS) {
            val rating = RunoutRating.ratingForSpread(AimErrorEstimator.sigmaAt(j))
            // Index 0 is the steadiest spread, so ratings fall as the index rises.
            if (j > 0) assertTrue(rating < last, "grid index $j: $rating < $last")
            last = rating
        }
        for (spread in listOf(0.0006, 0.0013, 0.0021, 0.005, 0.011)) {
            val scale = RunoutRating.scaleOf(spread)
            assertEquals(spread, RunoutRating.spreadForRating(scale), spread * 1e-12)
            assertEquals(200.0, RunoutRating.scaleOf(spread / 2) - scale, 1e-9)
        }
        assertEquals(0.0021, RunoutRating.spreadForRating(500.0), 1e-15)
        // The whole grid fits the scale with room above: the steadiest value is about 861.
        assertTrue(RunoutRating.ratingForSpread(AimErrorEstimator.sigmaAt(0)) < RunoutRating.MAX_RATING)
        assertTrue(RunoutRating.ratingForSpread(AimErrorEstimator.sigmaAt(AimErrorEstimator.SIGMA_STEPS - 1)) == 0.0)
    }

    @Test
    fun thePlusMinusIsHalfTheRangeWidthOnTheScale() {
        // A range whose high end is 4 times its low end spans 400 points: plus or minus 200.
        assertEquals(200.0, RunoutRating.halfWidth(0.001, 0.004), 1e-9)
        assertEquals(100.0, RunoutRating.halfWidth(0.001, 0.002), 1e-9)
        assertEquals(100.0 * log2(1.6), RunoutRating.halfWidth(0.001, 0.0016), 1e-9)
        assertEquals(0.0, RunoutRating.halfWidth(0.002, 0.002), 0.0)
        // It equals half the difference of the two ends' ratings.
        val low = RunoutRating.scaleOf(0.0025)
        val high = RunoutRating.scaleOf(0.0016)
        assertEquals((high - low) / 2, RunoutRating.halfWidth(0.0016, 0.0025), 1e-9)
    }

    @Test
    fun theClosestStartingProfileFollowsTheMidpoints() {
        assertEquals(ExperienceLevel.BEGINNER, RunoutRating.closestStartingProfile(0.0))
        assertEquals(ExperienceLevel.BEGINNER, RunoutRating.closestStartingProfile(374.9))
        assertEquals(ExperienceLevel.INTERMEDIATE, RunoutRating.closestStartingProfile(375.0))
        assertEquals(ExperienceLevel.INTERMEDIATE, RunoutRating.closestStartingProfile(565.9))
        assertEquals(ExperienceLevel.ADVANCED, RunoutRating.closestStartingProfile(566.0))
        assertEquals(ExperienceLevel.ADVANCED, RunoutRating.closestStartingProfile(999.9))
    }

    // ---- the Wilson range and the cuts check ---------------------------------------------------------------------

    @Test
    fun theWilsonRangeOf18In30MatchesTheHandWorkedValue() {
        // p = 0.6, z = 1.6449, n = 30: denominator 1 + z^2 / n = 1.09018, centre (0.6 + z^2 / 60) / 1.09018 = 0.59171,
        // half-width z * sqrt(0.24 / 30 + z^2 / 3600) / 1.09018 = 0.14114, so 0.4506 to 0.7329.
        val interval = BinomialInterval.wilson(18, 30)
        assertEquals(0.4506, interval.low, 1e-4)
        assertEquals(0.7329, interval.high, 1e-4)
        val check = RunoutRating.cutsCheck(cuts = 30, made = 18, expectedMade = 15.0)
        assertEquals(30 * 0.4506, check.observedLow, 3e-3)
        assertEquals(30 * 0.7329, check.observedHigh, 3e-3)
        assertEquals(30, check.cuts)
        assertEquals(18, check.made)
    }

    @Test
    fun theCutsCheckPassesWhenTheExpectedCountIsInsideTheObservedRange() {
        // 18 of 30 made: the range in shots is 13.52 to 21.99.
        assertTrue(RunoutRating.cutsCheck(30, 18, 18.0).passed)
        assertTrue(RunoutRating.cutsCheck(30, 18, 13.6).passed)
        assertTrue(RunoutRating.cutsCheck(30, 18, 21.9).passed)
        val high = RunoutRating.cutsCheck(30, 18, 22.1)
        assertFalse(high.passed)
        assertTrue(high.weakerThanExpected, "more was expected than the range holds")
        val low = RunoutRating.cutsCheck(30, 18, 13.4)
        assertFalse(low.passed)
        assertFalse(low.weakerThanExpected, "the cuts did better than expected")
        // A gross failure of the single-spread model: 4 made where 9 were expected out of 15.
        assertFalse(RunoutRating.cutsCheck(15, 4, 9.0).passed)
        assertTrue(RunoutRating.cutsCheck(15, 4, 9.0).weakerThanExpected)
    }

    // ---- states --------------------------------------------------------------------------------------------------

    private fun state(shots: Int, cuts: Int, ratio: Double = 1.2, low: Boolean = false, high: Boolean = false, check: Boolean = true) =
        RunoutRating.stateFor(shots, cuts, ratio, low, high, check)

    @Test
    fun theStatesChangeAtTheirBoundaries() {
        assertEquals(RatingState.LOCKED, state(0, 0))
        assertEquals(RatingState.LOCKED, state(19, 19))
        assertEquals(RatingState.EARLY, state(20, 0, ratio = 2.5))
        assertEquals(RatingState.EARLY, state(49, 30))
        // Provisional: 50 shots including 15 hard cuts.
        assertEquals(RatingState.EARLY, state(50, 14))
        assertEquals(RatingState.PROVISIONAL, state(50, 15))
        // The range's high end at most 1.6 times its low end, and neither end at the edge.
        assertEquals(RatingState.PROVISIONAL, state(60, 20, ratio = 1.6))
        assertEquals(RatingState.EARLY, state(60, 20, ratio = 1.6000001))
        assertEquals(RatingState.EARLY, state(60, 20, low = true))
        assertEquals(RatingState.EARLY, state(60, 20, high = true))
        // Settled: 100 shots including 30 hard cuts, ratio at most 1.4, cuts check passed.
        assertEquals(RatingState.PROVISIONAL, state(99, 40, ratio = 1.2))
        assertEquals(RatingState.PROVISIONAL, state(100, 29, ratio = 1.2))
        assertEquals(RatingState.SETTLED, state(100, 30, ratio = 1.4))
        assertEquals(RatingState.PROVISIONAL, state(100, 30, ratio = 1.4000001))
        assertEquals(RatingState.PROVISIONAL, state(300, 90, ratio = 1.2, check = false))
        assertEquals(RatingState.EARLY, state(300, 90, ratio = 1.2, low = true))
        assertEquals(RatingState.SETTLED, state(300, 90, ratio = 1.1))
    }

    @Test
    fun theHoldNamesWhatStopsTheNextState() {
        fun hold(s: RatingState, shots: Int, cuts: Int, ratio: Double, low: Boolean = false, high: Boolean = false, check: Boolean = true) =
            RunoutRating.holdFor(s, shots, cuts, ratio, low, high, check)
        assertNull(hold(RatingState.LOCKED, 10, 3, 1.0))
        assertNull(hold(RatingState.EARLY, 49, 20, 2.0), "the counts are not met")
        assertNull(hold(RatingState.EARLY, 50, 14, 2.0))
        assertEquals(RatingHold.RANGE_TOO_WIDE, hold(RatingState.EARLY, 50, 15, 1.7))
        assertEquals(RatingHold.RANGE_AT_EDGE, hold(RatingState.EARLY, 50, 15, 1.7, high = true))
        assertEquals(RatingHold.RANGE_AT_EDGE, hold(RatingState.EARLY, 50, 15, 1.2, low = true))
        assertNull(hold(RatingState.PROVISIONAL, 99, 30, 1.9))
        assertEquals(RatingHold.RANGE_TOO_WIDE, hold(RatingState.PROVISIONAL, 100, 30, 1.5))
        assertEquals(RatingHold.CUTS_CHECK_FAILED, hold(RatingState.PROVISIONAL, 100, 30, 1.2, check = false))
        assertEquals(RatingHold.CUTS_CHECK_FAILED, hold(RatingState.PROVISIONAL, 100, 30, 1.5, check = false))
        assertNull(hold(RatingState.SETTLED, 300, 90, 1.1))

        assertEquals(RatingProgress(RatingState.EARLY, 12, 20, 4, 0), RunoutRating.progressFor(RatingState.LOCKED, 12, 4))
        assertEquals(RatingProgress(RatingState.PROVISIONAL, 32, 50, 6, 15), RunoutRating.progressFor(RatingState.EARLY, 32, 6))
        assertEquals(RatingProgress(RatingState.SETTLED, 70, 100, 20, 30), RunoutRating.progressFor(RatingState.PROVISIONAL, 70, 20))
        assertNull(RunoutRating.progressFor(RatingState.SETTLED, 300, 90))
    }

    // ---- recency weights -----------------------------------------------------------------------------------------

    @Test
    fun theRecencyWeightsHalveEvery150NewerShotsAndSumToTheEffectiveSampleSize() {
        assertEquals(0, RunoutRating.recencyWeights(0).size)
        assertEquals(1.0, RunoutRating.recencyWeights(1).single(), 1e-12)

        val weights = RunoutRating.recencyWeights(300)
        assertEquals(300, weights.size)
        // The shot with 150 newer shots counts half as much as the newest.
        assertEquals(2.0, weights[299] / weights[149], 1e-12)
        assertEquals(2.0.pow(299.0 / 150.0), weights[299] / weights[0], 1e-9)
        for (i in 1 until 300) assertTrue(weights[i] > weights[i - 1], "newer shots weigh more")

        // Closed form of the geometric sums for r = 2^(-1/150) over 300 shots.
        val r = 2.0.pow(-1.0 / 150.0)
        val sum = (1 - r.pow(300)) / (1 - r)
        val squares = (1 - r.pow(600)) / (1 - r * r)
        val ess = sum * sum / squares
        assertEquals(ess, RunoutRating.effectiveSampleSize(300), 1e-9)
        assertEquals(259.69, ess, 0.01)
        assertEquals(ess, weights.sum(), 1e-9)
        assertEquals(162.68, sum, 0.01)

        // A small window is worth almost its size, and its weights are nearly all 1.
        val small = RunoutRating.recencyWeights(20)
        assertEquals(RunoutRating.effectiveSampleSize(20), small.sum(), 1e-9)
        assertTrue(RunoutRating.effectiveSampleSize(20) in 19.98..20.0)
        assertTrue(small.all { it in 0.9..1.1 })
    }

    @Test
    fun theFitWithoutWeightsIsTheFitItWasAndWeightsMoveItTowardTheHeavyShots() {
        // 30 wild shots, then 30 steady ones.
        val records = drawRecords(30, seed = 41, sigma = 0.006, startMs = t0) +
            drawRecords(30, seed = 42, sigma = 0.0015, startMs = t0 + day)
        val prepared = records.map { assertNotNull(AimErrorEstimator.prepare(it, table, shaft)) }
        val plain = AimErrorEstimator.fitShots(prepared, questionnaire)
        assertEquals(plain, AimErrorEstimator.fit(records, questionnaire))
        assertEquals(plain, AimErrorEstimator.fitShots(prepared, questionnaire, DoubleArray(prepared.size) { 1.0 }))
        val heavyOnNew = DoubleArray(prepared.size) { if (it >= 30) 1.0 else 0.1 }
        val weighted = AimErrorEstimator.fitShots(prepared, questionnaire, heavyOnNew)
        assertTrue(weighted.aimErrorStdRad < plain.aimErrorStdRad, "${weighted.aimErrorStdRad} < ${plain.aimErrorStdRad}")
        assertEquals(60, weighted.recordCount)
        assertEquals(plain.madeCount, weighted.madeCount)
    }

    // ---- the rating from shots -----------------------------------------------------------------------------------

    @Test
    fun nineteenShotsAreLockedAndTwentyUnlockWithTheFitOfTheirWeights() {
        val records = drawRecords(25, seed = 11)
        val nineteen = rate(records.take(19))
        assertEquals(RatingState.LOCKED, nineteen.state)
        assertNull(nineteen.rating)
        assertNull(nineteen.range)
        assertNull(nineteen.plusMinus)
        assertNull(nineteen.fit)
        assertNull(nineteen.changeSinceLastSession)
        assertEquals(19, nineteen.shotsUsed)
        assertEquals(RatingProgress(RatingState.EARLY, 19, 20, nineteen.cutsUsed, 0), nineteen.progress)

        val twenty = rate(records.take(20))
        assertEquals(RatingState.EARLY, twenty.state)
        assertEquals(20, twenty.shotsUsed)
        val fit = assertNotNull(twenty.fit)
        // The fit is the aim fit with the recency weights.
        val prepared = records.take(20).map { assertNotNull(AimErrorEstimator.prepare(it, table, shaft)) }
        assertEquals(AimErrorEstimator.fitShots(prepared, questionnaire, RunoutRating.recencyWeights(20)), fit)
        assertEquals(RunoutRating.ratingForSpread(fit.aimErrorStdRad), twenty.rating)
        assertEquals(RunoutRating.whole(RunoutRating.halfWidth(fit.aimErrorLowRad, fit.aimErrorHighRad)), twenty.plusMinus)
        val range = assertNotNull(twenty.range)
        assertTrue(range.low <= twenty.rating!! + 0.05 && twenty.rating!! - 0.05 <= range.high, "$range ${twenty.rating}")
        assertEquals(RunoutRating.scaleOf(fit.aimErrorHighRad), range.low, 1e-9)
        assertEquals(RunoutRating.scaleOf(fit.aimErrorLowRad), range.high, 1e-9)
        assertEquals(fit.highAtGridEdge, range.lowAtEdge)
        assertEquals(fit.lowAtGridEdge, range.highAtEdge)
        assertEquals(RunoutRating.closestStartingProfile(twenty.rating!!), twenty.closestStartingProfile)
        assertEquals(RunoutRating.effectiveSampleSize(20), twenty.effectiveShots, 1e-12)
        assertEquals(records.take(20).count { ShotClassifier.cutBand(it.planned.cutAngleRad) in RunoutRating.HARD_CUTS }, twenty.cutsUsed)
        assertEquals(RatingProgress(RatingState.PROVISIONAL, 20, 50, twenty.cutsUsed, 15), twenty.progress)
        assertFalse(twenty.stale)
        assertFalse(twenty.recalculated)
    }

    @Test
    fun skippedQuestionsAndShotsThatNoLongerRebuildAreNotCounted() {
        val records = drawRecords(24, seed = 12)
        val skipped = records[0].copy(outcome = records[0].outcome.copy(made = null))
        val missingTarget = records[1].copy(
            layoutBefore = LayoutSnapshot(records[1].layoutBefore.balls.filter { it.number != records[1].planned.targetBall }),
        )
        val result = rate(listOf(skipped, missingTarget) + records.drop(2))
        assertEquals(22, result.shotsUsed)
        assertEquals(RatingState.EARLY, result.state)
        assertEquals(21, rate(listOf(skipped, missingTarget) + records.drop(3)).shotsUsed)
        assertEquals(RatingState.EARLY, rate(listOf(skipped, missingTarget) + records.drop(3)).state)
        assertEquals(RatingState.LOCKED, rate(listOf(skipped, missingTarget) + records.drop(5)).state)
    }

    @Test
    fun theCutsCheckIsTheFittedSpreadsExpectedCountAgainstTheMadeCount() {
        val records = drawRecords(40, seed = 13)
        val result = rate(records)
        val fit = assertNotNull(result.fit)
        val hard = records.filter { ShotClassifier.cutBand(it.planned.cutAngleRad) in RunoutRating.HARD_CUTS }
        val check = assertNotNull(result.cutsCheck)
        assertEquals(hard.size, check.cuts)
        assertEquals(hard.size, result.cutsUsed)
        assertEquals(hard.count { it.made == true }, check.made)
        // The expected count is the planner's chance of each cut for the fitted aim error and slope, held to [0.001, 0.999].
        val profile = PlayerProfile(aimErrorStdRad = fit.aimErrorStdRad, speedAccuracySlope = fit.speedAccuracySlope)
        val expected = hard.sumOf { record ->
            val prepared = assertNotNull(AimErrorEstimator.prepare(record, table, shaft))
            prepared.probability(AimErrorEstimator.sigmaIndexOf(fit.aimErrorStdRad), profile).coerceIn(0.001, 0.999)
        }
        assertEquals(expected, check.expectedMade, 1e-9)
        val wilson = BinomialInterval.wilson(check.made, check.cuts)
        assertEquals(wilson.low * check.cuts, check.observedLow, 1e-9)
        assertEquals(wilson.high * check.cuts, check.observedHigh, 1e-9)
        assertEquals(expected in check.observedLow..check.observedHigh, check.passed)
        // The grid index of the fitted spread is exact.
        assertEquals(fit.aimErrorStdRad, AimErrorEstimator.sigmaAt(AimErrorEstimator.sigmaIndexOf(fit.aimErrorStdRad)), 0.0)
    }

    @Test
    fun cutsThatAllMissWhileStraightPotsAllDropFailTheCheckFromAbove() {
        val truth = PlayerProfile(aimErrorStdRad = 0.0021, speedAccuracySlope = 0.5)
        val records = ArrayList<ShotAttemptRecord>()
        var straight = 0
        var hard = 0
        for (shot in SyntheticShots.random(2500, seed = 77)) {
            val p = ExecutionErrorModel.makeProbability(
                shot.layout.table, shot.target, shot.layout.cueBall()!!.radiusMeters, shot.pocket, shot.geometricAim,
                shot.speedMps, shot.tip, truth, shot.layout.balls,
            )
            val cut = ShotClassifier.cutBand(shot.geometricAim.cutAngleRadians)
            val made = when {
                cut == CutBand.FULL && p >= 0.85 && straight < 25 -> { straight++; true }
                cut in RunoutRating.HARD_CUTS && p in 0.5..0.95 && hard < 20 -> { hard++; false }
                else -> continue
            }
            records += RecordFixtures.record(shot, made, id = "f${records.size}", atMs = t0 + records.size * 5 * minute, plannedMake = p)
        }
        assertEquals(25, straight)
        assertEquals(20, hard)
        val result = rate(records)
        val check = assertNotNull(result.cutsCheck)
        assertEquals(0, check.made)
        assertFalse(check.passed, "expected ${check.expectedMade} against ${check.observedLow}..${check.observedHigh}")
        assertTrue(check.weakerThanExpected)
        assertEquals(20, check.cuts)
    }

    // ---- the cache ------------------------------------------------------------------------------------------------

    @Test
    fun theCacheKeepsPreparedShotsSoANewShotCostsOneAndTheResultIsTheSame() {
        val records = drawRecords(304, seed = 21)
        val cache = RatingShotCache()
        val first = rate(records.take(301), cache = cache)
        // The window is the 300 newest records: the oldest one is left out.
        assertEquals(300, first.shotsUsed)
        assertEquals(300, cache.preparedCount)
        assertEquals(300, cache.size)

        val second = rate(records.take(302), cache = cache)
        assertEquals(301, cache.preparedCount, "one new shot, one preparation")
        assertEquals(300, second.shotsUsed)
        assertEquals(300, cache.size, "the shot that left the window left the cache")

        // The same records again cost nothing.
        val again = rate(records.take(302), cache = cache)
        assertEquals(301, cache.preparedCount)
        assertEquals(second, again)

        // A fresh cache gives the identical result.
        val fresh = rate(records.take(302))
        assertEquals(fresh, second)
        assertEquals(fresh.fit, second.fit)
        assertEquals(fresh.rating, second.rating)

        // Window of the newest 300: the result does not depend on the 2 oldest records.
        assertEquals(second, rate(records.drop(2).take(300)))
    }

    @Test
    fun aChangedTableOrShaftPreparesTheShotAgain() {
        val records = drawRecords(22, seed = 22)
        val cache = RatingShotCache()
        rate(records, cache = cache)
        assertEquals(22, cache.preparedCount)
        val slicker = records.map { it.nominalTable().copy(cloth = it.nominalTable().cloth.copy(slidingFrictionMuS = 0.18)) }
        val tables = records.indices.associate { records[it].id to slicker[it] }
        RunoutRating.compute(records, questionnaire, t0 + day, 1, tableFor = { tables.getValue(it.id) }, cache = cache)
        assertEquals(44, cache.preparedCount)
        RunoutRating.compute(records, questionnaire, t0 + day, 1, tableFor = { tables.getValue(it.id) }, cache = cache)
        assertEquals(44, cache.preparedCount)
        RunoutRating.compute(records, questionnaire, t0 + day, 1, shaftType = ShaftType.LOW_DEFLECTION, cache = cache)
        assertEquals(66, cache.preparedCount)
        cache.clear()
        assertEquals(0, cache.size)
    }

    // ---- change, age, physics ----------------------------------------------------------------------------------------

    @Test
    fun theChangeIsTheRatingMinusTheRatingWithoutTheLatestSession() {
        val earlier = drawRecords(40, seed = 31, sigma = 0.004, startMs = t0)
        val later = drawRecords(30, seed = 32, sigma = 0.0015, startMs = t0 + 40 * 5 * minute + 3 * hour)
        val all = later + earlier
        val result = rate(all)
        val before = rate(earlier)
        assertEquals(70, result.shotsUsed)
        assertEquals(40, before.shotsUsed)
        assertEquals(RunoutRating.roundToTenth(result.rating!! - before.rating!!), result.changeSinceLastSession)
        assertTrue(result.rating!! > before.rating!!, "the steadier session raised the rating")
        // After the first session there is nothing to compare with.
        assertNull(before.changeSinceLastSession)
    }

    @Test
    fun aSessionEndsAfterMoreThanTwoHoursWithoutAShot() {
        val first = drawRecords(25, seed = 33, startMs = t0)
        val lastOfFirst = first.last().recordedAtEpochMs
        val sameSession = drawRecords(25, seed = 34, startMs = lastOfFirst + 2 * hour)
        assertNull(rate(first + sameSession).changeSinceLastSession, "a gap of exactly two hours is one session")
        val newSession = drawRecords(25, seed = 34, startMs = lastOfFirst + 2 * hour + 1)
        val split = rate(first + newSession)
        assertNotNull(split.changeSinceLastSession)
        assertEquals(RunoutRating.roundToTenth(split.rating!! - rate(first).rating!!), split.changeSinceLastSession)
    }

    @Test
    fun noChangeIsShownWhenTheEarlierRatingWasStillLockedOrThePhysicsChanged() {
        val first = drawRecords(10, seed = 35, startMs = t0)
        val second = drawRecords(20, seed = 36, startMs = t0 + day)
        // The rating before the latest session would be built on 10 shots: still locked.
        assertNull(rate(first + second).changeSinceLastSession)

        val a = drawRecords(25, seed = 37, startMs = t0)
        val b = drawRecords(25, seed = 38, startMs = t0 + day)
        assertNotNull(rate(a + b, physics = 2, shown = 2).changeSinceLastSession)
        val recalculated = rate(a + b, physics = 3, shown = 2)
        assertTrue(recalculated.recalculated)
        assertNull(recalculated.changeSinceLastSession)
        assertFalse(rate(a + b, physics = 2, shown = 2).recalculated)
        assertFalse(rate(a + b, physics = 2, shown = null).recalculated)
        // A locked rating can be flagged as recalculated too: the flag is about the version, not the figure.
        assertTrue(rate(a.take(5), physics = 3, shown = 2).recalculated)
    }

    @Test
    fun aRatingIsStaleWhenItsNewestShotIsMoreThanNinetyDaysOld() {
        val records = drawRecords(25, seed = 39)
        val newest = records.last().recordedAtEpochMs
        val fresh = rate(records, now = newest + 90 * day)
        assertFalse(fresh.stale)
        assertEquals(newest, fresh.newestShotEpochMs)
        assertTrue(rate(records, now = newest + 90 * day + 1).stale)
        assertTrue(rate(records, now = newest + 200 * day).stale)
        assertFalse(rate(records, now = newest).stale)
        // An early estimate was never provisional, so it is not provisional again after a year either.
        val old = rate(records, now = newest + 400 * day)
        assertTrue(old.stale)
        assertFalse(old.provisionalAgain)
        assertNull(old.shotsSinceLongBreak)
        assertEquals(RatingState.EARLY, old.state)
    }

    @Test
    fun aGapOfOverAYearIsFoundWithTheShotsThatFollowIt() {
        val year = 365 * day
        // No gap.
        assertNull(RunoutRating.shotsAfterLongBreak(listOf(0, day, 2 * day), nowEpochMs = 3 * day))
        assertNull(RunoutRating.shotsAfterLongBreak(emptyList(), nowEpochMs = 3 * day))
        // Exactly a year is not more than a year.
        assertNull(RunoutRating.shotsAfterLongBreak(listOf(0L, year), nowEpochMs = year + day))
        assertNull(RunoutRating.shotsAfterLongBreak(listOf(0L), nowEpochMs = year))
        // The newest shot is over a year old: no shots since.
        assertEquals(0, RunoutRating.shotsAfterLongBreak(listOf(0L, day), nowEpochMs = day + year + 1))
        // A gap inside the list: the shots after it count.
        val times = listOf(0L, day, day + year + 1, day + year + 2, day + year + 3)
        assertEquals(3, RunoutRating.shotsAfterLongBreak(times, nowEpochMs = day + year + 10))
        // The last gap wins.
        val twice = listOf(0L, year + 1, 2 * year + 5, 2 * year + 6)
        assertEquals(2, RunoutRating.shotsAfterLongBreak(twice, nowEpochMs = 2 * year + 10))
    }

    // ---- the full window, ageing ------------------------------------------------------------------------------------

    @Test
    fun aFullWindowIsSettledAndTheStateIsTheRuleAppliedToItsOwnNumbers() {
        val records = drawRecords(300, seed = 61)
        val result = rate(records)
        val fit = assertNotNull(result.fit)
        println(
            "300 shots: state=${result.state} rating=${result.rating} +-${result.plusMinus} cuts=${result.cutsUsed} " +
                "ratio=${fit.aimErrorHighRad / fit.aimErrorLowRad} check=${result.cutsCheck?.passed}",
        )
        val expected = RunoutRating.stateFor(
            300, result.cutsUsed, fit.aimErrorHighRad / fit.aimErrorLowRad, fit.lowAtGridEdge, fit.highAtGridEdge,
            result.cutsCheck?.passed ?: true,
        )
        assertEquals(expected, result.state)
        assertEquals(RatingState.SETTLED, result.state)
        assertNull(result.progress)
        assertNull(result.hold)
        assertFalse(result.provisionalAgain)
        // The weighted sample is worth fewer shots than the window holds.
        assertTrue(result.effectiveShots < 300.0 && result.effectiveShots > 250.0)
    }

    @Test
    fun aSettledRatingIsProvisionalAgainAfterAYearUntilTwentyNewShots() {
        val records = drawRecords(300, seed = 61)
        val newest = records.last().recordedAtEpochMs
        val yearAndMore = newest + 366 * day
        val old = rate(records, now = yearAndMore)
        assertEquals(RatingState.PROVISIONAL, old.state)
        assertTrue(old.provisionalAgain)
        assertEquals(0, old.shotsSinceLongBreak)
        assertNull(old.hold, "nothing but time holds it back")
        assertTrue(old.stale)

        // The same shots with the gap inside them: 280 old shots, then 10 or 20 a year later.
        val shifted = { count: Int ->
            records.take(300 - count) + records.takeLast(count).map { it.copy(recordedAtEpochMs = it.recordedAtEpochMs + 366 * day) }
        }
        val ten = rate(shifted(10), now = shifted(10).last().recordedAtEpochMs)
        assertTrue(ten.provisionalAgain)
        assertEquals(10, ten.shotsSinceLongBreak)
        assertEquals(RatingState.PROVISIONAL, ten.state)
        assertTrue(ten.plusMinus != null)
        val twenty = rate(shifted(20), now = shifted(20).last().recordedAtEpochMs)
        assertFalse(twenty.provisionalAgain)
        assertNull(twenty.shotsSinceLongBreak)
        assertEquals(RatingState.SETTLED, twenty.state)
    }

    // ---- determinism -------------------------------------------------------------------------------------------------

    @Test
    fun theSameShotsGiveTheSameRatingInAnyOrder() {
        val records = drawRecords(26, seed = 51, startMs = t0) + drawRecords(26, seed = 52, startMs = t0 + day)
        val forward = rate(records)
        assertEquals(forward, rate(records))
        assertEquals(forward, rate(records.shuffled(Random(3))))
        assertEquals(forward, rate(records.reversed()))
        assertTrue(abs(forward.rating!! - RunoutRating.ratingForSpread(forward.fit!!.aimErrorStdRad)) == 0.0)
    }
}
