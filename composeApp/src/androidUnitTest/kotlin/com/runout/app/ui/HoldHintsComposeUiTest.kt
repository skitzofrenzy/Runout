package com.runout.app.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.isEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import com.runout.app.AppContent
import com.runout.app.legal.LegalConfig
import com.runout.app.storage.DefaultPlanLength
import com.runout.app.storage.RunoutStorage
import com.runout.app.storage.SavedSetupPreferences
import com.runout.app.storage.SetupPreferencesStore
import com.runout.app.storage.TableSizePreset
import com.runout.engine.math.Vec2
import com.runout.engine.model.GameType
import com.runout.engine.model.BallSetProfile
import com.runout.engine.model.PlayerProfile
import com.runout.engine.model.PocketId
import com.runout.engine.planner.MultiShotPlanner
import com.runout.engine.planner.RollingRunoutPlanner
import com.runout.engine.planner.RunoutPlan
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Holding a control shows its one-line hint in a plain tooltip; a tap still works; and a long press on a ball or on the
 * cloth stays a table gesture with no tooltip.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xxhdpi")
class HoldHintsComposeUiTest {

    @get:Rule(order = 0)
    val settleBackgroundWork = SettleBackgroundWorkRule()

    @get:Rule(order = 1)
    val composeRule = createComposeRule()

    private val scenario = SampleLayouts.all.first()
    private val table = scenario.layout.table
    private val plan: RunoutPlan = MultiShotPlanner.planRunout(
        layout = scenario.layout,
        rulesState = scenario.rulesState,
        playerProfile = PlayerProfile(),
        horizonShots = 2,
    ).first()

    /**
     * Holds [node] down past the long-press time with the test clock stopped, so the tooltip, which goes by itself after a
     * moment, is still up when the test looks for it.
     */
    private fun hold(node: SemanticsNodeInteraction) {
        composeRule.mainClock.autoAdvance = false
        node.performTouchInput { longClick() }
        composeRule.mainClock.advanceTimeByFrame()
        composeRule.mainClock.advanceTimeByFrame()
    }

    private fun release() {
        composeRule.mainClock.autoAdvance = true
        composeRule.waitForIdle()
    }

    private fun assertHintShown(text: String) {
        composeRule.onNodeWithText(text).assertIsDisplayed()
    }

    private fun assertNoHintShown() {
        val shown = (HoldHints.fixed + HoldHints.perPocket).filter {
            composeRule.onAllNodesWithText(it).fetchSemanticsNodes().isNotEmpty()
        }
        assertTrue(shown.isEmpty(), "no hint should show, but these do: $shown")
    }

    private fun showCanvas(
        pathChipPosition: PathChipPosition = PathChipPosition.Default,
        onMoveBall: ((Int, Vec2) -> Unit)? = null,
        onSelectPocket: ((PocketId, androidx.compose.ui.geometry.Offset) -> Unit)? = null,
        pockets: List<PocketId> = emptyList(),
        onToggleFullscreen: (() -> Unit)? = null,
    ) {
        composeRule.setContent {
            MaterialTheme(colorScheme = RunoutDarkColorScheme) {
                Box(modifier = Modifier.width(360.dp)) {
                    PoolTableCanvas(
                        layout = scenario.layout,
                        selectedShot = null,
                        activeRunoutPlan = plan,
                        focusedStepIndex = 0,
                        pathChipPosition = pathChipPosition,
                        onMoveBall = onMoveBall,
                        availablePockets = pockets,
                        onSelectPocket = onSelectPocket,
                        onToggleFullscreen = onToggleFullscreen,
                        tableMargin = TABLE_MARGIN,
                    )
                }
            }
        }
    }

    // ---- the zoom control, the path chip and the X --------------------------------------------------------------------

