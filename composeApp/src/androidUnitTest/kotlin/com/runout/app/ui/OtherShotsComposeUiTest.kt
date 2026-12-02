package com.runout.app.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import com.runout.app.planning.ChoiceDemand
import com.runout.app.planning.PlanFiguresCalculator
import com.runout.app.planning.PlanFiguresRequest
import com.runout.app.planning.ShotChoice
import com.runout.app.planning.ShotChoiceFixtures
import com.runout.app.planning.ShotChoices
import com.runout.app.profile.StatsUnlock
import com.runout.engine.model.BallSetProfile
import com.runout.engine.model.GameRulesState
import com.runout.engine.model.TableLayout
import com.runout.engine.planner.RunoutEstimate
import com.runout.engine.planner.RunoutOdds
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The breakdown's *Other shots* block: on the shot on the table only, up to six shots, and choosing one. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xxhdpi")
class OtherShotsComposeUiTest {

    @get:Rule(order = 0)
    val settleBackgroundWork = SettleBackgroundWorkRule()

    @get:Rule(order = 1)
    val composeRule = createComposeRule()

    private val chosen = mutableListOf<ShotChoice>()
    private val shown = mutableListOf<Boolean>()

    private fun show(layout: TableLayout, rules: GameRulesState = ShotChoiceFixtures.solids, simple: Boolean = true, choices: (ShotChoices) -> ShotChoices = { it }): com.runout.engine.planner.RollingPlanState {
        val plan = ShotChoiceFixtures.plan(layout, rules, horizon = 3)
        val request = PlanFiguresRequest(plan, RunoutOdds.estimateWindow(plan), ShotChoiceFixtures.profile, null)
        val figures = PlanFiguresCalculator.initial(request).copy(levelChances = emptyMap())
        val shotChoices = choices(ShotChoiceFixtures.worked(plan, ChoiceDemand.All))
        val state = PlanBreakdownState(
            plan = plan,
            figures = figures,
            experience = ShotChoiceFixtures.profile.experienceLevel,
            simple = simple,
            unlock = StatsUnlock(0),
            levelProfile = ShotChoiceFixtures.profile,
            youProfile = null,
            ballSet = BallSetProfile.standardPool(),
            shotChoice = ShotChoiceUi(
                choices = shotChoices,
                open = null,
                pro = !simple,
                choosesBall = true,
                ballSet = BallSetProfile.standardPool(),
                onTapPocket = { _, _ -> },
                onDismiss = {},
                onChoose = { chosen += it },
                onOtherShotsShown = { shown += it },
            ),
        )
        composeRule.setContent {
            MaterialTheme(colorScheme = RunoutDarkColorScheme) {
                Box(modifier = Modifier) { PlanBreakdownContent(state = state, onDone = {}, onOpenUnlock = {}) }
            }
        }
        return plan
    }

    private fun otherShotRows() = composeRule.onAllNodes(
        SemanticsMatcher("an other-shot row") { it.config.getOrNull(SemanticsProperties.TestTag)?.startsWith("other-shot-row-") == true },
    ).fetchSemanticsNodes()

    private fun hasOtherShots() = composeRule.onAllNodesWithText(ShotChoiceWording.OTHER_SHOTS).fetchSemanticsNodes().isNotEmpty()

    @Test
    fun theRowOfTheShotOnTheTableEndsWithOtherShotsAndNoOtherRowDoes() {
        val plan = show(ShotChoiceFixtures.sharedPocket)
        val steps = plan.window!!.steps
        assertTrue(steps.size >= 2)
        assertTrue(!hasOtherShots(), "collapsed rows show nothing more")

        composeRule.onNodeWithTag(planBreakdownRowTag(steps[1].targetBall.id)).performClick()
        composeRule.waitForIdle()
        assertTrue(!hasOtherShots(), "later shots depend on the one on the table: no choice on their rows")

        composeRule.onNodeWithTag(planBreakdownRowTag(steps[0].targetBall.id)).performClick()
        composeRule.waitForIdle()
        assertEquals(1, composeRule.onAllNodesWithText(ShotChoiceWording.OTHER_SHOTS).fetchSemanticsNodes().size)
        assertTrue(otherShotRows().isNotEmpty())
    }

