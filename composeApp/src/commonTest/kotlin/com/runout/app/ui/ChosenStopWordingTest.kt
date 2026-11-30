package com.runout.app.ui

import com.runout.app.planning.ChosenStopOutcome
import com.runout.engine.math.Vec2
import com.runout.engine.model.CushionId
import com.runout.engine.physics.CueBallSpinPreset
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** The words for choosing where the cue ball stops: the same text for the card, the step bar, the sheet and a screen reader. */
class ChosenStopWordingTest {
    // ---- Distances ---------------------------------------------------------------------------------------------

    @Test
    fun distancesAreWholeCentimetresAndMetresWithOneDecimalFromOneMetre() {
        assertEquals("18 cm", ChosenStopWording.distance(0.18))
        assertEquals("0 cm", ChosenStopWording.distance(0.004))
        assertEquals("99 cm", ChosenStopWording.distance(0.99))
        assertEquals("1.2 m", ChosenStopWording.distance(1.2))
        assertEquals("1.0 m", ChosenStopWording.distance(1.0))
    }

    // ---- Speed and spin ----------------------------------------------------------------------------------------

    @Test
    fun speedChangeIsWordedInQuarterStepBands() {
        assertNull(ChosenStopWording.speedChange(7.0, 7.0))
        assertEquals("a touch softer", ChosenStopWording.speedChange(7.0, 6.75))
        assertEquals("a touch softer", ChosenStopWording.speedChange(7.0, 6.25))
        assertEquals("a touch harder", ChosenStopWording.speedChange(7.0, 7.75))
        assertEquals("softer", ChosenStopWording.speedChange(7.0, 6.0))
        assertEquals("softer", ChosenStopWording.speedChange(7.0, 5.0))
        assertEquals("harder", ChosenStopWording.speedChange(7.0, 9.0))
        assertEquals("much softer", ChosenStopWording.speedChange(7.0, 4.75))
        assertEquals("much harder", ChosenStopWording.speedChange(5.0, 8.0))
    }

    @Test
    fun spinChangeInTheSameFamilyWordsHowMuchMoreOrLess() {
        val draw = plannerStroke(height = -0.10)
        assertEquals("a little more draw", ChosenStopWording.spinChange(draw, stopCandidate(height = -0.30)))
        assertEquals("more draw", ChosenStopWording.spinChange(draw, stopCandidate(height = -0.60)))
        assertEquals("a little less draw", ChosenStopWording.spinChange(draw, stopCandidate(height = 0.10)))
        assertNull(ChosenStopWording.spinChange(draw, stopCandidate(height = -0.18)), "under 0.10 R is not worth a word")

        val follow = plannerStroke(height = 0.20, family = CueBallSpinPreset.FOLLOW)
        assertEquals("more follow", ChosenStopWording.spinChange(follow, stopCandidate(height = 0.60, family = CueBallSpinPreset.FOLLOW)))
        assertEquals("a little less follow", ChosenStopWording.spinChange(follow, stopCandidate(height = 0.05, family = CueBallSpinPreset.FOLLOW)))
    }

    @Test
    fun stunToStunIsLeftOutWhateverTheTipHeight() {
        val stun = plannerStroke(height = 0.0, family = CueBallSpinPreset.STUN)
        assertNull(ChosenStopWording.spinChange(stun, stopCandidate(height = 0.15, family = CueBallSpinPreset.STUN)))
    }

    @Test
    fun aDifferentFamilyReadsAsOneInsteadOfTheOther() {
        val follow = plannerStroke(height = 0.30, family = CueBallSpinPreset.FOLLOW)
        assertEquals("draw instead of follow", ChosenStopWording.spinChange(follow, stopCandidate(family = CueBallSpinPreset.DRAW)))
        assertEquals(
            "stun instead of draw",
            ChosenStopWording.spinChange(plannerStroke(), stopCandidate(height = 0.0, family = CueBallSpinPreset.STUN)),
        )
    }

