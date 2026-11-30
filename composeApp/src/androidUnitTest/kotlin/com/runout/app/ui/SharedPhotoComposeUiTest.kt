package com.runout.app.ui

import android.os.Looper
import androidx.compose.ui.platform.AndroidUiDispatcher
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.isEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import com.runout.app.AppContent
import com.runout.app.SHARED_PHOTO_CANCEL_LABEL
import com.runout.app.SHARED_PHOTO_DIALOG_TEXT
import com.runout.app.SHARED_PHOTO_DIALOG_TITLE
import com.runout.app.SHARED_PHOTO_START_LABEL
import com.runout.app.camera.GALLERY_PHOTO_UNREADABLE_MESSAGE
import com.runout.app.camera.ImportedPhotoFrame
import com.runout.app.camera.SampleCapturedPhotos
import com.runout.app.legal.LegalConfig
import com.runout.app.legal.LegalCopy
import com.runout.app.navigation.INCOMING_PHOTO_FIRST_ONLY_MESSAGE
import com.runout.app.navigation.INCOMING_PHOTO_REFUSED_MESSAGE
import com.runout.app.navigation.IncomingPhoto
import com.runout.app.navigation.IncomingPhotoInbox
import com.runout.app.navigation.IncomingPhotoReader
import com.runout.app.navigation.IncomingPhotoRefusal
import com.runout.app.storage.DefaultPlanLength
import com.runout.app.storage.NextButtonMode
import com.runout.app.storage.RunoutStorage
import com.runout.app.storage.SavedSetupPreferences
import com.runout.app.storage.SetupPreferencesStore
import com.runout.app.storage.TableSizePreset
import com.runout.engine.model.GameType
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * A photo shared to Runout: on a cold start and while the app is open it opens the photo scan on the check step;
 * on a first run it waits for the notice and the setup; during a table update it asks first; a photo that cannot be
 * used says so in a plain sentence and leaves the screen as it is.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xxhdpi")
class SharedPhotoComposeUiTest {

    @get:Rule
    val composeRule = createComposeRule()

    /**
     * Gives the planner work the test left running a chance to finish, so it never lands in the next test's
     * composition. The planner and the scan hand their results to the main thread through Compose's shared UI
     * dispatcher; if that hand-over is still queued when the test runner clears the main looper between tests, the
     * dispatcher keeps waiting for it and every later test that changes state from outside a composition never
     * becomes idle. Keep the main looper turning for a moment so late results land here.
     */
    @After
    fun letLateBackgroundWorkLand() {
        repeat(DRAIN_ROUNDS) {
            CoroutineScope(AndroidUiDispatcher.Main).launch { }
            shadowOf(Looper.getMainLooper()).idle()
            Thread.sleep(DRAIN_PAUSE_MS)
        }
        shadowOf(Looper.getMainLooper()).idle()
    }

    private val photo = IncomingPhoto.Image("content://media/external/images/media/42", hadSeveral = false)

    private val sample = SampleCapturedPhotos.renderPresetAsRawArgbFrame()

    /** Reads nothing from a device: hands back a photo of a table, or fails, and notes which handles it was asked for. */
    private class FakeReader(private val outcome: () -> Result<ImportedPhotoFrame>) : IncomingPhotoReader {
        val handles = mutableListOf<String>()

        override suspend fun read(handle: String): Result<ImportedPhotoFrame> {
            handles += handle
            return outcome()
        }
    }

    private fun readable() = FakeReader {
        Result.success(
            ImportedPhotoFrame(
                id = "shared_test",
                title = "Shared Photo",
                subtitle = "Shared to Runout (${sample.width}×${sample.height})",
                frame = sample,
            ),
        )
    }

    private fun unreadable() = FakeReader { Result.failure(java.io.IOException("revoked")) }

    private fun prefs(
        completed: Boolean = true,
        mode: NextButtonMode = NextButtonMode.PREVIEW,
    ) = SavedSetupPreferences(
        hasCompletedSetup = completed,
        gameType = GameType.NINE_BALL,
        tableSizePreset = TableSizePreset.NINE_FOOT,
        defaultPlanLength = DefaultPlanLength.TWO,
        nextButtonMode = mode,
        playedTipSeen = true,
    )

