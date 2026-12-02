package com.runout.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.compose.ui.unit.dp
import com.runout.app.planning.ChoiceDemand
import com.runout.app.planning.ChoiceFigures
import com.runout.app.planning.ShotChoice
import com.runout.app.planning.ShotChoiceCache
import com.runout.app.planning.ShotChoiceCalculator
import com.runout.app.planning.ShotChoiceFixtures
import com.runout.app.planning.ShotChoiceFixtures.footLeft
import com.runout.app.planning.ShotChoiceFixtures.headRight
import com.runout.app.planning.ShotChoices
import com.runout.engine.model.BallSetProfile
import com.runout.engine.model.PocketId
import com.runout.engine.planner.RunoutEstimate
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The pocket chooser card over the table: its title, its rows, where it sits and how it closes. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xxhdpi")
class PocketChooserComposeUiTest {

    @get:Rule(order = 0)
    val settleBackgroundWork = SettleBackgroundWorkRule()

    @get:Rule(order = 1)
    val composeRule = createComposeRule()

    // The table area is 360 x 240 dp; a pocket in its top right corner.
    private val anchor = Offset(1000f, 40f)

    private val chosen = mutableListOf<ShotChoice>()
    private var dismissals = 0

    private fun ui(
        choices: ShotChoices,
        pocket: PocketId? = headRight,
        pro: Boolean = false,
    ) = ShotChoiceUi(
        choices = choices,
        open = pocket?.let { PocketChooserOpen(it, anchor) },
        pro = pro,
        choosesBall = true,
        ballSet = BallSetProfile.standardPool(),
        onTapPocket = { _, _ -> },
        onDismiss = { dismissals++ },
        onChoose = { chosen += it },
    )

    private fun show(ui: ShotChoiceUi) {
        composeRule.setContent {
            MaterialTheme(colorScheme = RunoutDarkColorScheme) {
                Box(modifier = Modifier.width(360.dp).height(240.dp).testTag(TABLE_TAG)) {
                    PocketChooserHost(ui = ui, modifier = Modifier.fillMaxSize()) {
                        Box(modifier = Modifier.fillMaxSize().background(Color(0xFF0B6623)))
                    }
                }
            }
        }
    }

    private fun worked(layout: com.runout.engine.model.TableLayout, pocket: PocketId = headRight) =
        ShotChoiceFixtures.worked(ShotChoiceFixtures.plan(layout), ChoiceDemand.Pocket(pocket))

    private fun rowTop(ballId: Int): Float =
        composeRule.onNodeWithTag(pocketChooserRowTag(ballId)).fetchSemanticsNode().boundsInRoot.top

    // ---- what the card holds ------------------------------------------------------------------------------------------

    @Test
    fun theCardIsTitledByItsPocketAndHasOneRowPerBallBestScoreFirst() {
        val choices = worked(ShotChoiceFixtures.sharedPocket)
        val expected = choices.rows(ChoiceDemand.Pocket(headRight), POCKET_CHOOSER_MAX_ROWS).rows.map { it.ballId }
        assertEquals(2, expected.size)
        show(ui(choices))

        composeRule.onNodeWithText("Into Head Right").assertIsDisplayed()
        for (id in expected) composeRule.onNodeWithTag(pocketChooserRowTag(id)).assertIsDisplayed()
        assertTrue(rowTop(expected[0]) < rowTop(expected[1]), "sorted by the planner's score: $expected")
        // Each row has the figures in the step bar's words.
        assertEquals(2, composeRule.onAllNodesWithText("Make ", substring = true).fetchSemanticsNodes().size)
    }

    @Test
    fun theCardNeverCoversItsPocketAndStaysInsideTheTable() {
        show(ui(worked(ShotChoiceFixtures.sharedPocket)))
        composeRule.waitForIdle()

        val card = composeRule.onNodeWithTag(POCKET_CHOOSER_TAG).fetchSemanticsNode().boundsInRoot
        assertFalse(card.contains(anchor), "the card $card is not over the pocket at $anchor")
        val table = composeRule.onNodeWithTag(TABLE_TAG).fetchSemanticsNode().boundsInRoot
        assertTrue(card.left >= table.left && card.right <= table.right && card.top >= table.top && card.bottom <= table.bottom, "inside $table: $card")
    }

    @Test
    fun thePlansChoiceIsMarkedOnceAndTheShotOnTheTableIsTheSelectedRadio() {
        // Both 3s go into Foot Left: the planner's pick, the 3, is also the shot on the table.
        val choices = worked(ShotChoiceFixtures.twins, footLeft)
        val rows = choices.rows(ChoiceDemand.Pocket(footLeft), POCKET_CHOOSER_MAX_ROWS).rows
        assertEquals(1, rows.count { it.isOnTable })
        assertEquals(1, rows.count { it.isPlanChoice })
        show(ui(choices, pocket = footLeft))

        val selected = composeRule.onAllNodes(SemanticsMatcher("a selected row") {
            it.config.getOrNull(SemanticsProperties.Selected) == true && it.config.getOrNull(SemanticsProperties.TestTag)?.startsWith("pocket-chooser-row-") == true
        }).fetchSemanticsNodes()
        assertEquals(1, selected.size)
        for (row in rows) {
            val node = composeRule.onNodeWithTag(pocketChooserRowTag(row.ballId)).fetchSemanticsNode()
            assertEquals(row.isOnTable, node.config.getOrNull(SemanticsProperties.Selected))
            assertEquals(androidx.compose.ui.semantics.Role.RadioButton, node.config.getOrNull(SemanticsProperties.Role))
        }
        assertEquals(1, composeRule.onAllNodesWithText("Plan's choice", substring = true).fetchSemanticsNodes().size)
    }

