package com.runout.app.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import com.runout.app.planning.PlanFigures
import com.runout.app.planning.PlanFiguresCalculator
import com.runout.app.planning.PlanFiguresRequest
import com.runout.app.planning.SeriesFigures
import com.runout.app.profile.StatsUnlock
import com.runout.engine.model.BallSetProfile
import com.runout.engine.model.ExperienceLevel
import com.runout.engine.model.PlayerProfile
import com.runout.engine.model.ShaftType
import com.runout.engine.planner.RollingRunoutPlanner
import com.runout.engine.planner.RunoutOdds
import com.runout.engine.planner.SeriesStep
import kotlin.math.roundToInt
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The plan breakdown: its header, its rows, expanding a row, and the sheet that holds them. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xxhdpi")
class PlanBreakdownComposeUiTest {

    @get:Rule(order = 0)
    val settleBackgroundWork = SettleBackgroundWorkRule()

    @get:Rule(order = 1)
    val composeRule = createComposeRule()

    private val scenario = SampleLayouts.all.first()
    private val level = PlayerProfile.fromQuestionnaire(ExperienceLevel.INTERMEDIATE, ShaftType.STANDARD, 3, 3)
    private val plan = RollingRunoutPlanner.start(scenario.layout, scenario.rulesState, level, horizon = 3)
    private val chances = mapOf(ExperienceLevel.BEGINNER to 0.18, ExperienceLevel.INTERMEDIATE to 0.52, ExperienceLevel.ADVANCED to 0.81)

    private fun figures(you: Boolean = false, levelChances: Map<ExperienceLevel, Double>? = chances): PlanFigures {
        val request = PlanFiguresRequest(plan, RunoutOdds.estimateWindow(plan), level, if (you) level else null)
        val base = PlanFiguresCalculator.initial(request)
        val yourSeries = base.level?.let { own ->
            SeriesFigures(
                own.steps.map { it.copy(makeProbability = (it.makeProbability - 0.07).coerceAtLeast(0.0), positionChance = it.positionChance?.let { p -> p - 0.05 }) },
                own.estimate,
            )
        }
        return base.copy(you = if (you) yourSeries else null, levelChances = levelChances)
    }

    private fun state(
        figures: PlanFigures = figures(),
        simple: Boolean = true,
        unlock: StatsUnlock = StatsUnlock(12),
        plan: com.runout.engine.planner.RollingPlanState = this.plan,
    ) = PlanBreakdownState(
        plan = plan,
        figures = figures,
        experience = ExperienceLevel.INTERMEDIATE,
        simple = simple,
        unlock = unlock,
        levelProfile = level,
        youProfile = null,
        ballSet = BallSetProfile.standardPool(),
    )

    private fun show(state: PlanBreakdownState, onDone: () -> Unit = {}, onUnlock: () -> Unit = {}) {
        composeRule.setContent {
            MaterialTheme(colorScheme = RunoutDarkColorScheme) {
                Box(modifier = Modifier) {
                    PlanBreakdownContent(state = state, onDone = onDone, onOpenUnlock = onUnlock)
                }
            }
        }
    }

    private fun has(text: String, substring: Boolean = false): Boolean =
        composeRule.onAllNodesWithText(text, substring = substring).fetchSemanticsNodes().isNotEmpty()

    private fun rowNode(ball: Int) = composeRule.onNodeWithTag(planBreakdownRowTag(ball))

    private val steps get() = plan.window!!.steps

    private fun figuresText(step: com.runout.engine.planner.PlannedShotStep): String {
        val make = (step.uncertainty.makeProbability * 100.0).roundToInt()
        val makeTier = PlanGlanceWording.tier(step.uncertainty.makeProbability).label
        val position = step.positionChance
        return if (position == null) {
            "Make $make % $makeTier · Last ball"
        } else {
            "Make $make % $makeTier · Position ${(position * 100.0).roundToInt()} % ${PlanGlanceWording.tier(position).label}"
        }
    }

    // ---- the header ---------------------------------------------------------------------------------------------------

    @Test
    fun theHeaderNamesTheShotsExplainsTheRowsAndGivesTheLevel() {
        show(state())

        composeRule.onNodeWithText("Plan breakdown").assertIsDisplayed()
        composeRule.onNodeWithText("Done").assertIsDisplayed()
        val last = steps.last().stepNumber
        val first = steps.first().stepNumber
        val covers = RunoutOdds.estimateWindow(plan)?.coversWholeRack != false
        composeRule.onNodeWithText(PlanBreakdownWording.subtitle(first, last, covers)).assertIsDisplayed()
        composeRule.onNodeWithText(PlanBreakdownWording.FIRST_LINE).assertIsDisplayed()
        composeRule.onNodeWithText("Casual / League and up").assertIsDisplayed()
        composeRule.onNodeWithText(PlanBreakdownWording.LEVEL_GUIDE).assertIsDisplayed()
        // Simple has no three chances line, and the locked stats show the unlock line.
        assertTrue(!has("New to Pool", substring = true))
        composeRule.onNodeWithText("Unlock your stats: 12 of 20 shots").assertIsDisplayed()
    }

