package com.runout.app.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.dp
import com.runout.engine.model.PlayerProfile
import com.runout.engine.model.TableSpec
import com.runout.engine.physics.TipOffset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * The speed label stays whole in the narrow right-hand column of the cue-ball panel on a 384 dp phone.
 *
 * In portrait the panel is the screen less the 16 dp page margins and the panel's own 12 dp padding on each side
 * (384 - 32 - 24 = 328 dp), and that row holds the 128 dp tip selector and a 12 dp gap beside the speed column. The
 * panel can also sit inside a card with a further 12 dp of padding per side, which leaves 160 dp for the column; the
 * block is tested at that tighter width.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w384dp-h800dp-xxhdpi")
class SpeedControlNarrowColumnComposeUiTest {

    @get:Rule(order = 0)
    val settleBackgroundWork = SettleBackgroundWorkRule()

    @get:Rule(order = 1)
    val composeRule = createComposeRule()

    private fun assertWholeLabel(text: String) {
        val node = composeRule.onNodeWithText(text).assertExists().fetchSemanticsNode()
        val results = mutableListOf<TextLayoutResult>()
        val read = node.config.getOrNull(SemanticsActions.GetTextLayoutResult)?.action?.invoke(results)
        assertEquals(true, read)
        val layout = results.single()
        assertFalse("\"$text\" is ellipsized", layout.hasVisualOverflow)
        assertFalse("\"$text\" is cut short", layout.didOverflowWidth)
        assertEquals("\"$text\" wraps onto more than one line", 1, layout.lineCount)
    }

    private fun showBlock(units: Double, mode: AppDisplayMode, isAuto: Boolean) {
        composeRule.setContent {
            MaterialTheme(colorScheme = RunoutDarkColorScheme) {
                Box(Modifier.width(NARROW_COLUMN_WIDTH)) {
                    SpeedStepControlBlock(
                        snappedSpeed = units,
                        formattedSpeed = PlayerProfile.formatSpeedUnits(units),
                        speedWord = speedWordForUnits(units),
                        tableSpec = TableSpec.nineFootPool(),
                        displayMode = mode,
                        isAuto = isAuto,
                        onUpdateSpeedUnits = {},
                    )
                }
            }
        }
    }

    @Test
    fun theSpeedLabelIsShownWholeInTheNarrowColumn() {
        showBlock(7.5, AppDisplayMode.SIMPLE, isAuto = false)
        assertWholeLabel("Speed: 7.5/10 (Firm)")
    }

    @Test
    fun aLongerSpeedLabelAndTheProReadoutFitTheNarrowColumn() {
        showBlock(6.25, AppDisplayMode.PRO, isAuto = true)
        assertWholeLabel("Speed: 6.25/10 (Medium)")
        composeRule.onNodeWithText("Auto").assertExists()
    }

    @Test
    fun theWholeCueBallPanelShowsTheSpeedLabelOnA384dpPhone() {
        composeRule.setContent {
            MaterialTheme(colorScheme = RunoutDarkColorScheme) {
                Box(Modifier.width(PANEL_WIDTH)) {
                    CueBallSandboxPanel(
                        activeTip = TipOffset(),
                        defaultTip = null,
                        customTipOffset = null,
                        activeSpeedUnits = 7.5,
                        speedUnitsOverride = 7.5,
                        lockedTargetBallNumber = null,
                        hasOverrides = true,
                        onUpdateTip = {},
                        onUpdateSpeedUnits = {},
                        onResetDefaults = {},
                        onClose = {},
                    )
                }
            }
        }
        assertWholeLabel("Speed: 7.5/10 (Firm)")
        composeRule.onNodeWithText("Manual").assertExists()
        composeRule.onNodeWithText("Rolls", substring = true).assertExists()
    }

    private companion object {
        val NARROW_COLUMN_WIDTH = 160.dp
        val PANEL_WIDTH = 328.dp
    }
}
