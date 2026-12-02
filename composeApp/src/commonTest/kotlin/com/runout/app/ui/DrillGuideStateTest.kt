package com.runout.app.ui

import androidx.compose.ui.geometry.Offset
import com.runout.app.camera.FrameGrabber
import com.runout.app.camera.SampleCapturedPhotos
import com.runout.app.camera.downscaledToMaxSide
import com.runout.app.navigation.DrillGuideAim
import com.runout.app.navigation.DrillGuideSource
import com.runout.app.navigation.DrillGuideStep
import com.runout.app.tools.TutorialsAndDrillsCatalog
import com.runout.engine.math.Vec2
import com.runout.engine.model.Ball
import com.runout.engine.model.BallSetProfile
import com.runout.engine.model.PocketId
import com.runout.engine.model.TableLayout
import com.runout.engine.model.TableSpec
import com.runout.engine.vision.ArgbImageFrame
import com.runout.engine.vision.OverlayPrimitive
import com.runout.engine.vision.OverlayRequest
import com.runout.engine.vision.OverlayRole
import com.runout.engine.vision.PerspectiveHomography
import com.runout.engine.vision.TableOverlayProjector
import com.runout.engine.vision.Vec3
import kotlin.math.abs
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class DrillGuideStateTest {
    private val table = TableSpec.nineFootPool()
    private val photo = SampleCapturedPhotos.angledNineFootNineBall()

    private fun readyState(): DrillGuideState = DrillGuideState().also { it.photoReady(photo, image = null) }

    // A landscape view: the long side runs across the photo, so the box is [TL, TR, BR, BL].
    private val landscapeBox = listOf(Vec2(100.0, 100.0), Vec2(700.0, 100.0), Vec2(700.0, 400.0), Vec2(100.0, 400.0))
    private val nearLeft = Vec2(100.0, 400.0)
    private val nearRight = Vec2(700.0, 400.0)
    private val farRight = Vec2(700.0, 100.0)
    private val farLeft = Vec2(100.0, 100.0)

    // An end-on view: the far short rail is narrower, so the box is [TL, BL, BR, TR].
    private val endOnTl = Vec2(250.0, 100.0)
    private val endOnTr = Vec2(450.0, 100.0)
    private val endOnBr = Vec2(700.0, 500.0)
    private val endOnBl = Vec2(0.0, 500.0)

    @Test
    fun theGuideStartsOnThePhotoStepWithNoPhoto() {
        val state = DrillGuideState()
        assertEquals(DrillGuideStep.PHOTO, state.step)
        assertNull(state.photo)
        assertTrue(state.corners.isEmpty())
        assertFalse(state.stepBack())
    }

    @Test
    fun aReadyPhotoOpensTheCornerStepWithTheDetectedBox() {
        val state = readyState()
        assertEquals(DrillGuideStep.CORNERS, state.step)
        assertEquals(photo.detectedQuadCornersPx, state.corners)
    }

    @Test
    fun nextOpensTheGuideAndBackWalksGuideCornersPhoto() {
        val state = readyState()
        assertTrue(state.next(table))
        assertEquals(DrillGuideStep.GUIDE, state.step)

        assertTrue(state.stepBack())
        assertEquals(DrillGuideStep.CORNERS, state.step)
        assertNotNull(state.photo)

        assertTrue(state.stepBack())
        assertEquals(DrillGuideStep.PHOTO, state.step)
        assertNull(state.photo, "Going back to the photo step drops the photo")
        assertTrue(state.corners.isEmpty())

        assertFalse(state.stepBack())
    }

    @Test
    fun adjustCornersReturnsFromTheGuideToTheCorners() {
        val state = readyState()
        state.next(table)
        state.adjustCorners()
        assertEquals(DrillGuideStep.CORNERS, state.step)
    }

    @Test
    fun aTwistedBoxCannotBeContinuedWith() {
        val state = readyState()
        val c = state.corners
        state.dragCorners(listOf(c[1], c[0], c[2], c[3]))
        assertFalse(state.canContinue(table))
        assertFalse(state.next(table))
        assertEquals(DrillGuideStep.CORNERS, state.step)
    }

    @Test
    fun resetDropsThePhotoAndGoesToThePhotoStep() {
        val state = readyState()
        state.next(table)
        state.reset()
        assertEquals(DrillGuideStep.PHOTO, state.step)
        assertNull(state.photo)
        assertNull(state.image)
        assertTrue(state.corners.isEmpty())
    }

    @Test
    fun findTableTakesTheDetectedBoxBackAfterADrag() {
        val state = readyState()
        val moved = state.corners.map { Vec2(it.x + 5.0, it.y - 3.0) }
        state.dragCorners(moved)
        assertEquals(moved, state.corners)
        state.findTable()
        assertEquals(photo.detectedQuadCornersPx, state.corners)
    }

    @Test
    fun tappingTheFourCornersPlacesOneHandleEachAndThenReturnsToDragMode() {
        val state = readyState()
        state.startTapMode()
        assertTrue(state.isTapMode)
        assertTrue(state.corners.isEmpty())
        assertEquals(0, state.nextTapIndex)

        state.placeTap(nearLeft, table)
        assertEquals(listOf(nearLeft), state.corners)
        assertEquals(1, state.nextTapIndex)
        state.placeTap(nearRight, table)
        assertEquals(2, state.nextTapIndex)
        state.placeTap(farRight, table)
        assertEquals(3, state.nextTapIndex)
        assertTrue(state.isTapMode)

        state.placeTap(farLeft, table)
        assertFalse(state.isTapMode, "After four taps the corners can be dragged")
        assertNull(state.nextTapIndex)
        assertEquals(4, state.corners.size)
    }

    @Test
    fun tappedCornersOfALandscapeViewAreKeptHeadLeftFootLeftFootRightHeadRight() {
        val state = readyState()
        state.startTapMode()
        for (tap in listOf(nearLeft, nearRight, farRight, farLeft)) state.placeTap(tap, table)
        assertEquals(landscapeBox, state.corners)
    }

    @Test
    fun tappedCornersOfAnEndOnViewAreKeptInTheEndOnOrder() {
        val expected = listOf(endOnTl, endOnBl, endOnBr, endOnTr)
        val state = readyState()
        state.startTapMode()
        // Near left, near right, far right, far left.
        for (tap in listOf(endOnBl, endOnBr, endOnTr, endOnTl)) state.placeTap(tap, table)
        assertEquals(expected, state.corners)
    }

    @Test
    fun theOrderTheCornersAreTappedInDoesNotChangeTheBox() {
        val taps = listOf(nearLeft, nearRight, farRight, farLeft)
        for (shift in taps.indices) {
            val rotated = taps.drop(shift) + taps.take(shift)
            assertEquals(landscapeBox, orderTappedCorners(rotated, table), "Taps starting at index $shift")
            assertEquals(landscapeBox, orderTappedCorners(rotated.reversed(), table), "Reversed taps from $shift")
        }
    }

    @Test
    fun undoRemovesTheLastTapAndDoesNothingWhenNoneIsPlaced() {
        val state = readyState()
        state.startTapMode()
        assertFalse(state.canUndoTap)
        state.undoTap()
        assertTrue(state.isTapMode)
        assertTrue(state.corners.isEmpty())

        state.placeTap(nearLeft, table)
        state.placeTap(nearRight, table)
        assertTrue(state.canUndoTap)
        state.undoTap()
        assertEquals(listOf(nearLeft), state.corners)
        assertEquals(1, state.nextTapIndex)
        state.undoTap()
        assertTrue(state.corners.isEmpty())
        assertEquals(0, state.nextTapIndex)
    }

    @Test
    fun aTapAfterUndoReplacesTheRemovedCorner() {
        val state = readyState()
        state.startTapMode()
        state.placeTap(nearLeft, table)
        state.placeTap(Vec2(10.0, 10.0), table)
        state.undoTap()
        state.placeTap(nearRight, table)
        assertEquals(listOf(nearLeft, nearRight), state.corners)
    }

    @Test
    fun cancellingTheTapSequenceRestoresTheCornersFromBeforeIt() {
        val state = readyState()
        val before = state.corners
        state.startTapMode()
        state.placeTap(nearLeft, table)
        state.cancelTap()
        assertFalse(state.isTapMode)
        assertEquals(before, state.corners)
    }

    @Test
    fun theNextStepIsRefusedWhileTheCornersAreBeingTappedIn() {
        val state = readyState()
        state.startTapMode()
        assertFalse(state.canContinue(table))
        assertFalse(state.next(table))
    }

    @Test
    fun anExtraTapAfterTheFourthIsIgnored() {
        val state = readyState()
        state.startTapMode()
        for (tap in listOf(nearLeft, nearRight, farRight, farLeft)) state.placeTap(tap, table)
        val placed = state.corners
        state.placeTap(Vec2(1.0, 1.0), table)
        assertEquals(placed, state.corners)
    }

    @Test
    fun flippingTheEndsTwiceGivesTheBoxBackAndOnceSwapsTheEnds() {
        val state = readyState()
        val original = state.corners
        state.flipEnds()
        assertEquals(listOf(original[2], original[3], original[0], original[1]), state.corners)
        state.flipEnds()
        assertEquals(original, state.corners)
    }

    @Test
    fun theConvexCheckAcceptsABoxAndRefusesATwistedOne() {
        assertTrue(isConvexQuad(landscapeBox))
        assertTrue(isConvexQuad(landscapeBox.reversed()))
        assertFalse(isConvexQuad(listOf(landscapeBox[1], landscapeBox[0], landscapeBox[2], landscapeBox[3])))
        assertFalse(isConvexQuad(landscapeBox.take(3)))
        assertFalse(isConvexQuad(listOf(Vec2(0.0, 0.0), Vec2(1.0, 1.0), Vec2(2.0, 2.0), Vec2(3.0, 3.0))))
    }

    @Test
    fun simpleStartsWithBallsAndAimAndProWithEverything() {
        assertEquals(setOf(GuideLayer.BALLS, GuideLayer.AIM), defaultGuideLayers(AppDisplayMode.SIMPLE))
        assertEquals(GuideLayer.entries.toSet(), defaultGuideLayers(AppDisplayMode.PRO))
        assertEquals(listOf("Balls", "Aim", "Diamonds", "Ruler"), GuideLayer.entries.map { it.label })
    }

    @Test
    fun togglingALayerSwitchesItOnAndOff() {
        val simple = defaultGuideLayers(AppDisplayMode.SIMPLE)
        val withRuler = toggledGuideLayers(simple, GuideLayer.RULER)
        assertTrue(GuideLayer.RULER in withRuler)
        assertEquals(simple, toggledGuideLayers(withRuler, GuideLayer.RULER))
    }

    @Test
    fun eachLayerProjectsItsOwnOverlayRolesAndTheOutlineIsAlwaysThere() {
        assertEquals(setOf(OverlayRole.TABLE_OUTLINE), overlayRolesFor(emptySet()))
        assertTrue(OverlayRole.BALL_SPOT in overlayRolesFor(setOf(GuideLayer.BALLS)))
        assertTrue(OverlayRole.CUE_BALL_SPOT in overlayRolesFor(setOf(GuideLayer.BALLS)))
        assertFalse(OverlayRole.AIM_LINE in overlayRolesFor(setOf(GuideLayer.BALLS)))
        val aim = overlayRolesFor(setOf(GuideLayer.AIM))
        assertTrue(OverlayRole.AIM_LINE in aim && OverlayRole.GHOST_BALL in aim && OverlayRole.OBJECT_PATH in aim)
        assertEquals(
            setOf(OverlayRole.TABLE_OUTLINE, OverlayRole.DIAMOND_LINE),
            overlayRolesFor(setOf(GuideLayer.DIAMONDS)),
        )
        assertEquals(
            setOf(OverlayRole.TABLE_OUTLINE, OverlayRole.RULER),
            overlayRolesFor(setOf(GuideLayer.RULER)),
        )
    }

    @Test
    fun everyPoolDrillGetsAnAimAtItsFirstTargetBallAndSnookerGetsNone() {
        val drills = TutorialsAndDrillsCatalog.allDrills()
        for (drill in drills) {
            val aim = defaultDrillAim(drill.drillLayout, drill.drillRulesState)
            if (drill.drillLayout.table.kind == com.runout.engine.model.TableKind.POOL) {
                val firstTarget = drill.drillRulesState.legalTargetBalls(drill.drillLayout).first().number
                assertEquals(firstTarget, aim?.targetBallNumber, drill.title)
            } else {
                assertNull(aim, drill.title)
            }
        }
    }

    @Test
    fun aDrillSourceResolvesToItsCatalogueEntryAndAnUnknownOneToNothing() {
        val drills = TutorialsAndDrillsCatalog.allDrills()
        val drill = drills.first()
        val target = resolveDrillGuideTarget(DrillGuideSource.Drill(drill.id), drills, currentPlan = null)
        assertNotNull(target)
        assertEquals(drill.title, target.title)
        assertEquals(drill.drillLayout, target.layout)
        assertNull(resolveDrillGuideTarget(DrillGuideSource.Drill("no-such-drill"), drills, currentPlan = null))
    }

    @Test
    fun theCurrentPlanSourceUsesThePlanTargetAndALayoutSourceUsesItsOwn() {
        val drills = TutorialsAndDrillsCatalog.allDrills()
        val plan = DrillGuideTarget("Current table", drills.first().drillLayout, DrillGuideAim(1, PocketId.FOOT_RIGHT))
        assertEquals(plan, resolveDrillGuideTarget(DrillGuideSource.CurrentPlan, drills, plan))
        assertNull(resolveDrillGuideTarget(DrillGuideSource.CurrentPlan, drills, currentPlan = null))

        val layout = TableLayout(table, listOf(Ball(0, Vec2(1.0, 0.6)), Ball(1, Vec2(1.8, 0.6))))
        val aim = DrillGuideAim(1, PocketId.FOOT_LEFT)
        val own = resolveDrillGuideTarget(DrillGuideSource.Layout(layout, aim, "Practise this shot"), drills, plan)
        assertEquals(DrillGuideTarget("Practise this shot", layout, aim), own)
    }

    @Test
    fun theOverlayForTheSamplePhotoHoldsOnlyWhatTheLayersSwitchOn() {
        val drill = TutorialsAndDrillsCatalog.allDrills().first { it.id == "drill-stop-shot" }
        val target = DrillGuideTarget(
            title = drill.title,
            layout = drill.drillLayout,
            aim = DrillGuideAim(targetBallNumber = 1, pocketId = PocketId.FOOT_RIGHT),
        )
        val corners = photo.detectedQuadCornersPx

        val balls = assertNotNull(projectGuideOverlay(photo, corners, target, setOf(GuideLayer.BALLS)))
        val ballRoles = balls.primitives.map { it.role }.toSet()
        assertTrue(OverlayRole.BALL_SPOT in ballRoles || OverlayRole.CUE_BALL_SPOT in ballRoles)
        assertFalse(OverlayRole.AIM_LINE in ballRoles)
        assertFalse(OverlayRole.DIAMOND_LINE in ballRoles)
        assertFalse(OverlayRole.RULER in ballRoles)

        val everything = assertNotNull(projectGuideOverlay(photo, corners, target, GuideLayer.entries.toSet()))
        val roles = everything.primitives.map { it.role }.toSet()
        assertTrue(OverlayRole.AIM_LINE in roles)
        assertTrue(OverlayRole.DIAMOND_LINE in roles)
        assertTrue(OverlayRole.RULER in roles)
        assertTrue(OverlayRole.TABLE_OUTLINE in roles)
    }

    @Test
    fun noProjectionIsMadeFromFewerThanFourCorners() {
        assertNull(guideProjection(photo, photo.detectedQuadCornersPx.take(3), table))
    }

    @Test
    fun theViewStartsFittedAndCentredAndMapsPhotoPointsAndBack() {
        val t = GuideViewTransform(1280.0, 720.0, 400.0, 400.0)
        assertEquals(400.0 / 1280.0, t.scale, 1e-12)
        val centre = t.imageToCanvas(Vec2(640.0, 360.0))
        assertEquals(200f, centre.x, 1e-3f)
        assertEquals(200f, centre.y, 1e-3f)
        val back = t.canvasToImage(t.imageToCanvas(Vec2(321.0, 123.0)))
        assertEquals(321.0, back.x, 1e-3)
        assertEquals(123.0, back.y, 1e-3)
    }

    @Test
    fun pinchingKeepsThePhotoPointUnderTheFingersAndStaysWithinTheZoomLimits() {
        val start = GuideViewTransform(1280.0, 720.0, 400.0, 300.0)
        val centroid = Offset(150f, 120f)
        val pointUnder = start.canvasToImage(centroid)
        val zoomed = start.zoomedAndPanned(centroid, zoomChange = 3.0, pan = Offset.Zero)
        val after = zoomed.canvasToImage(centroid)
        assertEquals(pointUnder.x, after.x, 1e-6)
        assertEquals(pointUnder.y, after.y, 1e-6)
        assertEquals(3.0, zoomed.zoom, 1e-12)

        assertEquals(1.0, start.zoomedAndPanned(centroid, 0.2, Offset.Zero).zoom, 1e-12)
        assertTrue(zoomed.zoomedAndPanned(centroid, 100.0, Offset.Zero).zoom <= 6.0 + 1e-12)
    }

    @Test
    fun theViewNeverLeavesThePhotoAndStaysCentredWhileTheWholePhotoFits() {
        val fitted = GuideViewTransform(1280.0, 720.0, 400.0, 300.0)
        val dragged = fitted.zoomedAndPanned(Offset(200f, 150f), 1.0, Offset(500f, 500f))
        assertEquals(640.0, dragged.focusX, 1e-9)
        assertEquals(360.0, dragged.focusY, 1e-9)

        val zoomed = fitted.zoomedAndPanned(Offset(200f, 150f), 4.0, Offset.Zero)
        val farPan = zoomed.zoomedAndPanned(Offset(200f, 150f), 1.0, Offset(100000f, 100000f))
        val topLeft = farPan.imageToCanvas(Vec2(0.0, 0.0))
        assertTrue(topLeft.x <= 1e-3f && topLeft.y <= 1e-3f, "The photo's top-left corner is not pulled inside the view: $topLeft")
        assertTrue(farPan.focusX >= 0.0 && farPan.focusY >= 0.0)
    }

    @Test
    fun aTapAtAProjectedBallSpotMapsBackToThatBallsTablePositionWithinAMillimetre() {
        val spec = TableSpec.nineFootPool()
        val pxPerMeter = 400.0
        val origin = Vec2(100.0, 100.0)
        // A top-down, scaled view of the table: an identity-like (affine) homography.
        val homography = PerspectiveHomography.fromTableQuad(
            listOf(
                origin,
                origin + Vec2(spec.lengthMeters * pxPerMeter, 0.0),
                origin + Vec2(spec.lengthMeters * pxPerMeter, spec.widthMeters * pxPerMeter),
                origin + Vec2(0.0, spec.widthMeters * pxPerMeter),
            ),
            spec,
        )
        val camera = Vec3(1.27, 0.635, 1.9)
        val balls = listOf(
            Ball(0, Vec2(0.60, 0.64)),
            Ball(1, Vec2(1.82, 0.86)),
            Ball(9, Vec2(2.24, 0.30)),
            Ball(5, Vec2(0.20, 1.10)),
        )
        val layout = TableLayout(spec, balls)
        val projection = GuideProjection(homography, camera)
        val primitives = TableOverlayProjector.project(
            homography = homography,
            request = OverlayRequest(
                layout = layout,
                include = setOf(OverlayRole.BALL_SPOT, OverlayRole.CUE_BALL_SPOT),
            ),
            imageWidth = 1280,
            imageHeight = 720,
            cameraPositionMeters = camera,
        )
        val spots = primitives.filterIsInstance<OverlayPrimitive.Ellipse>()
        assertEquals(balls.size, spots.size)

        // The same transform that draws the photo, zoomed and panned.
        val view = GuideViewTransform(1280.0, 720.0, 411.0, 300.0)
            .zoomedAndPanned(Offset(150f, 110f), 2.5, Offset(-30f, 20f))
        for (spot in spots) {
            val ball = balls.first { it.number == spot.label?.toInt() }
            val tapOnCanvas = view.imageToCanvas(spot.center)
            val tapped = tablePositionAtImagePoint(projection, view.canvasToImage(tapOnCanvas), ball.radiusMeters)
            val errorMm = abs(tapped.distanceTo(ball.position)) * 1000.0
            assertTrue(errorMm < 1.0, "Ball ${ball.number} maps back ${errorMm} mm away")
        }
    }

    @Test
    fun tappedSpotsAreShownInMetresToTheCentimetreInMetric() {
        assertEquals("1.24 m", UnitSystem.METRIC.coordinate(1.2398))
        assertEquals("0.05 m", UnitSystem.METRIC.coordinate(0.05))
        assertEquals("0.00 m", UnitSystem.METRIC.coordinate(-0.001))
        assertEquals("-0.32 m", UnitSystem.METRIC.coordinate(-0.32))
        assertEquals("2.54 m", UnitSystem.METRIC.coordinate(2.54))
    }

    @Test
    fun tappedSpotsAreShownInFeetAndInchesInImperial() {
        assertEquals("4 ft 1 in", UnitSystem.IMPERIAL.coordinate(1.2398))
        assertEquals("0 ft 2 in", UnitSystem.IMPERIAL.coordinate(0.05))
        assertEquals("0 ft 0 in", UnitSystem.IMPERIAL.coordinate(-0.001))
        assertEquals("-1 ft 1 in", UnitSystem.IMPERIAL.coordinate(-0.32))
    }

    // -- Live camera ------------------------------------------------------------------------------------------------

    // A portrait live view: the near end of the table at the bottom, the far end narrower.
    private val viewWidth = 400
    private val viewHeight = 700
    private val liveNearLeft = Vec2(70.0, 600.0)
    private val liveNearRight = Vec2(330.0, 600.0)
    private val liveFarRight = Vec2(270.0, 220.0)
    private val liveFarLeft = Vec2(130.0, 220.0)

    private fun liveState(): DrillGuideState = DrillGuideState().also {
        it.requestLiveCamera(permissionGranted = true)
        it.liveViewSized(viewWidth, viewHeight, table)
    }

    private fun liveStateWithBox(): DrillGuideState = liveState().also { state ->
        for (tap in listOf(liveNearLeft, liveNearRight, liveFarRight, liveFarLeft)) state.placeTap(tap, table)
    }

    private fun assertCornersEqual(expected: List<Vec2>, actual: List<Vec2>, tolerance: Double = 1e-6) {
        assertEquals(expected.size, actual.size)
        expected.zip(actual).forEach { (e, a) ->
            assertTrue(abs(e.x - a.x) <= tolerance && abs(e.y - a.y) <= tolerance, "Expected $e but was $a")
        }
    }

    @Test
    fun theLiveCameraOpensTheCornerStepOnTheViewWithTheCornersToBeTappedIn() {
        val state = DrillGuideState()
        state.requestLiveCamera(permissionGranted = true)
        assertTrue(state.isLive)
        assertEquals(DrillGuideStep.CORNERS, state.step)
        assertTrue(state.isTapMode)
        assertNull(state.photo, "The view has no size until it is laid out")
        assertFalse(state.showCameraRationale)

        state.liveViewSized(viewWidth, viewHeight, table)
        val view = assertNotNull(state.photo)
        assertEquals(viewWidth, view.intrinsics.imageWidthPx)
        assertEquals(viewHeight, view.intrinsics.imageHeightPx)
        assertTrue(view.detectedQuadCornersPx.isEmpty())
        assertEquals(0, state.nextTapIndex)
    }

    @Test
    fun liveCornersAreTappedInViewCoordinatesAndOpenTheGuide() {
        val state = liveStateWithBox()
        assertFalse(state.isTapMode)
        assertEquals(4, state.corners.size)
        assertTrue(state.corners.all { it.x in 0.0..viewWidth.toDouble() && it.y in 0.0..viewHeight.toDouble() })
        assertTrue(isConvexQuad(state.corners))
        assertTrue(state.canContinue(table))

        assertTrue(state.next(table))
        assertEquals(DrillGuideStep.GUIDE, state.step)
        assertTrue(state.isLive)

        val target = DrillGuideTarget(
            title = "Stop shot",
            layout = TableLayout(table, listOf(Ball(0, Vec2(0.8, 0.6)), Ball(1, Vec2(1.6, 0.6)))),
            aim = DrillGuideAim(1, PocketId.FOOT_RIGHT),
        )
        val overlay = assertNotNull(
            projectGuideOverlay(assertNotNull(state.photo), state.corners, target, GuideLayer.entries.toSet()),
        )
        val roles = overlay.primitives.map { it.role }.toSet()
        assertTrue(OverlayRole.TABLE_OUTLINE in roles && OverlayRole.AIM_LINE in roles)
    }

    @Test
    fun theLiveCornersCanBeDraggedOnBothSteps() {
        val state = liveStateWithBox()
        val dragged = state.corners.toMutableList().also { it[1] = Vec2(it[1].x + 12.0, it[1].y - 9.0) }
        state.dragCorners(dragged)
        assertEquals(dragged, state.corners)
        state.next(table)
        val again = dragged.toMutableList().also { it[2] = Vec2(it[2].x - 5.0, it[2].y) }
        state.dragCorners(again)
        assertEquals(again, state.corners)
    }

    @Test
    fun lockStopsEveryChangeToTheCornersAndUnlockAllowsThemAgain() {
        val state = liveStateWithBox()
        val box = state.corners
        state.lockCorners(true)
        assertTrue(state.isLocked)

        state.dragCorners(box.map { Vec2(it.x + 20.0, it.y) })
        assertEquals(box, state.corners, "A drag does nothing while locked")
        state.flipEnds()
        assertEquals(box, state.corners, "Flipping the ends does nothing while locked")
        state.startTapMode()
        assertFalse(state.isTapMode)
        assertEquals(box, state.corners, "Starting the tap-in does nothing while locked")
        state.liveTableFound(liveViewPhoto(viewWidth, viewHeight, table).copy(detectedQuadCornersPx = box.reversed()))
        assertEquals(box, state.corners, "A found table does not replace locked corners")
        assertTrue(state.next(table), "The guide still opens while locked")

        state.lockCorners(false)
        val moved = box.map { Vec2(it.x + 20.0, it.y) }
        state.dragCorners(moved)
        assertEquals(moved, state.corners)
    }

    @Test
    fun aPhotoCannotBeLocked() {
        val state = readyState()
        state.lockCorners(true)
        assertFalse(state.isLocked)
        val moved = state.corners.map { Vec2(it.x + 5.0, it.y) }
        state.dragCorners(moved)
        assertEquals(moved, state.corners)
    }

    @Test
    fun freezeTurnsTheLiveViewIntoAStillWithTheCornersKeptOnTheSameSpotOfThePicture() {
        val state = liveStateWithBox()
        state.lockCorners(true)
        val liveBox = state.corners
        // A frame of another size than the view, as the detector gets it.
        val still = photo
        val stillWidth = still.intrinsics.imageWidthPx
        val stillHeight = still.intrinsics.imageHeightPx

        assertTrue(state.freeze(still, image = null, table = table))

        assertFalse(state.isLive)
        assertFalse(state.isLocked, "A still has nothing to lock")
        assertEquals(still, state.photo)
        assertEquals(DrillGuideStep.GUIDE, state.step, "The guide carries on over the still")
        val expected = liveBox.map { Vec2(it.x * stillWidth / viewWidth, it.y * stillHeight / viewHeight) }
        assertCornersEqual(expected, state.corners)

        // From here on it is a photo: corners drag and back steps walk to the photo step.
        val moved = state.corners.map { Vec2(it.x + 3.0, it.y + 2.0) }
        state.dragCorners(moved)
        assertEquals(moved, state.corners)
        assertTrue(state.stepBack())
        assertEquals(DrillGuideStep.CORNERS, state.step)
        assertTrue(state.stepBack())
        assertEquals(DrillGuideStep.PHOTO, state.step)
        assertNull(state.photo)
    }

    @Test
    fun freezeWithoutAUsableBoxUsesTheStillsOwnBoxAndStaysOnTheCorners() {
        val state = liveState()
        state.placeTap(liveNearLeft, table)
        assertTrue(state.freeze(photo, image = null, table = table))
        assertFalse(state.isLive)
        assertEquals(photo.detectedQuadCornersPx, state.corners)
        assertFalse(state.isTapMode)

        // A still whose frame had no table to find leaves the corners to the player.
        val empty = liveState()
        assertTrue(empty.freeze(liveViewPhoto(300, 500, table), image = null, table = table))
        assertEquals(DrillGuideStep.CORNERS, empty.step)
        assertTrue(empty.corners.isEmpty())
    }

    @Test
    fun freezeDoesNothingOutsideTheLiveView() {
        val state = readyState()
        val before = state.corners
        assertFalse(state.freeze(photo, image = null, table = table))
        assertEquals(before, state.corners)
        assertEquals(DrillGuideStep.CORNERS, state.step)
    }

    @Test
    fun leavingTheLiveStepsDropsTheLiveViewAndItsCorners() {
        val state = liveStateWithBox()
        state.next(table)
        assertTrue(state.stepBack())
        assertEquals(DrillGuideStep.CORNERS, state.step)
        assertTrue(state.isLive, "Back from the guide stays on the live view")
        assertTrue(state.stepBack())
        assertEquals(DrillGuideStep.PHOTO, state.step)
        assertFalse(state.isLive)
        assertNull(state.photo)
        assertTrue(state.corners.isEmpty())

        val left = liveStateWithBox()
        left.lockCorners(true)
        left.reset()
        assertFalse(left.isLive)
        assertFalse(left.isLocked)
        assertNull(left.photo)
    }

    @Test
    fun aGrantedPermissionOpensTheLiveViewWithoutAskingAndAMissingOneAsksFirst() {
        val granted = DrillGuideState()
        granted.requestLiveCamera(permissionGranted = true)
        assertTrue(granted.isLive)
        assertFalse(granted.showCameraRationale)

        val asked = DrillGuideState()
        asked.requestLiveCamera(permissionGranted = false)
        assertTrue(asked.showCameraRationale, "The player is told why before the system asks")
        assertFalse(asked.isLive)
        assertEquals(DrillGuideStep.PHOTO, asked.step)
    }

    @Test
    fun aRefusedPermissionKeepsThePhotoStepAndSaysSo() {
        val state = DrillGuideState()
        state.requestLiveCamera(permissionGranted = false)
        state.onCameraPermissionResult(granted = false)
        assertFalse(state.showCameraRationale)
        assertFalse(state.isLive)
        assertEquals(DrillGuideStep.PHOTO, state.step)
        assertEquals(LIVE_CAMERA_DENIED_MESSAGE, state.liveMessage)

        // The photo path still works, and its photo clears the message.
        state.photoReady(photo, image = null)
        assertEquals(DrillGuideStep.CORNERS, state.step)
        assertNull(state.liveMessage)
        assertFalse(state.isLive)
    }

    @Test
    fun anAllowedPermissionAfterTheExplanationOpensTheLiveView() {
        val state = DrillGuideState()
        state.requestLiveCamera(permissionGranted = false)
        state.onCameraPermissionResult(granted = true)
        assertTrue(state.isLive)
        assertEquals(DrillGuideStep.CORNERS, state.step)
        assertNull(state.liveMessage)
        assertFalse(state.showCameraRationale)
    }

    @Test
    fun backingOutOfTheExplanationLeavesTheGuideOnThePhotoStep() {
        val state = DrillGuideState()
        state.requestLiveCamera(permissionGranted = false)
        state.dismissCameraRationale()
        assertFalse(state.showCameraRationale)
        assertFalse(state.isLive)
        assertNull(state.liveMessage)
        assertEquals(DrillGuideStep.PHOTO, state.step)
    }

    @Test
    fun anUnavailableCameraGoesBackToThePhotoStepWithTheReason() {
        val state = liveStateWithBox()
        state.next(table)
        state.liveUnavailable("Live camera isn't available on iOS yet")
        assertFalse(state.isLive)
        assertEquals(DrillGuideStep.PHOTO, state.step)
        assertNull(state.photo)
        assertEquals("Live camera isn't available on iOS yet", state.liveMessage)

        // Said again by a view that is already gone: nothing changes.
        state.liveUnavailable("Another reason")
        assertEquals("Live camera isn't available on iOS yet", state.liveMessage)
    }

    @Test
    fun aNewViewSizeMovesTheLiveCornersAlongWithThePicture() {
        val state = liveStateWithBox()
        val before = state.corners
        state.liveViewSized(viewWidth, viewHeight, table)
        assertEquals(before, state.corners, "The same size changes nothing")

        state.liveViewSized(viewWidth * 2, viewHeight / 2, table)
        assertCornersEqual(scaledPoints(before, 2.0, 0.5), state.corners)
        val view = assertNotNull(state.photo)
        assertEquals(viewWidth * 2, view.intrinsics.imageWidthPx)
        assertEquals(viewHeight / 2, view.intrinsics.imageHeightPx)
        assertEquals(viewWidth * 2 * 0.9, view.intrinsics.focalLengthPx, 1e-9)
    }

    @Test
    fun aFoundTableOfTheViewsSizeBecomesTheLiveCorners() {
        val state = liveState()
        val found = photo.resizedTo(viewWidth, viewHeight)
        state.liveTableFound(found)
        assertEquals(found.detectedQuadCornersPx, state.corners)
        assertFalse(state.isTapMode)
        assertEquals(found, state.photo)

        // A table found in a frame of another size is not mixed up with the view.
        val other = DrillGuideState()
        other.requestLiveCamera(true)
        other.liveViewSized(300, 300, table)
        other.liveTableFound(found)
        assertTrue(other.corners.isEmpty())
    }

    @Test
    fun resizingAPhotoMovesItsCornersAndCameraIntrinsicsWithThePicture() {
        val width = photo.intrinsics.imageWidthPx
        val height = photo.intrinsics.imageHeightPx
        val half = photo.resizedTo(width / 2, height / 2)
        assertCornersEqual(scaledPoints(photo.detectedQuadCornersPx, 0.5, 0.5), half.detectedQuadCornersPx)
        assertEquals(photo.intrinsics.focalLengthPx / 2, half.intrinsics.focalLengthPx, 1e-9)
        assertEquals(photo.intrinsics.principalPointPx.x / 2, half.intrinsics.principalPointPx.x, 1e-9)
        assertEquals(photo.trueCameraPoseMeters, half.trueCameraPoseMeters)
    }

    @Test
    fun theFindTableOfAPhotoDoesNotTouchTheCornersOfTheLiveView() {
        val state = liveStateWithBox()
        val box = state.corners
        state.findTable()
        assertEquals(box, state.corners, "On the live view the table is found from a frame, not from a photo")
    }

    // -- Frames from the live view ----------------------------------------------------------------------------------

    /** The frame [sample] drawn [factor] times as large, so a grabber can hand out a large frame of a known table. */
    private fun enlarged(sample: ArgbImageFrame, factor: Int): ArgbImageFrame {
        val width = sample.width * factor
        val height = sample.height * factor
        val pixels = IntArray(width * height) { i -> sample.pixelAt((i % width) / factor, (i / width) / factor) }
        return ArgbImageFrame(width, height, pixels)
    }

    private class FakeFrameGrabber(private val frames: List<ArgbImageFrame?>) : FrameGrabber {
        var grabs = 0
            private set

        override suspend fun grab(): ArgbImageFrame? = frames[minOf(grabs++, frames.lastIndex)]
    }

    @Test
    fun aLargeFrameIsBroughtDownBeforeTheDetectorAndTheTableIsFoundInIt() = runTest {
        val sample = SampleCapturedPhotos.renderPresetAsRawArgbFrame()
        val grabber = FakeFrameGrabber(listOf(enlarged(sample, 3)))

        val analysis = assertNotNull(analyzeLiveFrame(grabber, table, BallSetProfile.standardPool()))
        assertEquals(1, grabber.grabs, "One frame is taken per call")
        assertEquals(960, analysis.frame.width)
        assertEquals(540, analysis.frame.height)
        val found = assertNotNull(analysis.photo)
        assertEquals(4, found.detectedQuadCornersPx.size)
        assertTrue(found.detectedQuadCornersPx.all { it.x in 0.0..960.0 && it.y in 0.0..540.0 })
        assertEquals(960, found.intrinsics.imageWidthPx)
    }

    @Test
    fun aTableFoundInAFrameLandsOnTheSameSpotOfTheViewItWasGrabbedFrom() = runTest {
        val sample = SampleCapturedPhotos.renderPresetAsRawArgbFrame()
        val grabber = FakeFrameGrabber(listOf(sample))
        val analysis = assertNotNull(analyzeLiveFrame(grabber, table, BallSetProfile.standardPool()))
        val found = assertNotNull(analysis.photo)

        // The view is half the frame's size: every corner moves by half.
        val state = DrillGuideState()
        state.requestLiveCamera(true)
        state.liveViewSized(sample.width / 2, sample.height / 2, table)
        state.liveTableFound(found.resizedTo(sample.width / 2, sample.height / 2))
        assertCornersEqual(scaledPoints(found.detectedQuadCornersPx, 0.5, 0.5), state.corners)
        assertEquals(4, state.corners.size)
    }

    @Test
    fun noFrameIsAnalysedWhileThePreviewHasNoPictureYet() = runTest {
        val grabber = FakeFrameGrabber(listOf(null))
        assertNull(analyzeLiveFrame(grabber, table, BallSetProfile.standardPool()))
        assertEquals(1, grabber.grabs)
    }

    @Test
    fun aSmallFrameIsLeftAsItIsAndALargeOneKeepsItsAspectRatioAndColours() {
        val small = ArgbImageFrame(4, 2, IntArray(8) { 0xFF102030.toInt() })
        assertTrue(small.downscaledToMaxSide(960) === small)

        val width = 1920
        val height = 1080
        val red = 0xFFC83214.toInt()
        val large = ArgbImageFrame(width, height, IntArray(width * height) { red })
        val scaled = large.downscaledToMaxSide(960)
        assertEquals(960, scaled.width)
        assertEquals(540, scaled.height)
        assertTrue(scaled.argbPixels.all { it == red }, "A flat colour stays the same colour")

        val portrait = ArgbImageFrame(1080, 2400, IntArray(1080 * 2400) { red }).downscaledToMaxSide(960)
        assertEquals(960, portrait.height)
        assertEquals(432, portrait.width)
    }

    @Test
    fun downscalingKeepsTheColoursAtTheEdgesOfAFrame() {
        val width = 2000
        val height = 1000
        val black = 0xFF000000.toInt()
        val white = 0xFFFFFFFF.toInt()
        val frame = ArgbImageFrame(
            width,
            height,
            IntArray(width * height) { i -> if (i % width < width / 2) black else white },
        )
        val scaled = frame.downscaledToMaxSide(500)
        assertEquals(500, scaled.width)
        assertEquals(250, scaled.height)
        assertEquals(black, scaled.pixelAt(0, 0))
        assertEquals(white, scaled.pixelAt(499, 249))
    }
}
