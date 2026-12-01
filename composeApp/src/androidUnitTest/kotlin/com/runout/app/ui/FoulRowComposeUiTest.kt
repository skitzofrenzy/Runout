package com.runout.app.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertContentDescriptionEquals
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.dp
import com.runout.app.planning.BallInHandState
import com.runout.app.planning.FoulEvidence
import com.runout.app.planning.FoulMark
import com.runout.engine.math.Vec2
import com.runout.engine.model.Ball
import com.runout.engine.model.GameRulesState
import com.runout.engine.model.GameType
import com.runout.engine.model.TableLayout
import com.runout.engine.model.TableSpec
import com.runout.engine.profile.FoulKind
import com.runout.engine.rules.FoulRules
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The "Was it a foul?" row of the Played sheet, the foul check that can follow it and the Ball in Hand card. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w384dp-h891dp-xxhdpi")
class FoulRowComposeUiTest {

    @get:Rule(order = 0)
    val settleBackgroundWork = SettleBackgroundWorkRule()

    @get:Rule(order = 1)
    val composeRule = createComposeRule()

    private val allLabels = listOf("Scratch", "No cushion", "Wrong ball first", "Ball off the table", "Other")

    /** The sheet's body with the answers held by the test, as the app holds them. */
    private fun showSheet(made: Boolean?, foul: FoulKind? = null, onFoul: (FoulKind?) -> Unit = {}) {
        composeRule.setContent {
            MaterialTheme(colorScheme = RunoutDarkColorScheme) {
                var chosenFoul by remember { mutableStateOf(foul) }
                Box(modifier = Modifier.width(384.dp)) {
                    TableUpdateSheetContent(
                        title = "Shot 3 · #3 into Foot Right pocket",
                        made = made,
                        missReason = null,
                        onMadeChange = {},
                        onMissReasonChange = {},
                        onMoveBalls = {},
                        onSkip = null,
                        foul = chosenFoul,
                        onFoulChange = {
                            chosenFoul = it
                            onFoul(it)
                        },
                    )
                }
            }
        }
    }

    @Test
    fun theFoulRowWaitsForMadeOrMissed() {
        showSheet(made = null)

        assertTrue(composeRule.onAllNodesWithText(FOUL_QUESTION).fetchSemanticsNodes().isEmpty())
        for (label in allLabels) assertTrue(composeRule.onAllNodesWithText(label).fetchSemanticsNodes().isEmpty())
    }

    @Test
    fun afterMissedTheRowOffersAllFiveAnswersAndTheHintForALegalShot() {
        showSheet(made = false)

        composeRule.onNodeWithText(FOUL_QUESTION).performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("Leave it empty if the shot was legal.").performScrollTo().assertIsDisplayed()
        for (label in allLabels) {
            composeRule.onNodeWithText(label).performScrollTo().assertIsDisplayed().assertHeightIsAtLeast(48.dp)
        }
    }

    @Test
    fun noCushionIsOfferedAfterMissedOnly() {
        showSheet(made = true)

        composeRule.onNodeWithText(FOUL_QUESTION).performScrollTo().assertIsDisplayed()
        for (label in allLabels - "No cushion") {
            composeRule.onNodeWithText(label).performScrollTo().assertIsDisplayed().assertHeightIsAtLeast(48.dp)
        }
        assertTrue(composeRule.onAllNodesWithText("No cushion").fetchSemanticsNodes().isEmpty())
    }

    @Test
    fun theChipsHaveTheSpokenDescriptionsOfTheSpec() {
        showSheet(made = false)

        composeRule.onNodeWithText("Scratch").assertContentDescriptionEquals("Scratch: the cue ball went in")
        composeRule.onNodeWithText("No cushion").assertContentDescriptionEquals("No cushion: no ball reached a cushion")
        composeRule.onNodeWithText("Wrong ball first").assertContentDescriptionEquals("Wrong ball first")
        composeRule.onNodeWithText("Ball off the table").assertContentDescriptionEquals("Ball off the table")
        composeRule.onNodeWithText("Other")
            .assertContentDescriptionEquals("Other foul, such as a touched ball or a double hit")
    }

    @Test
    fun theRowIsSingleChoiceAndTappingTheChosenChipClearsIt() {
        val chosen = mutableListOf<FoulKind?>()
        showSheet(made = false, onFoul = { chosen += it })

        composeRule.onNodeWithText("Scratch").performScrollTo().performClick()
        composeRule.onNodeWithText("Scratch").assertIsSelected()
        composeRule.onNodeWithText("Other").performScrollTo().performClick()
        composeRule.onNodeWithText("Other").assertIsSelected()
        composeRule.onNodeWithText("Scratch").assertIsNotSelected()
        composeRule.onNodeWithText("Other").performClick()
        composeRule.onNodeWithText("Other").assertIsNotSelected()

        assertEquals(listOf(FoulKind.SCRATCH, FoulKind.OTHER, null), chosen)
    }

    // ---- the foul check ------------------------------------------------------------------------------------------------

    private fun showCheck(
        evidence: FoulEvidence,
        made: Boolean,
        playersFoul: FoulKind?,
        onRecord: (FoulKind?) -> Unit = {},
        onBack: () -> Unit = {},
    ) {
        composeRule.setContent {
            MaterialTheme(colorScheme = RunoutDarkColorScheme) {
                var foul by remember { mutableStateOf<FoulKind?>(playersFoul ?: evidence.kind) }
                Box(modifier = Modifier.width(384.dp)) {
                    FoulCheckContent(
                        title = "Shot 3 · #3 into Foot Right pocket",
                        made = made,
                        evidence = evidence,
                        foul = foul,
                        onFoulChange = { foul = it },
                        onRecord = { onRecord(foul) },
                        onBack = onBack,
                    )
                }
            }
        }
    }

