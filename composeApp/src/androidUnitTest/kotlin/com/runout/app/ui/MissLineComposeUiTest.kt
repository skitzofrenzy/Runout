package com.runout.app.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.runout.app.NOT_PLAYABLE_BODY_TAG
import com.runout.app.NOT_PLAYABLE_TITLE_TAG
import com.runout.app.ProModeStrategySection
import com.runout.app.SimpleModeShotSection
import com.runout.engine.model.BallSetProfile
import com.runout.engine.model.PlayerProfile
import com.runout.engine.model.TableSpec
import com.runout.engine.planner.RollingPlanState
import com.runout.engine.planner.RollingRunoutPlanner
import com.runout.engine.planner.RunoutEstimate
import com.runout.engine.planner.StepOverride
import com.runout.engine.rules.MissKind
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The miss line on the shot cards and the step bar, and the card and refusal for an edit that fouls. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xxhdpi")
class MissLineComposeUiTest {

    @get:Rule(order = 0)
    val settleBackgroundWork = SettleBackgroundWorkRule()

    @get:Rule(order = 1)
    val composeRule = createComposeRule()

    private val table = TableSpec.nineFootPool()
    private val ballSet = BallSetProfile.standardPool()
    private val profile = PlayerProfile()

    /** The sample tables that give an edit of each kind (found by trying speeds, see [edit]). */
    private val firstScenario = SampleLayouts.all[0]
    private val thirdScenario = SampleLayouts.all[2]

    private fun start(scenario: SampleScenario) =
        RollingRunoutPlanner.start(scenario.layout, scenario.rulesState, profile, horizon = 2)

    /** [state] with its first step's make chance, foul share and nominal miss set, and marked as edited or not. */
    private fun shaped(
        state: RollingPlanState,
        make: Double,
        share: Double?,
        kind: MissKind? = null,
        edited: Boolean = false,
    ): RollingPlanState {
        val window = assertNotNull(state.window)
        val first = window.steps.first()
        val uncertainty = first.uncertainty.copy(makeProbability = make, foulOnMissProbability = share, nominalMissKind = kind)
        val changed = state.copy(window = window.copy(steps = listOf(first.copy(uncertainty = uncertainty)) + window.steps.drop(1)))
        return if (edited) {
            changed.copy(userEditedStepNumbers = setOf(first.stepNumber), focusOverride = StepOverride.of(first))
        } else {
            changed
        }
    }

    /** The planner's own answer to an edit of the first shot to [speedUnits]. */
    private fun edit(scenario: SampleScenario, speedUnits: Double): RollingPlanState {
        val start = start(scenario)
        val step = assertNotNull(start.focusStep)
        return RollingRunoutPlanner.setOverride(
            start,
            StepOverride(tip = step.recommendedTip, speedUnits = speedUnits, pocketId = step.pocketId, targetBallNumber = step.targetBall.number),
        )
    }

    private fun setSimple(plan: () -> RollingPlanState) {
        composeRule.setContent {
            MaterialTheme(colorScheme = RunoutDarkColorScheme) {
                Box(modifier = Modifier.width(384.dp)) {
                    SimpleModeShotSection(
                        rollingPlan = plan(),
                        fallbackShot = null,
                        allPlans = emptyList(),
                        onSelectRoute = {},
                        ballSet = ballSet,
                        tableSpec = table,
                        onOpenQuickSpinSheet = {},
                    )
                }
            }
        }
        composeRule.waitForIdle()
    }

    private fun setPro(plan: () -> RollingPlanState) {
        composeRule.setContent {
            MaterialTheme(colorScheme = RunoutDarkColorScheme) {
                Box(modifier = Modifier.width(384.dp)) {
                    ProModeStrategySection(
                        rollingPlan = plan(),
                        selectedShot = null,
                        saferOption = null,
                        runoutPlans = emptyList(),
                        onSelectRoute = {},
                        rankedShots = emptyList(),
                        selectedShotIndex = 0,
                        onSelectShot = {},
                        ballSetProfile = ballSet,
                        visibleSpins = emptySet(),
                        onToggleSpin = {},
                        customTipOffset = null,
                        onUpdateCustomTip = {},
                        onOpenQuickSpinSheet = {},
                        tableSpec = table,
                        onUpdateClothParams = {},
                    )
                }
            }
        }
        composeRule.waitForIdle()
    }

