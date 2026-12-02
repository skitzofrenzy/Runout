package com.runout.app.storage

import com.runout.app.profile.SyntheticShotRecords
import com.runout.app.storage.db.dto.ShotAttemptPayloads
import com.runout.app.tools.PracticeLogEntry
import com.runout.app.tools.TutorialsAndDrillsCatalog
import com.runout.app.ui.practiceLogEntryOf
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest

/**
 * The activity log, the XP ledger, the rating history and the rating's counters, on the in-memory repositories the screens
 * and tests use (the Room ones are covered in `RunoutRoomStorageTest`), and what "Delete my shot history" removes and keeps.
 */
class ProgressStorageTest {

    @Test
    fun theActivityLogKeepsKindAndTimeOldestFirst() = runTest {
        val log = InMemoryActivityLogRepository()
        log.add(ActivityEntry(ActivityKind.SCOREKEEPER_RACK, atEpochMs = 3_000L))
        log.add(ActivityEntry(ActivityKind.PHOTO_SCAN, atEpochMs = 1_000L))
        log.add(ActivityEntry(ActivityKind.LESSON_FINISHED, atEpochMs = 2_000L, subject = "walkthrough-1"))
        log.add(ActivityEntry(ActivityKind.CALIBRATION, atEpochMs = 4_000L, subject = "table-9"))
        log.add(ActivityEntry(ActivityKind.SCOREKEEPER_TAKE_BACK, atEpochMs = 5_000L))

        assertEquals(
            listOf(
                ActivityEntry(ActivityKind.PHOTO_SCAN, 1_000L),
                ActivityEntry(ActivityKind.LESSON_FINISHED, 2_000L, "walkthrough-1"),
                ActivityEntry(ActivityKind.SCOREKEEPER_RACK, 3_000L),
                ActivityEntry(ActivityKind.CALIBRATION, 4_000L, "table-9"),
                ActivityEntry(ActivityKind.SCOREKEEPER_TAKE_BACK, 5_000L),
            ),
            log.all(),
        )
        assertEquals(log.all(), log.observeAll().first())
    }

    @Test
    fun theXpLedgerAddsPerDayAndSourceAndTheTotalIsTheirSum() = runTest {
        val ledger = InMemoryXpLedgerRepository()
        assertEquals(0, ledger.total())

        ledger.add(listOf(XpLedgerEntry(20_000, "RECORD_SHOT", 40), XpLedgerEntry(20_000, "ACTIVE_DAY", 25)))
        ledger.add(listOf(XpLedgerEntry(20_000, "RECORD_SHOT", 10), XpLedgerEntry(20_001, "RECORD_SHOT", 30)))
        ledger.add(listOf(XpLedgerEntry(20_001, "KEEP_SCORE", 0)))
        ledger.add(listOf(XpLedgerEntry(20_001, "KEEP_SCORE", 10), XpLedgerEntry(20_001, "KEEP_SCORE", -10)))

        assertEquals(
            listOf(
                XpLedgerEntry(20_000, "ACTIVE_DAY", 25),
                XpLedgerEntry(20_000, "RECORD_SHOT", 50),
                XpLedgerEntry(20_001, "KEEP_SCORE", 0),
                XpLedgerEntry(20_001, "RECORD_SHOT", 30),
            ),
            ledger.all(),
        )
        assertEquals(105, ledger.total())
        assertEquals(105, ledger.observeTotal().first())
    }

    @Test
    fun theRatingHistoryKeepsOneSnapshotPerSessionAndASessionThatGoesOnReplacesItsOwn() = runTest {
        val history = InMemoryRatingHistoryRepository()
        val first = RatingSnapshot(sessionEndEpochMs = 1_000L, rating = 512.3, plusMinus = 95, shotsUsed = 22, physicsVersion = 1)
        val secondEarly = RatingSnapshot(5_000L, 530.0, 90, 30, 1)
        val secondLater = RatingSnapshot(6_000L, 541.8, 88, 34, 1)

        history.record(first)
        history.record(secondEarly)
        history.record(secondLater, replacingSessionEnd = 5_000L)

        assertEquals(listOf(first, secondLater), history.all())
        assertEquals(listOf(first, secondLater), history.observeAll().first())
        history.record(first.copy(rating = 513.0))
        assertEquals(2, history.all().size, "a snapshot under the same end time is replaced")
    }

