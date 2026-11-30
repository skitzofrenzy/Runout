package com.runout.app.ui

import android.os.Looper
import androidx.compose.ui.platform.AndroidUiDispatcher
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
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
import com.runout.engine.model.PocketId
import com.runout.engine.planner.MultiShotPlanner
import com.runout.engine.planner.RollingRunoutPlanner
import kotlin.test.assertNotNull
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
 * The fullscreen plan controls act on the table on screen after another table was loaded from inside fullscreen: the
 * screen first appears with the plan of the starting table, then a different starting layout is loaded and planned.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xxhdpi")
class PlanControlsAfterNewTableComposeUiTest {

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

    private val tenBall = SampleLayouts.all.first { it.rulesState.gameType == GameType.TEN_BALL }

    private fun waitForText(text: String, substring: Boolean = false) {
        composeRule.waitUntil(timeoutMillis = 60_000L) {
            composeRule.onAllNodes(hasText(text, substring = substring)).fetchSemanticsNodes().isNotEmpty()
        }
    }

    private fun waitForNextShot() {
        composeRule.waitUntil(timeoutMillis = 60_000L) {
            composeRule.onAllNodes(hasContentDescription("Next shot") and isEnabled()).fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.waitForIdle()
    }

    private fun clickInSheet(text: String) {
        composeRule.onNode(hasText(text) and hasClickAction()).performSemanticsAction(SemanticsActions.OnClick)
        composeRule.waitForIdle()
    }

    /**
     * Opens fullscreen once the starting table is planned, then loads the 10-ball starting layout from its Game button
     * and waits until that layout is planned.
     */
    private fun fullscreenWithTheTenBallLayoutPlanned() {
        composeRule.setContent {
            AppContent(setupStore = ControlsSetupStore(prefs), runoutStorage = RunoutStorage.inMemory())
        }
        composeRule.waitForIdle()
        composeRule.onAllNodesWithText("Plan").onFirst().performClick()
        waitForNextShot()
        composeRule.onNode(hasText("Fullscreen") and hasClickAction()).performClick()
        waitForNextShot()

        composeRule.onNode(hasText("Game") and hasClickAction()).performClick()
        composeRule.waitForIdle()
        clickInSheet(tenBall.title)
        // Rotation: the 1 first, then the 10.
        waitForText("Shot 1 · balls 1, 10", substring = true)
        waitForNextShot()
    }

    @Test
    fun nextAcceptsTheShotOfTheNewlyLoadedLayout() {
        fullscreenWithTheTenBallLayoutPlanned()

        composeRule.onNode(hasContentDescription("Next shot")).performClick()

        waitForText("Shot 2 · ", substring = true)
    }

    @Test
    fun aPocketChipEditsTheShotOfTheNewlyLoadedLayout() {
        val table = SampleLayouts.resizeTableLayout(
            SampleLayouts.all.first { it.rulesState.gameType == GameType.NINE_BALL }.layout,
            prefs.tableSizePreset.toTableSpec(),
        ).table
        val layout = SampleLayouts.resizeTableLayout(tenBall.layout, table)
        val plannerPocket = assertNotNull(
            RollingRunoutPlanner.start(
                layout = layout,
                rules = tenBall.rulesState,
                profile = prefs.toPlayerProfile(),
                horizon = 2,
            ).focusStep,
        ).pocketId
        val otherPocket = tenBall.rulesState.legalTargetBalls(layout)
            .flatMap { MultiShotPlanner.playablePocketsForTarget(layout, it) }
            .first { it != plannerPocket }

        fullscreenWithTheTenBallLayoutPlanned()

        composeRule.onNode(hasText(otherPocket.chipLabel()) and hasClickAction()).performClick()

        waitForText("Reset step")
    }

    private fun PocketId.chipLabel(): String = when (this) {
        PocketId.HEAD_LEFT -> "Head L"
        PocketId.HEAD_RIGHT -> "Head R"
        PocketId.SIDE_LEFT -> "Side L"
        PocketId.SIDE_RIGHT -> "Side R"
        PocketId.FOOT_LEFT -> "Foot L"
        PocketId.FOOT_RIGHT -> "Foot R"
    }
}

/** Setup preferences held in memory, with the terms already accepted. */
private class ControlsSetupStore(private var current: SavedSetupPreferences) : SetupPreferencesStore {
    override fun load(): SavedSetupPreferences = current

    override fun save(preferences: SavedSetupPreferences) {
        current = preferences
    }

    override fun loadAcceptedTermsVersion(): String = LegalConfig.TERMS_VERSION

    override fun saveAcceptedTermsVersion(version: String) = Unit
}

private const val DRAIN_ROUNDS = 60
private const val DRAIN_PAUSE_MS = 25L
