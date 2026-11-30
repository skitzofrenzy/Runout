package com.runout.app.ui

import android.os.Looper
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.platform.AndroidUiDispatcher
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import com.runout.app.AppContent
import com.runout.app.legal.LegalConfig
import com.runout.app.profile.SyntheticShotRecords
import com.runout.app.storage.DefaultPlanLength
import com.runout.app.storage.InMemoryShotHistoryRepository
import com.runout.app.storage.NextButtonMode
import com.runout.app.storage.RunoutStorage
import com.runout.app.storage.SavedSetupPreferences
import com.runout.app.storage.SetupPreferencesStore
import com.runout.app.storage.TableSizePreset
import com.runout.app.storage.db.dto.ShotAttemptPayloads
import com.runout.engine.model.GameType
import com.runout.engine.profile.ShotAttemptRecord
import kotlin.test.assertEquals
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import org.junit.After
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * "Use my stats in plans" in Simple mode: opening Defaults asks for the fit, so the switch can be turned on without the
 * Pro My Stats screen having been opened first.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xxhdpi")
class DefaultsUseMyStatsComposeUiTest {

    @get:Rule
    val composeRule = createComposeRule()

    /**
     * The app starts background work (the plan, the stats) that can finish just after a test. Its result is handed to the
     * main thread through Compose's shared UI dispatcher; if that hand-over is still queued when the test runner clears
     * the main looper between tests, the dispatcher keeps waiting for it and every later test that changes state from
     * outside a composition never becomes idle. Keep the main looper turning for a moment so late results land here.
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

    private fun recordsOf(count: Int): List<ShotAttemptRecord> =
        (0 until count).map { SyntheticShotRecords.record(it, made = it % 3 != 0, tableId = null) }

    private fun launchApp(records: List<ShotAttemptRecord>) {
        val storage = RunoutStorage.inMemory()
            .copy(shotHistory = InMemoryShotHistoryRepository(records.map(ShotAttemptPayloads::toStored)))
        val store = DefaultsSetupStore(
            SavedSetupPreferences(
                hasCompletedSetup = true,
                gameType = GameType.NINE_BALL,
                tableSizePreset = TableSizePreset.NINE_FOOT,
                defaultPlanLength = DefaultPlanLength.TWO,
                nextButtonMode = NextButtonMode.PREVIEW,
            ),
        )
        composeRule.setContent {
            MaterialTheme(colorScheme = RunoutDarkColorScheme) {
                AppContent(setupStore = store, runoutStorage = storage)
            }
        }
        composeRule.waitForIdle()
    }

    private fun openDefaultsFromTheMenu() {
        composeRule.onNodeWithContentDescription("Open menu").performSemanticsAction(SemanticsActions.OnClick)
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Defaults").performSemanticsAction(SemanticsActions.OnClick)
        composeRule.waitForIdle()
    }

    private fun waitForText(text: String) {
        composeRule.waitUntil(timeoutMillis = 120_000L) {
            composeRule.onAllNodes(hasText(text, substring = true)).fetchSemanticsNodes().isNotEmpty()
        }
    }

    @Test
    fun withTwentyRecordedShotsOpeningDefaultsWorksOutTheFitAndEnablesTheRowInSimpleMode() {
        launchApp(recordsOf(AIM_FIT_SHOTS))
        openDefaultsFromTheMenu()

        waitForText("worked out from $AIM_FIT_SHOTS recorded shots")
        composeRule.onNodeWithText("Use my stats in plans").performScrollTo().assertIsEnabled().assertIsOff()
        assertEquals(0, composeRule.onAllNodesWithText(WORKING_OUT_ACCURACY_TEXT).fetchSemanticsNodes().size)
        assertEquals(0, composeRule.onAllNodesWithText("Record 20 shots to use this").fetchSemanticsNodes().size)
    }

    @Test
    fun withFewerThanTwentyShotsTheRowStaysDisabledWithTheExistingText() {
        launchApp(recordsOf(AIM_FIT_SHOTS - 1))
        openDefaultsFromTheMenu()

        waitForText("Record 20 shots to use this")
        composeRule.onNodeWithText("Use my stats in plans").performScrollTo().assertIsNotEnabled().assertIsOff()
        assertEquals(0, composeRule.onAllNodesWithText(WORKING_OUT_ACCURACY_TEXT).fetchSemanticsNodes().size)
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Use my stats in plans").assertIsNotEnabled()
    }

    @Test
    fun whileTheFitIsOnItsWayTheRowSaysSoAndStaysDisabled() {
        // The screen alone, with the fit still pending: the row has no way to turn on yet.
        composeRule.setContent {
            MaterialTheme(colorScheme = RunoutDarkColorScheme) {
                DefaultsScreen(
                    planLength = DefaultPlanLength.THREE,
                    onPlanLengthChange = {},
                    myStatsShots = null,
                    myStatsWorking = true,
                )
            }
        }

        composeRule.onNodeWithText("Use my stats in plans").performScrollTo().assertIsNotEnabled().assertIsOff()
        composeRule.onNodeWithText("Working out your accuracy…").performScrollTo()
        assertEquals(0, composeRule.onAllNodesWithText("Record 20 shots to use this").fetchSemanticsNodes().size)
    }
}

/** Setup preferences held in memory; the terms are already accepted. */
private class DefaultsSetupStore(private var current: SavedSetupPreferences) : SetupPreferencesStore {
    override fun load(): SavedSetupPreferences = current

    override fun save(preferences: SavedSetupPreferences) {
        current = preferences
    }

    override fun loadAcceptedTermsVersion(): String = LegalConfig.TERMS_VERSION

    override fun saveAcceptedTermsVersion(version: String) = Unit
}

private const val AIM_FIT_SHOTS = 20
private const val DRAIN_ROUNDS = 60
private const val DRAIN_PAUSE_MS = 25L
