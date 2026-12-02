package com.runout.app.ui

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import com.runout.app.camera.PhotoCaptureEvaluator
import com.runout.app.camera.SampleCapturedPhotos
import com.runout.engine.math.Vec2
import com.runout.engine.model.BallPaletteColor
import com.runout.engine.model.BallSetProfile
import com.runout.engine.model.GameType
import com.runout.engine.model.TableSpec
import com.runout.engine.vision.DetectedBallCandidate
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The logic of the photo review step that needs no screen: history, tap zones, zoom, targets and labels. */
class PhotoReviewModelTest {

    private val corners = listOf(Vec2(100.0, 100.0), Vec2(900.0, 100.0), Vec2(900.0, 500.0), Vec2(100.0, 500.0))

    private fun ball(id: Int, x: Double = 200.0 + id * 10) = DetectedBallCandidate(
        id = id,
        imageCenterPx = Vec2(x, 300.0),
        dominantColor = BallPaletteColor.RED,
        whiteFraction = 0.1,
    )

    private fun snapshot(
        balls: List<DetectedBallCandidate> = emptyList(),
        overrides: Map<Int, Int> = emptyMap(),
        moved: Map<Int, Vec2> = emptyMap(),
        baseline: List<DetectedBallCandidate> = balls,
    ) = PhotoReviewSnapshot(corners, balls, baseline, overrides, moved)

    private fun entry(label: String, before: PhotoReviewSnapshot, after: PhotoReviewSnapshot) =
        PhotoReviewEntry(label, before, after)

    // ---- edit history ---------------------------------------------------------------------------------------------

    @Test
    fun anEditCanBeUndoneAndRedoneAndTheLabelsSayWhatWillHappen() {
        val before = snapshot(listOf(ball(1), ball(2)))
        val after = snapshot(listOf(ball(1)))
        var history = PhotoReviewHistory()
        assertFalse(history.canUndo)
        assertFalse(history.canRedo)
        assertNull(history.undoLabel)

        history = history.record(entry("removed ball #2", before, after))
        assertTrue(history.canUndo)
        assertEquals("removed ball #2", history.undoLabel)

        val (undone, afterUndo) = assertNotNull(history.undone())
        assertEquals(before, undone.before)
        assertFalse(afterUndo.canUndo)
        assertEquals("removed ball #2", afterUndo.redoLabel)

        val (redone, afterRedo) = assertNotNull(afterUndo.redone())
        assertEquals(after, redone.after)
        assertEquals(history, afterRedo)
    }

    @Test
    fun aNewEditClearsWhatCouldBeRedone() {
        val a = snapshot(listOf(ball(1)))
        val b = snapshot(listOf(ball(1), ball(2)))
        val c = snapshot(listOf(ball(1), ball(2), ball(3)))
        val history = PhotoReviewHistory()
            .record(entry("added ball #2", a, b))
            .undone()!!.second
        assertTrue(history.canRedo)

        val next = history.record(entry("added ball #3", a, c))
        assertFalse(next.canRedo)
        assertEquals("added ball #3", next.undoLabel)
    }

    @Test
    fun theHistoryKeepsTheNewestFiftyEntries() {
        var history = PhotoReviewHistory()
        repeat(PHOTO_REVIEW_HISTORY_LIMIT + 7) { index ->
            history = history.record(entry("edit $index", snapshot(), snapshot()))
        }
        assertEquals(PHOTO_REVIEW_HISTORY_LIMIT, history.undoable.size)
        assertEquals("edit ${PHOTO_REVIEW_HISTORY_LIMIT + 6}", history.undoLabel)
        assertEquals("edit 7", history.undoable.first().label)
    }

    @Test
    fun aNumberChangeIsAnEntryThatPutsTheOldNumberBack() {
        val balls = listOf(ball(1), ball(2))
        val before = snapshot(balls, overrides = mapOf(1 to 3, 2 to 5))
        val after = snapshot(balls, overrides = mapOf(1 to 5, 2 to 3))
        val history = PhotoReviewHistory().record(entry("changed ball #3 to #5", before, after))

        val (undone, _) = assertNotNull(history.undone())
        assertEquals(mapOf(1 to 3, 2 to 5), undone.before.numberOverrides)
        assertEquals("changed ball #3 to #5", history.undoLabel)
    }

