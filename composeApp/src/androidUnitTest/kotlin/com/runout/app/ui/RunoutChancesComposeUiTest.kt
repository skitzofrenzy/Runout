package com.runout.app.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.unit.dp
import com.runout.app.AppContent
import com.runout.app.FallbackAdviceCard
import com.runout.app.RunoutSimulationCard
import com.runout.app.SIMULATE_RACKS_LABEL
import com.runout.app.SIMULATION_CANCEL_LABEL
import com.runout.app.legal.LegalConfig
import com.runout.app.planning.RunoutSimulationSession
import com.runout.app.planning.RunoutSimulationState
import com.runout.app.storage.DefaultPlanLength
import com.runout.app.storage.NextButtonMode
import com.runout.app.storage.RunoutStorage
import com.runout.app.storage.SavedSetupPreferences
import com.runout.app.storage.SetupPreferencesStore
import com.runout.app.storage.TableSizePreset
import com.runout.engine.model.BallSetProfile
import com.runout.engine.model.GameType
import com.runout.engine.model.PlayerProfile
import com.runout.engine.model.TableSpec
import com.runout.engine.physics.TipOffset
import com.runout.engine.planner.FallbackAdvice
import com.runout.engine.planner.FallbackKind
import com.runout.engine.planner.RollingRunoutPlanner
import com.runout.engine.planner.RunoutEstimate
import com.runout.engine.planner.SafetySuccess
import com.runout.engine.planner.SimulatedRunout
import java.util.concurrent.CountDownLatch
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.coroutines.Dispatchers
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The run-out and safety chances on the Plan screens, their Defaults switches, and the Pro simulation. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xxhdpi")
class RunoutChancesComposeUiTest {

    @get:Rule(order = 0)
    val settleBackgroundWork = SettleBackgroundWorkRule()

    @get:Rule(order = 1)
    val composeRule = createComposeRule()

    private val scenario = SampleLayouts.all.first()
    private val table = TableSpec.nineFootPool()

    private fun estimate(positionAware: Double, shots: Int, wholeRack: Boolean) = RunoutEstimate(
        nominal = positionAware,
        positionAware = positionAware,
        perStep = List(shots) { 1.0 },
        coversWholeRack = wholeRack,
    )

    private fun safetyAdvice(success: SafetySuccess? = SafetySuccess(0.41, 0.78, 32)) = FallbackAdvice(
        kind = FallbackKind.SAFETY,
        targetBallNumbers = listOf(1),
        pocketId = null,
        lines = emptyList(),
        cushionPoint = null,
        speedUnits = 4.5,
        tip = TipOffset(),
        outcomeProbability = 0.98,
        reason = "Ball #1 has no pot: hit it softly and leave your opponent no direct pot (98% chance).",
        safetySuccess = success,
    )

    /** Every text on screen, merged the way a person reads it. */
    private fun allTexts(): List<String> = composeRule.onAllNodes(hasText("", substring = true)).fetchSemanticsNodes()
        .mapNotNull { node -> node.config.getOrNull(SemanticsProperties.Text)?.joinToString(" ") { it.text } }

    private fun percentFigures(texts: List<String>): Int = texts.sumOf { PERCENT.findAll(it).count() }

    /** The texts of the plan-at-a-glance card, as the card's merged node lists them. */
    private fun cardTexts(): List<String> =
        composeRule.onNodeWithTag(PLAN_GLANCE_CARD_TAG).fetchSemanticsNode().config.getOrNull(SemanticsProperties.Text)
            ?.map { it.text }.orEmpty()

    private fun hasNoText(fragment: String) =
        composeRule.onAllNodesWithText(fragment, substring = true).fetchSemanticsNodes().isEmpty()

    // ---- The line under the step bar ---------------------------------------------------------------------------