    @Test
    fun holdingAZoomButtonShowsItsLineAndATapDoesNot() {
        showCanvas(onToggleFullscreen = {})

        composeRule.onNodeWithContentDescription("Zoom in").performClick()
        composeRule.waitForIdle()
        assertNoHintShown()

        for ((name, hint) in listOf(
            "Zoom in" to HoldHints.ZOOM_IN,
            "Zoom out" to HoldHints.ZOOM_OUT,
            "Reset zoom" to HoldHints.ZOOM_RESET,
            "Enter fullscreen" to HoldHints.FULLSCREEN_TABLE,
        )) {
            hold(composeRule.onNodeWithContentDescription(name))
            assertHintShown(hint)
            release()
        }
    }

    @Test
    fun holdingThePathChipShowsItsLineAndDoesNotOpenTheInspector() {
        showCanvas()

        hold(composeRule.onNodeWithTag(PATH_CHIP_TAG))
        assertHintShown(HoldHints.PATH_CHIP)
        release()

        assertEquals(
            0,
            composeRule.onAllNodesWithText(HoldHints.CLOSE_PATH_INSPECTOR).fetchSemanticsNodes().size,
        )
        assertEquals(
            0,
            composeRule.onAllNodesWithContentDescription("Close").fetchSemanticsNodes().size,
            "a held chip shows its hint; it does not open the inspector",
        )
    }

    @Test
    fun theXHoldsItsLineToo() {
        showCanvas()
        composeRule.onNodeWithTag(PATH_CHIP_TAG).performClick()
        composeRule.waitForIdle()

        hold(composeRule.onNodeWithContentDescription("Close"))
        assertHintShown(HoldHints.CLOSE_PATH_INSPECTOR)
        release()
    }

    // ---- the table itself --------------------------------------------------------------------------------------------

    @Test
    fun aLongPressOnABallOrOnTheClothIsATableGestureWithNoTooltip() {
        val moves = mutableListOf<Pair<Int, Vec2>>()
        showCanvas(onMoveBall = { number, position -> moves += number to position })
        val canvas = composeRule.onNodeWithTag(POOL_TABLE_CANVAS_TAG)
        val geometry = canvas.fetchSemanticsNode().planTableGeometry(table)
        val ball = scenario.layout.objectBalls().first()

        composeRule.mainClock.autoAdvance = false
        canvas.performTouchInput { longClick(geometry.toCanvasOffset(ball.position)) }
        composeRule.mainClock.advanceTimeByFrame()
        composeRule.mainClock.advanceTimeByFrame()
        assertNoHintShown()
        canvas.performTouchInput { longClick(geometry.toCanvasOffset(Vec2(table.lengthMeters * 0.5, table.widthMeters * 0.5))) }
        composeRule.mainClock.advanceTimeByFrame()
        composeRule.mainClock.advanceTimeByFrame()
        assertNoHintShown()
        release()
        assertTrue(moves.isEmpty(), "a held ball that does not move is not dragged")
    }

    // ---- the plan's own controls -------------------------------------------------------------------------------------

    @Test
    fun theStepBarsIconButtonsAndTheStepAndAllChipHoldTheirLines() {
        val rolling = RollingRunoutPlanner.start(scenario.layout, scenario.rulesState, PlayerProfile(), horizon = 2)
        var showingAll = false
        composeRule.setContent {
            MaterialTheme(colorScheme = RunoutDarkColorScheme) {
                Box(modifier = Modifier.width(384.dp)) {
                    StepPlaybackControlBar(
                        rollingPlan = rolling,
                        selectedShot = null,
                        ballSetProfile = BallSetProfile.standardPool(),
                        tableSpec = table,
                        showAllStepsOverlay = showingAll,
                        isPlanning = false,
                        onPrevStep = {},
                        onNextStep = {},
                        onToggleAllSteps = { showingAll = !showingAll },
                        onResetStep = {},
                        onTapCueHitGuide = {},
                    )
                }
            }
        }

        for ((name, hint) in listOf(
            "Previous shot" to HoldHints.PREVIOUS_SHOT,
            "Next shot" to HoldHints.NEXT_SHOT,
        )) {
            hold(composeRule.onNodeWithContentDescription(name))
            assertHintShown(hint)
            release()
        }
        hold(composeRule.onNodeWithText("Step"))
        assertHintShown(HoldHints.STEP_MODE)
        release()
    }