    @Test
    fun theProHeaderListsTheThreeLevelChancesAndMarksTheYourLevel() {
        show(state(simple = false, unlock = StatsUnlock(30)))

        composeRule.onNodeWithText(
            "New to Pool 18 % · Casual / League 52 % (your level) · Advanced / Competitive 81 %",
            substring = true,
        ).assertIsDisplayed()
        assertTrue(!has("Unlock your stats", substring = true))
    }

    @Test
    fun theProHeaderEndsWithYourChanceWhenUnlocked() {
        show(state(figures = figures(you = true), simple = false, unlock = StatsUnlock(30)))
        val you = figures(you = true).you?.runoutChance ?: error("a you series")
        composeRule.onNodeWithText(" · You ${PlanGlanceWording.percent(you)}", substring = true).assertIsDisplayed()
    }

    // ---- the rows -----------------------------------------------------------------------------------------------------

    @Test
    fun everyShotHasARowInPlayingOrderWithTheStepBarsFigures() {
        show(state())

        steps.forEachIndexed { index, step ->
            rowNode(step.targetBall.number).assertIsDisplayed()
            composeRule.onNodeWithText(figuresText(step)).assertIsDisplayed()
            val title = PlanBreakdownWording.rowTitle(step, onTable = index == 0, edited = false)
            composeRule.onNodeWithText(title).assertIsDisplayed()
        }
        assertEquals(1, composeRule.onAllNodesWithText(" · on the table", substring = true).fetchSemanticsNodes().size)
    }

    @Test
    fun aRowReadsItselfToTalkBackAndExpandsAndCollapsesOnTap() {
        show(state())
        val first = steps.first()

        val reading = rowNode(first.targetBall.number).fetchSemanticsNode().config.getOrNull(SemanticsProperties.ContentDescription)?.joinToString(" ").orEmpty()
        assertTrue("on the table" in reading && "Make " in reading && reading.endsWith("Collapsed."), reading)
        assertEquals("Collapsed", rowNode(first.targetBall.number).fetchSemanticsNode().config.getOrNull(SemanticsProperties.StateDescription))

        assertTrue(!has("Cut"))
        rowNode(first.targetBall.number).performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Shot").assertIsDisplayed()
        composeRule.onNodeWithText("Position").assertIsDisplayed()
        composeRule.onNodeWithText("Cut").assertIsDisplayed()
        composeRule.onNodeWithText("Distance").assertIsDisplayed()
        assertEquals("Expanded", rowNode(first.targetBall.number).fetchSemanticsNode().config.getOrNull(SemanticsProperties.StateDescription))

        rowNode(first.targetBall.number).performClick()
        composeRule.waitForIdle()
        assertTrue(!has("Cut"))
    }

    @Test
    fun twoBallsWithOneNumberGetARowEachAndOpenOneAtATime() {
        // 8-Ball, solids, with a spare 3: both 3s are planned before the 8 and each has its own row.
        val table = com.runout.engine.model.TableSpec.nineFootPool()
        val r = table.ballRadiusMeters
        fun ball(number: Int, x: Double, y: Double, id: Int = number) =
            com.runout.engine.model.Ball(number, com.runout.engine.math.Vec2(x, y), r, id = id)
        val layout = com.runout.engine.model.TableLayout(
            table,
            listOf(ball(0, 1.27, 0.635), ball(3, 2.30, 0.20), ball(3, 0.25, 1.05, id = 103), ball(8, 1.27, 1.05)),
        )
        val rules = com.runout.engine.model.GameRulesState(
            com.runout.engine.model.GameType.EIGHT_BALL,
            com.runout.engine.model.EightBallGroup.SOLIDS,
        )
        val twinPlan = RollingRunoutPlanner.start(layout, rules, level, horizon = 3)
        val twinSteps = twinPlan.window!!.steps
        assertEquals(setOf(3, 103), twinSteps.filter { it.targetBall.number == 3 }.map { it.targetBall.id }.toSet())
        val request = PlanFiguresRequest(twinPlan, RunoutOdds.estimateWindow(twinPlan), level, null)
        show(state(figures = PlanFiguresCalculator.initial(request), plan = twinPlan))

        rowNode(3).assertExists()
        rowNode(103).assertExists()
        rowNode(3).performClick()
        composeRule.waitForIdle()
        assertEquals("Expanded", rowNode(3).fetchSemanticsNode().config.getOrNull(SemanticsProperties.StateDescription))
        assertEquals("Collapsed", rowNode(103).fetchSemanticsNode().config.getOrNull(SemanticsProperties.StateDescription))
    }