    @Test
    fun theCheckMarksTheChipTheTableSelectsItAndSaysWhyInOneLine() {
        showCheck(FoulEvidence(FoulKind.SCRATCH, FoulMark.FROM_TABLE), made = true, playersFoul = null)

        composeRule.onNodeWithText("Shot 3 · #3 into Foot Right pocket").assertIsDisplayed()
        composeRule.onNodeWithText(FOUL_QUESTION).assertIsDisplayed()
        composeRule.onNodeWithText("Scratch · from the table").assertIsSelected()
            .assertContentDescriptionEquals("Scratch, from the table")
        composeRule.onNodeWithText("From the table: the cue ball was potted.").assertIsDisplayed()
        // The other chips carry no mark.
        composeRule.onNodeWithText("Other").assertIsNotSelected()
        composeRule.onNodeWithText("Wrong ball first").assertIsNotSelected()
    }

    @Test
    fun aSuggestedNoCushionSaysSuggestedAndIsOfferedAfterAMissOnly() {
        showCheck(FoulEvidence(FoulKind.NO_CUSHION, FoulMark.SUGGESTED), made = false, playersFoul = null)

        composeRule.onNodeWithText("No cushion · suggested").assertIsSelected()
            .assertContentDescriptionEquals("No cushion, suggested")
        composeRule.onNodeWithText("Suggested: no ball seems to have reached a cushion. Check before you record.")
            .assertIsDisplayed()
    }

    @Test
    fun aBallOffTheTableIsNamedInTheEvidenceLine() {
        showCheck(FoulEvidence(FoulKind.BALL_OFF_TABLE, FoulMark.FROM_TABLE, ballNumber = 4), made = false, playersFoul = null)

        composeRule.onNodeWithText("Ball off the table · from the table").assertIsSelected()
        composeRule.onNodeWithText("From the table: ball #4 went off the table.").assertIsDisplayed()
    }

    @Test
    fun aFoulThePlayerAlreadyChoseStaysSelectedAndTheMarkSitsOnTheOtherChip() {
        showCheck(FoulEvidence(FoulKind.SCRATCH, FoulMark.FROM_TABLE), made = false, playersFoul = FoulKind.OTHER)

        composeRule.onNodeWithText("Other").assertIsSelected()
        composeRule.onNodeWithText("Scratch · from the table").assertIsNotSelected()
    }

    @Test
    fun theMarkStaysWhateverThePlayerPicks() {
        showCheck(FoulEvidence(FoulKind.SCRATCH, FoulMark.FROM_TABLE), made = false, playersFoul = null)

        composeRule.onNodeWithText("Wrong ball first").performClick()

        composeRule.onNodeWithText("Wrong ball first").assertIsSelected()
        composeRule.onNodeWithText("Scratch · from the table").assertIsNotSelected()
    }

    @Test
    fun recordShotAndBackToTheTableAreBigEnoughAndReportWhatWasChosen() {
        var recorded: FoulKind? = null
        var backs = 0
        showCheck(
            FoulEvidence(FoulKind.SCRATCH, FoulMark.FROM_TABLE),
            made = true,
            playersFoul = null,
            onRecord = { recorded = it },
            onBack = { backs += 1 },
        )

        composeRule.onNodeWithText("Back to the table").performScrollTo().assertIsDisplayed().assertHeightIsAtLeast(48.dp)
        composeRule.onNodeWithText("Record shot").performScrollTo().assertIsDisplayed().assertHeightIsAtLeast(52.dp)
        composeRule.onNodeWithText("Back to the table").performClick()
        assertEquals(1, backs)
        assertNull(recorded)
        composeRule.onNodeWithText("Record shot").performClick()
        assertEquals(FoulKind.SCRATCH, recorded)
    }

    // ---- the Ball in Hand card -------------------------------------------------------------------------------------------

    @Test
    fun theBallInHandCardOffersPlaceTheCueBallInBothModes() {
        val table = TableSpec.nineFootPool()
        fun ball(number: Int, x: Double, y: Double) = Ball(number, Vec2(x, y), table.ballRadiusMeters)
        val layout = TableLayout(table, listOf(ball(0, 0.7, 0.6), ball(3, 1.5, 0.4)))
        val state = BallInHandState(
            FoulKind.NO_CUSHION,
            FoulRules.aftermath(GameType.NINE_BALL, FoulKind.NO_CUSHION, layout, layout),
            GameRulesState(GameType.NINE_BALL),
        )
        var placed = 0
        composeRule.setContent {
            MaterialTheme(colorScheme = RunoutDarkColorScheme) {
                Box(modifier = Modifier.width(384.dp)) {
                    BallInHandCard(BallInHandUi(ballInHandText(state, AppDisplayMode.PRO), onAction = { placed += 1 }))
                }
            }
        }

        composeRule.onNodeWithText("Foul (no cushion): your opponent has ball in hand").assertIsDisplayed()
        composeRule.onNodeWithText(
            "Your run ends here. To keep practising, take the ball in hand yourself: " +
                "place the cue ball and Runout plans from there.",
        ).assertIsDisplayed()
        composeRule.onNodeWithText("Place the cue ball").assertIsDisplayed().assertHeightIsAtLeast(48.dp).performClick()
        assertEquals(1, placed)
    }
}
