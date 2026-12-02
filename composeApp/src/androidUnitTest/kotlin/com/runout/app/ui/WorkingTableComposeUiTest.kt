package com.runout.app.ui

import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.isEnabled
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.lifecycle.Lifecycle
import com.runout.app.AppContent
import com.runout.app.calibration.SampleCalibrationSessions
import com.runout.app.legal.LegalConfig
import com.runout.app.storage.ActivityEntry
import com.runout.app.storage.ActivityKind
import com.runout.app.storage.DefaultPlanLength
import com.runout.app.storage.NextButtonMode
import com.runout.app.storage.RatingSnapshot
import com.runout.app.storage.RunoutStorage
import com.runout.app.storage.SavedSetupPreferences
import com.runout.app.storage.SavedWorkingTable
import com.runout.app.storage.SetupPreferencesStore
import com.runout.app.storage.TableSizePreset
import com.runout.app.storage.WorkingTablePayloads
import com.runout.app.storage.XpLedgerEntry
import com.runout.engine.math.Vec2
import com.runout.engine.model.Ball
import com.runout.engine.model.EightBallGroup
import com.runout.engine.model.GameRulesState
import com.runout.engine.model.GameType
import com.runout.engine.model.TableLayout
import com.runout.engine.model.TableSpec
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlinx.coroutines.runBlocking
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * The table in use is kept on the device: it comes back on a fresh start with the Continue card, the table and plan
 * length it had and the saved table it was set from; an unreadable stored value is ignored; Home's Reset clears it and
 * deleting the shot history does not.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xxhdpi")
class WorkingTableComposeUiTest {

    @get:Rule(order = 0)
    val settleBackgroundWork = SettleBackgroundWorkRule()

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val prefs = SavedSetupPreferences(
        hasCompletedSetup = true,
        gameType = GameType.NINE_BALL,
        tableSizePreset = TableSizePreset.NINE_FOOT,
        defaultPlanLength = DefaultPlanLength.THREE,
        nextButtonMode = NextButtonMode.RECORD,
    )

    private val sampleProfile = SampleCalibrationSessions.defaultSavedProfiles().first()

    /** An 8-ball table on an 8 ft table, solids chosen, with one stripe and the 8 still up and a two-ball plan. */
    private fun eightBallTable(activeProfileId: String? = sampleProfile.id): SavedWorkingTable {
        val table = TableSpec.eightFootPool()
        return SavedWorkingTable(
            layout = TableLayout(
                table,
                listOf(
                    Ball(0, Vec2(0.55, 0.56)),
                    Ball(3, Vec2(1.45, 0.30)),
                    Ball(5, Vec2(1.60, 0.80)),
                    Ball(8, Vec2(1.80, 0.56)),
                    Ball(12, Vec2(1.30, 0.62)),
                ),
            ),
            rules = GameRulesState(GameType.EIGHT_BALL, EightBallGroup.SOLIDS),
            activeProfileId = activeProfileId,
            planLength = PlanningHorizonOption.TWO_BALL,
        )
    }

    private fun start(store: WorkingTableStore, storage: RunoutStorage = RunoutStorage.inMemory()) {
        composeRule.setContent { AppContent(setupStore = store, runoutStorage = storage) }
        composeRule.waitForIdle()
    }

    private fun waitForText(text: String, substring: Boolean = false) {
        composeRule.waitUntil(timeoutMillis = 60_000L) {
            composeRule.onAllNodes(hasText(text, substring = substring)).fetchSemanticsNodes().isNotEmpty()
        }
    }

    private fun waitForStoredTable(description: String, matches: (SavedWorkingTable?) -> Boolean, store: WorkingTableStore) {
        composeRule.waitUntil(timeoutMillis = 60_000L) { matches(store.storedTable()) }
        assertEquals(true, matches(store.storedTable()), description)
    }

    private fun openDefaultsFromTheMenu() {
        composeRule.onNodeWithContentDescription("Open menu").performSemanticsAction(SemanticsActions.OnClick)
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Defaults").performSemanticsAction(SemanticsActions.OnClick)
        composeRule.waitForIdle()
    }

    @Test
    fun aStoredTableComesBackOnAFreshStartWithTheContinueCard() {
        val store = WorkingTableStore(prefs, eightBallTable())

        start(store)

        waitForText("Pick Up Where You Left Off")
        waitForText("8-Ball • Solids", substring = true)
        waitForText("8 ft Pool • 4 object balls on table")
    }

