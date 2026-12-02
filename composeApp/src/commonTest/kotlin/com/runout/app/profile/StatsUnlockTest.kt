package com.runout.app.profile

import com.runout.engine.profile.AimErrorEstimator
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class StatsUnlockTest {
    @Test
    fun theStatsUnlockAtTwentyShotsTheNumberTheAimFitNeeds() {
        assertEquals(AimErrorEstimator.MIN_RECORDS, StatsUnlock.UNLOCK_SHOTS)
        assertFalse(StatsUnlock(19).unlocked)
        assertTrue(StatsUnlock(20).unlocked)
        assertTrue(StatsUnlock(300).unlocked)
        assertFalse(StatsUnlock.Locked.unlocked)
    }

    @Test
    fun theProgressReadsHowManyOfTwentyAndNeverPastTheGoal() {
        assertEquals("12 of 20 shots", StatsUnlock(12).progressText)
        assertEquals(8, StatsUnlock(12).remaining)
        assertEquals("0 of 20 shots", StatsUnlock.Locked.progressText)
        assertEquals("20 of 20 shots", StatsUnlock(57).progressText)
        assertEquals(0, StatsUnlock(57).remaining)
    }

    @Test
    fun theFiguresAreEarlyFromTwentyShotsAndNothingWhileLocked() {
        assertNull(StatsUnlock(19, halfBallOrThinnerShots = 19).settled)
        assertEquals(StatsSettled.EARLY, StatsUnlock(20).settled)
        // 50 shots are not enough without 15 half-ball cuts or thinner.
        assertEquals(StatsSettled.EARLY, StatsUnlock(50, halfBallOrThinnerShots = 14).settled)
        assertEquals(StatsSettled.EARLY, StatsUnlock(99, halfBallOrThinnerShots = 0).settled)
    }

    @Test
    fun provisionalNeedsFiftyShotsAndFifteenHalfBallCutsOrThinner() {
        assertEquals(StatsSettled.PROVISIONAL, StatsUnlock(50, halfBallOrThinnerShots = 15).settled)
        assertEquals(StatsSettled.PROVISIONAL, StatsUnlock(99, halfBallOrThinnerShots = 29).settled)
        // A hundred shots with too few cuts stay provisional.
        assertEquals(StatsSettled.PROVISIONAL, StatsUnlock(250, halfBallOrThinnerShots = 29).settled)
    }

    @Test
    fun settledNeedsAHundredShotsAndThirtyHalfBallCutsOrThinner() {
        assertEquals(StatsSettled.SETTLED, StatsUnlock(100, halfBallOrThinnerShots = 30).settled)
        assertEquals(StatsSettled.SETTLED, StatsUnlock(300, halfBallOrThinnerShots = 120).settled)
        assertEquals(StatsSettled.PROVISIONAL, StatsUnlock(99, halfBallOrThinnerShots = 40).settled)
    }

    @Test
    fun theCountsMustBeConsistent() {
        assertFailsWith<IllegalArgumentException> { StatsUnlock(-1) }
        assertFailsWith<IllegalArgumentException> { StatsUnlock(5, halfBallOrThinnerShots = 6) }
    }

    @Test
    fun aCutIsHalfBallOrThinnerFromTwentyTwoAndAHalfDegrees() {
        fun cut(degrees: Double) = StatsUnlock.isHalfBallOrThinner(SyntheticShotRecords.record(0, true, null, cutAngleRad = degrees * kotlin.math.PI / 180.0))
        assertFalse(cut(5.0))
        assertFalse(cut(22.0))
        assertTrue(cut(23.0))
        assertTrue(cut(35.0))
        assertTrue(cut(-45.0), "a cut to the other side counts the same")
        assertTrue(cut(70.0))
    }

    @Test
    fun theUnlockOfRecordsCountsThemAndTheirCuts() {
        // Even indexes are 0.05 rad (about 3 degrees) cuts, odd ones 0.9 rad (about 52 degrees).
        val records = List(25) { SyntheticShotRecords.record(it, made = it % 3 != 0, tableId = null) }
        val unlock = StatsUnlock.of(records)
        assertEquals(25, unlock.shots)
        assertEquals(12, unlock.halfBallOrThinnerShots)
        assertTrue(unlock.unlocked)
        assertEquals(StatsSettled.EARLY, unlock.settled)
    }
}