    @Test
    fun theStepBarLineShowsInSimpleAndProAndGoesWhenTheSwitchIsOff() {
        val plan = RollingRunoutPlanner.start(scenario.layout, scenario.rulesState, PlayerProfile(), horizon = 2)
        var chances by mutableStateOf(
            PlanChances(estimate(0.61, shots = 2, wholeRack = false), displayMode = AppDisplayMode.SIMPLE),
        )
        composeRule.setContent {
            MaterialTheme(colorScheme = RunoutDarkColorScheme) {
                Box(modifier = Modifier.width(384.dp)) {
                    StepPlaybackControlBar(
                        rollingPlan = plan,
                        selectedShot = null,
                        ballSetProfile = BallSetProfile.standardPool(),
                        tableSpec = table,
                        showAllStepsOverlay = false,
                        isPlanning = false,
                        onPrevStep = {},
                        onNextStep = {},
                        onToggleAllSteps = {},
                        onResetStep = {},
                        chances = chances,
                        // The run-out chance is in the information line of the fullscreen bar; portrait has the card.
                        onOpenBreakdown = {},
                    )
                }
            }
        }

        composeRule.onNodeWithText("Next 2 shots: about 60 %").assertIsDisplayed()

        chances = chances.copy(displayMode = AppDisplayMode.PRO)
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Next 2 shots: 61 %").assertIsDisplayed()

        chances = chances.copy(runoutEstimate = estimate(0.42, shots = 6, wholeRack = true))
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Run-out chance 42 %").assertIsDisplayed()

        chances = chances.copy(displayMode = AppDisplayMode.SIMPLE)
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Run-out chance: about 40 %").assertIsDisplayed()

        chances = chances.copy(showRunoutChance = false)
        composeRule.waitForIdle()
        assertTrue(hasNoText("Run-out chance"), "switch off: the whole-rack line is gone")
        chances = chances.copy(runoutEstimate = estimate(0.61, shots = 2, wholeRack = false))
        composeRule.waitForIdle()
        assertTrue(hasNoText("Next 2 shots"), "switch off: the window line is gone")
    }

    @Test
    fun theSimpleStepBarStillShowsAtMostThreeNumbers() {
        val plan = RollingRunoutPlanner.start(scenario.layout, scenario.rulesState, PlayerProfile(), horizon = 2)
        composeRule.setContent {
            MaterialTheme(colorScheme = RunoutDarkColorScheme) {
                Box(modifier = Modifier.width(384.dp)) {
                    StepPlaybackControlBar(
                        rollingPlan = plan,
                        selectedShot = null,
                        ballSetProfile = BallSetProfile.standardPool(),
                        tableSpec = table,
                        showAllStepsOverlay = false,
                        isPlanning = false,
                        onPrevStep = {},
                        onNextStep = {},
                        onToggleAllSteps = {},
                        onResetStep = {},
                        chances = PlanChances(estimate(0.61, 2, wholeRack = false), displayMode = AppDisplayMode.SIMPLE),
                        onOpenBreakdown = {},
                    )
                }
            }
        }
        composeRule.onNodeWithText("Next 2 shots: about 60 %").assertIsDisplayed()
        val figures = percentFigures(allTexts())
        assertEquals(3, figures, "Make, Position and the run-out chance: ${allTexts()}")
    }

    @Test
    fun aSafetyInTheStepBarSaysSafetyWorksAndTheSwitchTakesItAway() {
        var chances by mutableStateOf(PlanChances(displayMode = AppDisplayMode.SIMPLE))
        composeRule.setContent {
            MaterialTheme(colorScheme = RunoutDarkColorScheme) {
                Box(modifier = Modifier.width(384.dp)) {
                    StepPlaybackControlBar(
                        rollingPlan = null,
                        selectedShot = null,
                        ballSetProfile = BallSetProfile.standardPool(),
                        tableSpec = table,
                        showAllStepsOverlay = false,
                        isPlanning = false,
                        onPrevStep = {},
                        onNextStep = {},
                        onToggleAllSteps = {},
                        onResetStep = {},
                        fallbackAdvice = safetyAdvice(),
                        chances = chances,
                    )
                }
            }
        }
        composeRule.onNodeWithText("Safety works about 40 % • speed 4.5/10").assertIsDisplayed()

        chances = chances.copy(displayMode = AppDisplayMode.PRO)
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Safety works 41 % · legal hit 78 % • speed 4.5/10").assertIsDisplayed()

        chances = chances.copy(showSafetyChance = false)
        composeRule.waitForIdle()
        assertTrue(hasNoText("Safety works"))
        composeRule.onNodeWithText("speed 4.5/10").assertIsDisplayed()
    }

