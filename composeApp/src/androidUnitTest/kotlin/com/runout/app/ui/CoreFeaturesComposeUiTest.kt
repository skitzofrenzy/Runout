package com.runout.app.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertWidthIsAtLeast
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isEnabled
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.isSelected
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.down
import androidx.compose.ui.test.moveBy
import androidx.compose.ui.test.up
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.dp
import com.runout.app.App
import com.runout.app.AppContent
import com.runout.app.legal.LegalConfig
import com.runout.app.storage.NextButtonMode
import com.runout.app.storage.RunoutStorage
import com.runout.app.storage.SavedSetupPreferences
import com.runout.app.storage.SetupPreferencesStore
import com.runout.app.storage.TableSizePreset
import com.runout.app.storage.db.dto.ShotAttemptPayloads
import com.runout.engine.planner.RollingPlanState
import com.runout.engine.planner.RollingRunoutPlanner
import com.runout.engine.profile.UpdateSource
import kotlin.math.hypot
import kotlinx.coroutines.runBlocking
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import com.runout.app.legal.AboutLegalScreen
import com.runout.app.legal.LegalCopy
import com.runout.app.navigation.DrillGuideSource
import com.runout.app.planning.PlanCommand
import com.runout.app.planning.RollingPlanSession
import com.runout.app.planning.nineBallRackLayout
import com.runout.app.planning.nineBallRackRules
import com.runout.app.storage.DefaultPlanLength
import com.runout.app.navigation.DrillGuideStep
import com.runout.app.tools.TutorialsAndDrillsCatalog
import com.runout.app.version.AppVersion
import com.runout.app.version.WhatsNewScreen
import com.runout.engine.model.BallSetProfile
import com.runout.engine.model.GameType
import com.runout.engine.model.PlayerProfile
import com.runout.engine.model.TableLayout
import com.runout.engine.planner.MultiShotPlanner
import com.runout.engine.planner.RunoutPlan
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xxhdpi")
class CoreFeaturesComposeUiTest {

    @get:Rule(order = 0)
    val settleBackgroundWork = SettleBackgroundWorkRule()

    @get:Rule(order = 1)
    val composeRule = createComposeRule()

    private fun samplePlannedLayout(): Pair<TableLayout, RunoutPlan> {
        val scenario = SampleLayouts.all.first()
        val plan = MultiShotPlanner.planRunout(
            layout = scenario.layout,
            rulesState = scenario.rulesState,
            playerProfile = PlayerProfile(),
            horizonShots = 2,
        ).first()
        return scenario.layout to plan
    }

    @Test
    fun pathPhysicsButtonOpensCalloutStepsThroughWaypointsAndClosesWithoutCrashing() {
        val (layout, plan) = samplePlannedLayout()
        assertTrue(
            "Sample runout plan must have at least one step to exercise the path physics callout",
            plan.steps.isNotEmpty(),
        )

        composeRule.setContent {
            MaterialTheme(colorScheme = RunoutDarkColorScheme) {
                Box(modifier = Modifier.width(390.dp).height(240.dp)) {
                    PoolTableCanvas(
                        layout = layout,
                        selectedShot = null,
                        activeRunoutPlan = plan,
                        focusedStepIndex = 0,
                        modifier = Modifier.fillMaxSize(),
                    )
                }
            }
        }

        composeRule.onNodeWithText("ⓘ Path physics").assertIsDisplayed().performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithContentDescription("Close").assertIsDisplayed()
        composeRule.onNodeWithText("Next ›").assertIsDisplayed()
        composeRule.onNodeWithText("‹ Back").assertIsDisplayed()

        composeRule.onNodeWithText("Next ›").performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithText("‹ Back").performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithContentDescription("Close").performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithText("ⓘ Path physics").assertIsDisplayed()
    }

    @Test
    fun pathPhysicsCalloutFitsCompactAndTightTableCanvasesWithoutCrashing() {
        val (layout, plan) = samplePlannedLayout()

        composeRule.setContent {
            MaterialTheme(colorScheme = RunoutDarkColorScheme) {
                // Tight height forces placeCallout into candidate shrinking / docking branches.
                Box(modifier = Modifier.width(300.dp).height(155.dp)) {
                    PoolTableCanvas(
                        layout = layout,
                        selectedShot = null,
                        activeRunoutPlan = plan,
                        focusedStepIndex = 0,
                        displayMode = AppDisplayMode.PRO,
                        modifier = Modifier.fillMaxSize(),
                    )
                }
            }
        }

        composeRule.onNodeWithText("ⓘ Path physics").assertIsDisplayed().performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithContentDescription("Close").assertIsDisplayed()
        composeRule.onNodeWithText("Next ›").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithContentDescription("Close").performClick()
        composeRule.waitForIdle()
    }