    @Test
    fun sideChangeNamesTheNewSideLessSideOrNoSide() {
        val none = plannerStroke(height = -0.30, side = 0.0)
        assertEquals("a little right side", ChosenStopWording.spinChange(none, stopCandidate(side = 0.15)))
        assertEquals("right side", ChosenStopWording.spinChange(none, stopCandidate(side = 0.40)))
        assertEquals("a little left side", ChosenStopWording.spinChange(none, stopCandidate(side = -0.20)))
        assertNull(ChosenStopWording.spinChange(none, stopCandidate(side = 0.05)), "a change under 0.10 R is left out")

        val some = plannerStroke(height = -0.30, side = 0.40)
        assertEquals("less side", ChosenStopWording.spinChange(some, stopCandidate(side = 0.20)))
        assertEquals("no side", ChosenStopWording.spinChange(some, stopCandidate(side = 0.02)))
        assertEquals("a little left side", ChosenStopWording.spinChange(some, stopCandidate(side = -0.20)))
    }

    @Test
    fun spinAndSideJoinWithAnd() {
        assertEquals(
            "a little more draw and a little right side",
            ChosenStopWording.spinChange(plannerStroke(height = -0.10), stopCandidate(height = -0.30, side = 0.15)),
        )
    }

    @Test
    fun theStrokeChangeJoinsSpeedFirstThenSpin() {
        assertEquals(
            "a touch softer with a little more draw",
            ChosenStopWording.strokeChange(plannerStroke(speed = 7.0), stopCandidate(speed = 6.25, height = -0.30)),
        )
        assertEquals(
            "the same speed with more draw",
            ChosenStopWording.strokeChange(plannerStroke(speed = 7.0), stopCandidate(speed = 7.0, height = -0.60)),
        )
        assertEquals(
            "a touch softer, same spin",
            ChosenStopWording.strokeChange(plannerStroke(speed = 7.0, height = -0.30), stopCandidate(speed = 6.25, height = -0.30)),
        )
        assertEquals(
            "the planned stroke",
            ChosenStopWording.strokeChange(plannerStroke(speed = 6.25, height = -0.30), stopCandidate(speed = 6.25, height = -0.30)),
        )
        assertNull(ChosenStopWording.strokeChange(null, stopCandidate()), "nothing to compare with")
    }

    @Test
    fun theSimpleSentenceIsTheGuidesExample() {
        assertEquals(
            "To stop here: a touch softer with a little more draw (speed 6.25), off the right long cushion, then the foot cushion. " +
                "Lands about 4 cm away.",
            ChosenStopWording.strokeSentence(chosenStopResult()),
        )
    }

    @Test
    fun theSimpleSentenceLandsRightOnTheSpotUnderTwoCentimetres() {
        val sentence = ChosenStopWording.strokeSentence(chosenStopResult(candidates = listOf(stopCandidate(miss = 0.015, cushions = emptyList()))))
        assertEquals(
            "To stop here: a touch softer with a little more draw (speed 6.25), with no cushion. Lands right on the spot.",
            sentence,
        )
    }

    @Test
    fun theSimpleSentenceWithoutThePlannersStrokeLeavesOutTheComparison() {
        assertEquals(
            "To stop here: speed 6.25, off the right long cushion, then the foot cushion. Lands about 4 cm away.",
            ChosenStopWording.strokeSentence(chosenStopResult(stroke = null)),
        )
    }

    // ---- Cushions ----------------------------------------------------------------------------------------------

    @Test
    fun cushionRoutesReadTheSameWayInEveryForm() {
        val none = emptyList<CushionId>()
        val one = listOf(CushionId.RIGHT)
        val two = listOf(CushionId.RIGHT, CushionId.FOOT)
        val three = listOf(CushionId.RIGHT, CushionId.FOOT, CushionId.LEFT)

        assertEquals(", with no cushion", ChosenStopWording.cushionsInSentence(none))
        assertEquals(", off the right long cushion", ChosenStopWording.cushionsInSentence(one))
        assertEquals(", off the right long cushion, then the foot cushion", ChosenStopWording.cushionsInSentence(two))
        assertEquals(", off 3 cushions", ChosenStopWording.cushionsInSentence(three))

        assertEquals("Route: no cushion", ChosenStopWording.routeLine(none))
        assertEquals("Route: off the right long cushion", ChosenStopWording.routeLine(one))
        assertEquals("Route: off the right long cushion, then the foot cushion", ChosenStopWording.routeLine(two))
        assertEquals("Route: 3 cushions (right long, foot, left long)", ChosenStopWording.routeLine(three))

        assertEquals("no cushion", ChosenStopWording.cushionsShort(none))
        assertEquals("right long", ChosenStopWording.cushionsShort(one))
        assertEquals("right long, foot", ChosenStopWording.cushionsShort(two))
        assertEquals("3 cushions", ChosenStopWording.cushionsShort(three))

        assertEquals("no cushion", ChosenStopWording.cushionCount(none))
        assertEquals("1 cushion", ChosenStopWording.cushionCount(one))
        assertEquals("2 cushions", ChosenStopWording.cushionCount(two))
    }

