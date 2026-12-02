package com.runout.engine.profile

import com.runout.engine.math.Vec2
import com.runout.engine.model.GameType
import com.runout.engine.model.PlayerProfile
import com.runout.engine.model.PocketKind
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class PlayerStatsTest {
    /** Statistics without the position pass (a next-shot value that is never asked for). */
    private fun aggregate(records: List<ShotAttemptRecord>, tableProfileId: String? = null): PlayerStats =
        PlayerStatsAggregator.aggregate(records, tableProfileId, nextShotValue = { _, _, _ -> 0.0 })

    /** [count] shots of one kind: [made] of them made, each planned at [planned]. */
    private fun shots(
        count: Int,
        made: Int,
        planned: Double,
        cutDeg: Double = 0.0,
        distance: Double = 0.4,
        unitsOfSpeed: Double = 5.0,
        tipVertical: Double = 0.0,
        tableId: String? = null,
    ): List<ShotAttemptRecord> = (0 until count).map { i ->
        RecordFixtures.plainRecord(
            cutDeg = cutDeg,
            cueToObject = distance,
            objectToPocket = distance,
            speedMps = PlayerProfile.speedForUnits(unitsOfSpeed),
            tipVertical = tipVertical,
            made = i < made,
            plannedMake = planned,
            tableId = tableId,
        )
    }

    // ---- Wilson interval ------------------------------------------------------------------------------------------

    @Test
    fun wilsonIntervalOf14In20MatchesTheHandComputedValue() {
        // p = 0.7, z = 1.6449 (z^2 = 2.7055), n = 20:
        // centre = (0.7 + 2.7055 / 40) / (1 + 2.7055 / 20) = 0.76764 / 1.13528 = 0.67616
        // half = 1.6449 * sqrt(0.21 / 20 + 2.7055 / 1600) / 1.13528 = 1.6449 * 0.11041 / 1.13528 = 0.15997
        val interval = BinomialInterval.wilson(14, 20)
        assertEquals(0.5162, interval.low, 1e-4)
        assertEquals(0.8361, interval.high, 1e-4)
    }

    @Test
    fun wilsonIntervalStaysInsideZeroAndOneAndIsNotDegenerate() {
        val none = BinomialInterval.wilson(0, 10)
        assertEquals(0.0, none.low, 1e-12)
        assertTrue(none.high > 0.1 && none.high < 0.3)
        val all = BinomialInterval.wilson(10, 10)
        assertEquals(1.0, all.high, 1e-12)
        assertTrue(all.low < 0.9 && all.low > 0.7)
        val empty = BinomialInterval.wilson(0, 0)
        assertEquals(0.0, empty.low)
        assertEquals(1.0, empty.high)
    }

    // ---- Rows and flags -------------------------------------------------------------------------------------------

    @Test
    fun recordsWithoutAnOutcomeCountForNothing() {
        val counted = shots(10, made = 5, planned = 0.5)
        val skipped = shots(6, made = 0, planned = 0.5).map { it.copy(outcome = it.outcome.copy(made = null)) }
        val stats = aggregate(counted + skipped)
        assertEquals(10, stats.overall.attempts)
        assertEquals(5, stats.overall.made)
        assertEquals(6, stats.skipped)
        assertEquals(5.0, stats.overall.expectedMade, 1e-12)
        assertEquals(1.0, assertNotNull(stats.overall.ratio), 1e-12)
    }

    @Test
    fun aGroupBelowItsWilsonIntervalIsWeakAndAboveItIsStrong() {
        // 12 shots at a planned 0.8: expected 9.6, rate 0.8. 3 made: Wilson 90 % upper bound 0.51 < 0.8.
        val weak = aggregate(shots(12, made = 3, planned = 0.8))
        assertEquals(StatFlag.WEAK, weak.groups.single().flag)
        // 12 shots at a planned 0.4 and 11 made: lower bound 0.66 > 0.4.
        val strong = aggregate(shots(12, made = 11, planned = 0.4))
        assertEquals(StatFlag.STRONG, strong.groups.single().flag)
        // 12 shots at 0.5 and 6 made: neither.
        val normal = aggregate(shots(12, made = 6, planned = 0.5))
        assertEquals(StatFlag.NONE, normal.groups.single().flag)
    }

    @Test
    fun nothingIsFlaggedOnFewerThanEightShots() {
        val stats = aggregate(shots(7, made = 0, planned = 0.9))
        assertEquals(StatFlag.NONE, stats.groups.single().flag)
    }

    @Test
    fun theRatioRuleFlagsAGroupOfFifteenThatTheIntervalMisses() {
        // 20 shots at 0.7, 11 made: r = 11 / 14 = 0.79 < 0.8, but the interval (0.37..0.72) reaches the expected rate 0.7.
        val rows = aggregate(shots(20, made = 11, planned = 0.7)).groups.single()
        assertTrue(rows.intervalHigh >= 0.7 - 1e-9)
        assertEquals(StatFlag.WEAK, rows.flag)
        // Fourteen shots are too few for the ratio rule: the same ratio is not flagged.
        val fewer = aggregate(shots(14, made = 7, planned = 0.7)).groups.single()
        assertTrue(fewer.intervalHigh >= 0.7)
        assertEquals(StatFlag.NONE, fewer.flag)
        // r = 17 / 14 = 1.21 > 1.2 on twenty shots is strong although the interval (0.68..0.96) reaches the expected 0.7.
        val strong = aggregate(shots(20, made = 17, planned = 0.7)).groups.single()
        assertTrue(strong.intervalLow < 0.7)
        assertEquals(StatFlag.STRONG, strong.flag)
    }

    @Test
    fun groupsAreTheCutAndDistanceOfTheShot() {
        val records = shots(3, 3, 0.5, cutDeg = 0.0, distance = 0.4) +
            shots(4, 2, 0.5, cutDeg = 50.0, distance = 1.2) +
            shots(5, 1, 0.5, cutDeg = 50.0, distance = 1.2)
        val stats = aggregate(records)
        assertEquals(
            listOf(ShotGroup(CutBand.FULL, DistanceBand.SHORT), ShotGroup(CutBand.QUARTER, DistanceBand.LONG)),
            stats.groups.map { it.key },
        )
        val thin = stats.groups.last()
        assertEquals(9, thin.attempts)
        assertEquals(3, thin.made)
        assertEquals(4.5, thin.expectedMade, 1e-12)
        assertEquals(1.0 / 3.0, thin.makeRate, 1e-12)
        assertEquals(0.5, thin.expectedRate, 1e-12)
    }

    @Test
    fun breakdownsBySpinPocketAndSpeed() {
        val records = shots(4, 2, 0.5, tipVertical = 0.3) + shots(6, 3, 0.5, tipVertical = -0.3) + shots(5, 5, 0.5)
        val stats = aggregate(records)
        assertEquals(listOf(SpinClass.STUN, SpinClass.FOLLOW, SpinClass.DRAW), stats.bySpin.map { it.key })
        assertEquals(listOf(5, 4, 6), stats.bySpin.map { it.attempts })
        assertEquals(listOf(PocketKind.CORNER), stats.byPocket.map { it.key })
        assertEquals(listOf(SpeedBand.MEDIUM), stats.bySpeed.map { it.key })
    }

    // ---- Speed bands ----------------------------------------------------------------------------------------------

    @Test
    fun mostAccurateUpToTheHighestBandMadeAtThreeQuartersOfExpectedOrBetter() {
        fun band(units: Double, count: Int, made: Int) = shots(count, made, 0.5, unitsOfSpeed = units)
        // touch r = 1.0, soft r = 1.2, firm r = 0.8 (below 0.85), power r = 1.0 with 10 shots.
        val full = aggregate(band(2.0, 10, 5) + band(4.0, 10, 6) + band(8.0, 10, 4) + band(9.0, 10, 5))
        assertEquals(10.0, full.mostAccurateUpToSpeedUnits)
        // Power has only 7 shots: the highest band that qualifies is soft (firm is below 0.85).
        val fewPower = aggregate(band(2.0, 10, 5) + band(4.0, 10, 6) + band(8.0, 10, 4) + band(9.0, 7, 4))
        assertEquals(4.5, fewPower.mostAccurateUpToSpeedUnits)
        // Nothing qualifies.
        val none = aggregate(band(5.0, 10, 3))
        assertNull(none.mostAccurateUpToSpeedUnits)
    }

    @Test
    fun touchShotsGetTheirOwnSpeedBandAheadOfSoft() {
        val stats = aggregate(shots(3, 1, 0.5, unitsOfSpeed = 1.5) + shots(4, 2, 0.5, unitsOfSpeed = 2.25))
        assertEquals(listOf(SpeedBand.TOUCH, SpeedBand.SOFT), stats.bySpeed.map { it.key })
        assertEquals(listOf(3, 4), stats.bySpeed.map { it.attempts })
        // Too few shots in a band to name it: the usual rule for small groups.
        assertNull(stats.mostAccurateUpToSpeedUnits)
    }

    @Test
    fun theTableFilterKeepsOnlyThatTablesShots() {
        val records = shots(10, 8, 0.5, tableId = "club") + shots(10, 2, 0.5, tableId = "home")
        assertEquals(20, aggregate(records).overall.attempts)
        val club = aggregate(records, "club")
        assertEquals(10, club.overall.attempts)
        assertEquals(8, club.overall.made)
        assertEquals(2, aggregate(records, "home").overall.made)
        assertEquals(0, aggregate(records, "nowhere").overall.attempts)
    }

    // ---- Position -------------------------------------------------------------------------------------------------

    /** A made shot of ball 1 whose plan rests the cue ball at [planned] and that really rested at [actual]. */
    private fun positionRecord(
        planned: Vec2?,
        actual: Vec2?,
        withLayoutAfter: Boolean = true,
        target: Int = 1,
        plannedPosition: Double? = null,
        game: GameType = GameType.NINE_BALL,
    ): ShotAttemptRecord {
        val base = RecordFixtures.plainRecord(made = true)
        val after = if (withLayoutAfter) {
            LayoutSnapshot(listOf(BallSpot(2, 1.8, 0.6), BallSpot(3, 2.0, 0.3)))
        } else {
            null
        }
        return base.copy(
            gameType = game,
            layoutBefore = LayoutSnapshot(
                listOf(BallSpot(0, 0.5, 0.6), BallSpot(target, 1.5, 0.6), BallSpot(2, 1.8, 0.6), BallSpot(3, 2.0, 0.3)),
            ),
            planned = base.planned.copy(
                targetBall = target,
                plannedCueRest = planned?.let { BallSpot(0, it.x, it.y) },
                plannedPositionProbability = plannedPosition,
            ),
            outcome = base.outcome.copy(actualCueRest = actual?.let { BallSpot(0, it.x, it.y) }, layoutAfter = after),
        )
    }

    /** The next shot is worth 0.6 from the left half of the table and 0.3 from the right half. */
    private val byHalf = NextShotValue { layout, _, _ ->
        if ((layout.cueBall()?.position?.x ?: 0.0) < 1.27) 0.6 else 0.3
    }

    @Test
    fun positionIsHeldWhenTheNextBallIsAtLeastEightyPercentAsMakeable() {
        val records = listOf(
            positionRecord(Vec2(0.5, 0.5), Vec2(0.6, 0.5), plannedPosition = 0.54), // 0.6 vs 0.6: held, expected 0.9
            positionRecord(Vec2(0.5, 0.5), Vec2(2.0, 0.5), plannedPosition = 0.42), // 0.3 vs 0.6: not held, expected 0.7
            positionRecord(Vec2(2.0, 0.5), Vec2(0.5, 0.5)), // 0.6 vs 0.3: held, no expectation
        )
        val position = PlayerStatsAggregator.aggregate(records, nextShotValue = byHalf).position
        assertEquals(3, position.evaluated)
        assertEquals(2, position.held)
        assertEquals(2.0 / 3.0, assertNotNull(position.rate), 1e-12)
        assertEquals(0.8, assertNotNull(position.expectedRate), 1e-12)
    }

    @Test
    fun aShotThatCannotBeScoredForPositionIsLeftOut() {
        val ok = positionRecord(Vec2(0.5, 0.5), Vec2(0.6, 0.5))
        val records = listOf(
            ok,
            positionRecord(Vec2(0.5, 0.5), Vec2(0.6, 0.5), withLayoutAfter = false),
            positionRecord(null, Vec2(0.6, 0.5)),
            ok.copy(outcome = ok.outcome.copy(actualCueRest = null)),
            positionRecord(Vec2(0.5, 0.5), Vec2(0.6, 0.5), target = 9), // the 9 ends the game
            ok.copy(outcome = ok.outcome.copy(made = false)),
        )
        val position = PlayerStatsAggregator.aggregate(records, nextShotValue = byHalf).position
        assertEquals(1, position.evaluated)
        // Nothing makeable from the planned rest: also not counted.
        val none = PlayerStatsAggregator.aggregate(listOf(ok), nextShotValue = { _, _, _ -> 0.0 }).position
        assertEquals(0, none.evaluated)
        assertNull(none.rate)
    }

    @Test
    fun theDefaultNextShotValueIsThePlannersBestMakeProbability() {
        // Ball 2 sits a short straight pot from the cue ball's two rests; the best next make is real and positive.
        val record = positionRecord(Vec2(1.9, 0.4), Vec2(1.9, 0.45), plannedPosition = 0.5)
        val stats = PlayerStatsAggregator.aggregate(listOf(record))
        assertEquals(1, stats.position.evaluated)
        assertTrue(stats.position.expectedRate != null)
    }

    // ---- fouls ----------------------------------------------------------------------------------------------------

    private fun withFoul(foul: FoulKind?, made: Boolean? = false): ShotAttemptRecord =
        RecordFixtures.plainRecord(made = made).let { it.copy(outcome = it.outcome.copy(foul = foul)) }

    @Test
    fun foulsAreCountedAmongTheShotsThatCountAndTheMostCommonKindIsNamed() {
        val records = listOf(
            withFoul(FoulKind.NO_CUSHION), withFoul(FoulKind.NO_CUSHION), withFoul(FoulKind.SCRATCH, made = true),
            withFoul(null), withFoul(null, made = true), withFoul(FoulKind.OTHER, made = null),
        )
        val fouls = aggregate(records).fouls
        // The record with no answer to "did it drop" counts for nothing, its foul included.
        assertEquals(FoulSummary(count = 3, shots = 5, mostCommon = FoulKind.NO_CUSHION), fouls)
    }

    @Test
    fun noKindIsNamedWhenTwoAreTiedForMostOrNoFoulWasRecorded() {
        val tied = aggregate(listOf(withFoul(FoulKind.SCRATCH), withFoul(FoulKind.NO_CUSHION), withFoul(null))).fouls
        assertEquals(FoulSummary(count = 2, shots = 3, mostCommon = null), tied)
        val none = aggregate(listOf(withFoul(null), withFoul(null))).fouls
        assertEquals(FoulSummary(count = 0, shots = 2, mostCommon = null), none)
    }

    @Test
    fun aMadeShotWithAScratchStillCountsAsMade() {
        val stats = aggregate(listOf(withFoul(FoulKind.SCRATCH, made = true), withFoul(null, made = true)))
        assertEquals(2, stats.overall.made)
        assertEquals(1, stats.fouls.count)
    }

    @Test
    fun theTableFilterAlsoNarrowsTheFouls() {
        val here = RecordFixtures.plainRecord(made = false, tableId = "a")
            .let { it.copy(outcome = it.outcome.copy(foul = FoulKind.SCRATCH)) }
        val there = RecordFixtures.plainRecord(made = false, tableId = "b")
            .let { it.copy(outcome = it.outcome.copy(foul = FoulKind.OTHER)) }
        assertEquals(
            FoulSummary(count = 1, shots = 1, mostCommon = FoulKind.SCRATCH),
            aggregate(listOf(here, there), tableProfileId = "a").fouls,
        )
    }
}
