package com.runout.app.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.assertWidthIsAtLeast
import androidx.compose.ui.test.down
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.moveTo
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.up
import androidx.compose.ui.unit.dp
import com.runout.app.AppContent
import com.runout.app.calibration.SampleCalibrationSessions
import com.runout.app.legal.LegalConfig
import com.runout.app.planning.TableFeedbackBase
import com.runout.app.planning.TableFeedbackChoice
import com.runout.app.planning.TableFeedbackEffects
import com.runout.app.storage.DefaultPlanLength
import com.runout.app.storage.HardShotFeel
import com.runout.app.storage.NextButtonMode
import com.runout.app.storage.PocketFeel
import com.runout.app.storage.RailFeel
import com.runout.app.storage.RunoutStorage
import com.runout.app.storage.SavedSetupPreferences
import com.runout.app.storage.SetupPreferencesStore
import com.runout.app.storage.TableSizePreset
import com.runout.app.storage.TableSpeedFeel
import com.runout.engine.calibration.SavedTableProfile
import com.runout.engine.model.ClothParams
import com.runout.engine.model.GameType
import com.runout.engine.model.PocketPreset
import com.runout.engine.model.TableKind
import com.runout.engine.model.TableSpec
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xxhdpi")
class TableFeedbackComposeUiTest {

    @get:Rule(order = 0)
    val settleBackgroundWork = SettleBackgroundWorkRule()

    @get:Rule(order = 1)
    val composeRule = createComposeRule()

    private fun base(measured: Boolean = false, cloth: ClothParams = ClothParams()) = TableFeedbackBase(
        cloth = cloth,
        pocketPreset = PocketPreset.TOURNAMENT,
        kind = TableKind.POOL,
        hardShotLimitMps = null,
        measured = measured,
    )

    private fun prefs(mode: NextButtonMode = NextButtonMode.PREVIEW, display: AppDisplayMode = AppDisplayMode.SIMPLE) =
        SavedSetupPreferences(
            hasCompletedSetup = true,
            gameType = GameType.NINE_BALL,
            tableSizePreset = TableSizePreset.NINE_FOOT,
            defaultPlanLength = DefaultPlanLength.TWO,
            nextButtonMode = mode,
            playedTipSeen = true,
            displayMode = display,
        )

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

    /** Clicks [text] through its click action: injected touches reach the activity window, not a sheet's or menu's own window. */
    private fun clickInWindow(text: String) {
        composeRule.onNodeWithText(text).performSemanticsAction(SemanticsActions.OnClick)
        composeRule.waitForIdle()
    }

    private fun launchApp(store: FeedbackSetupStore, storage: RunoutStorage) {
        composeRule.setContent { AppContent(setupStore = store, runoutStorage = storage) }
        composeRule.waitForIdle()
        composeRule.onAllNodesWithText("Plan").onFirst().performClick()
    }

    private fun openFeedbackFromThePlanMenu() {
        composeRule.onNodeWithContentDescription("More options").performClick()
        waitForText(TABLE_FEEDBACK_TITLE)
        composeRule.waitForIdle()
        clickInWindow(TABLE_FEEDBACK_TITLE)
        // The menu item and the sheet title carry the same words; the sheet is open once its Save button is.
        composeRule.waitUntil(timeoutMillis = 60_000L) {
            composeRule.onAllNodes(hasText("Save")).fetchSemanticsNodes().isNotEmpty()
        }
    }