    // ---- Pro figures -------------------------------------------------------------------------------------------

    @Test
    fun theProLinesAreTheGuidesExamples() {
        val applied = stopCandidate()
        assertEquals("Stops 4 cm from your spot", ChosenStopWording.proTitle(0.04))
        assertEquals("Stops under 1 cm from your spot", ChosenStopWording.proTitle(0.004))
        assertEquals("Speed 6.25 · 1.43 m/s · tip side 0.00 R, height −0.30 R", ChosenStopWording.proStrokeLine(applied, 1.43))
        assertEquals("Change from plan: speed −0.75 (7 → 6.25), height −0.20 R", ChosenStopWording.proChangeLine(plannerStroke(), applied))
    }

    @Test
    fun theProChangeLineNamesSideAndSignsASpeedIncrease() {
        assertEquals(
            "Change from plan: speed +1 (7 → 8), side +0.15 R",
            ChosenStopWording.proChangeLine(plannerStroke(height = -0.30), stopCandidate(speed = 8.0, height = -0.30, side = 0.15)),
        )
        assertEquals(
            "Change from plan: none",
            ChosenStopWording.proChangeLine(plannerStroke(speed = 6.25, height = -0.30), stopCandidate()),
        )
    }

    // ---- The next ball -----------------------------------------------------------------------------------------

    @Test
    fun theNextBallComparesDistanceAngleAndPotInPlainWords() {
        assertEquals("Next ball #4: closer, a straighter angle, an easier pot.", ChosenStopWording.nextBallLine(chosenStopResult(), simple = true))

        val worse = chosenStopResult(appliedLeave = nextLeave(4, 100.0, 40.0, 0.70))
        assertEquals("Next ball #4: further away, a wider angle, a harder pot.", ChosenStopWording.nextBallLine(worse, simple = true))

        val mixed = chosenStopResult(appliedLeave = nextLeave(4, 80.0, 30.0, 0.94))
        assertEquals(
            "Next ball #4: about as close, about the same angle, an easier pot.",
            ChosenStopWording.nextBallLine(mixed, simple = true),
        )
    }

    @Test
    fun aLeaveThatIsTheSameInAllThreeWaysSaysSo() {
        val same = chosenStopResult(appliedLeave = nextLeave(4, 85.0, 32.0, 0.86))
        assertEquals("Next ball #4: about the same leave as the plan's.", ChosenStopWording.nextBallLine(same, simple = true))
    }

    @Test
    fun aDifferentNextBallIsNamedWithTheOneItReplaced() {
        val other = chosenStopResult(appliedLeave = nextLeave(5, 40.0, 15.0, 0.94))
        assertEquals(
            "Next shot is now #5 (was #4): closer, a straighter angle, an easier pot.",
            ChosenStopWording.nextBallLine(other, simple = true),
        )
        assertEquals(
            "Next ball #5: 40 cm away, 15° cut, 94 % (plan: #4, 85 cm, 32°, 86 %)",
            ChosenStopWording.nextBallLine(other, simple = false),
        )
    }

    @Test
    fun theProNextBallGivesFiguresWithThePlansInBrackets() {
        assertEquals(
            "Next ball #4: 40 cm away, 15° cut, 94 % (plan: 85 cm, 32°, 86 %)",
            ChosenStopWording.nextBallLine(chosenStopResult(), simple = false),
        )
    }