    @Test
    fun theBallsDifferFromWhatWasDetectedWhenAnythingWasEdited() {
        val detected = listOf(ball(1), ball(2))
        assertFalse(photoBallsDifferFromDetected(snapshot(detected), assignedNumberDiffers = false))
        assertTrue(photoBallsDifferFromDetected(snapshot(detected.take(1), baseline = detected), assignedNumberDiffers = false))
        assertTrue(photoBallsDifferFromDetected(snapshot(detected + ball(3), baseline = detected), assignedNumberDiffers = false))
        assertTrue(photoBallsDifferFromDetected(snapshot(detected, moved = mapOf(1 to Vec2(1.0, 1.0))), assignedNumberDiffers = false))
        assertTrue(photoBallsDifferFromDetected(snapshot(detected), assignedNumberDiffers = true))
    }

    // ---- words -----------------------------------------------------------------------------------------------------

    @Test
    fun theStatusLineWordsAreThoseOfTheDesignGuide() {
        assertEquals("Found ball #4 here.", PhotoReviewMessages.found(listOf(4)))
        assertEquals("Found 2 balls here (#4 and #12).", PhotoReviewMessages.found(listOf(4, 12)))
        assertEquals("Found 3 balls here (#4, #7 and #12).", PhotoReviewMessages.found(listOf(4, 7, 12)))
        assertEquals(
            "Added a ball here as #4 from its colour. Tap it if the number is wrong.",
            PhotoReviewMessages.addedFromColour(4),
        )
        assertEquals("Added a ball here as #3. Another ball is also #3.", PhotoReviewMessages.addedWithSharedNumber(3))
        assertEquals("Removed ball #3.", PhotoReviewMessages.removed(3))
        assertEquals("Ball #3 is now #1.", PhotoReviewMessages.numberChanged(3, 1, alsoUsedByAnother = false))
        assertEquals("Ball #3 is now #1. Another ball is also #1.", PhotoReviewMessages.numberChanged(3, 1, alsoUsedByAnother = true))
        assertEquals("Cleared 7 balls. Tap the cloth to add balls.", PhotoReviewMessages.cleared(7))
        assertEquals("Undone: removed ball #3.", PhotoReviewMessages.undone("removed ball #3"))
        assertEquals("Redone: removed ball #3.", PhotoReviewMessages.redone("removed ball #3"))
        assertEquals("Your table (8 balls)", yourTableTitle(8))
        assertEquals("Your table (1 ball)", yourTableTitle(1))
    }

    @Test
    fun duplicateWordsSayWhichNumbersRepeatAndWhatEachBlocks() {
        fun group(number: Int, count: Int) = DuplicateGroup(number, (1..count).toList())
        assertEquals("2 balls are numbered 3", PhotoDuplicateWords.conflictLine(group(3, 2)))
        assertEquals("3 balls are numbered 4", PhotoDuplicateWords.conflictLine(group(4, 3)))
        assertEquals("2 cue balls: planning needs exactly one", PhotoDuplicateWords.conflictLine(group(0, 2)))
        assertEquals(
            "2 balls are numbered 8: 8-Ball and Blackball can't be planned with two 8s",
            PhotoDuplicateWords.conflictLine(group(8, 2)),
        )
        assertEquals("2 balls are numbered 9: 9-Ball can't be planned with two 9s", PhotoDuplicateWords.conflictLine(group(9, 2)))
        assertEquals("2 balls are numbered 10: 10-Ball can't be planned with two 10s", PhotoDuplicateWords.conflictLine(group(10, 2)))
        // With the game known (an update), every repeated number in 9-Ball or 10-Ball names it.
        assertEquals(
            "2 balls are numbered 3: 9-Ball can't be planned with two 3s",
            PhotoDuplicateWords.conflictLine(group(3, 2), GameType.NINE_BALL),
        )
        assertEquals("2 balls are numbered 3", PhotoDuplicateWords.conflictLine(group(3, 2), GameType.EIGHT_BALL))

        assertEquals(
            "2 balls are numbered 3. If your table really has two, keep them and Runout plans each one as a 3. " +
                "Otherwise fix the number first.",
            PhotoDuplicateWords.dialogBody(listOf(group(3, 2))),
        )
        assertTrue(PhotoDuplicateWords.dialogBody(listOf(group(3, 2), group(11, 2))).startsWith("2 balls are numbered 3 and 2 are numbered 11. "))
        assertEquals("Two cue balls. Change one or remove it to go on.", PhotoDuplicateWords.cueBallsLine(2))
        assertEquals(
            "Two 9s. 9-Ball needs one; change one or remove it to go on.",
            PhotoDuplicateWords.updateBlockedLine(9, 2, GameType.NINE_BALL, BallSetProfile.standardPool()),
        )
        assertEquals(
            "Two 3s. 10-Ball needs each number once; change one or remove it to go on.",
            PhotoDuplicateWords.updateBlockedLine(3, 2, GameType.TEN_BALL, BallSetProfile.standardPool()),
        )
        assertEquals("Two 9s on the table", PhotoDuplicateWords.stepThreeTitle(9, 2))
        assertEquals(
            "9-Ball needs one 9. Go back to change or remove one, or choose another game.",
            PhotoDuplicateWords.stepThreeBody(9, GameType.NINE_BALL, BallSetProfile.standardPool()),
        )
        assertEquals("Swap instead (that ball becomes #3)", swapInsteadLabel(3))
    }