    @Test
    fun continuingShowsTheStoredTableAndItsPlanLength() {
        val store = WorkingTableStore(prefs, eightBallTable())
        start(store)

        composeRule.onNode(hasText("Continue") and hasClickAction()).performClick()

        // The Plan screen names the stored game, group and table, not the starting 9-ball table.
        waitForText("8-Ball • ${EightBallGroup.SOLIDS.displayName} • 8 ft Pool ▾")
        composeRule.waitUntil(timeoutMillis = 60_000L) {
            composeRule.onAllNodes(hasText("Played ›") and isEnabled()).fetchSemanticsNodes().isNotEmpty()
        }
        // The two-ball length is the one stored, not the default three.
        composeRule.onNodeWithText("Shot Options").performSemanticsAction(SemanticsActions.OnClick)
        composeRule.waitForIdle()
        composeRule.onNodeWithText("2-Ball").assertIsSelected()
        composeRule.onNodeWithText("3-Ball").assertIsNotSelected()
    }

    @Test
    fun theSavedTableTheTableWasSetFromStaysActiveWhileItStillExists() {
        val store = WorkingTableStore(prefs, eightBallTable())
        start(store)
        waitForText("Pick Up Where You Left Off")

        // Give the check of the saved table time to run, then see that it did not touch the stored table.
        composeRule.waitForIdle()
        repeat(5) { composeRule.mainClock.advanceTimeBy(1_000L) }
        composeRule.waitForIdle()

        assertEquals(sampleProfile.id, store.storedTable()?.activeProfileId)
    }

    @Test
    fun aSavedTableThatNoLongerExistsIsDroppedFromTheRestoredTable() {
        val store = WorkingTableStore(prefs, eightBallTable(activeProfileId = "deleted-table"))
        start(store)

        waitForStoredTable("the missing saved table is dropped", { it != null && it.activeProfileId == null }, store)

        assertEquals(eightBallTable(activeProfileId = null), store.storedTable())
    }

    @Test
    fun anUnreadableStoredValueIsIgnoredAndRemoved() {
        val store = WorkingTableStore(prefs, null)
        store.json = "{\"v\":1,\"table\":"

        start(store)

        composeRule.waitForIdle()
        assertEquals(0, composeRule.onAllNodesWithText("Pick Up Where You Left Off").fetchSemanticsNodes().size)
        assertNull(store.json)
    }

    @Test
    fun aValueOfAnotherVersionIsIgnored() {
        val store = WorkingTableStore(prefs, null)
        store.json = WorkingTablePayloads.encode(eightBallTable()).replace("\"v\":1", "\"v\":9")

        start(store)

        composeRule.waitForIdle()
        assertEquals(0, composeRule.onAllNodesWithText("Pick Up Where You Left Off").fetchSemanticsNodes().size)
        assertNull(store.json)
    }

    @Test
    fun changingTheTableOnThePlanScreenStoresIt() {
        val tenBall = SampleLayouts.all.first { it.rulesState.gameType == GameType.TEN_BALL }
        val store = WorkingTableStore(prefs, null)
        start(store)
        assertNull(store.json, "nothing is stored before the table is touched")

        composeRule.onNode(hasText("New Table") and hasClickAction()).performClick()
        composeRule.waitForIdle()
        composeRule.onNode(hasText(tenBall.title) and hasClickAction()).performSemanticsAction(SemanticsActions.OnClick)
        composeRule.waitForIdle()

        waitForStoredTable("the loaded layout is stored", { it?.rules?.gameType == GameType.TEN_BALL }, store)
        val stored = assertNotNull(store.storedTable())
        assertEquals(tenBall.layout.balls.map { it.number }.sorted(), stored.layout.balls.map { it.number }.sorted())
        assertNull(stored.planLength, "the default plan length is not stored as a choice")
    }

    @Test
    fun goingToTheBackgroundStoresTheTableWithoutWaitingForTheDelay() {
        val tenBall = SampleLayouts.all.first { it.rulesState.gameType == GameType.TEN_BALL }
        val store = WorkingTableStore(prefs, null)
        start(store)
        composeRule.onNode(hasText("New Table") and hasClickAction()).performClick()
        composeRule.waitForIdle()

        // From here time stands still, so the delay before the write can only be cut short by the stop.
        composeRule.mainClock.autoAdvance = false
        composeRule.onNode(hasText(tenBall.title) and hasClickAction()).performSemanticsAction(SemanticsActions.OnClick)
        composeRule.mainClock.advanceTimeByFrame()
        composeRule.mainClock.advanceTimeByFrame()
        assertNull(store.json, "the delay has not passed")

        composeRule.activityRule.scenario.moveToState(Lifecycle.State.CREATED)

        assertEquals(GameType.TEN_BALL, assertNotNull(store.storedTable()).rules.gameType)
        composeRule.mainClock.autoAdvance = true
    }

