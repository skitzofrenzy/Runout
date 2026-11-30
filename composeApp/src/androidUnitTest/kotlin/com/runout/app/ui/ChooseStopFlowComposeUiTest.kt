package com.runout.app.ui

import android.os.Looper
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.AndroidUiDispatcher
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.down
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.moveBy
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.up
import com.runout.app.AppContent
import com.runout.app.legal.LegalConfig
import com.runout.app.storage.DefaultPlanLength
import com.runout.app.storage.NextButtonMode
import com.runout.app.storage.RunoutStorage
import com.runout.app.storage.SavedSetupPreferences
import com.runout.app.storage.SetupPreferencesStore
import com.runout.app.storage.TableSizePreset
import com.runout.engine.math.Vec2
import com.runout.engine.model.GameType
import com.runout.engine.planner.RollingPlanState
import com.runout.engine.planner.RollingRunoutPlanner
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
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
 * Choosing where the cue ball stops, through the whole app: a drag on the handle asks the planner once on release, the
 * shot card and the step bar show the result in Simple and Pro, Reset clears it and Next carries on, and the handle goes
 * in All mode and while the balls are moved after a shot.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xxhdpi")
class ChooseStopFlowComposeUiTest {

    @get:Rule
    val composeRule = createComposeRule()

    /**
     * Gives the planner work the test left running a chance to finish, so it never lands in the next test's
     * composition.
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

    private fun prefs(mode: AppDisplayMode, next: NextButtonMode = NextButtonMode.PREVIEW) = SavedSetupPreferences(
        hasCompletedSetup = true,
        gameType = GameType.NINE_BALL,
        tableSizePreset = TableSizePreset.NINE_FOOT,
        defaultPlanLength = DefaultPlanLength.TWO,
        nextButtonMode = next,
        displayMode = mode,
        playedTipSeen = true,
    )

    /** The plan the app starts from for [prefs], so the test knows where the planner stops the cue ball. */
    private fun startingPlan(prefs: SavedSetupPreferences): RollingPlanState {
        val scenario = SampleLayouts.all.first { it.rulesState.gameType == prefs.gameType }
        return RollingRunoutPlanner.start(
            layout = SampleLayouts.resizeTableLayout(scenario.layout, prefs.tableSizePreset.toTableSpec()),
            rules = prefs.toRulesState(),
            profile = prefs.toPlayerProfile(),
            horizon = prefs.toPlanningHorizon().horizonShots,
        )
    }

    private fun launch(prefs: SavedSetupPreferences) {
        composeRule.setContent { AppContent(setupStore = FlowSetupStore(prefs), runoutStorage = RunoutStorage.inMemory()) }
        composeRule.waitForIdle()
        composeRule.onAllNodesWithText("Plan").onFirst().performClick()
        composeRule.waitForIdle()
    }

    private fun waitForEnabled(text: String) = waitUntil { composeRule.onAllNodes(hasText(text) and isEnabled()).fetchSemanticsNodes().isNotEmpty() }

    private fun waitForPlan() = waitUntil {
        composeRule.onAllNodes(hasContentDescription("Next shot") and isEnabled()).fetchSemanticsNodes().isNotEmpty()
    }

    private fun waitForText(text: String, substring: Boolean = false) =
        waitUntil { composeRule.onAllNodes(hasText(text, substring = substring)).fetchSemanticsNodes().isNotEmpty() }

    private fun waitForNoTag(tag: String) = waitUntil { composeRule.onAllNodesWithTag(tag).fetchSemanticsNodes().isEmpty() }

    private fun waitForTag(tag: String) = waitUntil { composeRule.onAllNodesWithTag(tag).fetchSemanticsNodes().isNotEmpty() }

    private fun waitUntil(condition: () -> Boolean) {
        composeRule.waitUntil(timeoutMillis = 60_000L, condition)
        composeRule.waitForIdle()
    }

    private fun clickInSheet(text: String) {
        composeRule.onNodeWithText(text).performSemanticsAction(SemanticsActions.OnClick)
        composeRule.waitForIdle()
    }

    /**
     * Drags the handle from [rest] to a spot [shift] metres further along the table: out past the touch slop first, then
     * back to the spot, so a small shift still starts a drag.
     */
    private fun dragHandleBy(rest: Vec2, table: com.runout.engine.model.TableSpec, shift: Vec2) {
        val canvas = composeRule.onNodeWithTag(POOL_TABLE_CANVAS_TAG)
        val size = canvas.fetchSemanticsNode().size
        val geometry = computeTableCanvasGeometry(size.width.toFloat(), size.height.toFloat(), table)
        val start = geometry.toCanvasOffset(rest)
        val end = geometry.toCanvasOffset(rest + shift)
        val out = Offset(-60f, 0f)
        canvas.performTouchInput {
            down(start)
            moveBy(out)
            moveBy(end - start - out)
            up()
        }
        composeRule.waitForIdle()
    }