    // ---- where a tap lands -----------------------------------------------------------------------------------------

    private val table = TableSpec.nineFootPool()
    private val radius = table.ballRadiusMeters

    @Test
    fun aTapOnTheClothIsOnTheSurfaceAndOneBeyondTheCushionIsOutside() {
        assertEquals(TapZone.ON_SURFACE, classifyTap(table, Vec2(table.lengthMeters / 2, table.widthMeters / 2), radius))
        assertEquals(TapZone.OUTSIDE, classifyTap(table, Vec2(-0.30, table.widthMeters / 2), radius))
        assertEquals(TapZone.OUTSIDE, classifyTap(table, Vec2(table.lengthMeters + 0.5, 0.5), radius))
        assertEquals(TapZone.OUTSIDE, classifyTap(table, Vec2(Double.NaN, 0.5), radius))
    }

    @Test
    fun aTapUpToOneBallRadiusOutsideTheSurfaceIsJustOutside() {
        // A ball frozen to a cushion has its centre one radius from the nose; a tap between that and the nose is just
        // outside the surface, which is the set of places a ball's centre can be.
        val nearNose = Vec2(table.lengthMeters / 4, 0.4 * radius)
        assertEquals(TapZone.JUST_OUTSIDE, classifyTap(table, nearNose, radius))
        val twoRadii = Vec2(table.lengthMeters / 4, -3.0 * radius)
        assertEquals(TapZone.OUTSIDE, classifyTap(table, twoRadii, radius))
    }

    @Test
    fun aBallDraggedOnTheTableStaysOnTheSurfaceAndNeverRidesOverAnotherBall() {
        val centre = Vec2(table.lengthMeters / 2, table.widthMeters / 2)
        assertEquals(centre, placeMovedBall(table, centre, radius, emptyList()))

        // Dragged past the cushion, it stops on the surface.
        val outside = placeMovedBall(table, Vec2(-1.0, table.widthMeters / 2), radius, emptyList())
        assertNotNull(outside)
        assertTrue(table.playingSurface.contains(outside, radius))

        // Onto another ball: it does not move.
        val other = Vec2(centre.x + radius, centre.y)
        assertNull(placeMovedBall(table, centre, radius, listOf(other)))
        val clear = Vec2(centre.x + 3 * radius, centre.y)
        assertNotNull(placeMovedBall(table, centre, radius, listOf(clear)))
    }

    // ---- targets ---------------------------------------------------------------------------------------------------

    @Test
    fun aBallsTargetIsAtLeast24DpAndReachesEightDpBeyondTheBall() {
        assertEquals(24f, ballTargetRadiusDp(3f))
        assertEquals(24f, ballTargetRadiusDp(16f))
        assertEquals(30f, ballTargetRadiusDp(22f))
    }

    @Test
    fun theNearestBallWhoseTargetHoldsTheTouchIsTheOneHit() {
        val targets = listOf(
            BallTarget(1, Offset(100f, 100f), 30f),
            BallTarget(2, Offset(120f, 100f), 30f),
            BallTarget(3, Offset(400f, 400f), 30f),
        )
        assertEquals(2, ballAt(Offset(114f, 100f), targets))
        assertEquals(1, ballAt(Offset(104f, 100f), targets))
        assertNull(ballAt(Offset(250f, 250f), targets))
    }

    @Test
    fun aCornerHandleHasATargetAroundItAndTheNearestWins() {
        val handles = listOf(Offset(0f, 0f), Offset(40f, 0f))
        assertEquals(0, cornerAt(Offset(10f, 5f), handles, 24f))
        assertEquals(1, cornerAt(Offset(30f, 5f), handles, 24f))
        assertNull(cornerAt(Offset(20f, 60f), handles, 24f))
    }

