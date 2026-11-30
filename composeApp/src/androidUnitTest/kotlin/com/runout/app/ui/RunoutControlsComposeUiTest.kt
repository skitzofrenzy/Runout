package com.runout.app.ui

import android.os.Looper
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.AndroidUiDispatcher
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertTouchHeightIsEqualTo
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.assertTouchWidthIsEqualTo
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.down
import androidx.compose.ui.test.moveTo
import androidx.compose.ui.test.up
import androidx.compose.ui.unit.dp
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import org.junit.After
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** The shared stepper and slider: roles, touch targets, labels, the value bubble and what a screen reader hears. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w384dp-h800dp-xxhdpi")
class RunoutControlsComposeUiTest {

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

    private var steps by mutableIntStateOf(0)
    private var value by mutableStateOf(5f)

    private fun showStepper(
        canDecrease: Boolean = true,
        canIncrease: Boolean = true,
        repeatOnHold: Boolean = false,
    ) {
        composeRule.setContent {
            MaterialTheme(colorScheme = RunoutDarkColorScheme) {
                RunoutStepper(
                    onDecrease = { steps -= 1 },
                    onIncrease = { steps += 1 },
                    canDecrease = canDecrease,
                    canIncrease = canIncrease,
                    decreaseLabel = "Less",
                    increaseLabel = "More",
                    repeatOnHold = repeatOnHold,
                )
            }
        }
    }

    private fun showSlider(width: Int = 300, start: Float = 5f) {
        value = start
        composeRule.setContent {
            MaterialTheme(colorScheme = RunoutDarkColorScheme) {
                Column(modifier = Modifier.padding(top = 120.dp)) {
                    Box(modifier = Modifier.width(width.dp)) {
                        RunoutSlider(
                            value = value,
                            onValueChange = { value = it },
                            valueRange = 0f..10f,
                            steps = 0,
                            valueText = { "Level ${it.toInt()}" },
                            label = "Level",
                            stateDescription = { "level ${it.toInt()} of 10" },
                            modifier = Modifier.fillMaxWidth().testTag(SLIDER_ROW_TAG),
                        )
                    }
                }
            }
        }
    }