    @Test
    fun thePocketChipsHoldTheLineOfTheirPocket() {
        composeRule.setContent {
            MaterialTheme(colorScheme = RunoutDarkColorScheme) {
                PocketSelectorStrip(
                    playablePockets = listOf(PocketId.HEAD_LEFT, PocketId.FOOT_RIGHT),
                    activePocketId = PocketId.HEAD_LEFT,
                    customPocketOverride = null,
                    onSelectPocketOverride = {},
                )
            }
        }

        hold(composeRule.onNodeWithText("Auto Pocket"))
        assertHintShown(HoldHints.AUTO_POCKET)
        release()
        hold(composeRule.onNodeWithText("Foot R"))
        assertHintShown(HoldHints.pocket(PocketId.FOOT_RIGHT))
        release()
    }

    @Test
    fun theSimpleAndProSegmentsAndTheStepperHoldTheirLines() {
        composeRule.setContent {
            MaterialTheme(colorScheme = RunoutDarkColorScheme) {
                Column {
                    SimpleProTogglePill(mode = AppDisplayMode.SIMPLE, onModeChange = {})
                    RunoutStepper(
                        onDecrease = {},
                        onIncrease = {},
                        canDecrease = true,
                        canIncrease = true,
                        decreaseLabel = "Softer",
                        increaseLabel = "Harder",
                        decreaseHint = HoldHints.STEPPER_SOFTER,
                        increaseHint = HoldHints.STEPPER_HARDER,
                    )
                }
            }
        }

        hold(composeRule.onNodeWithText("Pro"))
        assertHintShown(HoldHints.PRO_MODE)
        release()
        hold(composeRule.onNodeWithContentDescription("Harder"))
        assertHintShown(HoldHints.STEPPER_HARDER)
        release()
    }

    // ---- the Plan screen as a whole ----------------------------------------------------------------------------------

    @Test
    fun theTopBarIconsAndThePlanChipsHoldTheirLinesOnThePlanScreen() {
        val prefs = SavedSetupPreferences(
            hasCompletedSetup = true,
            gameType = GameType.NINE_BALL,
            tableSizePreset = TableSizePreset.NINE_FOOT,
            defaultPlanLength = DefaultPlanLength.TWO,
        )
        composeRule.setContent { AppContent(setupStore = AcceptedTermsStore(prefs), runoutStorage = RunoutStorage.inMemory()) }
        composeRule.waitForIdle()
        composeRule.onAllNodesWithText("Plan").onFirst().performClick()
        composeRule.waitUntil(timeoutMillis = 60_000L) {
            composeRule.onAllNodes(hasContentDescription("Next shot") and isEnabled()).fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.waitForIdle()

        for ((name, hint) in listOf(
            "Open menu" to HoldHints.OPEN_MENU,
            "Enter fullscreen table" to HoldHints.FULLSCREEN_TABLE,
            "Scan or import a table photo" to HoldHints.SCAN_PHOTO,
            "More options" to HoldHints.MORE_OPTIONS,
        )) {
            hold(composeRule.onNodeWithContentDescription(name))
            assertHintShown(hint)
            release()
        }
        hold(composeRule.onNodeWithText("Shot Options"))
        assertHintShown(HoldHints.SHOT_OPTIONS)
        release()
    }

    private class AcceptedTermsStore(private var current: SavedSetupPreferences) : SetupPreferencesStore {
        override fun load(): SavedSetupPreferences = current

        override fun save(preferences: SavedSetupPreferences) {
            current = preferences
        }

        override fun loadAcceptedTermsVersion(): String = LegalConfig.TERMS_VERSION

        override fun saveAcceptedTermsVersion(version: String) = Unit
    }
}
