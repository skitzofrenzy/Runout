package com.runout.app.ui

import androidx.activity.ComponentActivity
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isEnabled
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.click
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import com.runout.app.AppContent
import com.runout.app.legal.LegalConfig
import com.runout.app.planning.ShotChoiceFixtures
import com.runout.app.storage.DefaultPlanLength
import com.runout.app.storage.NextButtonMode
import com.runout.app.storage.RunoutStorage
import com.runout.app.storage.SavedSetupPreferences
import com.runout.app.storage.SavedWorkingTable
import com.runout.app.storage.SetupPreferencesStore
import com.runout.app.storage.TableSizePreset
import com.runout.app.storage.WorkingTablePayloads
import com.runout.engine.model.GameType
import com.runout.engine.model.PocketId
import com.runout.engine.model.TableLayout
import kotlin.test.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Choosing another shot on the Plan screen: a tap on a pocket the table offers more than one ball for opens the pocket
 * chooser, a pocket with one ball chooses it, the choice is an edit that Reset step undoes, the pocket chips are Pro's, and
 * two balls with one number are told apart by id. The 8-ball table (two 3s, both into Foot Left) comes from a stored table.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xxhdpi")
class ShotChoiceAppComposeUiTest {

    @get:Rule(order = 0)
    val settleBackgroundWork = SettleBackgroundWorkRule()

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private class Store(initial: SavedSetupPreferences, table: SavedWorkingTable?) : SetupPreferencesStore {
        private var current = initial
        private var json: String? = table?.let(WorkingTablePayloads::encode)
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

    private val tablePreset = TableSizePreset.NINE_FOOT
    private val twins = ShotChoiceFixtures.twins

    private fun prefs(game: GameType, mode: AppDisplayMode, hintSeen: Boolean = false) = SavedSetupPreferences(
        hasCompletedSetup = true,
        gameType = game,
        tableSizePreset = tablePreset,
        defaultPlanLength = DefaultPlanLength.TWO,
        nextButtonMode = NextButtonMode.PREVIEW,
        displayMode = mode,
        tableHintSeen = hintSeen,
    )

    private fun waitForNextShot() {
        composeRule.waitUntil(timeoutMillis = 120_000L) {
            composeRule.onAllNodes(hasContentDescription("Next shot") and isEnabled()).fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.waitForIdle()
    }

    /** The 8-ball table with the two 3s, planned and on the Plan screen. */
    private fun launchTwinTable(mode: AppDisplayMode) {
        val store = Store(prefs(GameType.EIGHT_BALL, mode), SavedWorkingTable(twins, ShotChoiceFixtures.solids))
        composeRule.setContent { AppContent(setupStore = store, runoutStorage = RunoutStorage.inMemory()) }
        composeRule.waitForIdle()
        composeRule.onNode(hasText("Continue") and hasClickAction()).performClick()
        waitForNextShot()
    }

    /** The starting 9-ball table, planned, on the Plan screen. */
    private fun launchNineBall(mode: AppDisplayMode) {
        val store = Store(prefs(GameType.NINE_BALL, mode), null)
        composeRule.setContent { AppContent(setupStore = store, runoutStorage = RunoutStorage.inMemory()) }
        composeRule.waitForIdle()
        composeRule.onAllNodesWithText("Plan").onFirst().performClick()
        waitForNextShot()
    }

    private fun has(text: String, substring: Boolean = false): Boolean =
        composeRule.onAllNodesWithText(text, substring = substring).fetchSemanticsNodes().isNotEmpty()

    private fun waitFor(timeoutMillis: Long = 60_000L, condition: () -> Boolean) {
        composeRule.waitUntil(timeoutMillis, condition)
        composeRule.waitForIdle()
    }

    /**
     * Taps the pocket where the table draws it until [done] holds: the pockets light up once the planner has listed the shots, and a
     * tap before that does nothing.
     */
    private fun tapPocketUntil(pocket: PocketId, layout: TableLayout = twins, fullscreen: Boolean = false, done: () -> Boolean) {
        repeat(40) {
            val canvas = composeRule.onNodeWithTag(POOL_TABLE_CANVAS_TAG)
            val geometry = canvas.fetchSemanticsNode().planTableGeometry(layout.table, fitContainer = fullscreen)
            val at = geometry.toCanvasOffset(pocketTapPoint(layout.table.pocketById(pocket)))
            canvas.performTouchInput { click(Offset(at.x, at.y)) }
            composeRule.waitForIdle()
            if (done()) return
            Thread.sleep(250)
        }
        throw AssertionError("tapping $pocket did not do what the test waits for")
    }

    private val chooserShown get() = has("Into Foot Left")

    // ---- the pocket chips --------------------------------------------------------------------------------------------------

    @Test
    fun simpleHasNoPocketChipsAndProKeepsThem() {
        launchTwinTable(AppDisplayMode.SIMPLE)
        assertTrue(!has("Auto Pocket"), "Simple chooses a pocket by tapping it on the table")
    }

    @Test
    fun proKeepsThePocketChips() {
        launchTwinTable(AppDisplayMode.PRO)
        assertTrue(has("Auto Pocket"))
    }

    // ---- the pocket chooser -------------------------------------------------------------------------------------------------

    @Test
    fun aPocketWithTwoBallsOpensTheChooserAndChoosingTheOtherTwinPlaysItAsAnEdit() {
        launchTwinTable(AppDisplayMode.SIMPLE)
        assertTrue(!has("Reset step"))

        tapPocketUntil(PocketId.FOOT_LEFT) { chooserShown }

        composeRule.onNodeWithTag(pocketChooserRowTag(3)).assertExists()
        composeRule.onNodeWithTag(pocketChooserRowTag(103)).performClick()

        waitFor { has("Reset step") }
        assertTrue(!chooserShown, "a choice closes the chooser")
        // The breakdown names the ball that is on the table by its id: the second 3.
        composeRule.onNodeWithTag(PLAN_GLANCE_CARD_TAG).performClick()
        waitFor { has("Plan breakdown") }
        waitFor { composeRule.onAllNodes(hasTestTagOf(planBreakdownRowTag(103))).fetchSemanticsNodes().isNotEmpty() }
        assertTrue(has("Shot 1 · #3 → Foot Left · on the table · edited"))
    }

    @Test
    fun proShowsTheRunoutChanceOfEachRowOnceThePlannerHasWorkedItOut() {
        launchTwinTable(AppDisplayMode.PRO)
        tapPocketUntil(PocketId.FOOT_LEFT) { chooserShown }

        // The shot on the table has the plan's own estimate; the other twin's comes from the plan pinned to it. The plan is two
        // shots of three balls, so the figures say what the next two shots come to, not a run-out.
        waitFor(timeoutMillis = 120_000L) { composeRule.onAllNodesWithText(" shots ", substring = true).fetchSemanticsNodes().size >= 2 }
        assertTrue(composeRule.onAllNodesWithText("Position …", substring = true).fetchSemanticsNodes().isEmpty())
    }

    @Test
    fun simpleChooserHasNoRunoutChance() {
        launchTwinTable(AppDisplayMode.SIMPLE)
        tapPocketUntil(PocketId.FOOT_LEFT) { chooserShown }
        waitFor { composeRule.onAllNodesWithText("Position …", substring = true).fetchSemanticsNodes().isEmpty() }

        assertTrue(!has("Run-out ", substring = true))
        assertTrue(!has(" shots ", substring = true))
    }

    @Test
    fun resetStepBringsThePlannersShotBackAfterAChoice() {
        launchTwinTable(AppDisplayMode.SIMPLE)
        tapPocketUntil(PocketId.FOOT_LEFT) { chooserShown }
        composeRule.onNodeWithTag(pocketChooserRowTag(103)).performClick()
        waitFor { has("Reset step") }

        composeRule.onNode(hasText("Reset step") and hasClickAction()).performClick()

        waitFor { !has("Reset step") }
        composeRule.onNodeWithTag(PLAN_GLANCE_CARD_TAG).performClick()
        waitFor { has("Plan breakdown") }
        waitFor { composeRule.onAllNodes(hasTestTagOf(planBreakdownRowTag(3))).fetchSemanticsNodes().isNotEmpty() }
        assertTrue(has("Shot 1 · #3 → Foot Left · on the table"))
        assertTrue(!has("Shot 1 · #3 → Foot Left · on the table · edited"))
    }

    @Test
    fun aPocketWithOneBallChoosesItAtOnceWithoutAChooser() {
        launchTwinTable(AppDisplayMode.SIMPLE)

        // Only the second 3 goes into Foot Right: it is not the shot on the table, so tapping the pocket plays it.
        tapPocketUntil(PocketId.FOOT_RIGHT) { has("Reset step") }

        assertTrue(!has("Into Foot Right"))
        assertTrue(has("Shot 1 · #3 → Foot Right", substring = true))
    }

    @Test
    fun backClosesTheChooser() {
        launchTwinTable(AppDisplayMode.SIMPLE)
        tapPocketUntil(PocketId.FOOT_LEFT) { chooserShown }

        composeRule.runOnUiThread { composeRule.activity.onBackPressedDispatcher.onBackPressed() }
        composeRule.waitForIdle()

        assertTrue(!chooserShown)
        assertTrue(!has("Reset step"), "Back changes nothing")
    }

    @Test
    fun aTapOnEmptyClothClosesTheChooser() {
        launchTwinTable(AppDisplayMode.SIMPLE)
        tapPocketUntil(PocketId.FOOT_LEFT) { chooserShown }

        // The head end of the cloth, away from every ball, pocket and line.
        val canvas = composeRule.onNodeWithTag(POOL_TABLE_CANVAS_TAG)
        val geometry = canvas.fetchSemanticsNode().planTableGeometry(twins.table)
        val empty = geometry.toCanvasOffset(com.runout.engine.math.Vec2(0.15, 1.10))
        canvas.performTouchInput { click(Offset(empty.x, empty.y)) }
        composeRule.waitForIdle()

        assertTrue(!chooserShown)
        assertTrue(!has("Reset step"))
    }

    @Test
    fun theChooserWorksOnTheFullscreenTableToo() {
        launchTwinTable(AppDisplayMode.SIMPLE)
        composeRule.onNode(hasContentDescription("Enter fullscreen table")).performClick()
        waitForNextShot()
        assertTrue(!has("Auto Pocket"), "no pocket chips in Simple, fullscreen included")

        tapPocketUntil(PocketId.FOOT_LEFT, fullscreen = true) { chooserShown }
        composeRule.onNodeWithTag(pocketChooserRowTag(103)).performClick()

        waitFor { has("Reset step") }
        assertTrue(!chooserShown)
    }

    // ---- the hint line ------------------------------------------------------------------------------------------------------

    @Test
    fun theHintLineOffersAChoiceOfShotInEightBall() {
        launchTwinTable(AppDisplayMode.SIMPLE)
        assertTrue(has("Tap a pocket to choose the shot", substring = true))
    }

    @Test
    fun theHintLineKeepsTheSwitchWordingInNineBall() {
        launchNineBall(AppDisplayMode.SIMPLE)
        assertTrue(has("Tap pocket to switch", substring = true))
    }

    // ---- the rotation games -----------------------------------------------------------------------------------------------

    @Test
    fun nineBallHasOneLegalBallSoAPocketTapSwitchesThePocketWithoutAChooser() {
        launchNineBall(AppDisplayMode.SIMPLE)
        val scenario = SampleLayouts.all.first { it.rulesState.gameType == GameType.NINE_BALL }
        val layout = SampleLayouts.resizeTableLayout(scenario.layout, tablePreset.toTableSpec())

        // The 1 goes into Foot Right or Side Right: tap the one the planner did not pick.
        val planned = composeRule.onAllNodes(hasText("Shot 1 · #1 → Foot Right", substring = true)).fetchSemanticsNodes().isNotEmpty()
        val other = if (planned) PocketId.SIDE_RIGHT else PocketId.FOOT_RIGHT
        tapPocketUntil(other, layout) { has("Reset step") }

        assertTrue(composeRule.onAllNodes(hasText("Into ", substring = true) and hasClickAction()).fetchSemanticsNodes().isEmpty())
        assertTrue(has("Reset step"))
    }

    // ---- the breakdown ----------------------------------------------------------------------------------------------------

    @Test
    fun theBreakdownsOtherShotsBlockChoosesAnotherShotToo() {
        launchTwinTable(AppDisplayMode.SIMPLE)
        composeRule.onNodeWithTag(PLAN_GLANCE_CARD_TAG).performClick()
        waitFor { has("Plan breakdown") }
        composeRule.onNodeWithTag(planBreakdownRowTag(3)).performSemanticsAction(SemanticsActions.OnClick)
        waitFor { has(ShotChoiceWording.OTHER_SHOTS) }
        // Both 3s into Foot Left are listed once the planner has worked them out.
        waitFor { composeRule.onAllNodes(hasTestTagOf(otherShotRowTag(103, "FOOT_LEFT"))).fetchSemanticsNodes().isNotEmpty() }

        composeRule.onNodeWithTag(otherShotRowTag(103, "FOOT_LEFT")).performSemanticsAction(SemanticsActions.OnClick)

        // The breakdown stays open and its rows follow the choice: the second 3 is on the table now, and the step is edited.
        waitFor { composeRule.onAllNodes(hasTestTagOf(planBreakdownRowTag(103))).fetchSemanticsNodes().isNotEmpty() }
        assertTrue(has("Plan breakdown"))
        waitFor { has("Shot 1 · #3 → Foot Left · on the table · edited") }
    }

    @Test
    fun onlyTheRowOfTheShotOnTheTableOffersOtherShots() {
        launchTwinTable(AppDisplayMode.SIMPLE)
        composeRule.onNodeWithTag(PLAN_GLANCE_CARD_TAG).performClick()
        waitFor { has("Plan breakdown") }
        // The second shot of the window is the other 3.
        composeRule.onNodeWithTag(planBreakdownRowTag(103)).performSemanticsAction(SemanticsActions.OnClick)
        composeRule.waitForIdle()

        assertTrue(!has(ShotChoiceWording.OTHER_SHOTS), "a later shot does not offer other shots")
    }

    private fun hasTestTagOf(tag: String) = androidx.compose.ui.test.SemanticsMatcher.expectValue(
        androidx.compose.ui.semantics.SemanticsProperties.TestTag,
        tag,
    )
}