    @Test
    fun theViewPansTowardAnEdgeTheFingerIsHeldAt() {
        val view = Size(400f, 300f)
        assertEquals(Offset.Zero, edgePanVelocity(Offset(200f, 150f), view, 24f, 300f))
        val right = edgePanVelocity(Offset(399f, 150f), view, 24f, 300f)
        assertTrue(right.x > 280f && right.y == 0f)
        val topLeft = edgePanVelocity(Offset(0f, 0f), view, 24f, 300f)
        assertEquals(Offset(-300f, -300f), topLeft)
        val halfWay = edgePanVelocity(Offset(12f, 150f), view, 24f, 300f)
        assertEquals(-150f, halfWay.x, 0.01f)
    }

    // ---- zoom and pan ----------------------------------------------------------------------------------------------

    private fun transform(zoom: Double = 1.0) = PhotoViewTransform(
        imageWidthPx = 1000.0,
        imageHeightPx = 500.0,
        viewWidthPx = 424.0,
        viewHeightPx = 224.0,
        insetPx = 12.0,
        zoom = zoom,
    )

    @Test
    fun atOneTimesThePhotoFitsInsideTheInsetAndIsCentred() {
        val t = transform()
        assertEquals(0.4, t.fitScale, 1e-9)
        val topLeft = t.imageToView(Vec2(0.0, 0.0))
        assertEquals(12f, topLeft.x, 1e-3f)
        assertEquals(12f, topLeft.y, 1e-3f)
        val bottomRight = t.imageToView(Vec2(1000.0, 500.0))
        assertEquals(412f, bottomRight.x, 1e-3f)
        assertEquals(212f, bottomRight.y, 1e-3f)
        val back = t.viewToImage(t.imageToView(Vec2(321.0, 123.0)))
        assertEquals(321.0, back.x, 1e-3)
        assertEquals(123.0, back.y, 1e-3)
    }

    @Test
    fun zoomingAroundAPointKeepsThatPointUnderTheFinger() {
        val t = transform()
        val anchor = Offset(300f, 120f)
        val before = t.viewToImage(anchor)
        val zoomed = t.zoomedAround(anchor, 3.0)
        assertEquals(3.0, zoomed.zoom, 1e-9)
        val after = zoomed.viewToImage(anchor)
        assertEquals(before.x, after.x, 1e-3)
        assertEquals(before.y, after.y, 1e-3)
    }

    @Test
    fun theZoomStaysBetweenOneAndSixTimes() {
        val t = transform()
        assertEquals(1.0, t.zoomedAndPanned(Offset(100f, 100f), 0.2, Offset.Zero).zoom, 1e-9)
        assertEquals(6.0, t.zoomedAndPanned(Offset(100f, 100f), 20.0, Offset.Zero).zoom, 1e-9)
    }

    @Test
    fun panningStopsWhenTheInsetReachesTheEdgeOfTheView() {
        val zoomed = transform(zoom = 4.0)
        val panned = zoomed.panned(dx = 1e6, dy = 1e6)
        // The photo's top-left corner sits exactly one inset from the view's top-left corner.
        val origin = panned.imageToView(Vec2(0.0, 0.0))
        assertEquals(12f, origin.x, 1e-2f)
        assertEquals(12f, origin.y, 1e-2f)
        val other = zoomed.panned(dx = -1e6, dy = -1e6)
        val end = other.imageToView(Vec2(1000.0, 500.0))
        assertEquals(424f - 12f, end.x, 1e-2f)
        assertEquals(224f - 12f, end.y, 1e-2f)
    }

    @Test
    fun fittingGoesBackToOneTimesCentred() {
        val zoomed = transform(zoom = 3.0).panned(50.0, 20.0)
        val fitted = zoomed.fitted()
        assertEquals(1.0, fitted.zoom, 1e-9)
        assertEquals(500.0, fitted.focusX, 1e-9)
        assertEquals(250.0, fitted.focusY, 1e-9)
    }

    @Test
    fun theButtonsStepThroughTheLevelsOfTheDesignGuide() {
        assertEquals(1.5, nextZoomStep(1.0, up = true))
        assertEquals(3.0, nextZoomStep(2.5, up = true))
        assertEquals(6.0, nextZoomStep(4.0, up = true))
        assertEquals(6.0, nextZoomStep(6.0, up = true))
        assertEquals(2.0, nextZoomStep(2.5, up = false))
        assertEquals(1.0, nextZoomStep(1.5, up = false))
        assertEquals(1.0, nextZoomStep(1.0, up = false))
        assertEquals("2.5×", formatZoom(2.5))
        assertEquals("2×", formatZoom(2.0))
        assertEquals("2.5 times", zoomInWords(2.5))
    }