    private fun missLineCount() = composeRule.onAllNodesWithTag(MISS_LINE_TAG).fetchSemanticsNodes().size

    private fun missLineConfig() = composeRule.onNodeWithTag(MISS_LINE_TAG).fetchSemanticsNode().config

    // ---- Simple card -------------------------------------------------------------------------------------------

    @Test
    fun simpleCardShowsTheFoulLineOfAnUneditedShotWithAMissChanceAndOpensTheTerm() {
        val plan = shaped(start(firstScenario), make = 0.60, share = 0.80)
        setSimple { plan }

        composeRule.onNodeWithTag(MISS_LINE_TAG).assertIsDisplayed().assertTextEquals("If it misses: foul, ball in hand")
        composeRule.onNodeWithContentDescription("More information: Foul on a miss").assertHeightIsAtLeast(48.dp).performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Foul on a miss").assertIsDisplayed()
        composeRule.onNodeWithText(FOUL_ON_MISS_EXPLANATION).assertIsDisplayed()
    }

    @Test
    fun simpleCardHidesTheLineForALegalMissAndForAShotThatRarelyMisses() {
        var plan by mutableStateOf(shaped(start(firstScenario), make = 0.60, share = 0.10))
        setSimple { plan }
        assertEquals(0, missLineCount(), "a legal miss of an unedited shot")

        plan = shaped(start(firstScenario), make = 0.95, share = 0.90)
        composeRule.waitForIdle()
        assertEquals(0, missLineCount(), "a foul miss that happens one time in twenty")

        plan = shaped(start(firstScenario), make = 0.60, share = null)
        composeRule.waitForIdle()
        assertEquals(0, missLineCount(), "no simulated miss")
    }

    @Test
    fun simpleCardShowsAnEditedShotLegalOrFoul() {
        var plan by mutableStateOf(shaped(start(firstScenario), make = 0.97, share = 0.10, edited = true))
        setSimple { plan }
        composeRule.onNodeWithTag(MISS_LINE_TAG).assertTextEquals("If it misses: legal")

        plan = shaped(start(firstScenario), make = 0.97, share = 0.90, edited = true)
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(MISS_LINE_TAG).assertTextEquals("If it misses: foul, ball in hand")
    }