    /** Drags the handle 2.5 cm along the table, a spot a stroke can reach. */
    private fun chooseANearbySpot(plan: RollingPlanState) {
        val rest = assertNotNull(assertNotNull(plan.focusStep).resultingLayout?.cueBall()).position
        dragHandleBy(rest, plan.baseLayout.table, Vec2(0.025, 0.0))
    }

    @Test
    fun aDragOnTheHandleShowsTheSentenceInSimpleAndResetClearsIt() {
        val prefs = prefs(AppDisplayMode.SIMPLE)
        val plan = startingPlan(prefs)
        launch(prefs)
        waitForPlan()
        waitForTag(STOP_HANDLE_TAG)
        composeRule.onAllNodesWithTag(YOUR_STOP_BLOCK_TAG).assertCountEquals(0)

        chooseANearbySpot(plan)

        waitForText("To stop here: ", substring = true)
        composeRule.onAllNodesWithTag(YOUR_STOP_BLOCK_TAG).assertCountEquals(1)
        composeRule.onNodeWithText("Your stop").assertExists()
        // The step bar repeats it in one line and offers the details; the step is marked edited.
        waitForText("Stops ", substring = true)
        composeRule.onNodeWithText("Details").assertExists()
        composeRule.onNodeWithText("Reset step").assertExists()
        composeRule.onAllNodesWithText("Ways to get there", substring = true).assertCountEquals(0)

        composeRule.onNodeWithText("Reset step").performClick()
        waitForNoTag(YOUR_STOP_BLOCK_TAG)
        waitForNoTag(STOP_BAR_LINE_TAG)
        waitForNoText("Reset step")
        waitForTag(STOP_HANDLE_TAG)
    }

    @Test
    fun theProCardShowsTheFiguresAndNextCarriesOnFromTheChosenStop() {
        val prefs = prefs(AppDisplayMode.PRO)
        val plan = startingPlan(prefs)
        launch(prefs)
        waitForPlan()
        waitForTag(STOP_HANDLE_TAG)

        chooseANearbySpot(plan)

        waitForText("Route: ", substring = true)
        composeRule.onNodeWithText("Your stop").assertExists()
        composeRule.onAllNodesWithText("Stops ", substring = true).fetchSemanticsNodes().isNotEmpty().let { assertTrue(it) }
        composeRule.onAllNodesWithText("Change from plan: ", substring = true).assertCountEquals(1)
        composeRule.onNodeWithText("Details").assertExists()

        waitForEnabled("Reset step")
        composeRule.onNode(hasContentDescription("Next shot") and isEnabled()).performClick()
        waitForText("Shot 2 · ", substring = true)
        waitForNoTag(YOUR_STOP_BLOCK_TAG)
        waitForTag(STOP_HANDLE_TAG)
    }

    @Test
    fun theHandleIsHiddenInAllModeAndComesBack() {
        val prefs = prefs(AppDisplayMode.SIMPLE)
        launch(prefs)
        waitForPlan()
        waitForTag(STOP_HANDLE_TAG)

        composeRule.onNodeWithText("Step").performClick()
        waitForText("All")
        waitForNoTag(STOP_HANDLE_TAG)

        composeRule.onNodeWithText("All").performClick()
        waitForText("Step")
        waitForTag(STOP_HANDLE_TAG)
    }

    @Test
    fun theHandleIsHiddenWhileTheBallsAreMovedAfterAShotAndBackAfterCancel() {
        val prefs = prefs(AppDisplayMode.SIMPLE, next = NextButtonMode.RECORD)
        launch(prefs)
        waitForEnabled("Played ›")
        waitForTag(STOP_HANDLE_TAG)

        composeRule.onNodeWithText("Played ›").performClick()
        waitForText("Did it drop?")
        composeRule.waitForIdle()
        clickInSheet("Made")
        clickInSheet("Move balls on table")
        waitForText(TABLE_UPDATE_BANNER_TEXT)
        waitForNoTag(STOP_HANDLE_TAG)

        composeRule.onNodeWithText("Cancel").performClick()
        waitForNoText(TABLE_UPDATE_BANNER_TEXT)
        waitForTag(STOP_HANDLE_TAG)
    }

    private fun waitForNoText(text: String) =
        waitUntil { composeRule.onAllNodesWithText(text).fetchSemanticsNodes().isEmpty() }
}

/** Setup preferences held in memory, with the terms already accepted. */
private class FlowSetupStore(private var current: SavedSetupPreferences) : SetupPreferencesStore {
    override fun load(): SavedSetupPreferences = current

    override fun save(preferences: SavedSetupPreferences) {
        current = preferences
    }

    override fun loadAcceptedTermsVersion(): String = LegalConfig.TERMS_VERSION

    override fun saveAcceptedTermsVersion(version: String) = Unit
}

private const val DRAIN_ROUNDS = 60
private const val DRAIN_PAUSE_MS = 25L
