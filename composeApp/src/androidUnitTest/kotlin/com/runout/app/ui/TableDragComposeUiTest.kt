package com.runout.app.ui

import android.os.Looper
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.AndroidUiDispatcher
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.down
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.moveBy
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
import com.runout.engine.model.TableLayout
import com.runout.engine.model.TableSpec
import com.runout.engine.planner.RollingRunoutPlanner
import kotlin.test.assertNotNull
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * Dragging a ball on the Plan screen moves that ball on the table on screen, whatever was loaded before and however
 * the Plan screen was reached. The table is left and entered again with a plan on screen before each change, the way
 * Home → New Table does, so the table canvas starts out with that plan.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xxhdpi")
class TableDragComposeUiTest {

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

    private val prefs = SavedSetupPreferences(
        hasCompletedSetup = true,
        gameType = GameType.NINE_BALL,
        tableSizePreset = TableSizePreset.NINE_FOOT,
        defaultPlanLength = DefaultPlanLength.TWO,
        nextButtonMode = NextButtonMode.PREVIEW,
    )

    /** The table the app starts on for [prefs]. */
    private val startLayout: TableLayout = SampleLayouts.resizeTableLayout(
        SampleLayouts.all.first { it.rulesState.gameType == GameType.NINE_BALL }.layout,
        prefs.tableSizePreset.toTableSpec(),
    )

    private val table: TableSpec = startLayout.table

    private fun launchOnPlan() {
        composeRule.setContent { AppContent(setupStore = DragSetupStore(prefs), runoutStorage = RunoutStorage.inMemory()) }
        composeRule.waitForIdle()
        openTab("Plan")
    }

    private fun openTab(label: String) {
        composeRule.onAllNodesWithText(label).onFirst().performClick()
        composeRule.waitForIdle()
    }

    private fun waitForPlan() {
        composeRule.waitUntil(timeoutMillis = 60_000L) {
            composeRule.onAllNodes(hasContentDescription("Next shot") and isEnabled()).fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.waitForIdle()
    }

    private fun waitForText(text: String, substring: Boolean = false) {
        composeRule.waitUntil(timeoutMillis = 60_000L) {
            composeRule.onAllNodes(hasText(text, substring = substring)).fetchSemanticsNodes().isNotEmpty()
        }
    }

    private fun assertShown(text: String, substring: Boolean = false) {
        assertTrue(
            "\"$text\" is on screen",
            composeRule.onAllNodes(hasText(text, substring = substring)).fetchSemanticsNodes().isNotEmpty(),
        )
    }

    /** Clicks [text] in a bottom sheet through its click action (injected touches do not reach the sheet's window). */
    private fun clickInSheet(text: String) {
        composeRule.onNode(hasText(text) and hasClickAction()).performSemanticsAction(SemanticsActions.OnClick)
        composeRule.waitForIdle()
    }

    /** Waits for the plan, then leaves the Plan screen and opens New Table from Home, as a player starts a new table. */
    private fun planThenOpenNewTableFromHome() {
        launchOnPlan()
        waitForPlan()
        openTab("Home")
        composeRule.onNodeWithText("New Table").performClick()
        composeRule.waitForIdle()
    }

    /** Drags the ball that sits at [from] on the table on screen by a few finger moves. */
    private fun dragBallAt(from: Vec2, by: Offset = Offset(90f, 60f)) {
        val canvas = composeRule.onNodeWithTag(POOL_TABLE_CANVAS_TAG)
        val size = canvas.fetchSemanticsNode().size
        val geometry = computeTableCanvasGeometry(size.width.toFloat(), size.height.toFloat(), table)
        val start = geometry.toCanvasOffset(from)
        canvas.performTouchInput {
            down(start)
            moveBy(Offset(by.x / 3f, by.y / 3f))
            moveBy(Offset(by.x / 3f, by.y / 3f))
            moveBy(Offset(by.x / 3f, by.y / 3f))
            up()
        }
        composeRule.waitForIdle()
    }

    @Test
    fun startBlankTableThenTwoDragsKeepTheBlankTableWithBothMoves() {
        planThenOpenNewTableFromHome()
        clickInSheet("Start Blank Table (Cue Ball + End Ball Only)")
        waitForText("Edit Balls (1)")

        dragBallAt(Vec2(table.lengthMeters * 0.25, table.widthMeters * 0.5))
        assertShown("Edit Balls (1)")
        assertShown("9-Ball • ", substring = true)

        dragBallAt(table.footSpot(), by = Offset(-60f, -45f))
        assertShown("Edit Balls (1)")
        assertShown("9-Ball • ", substring = true)

        // The plan starts again from the blank table with both moves; it never brings back the rack.
        waitForPlan()
        assertShown("Edit Balls (1)")
    }

    @Test
    fun aStartingLayoutLoadedFromHomeStaysWhenItsCueBallIsDragged() {
        val tenBall = SampleLayouts.all.first { it.rulesState.gameType == GameType.TEN_BALL }
        val tenBallLayout = SampleLayouts.resizeTableLayout(tenBall.layout, table)
        val tenBallCue = assertNotNull(tenBallLayout.cueBall()).position
        val tenBallCount = tenBallLayout.objectBalls().size

        planThenOpenNewTableFromHome()
        clickInSheet(tenBall.title)
        waitForText("10-Ball • ", substring = true)

        dragBallAt(tenBallCue)
        assertShown("10-Ball • ", substring = true)
        assertShown("Edit Balls ($tenBallCount)")
    }

    @Test
    fun aDragAfterEditBallsKeepsTheEditedBalls() {
        launchOnPlan()
        waitForPlan()
        openTab("Home")
        openTab("Plan")
        val before = startLayout.objectBalls().size
        composeRule.onNodeWithText("Edit Balls ($before)").performClick()
        composeRule.waitForIdle()
        clickInSheet("5")
        clickInSheet("Done")
        waitForText("Edit Balls (${before + 1})")

        dragBallAt(assertNotNull(startLayout.cueBall()).position)
        assertShown("Edit Balls (${before + 1})")
    }

    @Test
    fun aDragOnALaterShotOfTheAcceptedPlanStartsTheTableFromThatShot() {
        val plan = RollingRunoutPlanner.start(
            layout = startLayout,
            rules = prefs.toRulesState(),
            profile = prefs.toPlayerProfile(),
            horizon = prefs.toPlanningHorizon().horizonShots,
        )
        val afterFirst = assertNotNull(assertNotNull(plan.focusStep).resultingLayout)
        val cueAfterFirst = assertNotNull(afterFirst.cueBall()).position

        launchOnPlan()
        waitForPlan()
        composeRule.onNode(hasContentDescription("Next shot")).performClick()
        waitForText("Shot 2 · ", substring = true)
        waitForPlan()
        assertShown("Edit Balls (${startLayout.objectBalls().size})")

        // The ball is dragged on the table shot 1 leaves: that table, with the potted ball gone, is the new start.
        dragBallAt(cueAfterFirst)
        assertShown("Edit Balls (${afterFirst.objectBalls().size})")
    }
}

/** Setup preferences held in memory, with the terms already accepted. */
private class DragSetupStore(private var current: SavedSetupPreferences) : SetupPreferencesStore {
    override fun load(): SavedSetupPreferences = current

    override fun save(preferences: SavedSetupPreferences) {
        current = preferences
    }

    override fun loadAcceptedTermsVersion(): String = LegalConfig.TERMS_VERSION

    override fun saveAcceptedTermsVersion(version: String) = Unit
}

private const val DRAIN_ROUNDS = 60
private const val DRAIN_PAUSE_MS = 25L
