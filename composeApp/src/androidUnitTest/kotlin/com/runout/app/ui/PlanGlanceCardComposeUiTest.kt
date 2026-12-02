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
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.runout.app.planning.PlanFigures
import com.runout.app.planning.SeriesFigures
import com.runout.app.profile.StatsUnlock
import com.runout.engine.model.ExperienceLevel
import com.runout.engine.planner.RunoutEstimate
import com.runout.engine.planner.SeriesStep
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The plan-at-a-glance card: its rings, words, states and layouts, on their own. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xxhdpi")
class PlanGlanceCardComposeUiTest {

    @get:Rule(order = 0)
    val settleBackgroundWork = SettleBackgroundWorkRule()

    @get:Rule(order = 1)
    val composeRule = createComposeRule()

    private val chances = mapOf(ExperienceLevel.BEGINNER to 0.20, ExperienceLevel.INTERMEDIATE to 0.61, ExperienceLevel.ADVANCED to 0.80)

    private fun series(make: Double, position: Double?, runout: Double?, covers: Boolean = true, shots: Int = 1): SeriesFigures =
        SeriesFigures(
            steps = List(shots) {
                SeriesStep(it + 1, it + 1, make, position, 0.0, 0.1, null, null)
            },
            estimate = runout?.let { RunoutEstimate(it, it, List(shots) { 1.0 }, covers) },
        )

    private fun figures(
        level: SeriesFigures? = series(0.85, 0.70, 0.61),
        you: SeriesFigures? = null,
        levelChances: Map<ExperienceLevel, Double>? = chances,
    ) = PlanFigures(emptyList(), level, you, levelChances, ExperienceLevel.INTERMEDIATE)

    private fun state(
        figures: PlanFigures? = figures(),
        simple: Boolean = true,
        unlock: StatsUnlock = StatsUnlock(12),
        showRunoutChance: Boolean = true,
        loading: PlanLoading = PlanLoading.Idle,
        stale: Boolean = false,
        notWorking: Boolean = false,
    ) = PlanGlanceState(
        figures = figures,
        experience = ExperienceLevel.INTERMEDIATE,
        simple = simple,
        showRunoutChance = showRunoutChance,
        unlock = unlock,
        loading = loading,
        doesNotWorkAsSet = notWorking,
        stale = stale,
    )

