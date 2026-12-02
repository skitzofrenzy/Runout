package com.runout.app.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.dp
import com.runout.app.tools.PoolRaceScoreState
import com.runout.app.tools.ShotClockLiveState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The pool race card's foul row, the referee dialogs, and the scorekeeper labels on a narrow phone. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w384dp-h800dp-xxhdpi")
class ScorekeeperFoulsComposeUiTest {

    @get:Rule(order = 0)
    val settleBackgroundWork = SettleBackgroundWorkRule()

    @get:Rule(order = 1)
    val composeRule = createComposeRule()

    private var race by mutableStateOf(PoolRaceScoreState())

    private fun showRace(
        start: PoolRaceScoreState = PoolRaceScoreState(),
        mode: AppDisplayMode = AppDisplayMode.SIMPLE,
    ) {
        race = start
        composeRule.setContent {
            MaterialTheme(colorScheme = RunoutDarkColorScheme) {
                Column(Modifier.fillMaxWidth().padding(16.dp)) {
                    PoolRaceCard(raceState = race, onUpdateRace = { race = it }, displayMode = mode)
                }
            }
        }
    }

    private fun foul(player: Int) =
        composeRule.onNodeWithContentDescription(foulButtonDescription("Player $player")).performClick()

    private fun legalShot(player: Int) =
        composeRule.onNodeWithContentDescription(legalShotButtonDescription("Player $player")).performClick()

    private fun count(player: Int) = composeRule.onNodeWithTag(foulCountTag(player))

    private fun tap(text: String) = composeRule.onNodeWithText(text).performClick()

    /** Two fouls from [player], with the warning confirmed. */
    private fun warnedPlayer(player: Int) {
        foul(player)
        foul(player)
        tap(FOUL_WARNING_CONFIRM)
    }

    @Test
    fun eachPlayerHasAFoulAndALegalShotButtonOfAtLeast48dp() {
        showRace()
        for (player in 1..2) {
            composeRule.onNodeWithContentDescription(foulButtonDescription("Player $player"))
                .assertIsEnabled().assertHeightIsAtLeast(48.dp)
            composeRule.onNodeWithContentDescription(legalShotButtonDescription("Player $player"))
                .assertHeightIsAtLeast(48.dp)
        }
        composeRule.onAllNodesWithText("Fouls in a row").assertCountEquals(2)
        composeRule.onAllNodesWithText("Foul").assertCountEquals(2)
        composeRule.onAllNodesWithText("Legal shot").assertCountEquals(2)
    }

    @Test
    fun legalShotIsDisabledAtZeroAndStaysInPlace() {
        showRace()
        val legal = composeRule.onNodeWithContentDescription(legalShotButtonDescription("Player 1"))
        legal.assertIsNotEnabled()
        val before = legal.getBoundsInRoot()

        foul(1)
        legal.assertIsEnabled()
        assertEquals(before, legal.getBoundsInRoot())

        legalShot(1)
        count(1).assertTextEquals("0")
        legal.assertIsNotEnabled()
    }

    @Test
    fun aFoulCountsForThatPlayerAndShowsAnUndoNotice() {
        showRace()
        foul(1)
        count(1).assertTextEquals("1")
        count(2).assertTextEquals("0")
        composeRule.onNodeWithText(foulSnackbarMessage("Player 1", 1)).assertExists()

        tap("Undo")
        count(1).assertTextEquals("0")
    }

    @Test
    fun theSecondFoulInARowOpensTheWarning() {
        showRace()
        foul(1)
        composeRule.onAllNodesWithTag(foulPillTag(1)).assertCountEquals(0)
        foul(1)

        composeRule.onNodeWithText("Player 1 is on two fouls").assertExists()
        composeRule.onNodeWithText(foulWarningBody("Player 1", AppDisplayMode.SIMPLE)).assertExists()
        composeRule.onNodeWithText("Player warned").assertExists()
        composeRule.onNodeWithText("Undo foul").assertExists()

        tap("Player warned")
        composeRule.onAllNodesWithText("Player 1 is on two fouls").assertCountEquals(0)
        count(1).assertTextEquals("2")
        composeRule.onNodeWithTag(foulPillTag(1)).assertExists()
        composeRule.onAllNodesWithText("On two fouls").assertCountEquals(1)
    }