    @Test
    fun tableZoomControlsAndFullscreenToggleRespondCleanly() {
        val (layout, plan) = samplePlannedLayout()
        var fullscreenToggled = false

        composeRule.setContent {
            MaterialTheme(colorScheme = RunoutDarkColorScheme) {
                Box(modifier = Modifier.width(390.dp).height(240.dp)) {
                    PoolTableCanvas(
                        layout = layout,
                        selectedShot = null,
                        activeRunoutPlan = plan,
                        focusedStepIndex = 0,
                        onToggleFullscreen = { fullscreenToggled = true },
                        modifier = Modifier.fillMaxSize(),
                    )
                }
            }
        }

        composeRule.onNodeWithText("+").assertIsDisplayed().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("1.5x").assertIsDisplayed()

        composeRule.onNodeWithText("−").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("1.0x").assertIsDisplayed()

        composeRule.onNodeWithContentDescription("Enter fullscreen").performClick()
        composeRule.waitForIdle()
        assertTrue(fullscreenToggled)
    }

    /** The photo review's balls are laid out away from the main thread: waits until the table view shows them. */
    private fun waitForTheBallTable() {
        composeRule.waitUntil(timeoutMillis = 60_000L) {
            composeRule.onAllNodes(hasText("Your table (", substring = true)).fetchSemanticsNodes().isNotEmpty()
        }
    }

    private fun showPhotoReviewOfTheFirstSample() {
        composeRule.setContent {
            MaterialTheme(colorScheme = RunoutDarkColorScheme) {
                PhotoCaptureAndConfirmScreen(
                    ballSet = BallSetProfile.standardPool(),
                    lastPlayedGameType = GameType.NINE_BALL,
                    onConfirmScannedLayout = { _, _, _, _ -> },
                )
            }
        }
        composeRule.onNodeWithText("No table nearby? Try a built-in sample photo")
            .performScrollTo()
            .performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("9-ft 9-Ball (Foot-End Angled)")
            .performScrollTo()
            .performClick()
        waitForTheBallTable()
    }

    @Test
    fun photoReviewClearAllAndUndoFlowWorksEndToEnd() {
        showPhotoReviewOfTheFirstSample()

        // Step 2: Clear balls takes every ball off, and Undo in the history bar puts them back.
        composeRule.onNodeWithTag(PHOTO_UNDO_TAG).assertIsNotEnabled()
        composeRule.onNodeWithText(CLEAR_BALLS_TEXT).performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNode(hasText("Cleared", substring = true)).assertExists()
        composeRule.onNodeWithText("Your table (0 balls)").assertExists()

        composeRule.onNodeWithTag(PHOTO_UNDO_TAG).performScrollTo().assertIsEnabled().performClick()
        composeRule.waitForIdle()
        assertTrue(
            "Undo puts the cleared balls back",
            composeRule.onAllNodesWithText("Your table (0 balls)").fetchSemanticsNodes().isEmpty(),
        )

        // Advance to Step 3: Confirm Game
        composeRule.onNodeWithText("Next: Confirm Game")
            .performScrollTo()
            .performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithText("Suggested Game Type & Confirmation").assertIsDisplayed()
    }

    @Test
    fun photoReviewUndoStaysAvailableAndNoTimedBannerAppears() {
        showPhotoReviewOfTheFirstSample()

        composeRule.mainClock.autoAdvance = false
        composeRule.onNodeWithText(CLEAR_BALLS_TEXT).performScrollTo().performClick()
        composeRule.mainClock.advanceTimeBy(300L)
        composeRule.waitForIdle()
        // Undo is the history bar's, not a banner that goes away: it is still there after the old five-second window.
        composeRule.mainClock.advanceTimeBy(6_400L)
        composeRule.mainClock.autoAdvance = true
        composeRule.waitForIdle()

        composeRule.onNodeWithTag(PHOTO_UNDO_TAG).performScrollTo().assertIsEnabled()
        assertTrue(
            "The removal banner is gone",
            composeRule.onAllNodesWithText("recent removals available to undo", substring = true).fetchSemanticsNodes().isEmpty(),
        )
    }