    // ---- The fallback card ----------------------------------------------------------------------------------

    private fun showCard(chances: () -> PlanChances, mode: AppDisplayMode) {
        composeRule.setContent {
            MaterialTheme(colorScheme = RunoutDarkColorScheme) {
                Box(modifier = Modifier.width(384.dp)) {
                    FallbackAdviceCard(
                        advice = safetyAdvice(),
                        displayMode = mode,
                        ballSet = BallSetProfile.standardPool(),
                        tableSpec = table,
                        title = "No Direct Pot",
                        chances = chances(),
                    )
                }
            }
        }
    }

    @Test
    fun theSimpleSafetyCardSaysSafetyWorksRoundedAndKeepsToThreeNumbers() {
        showCard({ PlanChances(displayMode = AppDisplayMode.SIMPLE) }, AppDisplayMode.SIMPLE)
        composeRule.onNodeWithText("Safety works about 40 %").assertIsDisplayed()
        assertTrue(hasNoText("legal hit"), "legal hit is for Pro")
        assertTrue(percentFigures(allTexts()) <= 3, "Simple card: at most three numbers: ${allTexts()}")
    }

    @Test
    fun theProSafetyCardAddsTheLegalHitShare() {
        showCard({ PlanChances(displayMode = AppDisplayMode.PRO) }, AppDisplayMode.PRO)
        composeRule.onNodeWithText("Safety works 41 % · legal hit 78 %").assertIsDisplayed()
    }

    @Test
    fun withTheSafetySwitchOffTheCardHasNoSafetyFigure() {
        showCard({ PlanChances(showSafetyChance = false, displayMode = AppDisplayMode.SIMPLE) }, AppDisplayMode.SIMPLE)
        composeRule.onNodeWithText("Safety: hit #1, leave no pot").assertIsDisplayed()
        assertTrue(hasNoText("Safety works"))
        assertTrue(hasNoText("No pot left"), "the old figure does not stand in for it")
    }

    // ---- Defaults ---------------------------------------------------------------------------------------------

    @Test
    fun defaultsOffersTheTwoSwitchesAsFullWidthTargetsOfAtLeast48dp() {
        var runout by mutableStateOf(true)
        var safety by mutableStateOf(true)
        composeRule.setContent {
            MaterialTheme(colorScheme = RunoutDarkColorScheme) {
                Box(modifier = Modifier.width(384.dp).height(800.dp)) {
                    DefaultsScreen(
                        planLength = DefaultPlanLength.THREE,
                        onPlanLengthChange = {},
                        showRunoutChance = runout,
                        onShowRunoutChanceChange = { runout = it },
                        showSafetyChance = safety,
                        onShowSafetyChanceChange = { safety = it },
                    )
                }
            }
        }
        composeRule.onNodeWithText("Show run-out chance").performScrollTo().assertIsOn().assertHeightIsAtLeast(48.dp)
        composeRule.onNodeWithText("Show safety success").performScrollTo().assertIsOn().assertHeightIsAtLeast(48.dp)

        composeRule.onNodeWithText("Show run-out chance").performClick()
        composeRule.waitForIdle()
        assertEquals(false, runout)
        assertEquals(true, safety)
        composeRule.onNodeWithText("Show run-out chance").assertIsOff()

        composeRule.onNodeWithText("Show safety success").performScrollTo().performClick()
        composeRule.waitForIdle()
        assertEquals(false, safety)
    }

    // ---- The simulation card ----------------------------------------------------------------------------------

