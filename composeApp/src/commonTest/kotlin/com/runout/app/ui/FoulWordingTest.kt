package com.runout.app.ui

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
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class FoulWordingTest {
    private val table = TableSpec.nineFootPool()

    private fun ball(number: Int, x: Double, y: Double) = Ball(number, Vec2(x, y), table.ballRadiusMeters)

    private fun stateAfter(game: GameType, foul: FoulKind, before: List<Ball>, after: List<Ball>): BallInHandState =
        BallInHandState(
            foul = foul,
            aftermath = FoulRules.aftermath(game, foul, TableLayout(table, before), TableLayout(table, after)),
            rules = GameRulesState(game),
        )

    @Test
    fun theFoulRowOffersFiveAnswersAndNoCushionOnlyAfterAMiss() {
        val afterMiss = foulChoicesAfter(made = false).map { it.label }
        val afterMade = foulChoicesAfter(made = true).map { it.label }

        assertEquals(listOf("Scratch", "No cushion", "Wrong ball first", "Ball off the table", "Other"), afterMiss)
        assertEquals(listOf("Scratch", "Wrong ball first", "Ball off the table", "Other"), afterMade)
        assertEquals(
            listOf(
                "Scratch: the cue ball went in",
                "No cushion: no ball reached a cushion",
                "Wrong ball first",
                "Ball off the table",
                "Other foul, such as a touched ball or a double hit",
            ),
            foulChoices.map { it.description },
        )
    }

    @Test
    fun theEvidenceLineSaysWhatTheTableShows() {
        assertEquals(
            "From the table: the cue ball was potted.",
            foulEvidenceLine(FoulEvidence(FoulKind.SCRATCH, FoulMark.FROM_TABLE)),
        )
        assertEquals(
            "From the table: ball #4 went off the table.",
            foulEvidenceLine(FoulEvidence(FoulKind.BALL_OFF_TABLE, FoulMark.FROM_TABLE, ballNumber = 4)),
        )
        assertEquals(
            "From the table: the cue ball went off the table.",
            foulEvidenceLine(FoulEvidence(FoulKind.BALL_OFF_TABLE, FoulMark.FROM_TABLE, ballNumber = 0)),
        )
        assertEquals(
            "Suggested: no ball seems to have reached a cushion. Check before you record.",
            foulEvidenceLine(FoulEvidence(FoulKind.NO_CUSHION, FoulMark.SUGGESTED)),
        )
    }

    @Test
    fun theBallInHandCardNamesTheFoulInProOnly() {
        val state = stateAfter(GameType.NINE_BALL, FoulKind.NO_CUSHION, listOf(ball(0, 0.7, 0.6), ball(3, 1.5, 0.4)), listOf(ball(0, 1.0, 0.5), ball(3, 1.5, 0.4)))

        val simple = ballInHandText(state, AppDisplayMode.SIMPLE)
        val pro = ballInHandText(state, AppDisplayMode.PRO)

        assertEquals("Foul: your opponent has ball in hand", simple.title)
        assertEquals("Foul (no cushion): your opponent has ball in hand", pro.title)
        val body = "Your run ends here. To keep practising, take the ball in hand yourself: " +
            "place the cue ball and Runout plans from there."
        assertEquals(body, simple.body)
        assertEquals(body, pro.body)
        assertEquals("Place the cue ball", simple.action)
        assertFalse(simple.resetsTable)
    }

    @Test
    fun aNinePottedOnAFoulComesBackUpAndTheBodySaysSo() {
        val state = stateAfter(
            GameType.NINE_BALL, FoulKind.SCRATCH,
            before = listOf(ball(0, 0.7, 0.6), ball(9, 2.0, 0.9)),
            after = listOf(ball(0, 1.0, 0.5)),
        )

        val text = ballInHandText(state, AppDisplayMode.SIMPLE)

        assertTrue(text.body.startsWith("The 9 comes back up: Runout puts it on the foot spot."), text.body)
        assertEquals("Place the cue ball", text.action)
    }

    @Test
    fun aTenPottedOnAFoulInTenBallNamesTheTen() {
        val state = stateAfter(
            GameType.TEN_BALL, FoulKind.OTHER,
            before = listOf(ball(0, 0.7, 0.6), ball(10, 2.0, 0.9)),
            after = listOf(ball(0, 1.0, 0.5)),
        )

        assertTrue(ballInHandText(state, AppDisplayMode.PRO).body.startsWith("The 10 comes back up: "))
    }

    @Test
    fun theEightOnAFoulLosesTheRackAndTheCardOffersAReset() {
        val state = stateAfter(
            GameType.EIGHT_BALL, FoulKind.SCRATCH,
            before = listOf(ball(0, 0.7, 0.6), ball(3, 1.5, 0.4), ball(8, 2.0, 0.9)),
            after = listOf(ball(3, 1.5, 0.4)),
        )

        for (mode in AppDisplayMode.entries) {
            val text = ballInHandText(state, mode)
            assertEquals("Foul with the 8-ball: you lose the rack", text.title)
            assertEquals("Under the rules this rack is over. Reset the table to start a new one.", text.body)
            assertEquals("Reset table", text.action)
            assertTrue(text.resetsTable)
        }
    }
}
