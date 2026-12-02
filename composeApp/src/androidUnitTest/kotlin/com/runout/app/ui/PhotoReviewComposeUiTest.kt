package com.runout.app.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.center
import androidx.compose.ui.test.click
import androidx.compose.ui.test.down
import androidx.compose.ui.test.moveBy
import androidx.compose.ui.test.pinch
import androidx.compose.ui.test.swipe
import androidx.compose.ui.test.up
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.Density
import com.runout.app.camera.ImportedPhotoFrame
import com.runout.app.camera.PhotoCaptureEvaluator
import com.runout.app.camera.SampleCapturedPhotos
import com.runout.engine.math.Vec2
import com.runout.engine.model.BallSetProfile
import com.runout.engine.model.GameType
import com.runout.engine.vision.ArgbImageFrame
import com.runout.engine.vision.DetectedBallCandidate
import com.runout.engine.vision.DetectedClothSurface
import com.runout.engine.vision.LocalTapRescanResult
import com.runout.engine.vision.RawFrameDetectionSummary
import com.runout.engine.vision.TableQuadDetection
import com.runout.engine.model.TableSpec
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * The photo review step: the photo is for detection (no dragging balls on it), a tap adds a ball only on the playing
 * surface, one history covers every edit, the photo zooms, and the waits use the shared loader.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w384dp-h891dp-xxhdpi")
class PhotoReviewComposeUiTest {

    @get:Rule(order = 0)
    val settleBackgroundWork = SettleBackgroundWorkRule()

    @get:Rule(order = 1)
    val composeRule = createComposeRule()

    private val sample = SampleCapturedPhotos.allPresets().first()
    private var density = Density(3f)

    @Before
    fun freshSession() {
        PhotoReviewSession.reset()
        TableBoxGuideSession.hasDraggedCorner = false
    }

    @After
    fun forgetSession() {
        PhotoReviewSession.reset()
    }

    private fun show(
        search: PhotoReviewSearch? = null,
        initialPhoto: ImportedPhotoFrame? = null,
        displayMode: AppDisplayMode = AppDisplayMode.SIMPLE,
    ) {
        composeRule.setContent {
            density = LocalDensity.current
            MaterialTheme(colorScheme = RunoutDarkColorScheme) {
                CompositionLocalProvider(
                    LocalPhotoReviewSearch provides (search ?: PixelPhotoReviewSearch),
                ) {
                    Box(modifier = Modifier.fillMaxSize()) {
                        PhotoCaptureAndConfirmScreen(
                            ballSet = BallSetProfile.standardPool(),
                            lastPlayedGameType = GameType.NINE_BALL,
                            onConfirmScannedLayout = { _, _, _, _ -> },
                            displayMode = displayMode,
                            initialPhoto = initialPhoto,
                        )
                    }
                }
            }
        }
    }

    private fun openTheFirstSample(displayMode: AppDisplayMode = AppDisplayMode.SIMPLE) {
        show(displayMode = displayMode)
        composeRule.onNodeWithText("No table nearby? Try a built-in sample photo").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText(sample.title).performScrollTo().performClick()
        waitForTheBallTable()
    }

