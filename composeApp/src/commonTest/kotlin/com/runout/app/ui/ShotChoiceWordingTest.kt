package com.runout.app.ui

import com.runout.app.planning.ChoiceFigures
import com.runout.app.planning.ShotChoice
import com.runout.engine.model.PocketId
import com.runout.engine.planner.CandidateShot
import com.runout.engine.planner.RunoutEstimate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class ShotChoiceWordingTest {
    private fun choice(
        number: Int = 3,
        pocket: PocketId = PocketId.FOOT_RIGHT,
        make: Double = 0.82,
        position: Double? = 0.70,
        figures: ChoiceFigures = ChoiceFigures.WORKED,
        planChoice: Boolean = false,
        runout: RunoutEstimate? = null,
        id: Int = number,
    ) = ShotChoice(
        shot = CandidateShot(
            targetBallNumber = number,
            pocketId = pocket,
            makeProbability = make,
            positionChance = position,
            isPlanChoice = planChoice,
            isOnTable = false,
            targetBallId = id,
        ),
        figures = figures,
        runout = runout,
    )

    private fun estimate(chance: Double, whole: Boolean = true, shots: Int = 3) =
        RunoutEstimate(nominal = chance, positionAware = chance, perStep = List(shots) { 1.0 }, coversWholeRack = whole, shotsCovered = shots)

    @Test
    fun theChooserIsTitledByItsPocket() {
        assertEquals("Into Foot Right", ShotChoiceWording.chooserTitle(PocketId.FOOT_RIGHT))
        assertEquals("Into Head Left", ShotChoiceWording.chooserTitle(PocketId.HEAD_LEFT))
    }

    @Test
    fun aRowNamesTheBallAndWhereTheListSpansPocketsItsPocket() {
        assertEquals("#3", ShotChoiceWording.shotLabel(choice(), showPocket = false))
        assertEquals("#5 → Side Left", ShotChoiceWording.shotLabel(choice(number = 5, pocket = PocketId.SIDE_LEFT), showPocket = true))
        // A twin reads as its number, like the rest of the plan's texts.
        assertEquals("#3", ShotChoiceWording.shotLabel(choice(id = 103), showPocket = false))
    }

    @Test
    fun theFiguresReadLikeTheStepBarWithTheirTierWords() {
        assertEquals("Make 82 % Easy", ShotChoiceWording.makeText(choice(make = 0.82)))
        assertEquals("Make 50 % Medium", ShotChoiceWording.makeText(choice(make = 0.50)))
        assertEquals("Position 70 % Easy", ShotChoiceWording.positionText(choice(position = 0.70)))
        assertEquals("Position 20 % Hard", ShotChoiceWording.positionText(choice(position = 0.20)))
        assertEquals("Last ball", ShotChoiceWording.positionText(choice(position = null)))
    }

    @Test
    fun positionReadsAnEllipsisUntilItIsWorkedOut() {
        assertEquals("Position …", ShotChoiceWording.positionText(choice(position = null, figures = ChoiceFigures.PENDING)))
    }

    @Test
    fun theRunoutChanceNamesTheRackOrTheShotsItCovers() {
        assertEquals("Run-out 48 %", ShotChoiceWording.runoutText(estimate(0.48)))
        assertEquals("Next 5 shots 61 %", ShotChoiceWording.runoutText(estimate(0.61, whole = false, shots = 5)))
    }

    @Test
    fun aScreenReaderHearsTheBallTheFiguresThePlansChoiceAndTheSelection() {
        val reading = ShotChoiceWording.reading(
            choice(planChoice = true),
            selected = true,
            showPocket = false,
            pro = false,
        )
        assertEquals("Ball 3, make 82 percent, easy, position 70 percent, easy, plan's choice, selected", reading)
    }

    @Test
    fun theReadingNamesThePocketWhereTheListSpansPocketsAndProAddsTheRunout() {
        val reading = ShotChoiceWording.reading(
            choice(number = 5, pocket = PocketId.SIDE_LEFT, make = 0.64, position = 0.58, runout = estimate(0.48)),
            selected = false,
            showPocket = true,
            pro = true,
        )
        assertEquals("Ball 5 into Side Left, make 64 percent, medium, position 58 percent, medium, run-out 48 percent", reading)
        assertTrue(
            "run-out" !in ShotChoiceWording.reading(choice(runout = estimate(0.48)), selected = false, showPocket = false, pro = false),
            "Simple does not read the run-out",
        )
    }

    @Test
    fun theReadingSaysWhenPositionIsNotWorkedOutOrIsTheLastBall() {
        assertTrue(
            ", position being worked out" in
                ShotChoiceWording.reading(choice(position = null, figures = ChoiceFigures.PENDING), false, showPocket = false, pro = false),
        )
        assertTrue(", last ball" in ShotChoiceWording.reading(choice(position = null), false, showPocket = false, pro = false))
    }

    @Test
    fun theAnnouncementSaysWhatWasPlayedAndThatItIsEdited() {
        assertEquals(
            "Playing ball 5 into Side Left. Edited.",
            ShotChoiceWording.announcement(choice(number = 5, pocket = PocketId.SIDE_LEFT)),
        )
        assertEquals(
            "Playing ball 5 into Side Left. Back to the plan's choice.",
            ShotChoiceWording.announcement(choice(number = 5, pocket = PocketId.SIDE_LEFT, planChoice = true)),
        )
    }

    @Test
    fun theHintLineOffersAChoiceOfShotInEightBallAndAPocketSwitchInTheRotationGames() {
        assertEquals("Tap a pocket to choose the shot", ShotChoiceWording.pocketHint(choosesBall = true))
        assertEquals("Tap pocket to switch", ShotChoiceWording.pocketHint(choosesBall = false))
    }
}