    @Test
    fun aRowIsOneNodeThatReadsTheBallTheFiguresAndTheSelection() {
        val choices = worked(ShotChoiceFixtures.twins, footLeft)
        val row = choices.rows(ChoiceDemand.Pocket(footLeft), POCKET_CHOOSER_MAX_ROWS).rows.first { it.isOnTable }
        show(ui(choices, pocket = footLeft))

        val reading = composeRule.onNodeWithTag(pocketChooserRowTag(row.ballId)).fetchSemanticsNode()
            .config.getOrNull(SemanticsProperties.ContentDescription)?.first().orEmpty()
        assertTrue(reading.startsWith("Ball ${row.ballNumber}, make "), reading)
        assertTrue(reading.endsWith("plan's choice, selected"), reading)
    }

    @Test
    fun positionReadsAnEllipsisUntilItIsWorkedOut() {
        val plan = ShotChoiceFixtures.plan(ShotChoiceFixtures.sharedPocket)
        show(ui(ShotChoiceCache().merge(plan, ShotChoiceCalculator.quick(plan), planRunout = null)))

        assertEquals(2, composeRule.onAllNodesWithText("Position …", substring = true).fetchSemanticsNodes().size)
    }

    @Test
    fun proAddsTheRunoutChanceOfThePlanPinnedToEachShotOnceItIsWorkedOutAndSimpleDoesNot() {
        val worked = worked(ShotChoiceFixtures.sharedPocket)
        val estimate = RunoutEstimate(nominal = 0.5, positionAware = 0.48, perStep = listOf(0.9, 0.5), coversWholeRack = true)
        val withRunout = ShotChoices(worked.all.map { if (it.pocketId == headRight && it.figures == ChoiceFigures.WORKED) it.copy(runout = estimate) else it })

        show(ui(withRunout, pro = true))

        assertEquals(2, composeRule.onAllNodesWithText("Run-out 48 %").fetchSemanticsNodes().size)
    }

    @Test
    fun simpleLeavesTheRunoutChanceOut() {
        val worked = worked(ShotChoiceFixtures.sharedPocket)
        val estimate = RunoutEstimate(nominal = 0.5, positionAware = 0.48, perStep = listOf(0.9, 0.5), coversWholeRack = true)
        show(ui(ShotChoices(worked.all.map { it.copy(runout = estimate) }), pro = false))

        assertTrue(composeRule.onAllNodesWithText("Run-out", substring = true).fetchSemanticsNodes().isEmpty())
    }

    // ---- choosing and closing --------------------------------------------------------------------------------------------

    @Test
    fun tappingARowChoosesThatBallAndNothingElse() {
        val choices = worked(ShotChoiceFixtures.sharedPocket)
        val other = choices.rows(ChoiceDemand.Pocket(headRight), POCKET_CHOOSER_MAX_ROWS).rows.first { !it.isOnTable }
        show(ui(choices))

        composeRule.onNodeWithTag(pocketChooserRowTag(other.ballId)).performClick()

        assertEquals(listOf(other.key), chosen.map { it.key })
        assertEquals(0, dismissals, "the host closes the card by the choice, not by a dismissal")
    }

    @Test
    fun aTapOnEmptyClothClosesTheCardButATapOnTheCardDoesNot() {
        show(ui(worked(ShotChoiceFixtures.sharedPocket)))

        composeRule.onNodeWithText("Into Head Right").performClick()
        assertEquals(0, dismissals)

        composeRule.onNodeWithTag(TABLE_TAG).performTouchInput { click(Offset(60f, 650f)) }
        composeRule.waitForIdle()
        assertEquals(1, dismissals)
    }

    @Test
    fun aDragOnTheTableClosesTheCard() {
        show(ui(worked(ShotChoiceFixtures.sharedPocket)))

        composeRule.onNodeWithTag(TABLE_TAG).performTouchInput { swipe(Offset(60f, 600f), Offset(300f, 600f)) }
        composeRule.waitForIdle()

        assertTrue(dismissals >= 1)
    }

    @Test
    fun noCardIsDrawnWhileNoPocketIsOpen() {
        show(ui(worked(ShotChoiceFixtures.sharedPocket), pocket = null))

        assertTrue(composeRule.onAllNodesWithText("Into Head Right").fetchSemanticsNodes().isEmpty())
        composeRule.onNodeWithTag(TABLE_TAG).performTouchInput { click(Offset(60f, 650f)) }
        assertEquals(0, dismissals, "nothing to close")
    }

    // ---- two balls with one number ------------------------------------------------------------------------------------------

    @Test
    fun twoBallsWithOneNumberGetARowEachWithoutAKeyClashAndChooseByTheirOwnId() {
        val choices = worked(ShotChoiceFixtures.twins, pocket = footLeft)
        show(ui(choices, pocket = footLeft))

        composeRule.onNodeWithTag(pocketChooserRowTag(3)).assertIsDisplayed()
        composeRule.onNodeWithTag(pocketChooserRowTag(103)).assertIsDisplayed()
        assertEquals(2, composeRule.onAllNodesWithText("Make ", substring = true).fetchSemanticsNodes().size)

        composeRule.onNodeWithTag(pocketChooserRowTag(103)).performClick()

        assertEquals(listOf(103), chosen.map { it.ballId })
        assertEquals(listOf(3), chosen.map { it.ballNumber })
    }

    private companion object {
        const val TABLE_TAG: String = "chooser-test-table"
    }
}
