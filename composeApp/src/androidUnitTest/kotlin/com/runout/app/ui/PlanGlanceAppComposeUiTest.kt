package com.runout.app.ui

import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import com.runout.app.AppContent
import com.runout.app.legal.LegalConfig
import com.runout.app.storage.DefaultPlanLength
import com.runout.app.storage.NextButtonMode
import com.runout.app.storage.RunoutStorage
import com.runout.app.storage.SavedSetupPreferences
import com.runout.app.storage.SetupPreferencesStore
import com.runout.app.storage.TableSizePreset
import com.runout.engine.model.GameType
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The plan-at-a-glance card, the breakdown and the unlock sheet on the Plan screen, and the chips and hint the page lost. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xxhdpi")
class PlanGlanceAppComposeUiTest {

    @get:Rule(order = 0)
    val settleBackgroundWork = SettleBackgroundWorkRule()

    @get:Rule(order = 1)
    val composeRule = createComposeRule()

    private class Store(initial: SavedSetupPreferences) : SetupPreferencesStore {
        val saved = mutableListOf(initial)
        override fun load(): SavedSetupPreferences = saved.last()
        override fun save(preferences: SavedSetupPreferences) {
            saved += preferences
        }
        override fun loadAcceptedTermsVersion(): String = LegalConfig.TERMS_VERSION
        override fun saveAcceptedTermsVersion(version: String) = Unit
    }

    private fun prefs(hintSeen: Boolean = false) = SavedSetupPreferences(
        hasCompletedSetup = true,
        gameType = GameType.NINE_BALL,
        tableSizePreset = TableSizePreset.NINE_FOOT,
        defaultPlanLength = DefaultPlanLength.TWO,
        nextButtonMode = NextButtonMode.PREVIEW,
        tableHintSeen = hintSeen,
    )

    private fun launch(store: Store) {
        composeRule.setContent { AppContent(setupStore = store, runoutStorage = RunoutStorage.inMemory()) }
        composeRule.waitForIdle()
        composeRule.onAllNodesWithText("Plan").onFirst().performClick()
        composeRule.waitUntil(timeoutMillis = 120_000L) {
            composeRule.onAllNodes(hasContentDescription("Next shot") and isEnabled()).fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.waitForIdle()
    }

    private fun waitForText(text: String) {
        composeRule.waitUntil(timeoutMillis = 120_000L) {
            composeRule.onAllNodes(hasText(text, substring = true)).fetchSemanticsNodes().isNotEmpty()
        }
    }

    private fun has(text: String): Boolean = composeRule.onAllNodesWithText(text, substring = true).fetchSemanticsNodes().isNotEmpty()

    @Test
    fun theCardSitsAboveTheTableTheFullscreenChipIsGoneAndTheCardOpensTheBreakdown() {
        launch(Store(prefs()))

        composeRule.onNodeWithTag(PLAN_GLANCE_CARD_TAG).assertIsDisplayed()
        val cardBottom = composeRule.onNodeWithTag(PLAN_GLANCE_CARD_TAG).fetchSemanticsNode().boundsInRoot.bottom
        val tableTop = composeRule.onNodeWithTag(POOL_TABLE_CANVAS_TAG).fetchSemanticsNode().boundsInRoot.top
        assertTrue(cardBottom <= tableTop, "card $cardBottom above the table $tableTop")
        assertTrue(
            composeRule.onAllNodes(hasText("Fullscreen") and hasClickAction()).fetchSemanticsNodes().isEmpty(),
            "the Fullscreen chip is gone: the top bar and the zoom pill open it",
        )

        composeRule.onNodeWithTag(PLAN_GLANCE_CARD_TAG).performClick()
        waitForText("Plan breakdown")
        assertTrue(has(PlanBreakdownWording.FIRST_LINE))
        composeRule.onNodeWithText("Done").performSemanticsAction(SemanticsActions.OnClick)
        composeRule.waitForIdle()
        composeRule.waitUntil(timeoutMillis = 30_000L) { !has("Plan breakdown") }
    }

    @Test
    fun theUnlockLineOpensTheUnlockSheetAndTurnOnPlayedSwitchesTheNextButton() {
        val store = Store(prefs())
        launch(store)

        composeRule.onNodeWithTag(PLAN_GLANCE_UNLOCK_TAG, useUnmergedTree = true).performClick()
        waitForText("Unlock your stats")
        assertTrue(has("0 of 20 shots"))
        composeRule.onNodeWithText(UnlockStatsWording.TURN_ON_PLAYED).performSemanticsAction(SemanticsActions.OnClick)
        composeRule.waitForIdle()

        assertEquals(NextButtonMode.RECORD, store.saved.last().nextButtonMode)
        waitForText("Played ›")
    }

    @Test
    fun theStepBarTakesTwoRowsOnACompactScreenAndTheRunoutLeftTheBar() {
        launch(Store(prefs()))

        val prev = composeRule.onNodeWithContentDescription("Previous shot").fetchSemanticsNode().boundsInRoot
        val title = composeRule.onNode(hasText("Shot 1 · #", substring = true)).fetchSemanticsNode().boundsInRoot
        // The step bar's own figures line (the card's merged node lists the same words).
        val figures = composeRule.onAllNodes(hasText("Make ", substring = true) and hasText("Position", substring = true))
            .fetchSemanticsNodes()
            .first { it.config.getOrNull(SemanticsProperties.TestTag) != PLAN_GLANCE_CARD_TAG }
            .boundsInRoot
        assertTrue(figures.top >= title.bottom - 1f, "the figures have a row of their own: $figures under $title")
        assertTrue(figures.left < prev.right, "at full width, from under the Previous button: $figures vs $prev")
        assertTrue(!has("Run-out chance:"), "the run-out line is in the card, not under the bar")
    }

    @Test
    fun theHintLineShowsWhileTheTableHasNotBeenUsed() {
        launch(Store(prefs(hintSeen = false)))
        assertTrue(has("Drag balls"))
    }

    @Test
    fun withTheHintSeenTheLineIsGone() {
        launch(Store(prefs(hintSeen = true)))
        assertTrue(!has("Drag balls"))
    }
}
