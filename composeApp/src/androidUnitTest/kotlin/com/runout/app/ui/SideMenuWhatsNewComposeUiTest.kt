package com.runout.app.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.text.style.TextDecoration
import com.runout.app.AppContent
import com.runout.app.WHATS_NEW_LINK
import com.runout.app.legal.LegalConfig
import com.runout.app.storage.RunoutStorage
import com.runout.app.storage.SavedSetupPreferences
import com.runout.app.storage.SetupPreferencesStore
import com.runout.app.version.AppVersion
import com.runout.engine.model.GameType
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The side menu reaches What's New through its version line, with the link words underlined, and has no other item for it. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xxhdpi")
class SideMenuWhatsNewComposeUiTest {

    @get:Rule(order = 0)
    val settleBackgroundWork = SettleBackgroundWorkRule()

    @get:Rule(order = 1)
    val composeRule = createComposeRule()

    private fun launchAppAndOpenMenu() {
        val store = MenuSetupStore(SavedSetupPreferences(hasCompletedSetup = true, gameType = GameType.NINE_BALL))
        composeRule.setContent {
            MaterialTheme(colorScheme = RunoutDarkColorScheme) {
                AppContent(setupStore = store, runoutStorage = RunoutStorage.inMemory())
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithContentDescription("Open menu").performSemanticsAction(SemanticsActions.OnClick)
        composeRule.waitForIdle()
    }

    private val versionLine get() = "Runout ${AppVersion.fullLabel} • $WHATS_NEW_LINK"

    @Test
    fun theMenuHasNoSeparateWhatsNewItem() {
        launchAppAndOpenMenu()
        composeRule.onAllNodesWithText(WHATS_NEW_LINK).assertCountEquals(0)
        composeRule.onAllNodesWithText("View changelog", substring = true).assertCountEquals(0)
    }

    @Test
    fun theVersionLineUnderlinesWhatsNewAndOpensIt() {
        launchAppAndOpenMenu()
        val node = composeRule.onNodeWithText(versionLine).fetchSemanticsNode()
        val text = node.config.getOrNull(SemanticsProperties.Text)?.firstOrNull()
        val linkStart = versionLine.indexOf(WHATS_NEW_LINK)
        val underlined = text?.spanStyles?.filter { it.item.textDecoration == TextDecoration.Underline }.orEmpty()
        assertEquals(1, underlined.size, "one underlined span")
        assertEquals(linkStart, underlined.single().start)
        assertEquals(versionLine.length, underlined.single().end)

        composeRule.onNodeWithText(versionLine).performSemanticsAction(SemanticsActions.OnClick)
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Runout v${AppVersion.versionName}").assertExists()
        assertTrue(composeRule.onAllNodesWithText(WHATS_NEW_LINK).fetchSemanticsNodes().isNotEmpty(), "the screen's title")
    }
}

private class MenuSetupStore(private var current: SavedSetupPreferences) : SetupPreferencesStore {
    override fun load(): SavedSetupPreferences = current

    override fun save(preferences: SavedSetupPreferences) {
        current = preferences
    }

    override fun loadAcceptedTermsVersion(): String = LegalConfig.TERMS_VERSION

    override fun saveAcceptedTermsVersion(version: String) = Unit
}