    @Test
    fun theViewKeepsThePhotosAspectAndIsCappedAtTheGivenHeight() {
        // 1000 x 500 photo in a 424 px wide view with a 12 px inset: 400 px wide, so 200 px tall, plus the inset.
        assertEquals(224, photoViewHeightPx(424, 1000, 500, 12, null))
        assertEquals(150, photoViewHeightPx(424, 1000, 500, 12, 150))
        // A portrait photo is letterboxed at the cap.
        assertEquals(500, photoViewHeightPx(424, 500, 1000, 12, 500))
    }

    // ---- labels ----------------------------------------------------------------------------------------------------

    @Test
    fun aCornerLabelSitsOutsideTheBoxOnTheDiagonalAndMovesInsideAtTheEdgeOfTheView() {
        val view = Size(400f, 300f)
        val centroid = Offset(200f, 150f)
        val label = Size(24f, 14f)
        val topLeft = Offset(100f, 80f)
        val outside = cornerLabelRect(topLeft, centroid, label, view, gapPx = 14f)
        // Away from the centre on both axes, the nearest edge 14 px from the handle's centre along the diagonal.
        assertTrue(outside.right < topLeft.x + 1f && outside.bottom < topLeft.y + 1f)
        assertTrue(outside.centre().x < topLeft.x && outside.centre().y < topLeft.y)

        // A corner at the very top-left of the view has no room outside, so the label moves inside on the same diagonal.
        val atEdge = cornerLabelRect(Offset(6f, 6f), centroid, label, view, gapPx = 14f)
        assertTrue(atEdge.left >= 0f && atEdge.top >= 0f)
        assertTrue(atEdge.centre().x > 6f && atEdge.centre().y > 6f)
    }

    private fun Rect.centre() = Offset((left + right) / 2f, (top + bottom) / 2f)

    @Test
    fun theSideLabelIsHiddenWhenItsPillWouldComeNearACornerLabelOrAHandle() {
        val box = listOf(Offset(40f, 40f), Offset(360f, 40f), Offset(360f, 260f), Offset(40f, 260f))
        val label = Size(120f, 14f)
        val free = sideLabelRect(box, label, inwardPx = 24f, clearancePx = 8f, cornerLabels = emptyList(), handleRadiusPx = 24f)
        assertNotNull(free)
        // Centred on the middle of the longest side, 24 px in.
        assertEquals(200f, free.centre().x, 0.5f)
        assertEquals(40f + 24f, free.centre().y, 0.5f)

        val covering = listOf(Rect(Offset(180f, 55f), Size(40f, 20f)))
        assertNull(sideLabelRect(box, label, 24f, 8f, covering, 24f))

        // A label as wide as the side runs into a handle's target.
        assertNull(sideLabelRect(box, Size(300f, 14f), 24f, 8f, emptyList(), 24f))
    }

    @Test
    fun anOutlineTagMovesToAnotherCornerWhenItWouldCoverTheNeighbouringTag() {
        val view = Size(300f, 200f)
        val tagSize = Size(14f, 12f)
        val anchors = listOf(
            TagAnchor(Offset(100f, 100f), 8f, tagSize),
            TagAnchor(Offset(112f, 100f), 8f, tagSize),
        )
        val rects = placeOutlineTags(anchors, view, gapPx = 2f)
        assertEquals(2, rects.size)
        assertFalse(rects[0].overlaps(rects[1]))
        // Neither tag covers the other's ring.
        assertFalse(rectNearCircle(rects[0], 0f, Offset(112f, 100f), 8f))
        assertFalse(rectNearCircle(rects[1], 0f, Offset(100f, 100f), 8f))
    }

    @Test
    fun anOutlineTagStaysInsideTheView() {
        val view = Size(100f, 100f)
        val tag = Size(14f, 12f)
        val rect = placeOutlineTags(listOf(TagAnchor(Offset(96f, 4f), 6f, tag)), view, gapPx = 2f).single()
        assertTrue(rect.left >= 0f && rect.top >= 0f && rect.right <= 100f && rect.bottom <= 100f)
    }

    // ---- labels keep clear of the balls --------------------------------------------------------------------------

    private val labelView = Size(400f, 300f)
    private val labelBox = listOf(Offset(60f, 60f), Offset(340f, 60f), Offset(340f, 240f), Offset(60f, 240f))
    private val cornerPill = Size(24f, 14f)
    private val labelClearance = 4f

