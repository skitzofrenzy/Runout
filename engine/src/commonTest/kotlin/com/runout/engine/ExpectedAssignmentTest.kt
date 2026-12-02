package com.runout.engine

import com.runout.engine.math.Vec2
import com.runout.engine.model.Ball
import com.runout.engine.model.BallPaletteColor
import com.runout.engine.model.BallSetProfile
import com.runout.engine.model.TableLayout
import com.runout.engine.model.TableSpec
import com.runout.engine.vision.BallIdentificationAndAssignment
import com.runout.engine.vision.DetectedBallCandidate
import com.runout.engine.vision.ExpectedAssignment
import com.runout.engine.vision.LocatedCandidate
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Matching the detections of a photo to the balls of the table that was expected. */
class ExpectedAssignmentTest {
    private val table = TableSpec.nineFootPool()
    private val ballSet = BallSetProfile.standardPool()

    private fun layoutOf(vararg spots: Pair<Int, Vec2>) =
        TableLayout(table = table, balls = spots.map { (number, at) -> Ball(number = number, position = at) })

    private fun detection(
        id: Int,
        at: Vec2,
        colour: BallPaletteColor,
        whiteFraction: Double,
        secondary: BallPaletteColor? = null,
    ) = LocatedCandidate(
        DetectedBallCandidate(
            id = id,
            imageCenterPx = Vec2(0.0, 0.0),
            dominantColor = colour,
            secondaryColor = secondary,
            whiteFraction = whiteFraction,
        ),
        at,
    )

    private fun ExpectedAssignment.numberOf(candidateId: Int): Int? =
        matches.firstOrNull { it.candidateId == candidateId }?.ballNumber

    /** What a colour-only identification would say, to show that the case is a real one. */
    private fun colourOnlyNumber(candidate: LocatedCandidate): Int =
        BallIdentificationAndAssignment.suggestBallNumberForCandidate(candidate.candidate, ballSet)

    @Test
    fun theOneAndTheNineKeepTheirNumbersWhenTheirColourEvidenceIsSwapped() {
        // The 1 is solid yellow, the 9 yellow with a white band. The detector reads the ball on the 1's spot as banded
        // (white fraction 0.55) and the ball on the 9's spot as solid (0.05): by colour alone they trade numbers.
        val spotOfOne = Vec2(1.0, 0.5)
        val spotOfNine = Vec2(1.2, 0.5)
        val expected = layoutOf(1 to spotOfOne, 9 to spotOfNine)
        val onOne = detection(10, spotOfOne, BallPaletteColor.YELLOW, whiteFraction = 0.55)
        val onNine = detection(11, spotOfNine, BallPaletteColor.YELLOW, whiteFraction = 0.05)
        assertEquals(9, colourOnlyNumber(onOne), "colour alone puts the 9 on the 1's spot")
        assertEquals(1, colourOnlyNumber(onNine), "colour alone puts the 1 on the 9's spot")

        val result = BallIdentificationAndAssignment.assignToExpected(listOf(onOne, onNine), expected, ballSet)

        assertEquals(1, result.numberOf(10))
        assertEquals(9, result.numberOf(11))
        assertTrue(result.missingBallNumbers.isEmpty())
        assertTrue(result.extraCandidateIds.isEmpty())
    }

    @Test
    fun sameColourBallsKeepTheirNumbersWhateverTheOrderOfTheDetections() {
        val expected = layoutOf(1 to Vec2(1.0, 0.5), 9 to Vec2(1.2, 0.5))
        val onOne = detection(10, Vec2(1.012, 0.497), BallPaletteColor.YELLOW, whiteFraction = 0.55)
        val onNine = detection(11, Vec2(1.195, 0.506), BallPaletteColor.YELLOW, whiteFraction = 0.05)
        for (order in listOf(listOf(onOne, onNine), listOf(onNine, onOne))) {
            val result = BallIdentificationAndAssignment.assignToExpected(order, expected, ballSet)
            assertEquals(1, result.numberOf(10))
            assertEquals(9, result.numberOf(11))
        }
    }

    @Test
    fun aBallFarFromEveryExpectedSpotIsExtraAndTheBallItLooksLikeIsMissing() {
        val expected = layoutOf(1 to Vec2(1.0, 0.5), 2 to Vec2(2.0, 0.5))
        val stays = detection(10, Vec2(1.0, 0.5), BallPaletteColor.YELLOW, whiteFraction = 0.05)
        // Blue like the 2, but 0.6 m or more from either expected spot.
        val stray = detection(11, Vec2(1.5, 1.1), BallPaletteColor.BLUE, whiteFraction = 0.05)

        val result = BallIdentificationAndAssignment.assignToExpected(listOf(stays, stray), expected, ballSet)

        assertEquals(1, result.numberOf(10))
        assertEquals(listOf(11), result.extraCandidateIds)
        assertEquals(listOf(2), result.missingBallNumbers)
    }