    @Test
    fun theSheetRowsAreSingleChoiceTheSliderBelongsToSometimesJumpAndSaveWaitsForAName() {
        var saved: Pair<TableFeedbackChoice, String>? = null
        composeRule.setContent {
            MaterialTheme(colorScheme = RunoutDarkColorScheme) {
                Box(modifier = Modifier.width(384.dp).height(800.dp)) {
                    TableFeedbackSheetContent(
                        initial = TableFeedbackEffects.choiceOf(null),
                        tableName = null,
                        base = base(),
                        displayMode = AppDisplayMode.SIMPLE,
                        onSave = { choice, name -> saved = choice to name },
                        modifier = Modifier.fillMaxSize(),
                    )
                }
            }
        }

        composeRule.onNodeWithText(TABLE_FEEDBACK_TITLE).assertIsDisplayed()
        composeRule.onNodeWithText(TABLE_FEEDBACK_NAME_HINT).assertIsDisplayed()
        composeRule.onNodeWithText("Save").performScrollTo().assertIsNotEnabled()
        assertTrue(composeRule.onAllNodesWithText("μr", substring = true).fetchSemanticsNodes().isEmpty())

        // Every answer is a touch target of at least 48 dp at 384 dp wide.
        for (label in listOf("Slow", "Fast", "Generous", "Tight", "Dead", "Lively", "Stay on", "Sometimes jump")) {
            composeRule.onNodeWithText(label).performScrollTo().assertIsDisplayed().assertHeightIsAtLeast(48.dp).assertWidthIsAtLeast(48.dp)
        }
        composeRule.onAllNodesWithText("Normal").assertCountEquals(3)
        composeRule.onAllNodesWithText("Normal").fetchSemanticsNodes().indices.forEach { index ->
            composeRule.onAllNodesWithText("Normal")[index].assertHeightIsAtLeast(48.dp)
        }
        composeRule.onNodeWithText("Save").performScrollTo().assertHeightIsAtLeast(48.dp)

        // One answer at a time per row.
        composeRule.onNodeWithText("Fast").performClick()
        composeRule.onNodeWithText("Fast").assertIsSelected()
        composeRule.onNodeWithText("Slow").assertIsNotSelected()
        composeRule.onNodeWithText("Slow").performClick()
        composeRule.onNodeWithText("Slow").assertIsSelected()
        composeRule.onNodeWithText("Fast").assertIsNotSelected()
        composeRule.onNodeWithText("Tight").performClick()
        composeRule.onNodeWithText("Tight").assertIsSelected()
        composeRule.onNodeWithText("Generous").assertIsNotSelected()
        composeRule.onNodeWithText("Slow").assertIsSelected()

        // The speed slider is there for Sometimes jump only.
        composeRule.onAllNodesWithTag(TABLE_FEEDBACK_SPEED_SLIDER_TAG).assertCountEquals(0)
        composeRule.onNodeWithText("Sometimes jump").performScrollTo().performClick()
        composeRule.onNodeWithText("Sometimes jump").assertIsSelected()
        composeRule.onNodeWithText("From about speed 8").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag(TABLE_FEEDBACK_SPEED_SLIDER_TAG).performScrollTo().assertIsDisplayed().assertHeightIsAtLeast(48.dp)
        // Moving the slider changes the speed the limit starts from, in quarter units.
        composeRule.onNode(SemanticsMatcher.keyIsDefined(SemanticsActions.SetProgress))
            .performSemanticsAction(SemanticsActions.SetProgress) { it(5.2f) }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("From about speed 5.25").assertIsDisplayed()
        composeRule.onNodeWithText("Stay on").performScrollTo().performClick()
        composeRule.onNodeWithText("Stay on").assertIsSelected()
        composeRule.onAllNodesWithTag(TABLE_FEEDBACK_SPEED_SLIDER_TAG).assertCountEquals(0)

        // The note stops at 200 characters and shows how many are used.
        composeRule.onNodeWithText("0/200").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("Note (optional)").performScrollTo().performTextReplacement("x".repeat(250))
        composeRule.waitForIdle()
        composeRule.onNodeWithText("200/200").performScrollTo().assertIsDisplayed()

        // A table with no saved table needs a name before it can be saved.
        composeRule.onNodeWithText(TABLE_FEEDBACK_NAME_HINT).performTextReplacement("Club table 3")
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Save").performScrollTo().assertIsEnabled().performClick()
        composeRule.waitForIdle()
        val (choice, name) = assertNotNull(saved)
        assertEquals("Club table 3", name)
        assertEquals(TableSpeedFeel.SLOW, choice.speed)
        assertEquals(PocketFeel.TIGHT, choice.pockets)
        assertEquals(RailFeel.NORMAL, choice.rails)
        assertEquals(HardShotFeel.STAY_ON, choice.hardShots)
        assertEquals(TableFeedbackEffects.NOTE_MAX_LENGTH, choice.note.length)
    }