    @Test
    fun drillGuideFromADrillWithASamplePhotoReachesTheGuideAndTogglesTheRuler() {
        val drill = TutorialsAndDrillsCatalog.allDrills().first { it.id == "drill-stop-shot" }
        val target = checkNotNull(resolveDrillGuideTarget(DrillGuideSource.Drill(drill.id), listOf(drill), null))
        val state = DrillGuideState()
        composeRule.setContent {
            MaterialTheme(colorScheme = RunoutDarkColorScheme) {
                DrillGuideScreen(
                    target = target,
                    state = state,
                    ballSet = BallSetProfile.standardPool(),
                    displayMode = AppDisplayMode.SIMPLE,
                )
            }
        }

        // Step 1: no photo yet; the sample photo is tucked away.
        composeRule.onNodeWithText("Step 1 of 3 • Choose a Photo").assertIsDisplayed()
        composeRule.onNodeWithText("Take photo").assertIsDisplayed()
        composeRule.onNodeWithText("No table nearby? Try a built-in sample photo")
            .performScrollTo()
            .performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("9-ft 9-Ball (Foot-End Angled)")
            .performScrollTo()
            .performClick()

        // Step 2: the sample is analysed off the main thread, then the corners are shown.
        composeRule.waitUntil(timeoutMillis = 90_000L) { state.step == DrillGuideStep.CORNERS }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Step 2 of 3 • Set the Corners").assertIsDisplayed()
        composeRule.onNodeWithText("Find table").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("Tap corners").performScrollTo().assertIsDisplayed()

        // Tap mode asks for the corners one by one and Undo is there.
        composeRule.onNodeWithText("Tap corners").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Tap the corner of the cushions at the near-left pocket").assertIsDisplayed()
        composeRule.onNodeWithText("Undo").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("Cancel").performScrollTo().performClick()
        composeRule.waitForIdle()

        // Step 3: Balls and Aim are on in Simple; the ruler switches on and off.
        composeRule.onNodeWithText("Next: Guide").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Step 3 of 3 • Place the Balls").assertIsDisplayed()
        composeRule.onNodeWithText("Balls").assertIsSelected()
        composeRule.onNodeWithText("Aim").assertIsSelected()
        composeRule.onNodeWithText("Diamonds").assertIsNotSelected()
        composeRule.onNodeWithText("Ruler").assertIsNotSelected()
        composeRule.onNodeWithText("Ruler").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Ruler").assertIsSelected()
        composeRule.onNodeWithText("Ruler").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Ruler").assertIsNotSelected()

        // Adjust corners returns to step 2; Back there returns to step 1 and drops the photo.
        composeRule.onNodeWithText("Adjust corners").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Step 2 of 3 • Set the Corners").assertIsDisplayed()
        composeRule.onNodeWithText("Back").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Step 1 of 3 • Choose a Photo").assertIsDisplayed()
        assertTrue("The photo is dropped when the guide steps back to the photo step", state.photo == null)
    }

    @Test
    fun whatsNewAndAboutLegalScreensRenderInstalledVersion() {
        var openedWhatsNew = false
        composeRule.setContent {
            MaterialTheme(colorScheme = RunoutDarkColorScheme) {
                AboutLegalScreen(
                    onOpenDocument = {},
                    onOpenWhatsNew = { openedWhatsNew = true },
                )
            }
        }

        composeRule.onNodeWithText(
            "Version ${AppVersion.versionName} (Build ${AppVersion.versionCode})",
        ).assertIsDisplayed()
        composeRule.onNodeWithText("What's New").performClick()
        assertTrue(openedWhatsNew)
    }

    @Test
    fun whatsNewScreenRendersVersionHeaderAndReleaseEntries() {
        composeRule.setContent {
            MaterialTheme(colorScheme = RunoutDarkColorScheme) {
                WhatsNewScreen()
            }
        }

        composeRule.onNodeWithText("Runout v${AppVersion.versionName}").assertIsDisplayed()
        composeRule.onNodeWithText("Build ${AppVersion.versionCode}").assertIsDisplayed()
    }

    private fun newPlanSession(): RollingPlanSession = RollingPlanSession()

    @Test
    fun defaultsFullRackGrowsThePlanPastFiveStepsOnANineBallRack() {
        val layout = nineBallRackLayout()
        val isShotChip = SemanticsMatcher("a step chip in the strip") { node ->
            node.config.getOrNull(SemanticsProperties.ContentDescription)?.any { it.startsWith("Shot ") } == true
        }
        composeRule.setContent {
            MaterialTheme(colorScheme = RunoutDarkColorScheme) {
                val session = remember { newPlanSession() }
                var length by remember { mutableStateOf(DefaultPlanLength.THREE) }
                LaunchedEffect(session) { session.run() }
                LaunchedEffect(length) {
                    session.submit(
                        PlanCommand.Restart(
                            layout = layout,
                            rules = nineBallRackRules,
                            profile = PlayerProfile(),
                            horizon = length.option.horizonShots,
                            deepAnalysis = length.option.deepAnalysis,
                            fullRack = length.option.fullRack,
                        ),
                    )
                }
                Column(modifier = Modifier.width(384.dp)) {
                    DefaultsScreen(
                        planLength = length,
                        onPlanLengthChange = { length = it },
                        modifier = Modifier.height(260.dp),
                    )
                    StepPlaybackControlBar(
                        rollingPlan = session.state,
                        selectedShot = null,
                        ballSetProfile = BallSetProfile.standardPool(),
                        tableSpec = layout.table,
                        showAllStepsOverlay = false,
                        isPlanning = session.isBusy,
                        onPrevStep = {},
                        onNextStep = {},
                        onToggleAllSteps = {},
                        onResetStep = {},
                    )
                }
            }
        }

        // Three shots to start with.
        composeRule.waitUntil(timeoutMillis = 60_000L) {
            composeRule.onAllNodes(isShotChip).fetchSemanticsNodes().isNotEmpty()
        }
        assertTrue(composeRule.onAllNodes(isShotChip).fetchSemanticsNodes().size <= 3)
        composeRule.onNodeWithText("Full rack").assertIsNotSelected()

        composeRule.onNodeWithText("Full rack").performClick()
        composeRule.onNodeWithText("Full rack").assertIsSelected()
        composeRule.waitUntil(timeoutMillis = 120_000L) {
            composeRule.onAllNodes(isShotChip).fetchSemanticsNodes().size > 5
        }
        // The line under the strip goes away once the whole rack is planned.
        composeRule.waitUntil(timeoutMillis = 120_000L) {
            composeRule.onAllNodesWithText("Planning the rest of the rack…").fetchSemanticsNodes().isEmpty()
        }
        assertTrue(composeRule.onAllNodes(isShotChip).fetchSemanticsNodes().size > 5)
    }