    @Test
    fun noNextBallLineWithoutASecondShotAndNoPlanFiguresWithoutTheOriginal() {
        assertNull(ChosenStopWording.nextBallLine(chosenStopResult(appliedLeave = null), simple = true))
        assertNull(ChosenStopWording.nextBallLine(chosenStopResult(appliedLeave = null), simple = false))
        assertEquals("Next ball #4.", ChosenStopWording.nextBallLine(chosenStopResult(plannerLeave = null), simple = true))
        assertEquals("Next ball #4: 40 cm away, 15° cut, 94 %", ChosenStopWording.nextBallLine(chosenStopResult(plannerLeave = null), simple = false))
    }

    // ---- A spot no stroke reaches ------------------------------------------------------------------------------

    private fun notReached(rest: Vec2, heading: Vec2? = Vec2(1.0, 0.0), miss: Double = 0.18) = chosenStopResult(
        candidates = listOf(stopCandidate(rest = rest, miss = miss, family = CueBallSpinPreset.FOLLOW, speed = 9.5, heading = heading)),
        outcome = ChosenStopOutcome.NOT_REACHED,
    )

    @Test
    fun theClosestStopIsShortPastOrToTheSideAlongTheLineOfTravel() {
        val short = notReached(rest = Vec2(0.82, 1.0))
        val past = notReached(rest = Vec2(1.18, 1.0))
        val side = notReached(rest = Vec2(1.0, 1.18))
        assertEquals(ChosenStopWording.Direction.SHORT, ChosenStopWording.closestDirection(short))
        assertEquals(ChosenStopWording.Direction.PAST, ChosenStopWording.closestDirection(past))
        assertEquals(ChosenStopWording.Direction.SIDE, ChosenStopWording.closestDirection(side))
        assertNull(ChosenStopWording.closestDirection(notReached(rest = Vec2(0.82, 1.0), heading = null)))
    }

    @Test
    fun theNotReachedMessageNamesTheDistanceAndDirection() {
        assertEquals("No stroke stops there. Closest: 18 cm short.", ChosenStopWording.notReachedMessage(notReached(Vec2(0.82, 1.0))))
        assertEquals("No stroke stops there. Closest: 18 cm past.", ChosenStopWording.notReachedMessage(notReached(Vec2(1.18, 1.0))))
        assertEquals(
            "No stroke stops there. Closest: 1.2 m to the side.",
            ChosenStopWording.notReachedMessage(notReached(Vec2(1.0, 2.2), miss = 1.2)),
        )
        assertEquals(
            "No stroke stops there. Closest: 18 cm away.",
            ChosenStopWording.notReachedMessage(notReached(Vec2(0.82, 1.0), heading = null)),
        )
    }

    @Test
    fun aSpotWithNoStrokeAtAllGetsOnlyTheFirstSentence() {
        val nothing = chosenStopResult(candidates = emptyList(), outcome = ChosenStopOutcome.NOT_REACHED)
        assertEquals(listOf("No stroke stops there."), ChosenStopWording.notReachedLines(nothing, simple = true))
        assertEquals(listOf("No stroke stops there."), ChosenStopWording.notReachedLines(nothing, simple = false))
    }

    @Test
    fun theNotReachedLinesPointToTheAmberRingAndProNamesTheClosestStroke() {
        val result = notReached(Vec2(0.82, 1.0))
        assertEquals(
            listOf("No stroke stops there. Closest: 18 cm short.", "Drag the stop to the amber ring to use it."),
            ChosenStopWording.notReachedLines(result, simple = true),
        )
        assertEquals(
            listOf(
                "No stroke stops there. Closest: 18 cm short.",
                "Drag the stop to the amber ring to use it.",
                "Closest stroke: Follow · speed 9.5 · right long, foot",
            ),
            ChosenStopWording.notReachedLines(result, simple = false),
        )
    }

    // ---- The step bar and the announcement ---------------------------------------------------------------------

