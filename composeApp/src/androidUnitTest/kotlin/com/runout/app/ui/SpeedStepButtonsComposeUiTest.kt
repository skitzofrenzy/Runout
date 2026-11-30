package com.runout.app.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.runout.engine.model.PlayerProfile
import com.runout.engine.model.TableSpec
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The speed step buttons move a quarter unit and say only "−" and "+", never the step. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xxhdpi")
class SpeedStepButtonsComposeUiTest {

    @get:Rule
    val composeRule = createComposeRule()

    private var units by mutableStateOf(7.0)

    private fun show(start: Double) {
        units = start
        composeRule.setContent {
            MaterialTheme {
                SpeedStepControlBlock(
                    snappedSpeed = units,
                    formattedSpeed = PlayerProfile.formatSpeedUnits(units),
                    speedWord = speedWordForUnits(units),
                    tableSpec = TableSpec.nineFootPool(),
                    displayMode = AppDisplayMode.SIMPLE,
                    isAuto = false,
                    onUpdateSpeedUnits = { next -> if (next != null) units = next },
                )
            }
        }
    }

    @Test
    fun theButtonsAreLabelledOnlyMinusAndPlus() {
        show(7.0)
        composeRule.onNodeWithText("−").assertExists()
        composeRule.onNodeWithText("+").assertExists()
        composeRule.onAllNodesWithText("+.5", substring = true).assertCountEquals(0)
        composeRule.onAllNodesWithText("−.5", substring = true).assertCountEquals(0)
        composeRule.onAllNodesWithText("0.25", substring = true).assertCountEquals(0)
    }

    @Test
    fun eachPressMovesOneQuarterAndTheReadoutShowsUpToTwoDecimals() {
        show(7.0)
        composeRule.onNodeWithText("Speed: 7/10 (Medium)").assertExists()

        composeRule.onNodeWithText("+").performClick()
        composeRule.onNodeWithText("Speed: 7.25/10 (Firm)").assertExists()
        composeRule.onNodeWithText("+").performClick()
        composeRule.onNodeWithText("Speed: 7.5/10 (Firm)").assertExists()
        composeRule.onNodeWithText("−").performClick()
        composeRule.onNodeWithText("−").performClick()
        composeRule.onNodeWithText("−").performClick()
        composeRule.onNodeWithText("Speed: 6.75/10 (Medium)").assertExists()
    }

    @Test
    fun thePlusButtonStopsAtTheTopOfTheScale() {
        show(9.75)
        composeRule.onNodeWithText("+").performClick()
        composeRule.onNodeWithText("Speed: 10/10 (Power)").assertExists()
        composeRule.onNodeWithText("+").performClick()
        composeRule.onNodeWithText("Speed: 10/10 (Power)").assertExists()
    }

    @Test
    fun theMinusButtonStopsAtTheBottomOfTheScale() {
        show(0.25)
        composeRule.onNodeWithText("−").performClick()
        composeRule.onNodeWithText("Speed: 0/10 (Touch)").assertExists()
        composeRule.onNodeWithText("−").performClick()
        composeRule.onNodeWithText("Speed: 0/10 (Touch)").assertExists()
    }
}