    @Test
    fun theStepperButtonsAreButtonsOfAtLeast48dpWithTheirDescriptions() {
        showStepper()
        for (label in listOf("Less", "More")) {
            composeRule.onNodeWithContentDescription(label)
                .assertIsEnabled()
                .assertTouchWidthIsEqualTo(48.dp)
                .assertTouchHeightIsEqualTo(48.dp)
                .assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Button))
        }
    }

    @Test
    fun theStepperButtonsAreEightDpApart() {
        showStepper()
        // The touch targets, not the 40 dp containers, are 8 dp apart.
        val less = composeRule.onNodeWithContentDescription("Less").fetchSemanticsNode().touchBoundsInRoot
        val more = composeRule.onNodeWithContentDescription("More").fetchSemanticsNode().touchBoundsInRoot
        assertEquals(8f, (more.left - less.right) / composeRule.density.density, 0.5f)
    }

    @Test
    fun eachTapIsOneStepAndADisabledEndDoesNothing() {
        showStepper(canDecrease = false)
        composeRule.onNodeWithContentDescription("Less").assertIsNotEnabled().performClick()
        assertEquals(0, steps)
        composeRule.onNodeWithContentDescription("More").performClick()
        composeRule.onNodeWithContentDescription("More").performClick()
        assertEquals(2, steps)
    }

    @Test
    fun theIncreaseButtonIsDisabledAtTheTopOfTheRange() {
        showStepper(canIncrease = false)
        composeRule.onNodeWithContentDescription("More").assertIsNotEnabled()
        composeRule.onNodeWithContentDescription("Less").assertIsEnabled()
    }

    @Test
    fun aHoldRepeatsOnlyWhenAskedTo() {
        showStepper(repeatOnHold = false)
        composeRule.onNodeWithContentDescription("More").performTouchInput { down(center) }
        composeRule.mainClock.advanceTimeBy(1_500L)
        assertEquals(0, steps)
        composeRule.onNodeWithContentDescription("More").performTouchInput { up() }
        assertEquals(1, steps)
    }

    @Test
    fun aHoldRepeatsAfterAPauseWhenAskedToAndTheReleaseAddsNoStep() {
        showStepper(repeatOnHold = true)
        composeRule.onNodeWithContentDescription("More").performTouchInput { down(center) }
        composeRule.mainClock.advanceTimeBy(300L)
        assertEquals(0, steps)
        composeRule.mainClock.advanceTimeBy(1_000L)
        val whileHeld = steps
        assertTrue(whileHeld >= 3, "steps while held: $whileHeld")
        composeRule.onNodeWithContentDescription("More").performTouchInput { up() }
        assertEquals(whileHeld, steps)
    }

    @Test
    fun pressingTheSliderShowsTheBubbleWithTheValueAndReleaseHidesIt() {
        showSlider()
        composeRule.onAllNodesWithTag(RUNOUT_SLIDER_BUBBLE_TAG).assertCountEquals(0)
        composeRule.onNodeWithContentDescription("Level").performTouchInput { down(center) }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(RUNOUT_SLIDER_BUBBLE_TAG).assertTextEquals("Level 5")
        composeRule.onNodeWithContentDescription("Level").performTouchInput { up() }
        composeRule.waitForIdle()
        composeRule.mainClock.advanceTimeBy(400L)
        composeRule.onAllNodesWithTag(RUNOUT_SLIDER_BUBBLE_TAG).assertCountEquals(0)
    }

    @Test
    fun theBubbleLeavesNothingRunningWhileShownOrAfterItIsGone() {
        showSlider()
        composeRule.onNodeWithContentDescription("Level").performTouchInput { down(center) }
        // With the bubble up and the thumb held still, nothing keeps Compose busy: the app goes idle.
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(RUNOUT_SLIDER_BUBBLE_TAG).assertTextEquals("Level 5")
        composeRule.onNodeWithContentDescription("Level").performTouchInput { up() }
        // Once released, the fade ends by itself and the popup is removed with no clock help from the test.
        composeRule.waitForIdle()
        composeRule.onAllNodesWithTag(RUNOUT_SLIDER_BUBBLE_TAG).assertCountEquals(0)
    }

    @Test
    fun draggingTheThumbMovesTheBubbleTextWithIt() {
        showSlider()
        composeRule.onNodeWithContentDescription("Level").performTouchInput {
            down(Offset(width * 0.5f, height / 2f))
            moveTo(Offset(width * 0.9f, height / 2f))
        }
        composeRule.waitForIdle()
        val dragged = value.toInt()
        assertTrue(dragged in 8..9, "dragged value: $dragged")
        composeRule.onNodeWithTag(RUNOUT_SLIDER_BUBBLE_TAG).assertTextEquals("Level $dragged")
        composeRule.onNodeWithContentDescription("Level").performTouchInput { up() }
        composeRule.waitForIdle()
        composeRule.mainClock.advanceTimeBy(400L)
        composeRule.onAllNodesWithTag(RUNOUT_SLIDER_BUBBLE_TAG).assertCountEquals(0)
    }

    @Test
    fun theSliderIsAtLeast48dpHighAndHasAStateDescriptionInWords() {
        showSlider(start = 7f)
        composeRule.onNodeWithTag(SLIDER_ROW_TAG).assertHeightIsAtLeast(48.dp)
        composeRule.onNodeWithContentDescription("Level")
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "level 7 of 10"))
    }

    @Test
    fun theBubbleIsNotInTheAccessibilityTree() {
        showSlider()
        composeRule.onNodeWithContentDescription("Level").performTouchInput { down(center) }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(RUNOUT_SLIDER_BUBBLE_TAG)
            .assert(SemanticsMatcher.keyIsDefined(SemanticsProperties.InvisibleToUser))
        composeRule.onNodeWithContentDescription("Level").performTouchInput { up() }
    }

    private companion object {
        const val SLIDER_ROW_TAG = "slider-row"
        const val DRAIN_ROUNDS = 60
        const val DRAIN_PAUSE_MS = 25L
    }
}
