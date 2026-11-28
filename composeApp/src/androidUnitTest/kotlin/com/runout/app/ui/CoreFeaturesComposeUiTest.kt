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
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertHeightIsAtLeast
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

    @get:Rule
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

        composeRule.onNodeWithText("Close").assertIsDisplayed()
        composeRule.onNodeWithText("Next ›").assertIsDisplayed()
        composeRule.onNodeWithText("‹ Back").assertIsDisplayed()

        composeRule.onNodeWithText("Next ›").performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithText("‹ Back").performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithText("Close").performClick()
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

        composeRule.onNodeWithText("Close").assertIsDisplayed()
        composeRule.onNodeWithText("Next ›").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Close").performClick()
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

    @Test
    fun photoReviewRemoveClearAllAndUndoFlowWorksEndToEnd() {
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
        composeRule.waitForIdle()

        // Step 2: Review Table -> Clear Balls -> Undo within the 5-second window restores balls cleanly
        composeRule.mainClock.autoAdvance = false
        composeRule.onNodeWithText("Clear Balls")
            .performScrollTo()
            .performClick()
        composeRule.mainClock.advanceTimeBy(300L)
        composeRule.waitForIdle()

        composeRule.onNodeWithText("Undo").assertIsDisplayed().performClick()
        composeRule.mainClock.advanceTimeBy(300L)
        composeRule.mainClock.autoAdvance = true
        composeRule.waitForIdle()

        assertTrue(
            "Undo banner should dismiss immediately after restoring balls",
            composeRule.onAllNodesWithText("Undo").fetchSemanticsNodes().isEmpty(),
        )

        // Advance to Step 3: Confirm Game
        composeRule.onNodeWithText("Next: Confirm Game")
            .performScrollTo()
            .performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithText("Suggested Game Type & Confirmation").assertIsDisplayed()
    }

    @Test
    fun photoReviewUndoBannerAutoDismissesAfterFiveSeconds() {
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
        composeRule.waitForIdle()

        composeRule.mainClock.autoAdvance = false
        composeRule.onNodeWithText("Clear Balls")
            .performScrollTo()
            .performClick()
        composeRule.mainClock.advanceTimeBy(300L)
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Undo").assertIsDisplayed()

        // After the 5-second undo window elapses, the banner auto-dismisses.
        composeRule.mainClock.advanceTimeBy(BALL_REMOVAL_UNDO_TIMEOUT_MS + 400L)
        composeRule.mainClock.autoAdvance = true
        composeRule.waitForIdle()

        assertTrue(
            "Undo banner should auto-dismiss after the 5-second timeout",
            composeRule.onAllNodesWithText("Undo").fetchSemanticsNodes().isEmpty(),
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
        composeRule.onNodeWithText("Close").assertIsDisplayed().performClick()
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
}