    private fun cornerLabels(obstacles: List<LabelObstacle>): List<Rect> = placeCornerLabels(
        corners = labelBox,
        labelSizes = List(4) { cornerPill },
        view = labelView,
        gapPx = 14f,
        obstacles = obstacles,
        clearancePx = labelClearance,
    )

    private fun assertClear(rect: Rect, obstacles: List<LabelObstacle>, clearance: Float = 0f) {
        for (obstacle in obstacles) {
            assertFalse(
                rectNearCircle(rect, clearance, obstacle.centre, obstacle.radiusPx),
                "$rect covers the mark at ${obstacle.centre}",
            )
        }
    }

    @Test
    fun withNoBallsInTheWayTheCornerLabelsAreWhereTheyAlwaysWere() {
        val centroid = Offset(200f, 150f)
        val placed = cornerLabels(emptyList())
        labelBox.forEachIndexed { index, corner ->
            assertEquals(cornerLabelRect(corner, centroid, cornerPill, labelView, gapPx = 14f), placed[index])
        }
    }

    @Test
    fun aCornerLabelMovesAlongItsDiagonalOffABallMarkItWouldCover() {
        val centroid = Offset(200f, 150f)
        val usual = cornerLabelRect(labelBox[2], centroid, cornerPill, labelView, gapPx = 14f)
        val ball = LabelObstacle(usual.centre(), radiusPx = 8f)

        val placed = cornerLabels(listOf(ball))

        assertClear(placed[2], listOf(ball), labelClearance)
        assertTrue(placed[2] != usual, "the label left the spot the ball covers")
        assertTrue(placed[2].left >= 0f && placed[2].top >= 0f && placed[2].right <= 400f && placed[2].bottom <= 300f)
        // Still on the corner's diagonal, never along a side of the box.
        val away = labelBox[2] - centroid
        val offset = placed[2].centre() - labelBox[2]
        assertEquals(0f, away.x * offset.y - away.y * offset.x, 1e-2f * away.getDistance() * offset.getDistance())
        // The other three stayed where they were.
        for (index in listOf(0, 1, 3)) {
            assertEquals(cornerLabelRect(labelBox[index], centroid, cornerPill, labelView, gapPx = 14f), placed[index])
        }
    }

    @Test
    fun noCornerLabelCoversAnyBallMarkOrAnotherLabelWhateverTheBallsAre() {
        // A ball in each of the four corners' jaws, on the spot that corner's label would take.
        val centroid = Offset(200f, 150f)
        val usual = labelBox.map { cornerLabelRect(it, centroid, cornerPill, labelView, gapPx = 14f) }
        val obstacles = usual.map { LabelObstacle(it.centre(), 9f) }

        val placed = cornerLabels(obstacles)

        for (rect in placed) {
            assertClear(rect, obstacles, labelClearance)
            assertTrue(rect.left >= 0f && rect.top >= 0f && rect.right <= 400f && rect.bottom <= 300f)
        }
        for (a in placed.indices) for (b in a + 1 until placed.size) assertFalse(placed[a].overlaps(placed[b]))
    }

    @Test
    fun theSideLabelIsHiddenWhenItsPillWouldCoverABallMark() {
        val box = listOf(Offset(40f, 40f), Offset(360f, 40f), Offset(360f, 260f), Offset(40f, 260f))
        val label = Size(120f, 14f)
        val free = assertNotNull(sideLabelRect(box, label, inwardPx = 24f, clearancePx = 8f, cornerLabels = emptyList(), handleRadiusPx = 24f))

        val under = listOf(LabelObstacle(free.centre(), 6f))
        assertNull(sideLabelRect(box, label, 24f, 8f, emptyList(), 24f, balls = under))
        // A ball within the clearance of the pill also hides it; one further away does not.
        val beside = listOf(LabelObstacle(Offset(free.right + 8f + 6f, free.centre().y), 6f))
        assertNull(sideLabelRect(box, label, 24f, 8f, emptyList(), 24f, balls = beside))
        val far = listOf(LabelObstacle(Offset(200f, 200f), 6f))
        assertEquals(free, sideLabelRect(box, label, 24f, 8f, emptyList(), 24f, balls = far))
    }

