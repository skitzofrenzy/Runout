package com.runout.app.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import com.runout.app.storage.LocalRunoutStorage
import com.runout.app.storage.RunoutStorage
import com.runout.app.tools.PoolRaceScoreState
import com.runout.app.tools.TutorialsAndDrillsCatalog
import com.runout.engine.model.BallSetProfile
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * The places that feed the practice stages and the rating: the drill log's date and counter, the scorekeeper's rack
 * buttons and a lesson played to its last stage.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xxhdpi")
class ProgressWiringComposeUiTest {

    @get:Rule(order = 0)
    val settleBackgroundWork = SettleBackgroundWorkRule()

    @get:Rule(order = 1)
    val composeRule = createComposeRule()

    private fun waitForText(text: String, substring: Boolean = false) {
        composeRule.waitUntil(timeoutMillis = 60_000L) {
            composeRule.onAllNodes(hasText(text, substring = substring)).fetchSemanticsNodes().isNotEmpty()
        }
    }

    @Test
    fun savingADrillSetWithoutTouchingTheCounterRecordsNoMakesAndARealDate() {
        val storage = RunoutStorage.inMemory()
        composeRule.setContent {
            MaterialTheme(colorScheme = RunoutDarkColorScheme) {
                CompositionLocalProvider(LocalRunoutStorage provides storage) {
                    LearnHubScreen(
                        ballSet = BallSetProfile.standardPool(),
                        selectedSubTab = LearnSubTab.DRILLS,
                        onSelectSubTab = {},
                        onOpenWalkthrough = {},
                        onOpenTutorial = {},
                        onLoadDrillIntoPlanner = { _, _ -> },
                    )
                }
            }
        }
        waitForText("Practice Log", substring = true)
        composeRule.onNode(hasText("Practice Log", substring = true)).performScrollTo().performClick()
        waitForText("- Made (0)")

        composeRule.onNodeWithText("Save Drill Result").performScrollTo().performClick()
        composeRule.waitUntil(timeoutMillis = 60_000L) { runBlocking { storage.practiceLog.observeAll().first().isNotEmpty() } }

        val saved = runBlocking { storage.practiceLog.observeAll().first() }.single()
        assertEquals(0, saved.successes)
        assertTrue(saved.dateIso, Regex("""\d{4}-\d{2}-\d{2}""").matches(saved.dateIso))
        assertFalse(saved.dateIso.equals("Today", ignoreCase = true))

        // After a save the counter is back at 0 for the next set; tapping it counts from there.
        waitForText("- Made (0)")
        composeRule.onNodeWithText("+ Made").performScrollTo().performClick()
        composeRule.onNodeWithText("+ Made").performClick()
        waitForText("- Made (2)")
    }

    @Test
    fun theRackButtonsReportARackAddedOrTakenBackAndACorrectionBelowZeroTakesNothingBack() {
        var added = 0
        var takenBack = 0
        composeRule.setContent {
            MaterialTheme(colorScheme = RunoutDarkColorScheme) {
                Column {
                    var state by remember { mutableStateOf(PoolRaceScoreState()) }
                    PoolRaceCard(
                        raceState = state,
                        onUpdateRace = { state = it },
                        onRackAdded = { added += 1 },
                        onRackTakenBack = { takenBack += 1 },
                    )
                }
            }
        }

        composeRule.onNodeWithText("-1 P1").performClick()
        composeRule.waitForIdle()
        assertEquals(0, takenBack)

        composeRule.onNodeWithText("+1 Rack P1").performClick()
        composeRule.onNodeWithText("+1 Rack P2").performClick()
        composeRule.waitForIdle()
        assertEquals(2, added)

        composeRule.onNodeWithText("-1 P1").performClick()
        composeRule.waitForIdle()
        assertEquals(1, takenBack)
        assertEquals(2, added)
    }

    @Test
    fun aWalkthroughPlayedToItsLastStageReportsItselfFinishedOnce() {
        val walkthrough = TutorialsAndDrillsCatalog.eightBallWalkthroughs().first { it.visualStages.size > 1 }
        val finished = mutableListOf<String>()
        composeRule.setContent {
            MaterialTheme(colorScheme = RunoutDarkColorScheme) {
                WalkthroughDetailPlayerScreen(
                    walkthrough = walkthrough,
                    ballSet = BallSetProfile.standardPool(),
                    onTryOnTablePlanner = { _, _ -> },
                    onFinished = { finished += it },
                )
            }
        }
        composeRule.waitForIdle()
        assertTrue("the first stage is not the end", finished.isEmpty())

        val last = walkthrough.visualStages.last().stageNumber
        composeRule.onNode(hasText("Stage $last")).performScrollTo().performClick()
        composeRule.waitForIdle()
        assertEquals(listOf(walkthrough.id), finished)

        composeRule.onNode(hasText("Stage ${walkthrough.visualStages.first().stageNumber}")).performClick()
        composeRule.onNode(hasText("Stage $last")).performClick()
        composeRule.waitForIdle()
        assertEquals("reported once for each time the screen is opened", 1, finished.size)
    }
}