    @Test
    fun defaultsPlanLengthSegmentsFitA384dpScreenAndMeetTheTouchTargetSize() {
        composeRule.setContent {
            MaterialTheme(colorScheme = RunoutDarkColorScheme) {
                var length by remember { mutableStateOf(DefaultPlanLength.THREE) }
                Box(modifier = Modifier.width(384.dp).height(300.dp)) {
                    DefaultsScreen(planLength = length, onPlanLengthChange = { length = it })
                }
            }
        }
        composeRule.onNodeWithText("Plan length").assertIsDisplayed()
        composeRule.onNodeWithText("3").assertIsSelected()
        for (label in listOf("1", "2", "3", "5", "Full rack")) {
            composeRule.onNodeWithText(label).assertIsDisplayed().assertHeightIsAtLeast(48.dp)
        }
        composeRule.onNodeWithText("5").performClick()
        composeRule.onNodeWithText("5").assertIsSelected()
        composeRule.onNodeWithText("3").assertIsNotSelected()
    }

    @Test
    fun fullAppSmokeFlowNavigatesCoreTabsAndOpensPathPhysicsWithoutCrashing() {
        composeRule.setContent {
            App()
        }
        composeRule.waitForIdle()

        // Accept first-run notice when shown on a clean install.
        if (composeRule.onAllNodesWithText(LegalCopy.ACK_AGREE_BUTTON).fetchSemanticsNodes().isNotEmpty()) {
            composeRule.onNodeWithText(LegalCopy.ACK_AGREE_BUTTON)
                .performScrollTo()
                .performClick()
            composeRule.waitForIdle()
        }

        // Skip onboarding wizard when shown on a clean install.
        if (composeRule.onAllNodesWithText("Skip").fetchSemanticsNodes().isNotEmpty()) {
            composeRule.onNodeWithText("Skip").performClick()
            composeRule.waitForIdle()
        }

        // Open Plan tab, wait for async runout planning, trigger Path physics callout, step, close.
        composeRule.onAllNodesWithText("Plan").onFirst().performClick()
        composeRule.waitUntil(timeoutMillis = 15_000L) {
            composeRule.onAllNodesWithText("ⓘ Path physics").fetchSemanticsNodes().isNotEmpty()
        }

        composeRule.onNodeWithText("ⓘ Path physics").assertIsDisplayed().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithContentDescription("Close").assertIsDisplayed().performClick()
        composeRule.waitForIdle()

        // Switch across Learn and Rules tabs to verify they render cleanly.
        composeRule.onAllNodesWithText("Learn").onFirst().performClick()
        composeRule.waitForIdle()
        composeRule.onAllNodesWithText("Rules").onFirst().performClick()
        composeRule.waitForIdle()

        // Return to Plan and open Shot Options sheet to verify modal sheets render cleanly.
        composeRule.onAllNodesWithText("Plan").onFirst().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Shot Options").performScrollTo().performClick()
        composeRule.waitForIdle()
    }

    // ---- Played: update the table after a shot ----------------------------------------------------------------

    private fun playedPrefs(mode: NextButtonMode = NextButtonMode.RECORD, tipSeen: Boolean = false) = SavedSetupPreferences(
        hasCompletedSetup = true,
        gameType = GameType.NINE_BALL,
        tableSizePreset = TableSizePreset.NINE_FOOT,
        defaultPlanLength = DefaultPlanLength.TWO,
        nextButtonMode = mode,
        playedTipSeen = tipSeen,
    )

    private fun launchApp(store: MemorySetupStore, storage: RunoutStorage) {
        composeRule.setContent { AppContent(setupStore = store, runoutStorage = storage) }
        composeRule.waitForIdle()
        composeRule.onAllNodesWithText("Plan").onFirst().performClick()
    }