    private fun show(
        state: PlanGlanceState,
        width: Int = 328,
        fontScale: Float = 1f,
        onBreakdown: () -> Unit = {},
        onUnlock: () -> Unit = {},
    ) {
        composeRule.setContent {
            MaterialTheme(colorScheme = RunoutDarkColorScheme) {
                CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, fontScale)) {
                    Box(modifier = Modifier.width(width.dp)) {
                        PlanGlanceCard(state = state, onOpenBreakdown = onBreakdown, onOpenUnlock = onUnlock)
                    }
                }
            }
        }
    }

    private fun text(value: String, substring: Boolean = false) =
        composeRule.onNodeWithText(value, substring = substring, useUnmergedTree = true)

    private fun hasText(value: String, substring: Boolean = false): Boolean =
        composeRule.onAllNodesWithText(value, substring = substring, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()

    private fun cardReading(): String =
        composeRule.onNodeWithTag(PLAN_GLANCE_CARD_TAG).fetchSemanticsNode().config.getOrNull(SemanticsProperties.ContentDescription)
            ?.joinToString(" ").orEmpty()

    // ---- the rings and the words --------------------------------------------------------------------------------------

    @Test
    fun theLockedSimpleCardShowsTwoRingsTheRunoutChanceTheLevelAndTheUnlockLine() {
        show(state())

        text("PER SHOT, ON AVERAGE").assertIsDisplayed()
        text("85 %").assertIsDisplayed()
        text("70 %").assertIsDisplayed()
        text("Make · Easy").assertIsDisplayed()
        text("Position · Easy").assertIsDisplayed()
        text("Run-out chance").assertIsDisplayed()
        text("about 60 %").assertIsDisplayed()
        text("Likely to run out").assertIsDisplayed()
        text("Casual / League and up").assertIsDisplayed()
        text("Unlock your stats: 12 of 20 shots").assertIsDisplayed()
        // Simple shows no you figure, and the stats are locked: one series only.
        assertTrue(!hasText("you ", substring = true) && !hasText("With your stats", substring = true))
        assertEquals(
            "Plan at a glance. Make, 85 percent on average at Casual / League level, easy. Position, 70 percent on " +
                "average, easy. Run-out chance about 60 percent. Likely to run out: Casual / League and up. " +
                "Double-tap for the plan breakdown.",
            cardReading(),
        )
    }

    @Test
    fun theProCardShowsWholePercentagesAndTheFiguresOfTheLevel() {
        show(state(simple = false))

        text("61 %").assertIsDisplayed()
        assertTrue(!hasText("about", substring = true))
    }

    @Test
    fun theUnlockedProCardAddsTheYouFiguresTheLegendAndTheEarlyNoteAndDropsTheUnlockLine() {
        val you = series(0.78, 0.64, 0.54)
        show(state(figures = figures(you = you), simple = false, unlock = StatsUnlock(30)))

        text("you 78 % · early").assertIsDisplayed()
        text("you 64 % · early").assertIsDisplayed()
        text("61 % · you 54 %", substring = true).assertIsDisplayed()
        text("With your stats: likely (54 %)").assertIsDisplayed()
        text("Casual / League").assertIsDisplayed()
        text("You · early estimate").assertIsDisplayed()
        assertTrue(!hasText("Unlock your stats", substring = true))
        assertTrue(
            "Make, 85 percent on average at Casual / League level, easy; with your stats, early estimate, 78 percent." in cardReading(),
            cardReading(),
        )
        assertTrue("with your stats, likely, 54 percent" in cardReading(), cardReading())
    }

    @Test
    fun theUnlockedSimpleCardShowsTheLegendButNoYouFigure() {
        val you = series(0.78, 0.64, 0.54)
        show(state(figures = figures(you = you), simple = true, unlock = StatsUnlock(120, halfBallOrThinnerShots = 40)))

        text("You").assertIsDisplayed()
        text("With your stats: likely").assertIsDisplayed()
        assertTrue(!hasText("you 78", substring = true) && !hasText("54 %", substring = true))
        assertTrue("with your stats, likely" in cardReading(), cardReading())
    }

    @Test
    fun theLevelLineFlipsAtFiftyPercent() {
        val atHalf = chances + (ExperienceLevel.INTERMEDIATE to 0.50)
        show(state(figures = figures(levelChances = atHalf)))
        text("Casual / League and up").assertIsDisplayed()
    }

    @Test
    fun aHairUnderFiftyPercentTheNextLevelIsTheLikelyOne() {
        val under = chances + (ExperienceLevel.INTERMEDIATE to 0.499)
        show(state(figures = figures(levelChances = under)))
        text("Advanced / Competitive").assertIsDisplayed()
        assertTrue(!hasText("Casual / League and up"))
    }

    @Test
    fun whenNoLevelReachesFiftyPercentTheLineSaysSoWithoutAVerdict() {
        val none = mapOf(ExperienceLevel.BEGINNER to 0.05, ExperienceLevel.INTERMEDIATE to 0.1, ExperienceLevel.ADVANCED to 0.3)
        show(state(figures = figures(levelChances = none)))
        text("Hard at every level").assertIsDisplayed()
    }

    @Test
    fun theLevelChancesStillBeingWorkedOutReadWorkingItOutAndTheRingsStayAtFullStrength() {
        show(state(figures = figures(levelChances = null)))
        text("Working it out…").assertIsDisplayed()
        text("85 %").assertIsDisplayed()
    }

    @Test
    fun theRunoutEstimateStillRunningLeavesTheRingsAtFullStrengthAndSaysWorkingItOut() {
        show(state(figures = figures(level = series(0.85, 0.70, runout = null), levelChances = null)))
        text("85 %").assertIsDisplayed()
        text("70 %").assertIsDisplayed()
        assertTrue(hasText("Working it out…", substring = true))
    }

    @Test
    fun theLastBallAloneReadsLastBallInTheRingAndHasNoPositionFigure() {
        show(state(figures = figures(level = series(0.90, position = null, runout = 0.90))))
        text("Last ball").assertIsDisplayed()
        text("90 %").assertIsDisplayed()
        text("Position").assertIsDisplayed()
        assertTrue("Position, last ball" in cardReading(), cardReading())
    }

    @Test
    fun aWindowThatStopsShortLabelsTheRunoutAndTheLevelWithTheNumberOfShots() {
        show(state(figures = figures(level = series(0.85, 0.70, 0.61, covers = false, shots = 3))))
        text("Next 3 shots").assertIsDisplayed()
        text("Likely to clear these 3").assertIsDisplayed()
    }

    @Test
    fun theFirstPlanOfATableShowsEmptyRingsAndPlanning() {
        show(state(figures = null))
        text("Planning…").assertIsDisplayed()
        assertEquals(2, composeRule.onAllNodesWithText("–", useUnmergedTree = true).fetchSemanticsNodes().size)
        assertTrue(!hasText("Run-out chance"))
    }

    @Test
    fun whileThePlanIsRedoneTheLastFiguresStayAndTheLoaderSaysWhy() {
        val loading = PlanLoading(
            wait = PlanWait.Replanning,
            inline = LoaderState(waiting = true, shown = true),
            card = LoaderState(),
            lastPhrase = LoadingPhrases.REPLANNING,
        )
        show(state(loading = loading, stale = true))
        text("85 %").assertIsDisplayed()
        text("about 60 %").assertIsDisplayed()
        text(LoadingPhrases.REPLANNING).assertIsDisplayed()
    }

    @Test
    fun anEditThatDoesNotWorkAsSetShowsDashesAndTheWordsInsteadOfFigures() {
        show(state(notWorking = true))
        text("This shot doesn't work as set").assertIsDisplayed()
        assertEquals(2, composeRule.onAllNodesWithText("–", useUnmergedTree = true).fetchSemanticsNodes().size)
        assertTrue(!hasText("about 60 %"))
        assertTrue("This shot doesn't work as set" in cardReading(), cardReading())
    }

    @Test
    fun withTheRunoutSwitchOffTheRunoutBlockGoesAndTheLevelBlockStays() {
        show(state(showRunoutChance = false))
        assertTrue(!hasText("Run-out chance") && !hasText("about 60 %"))
        text("Likely to run out").assertIsDisplayed()
        text("Casual / League and up").assertIsDisplayed()
        assertTrue("Run-out chance" !in cardReading(), cardReading())
    }

    @Test
    fun aRunoutChanceTooSmallToRoundSaysUnderFiveInSimple() {
        show(state(figures = figures(level = series(0.5, 0.4, 0.01))))
        text("under 5 %").assertIsDisplayed()
    }

    // ---- the layouts --------------------------------------------------------------------------------------------------

    private fun bounds(tag: String) = composeRule.onNodeWithTag(tag, useUnmergedTree = true).fetchSemanticsNode().boundsInRoot

    @Test
    fun at360DpTheRingsAndTheTextSitSideBySide() {
        show(state(), width = 328)

        val ring = bounds(PLAN_RING_POSITION_TAG)
        val runout = bounds(PLAN_GLANCE_RUNOUT_TAG)
        assertTrue(runout.left >= ring.right - 1f, "the run-out block is beside the rings: $runout vs $ring")
        // Nothing is cut off.
        val card = bounds(PLAN_GLANCE_CARD_TAG)
        assertTrue(runout.right <= card.right + 1f && runout.left >= card.left)
    }

    @Test
    fun atAFontScaleOfTwoTheCardStacksAndNothingIsClippedAt320Dp() {
        show(state(figures = figures(you = series(0.78, 0.64, 0.54)), simple = false, unlock = StatsUnlock(30)), width = 288, fontScale = 2f)

        val ring = bounds(PLAN_RING_POSITION_TAG)
        val runout = bounds(PLAN_GLANCE_RUNOUT_TAG)
        assertTrue(runout.top >= ring.bottom - 1f, "the run-out block is below the rings: $runout vs $ring")
        val card = bounds(PLAN_GLANCE_CARD_TAG)
        for (tag in listOf(PLAN_RING_MAKE_TAG, PLAN_RING_POSITION_TAG, PLAN_GLANCE_RUNOUT_TAG)) {
            val box = bounds(tag)
            assertTrue(box.left >= card.left - 1f && box.right <= card.right + 1f, "$tag stays inside the card: $box vs $card")
        }
        // The rings grew past 64 dp for their figures at this text size.
        val density = composeRule.onNodeWithTag(PLAN_RING_MAKE_TAG, useUnmergedTree = true).fetchSemanticsNode().layoutInfo.density.density
        assertTrue(bounds(PLAN_RING_MAKE_TAG).width >= 64f * density - 1f)
        text("With your stats: likely (54 %)").assertIsDisplayed()
    }

    @Test
    fun theLockedCardStacksTheUnlockLineAtLargeTextWithoutClipping() {
        show(state(), width = 288, fontScale = 2f)
        val card = bounds(PLAN_GLANCE_CARD_TAG)
        val unlock = bounds(PLAN_GLANCE_UNLOCK_TAG)
        assertTrue(unlock.left >= card.left - 1f && unlock.right <= card.right + 1f, "$unlock vs $card")
        assertTrue(unlock.height >= 48f * 2f, "the unlock line keeps its 48 dp target (at this density a dp is more than a px)")
    }

    // ---- the taps -----------------------------------------------------------------------------------------------------

    @Test
    fun tappingTheCardOpensTheBreakdownAndTheUnlockLineOpensTheUnlockSheetInstead() {
        var breakdown = 0
        var unlock = 0
        show(state(), onBreakdown = { breakdown++ }, onUnlock = { unlock++ })

        composeRule.onNodeWithTag(PLAN_GLANCE_CARD_TAG).performClick()
        assertEquals(1, breakdown)
        assertEquals(0, unlock)

        composeRule.onNodeWithTag(PLAN_GLANCE_UNLOCK_TAG, useUnmergedTree = true).performClick()
        assertEquals(1, unlock)
        assertEquals(1, breakdown, "the unlock line is a target of its own")
    }

    @Test
    fun theInfoButtonExplainsAverageVersusRunoutAndDoesNotOpenTheBreakdown() {
        var breakdown = 0
        show(state(), onBreakdown = { breakdown++ })

        composeRule.onNodeWithContentDescription("More information: Average or run-out?", useUnmergedTree = true).performClick()
        composeRule.waitForIdle()

        text("Average or run-out?").assertIsDisplayed()
        text(AVERAGE_OR_RUNOUT_EXPLANATION).assertIsDisplayed()
        assertEquals(0, breakdown)
    }

    @Test
    fun theFiguresChangeWhenThePlanDoes() {
        var current by mutableStateOf(state())
        composeRule.setContent {
            MaterialTheme(colorScheme = RunoutDarkColorScheme) {
                Box(modifier = Modifier.width(328.dp)) {
                    PlanGlanceCard(state = current, onOpenBreakdown = {}, onOpenUnlock = {})
                }
            }
        }
        text("85 %").assertIsDisplayed()

        current = state(figures = figures(level = series(0.55, 0.40, 0.30)))
        composeRule.waitForIdle()
        text("55 %").assertIsDisplayed()
        text("Make · Medium").assertIsDisplayed()
        text("Position · Medium").assertIsDisplayed()
    }
}