    private fun start(
        store: SharedPhotoStore,
        inbox: IncomingPhotoInbox,
        storage: RunoutStorage = RunoutStorage.inMemory(),
    ) {
        composeRule.setContent { AppContent(setupStore = store, runoutStorage = storage, incomingPhotos = inbox) }
        composeRule.waitForIdle()
    }

    /** Hands [shared] to the inbox the way the activity does: from the main thread, while the app is running. */
    private fun share(inbox: IncomingPhotoInbox, shared: IncomingPhoto) {
        composeRule.runOnUiThread { inbox.offer(shared) }
        composeRule.waitForIdle()
    }

    private fun waitForText(text: String, substring: Boolean = false) {
        composeRule.waitUntil(timeoutMillis = 60_000L) {
            composeRule.onAllNodes(hasText(text, substring = substring)).fetchSemanticsNodes().isNotEmpty()
        }
    }

    private fun waitForNoText(text: String) {
        composeRule.waitUntil(timeoutMillis = 60_000L) {
            composeRule.onAllNodesWithText(text).fetchSemanticsNodes().isEmpty()
        }
    }

    private fun assertNoText(text: String) {
        assertTrue(composeRule.onAllNodesWithText(text).fetchSemanticsNodes().isEmpty(), "\"$text\" is not on screen")
    }

    private fun waitForEnabled(text: String) {
        composeRule.waitUntil(timeoutMillis = 60_000L) {
            composeRule.onAllNodes(hasText(text) and isEnabled()).fetchSemanticsNodes().isNotEmpty()
        }
    }

    /** The scan has the shared photo loaded and is at the check step, as after a gallery import. */
    private fun waitForTheScanAtTheCheckStep() {
        waitForText("Step 2 of 3 • Check Corners & Balls")
        composeRule.onNodeWithText("Scan Table Photo").assertExists()
    }

    private fun clickInDialog(text: String) {
        composeRule.onNode(hasText(text) and hasAnyAncestor(isDialog())).performClick()
        composeRule.waitForIdle()
    }

    private fun clickInSheet(text: String) {
        composeRule.onNodeWithText(text).performSemanticsAction(SemanticsActions.OnClick)
        composeRule.waitForIdle()
    }

    // ---- a photo shared to a running app ----------------------------------------------------------------------------

    @Test
    fun aPhotoSharedBeforeTheAppStartsOpensTheScanAtTheCheckStep() {
        val reader = readable()
        val inbox = IncomingPhotoInbox(reader)
        inbox.offer(photo)

        start(SharedPhotoStore(prefs()), inbox)

        waitForTheScanAtTheCheckStep()
        assertEquals(listOf(photo.handle), reader.handles)
        assertNull(inbox.pending, "the photo is taken once")
        assertNoText(INCOMING_PHOTO_FIRST_ONLY_MESSAGE)
        assertNoText(GALLERY_PHOTO_UNREADABLE_MESSAGE)
    }

    @Test
    fun aPhotoSharedWhileTheAppIsOpenOpensTheScanAtTheCheckStep() {
        val reader = readable()
        val inbox = IncomingPhotoInbox(reader)
        start(SharedPhotoStore(prefs()), inbox)
        assertTrue(reader.handles.isEmpty())

        share(inbox, photo)

        waitForTheScanAtTheCheckStep()
        assertEquals(listOf(photo.handle), reader.handles)
        assertNull(inbox.pending)
    }

    @Test
    fun aSecondPhotoSharedWhileTheScanIsOpenStartsTheScanAgainOnTheNewPhoto() {
        val reader = readable()
        val inbox = IncomingPhotoInbox(reader)
        start(SharedPhotoStore(prefs()), inbox)
        share(inbox, photo)
        waitForTheScanAtTheCheckStep()

        val next = IncomingPhoto.Image("content://media/external/images/media/43", hadSeveral = false)
        share(inbox, next)

        composeRule.waitUntil(timeoutMillis = 60_000L) { reader.handles.size == 2 }
        assertEquals(listOf(photo.handle, next.handle), reader.handles)
        waitForTheScanAtTheCheckStep()
    }

    @Test
    fun severalSharedPhotosOpenTheFirstAndSayso() {
        val inbox = IncomingPhotoInbox(readable())
        start(SharedPhotoStore(prefs()), inbox)

        share(inbox, photo.copy(hadSeveral = true))

        waitForTheScanAtTheCheckStep()
        waitForText(INCOMING_PHOTO_FIRST_ONLY_MESSAGE)
    }

