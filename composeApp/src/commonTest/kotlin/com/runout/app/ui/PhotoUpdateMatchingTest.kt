package com.runout.app.ui

import com.runout.engine.math.Vec2
import com.runout.engine.model.Ball
import com.runout.engine.model.BallPaletteColor
import com.runout.engine.model.BallSetProfile
import com.runout.engine.model.TableLayout
import com.runout.engine.model.TableSpec
import com.runout.engine.vision.DetectedBallCandidate
import com.runout.engine.vision.IdentifiedBallResult
import com.runout.engine.vision.Vec3
import com.runout.engine.vision.VisionRectificationResult
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The state of the photo scan in update mode: corners, numbers from the expected table, balls not found. */
class PhotoUpdateMatchingTest {
    private val table = TableSpec.nineFootPool()
    private val ballSet = BallSetProfile.standardPool()

    private fun expectedOf(vararg spots: Pair<Int, Vec2>) =
        TableLayout(table, spots.map { (number, at) -> Ball(number, at) })

    private fun candidate(id: Int, colour: BallPaletteColor, whiteFraction: Double) = DetectedBallCandidate(
        id = id,
        imageCenterPx = Vec2(0.0, 0.0),
        dominantColor = colour,
        whiteFraction = whiteFraction,
    )

    /** What the scan reports before the expected table is known: colour-only numbers, all sure of themselves. */
    private fun scanned(vararg balls: Pair<Int, Ball>): VisionRectificationResult {
        val identified = balls.map { (candidateId, ball) ->
            IdentifiedBallResult(
                candidateId = candidateId,
                ball = ball,
                rawClothPositionMeters = ball.position,
                identificationConfidence = 0.9,
                needsUserReview = false,
            )
        }
        return VisionRectificationResult(
            layout = TableLayout(table, identified.map { it.ball }),
            identifiedBalls = identified,
            frozenBalls = emptyList(),
            cameraPositionMeters = Vec3(0.0, 0.0, 1.6),
        )
    }

    // ---- corners ----------------------------------------------------------------------------------------------------

    private val remembered = ScanCorners(
        cornersPx = listOf(Vec2(10.0, 10.0), Vec2(90.0, 10.0), Vec2(90.0, 50.0), Vec2(10.0, 50.0)),
        imageWidthPx = 1920,
        imageHeightPx = 1080,
    )
    private val detected = listOf(Vec2(1.0, 1.0), Vec2(2.0, 1.0), Vec2(2.0, 2.0), Vec2(1.0, 2.0))

    @Test
    fun theLastCornersStartAPhotoOfTheSameSize() {
        assertEquals(remembered.cornersPx, startingCorners(detected, 1920, 1080, remembered))
    }

    @Test
    fun aPhotoOfAnotherSizeStartsWithItsOwnCorners() {
        assertEquals(detected, startingCorners(detected, 1080, 1920, remembered))
        assertEquals(detected, startingCorners(detected, 1920, 1081, remembered))
        assertEquals(detected, startingCorners(detected, null, null, remembered), "a sample has no pixel frame")
    }

    @Test
    fun withNothingRememberedThePhotoStartsWithItsOwnCorners() {
        assertEquals(detected, startingCorners(detected, 1920, 1080, null))
    }

    // ---- numbers from the expected table ------------------------------------------------------------------------------

