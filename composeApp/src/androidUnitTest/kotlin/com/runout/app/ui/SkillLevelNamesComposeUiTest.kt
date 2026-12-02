package com.runout.app.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import com.runout.app.AppContent
import com.runout.app.legal.LegalConfig
import com.runout.app.storage.RunoutStorage
import com.runout.app.storage.SavedSetupPreferences
import com.runout.app.storage.SetupPreferencesStore
import com.runout.engine.model.ExperienceLevel
import com.runout.engine.model.GameType
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The skill level reads the same on Home's badge, in the side menu and in Player Profile. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w360dp-h780dp-xxhdpi")
class SkillLevelNamesComposeUiTest {

    @get:Rule(order = 0)
    val settleBackgroundWork = SettleBackgroundWorkRule()

    @get:Rule(order = 1)
    val composeRule = createComposeRule()

    private fun launchApp(level: ExperienceLevel) {
        val store = LevelSetupStore(
            SavedSetupPreferences(hasCompletedSetup = true, gameType = GameType.NINE_BALL, experienceLevel = level),
        )
        composeRule.setContent {
            MaterialTheme(colorScheme = RunoutDarkColorScheme) {
                AppContent(setupStore = store, runoutStorage = RunoutStorage.inMemory())
            }
        }
        composeRule.waitForIdle()
    }

    private fun openMenu() {
        composeRule.onNodeWithContentDescription("Open menu").performSemanticsAction(SemanticsActions.OnClick)
        composeRule.waitForIdle()
    }

    @Test
    fun homesBadgeNamesTheLevelLikeThePlanCard() {
        launchApp(ExperienceLevel.ADVANCED)
        composeRule.onNodeWithText("Advanced / Competitive").assertExists()
    }

    @Test
    fun theSideMenuNamesTheLevelAndTheTable() {
        launchApp(ExperienceLevel.INTERMEDIATE)
        openMenu()
        composeRule.onNodeWithText("Casual / League •", substring = true).assertExists()
        composeRule.onAllNodesWithText("Intermediate", substring = true).assertCountEquals(0)
    }

    @Test
    fun playerProfileOffersTheThreeLevelsByTheSameNames() {
        launchApp(ExperienceLevel.BEGINNER)
        openMenu()
        composeRule.onNodeWithText("Player Profile & Ball Set").performSemanticsAction(SemanticsActions.OnClick)
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Skill Level").performScrollTo().assertExists()
        listOf("New to Pool", "Casual / League", "Advanced / Competitive").forEach { name ->
            composeRule.onNodeWithText(name).performScrollTo().assertExists()
        }
        composeRule.onAllNodesWithText("Beginner").assertCountEquals(0)
        composeRule.onAllNodesWithText("Intermediate").assertCountEquals(0)
    }
}

private class LevelSetupStore(private var current: SavedSetupPreferences) : SetupPreferencesStore {
    override fun load(): SavedSetupPreferences = current

    override fun save(preferences: SavedSetupPreferences) {
        current = preferences
    }

    override fun loadAcceptedTermsVersion(): String = LegalConfig.TERMS_VERSION

    override fun saveAcceptedTermsVersion(version: String) = Unit
}