    // ---- photos that cannot be used ----------------------------------------------------------------------------------

    @Test
    fun aRefusedSourceIsToldInAPlainSentenceAndNothingIsOpened() {
        val reader = readable()
        val inbox = IncomingPhotoInbox(reader)
        start(SharedPhotoStore(prefs()), inbox)

        share(inbox, IncomingPhoto.Refused(IncomingPhotoRefusal.SOURCE_NOT_ALLOWED))

        waitForText(INCOMING_PHOTO_REFUSED_MESSAGE)
        assertEquals("Runout can only open photos shared from your gallery or another app.", INCOMING_PHOTO_REFUSED_MESSAGE)
        assertTrue(reader.handles.isEmpty())
        assertNoText("Scan Table Photo")
        assertNull(inbox.pending)
    }

    @Test
    fun aPhotoThatCannotBeReadIsToldWithTheGalleryMessageAndTheScreenStaysAsItWas() {
        val reader = unreadable()
        val inbox = IncomingPhotoInbox(reader)
        start(SharedPhotoStore(prefs()), inbox)

        share(inbox, photo)

        waitForText(GALLERY_PHOTO_UNREADABLE_MESSAGE)
        assertEquals(1, reader.handles.size)
        assertNoText("Scan Table Photo")
        assertNoText("revoked")
    }

    // ---- first run -------------------------------------------------------------------------------------------------

    @Test
    fun onAFirstRunThePhotoWaitsForTheNoticeAndTheSetupAndThenOpens() {
        val reader = readable()
        val inbox = IncomingPhotoInbox(reader)
        inbox.offer(photo)
        val store = SharedPhotoStore(prefs(completed = false), termsAccepted = false)

        start(store, inbox)

        // The notice comes first, and the photo is still waiting.
        waitForText(LegalCopy.ACK_TITLE)
        assertTrue(reader.handles.isEmpty())
        assertEquals(photo, inbox.pending)

        composeRule.onNodeWithText(LegalCopy.ACK_AGREE_BUTTON).performClick()
        waitForText("Skip")
        assertTrue(reader.handles.isEmpty(), "the setup comes before the photo")
        assertEquals(photo, inbox.pending)

        composeRule.onNodeWithText("Skip").performClick()
        waitForTheScanAtTheCheckStep()
        assertEquals(listOf(photo.handle), reader.handles)
        assertNull(inbox.pending)
    }

    @Test
    fun aPhotoSharedWhileTheNoticeIsOnScreenIsKeptForAfterwards() {
        val reader = readable()
        val inbox = IncomingPhotoInbox(reader)
        start(SharedPhotoStore(prefs(), termsAccepted = false), inbox)
        waitForText(LegalCopy.ACK_TITLE)

        share(inbox, photo)
        assertTrue(reader.handles.isEmpty())
        assertEquals(photo, inbox.pending)

        composeRule.onNodeWithText(LegalCopy.ACK_AGREE_BUTTON).performClick()
        waitForTheScanAtTheCheckStep()
        assertEquals(listOf(photo.handle), reader.handles)
    }

    // ---- a table update is going on ----------------------------------------------------------------------------------

    /** Plays the first shot of the plan and moves to the balls-as-they-stopped step, so a table update is going on. */
    private fun startATableUpdate() {
        composeRule.onAllNodesWithText("Plan").onFirst().performClick()
        waitForEnabled("Played ›")
        composeRule.onNodeWithText("Played ›").performClick()
        waitForText("Did it drop?")
        composeRule.waitForIdle()
        clickInSheet("Made")
        clickInSheet("Move balls on table")
        waitForText(TABLE_UPDATE_BANNER_TEXT)
    }

    /** Opens the Played sheet and answers Made, so Move balls and Take a photo are offered but not yet chosen. */
    private fun openThePlayedSheetAndAnswerMade() {
        composeRule.onAllNodesWithText("Plan").onFirst().performClick()
        waitForEnabled("Played ›")
        composeRule.onNodeWithText("Played ›").performClick()
        waitForText("Did it drop?")
        composeRule.waitForIdle()
        clickInSheet("Made")
    }