    private fun waitForEnabled(text: String) {
        composeRule.waitUntil(timeoutMillis = 60_000L) {
            composeRule.onAllNodes(hasText(text) and isEnabled()).fetchSemanticsNodes().isNotEmpty()
        }
    }

    private fun waitForText(text: String, substring: Boolean = false) {
        composeRule.waitUntil(timeoutMillis = 60_000L) {
            composeRule.onAllNodes(hasText(text, substring = substring)).fetchSemanticsNodes().isNotEmpty()
        }
    }

    /**
     * Clicks [text] in the bottom sheet through its click action: Robolectric delivers injected touches to the activity
     * window, not to the sheet's own dialog window, so a touch click on a sheet control never arrives.
     */
    private fun clickInSheet(text: String) {
        composeRule.onNodeWithText(text).performSemanticsAction(SemanticsActions.OnClick)
        composeRule.waitForIdle()
    }

    private fun waitForNoText(text: String) {
        composeRule.waitUntil(timeoutMillis = 60_000L) {
            composeRule.onAllNodesWithText(text).fetchSemanticsNodes().isEmpty()
        }
    }

    /** The plan the app starts from for [playedPrefs]: the same table, rules, player and plan length. */
    private fun startingPlan(prefs: SavedSetupPreferences): RollingPlanState {
        val scenario = SampleLayouts.all.first { it.rulesState.gameType == prefs.gameType }
        return RollingRunoutPlanner.start(
            layout = SampleLayouts.resizeTableLayout(scenario.layout, prefs.tableSizePreset.toTableSpec()),
            rules = prefs.toRulesState(),
            profile = prefs.toPlayerProfile(),
            horizon = prefs.toPlanningHorizon().horizonShots,
        )
    }

    private fun storedRecords(storage: RunoutStorage) =
        runBlocking { storage.shotHistory.all() }.map { ShotAttemptPayloads.decode(it.payloadJson) }

    @Test
    fun playedFlowRecordsTheShotAndPlansAgainFromTheTableThePlayerLeft() {
        val prefs = playedPrefs()
        val store = MemorySetupStore(prefs)
        val storage = RunoutStorage.inMemory()
        val plan = startingPlan(prefs)
        val firstStep = assertNotNull(plan.focusStep)
        val plannedRest = assertNotNull(firstStep.resultingLayout?.cueBall()).position
        launchApp(store, storage)

        // RECORD mode: the bar offers Played, with the one-time tip under it.
        waitForEnabled("Played ›")
        composeRule.onNodeWithText("Played ›").assertIsDisplayed().assertHeightIsAtLeast(48.dp).assertWidthIsAtLeast(48.dp)
        composeRule.onNodeWithText(PLAYED_TIP_TEXT).assertIsDisplayed()
        assertTrue(composeRule.onAllNodes(hasContentDescription("Next shot")).fetchSemanticsNodes().isEmpty())
        composeRule.onNodeWithText("Played ›").performClick()

        // The sheet: Move balls and Take a photo wait for Made or Missed.
        waitForText("Did it drop?")
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Move balls on table").assertIsNotEnabled()
        composeRule.onNodeWithText("Take a photo").assertIsNotEnabled()
        composeRule.onNodeWithText("Skip, don't record").assertIsDisplayed()
        composeRule.onNodeWithText(tableUpdateTitle(firstStep)).assertIsDisplayed()
        clickInSheet("Made")
        composeRule.onNodeWithText("Made").assertIsSelected()
        composeRule.onNodeWithText("Move balls on table").assertIsEnabled()
        clickInSheet("Move balls on table")

        // Update mode: the banner, no plan; the cue ball sits at the planned rest and can be dragged.
        waitForText(TABLE_UPDATE_BANNER_TEXT)
        composeRule.onNodeWithText("Cancel").assertHeightIsAtLeast(48.dp)
        composeRule.onNodeWithText("Done").assertHeightIsAtLeast(48.dp)
        val canvas = composeRule.onNodeWithTag(POOL_TABLE_CANVAS_TAG)
        val geometry = canvas.fetchSemanticsNode().planTableGeometry(plan.baseLayout.table)
        val cueOnScreen = geometry.toCanvasOffset(plannedRest)
        canvas.performTouchInput {
            down(cueOnScreen)
            moveBy(Offset(30f, 0f))
            moveBy(Offset(30f, 20f))
            moveBy(Offset(30f, 20f))
            up()
        }
        composeRule.waitForIdle()
        // Nothing is recorded until Done.
        assertEquals(0, runBlocking { storage.shotHistory.count() })

        composeRule.onNodeWithText("Done").performClick()
        composeRule.waitUntil(timeoutMillis = 30_000L) { runBlocking { storage.shotHistory.count() } == 1 }
        waitForText("Shot recorded")
        waitForNoText(TABLE_UPDATE_BANNER_TEXT)

        val record = storedRecords(storage).single()
        assertEquals(UpdateSource.DRAG, record.source)
        assertEquals(true, record.made)
        assertEquals(GameType.NINE_BALL, record.gameType)
        assertEquals(firstStep.targetBall.number, record.planned.targetBall)
        val actual = assertNotNull(record.outcome.actualCueRest)
        val movedBy = hypot(actual.x - plannedRest.x, actual.y - plannedRest.y)
        assertTrue("the dragged cue ball is recorded where it was left ($movedBy m from the plan)", movedBy in 0.03..0.5)
        assertNull(record.outcome.layoutAfter?.spotOf(firstStep.targetBall.number))
        assertTrue(store.saved.last().playedTipSeen)

        // The plan starts again from the real table: the next shot is for the next ball, numbered from 1.
        waitForEnabled("Played ›")
        assertTrue(composeRule.onAllNodesWithText(PLAYED_TIP_TEXT).fetchSemanticsNodes().isEmpty())
        composeRule.onNodeWithText("Played ›").performClick()
        waitForText("Did it drop?")
        val secondTarget = firstStep.targetBall.number + 1
        waitForText("Shot 1 · #$secondTarget into", substring = true)
    }