    @Test
    fun theOneAndTheNineKeepTheirNumbersAgainstTheColourOnlyScan() {
        val expected = expectedOf(1 to Vec2(1.0, 0.5), 9 to Vec2(1.2, 0.5), 2 to Vec2(2.0, 0.9))
        val detections = listOf(
            candidate(10, BallPaletteColor.YELLOW, whiteFraction = 0.55),
            candidate(11, BallPaletteColor.YELLOW, whiteFraction = 0.05),
            candidate(12, BallPaletteColor.BLUE, whiteFraction = 0.05),
        )
        // The colour-only scan traded the 1 and the 9.
        val rectification = scanned(
            10 to Ball(9, Vec2(1.01, 0.5)),
            11 to Ball(1, Vec2(1.2, 0.49)),
            12 to Ball(2, Vec2(2.0, 0.9)),
        )

        val result = renumberAgainstExpected(rectification, detections, expected, ballSet)

        val numbers = result.identifiedBalls.associate { it.candidateId to it.ball.number }
        assertEquals(mapOf(10 to 1, 11 to 9, 12 to 2), numbers)
        assertEquals(setOf(1, 9, 2), result.layout.balls.map { it.number }.toSet())
        // The two yellows fit their numbers poorly by colour, so they are shown for review; the blue 2 is not.
        assertFalse(result.identifiedBalls.first { it.candidateId == 12 }.needsUserReview)
        assertEquals(Vec2(1.01, 0.5), result.identifiedBalls.first { it.candidateId == 10 }.ball.position)
    }

    @Test
    fun aBallThatLandedFarAwayTakesTheNumberOfTheMissingBallOfItsColour() {
        val expected = expectedOf(1 to Vec2(1.0, 0.5), 2 to Vec2(2.0, 0.5))
        val detections = listOf(
            candidate(10, BallPaletteColor.YELLOW, whiteFraction = 0.05),
            candidate(11, BallPaletteColor.BLUE, whiteFraction = 0.05),
        )
        val rectification = scanned(10 to Ball(1, Vec2(1.0, 0.5)), 11 to Ball(2, Vec2(0.4, 1.1)))

        val result = renumberAgainstExpected(rectification, detections, expected, ballSet)

        val moved = result.identifiedBalls.first { it.candidateId == 11 }
        assertEquals(2, moved.ball.number, "the blue ball the shot sent 1 m away is still the 2")
        assertTrue(moved.needsUserReview, "a ball that is not where it was expected is shown for review")
        assertFalse(result.identifiedBalls.first { it.candidateId == 10 }.needsUserReview)
        assertTrue(missingExpectedBalls(result.layout, expected).isEmpty())
    }

    @Test
    fun aBallOfNoMissingColourGetsAnUnusedNumberAndIsFlagged() {
        val expected = expectedOf(1 to Vec2(1.0, 0.5))
        val detections = listOf(
            candidate(10, BallPaletteColor.YELLOW, whiteFraction = 0.05),
            candidate(11, BallPaletteColor.GREEN, whiteFraction = 0.05),
        )
        val rectification = scanned(10 to Ball(1, Vec2(1.0, 0.5)), 11 to Ball(6, Vec2(2.4, 1.0)))

        val result = renumberAgainstExpected(rectification, detections, expected, ballSet)

        val extra = result.identifiedBalls.first { it.candidateId == 11 }
        assertEquals(6, extra.ball.number)
        assertTrue(extra.needsUserReview)
        assertEquals(setOf(1, 6), result.layout.balls.map { it.number }.toSet(), "no number is used twice")
    }

    // ---- balls the photo did not show ---------------------------------------------------------------------------------

    @Test
    fun theExpectedBallsThePhotoDidNotShowAreListedInOrder() {
        val expected = expectedOf(5 to Vec2(1.0, 0.5), 2 to Vec2(2.0, 0.5), 7 to Vec2(2.5, 0.5))
        val seen = TableLayout(table, listOf(Ball(2, Vec2(2.0, 0.5))))

        assertEquals(listOf(5, 7), missingExpectedBalls(seen, expected).map { it.number })
        assertTrue(missingExpectedBalls(expected, expected).isEmpty())
    }

    @Test
    fun theLayoutIsNotReadyUntilEveryMissingBallHasAnAnswer() {
        val expected = expectedOf(5 to Vec2(1.0, 0.5), 2 to Vec2(2.0, 0.5), 7 to Vec2(2.5, 0.5))
        val seen = TableLayout(table, listOf(Ball(2, Vec2(2.1, 0.55))))

        assertNull(layoutWithMissingBallsSettled(seen, expected, emptyMap()))
        assertNull(layoutWithMissingBallsSettled(seen, expected, mapOf(5 to MissingBallChoice.KEEP)))
    }

