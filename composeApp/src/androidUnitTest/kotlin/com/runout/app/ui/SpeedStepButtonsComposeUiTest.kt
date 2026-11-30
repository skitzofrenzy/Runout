package com.runout.app.ui

import android.os.Looper
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.AndroidUiDispatcher
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertTouchHeightIsEqualTo
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.assertTouchWidthIsEqualTo
import androidx.compose.ui.test.down
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.moveTo
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.up
import androidx.compose.ui.unit.dp
import com.runout.engine.model.PlayerProfile
import com.runout.engine.model.TableSpec
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import org.junit.After
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** The speed step buttons are real buttons that move a quarter unit; the speed slider shows its value while dragged. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xxhdpi")
class SpeedStepButtonsComposeUiTest {

    @get:Rule
    val composeRule = createComposeRule()

    /**
     * Background work started by other tests can finish just after one ends; its result is handed to the main thread
     * through Compose's shared UI dispatcher. Keep the main looper turning for a moment so late results land here
     * instead of stalling a later test.
     */
    @After
    fun letLateBackgroundWorkLand() {
        repeat(DRAIN_ROUNDS) {
            CoroutineScope(AndroidUiDispatcher.Main).launch { }
            shadowOf(Looper.getMainLooper()).idle()
            Thread.sleep(DRAIN_PAUSE_MS)
        }
        shadowOf(Looper.getMainLooper()).idle()
    }

    private var units by mutableStateOf(7.0)

    private fun show(start: Double, mode: AppDisplayMode = AppDisplayMode.SIMPLE) {
        units = start
        composeRule.setContent {
            MaterialTheme(colorScheme = RunoutDarkColorScheme) {
                SpeedStepControlBlock(
                    snappedSpeed = units,
                    formattedSpeed = PlayerProfile.formatSpeedUnits(units),
                    speedWord = speedWordForUnits(units),
                    tableSpec = TableSpec.nineFootPool(),
                    displayMode = mode,
                    isAuto = false,
                    onUpdateSpeedUnits = { next -> if (next != null) units = next },
                )
            }
        }
    }

    private fun harder() = composeRule.onNodeWithContentDescription(SPEED_INCREASE_LABEL)

    private fun softer() = composeRule.onNodeWithContentDescription(SPEED_DECREASE_LABEL)

    private fun speedSlider() = composeRule.onNodeWithContentDescription(SPEED_SLIDER_LABEL)

    @Test
    fun theButtonsShowNoStepValueAndAreNamedForTheirEffect() {
        show(7.0)
        harder().assertExists()
        softer().assertExists()
        composeRule.onAllNodesWithText("+.5", substring = true).assertCountEquals(0)
        composeRule.onAllNodesWithText("−.5", substring = true).assertCountEquals(0)
        composeRule.onAllNodesWithText("0.25", substring = true).assertCountEquals(0)
        // The glyphs are hidden from accessibility; only the descriptions are announced.
        composeRule.onAllNodesWithText("+").assertCountEquals(0)
    }

    @Test
    fun theButtonsAreButtonsWithTargetsOfAtLeast48dp() {
        show(7.0)
        for (button in listOf(softer(), harder())) {
            button
                .assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Button))
                .assertTouchWidthIsEqualTo(48.dp)
                .assertTouchHeightIsEqualTo(48.dp)
        }
    }

    @Test
    fun eachPressMovesOneQuarterAndTheReadoutShowsUpToTwoDecimals() {
        show(7.0)
        composeRule.onNodeWithText("Speed: 7/10 (Medium)").assertExists()

        harder().performClick()
        composeRule.onNodeWithText("Speed: 7.25/10 (Firm)").assertExists()
        harder().performClick()
        composeRule.onNodeWithText("Speed: 7.5/10 (Firm)").assertExists()
        softer().performClick()
        softer().performClick()
        softer().performClick()
        composeRule.onNodeWithText("Speed: 6.75/10 (Medium)").assertExists()
    }

    @Test
    fun theHarderButtonIsDisabledAtTheTopOfTheScale() {
        show(9.75)
        harder().assertIsEnabled().performClick()
        composeRule.onNodeWithText("Speed: 10/10 (Power)").assertExists()
        harder().assertIsNotEnabled()
        softer().assertIsEnabled()
    }

    @Test
    fun theSofterButtonIsDisabledAtTheBottomOfTheScale() {
        show(0.25)
        softer().assertIsEnabled().performClick()
        composeRule.onNodeWithText("Speed: 0/10 (Touch)").assertExists()
        softer().assertIsNotEnabled()
        harder().assertIsEnabled()
    }

    @Test
    fun theSliderStateDescriptionIsTheSpeedInWords() {
        show(7.25)
        speedSlider().assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "7.25, Firm"))
    }

    @Test
    fun draggingTheSpeedSliderShowsTheSpeedAndItsWordInSimpleAndHidesItOnRelease() {
        show(7.25)
        speedSlider().performTouchInput { down(center) }
        composeRule.waitForIdle()
        // Pressing does not move the thumb: the bubble shows where it is.
        composeRule.onNodeWithTag(RUNOUT_SLIDER_BUBBLE_TAG).assertTextEquals("7.25 · Firm")
        speedSlider().performTouchInput { moveTo(Offset(width * 0.96f, height / 2f)) }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(RUNOUT_SLIDER_BUBBLE_TAG)
            .assertTextEquals("${PlayerProfile.formatSpeedUnits(units)} · ${speedWordForUnits(units)}")
        speedSlider().performTouchInput { up() }
        composeRule.waitForIdle()
        composeRule.mainClock.advanceTimeBy(400L)
        composeRule.onAllNodesWithTag(RUNOUT_SLIDER_BUBBLE_TAG).assertCountEquals(0)
    }

    @Test
    fun theProSpeedBubbleAddsMetresPerSecond() {
        show(7.25, AppDisplayMode.PRO)
        speedSlider().performTouchInput { down(center) }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(RUNOUT_SLIDER_BUBBLE_TAG).assertTextEquals(formatSpeedBubble(7.25, AppDisplayMode.PRO))
        speedSlider().performTouchInput { up() }
    }

    private companion object {
        const val DRAIN_ROUNDS = 60
        const val DRAIN_PAUSE_MS = 25L
    }
}