    @Test
    fun playedCancelRecordsNothingAndSkipIsExactlyTodaysNext() {
        val prefs = playedPrefs(tipSeen = true)
        val storage = RunoutStorage.inMemory()
        val firstStep = assertNotNull(startingPlan(prefs).focusStep)
        launchApp(MemorySetupStore(prefs), storage)

        waitForEnabled("Played ›")
        assertTrue(composeRule.onAllNodesWithText(PLAYED_TIP_TEXT).fetchSemanticsNodes().isEmpty())
        composeRule.onNodeWithText("Played ›").performClick()
        waitForText("Did it drop?")
        clickInSheet("Missed")
        // The reasons are optional and appear under Missed only.
        for (label in listOf("Thin", "Thick", "Soft", "Hard", "Rattled")) {
            composeRule.onNodeWithText(label).assertIsDisplayed().assertHeightIsAtLeast(48.dp)
        }
        clickInSheet("Thin")
        composeRule.onNodeWithText("Thin").assertIsSelected()
        clickInSheet("Move balls on table")
        waitForText(TABLE_UPDATE_BANNER_TEXT)

        // Cancel: the table and the plan are as before, and nothing was recorded.
        composeRule.onNodeWithText("Cancel").performClick()
        waitForNoText(TABLE_UPDATE_BANNER_TEXT)
        composeRule.waitForIdle()
        assertEquals(0, runBlocking { storage.shotHistory.count() })
        waitForEnabled("Played ›")
        composeRule.onNodeWithText("Played ›").performClick()
        waitForText("Did it drop?")
        composeRule.onNodeWithText(tableUpdateTitle(firstStep)).assertIsDisplayed()

        // Skip: the planned outcome is accepted like Next, the plan moves to the second shot, nothing is recorded.
        clickInSheet("Skip, don't record")
        waitForNoText("Did it drop?")
        waitForText("Shot 2 · ", substring = true)
        assertEquals(0, runBlocking { storage.shotHistory.count() })
        // Only the fact that a shot was skipped is kept, as a count; Cancel counted nothing.
        composeRule.waitUntil(timeoutMillis = 60_000L) { runBlocking { storage.ratingState.skippedShots() } == 1 }
        assertEquals(1, runBlocking { storage.ratingState.skippedShots() })
    }

    /** Opens the built-in sample photo on the scan screen that the sheet's Take a photo opened. */
    private fun openSamplePhotoInTheScan() {
        composeRule.onNodeWithText("No table nearby? Try a built-in sample photo").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("9-ft 9-Ball (Foot-End Angled)").performScrollTo().performClick()
        composeRule.waitForIdle()
    }

    /** Taps "It was potted" for every expected ball the photo did not show. */
    private fun settleEveryMissingBallAsPotted() {
        val count = composeRule.onAllNodesWithText(POTTED_MISSING_BALL_TEXT).fetchSemanticsNodes().size
        for (index in 0 until count) {
            composeRule.onAllNodesWithText(POTTED_MISSING_BALL_TEXT)[index].performScrollTo().performClick()
            composeRule.waitForIdle()
        }
    }

