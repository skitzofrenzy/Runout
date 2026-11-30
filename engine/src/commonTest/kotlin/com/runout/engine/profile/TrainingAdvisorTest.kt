package com.runout.engine.profile

import com.runout.engine.model.PlayerProfile
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class TrainingAdvisorTest {
    private val drills = listOf(
        TrainingDrill("straight", "Straight pots", setOf(TrainingFocus.STRAIGHT_POT)),
        TrainingDrill("thin", "Thin cuts", setOf(TrainingFocus.CUT_THIN, TrainingFocus.CUT_HALF)),
        TrainingDrill("long", "Long pots", setOf(TrainingFocus.LONG_POT, TrainingFocus.STRAIGHT_POT)),
        TrainingDrill("speed", "Speed ladder", setOf(TrainingFocus.SPEED_CONTROL)),
        TrainingDrill("position", "Position ladder", setOf(TrainingFocus.POSITION, TrainingFocus.SPEED_CONTROL)),
        TrainingDrill("draw", "Draw", setOf(TrainingFocus.DRAW)),
    )

    private fun shots(
        count: Int,
        made: Int,
        planned: Double,
        cutDeg: Double = 0.0,
        distance: Double = 0.4,
        tipVertical: Double = 0.0,
    ): List<ShotAttemptRecord> = (0 until count).map { i ->
        RecordFixtures.plainRecord(
            cutDeg = cutDeg, cueToObject = distance, objectToPocket = distance, tipVertical = tipVertical,
            made = i < made, plannedMake = planned,
        )
    }

    private fun statsOf(records: List<ShotAttemptRecord>): PlayerStats =
        PlayerStatsAggregator.aggregate(records, nextShotValue = { _, _, _ -> 0.0 })

    private fun speedOf(ratio: Double, count: Int): SpeedEstimate = assertNotNull(
        SpeedTendency.fromObservations(
            (0 until count).map {
                SpeedRatioObservation("t", it.toLong(), ratio, PlayerProfile.speedForUnits(5.0))
            },
        ).overall,
    )

    /** A group of shots that is clearly weak: 15 long thin cuts planned at 0.7 and 4 made, plus 12 fine straight pots. */
    private val weakThinLong: List<ShotAttemptRecord> =
        shots(15, made = 4, planned = 0.7, cutDeg = 50.0, distance = 1.2) + shots(12, made = 9, planned = 0.7)

    @Test
    fun aWeakLongThinCutGroupPointsToAThinCutDrillFirstAndALongPotDrillNext() {
        val advice = TrainingAdvisor.advise(statsOf(weakThinLong), speed = null, lastMissedRecord = null, drills = drills)
        assertEquals(listOf(TrainingFocus.CUT_THIN, TrainingFocus.LONG_POT), advice.items.map { it.focus })
        assertEquals("thin", advice.items[0].drillId)
        assertEquals("long", advice.items[1].drillId)
        assertTrue(advice.items[0].reason.startsWith("Long thin cuts: 4 made from 15"), advice.items[0].reason)
        assertTrue(advice.adviceLines.single().contains("long thin cuts"), advice.adviceLines.toString())
    }

    @Test
    fun aDrillIsRecommendedOnlyOnce() {
        // Straight pots and long pots both weak: the "long" drill trains both, but it is taken for the first only.
        val records = shots(15, made = 3, planned = 0.8, cutDeg = 0.0, distance = 1.2) + shots(10, made = 8, planned = 0.8, cutDeg = 50.0)
        val advice = TrainingAdvisor.advise(statsOf(records), null, null, drills)
        assertEquals(advice.items.map { it.drillId }.toSet().size, advice.items.size)
    }

    @Test
    fun noWeakSpotAndNoOtherProblemGivesNoItems() {
        val records = shots(12, made = 6, planned = 0.5)
        val advice = TrainingAdvisor.advise(statsOf(records), speedOf(1.0, 12), null, drills)
        assertTrue(advice.items.isEmpty())
        assertTrue(advice.adviceLines.isEmpty())
    }

    @Test
    fun spinRowsMapToTheirOwnFocus() {
        val records = shots(12, made = 2, planned = 0.7, tipVertical = -0.3) + shots(10, made = 8, planned = 0.8)
        val advice = TrainingAdvisor.advise(statsOf(records), null, null, drills)
        assertTrue(advice.items.any { it.focus == TrainingFocus.DRAW && it.drillId == "draw" }, advice.items.toString())
    }

    // ---- Speed ----------------------------------------------------------------------------------------------------

    @Test
    fun speedAdviceAppearsAtAFifteenPercentTendencyWithTenShotsAndNotWithFive() {
        val stats = statsOf(shots(12, made = 6, planned = 0.5))
        val ten = TrainingAdvisor.advise(stats, speedOf(1.15, 10), null, drills)
        assertEquals(listOf(TrainingFocus.SPEED_CONTROL), ten.items.map { it.focus })
        assertEquals(
            "On this table your cue ball runs about 15 % faster than planned. " +
                "Play a touch softer: about speed 4.5 where the plan says 5.",
            ten.adviceLines.single(),
        )
        val five = TrainingAdvisor.advise(stats, speedOf(1.15, 5), null, drills)
        assertTrue(five.items.isEmpty())
        assertTrue(five.adviceLines.isEmpty())
    }

    @Test
    fun aSlowTendencyAdvisesFirmer() {
        val sentence = TrainingAdvisor.speedSentence(speedOf(0.85, 10))
        assertTrue(sentence.contains("15 % slower"), sentence)
        assertTrue(sentence.contains("a touch firmer"), sentence)
        // 5 / 0.85 = 1.176 m/s -> the scale unit 5.5 (the nearest quarter unit).
        assertTrue(sentence.endsWith("about speed ${PlayerProfile.formatSpeedUnits(5.5)} where the plan says 5."), sentence)
    }

    @Test
    fun theSentenceCanLeaveOutThePhraseAboutTheTable() {
        assertTrue(TrainingAdvisor.speedSentence(speedOf(1.15, 10), onThisTable = false).startsWith("Your cue ball runs"))
    }

    // ---- Position -------------------------------------------------------------------------------------------------

    private fun withPosition(stats: PlayerStats, evaluated: Int, held: Int, expected: Double?): PlayerStats =
        stats.copy(
            position = PositionStats(
                evaluated, held, if (evaluated > 0) held.toDouble() / evaluated else null, 0.0, 1.0, expected,
            ),
        )

    @Test
    fun positionIsAdvisedBelowEightyPercentOfTheExpectedRateOverFifteenShots() {
        val base = statsOf(shots(20, made = 10, planned = 0.5))
        // 8 of 20 = 0.40 against an expected 0.75: below 0.6.
        val weak = TrainingAdvisor.advise(withPosition(base, 20, 8, 0.75), null, null, drills)
        assertEquals(listOf(TrainingFocus.POSITION), weak.items.map { it.focus })
        assertTrue(weak.adviceLines.single().contains("8 of 20"), weak.adviceLines.toString())
        // 13 of 20 = 0.65 is not below 0.8 * 0.75 = 0.60.
        val fine = TrainingAdvisor.advise(withPosition(base, 20, 13, 0.75), null, null, drills)
        assertTrue(fine.items.isEmpty())
        // Fourteen shots are too few.
        val few = TrainingAdvisor.advise(withPosition(base, 14, 4, 0.75), null, null, drills)
        assertTrue(few.items.isEmpty())
        // No expected rate: nothing to compare against.
        val unknown = TrainingAdvisor.advise(withPosition(base, 20, 4, null), null, null, drills)
        assertTrue(unknown.items.isEmpty())
    }

    @Test
    fun thereAreAtMostThreeItemsAndTheOtherFocusesKeepTheirPlace() {
        val weakEverywhere = shots(15, made = 2, planned = 0.8, cutDeg = 0.0, distance = 1.2) +
            shots(15, made = 2, planned = 0.8, cutDeg = 50.0, distance = 1.2) +
            shots(15, made = 2, planned = 0.8, cutDeg = 25.0, distance = 0.4)
        val stats = withPosition(statsOf(weakEverywhere), 20, 8, 0.75)
        val advice = TrainingAdvisor.advise(stats, speedOf(1.15, 10), null, drills)
        assertTrue(advice.items.size <= TrainingAdvisor.MAX_ITEMS)
        assertEquals(TrainingFocus.SPEED_CONTROL, advice.items[advice.items.size - 2].focus)
        assertEquals(TrainingFocus.POSITION, advice.items.last().focus)
    }

    // ---- Few records and the last miss ------------------------------------------------------------------------------

    @Test
    fun fewerThanEightRecordsGiveNoAdvice() {
        val stats = statsOf(shots(7, made = 0, planned = 0.9, cutDeg = 50.0, distance = 1.2))
        val advice = TrainingAdvisor.advise(stats, speedOf(1.3, 10), null, drills)
        assertTrue(advice.items.isEmpty())
        assertTrue(advice.adviceLines.isEmpty())
    }

    @Test
    fun theLastMissCarriesItsTypeAndName() {
        val missed = RecordFixtures.plainRecord(
            cutDeg = 50.0, cueToObject = 1.2, objectToPocket = 1.0, speedMps = PlayerProfile.speedForUnits(8.0), made = false,
        )
        val advice = TrainingAdvisor.advise(statsOf(shots(3, 1, 0.5)), null, missed, drills)
        val last = assertNotNull(advice.lastMiss)
        assertEquals("long thin cut, firm speed", last.plainName)
        assertEquals(CutBand.QUARTER, last.type.cut)
        assertTrue(advice.items.isEmpty(), "the last miss is reported even when there is too little data for advice")
        assertNull(TrainingAdvisor.advise(statsOf(shots(3, 1, 0.5)), null, null, drills).lastMiss)
    }

    @Test
    fun aFocusNoDrillTrainsIsPassedOver() {
        val onlySpeed = listOf(TrainingDrill("speed", "Speed ladder", setOf(TrainingFocus.SPEED_CONTROL)))
        val advice = TrainingAdvisor.advise(statsOf(weakThinLong), speedOf(1.2, 10), null, onlySpeed)
        assertEquals(listOf(TrainingFocus.SPEED_CONTROL), advice.items.map { it.focus })
    }
}