    @Test
    fun anOutlineTagStaysClearOfABallWithNoTagTheOtherLabelsAndEveryMarkAroundTheBalls() {
        val view = Size(300f, 200f)
        val tagSize = Size(14f, 12f)
        val anchor = TagAnchor(Offset(100f, 100f), ringRadiusPx = 8f, tagSize = tagSize)
        val usual = placeOutlineTags(listOf(anchor), view, gapPx = 2f).single()

        // The cue ball (no tag of its own) sits where the tag would go.
        val cue = LabelObstacle(usual.centre(), 6f)
        val moved = placeOutlineTags(listOf(anchor), view, gapPx = 2f, obstacles = listOf(cue)).single()
        assertClear(moved, listOf(cue))
        assertTrue(moved != usual)

        // A corner label sits where it would go, too.
        val label = usual
        val clearOfLabel = placeOutlineTags(listOf(anchor), view, gapPx = 2f, taken = listOf(label)).single()
        assertFalse(clearOfLabel.overlaps(label))

        // Another ball's review ring reaches further than its outline: its mark radius is what a tag keeps clear of.
        val neighbour = TagAnchor(Offset(122f, 84f), ringRadiusPx = 8f, tagSize = tagSize, markRadiusPx = 18f)
        val rects = placeOutlineTags(listOf(anchor, neighbour), view, gapPx = 2f)
        assertFalse(rectNearCircle(rects[0], 0f, neighbour.centre, neighbour.markRadiusPx))
        assertFalse(rects[0].overlaps(rects[1]))
    }

    @Test
    fun aBallsMarksReachAsFarAsTheOutermostRingItWears() {
        val dp = 2f
        // Filled: the disc is 0.8 r but at least 3 dp.
        assertEquals(8f, ballMarkReachPx(10f, dp, outlines = false, flagged = false, selected = false), 1e-4f)
        assertEquals(6f, ballMarkReachPx(2f, dp, outlines = false, flagged = false, selected = false), 1e-4f)
        // Outlines: the ring at r + 1 dp with its 3 dp halo.
        assertEquals(15f, ballMarkReachPx(10f, dp, outlines = true, flagged = false, selected = false), 1e-4f)
        // The review and duplicate rings reach r + 7 dp (and half their stroke); the selection ring r + 4 dp.
        assertEquals(25.5f, ballMarkReachPx(10f, dp, outlines = false, flagged = true, selected = false), 1e-4f)
        assertEquals(20f, ballMarkReachPx(10f, dp, outlines = false, flagged = false, selected = true), 1e-4f)
        assertEquals(25.5f, ballMarkReachPx(10f, dp, outlines = true, flagged = true, selected = true), 1e-4f)
    }

    @Test
    fun aBallsMarkIsTheTableRadiusAsThePhotoShowsIt() {
        val homography = com.runout.engine.vision.PerspectiveHomography.fromTableQuad(
            listOf(
                Vec2(100.0, 100.0),
                Vec2(100.0 + 500.0 * table.lengthMeters, 100.0),
                Vec2(100.0 + 500.0 * table.lengthMeters, 100.0 + 500.0 * table.widthMeters),
                Vec2(100.0, 100.0 + 500.0 * table.widthMeters),
            ),
            table,
        )
        val px = projectedBallRadiusImagePx(homography, Vec2(1.0, 0.5), radius)
        assertTrue(abs(px - 500.0 * radius) < 1e-6, "500 px per metre top down, got $px")
        assertEquals(setOf(3), repeatedNumbers(listOf(1, 3, 3, 4)))
    }

    // ---- the built-in 8-ball sample -------------------------------------------------------------------------------------

    /** What the review screen draws for a sample at `1×` in a view [widthDp] wide at [dpPx] pixels per dp. */
    private class SampleScreen(val corners: List<Offset>, val labelSizes: List<Size>, val view: Size, val marks: List<LabelObstacle>)