    @Test
    fun playedPhotoUpdateRecordsThePhotoSourceAndPlansAgainFromThePhotographedTable() {
        val prefs = playedPrefs(tipSeen = true)
        val storage = RunoutStorage.inMemory()
        val firstStep = assertNotNull(startingPlan(prefs).focusStep)
        launchApp(MemorySetupStore(prefs), storage)

        waitForEnabled("Played ›")
        composeRule.onNodeWithText("Played ›").performClick()
        waitForText("Did it drop?")
        clickInSheet("Made")
        clickInSheet("Take a photo")

        // The scan opens in update mode: two steps, no game step, nothing recorded yet.
        waitForText("Step 1 of 2", substring = true)
        composeRule.onNodeWithText("Update the Table").assertIsDisplayed()
        assertTrue(composeRule.onAllNodesWithText("Step 1 of 3", substring = true).fetchSemanticsNodes().isEmpty())
        openSamplePhotoInTheScan()
        composeRule.onNodeWithText("Step 2 of 2", substring = true).assertIsDisplayed()
        composeRule.onNodeWithText("Step 2 of 2 • $UPDATE_CHECK_TITLE").assertIsDisplayed()
        assertTrue(composeRule.onAllNodesWithText("Next: Confirm Game").fetchSemanticsNodes().isEmpty())
        assertEquals(0, runBlocking { storage.shotHistory.count() })

        // Any expected ball the sample photo does not show needs an answer before the table can be used.
        if (composeRule.onAllNodesWithText(MISSING_BALL_QUESTION, substring = true).fetchSemanticsNodes().isNotEmpty()) {
            composeRule.onNodeWithText(USE_THIS_TABLE_TEXT).performScrollTo().assertIsNotEnabled()
        }
        settleEveryMissingBallAsPotted()
        composeRule.onNodeWithText(USE_THIS_TABLE_TEXT).performScrollTo().assertIsEnabled().assertHeightIsAtLeast(48.dp)
        composeRule.onNodeWithText(USE_THIS_TABLE_TEXT).performClick()

        composeRule.waitUntil(timeoutMillis = 30_000L) { runBlocking { storage.shotHistory.count() } == 1 }
        waitForText("Shot recorded")
        val record = storedRecords(storage).single()
        assertEquals(UpdateSource.PHOTO, record.source)
        assertEquals(true, record.made)
        assertEquals(firstStep.targetBall.number, record.planned.targetBall)
        assertTrue(record.outcome.layoutAfter != null)

        // Back on the Plan tab, planning again from the photographed table.
        waitForNoText(TABLE_UPDATE_BANNER_TEXT)
        waitForEnabled("Played ›")
    }

    @Test
    fun leavingThePhotoUpdateWithBackRecordsNothingAndLeavesThePlanAsItWas() {
        val prefs = playedPrefs(tipSeen = true)
        val storage = RunoutStorage.inMemory()
        val firstStep = assertNotNull(startingPlan(prefs).focusStep)
        launchApp(MemorySetupStore(prefs), storage)

        waitForEnabled("Played ›")
        composeRule.onNodeWithText("Played ›").performClick()
        waitForText("Did it drop?")
        clickInSheet("Missed")
        clickInSheet("Take a photo")
        waitForText("Step 1 of 2", substring = true)

        composeRule.onNodeWithContentDescription("Back").performClick()
        waitForNoText("Step 1 of 2")
        composeRule.waitForIdle()

        assertEquals(0, runBlocking { storage.shotHistory.count() })
        assertTrue(composeRule.onAllNodesWithText(TABLE_UPDATE_BANNER_TEXT).fetchSemanticsNodes().isEmpty())
        waitForEnabled("Played ›")
        composeRule.onNodeWithText("Played ›").performClick()
        waitForText("Did it drop?")
        composeRule.onNodeWithText(tableUpdateTitle(firstStep)).assertIsDisplayed()
    }

    @Test
    fun previewModeKeepsNextAndNeverOffersPlayed() {
        val storage = RunoutStorage.inMemory()
        launchApp(MemorySetupStore(playedPrefs(mode = NextButtonMode.PREVIEW)), storage)

        composeRule.waitUntil(timeoutMillis = 60_000L) {
            composeRule.onAllNodes(hasContentDescription("Next shot") and isEnabled()).fetchSemanticsNodes().isNotEmpty()
        }
        assertTrue(composeRule.onAllNodesWithText("Played ›").fetchSemanticsNodes().isEmpty())
        assertTrue(composeRule.onAllNodesWithText(PLAYED_TIP_TEXT).fetchSemanticsNodes().isEmpty())
        composeRule.onNode(hasContentDescription("Next shot")).performClick()
        waitForText("Shot 2 · ", substring = true)
        assertTrue(composeRule.onAllNodesWithText("Did it drop?").fetchSemanticsNodes().isEmpty())
        assertEquals(0, runBlocking { storage.shotHistory.count() })
    }