    @Test
    fun aBallExactlyBeyondTheReachIsExtraAndWithinItKeepsItsNumber() {
        val expected = layoutOf(2 to Vec2(1.0, 0.5))
        val beyond = detection(10, Vec2(1.0 + 0.36, 0.5), BallPaletteColor.BLUE, whiteFraction = 0.05)
        val within = detection(11, Vec2(1.0 + 0.30, 0.5), BallPaletteColor.BLUE, whiteFraction = 0.05)

        val farResult = BallIdentificationAndAssignment.assignToExpected(listOf(beyond), expected, ballSet)
        assertEquals(listOf(10), farResult.extraCandidateIds)
        assertEquals(listOf(2), farResult.missingBallNumbers)

        val nearResult = BallIdentificationAndAssignment.assignToExpected(listOf(within), expected, ballSet)
        assertEquals(2, nearResult.numberOf(11), "a ball the shot moved 30 cm keeps its number when its colour is its own")
        assertTrue(nearResult.missingBallNumbers.isEmpty())
    }

    @Test
    fun theReachCanBeNarrowed() {
        val expected = layoutOf(2 to Vec2(1.0, 0.5))
        val moved = detection(10, Vec2(1.2, 0.5), BallPaletteColor.BLUE, whiteFraction = 0.05)

        val result = BallIdentificationAndAssignment.assignToExpected(
            candidates = listOf(moved),
            expected = expected,
            ballSet = ballSet,
            maxMatchDistanceMeters = 0.10,
        )

        assertEquals(listOf(10), result.extraCandidateIds)
        assertEquals(listOf(2), result.missingBallNumbers)
    }

    @Test
    fun anExpectedBallWithNoDetectionIsMissing() {
        val expected = layoutOf(1 to Vec2(1.0, 0.5), 2 to Vec2(2.0, 0.5), 3 to Vec2(2.5, 0.9))
        val found = listOf(
            detection(10, Vec2(1.0, 0.5), BallPaletteColor.YELLOW, whiteFraction = 0.05),
            detection(11, Vec2(2.5, 0.9), BallPaletteColor.RED, whiteFraction = 0.05),
        )

        val result = BallIdentificationAndAssignment.assignToExpected(found, expected, ballSet)

        assertEquals(listOf(2), result.missingBallNumbers)
        assertEquals(1, result.numberOf(10))
        assertEquals(3, result.numberOf(11))
        assertTrue(result.extraCandidateIds.isEmpty())
    }

    @Test
    fun theCueBallIsFoundFarFromItsPlannedRest() {
        val expected = layoutOf(0 to Vec2(0.6, 0.5), 2 to Vec2(2.0, 0.5))
        val found = listOf(
            detection(10, Vec2(2.0, 0.5), BallPaletteColor.BLUE, whiteFraction = 0.05),
            detection(11, Vec2(1.7, 1.0), BallPaletteColor.WHITE, whiteFraction = 0.95),
        )

        val result = BallIdentificationAndAssignment.assignToExpected(found, expected, ballSet)

        assertEquals(0, result.numberOf(11), "the white ball is the cue ball wherever it stopped")
        assertEquals(2, result.numberOf(10))
        assertTrue(result.missingBallNumbers.isEmpty())
    }

    @Test
    fun aNearDetectionOfTheWrongColourIsMatchedButFlaggedForReview() {
        val expected = layoutOf(1 to Vec2(1.0, 0.5))
        val green = detection(10, Vec2(1.0, 0.5), BallPaletteColor.GREEN, whiteFraction = 0.05)

        val result = BallIdentificationAndAssignment.assignToExpected(listOf(green), expected, ballSet)

        val match = result.matches.single()
        assertEquals(1, match.ballNumber)
        assertTrue(match.needsUserReview, "a green ball on the yellow 1's spot needs a look")
        assertFalse(result.matches.isEmpty())
    }

    @Test
    fun aFullRackKeepsEveryNumberWithJitterAndInAnyOrder() {
        val rackSpots = (1..15).associateWith { number ->
            Vec2(1.9 + 0.12 * (number % 5), 0.35 + 0.05 * number)
        }
        val expected = TableLayout(table, rackSpots.map { (n, at) -> Ball(n, at) })
        val random = Random(7)
        val found = rackSpots.map { (number, at) ->
            val colour = ballSet.colorForBall(number)
            val whiteFraction = if (number >= 9) 0.45 else 0.05
            detection(
                id = number * 10,
                at = Vec2(at.x + (random.nextDouble() - 0.5) * 0.02, at.y + (random.nextDouble() - 0.5) * 0.02),
                colour = colour,
                whiteFraction = whiteFraction,
            )
        }.shuffled(random)

        val result = BallIdentificationAndAssignment.assignToExpected(found, expected, ballSet)

        for (number in 1..15) assertEquals(number, result.numberOf(number * 10), "ball $number")
        assertTrue(result.missingBallNumbers.isEmpty())
        assertTrue(result.extraCandidateIds.isEmpty())
    }

    @Test
    fun noDetectionsLeavesEveryExpectedBallMissingAndNoExpectedBallLeavesEveryDetectionExtra() {
        val expected = layoutOf(1 to Vec2(1.0, 0.5), 2 to Vec2(2.0, 0.5))
        val none = BallIdentificationAndAssignment.assignToExpected(emptyList(), expected, ballSet)
        assertEquals(listOf(1, 2), none.missingBallNumbers)
        assertTrue(none.matches.isEmpty())

        val empty = TableLayout(table, emptyList())
        val some = BallIdentificationAndAssignment.assignToExpected(
            listOf(detection(10, Vec2(1.0, 0.5), BallPaletteColor.YELLOW, whiteFraction = 0.05)),
            empty,
            ballSet,
        )
        assertEquals(listOf(10), some.extraCandidateIds)
        assertTrue(some.missingBallNumbers.isEmpty())
    }
}