    @Test
    fun aKeptBallStaysWhereItWasAndAPottedBallLeavesTheTable() {
        val expected = expectedOf(5 to Vec2(1.0, 0.5), 2 to Vec2(2.0, 0.5), 7 to Vec2(2.5, 0.5))
        val seen = TableLayout(table, listOf(Ball(2, Vec2(2.1, 0.55))))

        val settled = assertNotNull(
            layoutWithMissingBallsSettled(
                seen,
                expected,
                mapOf(5 to MissingBallChoice.KEEP, 7 to MissingBallChoice.POTTED),
            ),
        )

        assertEquals(listOf(2, 5), settled.balls.map { it.number })
        assertEquals(Vec2(2.1, 0.55), settled.ballByNumber(2)?.position, "a ball that was found keeps the photo's spot")
        assertEquals(Vec2(1.0, 0.5), settled.ballByNumber(5)?.position, "a kept ball stays at its last position")
        assertNull(settled.ballByNumber(7))
    }

    @Test
    fun aBallAnsweredOffTheTableLeavesTheTableLikeAPottedOneAndIsReportedApart() {
        val expected = expectedOf(5 to Vec2(1.0, 0.5), 2 to Vec2(2.0, 0.5), 7 to Vec2(2.5, 0.5), 0 to Vec2(0.5, 0.5))
        val seen = TableLayout(table, listOf(Ball(2, Vec2(2.1, 0.55))))
        val choices = mapOf(
            5 to MissingBallChoice.OFF_TABLE,
            7 to MissingBallChoice.POTTED,
            0 to MissingBallChoice.OFF_TABLE,
        )

        val settled = assertNotNull(layoutWithMissingBallsSettled(seen, expected, choices))

        assertEquals(listOf(2), settled.balls.map { it.number }, "potted and off the table both take the ball off")
        assertEquals(setOf(0, 5), ballsAnsweredOffTable(seen, expected, choices), "only the off-table answers are reported")
    }

    @Test
    fun noBallIsReportedOffTheTableWhenNoneWasAnswered() {
        val expected = expectedOf(5 to Vec2(1.0, 0.5), 2 to Vec2(2.0, 0.5))
        val seen = TableLayout(table, listOf(Ball(2, Vec2(2.1, 0.55))))

        assertTrue(ballsAnsweredOffTable(seen, expected, mapOf(5 to MissingBallChoice.KEEP)).isEmpty())
        assertTrue(ballsAnsweredOffTable(seen, expected, emptyMap()).isEmpty())
    }

    @Test
    fun aTableWithNothingMissingIsReadyAsItIs() {
        val expected = expectedOf(2 to Vec2(2.0, 0.5))
        val seen = TableLayout(table, listOf(Ball(2, Vec2(2.1, 0.55))))
        assertEquals(seen, layoutWithMissingBallsSettled(seen, expected, emptyMap()))
    }

    // ---- wording ------------------------------------------------------------------------------------------------------

    @Test
    fun theUpdateHasTwoStepsAndTheCheckStepIsCalledCheckTheTable() {
        assertEquals("Step 1 of 2 • Choose a Table Photo", photoStepHeader(1, "Choose a Table Photo", PhotoScanMode.UPDATE))
        assertEquals("Step 2 of 2 • Check the table", photoStepHeader(2, "Check Corners & Balls", PhotoScanMode.UPDATE))
        assertEquals("Step 3 of 3 • Confirm Game & Group", photoStepHeader(3, "Confirm Game & Group", PhotoScanMode.NEW_TABLE))
        assertEquals("Step 2 of 3 • Check Corners & Balls", photoStepHeader(2, "Check Corners & Balls", PhotoScanMode.NEW_TABLE))
    }
}