    @Test
    fun theRatingCountersStartAtZeroAndNothingAndAreSet() = runTest {
        val state = InMemoryRatingStateRepository()
        assertEquals(0, state.skippedShots())
        assertNull(state.lastShownPhysicsVersion())

        state.addSkippedShot()
        state.addSkippedShot()
        state.setLastShownPhysicsVersion(3)

        assertEquals(2, state.skippedShots())
        assertEquals(2, state.observeSkippedShots().first())
        assertEquals(3, state.lastShownPhysicsVersion())
    }

    @Test
    fun deletingTheShotHistoryRemovesTheShotsNotesActivityRatingHistoryAndCountersAndKeepsTheXp() = runTest {
        val storage = RunoutStorage.inMemory()
        storage.shotHistory.add(ShotAttemptPayloads.toStored(SyntheticShotRecords.record(1, made = true, tableId = null)))
        storage.tableFeedback.add(
            TableFeedback("fb-1", "table-1", 1L, TableSpeedFeel.FAST, null, null, null, null, null),
        )
        storage.activityLog.add(ActivityEntry(ActivityKind.PHOTO_SCAN, 1L))
        storage.ratingHistory.record(RatingSnapshot(1L, 500.0, 90, 20, 1))
        storage.ratingState.addSkippedShot()
        storage.ratingState.setLastShownPhysicsVersion(1)
        storage.xpLedger.add(listOf(XpLedgerEntry(20_000, "RECORD_SHOT", 120)))
        storage.practiceLog.add(PracticeLogEntry("log-1", "drill-1", "A drill", "2026-12-01", 4, 10))

        storage.deleteShotHistory()

        assertEquals(0, storage.shotHistory.count())
        assertNull(storage.tableFeedback.latestFor("table-1"))
        assertTrue(storage.activityLog.all().isEmpty())
        assertTrue(storage.ratingHistory.all().isEmpty())
        assertEquals(0, storage.ratingState.skippedShots())
        assertNull(storage.ratingState.lastShownPhysicsVersion())
        // What stays.
        assertEquals(120, storage.xpLedger.total(), "the stage stays where it was")
        assertEquals(listOf(XpLedgerEntry(20_000, "RECORD_SHOT", 120)), storage.xpLedger.all())
        assertEquals(1, storage.practiceLog.observeAll().first().size)
    }

    // The calendar days the log and the XP are kept under.

    @Test
    fun aDayNumberIsTurnedIntoItsDateWithLeapDaysAndCenturiesRight() {
        assertEquals("1970-01-01", isoDateOfDayNumber(0))
        assertEquals("1969-12-31", isoDateOfDayNumber(-1))
        assertEquals("2000-02-29", isoDateOfDayNumber(11_016))
        assertEquals("2026-12-02", isoDateOfDayNumber(20_789))
        assertEquals("2100-03-01", isoDateOfDayNumber(47_541))
    }

    @Test
    fun theLocalDayIsTheUtcDayMovedByTheTimeZoneOffsetAndTheDateFollowsIt() {
        val moment = 1_796_212_800_000L // 2026-12-02 12:00 UTC
        val local = localDayNumber(moment)
        val utc = moment.floorDiv(86_400_000L)
        assertTrue(local - utc in -1L..1L, "a time zone moves the day by at most one")
        assertEquals(isoDateOfDayNumber(local), localIsoDate(moment))
        assertEquals(local, localDayNumber(moment + 1_000L), "a second later is the same day at noon UTC")
    }

    // The practice log.

    @Test
    fun aSavedDrillSetIsDatedWithARealDateNotTheWordToday() {
        val drill = TutorialsAndDrillsCatalog.allDrills().first()
        val now = 1_796_212_800_000L
        val entry = practiceLogEntryOf(now, sequence = 3, drill = drill, successes = 6, attempts = 10, notes = "  felt good  ")

        assertEquals(localIsoDate(now), entry.dateIso)
        assertTrue(Regex("""\d{4}-\d{2}-\d{2}""").matches(entry.dateIso), entry.dateIso)
        assertFalse(entry.dateIso.equals("Today", ignoreCase = true))
        assertEquals("log-$now-3", entry.id)
        assertEquals(drill.id, entry.drillId)
        assertEquals(6, entry.successes)
        assertEquals(10, entry.attempts)
        assertEquals("felt good", entry.notes)
    }

    @Test
    fun aSavedDrillSetNeverRecordsMoreMakesThanTries() {
        val drill = TutorialsAndDrillsCatalog.allDrills().first()
        assertEquals(10, practiceLogEntryOf(1L, 1, drill, successes = 14, attempts = 10, notes = "").successes)
        assertEquals(0, practiceLogEntryOf(1L, 1, drill, successes = -2, attempts = 10, notes = "").successes)
    }
}