    @Test
    fun undoingTheWarningGoesBackToOneFoulWithNoPill() {
        showRace()
        foul(1)
        foul(1)
        tap("Undo foul")

        composeRule.onAllNodesWithText("Player 1 is on two fouls").assertCountEquals(0)
        count(1).assertTextEquals("1")
        composeRule.onAllNodesWithTag(foulPillTag(1)).assertCountEquals(0)
    }

    @Test
    fun theWarningCitesTheRuleInPro() {
        showRace(mode = AppDisplayMode.PRO)
        foul(2)
        foul(2)
        composeRule.onNodeWithText("Player 2 is on two fouls").assertExists()
        composeRule.onNodeWithText(foulWarningBody("Player 2", AppDisplayMode.PRO)).assertExists()
        assertTrue(foulWarningBody("Player 2", AppDisplayMode.PRO).endsWith(" (WPA 3.13)"))
        tap("Player warned")
    }

    @Test
    fun aThirdFoulOffersTheRackToTheOpponentAndGivingItClearsBothCounts() {
        showRace()
        foul(2)
        warnedPlayer(1)
        foul(1)

        composeRule.onNodeWithText("Third foul: Player 1 loses the rack").assertExists()
        composeRule.onNodeWithText(thirdFoulBody("Player 1", "Player 2", "9-Ball", AppDisplayMode.SIMPLE)).assertExists()
        assertEquals(0, race.playerTwoRacks)

        tap("Give the rack to Player 2")
        assertEquals(1, race.playerTwoRacks)
        assertEquals(0, race.playerOneRacks)
        count(1).assertTextEquals("0")
        count(2).assertTextEquals("0")
        composeRule.onAllNodesWithText("Third foul: Player 1 loses the rack").assertCountEquals(0)
        composeRule.onNodeWithText(rackGivenMessage("Player 2")).assertExists()
    }

    @Test
    fun undoingAThirdFoulKeepsTheCountAtTwoAndAwardsNothing() {
        showRace()
        warnedPlayer(1)
        foul(1)
        tap("Undo foul")

        composeRule.onAllNodesWithText("Third foul: Player 1 loses the rack").assertCountEquals(0)
        count(1).assertTextEquals("2")
        assertEquals(0, race.playerTwoRacks)
    }

    @Test
    fun theThirdFoulCitesTheRuleForTheGameInPro() {
        showRace(PoolRaceScoreState(gameLabel = "10-Ball"), AppDisplayMode.PRO)
        warnedPlayer(2)
        foul(2)
        composeRule.onNodeWithText(thirdFoulBody("Player 2", "Player 1", "10-Ball", AppDisplayMode.PRO)).assertExists()
        assertTrue(thirdFoulBody("Player 2", "Player 1", "10-Ball", AppDisplayMode.PRO).endsWith(" (WPA 3.13 and 6.10)"))
        assertTrue(thirdFoulBody("Player 2", "Player 1", "9-Ball", AppDisplayMode.PRO).endsWith(" (WPA 3.13 and 5.8)"))
        tap("Undo foul")
    }

    @Test
    fun aRackButtonResetsBothCounts() {
        showRace()
        foul(1)
        foul(2)
        tap("+1 Rack P2")
        count(1).assertTextEquals("0")
        count(2).assertTextEquals("0")
    }

    @Test
    fun resetAndAGameChangeClearTheCounts() {
        showRace()
        foul(1)
        tap("Reset")
        count(1).assertTextEquals("0")

        foul(2)
        tap("10-Ball")
        count(2).assertTextEquals("0")
        assertEquals("10-Ball", race.gameLabel)
    }

