package com.runout.app.storage

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.runout.app.profile.SyntheticShotRecords
import com.runout.app.storage.db.RunoutDatabase
import com.runout.app.storage.db.dto.ShotAttemptPayloads
import com.runout.app.tools.PracticeLogEntry
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * The Room side of what the practice stages and the Runout Rating keep: round trips, what "Delete my shot history"
 * removes and keeps, and the version 1 to version 2 migration that adds the four tables.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class RunoutRoomProgressStorageTest {

    private lateinit var context: Context
    private lateinit var database: RunoutDatabase
    private lateinit var storage: RunoutStorage

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        database = Room.inMemoryDatabaseBuilder<RunoutDatabase>(context)
            .setQueryCoroutineContext(Dispatchers.IO)
            .build()
        storage = RunoutStorage.fromDatabase(database)
    }

    @After
    fun tearDown() {
        database.close()
    }

    @Test
    fun theActivityLogRoundTripsOldestFirstAndIgnoresAKindThisBuildDoesNotKnow() = runBlocking {
        val log = storage.activityLog
        log.add(ActivityEntry(ActivityKind.SCOREKEEPER_RACK, 3_000L))
        log.add(ActivityEntry(ActivityKind.LESSON_FINISHED, 1_000L, "walkthrough-2"))
        log.add(ActivityEntry(ActivityKind.CALIBRATION, 2_000L, "table-4"))
        database.activityLogDao().insert(
            com.runout.app.storage.db.ActivityLogEntity(kind = "SOMETHING_LATER", atEpochMs = 2_500L, subject = null),
        )

        val expected = listOf(
            ActivityEntry(ActivityKind.LESSON_FINISHED, 1_000L, "walkthrough-2"),
            ActivityEntry(ActivityKind.CALIBRATION, 2_000L, "table-4"),
            ActivityEntry(ActivityKind.SCOREKEEPER_RACK, 3_000L),
        )
        assertEquals(expected, log.all())
        assertEquals(expected, log.observeAll().first())
    }

    @Test
    fun theXpLedgerAddsToADayAndSourceAndTotalsThem() = runBlocking {
        val ledger = storage.xpLedger
        assertEquals(0, ledger.total())

        ledger.add(listOf(XpLedgerEntry(20_789, "RECORD_SHOT", 40), XpLedgerEntry(20_789, "ACTIVE_DAY", 25)))
        ledger.add(listOf(XpLedgerEntry(20_789, "RECORD_SHOT", 10), XpLedgerEntry(20_790, "KEEP_SCORE", 10)))
        ledger.add(listOf(XpLedgerEntry(20_790, "KEEP_SCORE", -10), XpLedgerEntry(20_790, "FINISH_LESSON", 0)))

        assertEquals(
            listOf(
                XpLedgerEntry(20_789, "ACTIVE_DAY", 25),
                XpLedgerEntry(20_789, "RECORD_SHOT", 50),
                XpLedgerEntry(20_790, "KEEP_SCORE", 0),
            ),
            ledger.all(),
        )
        assertEquals(75, ledger.total())
        assertEquals(75, ledger.observeTotal().first())
    }

    @Test
    fun theRatingHistoryRoundTripsAndASessionThatGoesOnReplacesItsOwnSnapshot() = runBlocking {
        val history = storage.ratingHistory
        val first = RatingSnapshot(1_000L, 512.3, 95, 22, 1)
        val early = RatingSnapshot(5_000L, 530.0, 90, 30, 1)
        val later = RatingSnapshot(6_000L, 541.8, 88, 34, 2)

        history.record(first)
        history.record(early)
        history.record(later, replacingSessionEnd = 5_000L)

        assertEquals(listOf(first, later), history.all())
        assertEquals(listOf(first, later), history.observeAll().first())
    }

    @Test
    fun theRatingCountersCountSkippedShotsAndKeepThePhysicsVersionShown() = runBlocking {
        val state = storage.ratingState
        assertEquals(0, state.skippedShots())
        assertNull(state.lastShownPhysicsVersion())

        state.addSkippedShot()
        state.addSkippedShot()
        state.addSkippedShot()
        state.setLastShownPhysicsVersion(1)
        state.setLastShownPhysicsVersion(2)

        assertEquals(3, state.skippedShots())
        assertEquals(3, state.observeSkippedShots().first())
        assertEquals(2, state.lastShownPhysicsVersion())
    }

    @Test
    fun deletingTheShotHistoryRemovesWhatGoesWithItAndKeepsTheXpTheSavedTablesAndThePracticeLog() = runBlocking {
        storage.shotHistory.add(ShotAttemptPayloads.toStored(SyntheticShotRecords.record(1, made = true, tableId = null)))
        storage.tableFeedback.add(TableFeedback("fb-1", "table-1", 1L, TableSpeedFeel.FAST, null, null, null, null, null))
        storage.activityLog.add(ActivityEntry(ActivityKind.PHOTO_SCAN, 1L))
        storage.ratingHistory.record(RatingSnapshot(1L, 500.0, 90, 20, 1))
        storage.ratingState.addSkippedShot()
        storage.ratingState.setLastShownPhysicsVersion(1)
        storage.xpLedger.add(listOf(XpLedgerEntry(20_789, "RECORD_SHOT", 120)))
        storage.practiceLog.add(PracticeLogEntry("log-1", "drill-1", "A drill", "2026-12-02", 4, 10))

        storage.deleteShotHistory()

        assertEquals(0, storage.shotHistory.count())
        assertNull(storage.tableFeedback.latestFor("table-1"))
        assertTrue(storage.activityLog.all().isEmpty())
        assertTrue(storage.ratingHistory.all().isEmpty())
        assertEquals(0, storage.ratingState.skippedShots())
        assertNull(storage.ratingState.lastShownPhysicsVersion())

        assertEquals(120, storage.xpLedger.total())
        assertEquals(listOf(XpLedgerEntry(20_789, "RECORD_SHOT", 120)), storage.xpLedger.all())
        assertEquals(1, storage.practiceLog.observeAll().first().size)
    }

    @Test
    fun aVersion1DatabaseOpensAtVersion2KeepingItsRowsAndGainingTheNewTables() = runBlocking {
        val dbFile = context.getDatabasePath("runout_migration_test.db")
        dbFile.parentFile?.mkdirs()
        if (dbFile.exists()) dbFile.delete()

        // A database as version 1 of the app left it: the four tables, Room's identity row and user_version 1.
        val old = context.openOrCreateDatabase(dbFile.absolutePath, Context.MODE_PRIVATE, null)
        listOf(
            "CREATE TABLE IF NOT EXISTS `shot_attempt` (`id` TEXT NOT NULL, `recorded_at` INTEGER NOT NULL, " +
                "`table_profile_id` TEXT, `game_type` TEXT NOT NULL, `made` INTEGER, `source` TEXT NOT NULL, " +
                "`payload` TEXT NOT NULL, PRIMARY KEY(`id`))",
            "CREATE INDEX IF NOT EXISTS `index_shot_attempt_recorded_at` ON `shot_attempt` (`recorded_at`)",
            "CREATE INDEX IF NOT EXISTS `index_shot_attempt_table_profile_id` ON `shot_attempt` (`table_profile_id`)",
            "CREATE TABLE IF NOT EXISTS `table_profile` (`id` TEXT NOT NULL, `name` TEXT NOT NULL, " +
                "`created_at` INTEGER NOT NULL, `updated_at` INTEGER NOT NULL, `payload` TEXT NOT NULL, PRIMARY KEY(`id`))",
            "CREATE TABLE IF NOT EXISTS `table_feedback` (`id` TEXT NOT NULL, `table_profile_id` TEXT NOT NULL, " +
                "`recorded_at` INTEGER NOT NULL, `speed` TEXT, `pockets` TEXT, `rails` TEXT, `hard_shots` TEXT, " +
                "`hard_shot_limit_mps` REAL, `note` TEXT, PRIMARY KEY(`id`))",
            "CREATE INDEX IF NOT EXISTS `index_table_feedback_table_profile_id` ON `table_feedback` (`table_profile_id`)",
            "CREATE TABLE IF NOT EXISTS `practice_log` (`id` TEXT NOT NULL, `drill_id` TEXT NOT NULL, " +
                "`drill_title` TEXT NOT NULL, `date_iso` TEXT NOT NULL, `successes` INTEGER NOT NULL, " +
                "`attempts` INTEGER NOT NULL, `notes` TEXT NOT NULL, PRIMARY KEY(`id`))",
            "CREATE TABLE IF NOT EXISTS room_master_table (id INTEGER PRIMARY KEY,identity_hash TEXT)",
            "INSERT OR REPLACE INTO room_master_table (id,identity_hash) VALUES(42, 'dd6901917847dab65a6a3daea6d35b28')",
            "INSERT INTO practice_log VALUES ('log-old', 'drill-1', 'A drill', '2026-11-20', 7, 10, '')",
            "PRAGMA user_version = 1",
        ).forEach { old.execSQL(it) }
        old.close()

        val migrated = Room.databaseBuilder<RunoutDatabase>(context = context, name = dbFile.absolutePath)
            .setQueryCoroutineContext(Dispatchers.IO)
            .build()
        try {
            val store = RunoutStorage.fromDatabase(migrated)
            assertEquals(listOf("log-old"), store.practiceLog.observeAll().first().map { it.id })
            assertEquals(0, store.xpLedger.total())
            store.xpLedger.add(listOf(XpLedgerEntry(20_789, "RECORD_SHOT", 10)))
            store.activityLog.add(ActivityEntry(ActivityKind.PHOTO_SCAN, 5L))
            store.ratingHistory.record(RatingSnapshot(5L, 500.0, 90, 20, 1))
            store.ratingState.addSkippedShot()
            assertEquals(10, store.xpLedger.total())
            assertEquals(1, store.activityLog.all().size)
            assertEquals(1, store.ratingHistory.all().size)
            assertEquals(1, store.ratingState.skippedShots())
        } finally {
            migrated.close()
            dbFile.delete()
        }
    }
}
