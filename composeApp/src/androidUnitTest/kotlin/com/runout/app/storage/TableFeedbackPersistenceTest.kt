package com.runout.app.storage

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.runout.app.planning.TableFeedbackChoice
import com.runout.app.planning.TableFeedbackEffects
import com.runout.app.storage.db.RunoutDatabase
import com.runout.engine.model.PlayerProfile
import com.runout.engine.model.PocketPreset
import com.runout.engine.model.TableSpec
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** A saved table and its feedback are still there when the database is opened again, as after the app restarts. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class TableFeedbackPersistenceTest {
    private lateinit var context: Context
    private lateinit var file: File
    private val open = mutableListOf<RunoutDatabase>()

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        file = File.createTempFile("runout-feedback", ".db")
    }

    @After
    fun tearDown() {
        open.forEach { it.close() }
        file.delete()
    }

    private fun openStorage(): RunoutStorage {
        val database = Room.databaseBuilder<RunoutDatabase>(context = context, name = file.absolutePath)
            .setQueryCoroutineContext(Dispatchers.IO)
            .build()
        open += database
        return RunoutStorage.fromDatabase(database)
    }

    @Test
    fun feedbackAndTheTableItDescribesSurviveARestartAndTheLaterFeedbackIsTheLatest() = runBlocking {
        val table = TableSpec.nineFootPool()
        val first = TableFeedbackEffects.prepareSave(
            profile = null,
            previous = null,
            choice = TableFeedbackChoice(
                speed = TableSpeedFeel.FAST,
                pockets = PocketFeel.TIGHT,
                rails = RailFeel.LIVELY,
                hardShots = HardShotFeel.SOMETIMES_JUMP,
                hardShotUnits = 8.0,
                note = "Fast cloth near the foot cushion",
            ),
            sessionTable = table,
            newTableName = "Club table 3",
            newProfileId = "table-1",
            feedbackId = "fb-1",
            nowEpochMs = 1_000L,
        )
        val firstRun = openStorage()
        firstRun.tableProfiles.upsert(first.profile)
        firstRun.tableFeedback.add(first.feedback)
        open.removeAt(open.lastIndex).close()

        // The app starts again: a new connection to the same file.
        val secondRun = openStorage()
        assertEquals(listOf(first.profile), secondRun.tableProfiles.observeAll().first())
        assertEquals(first.feedback, secondRun.tableFeedback.latestFor("table-1"))
        val stored = secondRun.tableProfiles.observeAll().first().single()
        assertEquals(PlayerProfile.speedForUnits(8.0), stored.baseTableSpec.hardShotLimitMps)
        assertEquals(PocketPreset.TOURNAMENT, stored.baseTableSpec.pocketPreset)

        // A later feedback replaces the first one's effect on the stored table and becomes the latest.
        val second = TableFeedbackEffects.prepareSave(
            profile = stored,
            previous = secondRun.tableFeedback.latestFor("table-1"),
            choice = TableFeedbackChoice(speed = TableSpeedFeel.SLOW, pockets = PocketFeel.NORMAL, rails = RailFeel.NORMAL),
            sessionTable = table,
            newTableName = "",
            newProfileId = "unused",
            feedbackId = "fb-2",
            nowEpochMs = 2_000L,
        )
        secondRun.tableProfiles.upsert(second.profile)
        secondRun.tableFeedback.add(second.feedback)
        open.removeAt(open.lastIndex).close()

        val thirdRun = openStorage()
        assertEquals(second.feedback, thirdRun.tableFeedback.latestFor("table-1"))
        assertEquals(listOf(second.feedback, first.feedback), thirdRun.tableFeedback.observeFor("table-1").first())
        val after = thirdRun.tableProfiles.observeAll().first().single()
        assertEquals(0.0125, after.calibratedParams.cloth.rollingResistanceMuR, 1e-12)
        assertEquals(table.cloth, after.baseTableSpec.cloth)
    }

    @Test
    fun deletingTheShotHistoryRemovesTheTableNotesButKeepsTheSavedTable() = runBlocking {
        val saved = TableFeedbackEffects.prepareSave(
            profile = null,
            previous = null,
            choice = TableFeedbackChoice(speed = TableSpeedFeel.FAST, note = "Typed by the player"),
            sessionTable = TableSpec.nineFootPool(),
            newTableName = "Home table",
            newProfileId = "table-2",
            feedbackId = "fb-1",
            nowEpochMs = 1_000L,
        )
        val storage = openStorage()
        storage.tableProfiles.upsert(saved.profile)
        storage.tableFeedback.add(saved.feedback)
        assertNotNull(storage.tableFeedback.latestFor("table-2"))

        // What the Defaults screen runs for "Delete my shot history".
        storage.shotHistory.deleteAll()
        storage.tableFeedback.deleteAll()

        assertNull(storage.tableFeedback.latestFor("table-2"))
        assertEquals(listOf(saved.profile), storage.tableProfiles.observeAll().first())
    }
}