    @Test
    fun anExpandedSimpleRowShowsAtMostFourLinesAPartInWords() {
        show(state())
        rowNode(steps.first().targetBall.number).performClick()
        composeRule.waitForIdle()

        val lines = composeRule.onAllNodes(SemanticsMatcher("a name and value line") {
            it.config.getOrNull(SemanticsProperties.ContentDescription)?.any { text -> text.matches(Regex("^[A-Za-z ]+: .+")) } == true
        }).fetchSemanticsNodes()
        val shotLines = lines.map { it.config.getOrNull(SemanticsProperties.ContentDescription)?.first().orEmpty() }
        assertTrue(shotLines.size in 3..8, shotLines.toString())
        assertTrue(shotLines.any { it.startsWith("Cut: ") && it.removePrefix("Cut: ") in listOf("Almost straight", "Gentle cut", "Medium cut", "Thin cut") }, shotLines.toString())
        assertTrue(shotLines.none { "°" in it && it.startsWith("Cut") }, "Simple words the cut, no degrees: $shotLines")
    }

    @Test
    fun anExpandedProRowGivesTheCutInDegrees() {
        show(state(simple = false))
        rowNode(steps.first().targetBall.number).performClick()
        composeRule.waitForIdle()

        composeRule.onNode(hasContentDescription("Cut: ", substring = true)).assertIsDisplayed()
        val cut = composeRule.onNode(hasContentDescription("Cut: ", substring = true)).fetchSemanticsNode()
            .config.getOrNull(SemanticsProperties.ContentDescription)?.first().orEmpty()
        assertTrue(cut.endsWith("°"), cut)
    }

    @Test
    fun theLastBallsRowSaysLastBallAndItsPositionBlockIsOneLine() {
        val last = steps.last()
        val lastBall = last.copy(positionChance = null)
        val window = plan.window?.copy(steps = steps.dropLast(1) + lastBall) ?: error("a window")
        val lastBallPlan = plan.copy(window = window)
        val base = figures()
        val level = base.level?.let { own ->
            own.copy(steps = own.steps.map { s -> if (s.stepNumber == last.stepNumber) s.copy(positionChance = null) else s })
        }
        show(state(plan = lastBallPlan, figures = base.copy(steps = window.steps, level = level)))

        composeRule.onNodeWithText(figuresText(lastBall)).assertExists()
        rowNode(last.targetBall.number).performSemanticsAction(SemanticsActions.OnClick)
        composeRule.waitForIdle()
        composeRule.onNodeWithText(PlanBreakdownWording.LAST_BALL_POSITION).assertExists()
    }

    @Test
    fun whenUnlockedARowGetsAYouLineInWordsForSimpleAndFiguresForPro() {
        show(state(figures = figures(you = true), unlock = StatsUnlock(30)))
        val simpleLines = composeRule.onAllNodesWithText("With your stats: ", substring = true).fetchSemanticsNodes()
        assertTrue(simpleLines.size >= steps.size, "one line a row")
    }

    @Test
    fun theProYouLineGivesBothFigures() {
        val f = figures(you = true)
        show(state(figures = f, simple = false, unlock = StatsUnlock(30)))
        val you: SeriesStep = f.you?.steps?.first() ?: error("a you series")
        val expected = PlanBreakdownWording.youProLine(you, com.runout.app.profile.StatsSettled.EARLY)
        composeRule.onNodeWithText(expected).assertIsDisplayed()
    }

    @Test
    fun doneCloses() {
        var done = 0
        show(state(), onDone = { done++ })
        composeRule.onNodeWithTag(PLAN_BREAKDOWN_DONE_TAG).performClick()
        assertEquals(1, done)
    }

    @Test
    fun theUnlockLineInTheBreakdownOpensTheUnlockSheetRoute() {
        var unlock = 0
        show(state(), onUnlock = { unlock++ })
        composeRule.onNodeWithTag(PLAN_GLANCE_UNLOCK_TAG).performClick()
        assertEquals(1, unlock)
    }

    // ---- the sheet ----------------------------------------------------------------------------------------------------

    @Test
    fun theSheetOpensWithTheBreakdownAndItsRowsExpandInPlace() {
        composeRule.setContent {
            MaterialTheme(colorScheme = RunoutDarkColorScheme) {
                PlanBreakdownSheet(state = state(), onDismiss = {}, onOpenUnlock = {})
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithText("Plan breakdown").assertIsDisplayed()
        val first = steps.first()
        composeRule.onNodeWithText(figuresText(first)).assertIsDisplayed()
        // Touches do not reach a sheet's window in a unit test: act through the click action.
        rowNode(first.targetBall.number).performSemanticsAction(SemanticsActions.OnClick)
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Cut").assertIsDisplayed()
    }
}
