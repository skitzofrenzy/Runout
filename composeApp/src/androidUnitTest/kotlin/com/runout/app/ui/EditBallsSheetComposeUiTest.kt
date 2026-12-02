package com.runout.app.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.performSemanticsAction
import com.runout.engine.math.Vec2
import com.runout.engine.model.Ball
import com.runout.engine.model.BallSetProfile
import com.runout.engine.model.TableLayout
import com.runout.engine.model.TableSpec
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The Edit Balls tray with two balls of one number: the chip says so and a tap still asks to take one ball off. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w384dp-h891dp-xxhdpi")
class EditBallsSheetComposeUiTest {

    @get:Rule(order = 0)
    val settleBackgroundWork = SettleBackgroundWorkRule()

    @get:Rule(order = 1)
    val composeRule = createComposeRule()

    private val table = TableSpec.nineFootPool()
    private val r = table.ballRadiusMeters

    private val layout = TableLayout(
        table,
        listOf(
            Ball(0, Vec2(0.6, 0.6), r),
            Ball(3, Vec2(1.2, 0.4), r),
            Ball(3, Vec2(1.8, 0.9), r, id = Ball.FIRST_DUPLICATE_ID + 3),
            Ball(5, Vec2(2.0, 0.5), r),
        ),
    )

    private fun show(toggled: MutableList<Int> = mutableListOf()) {
        composeRule.setContent {
            MaterialTheme(colorScheme = RunoutDarkColorScheme) {
                EditBallsSheet(
                    currentLayout = layout,
                    ballSet = BallSetProfile.standardPool(),
                    onToggleBall = { toggled += it },
                    onAddMissingCueBall = {},
                    onRequestReset = {},
                    onDismiss = {},
                )
            }
        }
        composeRule.waitForIdle()
    }

    @Test
    fun aNumberOnTheTableTwiceShowsItsCountOnItsChip() {
        show()

        assertEquals(1, composeRule.onAllNodesWithText("3 ×2").fetchSemanticsNodes().size)
        // A number on the table once, and one that is not on it, show no count.
        assertEquals(1, composeRule.onAllNodes(hasText("5") and hasClickAction()).fetchSemanticsNodes().size)
        assertEquals(1, composeRule.onAllNodes(hasText("4") and hasClickAction()).fetchSemanticsNodes().size)
        assertTrue(composeRule.onAllNodesWithText("5 ×", substring = true).fetchSemanticsNodes().isEmpty())
        assertTrue(composeRule.onAllNodesWithText("4 ×", substring = true).fetchSemanticsNodes().isEmpty())

        val chip = composeRule.onAllNodes(hasText("3 ×2")).fetchSemanticsNodes().single()
        assertEquals(listOf("3, 2 balls on the table"), chip.config.getOrNull(SemanticsProperties.ContentDescription))
    }

    @Test
    fun tappingTheChipOfATwinAsksForThatNumberOnly() {
        val toggled = mutableListOf<Int>()
        show(toggled)

        composeRule.onNode(hasText("3 ×2") and hasClickAction()).performSemanticsAction(SemanticsActions.OnClick)
        composeRule.waitForIdle()

        assertEquals(listOf(3), toggled)
    }
}