    @Test
    fun whileThePlayedSheetIsOpenThePhotoIsAskedAboutAndCancelKeepsTheSheetAsItWas() {
        val reader = readable()
        val inbox = IncomingPhotoInbox(reader)
        val storage = RunoutStorage.inMemory()
        start(SharedPhotoStore(prefs(mode = NextButtonMode.RECORD)), inbox, storage)
        openThePlayedSheetAndAnswerMade()

        share(inbox, photo)

        waitForText(SHARED_PHOTO_DIALOG_TITLE)
        assertTrue(reader.handles.isEmpty(), "nothing is read before the player has answered")
        composeRule.onNodeWithText("Did it drop?").assertExists()

        clickInDialog(SHARED_PHOTO_CANCEL_LABEL)

        waitForNoText(SHARED_PHOTO_DIALOG_TITLE)
        composeRule.onNodeWithText("Did it drop?").assertExists()
        composeRule.onNodeWithText("Made").assertIsSelected()
        composeRule.onNodeWithText("Move balls on table").assertIsEnabled()
        assertNoText("Scan Table Photo")
        assertTrue(reader.handles.isEmpty())
        assertEquals(0, runBlocking { storage.shotHistory.count() })
    }

    @Test
    fun whileThePlayedSheetIsOpenStartClosesItWithoutRecordingAndOpensTheScan() {
        val reader = readable()
        val inbox = IncomingPhotoInbox(reader)
        val storage = RunoutStorage.inMemory()
        start(SharedPhotoStore(prefs(mode = NextButtonMode.RECORD)), inbox, storage)
        openThePlayedSheetAndAnswerMade()
        share(inbox, photo)
        waitForText(SHARED_PHOTO_DIALOG_TITLE)

        clickInDialog(SHARED_PHOTO_START_LABEL)

        waitForTheScanAtTheCheckStep()
        waitForNoText("Did it drop?")
        assertEquals(listOf(photo.handle), reader.handles)
        assertEquals(0, runBlocking { storage.shotHistory.count() })
    }

    @Test
    fun whileThePlayedSheetIsOpenAPhotoThatCannotBeReadLeavesTheSheetOpen() {
        val inbox = IncomingPhotoInbox(unreadable())
        start(SharedPhotoStore(prefs(mode = NextButtonMode.RECORD)), inbox)
        openThePlayedSheetAndAnswerMade()
        share(inbox, photo)
        waitForText(SHARED_PHOTO_DIALOG_TITLE)

        clickInDialog(SHARED_PHOTO_START_LABEL)

        waitForText(GALLERY_PHOTO_UNREADABLE_MESSAGE)
        composeRule.onNodeWithText("Did it drop?").assertExists()
        assertNoText("Scan Table Photo")
    }

    /** The scan the sheet's Take a photo opens, for a photo of the table after the shot. */
    private fun openThePhotoUpdateScan() {
        openThePlayedSheetAndAnswerMade()
        clickInSheet("Take a photo")
        waitForText("Step 1 of 2 • Choose a Table Photo")
        composeRule.onNodeWithText("Update the Table").assertExists()
    }

    @Test
    fun whileThePhotoUpdateScanIsOpenThePhotoIsAskedAboutAndCancelKeepsTheUpdate() {
        val reader = readable()
        val inbox = IncomingPhotoInbox(reader)
        val storage = RunoutStorage.inMemory()
        start(SharedPhotoStore(prefs(mode = NextButtonMode.RECORD)), inbox, storage)
        openThePhotoUpdateScan()

        share(inbox, photo)

        waitForText(SHARED_PHOTO_DIALOG_TITLE)
        assertTrue(reader.handles.isEmpty(), "nothing is read before the player has answered")

        clickInDialog(SHARED_PHOTO_CANCEL_LABEL)

        waitForNoText(SHARED_PHOTO_DIALOG_TITLE)
        composeRule.onNodeWithText("Update the Table").assertExists()
        composeRule.onNodeWithText("Step 1 of 2 • Choose a Table Photo").assertExists()
        assertNoText("Step 2 of 3 • Check Corners & Balls")
        assertTrue(reader.handles.isEmpty())
        assertEquals(0, runBlocking { storage.shotHistory.count() })
    }