    private fun waitForTheBallTable() {
        composeRule.waitUntil(timeoutMillis = 60_000L) {
            composeRule.onAllNodes(hasText("Your table (", substring = true)).fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.waitForIdle()
    }

    private fun ballCount(): Int {
        val title = composeRule.onAllNodes(hasText("Your table (", substring = true)).fetchSemanticsNodes().first()
            .config.getOrNull(SemanticsProperties.Text)?.first()?.text.orEmpty()
        return title.substringAfter("(").substringBefore(" ").toInt()
    }

    private fun foundBalls() = composeRule.onAllNodes(
        SemanticsMatcher("a found ball") {
            it.config.getOrNull(SemanticsProperties.TestTag)?.startsWith(PHOTO_BALL_TAG_PREFIX) == true
        },
    )

    /** Where each found ball's node is, relative to the photo view. */
    private fun ballPositionsOnThePhoto(): List<Offset> {
        val view = composeRule.onNodeWithTag(PHOTO_REVIEW_VIEW_TAG).fetchSemanticsNode().boundsInRoot
        return foundBalls().fetchSemanticsNodes().map { it.boundsInRoot.center - view.topLeft }
    }

    private fun statusText(): String? =
        composeRule.onAllNodesWithTag(PHOTO_STATUS_TAG).fetchSemanticsNodes().firstOrNull()
            ?.config?.getOrNull(SemanticsProperties.Text)?.first()?.text

    private fun transformOf(photo: com.runout.app.camera.CapturedTablePhoto): PhotoViewTransform {
        val size = composeRule.onNodeWithTag(PHOTO_REVIEW_VIEW_TAG).fetchSemanticsNode().size
        return PhotoViewTransform(
            imageWidthPx = photo.intrinsics.imageWidthPx.toDouble(),
            imageHeightPx = photo.intrinsics.imageHeightPx.toDouble(),
            viewWidthPx = size.width.toDouble(),
            viewHeightPx = size.height.toDouble(),
            insetPx = with(density) { PHOTO_VIEW_INSET.toPx() }.toDouble(),
        )
    }

    /** The point of the box furthest from every found ball: bare cloth. */
    private fun emptyClothPoint(photo: com.runout.app.camera.CapturedTablePhoto): Vec2 {
        val c = photo.detectedQuadCornersPx
        var best = Vec2(0.0, 0.0)
        var bestDistance = -1.0
        for (i in 2..8) {
            for (j in 2..8) {
                val u = i / 10.0
                val v = j / 10.0
                val top = c[0] * (1 - u) + c[3] * u
                val bottom = c[1] * (1 - u) + c[2] * u
                val point = top * (1 - v) + bottom * v
                val nearest = photo.rawDetections.minOfOrNull { it.imageCenterPx.distanceTo(point) } ?: 1e9
                if (nearest > bestDistance) {
                    bestDistance = nearest
                    best = point
                }
            }
        }
        return best
    }

    private fun tapPhotoAt(imagePoint: Vec2, photo: com.runout.app.camera.CapturedTablePhoto = sample) {
        val at = transformOf(photo).imageToView(imagePoint)
        composeRule.onNodeWithTag(PHOTO_REVIEW_VIEW_TAG).performScrollTo()
        composeRule.onNodeWithTag(PHOTO_REVIEW_VIEW_TAG).performTouchInput { click(at) }
        composeRule.waitForIdle()
    }

    // ---- the photo is for detection ---------------------------------------------------------------------------------

    @Test
    fun aDragThatStartsOnAFoundBallDoesNotMoveIt() {
        openTheFirstSample()
        composeRule.onNodeWithTag(PHOTO_REVIEW_VIEW_TAG).performScrollTo()
        val before = ballPositionsOnThePhoto()
        assertTrue("the sample shows balls", before.isNotEmpty())
        val start = transformOf(sample).imageToView(sample.rawDetections.first().imageCenterPx)

        composeRule.onNodeWithTag(PHOTO_REVIEW_VIEW_TAG).performTouchInput {
            swipe(start = start, end = Offset(start.x + 90f, start.y + 40f), durationMillis = 300)
        }
        composeRule.waitForIdle()

        assertEquals("no ball moves on the photo", before, ballPositionsOnThePhoto())
        assertEquals(PhotoReviewMessages.BALLS_MOVE_ON_TABLE, statusText())
    }

    @Test
    fun aTapOutsideThePlayingSurfaceIsRefusedAndAddsNothing() {
        openTheFirstSample()
        val balls = ballCount()
        composeRule.onNodeWithTag(PHOTO_REVIEW_VIEW_TAG).performScrollTo()

        // The dark inset around the photo is as far from the table as a tap can be.
        composeRule.onNodeWithTag(PHOTO_REVIEW_VIEW_TAG).performTouchInput { click(Offset(center.x, 8f)) }
        composeRule.waitForIdle()

        assertEquals(PhotoReviewMessages.OUTSIDE_SURFACE, statusText())
        assertEquals(balls, ballCount())
        composeRule.onNodeWithTag(PHOTO_UNDO_TAG).assertIsNotEnabled()
    }

    @Test
    fun aTapOnBareClothInsideTheSurfaceAddsOneBall() {
        openTheFirstSample()
        val balls = ballCount()

        tapPhotoAt(emptyClothPoint(sample))
        composeRule.waitUntil(timeoutMillis = 30_000L) { ballCount() == balls + 1 }

        assertTrue(statusText().orEmpty().startsWith("Added a ball here as #"))
        composeRule.onNodeWithTag(PHOTO_UNDO_TAG).assertIsEnabled()
    }

    @Test
    fun aTapOnAFoundBallSelectsItAndDoneLetsGo() {
        openTheFirstSample()
        composeRule.onNodeWithTag(PHOTO_REVIEW_VIEW_TAG).performScrollTo()
        assertTrue(composeRule.onAllNodesWithTag(PHOTO_BALL_PANEL_TAG).fetchSemanticsNodes().isEmpty())

        val at = transformOf(sample).imageToView(sample.rawDetections.first().imageCenterPx)
        composeRule.onNodeWithTag(PHOTO_REVIEW_VIEW_TAG).performTouchInput { click(at) }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag(PHOTO_BALL_PANEL_TAG).performScrollTo().assertExists()
        composeRule.onNodeWithText("Done").performScrollTo().performClick()
        composeRule.waitForIdle()
        assertTrue(composeRule.onAllNodesWithTag(PHOTO_BALL_PANEL_TAG).fetchSemanticsNodes().isEmpty())
    }

    // ---- a ball dragged while zoomed in -----------------------------------------------------------------------------

    @Test
    fun aDragOnAFoundBallWhileZoomedInPansThePhotoAndTellsOnceWhereBallsMove() {
        openTheFirstSample()
        composeRule.onNodeWithTag(PHOTO_REVIEW_VIEW_TAG).performScrollTo()
        composeRule.onAllNodes(hasContentDescription(ZOOM_IN_DESCRIPTION)).onFirst().performClick()
        composeRule.waitUntil(5_000L) { zoomState() == "Zoom 1.5 times" }
        composeRule.waitForIdle()
        assertFalse(PhotoReviewSession.ballDragHintShown)
        assertNotEquals(PhotoReviewMessages.BALLS_MOVE_ON_TABLE, statusText())

        // The found ball nearest the middle of the view is clear of the corner handles.
        val size = composeRule.onNodeWithTag(PHOTO_REVIEW_VIEW_TAG).fetchSemanticsNode().size
        val middle = Offset(size.width / 2f, size.height / 2f)
        val start = ballPositionsOnThePhoto()
            .filter { it.x in 0f..size.width.toFloat() && it.y in 0f..size.height.toFloat() }
            .minByOrNull { (it - middle).getDistance() }
        assertNotNull("a found ball is in view at 1.5x", start)

        composeRule.onNodeWithTag(PHOTO_REVIEW_VIEW_TAG).performTouchInput {
            swipe(start = start!!, end = Offset(start.x + 90f, start.y + 40f), durationMillis = 300)
        }
        composeRule.waitForIdle()

        assertEquals(PhotoReviewMessages.BALLS_MOVE_ON_TABLE, statusText())
        assertTrue(PhotoReviewSession.ballDragHintShown)
        // The drag panned the photo: the zoom is as it was and the balls are not where they were.
        assertEquals("Zoom 1.5 times", zoomState())
    }

    @Test
    fun aDragOnEmptyClothWhileZoomedInSaysNothing() {
        openTheFirstSample()
        composeRule.onNodeWithTag(PHOTO_REVIEW_VIEW_TAG).performScrollTo()
        composeRule.onAllNodes(hasContentDescription(ZOOM_IN_DESCRIPTION)).onFirst().performClick()
        composeRule.waitUntil(5_000L) { zoomState() == "Zoom 1.5 times" }
        composeRule.waitForIdle()

        // The point of the view furthest from every ball and every corner handle.
        val size = composeRule.onNodeWithTag(PHOTO_REVIEW_VIEW_TAG).fetchSemanticsNode().size
        val zoomed = transformOf(sample).copy(zoom = 1.5).clamped()
        val taken = ballPositionsOnThePhoto() + sample.detectedQuadCornersPx.map { zoomed.imageToView(it) }
        val candidates = (1..9).flatMap { i -> (1..9).map { j -> Offset(size.width * i / 10f, size.height * j / 10f) } }
        val at = candidates.maxByOrNull { point -> taken.minOf { (it - point).getDistance() } }!!
        assertTrue("room for a drag away from balls and handles", taken.minOf { (it - at).getDistance() } > 60f * density.density)
        composeRule.onNodeWithTag(PHOTO_REVIEW_VIEW_TAG).performTouchInput {
            swipe(start = at, end = Offset(at.x + 90f, at.y + 40f), durationMillis = 300)
        }
        composeRule.waitForIdle()

        assertFalse(PhotoReviewSession.ballDragHintShown)
        assertNotEquals(PhotoReviewMessages.BALLS_MOVE_ON_TABLE, statusText())
    }

    // ---- Simple and Pro ---------------------------------------------------------------------------------------------

    private fun positionTexts() = composeRule.onAllNodes(hasText("Pos (", substring = true)).fetchSemanticsNodes()

    private fun confidenceTexts() = composeRule.onAllNodes(
        SemanticsMatcher("a confidence") {
            it.config.getOrNull(SemanticsProperties.Text)?.any { text -> Regex("\\d{1,3}%").matches(text.text) } == true
        },
    ).fetchSemanticsNodes()

    @Test
    fun theBallListShowsNoPositionsAndNoConfidenceInSimple() {
        openTheFirstSample(AppDisplayMode.SIMPLE)

        assertTrue(ballCount() > 0)
        assertTrue("no position in metres", positionTexts().isEmpty())
        assertTrue("no confidence", confidenceTexts().isEmpty())
        assertTrue(composeRule.onAllNodesWithText("Est. 3D Camera Height").fetchSemanticsNodes().isEmpty())
    }

    @Test
    fun theBallListShowsPositionsAndConfidenceInPro() {
        openTheFirstSample(AppDisplayMode.PRO)

        val balls = ballCount()
        assertTrue(balls > 0)
        assertEquals("a position on every row", balls, positionTexts().size)
        val feetAndInches = Regex("""Pos \(\d+ ft \d+ in, \d+ ft \d+ in\)""")
        assertTrue(
            "positions in feet and inches with Imperial set",
            positionTexts().all { node ->
                node.config.getOrNull(SemanticsProperties.Text).orEmpty().any { feetAndInches.matches(it.text) }
            },
        )
        assertEquals("a confidence on every row", balls, confidenceTexts().size)
        composeRule.onNodeWithText("Est. 3D Camera Height").performScrollTo().assertExists()
    }

    // ---- wide screens -----------------------------------------------------------------------------------------------

    /** The node's place in the root, not clipped to the screen (a node far down a scrolled column has none on screen). */
    private fun bounds(tag: String): Rect {
        val node = composeRule.onNodeWithTag(tag).fetchSemanticsNode()
        val at = node.positionInRoot
        return Rect(at.x, at.y, at.x + node.size.width, at.y + node.size.height)
    }

    @Test
    fun onANarrowScreenTheTableCardComesUnderThePhotoCardAndTheHistoryBarBetweenThem() {
        openTheFirstSample()

        val photo = bounds(PHOTO_CARD_TAG)
        val table = bounds(PHOTO_TABLE_CARD_TAG)
        val history = bounds(PHOTO_UNDO_TAG)
        assertTrue("the table card is under the photo card", table.top >= photo.bottom - 1f)
        assertTrue("the history bar is between them", history.top >= photo.bottom - 1f && history.bottom <= table.top + 1f)
        assertEquals("both cards are as wide as the screen allows", photo.width, table.width, 1f)
    }

    @Test
    @Config(sdk = [34], qualifiers = "w900dp-h700dp-xxhdpi")
    fun onAWideScreenThePhotoCardAndTheTableCardSitSideBySideWithTheHistoryBarCentredUnderBoth() {
        openTheFirstSample()
        val px = density.density

        val photo = bounds(PHOTO_CARD_TAG)
        val table = bounds(PHOTO_TABLE_CARD_TAG)
        assertTrue("the table card is at the right of the photo card", table.left >= photo.right)
        assertEquals("each card is half the width", photo.width, table.width, 1f)
        assertEquals("24 dp between the cards", 24f * px, table.left - photo.right, 1f)
        assertEquals("the cards start at the same height", photo.top, table.top, 1f)

        // The history bar is under both cards and centred on them.
        val undo = bounds(PHOTO_UNDO_TAG)
        val reset = bounds(PHOTO_RESET_TO_DETECTED_TAG)
        assertTrue("under both cards: $photo $table $undo", undo.top >= maxOf(photo.bottom, table.bottom) - 1f)
        val cardsMiddle = (photo.left + table.right) / 2f
        val barMiddle = (undo.left + reset.right) / 2f
        assertEquals("centred under both", cardsMiddle, barMiddle, 2f * px)
    }

    // ---- one history for every edit ----------------------------------------------------------------------------------

    @Test
    fun undoRedoAndResetToDetectedRoundTrip() {
        openTheFirstSample()
        val detected = ballCount()
        composeRule.onNodeWithTag(PHOTO_UNDO_TAG).assertIsNotEnabled()
        composeRule.onNodeWithTag(PHOTO_REDO_TAG).assertIsNotEnabled()
        composeRule.onNodeWithTag(PHOTO_RESET_TO_DETECTED_TAG).assertIsNotEnabled()

        tapPhotoAt(emptyClothPoint(sample))
        composeRule.waitUntil(timeoutMillis = 30_000L) { ballCount() == detected + 1 }
        composeRule.onNodeWithTag(PHOTO_RESET_TO_DETECTED_TAG).performScrollTo().assertIsEnabled()

        // Undo takes the added ball back; Redo puts it again.
        composeRule.onNodeWithTag(PHOTO_UNDO_TAG).performScrollTo().performClick()
        // The balls are identified again off the main thread, which waitForIdle does not wait for.
        composeRule.waitUntil(timeoutMillis = 30_000L) { ballCount() == detected }
        assertTrue(statusText().orEmpty().startsWith("Undone: added"))
        composeRule.onNodeWithTag(PHOTO_REDO_TAG).assertIsEnabled().performClick()
        composeRule.waitUntil(timeoutMillis = 30_000L) { ballCount() == detected + 1 }
        assertTrue(statusText().orEmpty().startsWith("Redone: added"))

        // Reset to detected is one entry: it goes back to what was found, and Undo brings the added ball back.
        composeRule.onNodeWithTag(PHOTO_RESET_TO_DETECTED_TAG).performScrollTo().performClick()
        composeRule.waitUntil(timeoutMillis = 30_000L) { ballCount() == detected }
        assertEquals(PhotoReviewMessages.RESET_TO_DETECTED, statusText())
        composeRule.onNodeWithTag(PHOTO_RESET_TO_DETECTED_TAG).assertIsNotEnabled()
        composeRule.onNodeWithTag(PHOTO_UNDO_TAG).performClick()
        composeRule.waitUntil(timeoutMillis = 30_000L) { ballCount() == detected + 1 }
    }

    @Test
    fun theHistoryRecordsNumberChangesAndUndoPutsTheOldNumberBack() {
        openTheFirstSample()
        composeRule.onNodeWithTag(PHOTO_REVIEW_VIEW_TAG).performScrollTo()
        val first = foundBalls().fetchSemanticsNodes().first()
        val tag = first.config.getOrNull(SemanticsProperties.TestTag).orEmpty()
        composeRule.onNodeWithTag(tag).performSemanticsAction(SemanticsActions.OnClick)
        composeRule.waitForIdle()

        // The number grid of the ball panel: pick a number that is not the ball's own.
        composeRule.onNodeWithTag(PHOTO_BALL_PANEL_TAG).performScrollTo()
        val description = first.config.getOrNull(SemanticsProperties.ContentDescription)?.first().orEmpty()
        val current = description.filter { it.isDigit() }.toIntOrNull()
        val target = if (current == 15) "14" else "15"
        composeRule.onNode(hasText(target) and hasAnyAncestor(hasTestTag(PHOTO_BALL_PANEL_TAG))).performScrollTo().performClick()
        composeRule.waitForIdle()

        val undoDescription = composeRule.onNodeWithTag(PHOTO_UNDO_TAG).fetchSemanticsNode()
            .config.getOrNull(SemanticsProperties.ContentDescription)?.first().orEmpty()
        assertTrue("Undo says what it takes back: $undoDescription", undoDescription.startsWith("Undo changed "))
        assertTrue(undoDescription.endsWith("to #$target"))
        assertTrue(statusText().orEmpty().contains("is now #$target"))

        composeRule.onNodeWithTag(PHOTO_UNDO_TAG).performScrollTo().performClick()
        composeRule.waitForIdle()
        assertEquals("Undone: changed", statusText().orEmpty().take(15))
        composeRule.onNodeWithTag(PHOTO_REDO_TAG).assertIsEnabled()
    }

    /** Detection that reads real pixels; a tap "finds" sixteen balls across the cloth, more than there are free numbers. */
    private class CrowdSearch(private val photo: com.runout.app.camera.CapturedTablePhoto) : PhotoReviewSearch {
        override fun detect(
            frame: ArgbImageFrame,
            quadCornersPx: List<Vec2>,
            table: TableSpec,
            previousQuads: TableQuadDetection?,
        ): RawFrameDetectionSummary = PixelPhotoReviewSearch.detect(frame, quadCornersPx, table, previousQuads)

        override fun rescan(
            frame: ArgbImageFrame,
            tapCenterPx: Vec2,
            quadCornersPx: List<Vec2>,
            existingCandidates: List<DetectedBallCandidate>,
            clothOverride: DetectedClothSurface?,
            endOnView: Boolean?,
        ): LocalTapRescanResult {
            val c = photo.detectedQuadCornersPx
            val firstId = (existingCandidates.maxOfOrNull { it.id } ?: 0) + 1
            val found = (0 until 16).map { k ->
                val u = 0.25 + 0.5 * (k % 4) / 3.0
                val v = 0.25 + 0.5 * (k / 4) / 3.0
                DetectedBallCandidate(
                    id = firstId + k,
                    imageCenterPx = (c[0] * (1 - u) + c[3] * u) * (1 - v) + (c[1] * (1 - u) + c[2] * u) * v,
                    dominantColor = com.runout.engine.model.BallPaletteColor.WHITE,
                    whiteFraction = 0.85,
                )
            }
            return LocalTapRescanResult(detectedCandidates = found, usedColorFallback = false)
        }
    }

    @Test
    fun aSecondCueBallDisablesNextUntilItIsUndone() {
        val photo = PhotoCaptureEvaluator.createCapturedPhotoFromRawFrame(
            id = "review_test",
            title = "t",
            subtitle = "s",
            frame = frame,
            tableSpec = TableSpec.nineFootPool(),
        ).photo
        show(search = CrowdSearch(photo), initialPhoto = importedFrame())
        waitForTheBallTable()
        val before = ballCount()
        assertTrue("the photo has balls already", before > 0)
        composeRule.onNodeWithText(NEXT_CONFIRM_GAME_TEXT).performScrollTo().assertIsEnabled()
        assertTrue(composeRule.onAllNodesWithTag(PHOTO_DUPLICATE_BLOCK_TAG).fetchSemanticsNodes().isEmpty())

        // Sixteen white balls more than there are free numbers: they share numbers, and white ones are cue balls.
        tapPhotoAt(emptyClothPoint(photo), photo)
        composeRule.waitUntil(timeoutMillis = 60_000L) { ballCount() == before + 16 }
        assertTrue(statusText().orEmpty().contains("Another ball is also"))
        composeRule.waitUntil(timeoutMillis = 30_000L) {
            composeRule.onAllNodesWithTag(PHOTO_DUPLICATE_BLOCK_TAG).fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithText("cue balls. Change one or remove it to go on.", substring = true).performScrollTo()
        composeRule.onNodeWithText(NEXT_CONFIRM_GAME_TEXT).assertIsNotEnabled()
        composeRule.onNodeWithTag(PHOTO_CONFLICT_CARD_TAG).performScrollTo().assertExists()

        // Undo takes the whole tap back, and Next works again.
        composeRule.onNodeWithTag(PHOTO_UNDO_TAG).performScrollTo().performClick()
        composeRule.waitUntil(timeoutMillis = 30_000L) { ballCount() == before }
        composeRule.waitUntil(timeoutMillis = 30_000L) {
            composeRule.onAllNodesWithTag(PHOTO_DUPLICATE_BLOCK_TAG).fetchSemanticsNodes().isEmpty()
        }
        composeRule.onNodeWithText(NEXT_CONFIRM_GAME_TEXT).performScrollTo().assertIsEnabled()
    }

    @Test
    fun resetIdsIsGoneAndTheRemovalBannerIsReplacedByUndo() {
        openTheFirstSample()
        composeRule.onNodeWithTag(PHOTO_REVIEW_VIEW_TAG).performScrollTo()
        val first = foundBalls().fetchSemanticsNodes().first()
        composeRule.onNodeWithTag(first.config.getOrNull(SemanticsProperties.TestTag).orEmpty())
            .performSemanticsAction(SemanticsActions.OnClick)
        composeRule.waitForIdle()
        composeRule.onNode(hasText("Remove") and hasAnyAncestor(hasTestTag(PHOTO_BALL_PANEL_TAG))).performScrollTo().performClick()
        composeRule.waitForIdle()

        assertTrue(composeRule.onAllNodesWithText("Reset IDs").fetchSemanticsNodes().isEmpty())
        assertTrue(composeRule.onAllNodesWithText("recent removals available to undo", substring = true).fetchSemanticsNodes().isEmpty())
        assertTrue(statusText().orEmpty().startsWith("Removed "))
        composeRule.onNodeWithTag(PHOTO_UNDO_TAG).performScrollTo().assertIsEnabled()
    }

    // ---- outlines and zoom -----------------------------------------------------------------------------------------

    @Test
    fun theOutlinesToggleSwitchesBetweenFilledAndOutlinedMarkers() {
        openTheFirstSample()
        val chip = composeRule.onNodeWithTag(PHOTO_OUTLINES_TAG)
        chip.performScrollTo()
        assertEquals("Off", chip.fetchSemanticsNode().config.getOrNull(SemanticsProperties.StateDescription))
        assertFalse(PhotoReviewSession.outlinesOnly)

        chip.performClick()
        composeRule.waitForIdle()
        assertEquals("On", chip.fetchSemanticsNode().config.getOrNull(SemanticsProperties.StateDescription))
        assertTrue(PhotoReviewSession.outlinesOnly)

        chip.performClick()
        composeRule.waitForIdle()
        assertEquals("Off", chip.fetchSemanticsNode().config.getOrNull(SemanticsProperties.StateDescription))
    }

    private fun zoomState(): String? = composeRule.onNodeWithTag(PHOTO_REVIEW_VIEW_TAG).fetchSemanticsNode()
        .config.getOrNull(SemanticsProperties.StateDescription)

    @Test
    fun theZoomStripStepsInAndOutAndFitsTheWholePhoto() {
        openTheFirstSample()
        composeRule.onNodeWithTag(PHOTO_REVIEW_VIEW_TAG).performScrollTo()
        assertEquals("Zoom 1 time", zoomState())
        composeRule.onAllNodes(hasContentDescription(ZOOM_OUT_DESCRIPTION)).onFirst().assertIsNotEnabled()
        composeRule.onNodeWithTag(PHOTO_FIT_BUTTON_TAG).assertIsNotEnabled()
        composeRule.onAllNodes(hasContentDescription(ZOOM_IN_DESCRIPTION)).onFirst().assertIsEnabled()

        composeRule.onAllNodes(hasContentDescription(ZOOM_IN_DESCRIPTION)).onFirst().performClick()
        composeRule.waitUntil(5_000L) { zoomState() == "Zoom 1.5 times" }
        // The read-out bubble shows for a moment and is not in the accessibility tree.
        assertTrue(composeRule.onAllNodesWithTag(PHOTO_ZOOM_BUBBLE_TAG, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty())
        composeRule.onAllNodes(hasContentDescription(ZOOM_OUT_DESCRIPTION)).onFirst().assertIsEnabled()
        composeRule.onNodeWithTag(PHOTO_FIT_BUTTON_TAG).assertIsEnabled()

        repeat(4) { composeRule.onAllNodes(hasContentDescription(ZOOM_IN_DESCRIPTION)).onFirst().performClick(); composeRule.waitForIdle() }
        composeRule.waitUntil(5_000L) { zoomState() == "Zoom 6 times" }
        composeRule.onAllNodes(hasContentDescription(ZOOM_IN_DESCRIPTION)).onFirst().assertIsNotEnabled()

        composeRule.onNodeWithTag(PHOTO_FIT_BUTTON_TAG).performClick()
        composeRule.waitUntil(5_000L) { zoomState() == "Zoom 1 time" }
        composeRule.onNodeWithTag(PHOTO_FIT_BUTTON_TAG).assertIsNotEnabled()
    }

    @Test
    fun aPinchZoomsThePhotoAndFitBringsItBack() {
        openTheFirstSample()
        val view = composeRule.onNodeWithTag(PHOTO_REVIEW_VIEW_TAG)
        view.performScrollTo()
        view.performTouchInput {
            val c = center
            pinch(
                start0 = Offset(c.x - 40f, c.y),
                end0 = Offset(c.x - 160f, c.y),
                start1 = Offset(c.x + 40f, c.y),
                end1 = Offset(c.x + 160f, c.y),
                durationMillis = 200,
            )
        }
        composeRule.waitForIdle()
        assertNotEquals("Zoom 1 time", zoomState())
        composeRule.onNodeWithTag(PHOTO_FIT_BUTTON_TAG).assertIsEnabled().performClick()
        composeRule.waitUntil(5_000L) { zoomState() == "Zoom 1 time" }
    }

    @Test
    fun theZoomBubbleLeavesAboutASecondAfterTheLastChange() {
        openTheFirstSample()
        composeRule.onNodeWithTag(PHOTO_REVIEW_VIEW_TAG).performScrollTo()
        composeRule.mainClock.autoAdvance = false
        composeRule.onAllNodes(hasContentDescription(ZOOM_IN_DESCRIPTION)).onFirst().performClick()
        composeRule.mainClock.advanceTimeBy(400L)
        assertTrue(composeRule.onAllNodesWithTag(PHOTO_ZOOM_BUBBLE_TAG, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty())
        composeRule.mainClock.advanceTimeBy(1_200L)
        assertTrue(composeRule.onAllNodesWithTag(PHOTO_ZOOM_BUBBLE_TAG, useUnmergedTree = true).fetchSemanticsNodes().isEmpty())
        composeRule.mainClock.autoAdvance = true
    }

    // ---- the corners ------------------------------------------------------------------------------------------------

    @Test
    fun draggingACornerIsOneHistoryEntryAndUndoPutsTheCornerBack() {
        openTheFirstSample()
        composeRule.onNodeWithText(RESET_CORNERS_TEXT).performScrollTo().assertIsNotEnabled()
        composeRule.onNodeWithTag(PHOTO_REVIEW_VIEW_TAG).performScrollTo()
        val corner = transformOf(sample).imageToView(sample.detectedQuadCornersPx[0])

        composeRule.onNodeWithTag(PHOTO_REVIEW_VIEW_TAG).performTouchInput {
            down(corner)
            moveBy(Offset(30f, 20f))
            moveBy(Offset(30f, 20f))
            up()
        }
        composeRule.waitUntil(timeoutMillis = 30_000L) {
            composeRule.onAllNodesWithTag(PHOTO_UNDO_TAG).fetchSemanticsNodes().firstOrNull()
                ?.config?.getOrNull(SemanticsProperties.ContentDescription)?.first()?.startsWith("Undo moved the box") == true
        }
        composeRule.onNodeWithText(RESET_CORNERS_TEXT).performScrollTo().assertIsEnabled()

        composeRule.onNodeWithTag(PHOTO_UNDO_TAG).performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText(RESET_CORNERS_TEXT).assertIsNotEnabled()
        assertTrue(statusText().orEmpty().startsWith("Undone: moved the box"))
    }

    // ---- the waits --------------------------------------------------------------------------------------------------

    private val frame: ArgbImageFrame = SampleCapturedPhotos.renderPresetAsRawArgbFrame()

    private fun importedFrame() = ImportedPhotoFrame(
        id = "review_test",
        title = "Review test photo",
        subtitle = "Test frame",
        frame = frame,
    )

    @Test
    fun readingAPhotoShowsTheSharedStripWithItsPhrase() {
        composeRule.mainClock.autoAdvance = false
        show(initialPhoto = importedFrame())
        composeRule.mainClock.advanceTimeByFrame()

        composeRule.onNodeWithText(LoadingPhrases.FINDING_TABLE_AND_BALLS).assertExists()
        composeRule.mainClock.autoAdvance = true
        waitForTheBallTable()
    }

    /** Detection that reads real pixels, except the tap search, which waits until the test lets it go. */
    private class GatedSearch(private val gate: CountDownLatch) : PhotoReviewSearch {
        override fun detect(
            frame: ArgbImageFrame,
            quadCornersPx: List<Vec2>,
            table: TableSpec,
            previousQuads: TableQuadDetection?,
        ): RawFrameDetectionSummary = PixelPhotoReviewSearch.detect(frame, quadCornersPx, table, previousQuads)

        override fun rescan(
            frame: ArgbImageFrame,
            tapCenterPx: Vec2,
            quadCornersPx: List<Vec2>,
            existingCandidates: List<DetectedBallCandidate>,
            clothOverride: DetectedClothSurface?,
            endOnView: Boolean?,
        ): LocalTapRescanResult {
            gate.await(60, TimeUnit.SECONDS)
            return PixelPhotoReviewSearch.rescan(frame, tapCenterPx, quadCornersPx, existingCandidates, clothOverride, endOnView)
        }
    }

    @Test
    fun aTapSearchShowsLookingForABallUntilItEnds() {
        val gate = CountDownLatch(1)
        show(search = GatedSearch(gate), initialPhoto = importedFrame())
        waitForTheBallTable()
        val photo = PhotoCaptureEvaluator.createCapturedPhotoFromRawFrame(
            id = "review_test",
            title = "t",
            subtitle = "s",
            frame = frame,
            tableSpec = TableSpec.nineFootPool(),
        ).photo

        tapPhotoAt(emptyClothPoint(photo), photo)
        // The loader waits for its show delay, then says what is going on.
        composeRule.waitUntil(timeoutMillis = 30_000L) {
            composeRule.onAllNodesWithText(LoadingPhrases.LOOKING_FOR_BALL).fetchSemanticsNodes().isNotEmpty()
        }
        // A second tap while the search runs is ignored: the line keeps its phrase and nothing else is asked.
        tapPhotoAt(emptyClothPoint(photo), photo)
        assertTrue(composeRule.onAllNodesWithText(LoadingPhrases.LOOKING_FOR_BALL).fetchSemanticsNodes().isNotEmpty())
        // While it runs, Undo and Redo are off.
        composeRule.onNodeWithTag(PHOTO_UNDO_TAG).assertIsNotEnabled()

        gate.countDown()
        composeRule.waitUntil(timeoutMillis = 60_000L) {
            composeRule.onAllNodesWithText(LoadingPhrases.LOOKING_FOR_BALL).fetchSemanticsNodes().isEmpty()
        }
        composeRule.waitForIdle()
        assertTrue(statusText() != null)
    }

    @Test
    fun theFrameTitleIsNoLongerOnThePhoto() {
        openTheFirstSample()
        // Nothing but marks and the few labels is drawn on the photo, so no text of the instructions is in the view.
        assertTrue(composeRule.onAllNodesWithText("FRAME ALL 4 TABLE CORNERS").fetchSemanticsNodes().isEmpty())
        assertTrue(composeRule.onAllNodesWithText(CLEAR_BALLS_TEXT).fetchSemanticsNodes().isNotEmpty())
    }
}
