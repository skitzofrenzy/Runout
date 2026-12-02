package com.runout.app.ui

import com.runout.engine.math.Vec2
import com.runout.engine.model.Ball
import com.runout.engine.model.TableLayout
import com.runout.engine.model.TableSpec
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** The rules of tap, then drag and of the rings the table view of the photo review draws, apart from the gestures. */
class BallSelectionTest {
    private val table = TableSpec.nineFootPool()
    private val r = table.ballRadiusMeters

    private fun ball(number: Int, x: Double, id: Int = number) = Ball(number, Vec2(x, 0.6), r, id = id)

    private val twins = TableLayout(
        table,
        listOf(ball(0, 0.5), ball(3, 1.0), ball(3, 1.5, id = Ball.FIRST_DUPLICATE_ID), ball(5, 2.0)),
    )

    @Test
    fun theSelectionRadiusIsTheLargerOfFortyEightDpAndThreeBallRadii() {
        assertEquals(144f, ballSelectionRadiusPx(minPx = 144f, ballRadiusScreenPx = 20f))
        assertEquals(150f, ballSelectionRadiusPx(minPx = 144f, ballRadiusScreenPx = 50f))
        assertEquals(48f, BALL_SELECTION_MIN_RADIUS_DP)
    }

    @Test
    fun theWindowsAndTheFadeAreTheSpecifiedOnes() {
        assertEquals(1_500L, BALL_SELECTION_WINDOW_MS)
        assertEquals(10_000L, BALL_SELECTION_SCREEN_READER_WINDOW_MS)
        assertEquals(200L, BALL_SELECTION_FADE_MS)
    }

    @Test
    fun theMagnifierNamesTheBallAndWhichOfTwinsItIs() {
        assertEquals("Ball #3", ballDragBadge(3, null))
        assertEquals("Ball #3 · 2", ballDragBadge(3, 2))
        assertEquals("Cue Ball", ballDragBadge(0, null))
        assertEquals("Cue Ball · 2", ballDragBadge(0, 2))
    }

    @Test
    fun aScreenReaderIsToldWhatToDoAfterATap() {
        assertEquals("Ball 5 selected. Double-tap and hold, then drag to move it.", ballSelectionAnnouncement(5, null))
        assertTrue(ballSelectionAnnouncement(0, null).startsWith("Cue ball selected."))
    }

    @Test
    fun ringsGoOnTheMarkedBallsOnlyAndTheDuplicateRingIsAmberOrCoral() {
        val marks = TableBallMarks(
            selected = setOf(5),
            duplicates = setOf(3, Ball.FIRST_DUPLICATE_ID),
            blockingDuplicates = setOf(0),
        )
        val rings = ballRings(twins, marks, pickedBallId = null, pickedAlpha = 1f)
        assertEquals(
            listOf(
                BallRing(0, BallRingKind.BLOCKING_DUPLICATE),
                BallRing(3, BallRingKind.DUPLICATE),
                BallRing(Ball.FIRST_DUPLICATE_ID, BallRingKind.DUPLICATE),
                BallRing(5, BallRingKind.SELECTED),
            ),
            rings,
        )
    }

    @Test
    fun aBallThatIsSelectedAndATwinHasBothRings() {
        val marks = TableBallMarks(selected = setOf(3), duplicates = setOf(3, Ball.FIRST_DUPLICATE_ID))
        val rings = ballRings(twins, marks, pickedBallId = null, pickedAlpha = 1f).filter { it.ballId == 3 }
        assertEquals(listOf(BallRingKind.DUPLICATE, BallRingKind.SELECTED), rings.map { it.kind })
    }

    @Test
    fun theRingOfAPickedBallFadesAndGoesAtZero() {
        val none = TableBallMarks()
        assertEquals(listOf(BallRing(5, BallRingKind.SELECTED, 1f)), ballRings(twins, none, pickedBallId = 5, pickedAlpha = 1f))
        assertEquals(listOf(BallRing(5, BallRingKind.SELECTED, 0.4f)), ballRings(twins, none, pickedBallId = 5, pickedAlpha = 0.4f))
        assertEquals(emptyList(), ballRings(twins, none, pickedBallId = 5, pickedAlpha = 0f))
    }

    @Test
    fun aPickedBallThatIsAlsoSelectedByTheCallerKeepsItsFullRing() {
        val rings = ballRings(twins, TableBallMarks(selected = setOf(5)), pickedBallId = 5, pickedAlpha = 0.3f)
        assertEquals(listOf(BallRing(5, BallRingKind.SELECTED, 1f)), rings)
    }

    @Test
    fun thePhotoReviewMarksTheSelectedBallTheTwinsAndTheirOrdinals() {
        // Detections 10 and 11 are both a 3 (the second has id 100); 13 and 14 are two cue balls.
        val balls = listOf(ReviewedBall(10, 3), ReviewedBall(11, 3), ReviewedBall(12, 5), ReviewedBall(13, 0), ReviewedBall(14, 0))
        val ids = mapOf(10 to 3, 11 to Ball.FIRST_DUPLICATE_ID, 12 to 5, 13 to 0, 14 to Ball.FIRST_DUPLICATE_ID + 1)
        val ordinals = mapOf(10 to 1, 11 to 2, 13 to 1, 14 to 2)

        val marks = photoTableBallMarks(balls, ids, ordinals, selectedCandidateId = 11)

        assertEquals(setOf(Ball.FIRST_DUPLICATE_ID), marks.selected)
        assertEquals(setOf(3, Ball.FIRST_DUPLICATE_ID), marks.duplicates)
        assertEquals(setOf(0, Ball.FIRST_DUPLICATE_ID + 1), marks.blockingDuplicates)
        assertEquals(
            mapOf(3 to 1, Ball.FIRST_DUPLICATE_ID to 2, 0 to 1, Ball.FIRST_DUPLICATE_ID + 1 to 2),
            marks.ordinals,
        )
    }

    @Test
    fun aTableWithNoRepeatedNumberAndNoSelectionHasNoMarks() {
        val balls = listOf(ReviewedBall(10, 3), ReviewedBall(12, 5))
        val marks = photoTableBallMarks(balls, mapOf(10 to 3, 12 to 5), emptyMap(), selectedCandidateId = null)
        assertTrue(marks.isEmpty)
        assertTrue(marks.ordinals.isEmpty())
    }
}