    @Test
    fun resetOnHomeClearsTheStoredTable() {
        val store = WorkingTableStore(prefs, eightBallTable())
        start(store)
        waitForText("Pick Up Where You Left Off")

        composeRule.onNode(hasText("Reset") and hasClickAction()).performClick()
        composeRule.waitForIdle()
        composeRule.onNode(hasText("Reset") and hasAnyAncestor(isDialog())).performClick()

        waitForText("Table layout reset")
        composeRule.waitUntil(timeoutMillis = 60_000L) { store.json == null }
        assertEquals(0, composeRule.onAllNodesWithText("Pick Up Where You Left Off").fetchSemanticsNodes().size)
    }

    @Test
    fun undoingTheResetStoresTheTableAgain() {
        val store = WorkingTableStore(prefs, eightBallTable())
        start(store)
        waitForText("Pick Up Where You Left Off")
        composeRule.onNode(hasText("Reset") and hasClickAction()).performClick()
        composeRule.waitForIdle()
        composeRule.onNode(hasText("Reset") and hasAnyAncestor(isDialog())).performClick()
        waitForText("Table layout reset")
        composeRule.waitUntil(timeoutMillis = 60_000L) { store.json == null }

        composeRule.onNode(hasText("Undo") and hasClickAction()).performClick()

        waitForStoredTable("the table is stored again", { it == eightBallTable() }, store)
        waitForText("Pick Up Where You Left Off")
    }

    @Test
    fun deletingTheShotHistoryLeavesTheStoredTable() {
        val store = WorkingTableStore(prefs, eightBallTable())
        start(store)
        waitForText("Pick Up Where You Left Off")

        openDefaultsFromTheMenu()
        composeRule.onNodeWithText("Delete my shot history …").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNode(hasText("Delete") and hasAnyAncestor(isDialog())).performClick()
        waitForText("Shot history deleted")
        repeat(5) { composeRule.mainClock.advanceTimeBy(1_000L) }
        composeRule.waitForIdle()

        assertEquals(eightBallTable(), store.storedTable())
    }

    @Test
    fun deletingTheShotHistoryKeepsTheXpAndRemovesTheActivityLogAndTheRatingHistory() {
        val store = WorkingTableStore(prefs, eightBallTable())
        val storage = RunoutStorage.inMemory()
        runBlocking {
            storage.xpLedger.add(listOf(XpLedgerEntry(20_789, "RECORD_SHOT", 300)))
            storage.activityLog.add(ActivityEntry(ActivityKind.PHOTO_SCAN, 1L))
            storage.ratingHistory.record(RatingSnapshot(1L, 500.0, 90, 20, 1))
            storage.ratingState.addSkippedShot()
        }
        start(store, storage)
        waitForText("Pick Up Where You Left Off")

        openDefaultsFromTheMenu()
        composeRule.onNodeWithText("Delete my shot history …").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNode(hasText("Delete") and hasAnyAncestor(isDialog())).performClick()
        waitForText("Shot history deleted")

        // The XP stays: the row that was there, and whatever the activity log earned before it was deleted.
        assertEquals(300, runBlocking { storage.xpLedger.all() }.single { it.day == 20_789L }.xp)
        assertTrue(runBlocking { storage.xpLedger.total() } >= 300)
        assertEquals(emptyList<ActivityEntry>(), runBlocking { storage.activityLog.all() })
        assertEquals(emptyList<RatingSnapshot>(), runBlocking { storage.ratingHistory.all() })
        assertEquals(0, runBlocking { storage.ratingState.skippedShots() })
    }
}

/** Setup preferences and the stored working table held in memory, with the terms already accepted. */
private class WorkingTableStore(private var current: SavedSetupPreferences, initial: SavedWorkingTable?) :
    SetupPreferencesStore {
    /** The stored working table as the JSON the app wrote, or `null` when none is stored. */
    var json: String? = initial?.let(WorkingTablePayloads::encode)

    fun storedTable(): SavedWorkingTable? = json?.let(WorkingTablePayloads::decodeOrNull)

    override fun load(): SavedSetupPreferences = current

    override fun save(preferences: SavedSetupPreferences) {
        current = preferences
    }

    override fun loadAcceptedTermsVersion(): String = LegalConfig.TERMS_VERSION

    override fun saveAcceptedTermsVersion(version: String) = Unit

    override fun loadWorkingTableJson(): String? = json

    override fun saveWorkingTableJson(json: String?) {
        this.json = json
    }
}