    @Test
    fun theBlockListsTheShotsOfEveryPocketWithThePocketNamedAndThePlansChoiceMarked() {
        val plan = show(ShotChoiceFixtures.sharedPocket)
        composeRule.onNodeWithTag(planBreakdownRowTag(plan.focusStep!!.targetBall.id)).performClick()
        composeRule.waitForIdle()

        val rows = otherShotRows()
        assertTrue(rows.size >= 3, "several pockets are on offer: ${rows.size}")
        val pockets = rows.map { it.config.getOrNull(SemanticsProperties.TestTag).orEmpty().substringAfterLast('-') }.toSet()
        assertTrue(pockets.size >= 2, "more than one pocket: $pockets")
        assertEquals(1, composeRule.onAllNodesWithText("Plan's choice", substring = true).fetchSemanticsNodes().size)
        assertTrue(composeRule.onAllNodesWithText(" → ", substring = true).fetchSemanticsNodes().size >= rows.size)
    }

    @Test
    fun theBlockListsAtMostSixShotsEvenWhenManyMore() {
        val plan = show(ShotChoiceFixtures.crowded, ShotChoiceFixtures.openTable)
        composeRule.onNodeWithTag(planBreakdownRowTag(plan.focusStep!!.targetBall.id)).performClick()
        composeRule.waitForIdle()

        assertEquals(6, otherShotRows().size)
    }

    @Test
    fun choosingARowCallsBackWithThatBallAndPocket() {
        val plan = show(ShotChoiceFixtures.sharedPocket)
        composeRule.onNodeWithTag(planBreakdownRowTag(plan.focusStep!!.targetBall.id)).performClick()
        composeRule.waitForIdle()
        val target = otherShotRows().first {
            it.config.getOrNull(SemanticsProperties.Selected) == false
        }
        val tag = target.config.getOrNull(SemanticsProperties.TestTag).orEmpty()

        composeRule.onNodeWithTag(tag).performSemanticsAction(SemanticsActions.OnClick)

        assertEquals(1, chosen.size)
        assertEquals(tag, otherShotRowTag(chosen.single().ballId, chosen.single().pocketId.name))
        assertTrue(!chosen.single().isOnTable)
    }

    @Test
    fun theBreakdownTellsWhenTheBlockComesIntoViewAndWhenItLeaves() {
        val plan = show(ShotChoiceFixtures.sharedPocket)
        val row = planBreakdownRowTag(plan.focusStep!!.targetBall.id)

        composeRule.onNodeWithTag(row).performClick()
        composeRule.waitForIdle()
        assertEquals(listOf(true), shown)

        composeRule.onNodeWithTag(row).performClick()
        composeRule.waitForIdle()
        assertEquals(listOf(true, false), shown)
    }

    @Test
    fun proAddsTheRunoutChanceToEachRowOnceWorkedOutAndSimpleDoesNot() {
        val estimate = RunoutEstimate(nominal = 0.5, positionAware = 0.48, perStep = listOf(0.9, 0.5), coversWholeRack = true)
        val plan = show(ShotChoiceFixtures.sharedPocket, simple = false) { c -> ShotChoices(c.all.map { it.copy(runout = estimate) }) }
        composeRule.onNodeWithTag(planBreakdownRowTag(plan.focusStep!!.targetBall.id)).performClick()
        composeRule.waitForIdle()
        assertTrue(composeRule.onAllNodesWithText("Run-out 48 %").fetchSemanticsNodes().isNotEmpty())
    }

    @Test
    fun simpleShowsNoRunoutChanceOnTheRows() {
        val estimate = RunoutEstimate(nominal = 0.5, positionAware = 0.48, perStep = listOf(0.9, 0.5), coversWholeRack = true)
        val plan = show(ShotChoiceFixtures.sharedPocket, simple = true) { c -> ShotChoices(c.all.map { it.copy(runout = estimate) }) }
        composeRule.onNodeWithTag(planBreakdownRowTag(plan.focusStep!!.targetBall.id)).performClick()
        composeRule.waitForIdle()
        assertTrue(composeRule.onAllNodesWithText("Run-out", substring = true).fetchSemanticsNodes().isEmpty())
    }

    @Test
    fun anEightBallTableWithTwoThreesListsBothWithoutAKeyClash() {
        val plan = show(ShotChoiceFixtures.twins)
        composeRule.onNodeWithTag(planBreakdownRowTag(plan.focusStep!!.targetBall.id)).performClick()
        composeRule.waitForIdle()

        val tags = otherShotRows().map { it.config.getOrNull(SemanticsProperties.TestTag).orEmpty() }
        assertTrue(otherShotRowTag(3, "FOOT_LEFT") in tags, tags.toString())
        assertTrue(otherShotRowTag(103, "FOOT_LEFT") in tags, tags.toString())
        assertEquals(tags.size, tags.toSet().size)
    }
}