    @Test
    fun theSimulationCardWalksFromTheButtonThroughProgressToTheResultAndCancelStopsIt() {
        val session = RunoutSimulationSession(Dispatchers.IO, trials = 8, ranges = 4)
        val release = CountDownLatch(1)
        composeRule.setContent {
            MaterialTheme(colorScheme = RunoutDarkColorScheme) {
                val scope = rememberCoroutineScope()
                Column(modifier = Modifier.width(384.dp)) {
                    RunoutSimulationCard(
                        state = session.state,
                        onSimulate = {
                            session.start(scope) { from, to, shouldStop, onProgress ->
                                onProgress(1)
                                while (release.count > 0 && !shouldStop()) Thread.sleep(5)
                                onProgress(to - from)
                                SimulatedRunout(
                                    successes = (to - from) / 2,
                                    trialsRun = to - from,
                                    failureShotHistogram = listOf(0, 0, 0, (to - from) - (to - from) / 2),
                                    stopped = shouldStop(),
                                )
                            }
                        },
                        onCancel = session::cancel,
                    )
                }
            }
        }
        composeRule.onNodeWithText("Simulate Run-Out Rate").performClick()
        composeRule.onNodeWithText(SIMULATE_RACKS_LABEL).assertIsDisplayed().assertHeightIsAtLeast(48.dp).performClick()

        composeRule.waitUntil(timeoutMillis = 30_000L) {
            composeRule.onAllNodesWithText("Playing racks: 4 of 8").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithText(SIMULATION_CANCEL_LABEL).assertIsDisplayed().assertHeightIsAtLeast(48.dp)

        // Cancel: back to the button, no result.
        composeRule.onNodeWithText(SIMULATION_CANCEL_LABEL).performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText(SIMULATE_RACKS_LABEL).assertIsDisplayed()
        assertTrue(hasNoText("Playing racks"))
        assertTrue(hasNoText("Simulated:"))

        // Again, and let it finish.
        composeRule.onNodeWithText(SIMULATE_RACKS_LABEL).performClick()
        composeRule.waitUntil(timeoutMillis = 30_000L) {
            composeRule.onAllNodesWithText("Playing racks: 4 of 8").fetchSemanticsNodes().isNotEmpty()
        }
        release.countDown()
        composeRule.waitUntil(timeoutMillis = 30_000L) {
            composeRule.onAllNodesWithText("Simulated: 50 % ± 18 · most failures at shot 4").fetchSemanticsNodes().isNotEmpty()
        }
        assertTrue(session.state is RunoutSimulationState.Finished)
    }

    // ---- In the app -------------------------------------------------------------------------------------------

    private fun prefs(
        showRunout: Boolean = true,
        showSafety: Boolean = true,
        mode: AppDisplayMode = AppDisplayMode.SIMPLE,
    ) = SavedSetupPreferences(
        hasCompletedSetup = true,
        gameType = GameType.NINE_BALL,
        tableSizePreset = TableSizePreset.NINE_FOOT,
        defaultPlanLength = DefaultPlanLength.TWO,
        nextButtonMode = NextButtonMode.PREVIEW,
        displayMode = mode,
        showRunoutChance = showRunout,
        showSafetyChance = showSafety,
    )

    private fun launchApp(store: ChanceSetupStore) {
        composeRule.setContent { AppContent(setupStore = store, runoutStorage = RunoutStorage.inMemory()) }
        composeRule.waitForIdle()
        composeRule.onAllNodesWithText("Plan").onFirst().performClick()
    }

    private fun waitForPlan() {
        composeRule.waitUntil(timeoutMillis = 120_000L) {
            composeRule.onAllNodes(hasContentDescription("Next shot") and isEnabled()).fetchSemanticsNodes().isNotEmpty()
        }
    }

    private fun waitForText(text: String, substring: Boolean = false) {
        composeRule.waitUntil(timeoutMillis = 120_000L) {
            composeRule.onAllNodes(hasText(text, substring = substring)).fetchSemanticsNodes().isNotEmpty()
        }
    }

    @Test
    fun theAppShowsTheRunoutChanceInTheCardAndTheStepBarKeepsTwoNumbers() {
        launchApp(ChanceSetupStore(prefs(showRunout = true)))
        waitForPlan()
        waitForText("Next 2 shots")
        waitForText("about ", substring = true)
        val card = cardTexts()
        assertEquals(3, percentFigures(card), "Make, Position and the run-out chance in the Simple card: $card")
        val bar = allTexts().filter { it.startsWith("Make ") && "Position" in it }
        assertEquals(1, bar.size, "the step bar: $bar")
        assertEquals(2, percentFigures(bar), "the inline step bar shows Make and Position only")
        assertTrue(allTexts().none { it.startsWith("Next 2 shots:") || it.startsWith("Run-out chance:") }, "no run-out line under the bar")
    }

    @Test
    fun theAppLeavesTheRunoutLineOutWithTheSwitchOffAndTheSwitchIsSavedFromDefaults() {
        val store = ChanceSetupStore(prefs(showRunout = true))
        launchApp(store)
        waitForPlan()
        waitForText("Next 2 shots")

        composeRule.onNodeWithContentDescription("Open menu").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Defaults").performSemanticsAction(SemanticsActions.OnClick)
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Show run-out chance").performScrollTo().assertIsOn().performClick()
        composeRule.waitForIdle()
        assertEquals(false, store.saved.last().showRunoutChance, "saved")
        assertEquals(true, store.saved.last().showSafetyChance, "the other switch is untouched")

        composeRule.onNodeWithContentDescription("Back").performClick()
        composeRule.waitForIdle()
        composeRule.onAllNodesWithText("Plan").onFirst().performClick()
        waitForPlan()
        composeRule.waitForIdle()
        assertTrue(hasNoText("Next 2 shots"), "switch off: no run-out block in the card")
        assertTrue(hasNoText("Run-out chance"))
    }

    @Test
    fun theAppStartsWithBothSwitchesOffAndShowsNoChanceLine() {
        launchApp(ChanceSetupStore(prefs(showRunout = false, showSafety = false)))
        waitForPlan()
        composeRule.waitForIdle()
        assertTrue(hasNoText("Next 2 shots"))
        assertTrue(hasNoText("Run-out chance"))
    }

    @Test
    fun theProCardShowsTheEstimateWithItsInfoTextAndTheSimulationRunsAndStopsOnATableChange() {
        launchApp(ChanceSetupStore(prefs(mode = AppDisplayMode.PRO)))
        waitForPlan()
        waitForText("Next 2 shots")
        waitForText("%", substring = true)
        val card = cardTexts()
        assertTrue(card.any { PRO_RUNOUT_FIGURE.matches(it) }, "a whole percentage in Pro, once, in the card: $card")
        assertTrue(allTexts().none { it.startsWith("Next 2 shots:") }, "the Pro plan card no longer repeats the run-out chance")

        // The info text beside the card's run-out label.
        composeRule.onNode(hasContentDescription("More information: Average or run-out?")).performClick()
        composeRule.waitForIdle()
        assertTrue(composeRule.onAllNodesWithText(AVERAGE_OR_RUNOUT_EXPLANATION).fetchSemanticsNodes().isNotEmpty())
        assertTrue(AVERAGE_OR_RUNOUT_EXPLANATION.split(" ").size < 35, "a short explanation")
        composeRule.onNodeWithText("Got it").performClick()
        composeRule.waitForIdle()

        // Simulate, see the progress, and end it with a change of the table (the focused shot moves on).
        composeRule.onNodeWithText("Simulate Run-Out Rate").performScrollTo().performClick()
        composeRule.onNodeWithText(SIMULATE_RACKS_LABEL).performScrollTo().performClick()
        waitForText("Playing racks: ", substring = true)
        composeRule.onNodeWithText(SIMULATION_CANCEL_LABEL).assertHeightIsAtLeast(48.dp)

        composeRule.onNode(hasContentDescription("Next shot")).performClick()
        composeRule.waitUntil(timeoutMillis = 60_000L) {
            composeRule.onAllNodesWithText("Playing racks", substring = true).fetchSemanticsNodes().isEmpty()
        }
        waitForText(SIMULATE_RACKS_LABEL)
        assertTrue(hasNoText("Simulated:"), "a result for the old table is not kept")
    }

    private companion object {
        val PERCENT = Regex("""\d+ ?%""")
        val PRO_RUNOUT_FIGURE = Regex("""\d+ %""")
    }
}

/** Setup preferences held in memory; every save is kept, and the terms are already accepted. */
private class ChanceSetupStore(initial: SavedSetupPreferences) : SetupPreferencesStore {
    val saved = mutableListOf(initial)

    override fun load(): SavedSetupPreferences = saved.last()

    override fun save(preferences: SavedSetupPreferences) {
        saved += preferences
    }

    override fun loadAcceptedTermsVersion(): String = LegalConfig.TERMS_VERSION

    override fun saveAcceptedTermsVersion(version: String) = Unit
}