    @Test
    fun theStepBarLineForEveryOutcome() {
        assertEquals("Stops about 4 cm from your spot", ChosenStopWording.stepBarLine(chosenStopResult(), simple = true))
        assertEquals(
            "Stops right on your spot",
            ChosenStopWording.stepBarLine(chosenStopResult(candidates = listOf(stopCandidate(miss = 0.01))), simple = true),
        )
        assertEquals("Stops 4 cm from your spot · 2 cushions", ChosenStopWording.stepBarLine(chosenStopResult(), simple = false))
        assertEquals(
            "Stops under 1 cm from your spot · no cushion",
            ChosenStopWording.stepBarLine(chosenStopResult(candidates = listOf(stopCandidate(miss = 0.004, cushions = emptyList()))), simple = false),
        )
        val missed = notReached(Vec2(0.82, 1.0))
        assertEquals("No stroke stops there. Closest: 18 cm short.", ChosenStopWording.stepBarLine(missed, simple = true))
        assertEquals("No stroke stops there. Closest: 18 cm short.", ChosenStopWording.stepBarLine(missed, simple = false))
        val failed = chosenStopResult(outcome = ChosenStopOutcome.FAILED, candidates = emptyList())
        assertEquals("Couldn't work out a stroke for that spot. The plan is unchanged.", ChosenStopWording.stepBarLine(failed, simple = true))
    }

    @Test
    fun theAnnouncementReadsTheWholeResultOnce() {
        assertEquals(
            "To stop here: a touch softer with a little more draw (speed 6.25), off the right long cushion, then the foot cushion. " +
                "Lands about 4 cm away. Next ball #4: closer, a straighter angle, an easier pot.",
            ChosenStopWording.announcement(chosenStopResult(), simple = true),
        )
        assertEquals(
            "Stops 4 cm from your spot. Speed 6.25 · 1.43 m/s · tip side 0.00 R, height −0.30 R. " +
                "Route: off the right long cushion, then the foot cushion. " +
                "Next ball #4: 40 cm away, 15° cut, 94 % (plan: 85 cm, 32°, 86 %).",
            ChosenStopWording.announcement(chosenStopResult(), simple = false),
        )
        assertEquals(
            "No stroke stops there. Closest: 18 cm short. The plan is unchanged.",
            ChosenStopWording.announcement(notReached(Vec2(0.82, 1.0)), simple = true),
        )
    }

    // ---- Ways to get there -------------------------------------------------------------------------------------

    @Test
    fun theWaysHeaderAppearsOnlyWithMoreThanOneWay() {
        assertNull(ChosenStopWording.waysHeader(1))
        assertEquals("Ways to get there (3)", ChosenStopWording.waysHeader(3))
    }

    @Test
    fun aWayIsTwoLines() {
        val way = stopCandidate(speed = 6.25, miss = 0.04, make = 0.88)
        assertEquals("Draw · speed 6.25 · right long, foot", ChosenStopWording.wayStroke(way))
        assertEquals("4 cm off · make 88 %", ChosenStopWording.wayOutcome(way))
        assertEquals("under 1 cm off · make 88 %", ChosenStopWording.wayOutcome(stopCandidate(miss = 0.003)))
        assertEquals("Stun", ChosenStopWording.familyLabel(CueBallSpinPreset.STUN))
    }

    // ---- The magnifier badge and the handle --------------------------------------------------------------------

    @Test
    fun theMagnifierBadgeIsPlainInSimpleAndTheDistanceToTheNextBallInPro() {
        assertEquals("Cue ball stop", ChosenStopWording.loupeBadge(simple = true, distanceToNextMeters = 0.38, nextBallNumber = 4))
        assertEquals("38 cm to #4", ChosenStopWording.loupeBadge(simple = false, distanceToNextMeters = 0.38, nextBallNumber = 4))
        assertEquals("Cue ball stop", ChosenStopWording.loupeBadge(simple = false, distanceToNextMeters = null, nextBallNumber = null))
    }

    @Test
    fun theHandleStateIsThePlannersUntilAStrokeIsApplied() {
        assertEquals("Planned by Runout", ChosenStopWording.handleStateDescription(null))
        assertEquals("Planned by Runout", ChosenStopWording.handleStateDescription(notReached(Vec2(0.82, 1.0))))
        assertEquals("Your spot, stops 4 cm away", ChosenStopWording.handleStateDescription(chosenStopResult()))
    }
}