    @Test
    fun playedControlsFitA384dpScreenWithTouchTargetsOfAtLeast48dp() {
        val layout = nineBallRackLayout()
        val step = assertNotNull(
            RollingRunoutPlanner.start(layout, nineBallRackRules, PlayerProfile(), horizon = 3).focusStep,
        )
        composeRule.setContent {
            MaterialTheme(colorScheme = RunoutDarkColorScheme) {
                val session = remember { newPlanSession() }
                LaunchedEffect(session) { session.run() }
                LaunchedEffect(session) {
                    session.submit(PlanCommand.Restart(layout, nineBallRackRules, PlayerProfile(), 3, false))
                }
                var made by remember { mutableStateOf<Boolean?>(false) }
                Column(modifier = Modifier.width(384.dp)) {
                    TableUpdateBanner(ui = TableUpdateUi(onCancel = {}, onDone = {}))
                    StepPlaybackControlBar(
                        rollingPlan = session.state,
                        selectedShot = null,
                        ballSetProfile = BallSetProfile.standardPool(),
                        tableSpec = layout.table,
                        showAllStepsOverlay = false,
                        isPlanning = session.isBusy,
                        onPrevStep = {},
                        onNextStep = {},
                        onToggleAllSteps = {},
                        onResetStep = {},
                        onPlayed = {},
                        showPlayedTip = true,
                    )
                    TableUpdateSheetContent(
                        title = tableUpdateTitle(step),
                        made = made,
                        missReason = null,
                        onMadeChange = { made = it },
                        onMissReasonChange = {},
                        onMoveBalls = {},
                        onSkip = {},
                        onTakePhoto = {},
                        onTableFeedback = {},
                    )
                }
            }
        }
        waitForEnabled("Played ›")
        composeRule.onNodeWithText("Played ›").assertIsDisplayed().assertHeightIsAtLeast(48.dp).assertWidthIsAtLeast(48.dp)
        composeRule.onNodeWithText(PLAYED_TIP_TEXT).assertIsDisplayed()
        composeRule.onNodeWithText(TABLE_UPDATE_BANNER_TEXT).assertIsDisplayed()
        for (label in listOf("Cancel", "Done")) {
            composeRule.onNodeWithText(label).assertIsDisplayed().assertHeightIsAtLeast(48.dp).assertWidthIsAtLeast(48.dp)
        }
        for (label in listOf("Made", "Missed", "Thin", "Thick", "Soft", "Hard", "Rattled", "Move balls on table", "Take a photo")) {
            composeRule.onNodeWithText(label).performScrollTo().assertIsDisplayed().assertHeightIsAtLeast(48.dp)
        }
        composeRule.onNodeWithText("Skip, don't record").performScrollTo().assertIsDisplayed().assertHeightIsAtLeast(48.dp)
        composeRule.onNodeWithText("Table feels off? Tell Runout how it plays").performScrollTo().assertIsDisplayed()
            .assertHeightIsAtLeast(48.dp)
    }

    @Test
    fun defaultsOffersTheNextButtonModeAndAConfirmedDeleteOfTheShotHistory() {
        var mode by mutableStateOf(NextButtonMode.PREVIEW)
        var deleted = 0
        composeRule.setContent {
            MaterialTheme(colorScheme = RunoutDarkColorScheme) {
                Box(modifier = Modifier.width(384.dp).height(700.dp)) {
                    DefaultsScreen(
                        planLength = DefaultPlanLength.THREE,
                        onPlanLengthChange = {},
                        nextButtonMode = mode,
                        onNextButtonModeChange = { mode = it },
                        onDeleteShotHistory = { deleted += 1 },
                    )
                }
            }
        }
        composeRule.onNodeWithText("Preview the plan").assertIsDisplayed().assertHeightIsAtLeast(48.dp)
        composeRule.onNodeWithText("Record what I played").assertIsDisplayed().assertHeightIsAtLeast(48.dp).performClick()
        composeRule.waitForIdle()
        assertEquals(NextButtonMode.RECORD, mode)

        composeRule.onNodeWithText("Delete my shot history …").performScrollTo().assertHeightIsAtLeast(48.dp).performClick()
        composeRule.onNodeWithText("Delete all recorded shots and table notes?").assertIsDisplayed()
        composeRule.onNodeWithText("Keep").assertHeightIsAtLeast(48.dp).performClick()
        composeRule.waitForIdle()
        assertEquals(0, deleted)
        assertTrue(composeRule.onAllNodesWithText("Delete all recorded shots and table notes?").fetchSemanticsNodes().isEmpty())

        composeRule.onNodeWithText("Delete my shot history …").performClick()
        composeRule.onNodeWithText("Delete").assertHeightIsAtLeast(48.dp).performClick()
        composeRule.waitForIdle()
        assertEquals(1, deleted)
    }
}

/** Setup preferences held in memory; every save is kept, and the terms are already accepted. */
private class MemorySetupStore(initial: SavedSetupPreferences) : SetupPreferencesStore {
    val saved = mutableListOf(initial)

    override fun load(): SavedSetupPreferences = saved.last()

    override fun save(preferences: SavedSetupPreferences) {
        saved += preferences
    }

    override fun loadAcceptedTermsVersion(): String = LegalConfig.TERMS_VERSION

    override fun saveAcceptedTermsVersion(version: String) = Unit
}
