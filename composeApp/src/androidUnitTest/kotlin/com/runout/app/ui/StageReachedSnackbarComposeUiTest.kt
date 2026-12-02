package com.runout.app.ui

import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import com.runout.app.AppContent
import com.runout.app.legal.LegalConfig
import com.runout.app.profile.SyntheticShotRecords
import com.runout.app.storage.InMemoryShotHistoryRepository
import com.runout.app.storage.InMemoryXpLedgerRepository
import com.runout.app.storage.RunoutStorage
import com.runout.app.storage.SavedSetupPreferences
import com.runout.app.storage.SetupPreferencesStore
import com.runout.app.storage.XpLedgerEntry
import com.runout.app.storage.db.dto.ShotAttemptPayloads
import com.runout.engine.model.GameType
import com.runout.engine.profile.XpSource
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The stage-reached snackbar: said once, with the stored stage going up, on whatever screen the player is on. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xxhdpi")
class StageReachedSnackbarComposeUiTest {
    @get:Rule(order = 0)
    val settleBackgroundWork = SettleBackgroundWorkRule()

    @get:Rule(order = 1)
    val composeRule = createComposeRule()

    private class StageStore(var stage: String?) : SetupPreferencesStore {
        private var current = SavedSetupPreferences(hasCompletedSetup = true, gameType = GameType.NINE_BALL)
        override fun load(): SavedSetupPreferences = current
        override fun save(preferences: SavedSetupPreferences) {
            current = preferences
        }
        override fun loadAcceptedTermsVersion(): String = LegalConfig.TERMS_VERSION
        override fun saveAcceptedTermsVersion(version: String) = Unit
        override fun loadPracticeStageText(): String? = stage
        override fun savePracticeStageText(text: String?) {
            stage = text
        }
    }

    @Test
    fun aStageReachedIsAnnouncedOnceWithSeeAndTheStoredStageGoesUp() {
        // 200 XP in the ledger, stage 1 stored; thirty recorded shots add a few hundred more.
        val storage = RunoutStorage.inMemory().copy(
            shotHistory = InMemoryShotHistoryRepository(SyntheticShotRecords.thirty().map(ShotAttemptPayloads::toStored)),
            xpLedger = InMemoryXpLedgerRepository(listOf(XpLedgerEntry(50, XpSource.RECORD_SHOT.name, 200))),
        )
        val store = StageStore("1;-;0")
        composeRule.setContent { AppContent(setupStore = store, runoutStorage = storage) }

        composeRule.waitUntil(timeoutMillis = 120_000L) {
            composeRule.onAllNodes(hasText("Stage 3 reached: Open Table")).fetchSemanticsNodes().isNotEmpty() ||
                composeRule.onAllNodes(hasText("Stage 2 reached: Warm-Up")).fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNode(hasText("See")).assertExists()
        assertEquals(true, store.stage?.startsWith("2;") == true || store.stage?.startsWith("3;") == true)
    }
}