    @Test
    fun eightBallCountsFoulsWithNoPillAndNoDialog() {
        showRace(PoolRaceScoreState(gameLabel = "8-Ball"))
        repeat(3) { foul(1) }

        count(1).assertTextEquals("3")
        composeRule.onAllNodesWithTag(foulPillTag(1)).assertCountEquals(0)
        composeRule.onAllNodesWithText("Player 1 is on two fouls").assertCountEquals(0)
        composeRule.onAllNodesWithText("Third foul: Player 1 loses the rack").assertCountEquals(0)
        composeRule.onNodeWithText("8-Ball has no three-foul rule: fouls are counted, with no warning.").assertExists()
    }

    @Test
    fun theNoteUnderTheColumnsFollowsTheGameAndTheMode() {
        showRace()
        composeRule.onNodeWithText("Three fouls in a row lose the rack. Runout warns after the second.").assertExists()
        assertEquals(
            "Three fouls in a row lose the rack. Runout warns after the second. (WPA 3.13)",
            foulRuleNote(PoolRaceScoreState(), AppDisplayMode.PRO),
        )
        assertEquals(
            "8-Ball has no three-foul rule: fouls are counted, with no warning. (WPA 3.13)",
            foulRuleNote(PoolRaceScoreState(gameLabel = "8-Ball"), AppDisplayMode.PRO),
        )
    }

    @Test
    fun bothFoulButtonsAreDisabledOnceTheMatchIsComplete() {
        showRace(PoolRaceScoreState(raceTargetRacks = 5, playerOneRacks = 5))
        composeRule.onNodeWithContentDescription(foulButtonDescription("Player 1")).assertIsNotEnabled()
        composeRule.onNodeWithContentDescription(foulButtonDescription("Player 2")).assertIsNotEnabled()
    }

    @Test
    fun poolRaceLabelsAreNotClippedOrEllipsizedAtTheNarrowWidth() {
        showRace(PoolRaceScoreState(playerOneFouls = 2, playerTwoFouls = 2, playerOneRacks = 6, playerTwoRacks = 6))
        assertAllTextFits()
        composeRule.onNodeWithTag(foulPillTag(1)).assertExists()
        assertSingleLine("Foul", "Legal shot", "+1 Rack P1", "+1 Rack P2", "-1 P1", "-1 P2", "Reset", "On two fouls")
    }

    @Test
    fun snookerHeaderTitleAndBreakDoNotOverlap() {
        composeRule.setContent {
            MaterialTheme(colorScheme = RunoutDarkColorScheme) {
                Column(Modifier.fillMaxWidth().padding(16.dp)) { SnookerCard() }
            }
        }
        assertAllTextFits()
        val title = composeRule.onNodeWithText("Snooker Frame & Break Counter").fetchSemanticsNode().boundsInRoot
        val breakText = composeRule.onNodeWithText("Break: 7 (High: 27)").fetchSemanticsNode().boundsInRoot
        assertTrue("header texts overlap: $title and $breakText", !title.overlaps(breakText))
        assertSingleLine("+3 Green", "+4 Foul", "+7 Black")
    }

    @Test
    fun snookerHeaderKeepsAGapBetweenTheTitleAndTheBreakCount() {
        composeRule.setContent {
            MaterialTheme(colorScheme = RunoutDarkColorScheme) {
                Column(Modifier.fillMaxWidth().padding(16.dp)) { SnookerCard() }
            }
        }
        assertSeparated("Snooker Frame & Break Counter", "Break: 7 (High: 27)")
    }

    @Test
    fun poolHeaderKeepsAGapBetweenTheTitleAndTheStatusBadge() {
        showRace()
        assertSeparated("9-Ball Race to 7", PoolRaceScoreState().hillStatusText)
    }