    @Test
    fun draggingTheJumpLimitSliderShowsTheSpeedInABubbleUntilRelease() {
        composeRule.setContent {
            MaterialTheme(colorScheme = RunoutDarkColorScheme) {
                Box(modifier = Modifier.width(384.dp).height(800.dp)) {
                    TableFeedbackSheetContent(
                        initial = TableFeedbackEffects.choiceOf(null),
                        tableName = "Club table 3",
                        base = base(),
                        displayMode = AppDisplayMode.SIMPLE,
                        onSave = { _, _ -> },
                        modifier = Modifier.fillMaxSize(),
                    )
                }
            }
        }
        composeRule.onNodeWithText("Sometimes jump").performScrollTo().performClick()
        composeRule.onNodeWithTag(TABLE_FEEDBACK_SPEED_SLIDER_TAG).performScrollTo()
        composeRule.onNodeWithContentDescription("Jumps from speed")
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "Speed 8"))

        composeRule.onAllNodesWithTag(RUNOUT_SLIDER_BUBBLE_TAG).assertCountEquals(0)
        composeRule.onNodeWithContentDescription("Jumps from speed").performTouchInput { down(center) }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(RUNOUT_SLIDER_BUBBLE_TAG).assertTextEquals("Speed 8")
        // Dragging to the far end moves the thumb to the top of the scale.
        composeRule.onNodeWithContentDescription("Jumps from speed").performTouchInput { moveTo(centerRight) }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(RUNOUT_SLIDER_BUBBLE_TAG).assertTextEquals("Speed 10")
        composeRule.onNodeWithContentDescription("Jumps from speed").performTouchInput { up() }
        composeRule.waitForIdle()
        composeRule.mainClock.advanceTimeBy(400L)
        composeRule.onAllNodesWithTag(RUNOUT_SLIDER_BUBBLE_TAG).assertCountEquals(0)
    }

    @Test
    fun aNamedTableShowsItsNameInsteadOfTheNameFieldAndProShowsTheResultingNumbers() {
        composeRule.setContent {
            MaterialTheme(colorScheme = RunoutDarkColorScheme) {
                Box(modifier = Modifier.width(384.dp).height(800.dp)) {
                    TableFeedbackSheetContent(
                        initial = TableFeedbackEffects.choiceOf(null),
                        tableName = "Club table 3",
                        base = base(),
                        displayMode = AppDisplayMode.PRO,
                        onSave = { _, _ -> },
                        modifier = Modifier.fillMaxSize(),
                    )
                }
            }
        }
        composeRule.onNodeWithText("Club table 3").assertIsDisplayed()
        assertTrue(composeRule.onAllNodesWithText(TABLE_FEEDBACK_NAME_HINT).fetchSemanticsNodes().isEmpty())
        composeRule.onNodeWithText("Save").performScrollTo().assertIsEnabled()
        // Normal everywhere: the values of the table as it is.
        composeRule.onNodeWithText("μr 0.01").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("ec 0.75").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("Tournament pockets, corner mouth 4.5 in, throat 3.7 in").performScrollTo().assertIsDisplayed()
        assertTrue(composeRule.onAllNodesWithText("Jump limit unchanged", substring = true).fetchSemanticsNodes().isEmpty())
        composeRule.onNodeWithText("No jump limit set").performScrollTo().assertIsDisplayed()

        composeRule.onNodeWithText("Fast").performScrollTo().performClick()
        composeRule.onNodeWithText("μr 0.008").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("Lively").performScrollTo().performClick()
        composeRule.onNodeWithText("ec 0.8").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("Tight").performScrollTo().performClick()
        composeRule.onNodeWithText("Pro-cut pockets, corner mouth 4.5 in, throat 3.6 in").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("Sometimes jump").performScrollTo().performClick()
        composeRule.onNodeWithText("Jump limit speed 8", substring = true).performScrollTo().assertIsDisplayed()
    }

    @Test
    fun withMetricSetProShowsThePocketSizesInMillimetres() {
        composeRule.setContent {
            CompositionLocalProvider(LocalUnitSystem provides UnitSystem.METRIC) {
                MaterialTheme(colorScheme = RunoutDarkColorScheme) {
                    Box(modifier = Modifier.width(384.dp).height(800.dp)) {
                        TableFeedbackSheetContent(
                            initial = TableFeedbackEffects.choiceOf(null),
                            tableName = "Club table 3",
                            base = base(),
                            displayMode = AppDisplayMode.PRO,
                            onSave = { _, _ -> },
                            modifier = Modifier.fillMaxSize(),
                        )
                    }
                }
            }
        }
        composeRule.onNodeWithText("Tournament pockets, corner mouth 114 mm, throat 94 mm").performScrollTo().assertIsDisplayed()
        composeRule.onAllNodesWithText(" in,", substring = true).assertCountEquals(0)
    }

    @Test
    fun aTableMeasuredWithTheDrillsSaysSpeedAndRailsStayAsMeasured() {
        composeRule.setContent {
            MaterialTheme(colorScheme = RunoutDarkColorScheme) {
                Box(modifier = Modifier.width(384.dp).height(800.dp)) {
                    TableFeedbackSheetContent(
                        initial = TableFeedbackEffects.choiceOf(null),
                        tableName = "Fast Tournament 9-ft",
                        base = base(measured = true, cloth = ClothParams(rollingResistanceMuR = 0.0068, cushionRestitutionEc = 0.82)),
                        displayMode = AppDisplayMode.PRO,
                        onSave = { _, _ -> },
                        modifier = Modifier.fillMaxSize(),
                    )
                }
            }
        }
        composeRule.onNodeWithText("measured with the calibration drills", substring = true).assertIsDisplayed()
        composeRule.onNodeWithText("Fast").performScrollTo().performClick()
        composeRule.onNodeWithText("μr 0.0068 (measured, kept)").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("Lively").performScrollTo().performClick()
        composeRule.onNodeWithText("ec 0.82 (measured, kept)").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun theSheetOpensFromThePlanMenuSavesTheTableAndKeepsItForNextTime() {
        val preset = prefs()
        val storage = RunoutStorage.inMemory()
        launchApp(FeedbackSetupStore(preset), storage)

        openFeedbackFromThePlanMenu()
        composeRule.onNodeWithText(TABLE_FEEDBACK_NAME_HINT).assertIsDisplayed()
        composeRule.onNodeWithText("Save").assertIsNotEnabled()
        clickInWindow("Fast")
        composeRule.onNodeWithText("Fast").assertIsSelected()
        composeRule.onNodeWithText(TABLE_FEEDBACK_NAME_HINT).performTextReplacement("Club table 3")
        composeRule.waitForIdle()
        clickInWindow("Save")
        waitForText("Table notes saved")
        waitForNoText(TABLE_FEEDBACK_NAME_HINT)

        // The table and the feedback are on the device; the table is the player's own, not a sample.
        val profile = runBlocking { storage.tableProfiles.observeAll().first() }.single()
        assertEquals("Club table 3", profile.profileName)
        val before = preset.tableSizePreset.toTableSpec().cloth
        assertEquals(before.rollingResistanceMuR * TableFeedbackEffects.FAST_ROLL_FACTOR, profile.calibratedParams.cloth.rollingResistanceMuR, 1e-12)
        assertEquals(before, profile.baseTableSpec.cloth, "the cloth before feedback is kept as the base")
        val feedback = assertNotNull(runBlocking { storage.tableFeedback.latestFor(profile.id) })
        assertEquals(TableSpeedFeel.FAST, feedback.speed)
        assertEquals(profile.id, feedback.tableProfileId)
        assertNull(feedback.note)

        // Opened again, the sheet is about that table and starts from what was said.
        openFeedbackFromThePlanMenu()
        assertTrue(composeRule.onAllNodesWithText(TABLE_FEEDBACK_NAME_HINT).fetchSemanticsNodes().isEmpty())
        composeRule.onNodeWithText("Fast").assertIsSelected()
        composeRule.onNodeWithText("Save").assertIsEnabled()
        clickInWindow("Slow")
        clickInWindow("Save")
        waitForText("Table notes saved")
        waitForNoText("Save")
        val replaced = runBlocking { storage.tableProfiles.observeAll().first() }.single()
        assertEquals(profile.id, replaced.id, "the same table is updated, not a second one added")
        assertEquals(before.rollingResistanceMuR * TableFeedbackEffects.SLOW_ROLL_FACTOR, replaced.calibratedParams.cloth.rollingResistanceMuR, 1e-12)
        assertEquals(TableSpeedFeel.SLOW, assertNotNull(runBlocking { storage.tableFeedback.latestFor(profile.id) }).speed)
    }

    @Test
    fun theUpdateSheetLinkOpensTheFeedbackSheet() {
        launchApp(FeedbackSetupStore(prefs(mode = NextButtonMode.RECORD)), RunoutStorage.inMemory())
        composeRule.waitUntil(timeoutMillis = 60_000L) {
            composeRule.onAllNodes(hasText("Played ›") and isEnabled()).fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithText("Played ›").performClick()
        waitForText("Did it drop?")
        composeRule.waitForIdle()
        clickInWindow("Table feels off? Tell Runout how it plays")
        waitForText(TABLE_FEEDBACK_TITLE)
        composeRule.onNodeWithText(TABLE_FEEDBACK_NAME_HINT).assertIsDisplayed()
    }

    @Test
    fun aSavedTablesRowOffersFeedbackAndASampleRowDoesNot() {
        val own = TableFeedbackEffects.profileFromTable("mine", "Home table", TableSpec.eightFootPool(), "2026-11-28")
        val sample = SampleCalibrationSessions.defaultSavedProfiles().first()
        var opened: SavedTableProfile? = null
        composeRule.setContent {
            MaterialTheme(colorScheme = RunoutDarkColorScheme) {
                Box(modifier = Modifier.width(384.dp).height(900.dp)) {
                    CalibrationScreen(
                        savedProfiles = listOf(own, sample),
                        activeProfileId = null,
                        onSelectOrSaveProfile = {},
                        sampleProfileIds = setOf(sample.id),
                        onTableFeedback = { opened = it },
                    )
                }
            }
        }
        composeRule.onAllNodesWithText("Feedback").assertCountEquals(1)
        composeRule.onNodeWithText("Feedback").performScrollTo().assertHeightIsAtLeast(48.dp).assertWidthIsAtLeast(48.dp).performClick()
        composeRule.waitForIdle()
        assertEquals(own, opened)
    }
}

/** Setup preferences held in memory; the terms are already accepted. */
private class FeedbackSetupStore(initial: SavedSetupPreferences) : SetupPreferencesStore {
    val saved = mutableListOf(initial)

    override fun load(): SavedSetupPreferences = saved.last()

    override fun save(preferences: SavedSetupPreferences) {
        saved += preferences
    }

    override fun loadAcceptedTermsVersion(): String = LegalConfig.TERMS_VERSION

    override fun saveAcceptedTermsVersion(version: String) = Unit
}