    private fun sampleScreen(widthDp: Float, dpPx: Float): SampleScreen {
        val photo = SampleCapturedPhotos.angledEightFootEightBallWithFrozenAndWarmLight()
        val homography = PhotoCaptureEvaluator.homographyFor(photo)
        val scanned = PhotoCaptureEvaluator.processCapturedPhoto(photo)
        val inset = 12f * dpPx
        val widthPx = (widthDp * dpPx).toInt()
        val heightPx = photoViewHeightPx(widthPx, photo.intrinsics.imageWidthPx, photo.intrinsics.imageHeightPx, inset.toInt(), null)
        val transform = PhotoViewTransform(
            imageWidthPx = photo.intrinsics.imageWidthPx.toDouble(),
            imageHeightPx = photo.intrinsics.imageHeightPx.toDouble(),
            viewWidthPx = widthPx.toDouble(),
            viewHeightPx = heightPx.toDouble(),
            insetPx = inset.toDouble(),
            zoom = 1.0,
            focusX = photo.intrinsics.imageWidthPx / 2.0,
            focusY = photo.intrinsics.imageHeightPx / 2.0,
        ).clamped()
        val centres = photo.rawDetections.associate { it.id to it.imageCenterPx }
        val marks = scanned.identifiedBalls.map { found ->
            val radius = projectedBallRadiusImagePx(homography, found.ball.position, found.ball.radiusMeters)
            LabelObstacle(
                centre = transform.imageToView(centres.getValue(found.candidateId)),
                radiusPx = ballMarkReachPx(
                    ballRadiusPx = (radius * transform.scale).toFloat().coerceAtLeast(1f),
                    dpPx = dpPx,
                    outlines = false,
                    flagged = found.needsUserReview,
                    selected = false,
                ),
            )
        }
        return SampleScreen(
            corners = photo.detectedQuadCornersPx.map { transform.imageToView(it) },
            // The pills of "HL", "FL", "FR" and "HR" in ten-point bold type, with the padding the screen gives them.
            labelSizes = List(4) { Size(16f * dpPx + 8f * dpPx, 12f * dpPx + 4f * dpPx) },
            view = Size(widthPx.toFloat(), heightPx.toFloat()),
            marks = marks,
        )
    }

    @Test
    fun noCornerLabelCoversABallMarkOnTheEightBallSampleAtAnyPhoneWidth() {
        val dpPx = 2.625f
        for (widthDp in listOf(320f, 340f, 355f, 380f, 411f, 500f, 600f)) {
            val screen = sampleScreen(widthDp, dpPx)
            val placed = placeCornerLabels(
                corners = screen.corners,
                labelSizes = screen.labelSizes,
                view = screen.view,
                gapPx = 14f * dpPx,
                obstacles = screen.marks,
                clearancePx = 4f * dpPx,
            )

            placed.forEachIndexed { index, rect ->
                val name = "the ${TABLE_QUAD_CORNER_LABELS[index]} label at $widthDp dp"
                assertTrue(rect.left >= 0f && rect.top >= 0f && rect.right <= screen.view.width && rect.bottom <= screen.view.height, "$name is inside the view")
                assertClear(rect, screen.marks, 4f * dpPx)
                for (other in index + 1 until placed.size) assertFalse(rect.overlaps(placed[other]), "$name covers another label")
            }
        }
    }

    @Test
    fun aCornerLabelTakesAPlaceBeyondTheCornerAlongACushionLineWhenTheDiagonalHasNone() {
        // The top right corner of the box: its diagonal leaves the view on the outside and is blocked by balls inside.
        val tight = Size(370f, 300f)
        val corner = labelBox[1]
        val centroid = Offset(200f, 150f)
        val away = (corner - centroid) / (corner - centroid).getDistance()
        val inside = listOf(1f, 1.6f, 2.2f).map { step ->
            val reach = 14f * step + abs(away.x) * cornerPill.width / 2f + abs(away.y) * cornerPill.height / 2f
            LabelObstacle(corner - away * reach, 9f)
        }

        val placed = placeCornerLabels(
            corners = labelBox,
            labelSizes = List(4) { cornerPill },
            view = tight,
            gapPx = 14f,
            obstacles = inside,
            clearancePx = labelClearance,
        )

        val label = placed[1]
        assertClear(label, inside, labelClearance)
        assertTrue(label.left >= 0f && label.top >= 0f && label.right <= tight.width && label.bottom <= tight.height)
        // Straight above the corner: the right side of the box carried on past it, outside the box.
        assertEquals(corner.x, label.centre().x, 0.5f)
        assertTrue(label.bottom < corner.y, "beyond the corner, off the box: $label")
        // The other three corners are where they always were.
        for (index in listOf(0, 2, 3)) {
            assertEquals(cornerLabelRect(labelBox[index], centroid, cornerPill, tight, gapPx = 14f), placed[index])
        }
    }

    @Test
    fun whenNoSpotIsFreeTheCornerLabelStaysWhereItAlwaysWas() {
        val centroid = Offset(200f, 150f)
        // A ball mark that covers every spot a label could take at the corner: the whole view round it.
        val everywhere = LabelObstacle(labelBox[2], radiusPx = 400f)

        val placed = cornerLabels(listOf(everywhere))

        assertEquals(cornerLabelRect(labelBox[2], centroid, cornerPill, labelView, gapPx = 14f), placed[2])
    }
}