    @Test
    fun shotClockButtonLabelsAreNotClipped() {
        composeRule.setContent {
            MaterialTheme(colorScheme = RunoutDarkColorScheme) {
                Column(Modifier.fillMaxWidth().padding(16.dp)) {
                    ShotClockSection(shotClock = ShotClockLiveState(), onUpdateClock = {})
                }
            }
        }
        assertAllTextFits()
        assertSingleLine("+30s P1 Extension", "+30s P2 Extension", "Reset Break (60s)")
    }

    @Composable
    private fun SnookerCard() {
        SnookerFrameCard(
            p1Score = 12,
            p2Score = 40,
            activePlayer = 1,
            currentBreak = 7,
            highBreak = 27,
            onSelectStriker = {},
            onPotPoints = {},
            onFoul = {},
            onEndBreak = {},
            onResetFrame = {},
        )
    }

    /** [second] sits on a line below [first], or starts at least the element spacing to the right of it. */
    private fun assertSeparated(first: String, second: String) {
        val firstBounds = composeRule.onNodeWithText(first).fetchSemanticsNode().boundsInRoot
        val secondBounds = composeRule.onNodeWithText(second).fetchSemanticsNode().boundsInRoot
        val gapPx = with(composeRule.density) { RunoutSpacing.Element.toPx() }
        val onNewLine = secondBounds.top >= firstBounds.bottom
        val gap = secondBounds.left - firstBounds.right
        assertTrue(
            "'$first' and '$second' read as one run: $firstBounds and $secondBounds",
            onNewLine || gap >= gapPx - 0.5f,
        )
    }

    private fun Rect.overlaps(other: Rect): Boolean =
        left < other.right && other.left < right && top < other.bottom && other.top < bottom

    private fun layoutOf(node: SemanticsNodeInteraction): TextLayoutResult {
        val results = mutableListOf<TextLayoutResult>()
        val action = node.fetchSemanticsNode().config[SemanticsActions.GetTextLayoutResult].action
        assertNotNull(action)
        action!!.invoke(results)
        return results.single()
    }

    /**
     * Nothing scrolls sideways (a scrolling row is what cut button labels off at the window edge), and every text on
     * screen keeps its characters inside its bounds and the window. Robolectric's default text measuring is coarse, so
     * the no-scroll check is the one that guards the layout; the per-text checks catch ellipsis and wrapping.
     */
    private fun assertAllTextFits() {
        composeRule.onAllNodes(
            SemanticsMatcher.keyIsDefined(SemanticsProperties.HorizontalScrollAxisRange),
            useUnmergedTree = true,
        ).assertCountEquals(0)
        val rootWidth = composeRule.onRoot().fetchSemanticsNode().boundsInRoot.right
        val nodes = composeRule
            .onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsActions.GetTextLayoutResult), useUnmergedTree = true)
            .fetchSemanticsNodes()
        assertTrue(nodes.isNotEmpty())
        for (node in nodes) {
            val results = mutableListOf<TextLayoutResult>()
            node.config[SemanticsActions.GetTextLayoutResult].action?.invoke(results)
            val layout = results.single()
            val text = layout.layoutInput.text.text
            for (line in 0 until layout.lineCount) {
                assertFalse("'$text' is ellipsized", layout.isLineEllipsized(line))
                assertTrue("'$text' is cut short", layout.getLineRight(line) <= node.size.width + 1f)
            }
            assertTrue("'$text' runs past the window edge", node.boundsInRoot.right <= rootWidth + 0.5f)
            assertTrue("'$text' starts left of the window", node.boundsInRoot.left >= -0.5f)
        }
    }

    private fun assertSingleLine(vararg labels: String) {
        for (label in labels) {
            val node = composeRule.onAllNodesWithText(label, useUnmergedTree = true)[0]
            assertEquals("'$label' wraps", 1, layoutOf(node).lineCount)
        }
    }
}
