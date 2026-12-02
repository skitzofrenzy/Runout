package com.runout.app.storage

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.runout.app.calibration.SampleCalibrationSessions
import com.runout.app.storage.db.RunoutDatabase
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

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class RunoutRoomStorageTest {

    private lateinit var context: Context
    private lateinit var database: RunoutDatabase
    private lateinit var storage: RunoutStorage
    private var fakeClockMs: Long = 1_000L

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        database = Room.inMemoryDatabaseBuilder<RunoutDatabase>(context)
            .setQueryCoroutineContext(Dispatchers.IO)
            .build()
        storage = RunoutStorage.fromDatabase(database, clockEpochMs = { fakeClockMs })
    }

    @After
    fun tearDown() {
        database.close()
    }

    @Test
    fun shotHistoryRoundTripsEmitsNewestFirstAndDeletesAll() = runBlocking {
        val repo = storage.shotHistory
        assertEquals(0, repo.count())

        val first = StoredShotAttempt(
            id = "shot-1",
            recordedAtEpochMs = 1_000L,
            tableProfileId = "table-1",
            gameType = "EIGHT_BALL",
            made = true,
            source = "DRAG",
            payloadJson = """{"v":1,"shot":1}""",
        )
        val second = StoredShotAttempt(
            id = "shot-2",
            recordedAtEpochMs = 3_000L,
            tableProfileId = null,
            gameType = "NINE_BALL",
            made = false,
            source = "PHOTO",
            payloadJson = """{"v":1,"shot":2}""",
        )
        val third = StoredShotAttempt(
            id = "shot-3",
            recordedAtEpochMs = 2_000L,
            tableProfileId = "table-1",
            gameType = "TEN_BALL",
            made = null,
            source = "OUTCOME_ONLY",
            payloadJson = """{"v":1,"shot":3}""",
        )

        repo.add(first)
        repo.add(second)
        repo.add(third)

        assertEquals(3, repo.count())
        assertEquals(listOf(second, third, first), repo.all())
        assertEquals(listOf(second, third), repo.observeRecent(2).first())

        repo.deleteAll()
        assertEquals(0, repo.count())
        assertEquals(emptyList<StoredShotAttempt>(), repo.all())
        assertEquals(emptyList<StoredShotAttempt>(), repo.observeRecent(5).first())
    }

    @Test
    fun tableProfilesRoundTripUpsertPreservesOrderAndDeletes() = runBlocking {
        val repo = storage.tableProfiles
        val samples = SampleCalibrationSessions.defaultSavedProfiles()
        val first = samples[0].copy(id = "user-table-1", applySlopeInPhysics = true)
        val second = samples[2].copy(id = "user-table-2")

        fakeClockMs = 10_000L
        repo.upsert(first)
        fakeClockMs = 20_000L
        repo.upsert(second)

        assertEquals(listOf(second, first), repo.observeAll().first())

        // Updating first keeps its created_at and advances updated_at so it moves ahead of second.
        fakeClockMs = 30_000L
        val renamedFirst = first.copy(profileName = "Home 9ft Simonis")
        repo.upsert(renamedFirst)
        assertEquals(listOf(renamedFirst, second), repo.observeAll().first())
        assertEquals(10_000L, database.tableProfileDao().findCreatedAt(first.id))

        repo.delete(second.id)
        assertEquals(listOf(renamedFirst), repo.observeAll().first())
    }

    @Test
    fun tableFeedbackRoundTripsLatestObserveAndDeleteAll() = runBlocking {
        val repo = storage.tableFeedback
        assertNull(repo.latestFor("table-1"))

        val older = TableFeedback(
            id = "fb-1",
            tableProfileId = "table-1",
            recordedAtEpochMs = 1_000L,
            speed = TableSpeedFeel.FAST,
            pockets = PocketFeel.TIGHT,
            rails = RailFeel.LIVELY,
            hardShots = HardShotFeel.SOMETIMES_JUMP,
            hardShotLimitMps = 3.25,
            note = "Fast cloth, cushions kick hard",
        )
        val newer = TableFeedback(
            id = "fb-2",
            tableProfileId = "table-1",
            recordedAtEpochMs = 2_000L,
            speed = TableSpeedFeel.NORMAL,
            pockets = null,
            rails = RailFeel.NORMAL,
            hardShots = HardShotFeel.STAY_ON,
            hardShotLimitMps = null,
            note = null,
        )
        val otherTable = TableFeedback(
            id = "fb-3",
            tableProfileId = "table-2",
            recordedAtEpochMs = 5_000L,
            speed = TableSpeedFeel.SLOW,
            pockets = PocketFeel.GENEROUS,
            rails = RailFeel.DEAD,
            hardShots = null,
            hardShotLimitMps = null,
            note = "Bar table",
        )

        repo.add(older)
        repo.add(newer)
        repo.add(otherTable)

        assertEquals(newer, repo.latestFor("table-1"))
        assertEquals(listOf(newer, older), repo.observeFor("table-1").first())
        assertEquals(otherTable, repo.latestFor("table-2"))

        repo.deleteAll()
        assertNull(repo.latestFor("table-1"))
        assertNull(repo.latestFor("table-2"))
        assertEquals(emptyList<TableFeedback>(), repo.observeFor("table-1").first())
    }

    @Test
    fun practiceLogRoundTripsNewestFirstAndDeletesAll() = runBlocking {
        val repo = storage.practiceLog
        assertEquals(emptyList<PracticeLogEntry>(), repo.observeAll().first())

        val first = PracticeLogEntry(
            id = "pl-1",
            drillId = "drill-stop-shot",
            drillTitle = "Stop-Shot Precision",
            dateIso = "2026-11-26",
            successes = 8,
            attempts = 10,
            notes = "Clean stun",
        )
        val second = PracticeLogEntry(
            id = "pl-2",
            drillId = "drill-lag-speed",
            drillTitle = "Lag Speed Control",
            dateIso = "2026-11-26",
            successes = 7,
            attempts = 10,
            notes = "",
        )

        repo.add(first)
        repo.add(second)
        assertEquals(listOf(second, first), repo.observeAll().first())

        repo.deleteAll()
        assertEquals(emptyList<PracticeLogEntry>(), repo.observeAll().first())
    }

    @Test
    fun fileBackedDatabaseSurvivesCloseAndReopen() = runBlocking {
        val dbFile = context.getDatabasePath("runout_restart_test.db")
        dbFile.parentFile?.mkdirs()
        if (dbFile.exists()) dbFile.delete()

        val profile = SampleCalibrationSessions.defaultSavedProfiles().first().copy(id = "persisted-table-1")
        val logEntry = PracticeLogEntry(
            id = "persisted-log-1",
            drillId = "drill-stop-shot",
            drillTitle = "Stop-Shot Precision",
            dateIso = "2026-11-26",
            successes = 9,
            attempts = 10,
            notes = "Persisted across restart",
        )

        val db1 = Room.databaseBuilder<RunoutDatabase>(context = context, name = dbFile.absolutePath)
            .setQueryCoroutineContext(Dispatchers.IO)
            .build()
        try {
            val store1 = RunoutStorage.fromDatabase(db1, clockEpochMs = { 50_000L })
            store1.tableProfiles.upsert(profile)
            store1.practiceLog.add(logEntry)
        } finally {
            db1.close()
        }

        assertTrue("Database file must exist on disk", dbFile.exists())

        val db2 = Room.databaseBuilder<RunoutDatabase>(context = context, name = dbFile.absolutePath)
            .setQueryCoroutineContext(Dispatchers.IO)
            .build()
        try {
            val store2 = RunoutStorage.fromDatabase(db2, clockEpochMs = { 60_000L })
            assertEquals(listOf(profile), store2.tableProfiles.observeAll().first())
            assertEquals(listOf(logEntry), store2.practiceLog.observeAll().first())
        } finally {
            db2.close()
            dbFile.delete()
        }
    }
}