    // Robolectric measures text far narrower than a device does, so it cannot show a line wrapping; this checks that the
    // line is laid out in full at 384 dp (no line limit, no overflow) at normal and at double text size.
    private fun assertLineIsLaidOutInFull(fontScale: Float) {
        val plan = shaped(start(firstScenario), make = 0.60, share = 0.80)
        composeRule.setContent {
            MaterialTheme(colorScheme = RunoutDarkColorScheme) {
                CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, fontScale)) {
                    Box(modifier = Modifier.width(384.dp)) {
                        SimpleModeShotSection(
                            rollingPlan = plan,
                            fallbackShot = null,
                            allPlans = emptyList(),
                            onSelectRoute = {},
                            ballSet = ballSet,
                            tableSpec = table,
                            onOpenQuickSpinSheet = {},
                        )
                    }
                }
            }
        }
        composeRule.waitForIdle()

        val results = mutableListOf<TextLayoutResult>()
        composeRule.onNodeWithTag(MISS_LINE_TAG).fetchSemanticsNode().config
            .getOrNull(SemanticsActions.GetTextLayoutResult)?.action?.invoke(results)
        val layout = assertNotNull(results.firstOrNull(), "the line has a text layout")
        assertTrue(!layout.didOverflowHeight && !layout.didOverflowWidth, "nothing is cut off")
        assertEquals(layout.layoutInput.maxLines, Int.MAX_VALUE, "the line has no line limit")
        composeRule.onNodeWithTag(MISS_LINE_TAG).assertTextEquals("If it misses: foul, ball in hand")
    }

    @Test
    fun theLineIsNotCutOffAt384Dp() = assertLineIsLaidOutInFull(fontScale = 1f)

    @Test
    fun theLineIsNotCutOffAt384DpWithLargeText() = assertLineIsLaidOutInFull(fontScale = 2f)

    // ---- Pro card ----------------------------------------------------------------------------------------------

    @Test
    fun proCardAlwaysShowsTheLineWithTheFoulShareAndTheReason() {
        var plan by mutableStateOf(shaped(start(firstScenario), make = 0.99, share = 0.62, kind = MissKind.NO_CUSHION))
        setPro { plan }
        composeRule.onNodeWithTag(MISS_LINE_TAG).assertTextEquals("If it misses: foul 62 % · no cushion")
        assertEquals(
            "If it misses: foul, 62 percent, no cushion",
            missLineConfig().getOrNull(SemanticsProperties.ContentDescription)?.single(),
        )

        plan = shaped(start(firstScenario), make = 0.99, share = 0.12, kind = MissKind.LEGAL)
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(MISS_LINE_TAG).assertTextEquals("If it misses: legal (foul 12 %)")

        plan = shaped(start(firstScenario), make = 0.99, share = 0.004, kind = MissKind.LEGAL)
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(MISS_LINE_TAG).assertTextEquals("If it misses: legal (foul under 1 %)")

        plan = shaped(start(firstScenario), make = 0.99, share = 0.0, kind = MissKind.LEGAL)
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(MISS_LINE_TAG).assertTextEquals("If it misses: legal")

        plan = shaped(start(firstScenario), make = 0.99, share = null)
        composeRule.waitForIdle()
        assertEquals(0, missLineCount(), "no simulated miss")
    }

    @Test
    fun proCardNamesTheWrongBallFirstReason() {
        val plan = shaped(start(firstScenario), make = 0.5, share = 0.9, kind = MissKind.WRONG_BALL_FIRST)
        setPro { plan }
        composeRule.onNodeWithTag(MISS_LINE_TAG).assertTextEquals("If it misses: foul 90 % · wrong ball first")
    }

    // ---- Announcement ------------------------------------------------------------------------------------------

    @Test
    fun anEditThatFlipsTheLineIsAnnouncedOnceAndAPercentageChangeAloneIsNot() {
        var plan by mutableStateOf(shaped(start(firstScenario), make = 0.60, share = 0.10))
        setPro { plan }
        assertNull(missLineConfig().getOrNull(SemanticsProperties.LiveRegion), "nothing is announced at first")

        plan = shaped(start(firstScenario), make = 0.60, share = 0.80, edited = true)
        composeRule.waitForIdle()
        var config = missLineConfig()
        assertEquals(MISS_LINE_NOW_FOUL, config.getOrNull(SemanticsProperties.ContentDescription)?.single())
        assertNotNull(config.getOrNull(SemanticsProperties.LiveRegion), "polite live region")

        plan = shaped(start(firstScenario), make = 0.60, share = 0.90, edited = true)
        composeRule.waitForIdle()
        config = missLineConfig()
        assertNull(config.getOrNull(SemanticsProperties.LiveRegion), "a change in the percentage is not announced")
        assertEquals(
            "If it misses: foul, 90 percent",
            config.getOrNull(SemanticsProperties.ContentDescription)?.single(),
        )

        plan = shaped(start(firstScenario), make = 0.60, share = 0.10, edited = true)
        composeRule.waitForIdle()
        config = missLineConfig()
        assertEquals(MISS_LINE_NOW_LEGAL, config.getOrNull(SemanticsProperties.ContentDescription)?.single())
        assertNotNull(config.getOrNull(SemanticsProperties.LiveRegion))
    }

    @Test
    fun aSimpleShotWhoseHiddenLegalLineBecomesAFoulByAnEditIsAnnounced() {
        var plan by mutableStateOf(shaped(start(firstScenario), make = 0.60, share = 0.10))
        setSimple { plan }
        assertEquals(0, missLineCount())

        plan = shaped(start(firstScenario), make = 0.60, share = 0.90, edited = true)
        composeRule.waitForIdle()
        assertEquals(MISS_LINE_NOW_FOUL, missLineConfig().getOrNull(SemanticsProperties.ContentDescription)?.single())
        assertNotNull(missLineConfig().getOrNull(SemanticsProperties.LiveRegion))
    }

    @Test
    fun aFlipThatComesWithANewPlanAndNotAnEditIsNotAnnounced() {
        var plan by mutableStateOf(shaped(start(firstScenario), make = 0.60, share = 0.10))
        setPro { plan }

        plan = shaped(start(firstScenario), make = 0.60, share = 0.80)
        composeRule.waitForIdle()
        assertNull(missLineConfig().getOrNull(SemanticsProperties.LiveRegion), "a new plan, not an edit")
        assertEquals("If it misses: foul, 80 percent", missLineConfig().getOrNull(SemanticsProperties.ContentDescription)?.single())
    }

    // ---- The card for an edit that does not play as set ----------------------------------------------------------

    private fun assertCard(plan: RollingPlanState, title: String, body: String) {
        val ball = assertNotNull(plan.focusStep).targetBall.number
        composeRule.onNodeWithTag(NOT_PLAYABLE_TITLE_TAG).assertTextEquals(title)
        composeRule.onNodeWithTag(NOT_PLAYABLE_BODY_TAG).assertTextEquals(body.replace("#5", "#$ball"))
        assertNotNull(
            composeRule.onNodeWithTag(NOT_PLAYABLE_TITLE_TAG).fetchSemanticsNode().config.getOrNull(SemanticsProperties.LiveRegion),
            "the title is a polite live region",
        )
        assertEquals(0, missLineCount(), "the card says what matters; no miss line")
    }

    private val stopsShortBody = "At this speed the cue ball stops before it reaches ball #5, so your opponent would get ball in hand. " +
        "Try more speed, or tap Reset step to go back to the planned shot."
    private val noCushionBody = "After the cue ball hits ball #5, nothing reaches a cushion, so your opponent would get ball in hand. " +
        "Try more speed, or tap Reset step to go back to the planned shot."
    private val legalMissBody = "It misses ball #5, but a ball reaches a cushion, so the miss is legal. Change the spin, speed or pocket, " +
        "or tap Reset step to go back to the planned shot."

    @Test
    fun aTooSoftEditShowsTheStopsShortCardInSimpleAndPro() {
        val plan = edit(firstScenario, 0.25)
        assertEquals(false, assertNotNull(plan.focusStep).legalAsPlanned)
        setSimple { plan }
        assertCard(plan, "Foul as set: the cue ball stops short", stopsShortBody)
    }

    @Test
    fun aTooSoftEditShowsTheStopsShortCardInPro() {
        val plan = edit(firstScenario, 0.25)
        setPro { plan }
        assertCard(plan, "Foul as set: the cue ball stops short", stopsShortBody)
    }

    @Test
    fun anEditWhereNoBallReachesACushionShowsTheNoCushionCard() {
        val plan = edit(firstScenario, 2.0)
        setSimple { plan }
        assertCard(plan, "Foul as set: no ball reaches a cushion", noCushionBody)
    }

    @Test
    fun aLegalMissEditKeepsTheGeneralTitleAndSaysTheMissIsLegal() {
        val plan = edit(thirdScenario, 4.0)
        setPro { plan }
        assertCard(plan, "This shot doesn't work as set", legalMissBody)
    }

    @Test
    fun noCardWordingAppearsForAShotThatPlaysAsPlanned() {
        val plan = start(firstScenario)
        setSimple { plan }
        onAllCards().assertCountEquals(0)
    }

    private fun onAllCards() = composeRule.onAllNodesWithTag(NOT_PLAYABLE_TITLE_TAG)

    // ---- The step bar ------------------------------------------------------------------------------------------

    private fun setBar(
        plan: () -> RollingPlanState,
        showMissLine: Boolean,
        simple: Boolean,
        stopLine: StopBarLine? = null,
        runout: Boolean = true,
    ) {
        val estimate = RunoutEstimate(nominal = 0.6, positionAware = 0.6, perStep = listOf(1.0, 1.0), coversWholeRack = true)
        composeRule.setContent {
            MaterialTheme(colorScheme = RunoutDarkColorScheme) {
                Box(modifier = Modifier.width(384.dp)) {
                    StepPlaybackControlBar(
                        rollingPlan = plan(),
                        selectedShot = null,
                        ballSetProfile = ballSet,
                        tableSpec = table,
                        showAllStepsOverlay = false,
                        isPlanning = false,
                        onPrevStep = {},
                        onNextStep = {},
                        onToggleAllSteps = {},
                        onResetStep = {},
                        chances = PlanChances(
                            runoutEstimate = if (runout) estimate else null,
                            displayMode = if (simple) AppDisplayMode.SIMPLE else AppDisplayMode.PRO,
                        ),
                        stopLine = stopLine,
                        showMissLine = showMissLine,
                        // The fullscreen bar carries the miss line in its information line, with the link to the breakdown.
                        onOpenBreakdown = if (showMissLine) ({}) else null,
                    )
                }
            }
        }
        composeRule.waitForIdle()
    }

    @Test
    fun theFullscreenBarCarriesTheLineBetweenTheRunoutLineAndTheStopLine() {
        val plan = shaped(start(firstScenario), make = 0.60, share = 0.80, kind = MissKind.NO_CUSHION)
        val stop = StopBarLine(text = "Stops 4 cm from your spot", announcement = "Stops 4 cm from your spot", onDetails = null)
        setBar({ plan }, showMissLine = true, simple = false, stopLine = stop)

        // One information line carries the run-out chance and the miss line, above the stop line (the line moved into one).
        composeRule.onNodeWithTag(FULLSCREEN_INFO_LINE_TAG).assertTextEquals("Run-out chance 60 % · If it misses: foul 80 % · no cushion")
        composeRule.onNodeWithText(BREAKDOWN_LINK_TEXT).assertIsDisplayed()
        val infoTop = composeRule.onNodeWithTag(FULLSCREEN_INFO_LINE_TAG).fetchSemanticsNode().boundsInRoot.top
        val stopTop = composeRule.onNodeWithTag(STOP_BAR_LINE_TAG).fetchSemanticsNode().boundsInRoot.top
        assertTrue(infoTop < stopTop, "information line $infoTop, your stop $stopTop")
    }

    @Test
    fun theInlineBarDoesNotRepeatTheLine() {
        val plan = shaped(start(firstScenario), make = 0.60, share = 0.80, kind = MissKind.NO_CUSHION)
        setBar({ plan }, showMissLine = false, simple = false)
        assertEquals(0, missLineCount())
    }

    @Test
    fun theFullscreenBarFollowsTheSimpleRulesAndNeverShowsTheLineForAShotThatDoesNotPlayAsSet() {
        var plan by mutableStateOf(shaped(start(firstScenario), make = 0.60, share = 0.10))
        setBar({ plan }, showMissLine = true, simple = true)
        composeRule.onNodeWithTag(FULLSCREEN_INFO_LINE_TAG).assertTextEquals("Run-out chance: about 60 %")

        plan = shaped(start(firstScenario), make = 0.60, share = 0.10, edited = true)
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(FULLSCREEN_INFO_LINE_TAG).assertTextEquals("Run-out chance: about 60 % · If it misses: legal")

        plan = edit(firstScenario, 0.25)
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(FULLSCREEN_INFO_LINE_TAG).assertTextEquals("Run-out chance: about 60 %")
    }

    @Test
    fun theStepBarRefusalNamesTheFoulOrTheLegalMissAndTheBall() {
        val short = edit(firstScenario, 0.25)
        setBar({ short }, showMissLine = true, simple = true)
        val ball = assertNotNull(short.focusStep).targetBall.number
        composeRule.onNodeWithTag(STEP_BAR_REFUSAL_TAG).assertTextEquals(
            "Foul at this speed: the cue ball stops short of ball #$ball. Change the shot before moving on.",
        )
    }

    @Test
    fun theStepBarRefusalForNoCushionAndForALegalMissReadsAsTheGuideSays() {
        var plan by mutableStateOf(edit(firstScenario, 2.0))
        setBar({ plan }, showMissLine = false, simple = false)
        val ball = assertNotNull(plan.focusStep).targetBall.number
        composeRule.onNodeWithTag(STEP_BAR_REFUSAL_TAG).assertTextEquals(
            "Foul as set: no ball reaches a cushion after ball #$ball. Change the shot before moving on.",
        )

        plan = edit(thirdScenario, 4.0)
        composeRule.waitForIdle()
        val legalBall = assertNotNull(plan.focusStep).targetBall.number
        composeRule.onNodeWithTag(STEP_BAR_REFUSAL_TAG).assertTextEquals(
            "This shot misses ball #$legalBall (a legal miss). Change the shot before moving on.",
        )
    }
}