    @Test
    fun whileThePhotoUpdateScanIsOpenStartEndsTheUpdateWithoutRecordingAndScansANewTable() {
        val reader = readable()
        val inbox = IncomingPhotoInbox(reader)
        val storage = RunoutStorage.inMemory()
        start(SharedPhotoStore(prefs(mode = NextButtonMode.RECORD)), inbox, storage)
        openThePhotoUpdateScan()
        share(inbox, photo)
        waitForText(SHARED_PHOTO_DIALOG_TITLE)

        clickInDialog(SHARED_PHOTO_START_LABEL)

        waitForTheScanAtTheCheckStep()
        assertEquals(listOf(photo.handle), reader.handles)
        assertNoText("Update the Table")
        assertNoText("Step 2 of 2 • $UPDATE_CHECK_TITLE")
        assertEquals(0, runBlocking { storage.shotHistory.count() })
    }

    @Test
    fun duringATableUpdateThePhotoIsAskedAboutAndCancelKeepsTheUpdate() {
        val reader = readable()
        val inbox = IncomingPhotoInbox(reader)
        val storage = RunoutStorage.inMemory()
        start(SharedPhotoStore(prefs(mode = NextButtonMode.RECORD)), inbox, storage)
        startATableUpdate()

        share(inbox, photo)

        waitForText(SHARED_PHOTO_DIALOG_TITLE)
        composeRule.onNodeWithText(SHARED_PHOTO_DIALOG_TEXT).assertExists()
        assertEquals("Start a new table from this photo?", SHARED_PHOTO_DIALOG_TITLE)
        assertTrue(reader.handles.isEmpty(), "nothing is read before the player has answered")
        assertNull(inbox.pending)

        clickInDialog(SHARED_PHOTO_CANCEL_LABEL)

        waitForNoText(SHARED_PHOTO_DIALOG_TITLE)
        composeRule.onNodeWithText(TABLE_UPDATE_BANNER_TEXT).assertExists()
        assertNoText("Scan Table Photo")
        assertTrue(reader.handles.isEmpty())
        assertEquals(0, runBlocking { storage.shotHistory.count() })
    }

    @Test
    fun duringATableUpdateStartEndsTheUpdateWithoutRecordingAndOpensTheScan() {
        val reader = readable()
        val inbox = IncomingPhotoInbox(reader)
        val storage = RunoutStorage.inMemory()
        start(SharedPhotoStore(prefs(mode = NextButtonMode.RECORD)), inbox, storage)
        startATableUpdate()
        share(inbox, photo)
        waitForText(SHARED_PHOTO_DIALOG_TITLE)

        clickInDialog(SHARED_PHOTO_START_LABEL)

        waitForTheScanAtTheCheckStep()
        waitForNoText(SHARED_PHOTO_DIALOG_TITLE)
        assertEquals(listOf(photo.handle), reader.handles)
        assertNoText(TABLE_UPDATE_BANNER_TEXT)
        assertNoText("Step 2 of 2 • $UPDATE_CHECK_TITLE")
        assertEquals(0, runBlocking { storage.shotHistory.count() }, "the shot of the cancelled update is not recorded")
    }

    @Test
    fun ifThePhotoCannotBeReadStartLeavesTheUpdateGoing() {
        val reader = unreadable()
        val inbox = IncomingPhotoInbox(reader)
        start(SharedPhotoStore(prefs(mode = NextButtonMode.RECORD)), inbox)
        startATableUpdate()
        share(inbox, photo)
        waitForText(SHARED_PHOTO_DIALOG_TITLE)

        clickInDialog(SHARED_PHOTO_START_LABEL)

        waitForText(GALLERY_PHOTO_UNREADABLE_MESSAGE)
        composeRule.onNodeWithText(TABLE_UPDATE_BANNER_TEXT).assertExists()
        assertNoText("Scan Table Photo")
    }
}

/** Setup preferences held in memory, with the terms accepted unless [termsAccepted] says otherwise. */
private class SharedPhotoStore(
    private var current: SavedSetupPreferences,
    private var termsAccepted: Boolean = true,
) : SetupPreferencesStore {
    override fun load(): SavedSetupPreferences = current

    override fun save(preferences: SavedSetupPreferences) {
        current = preferences
    }

    override fun loadAcceptedTermsVersion(): String? = LegalConfig.TERMS_VERSION.takeIf { termsAccepted }

    override fun saveAcceptedTermsVersion(version: String) {
        termsAccepted = true
    }
}

private const val DRAIN_ROUNDS = 60
private const val DRAIN_PAUSE_MS = 25L
