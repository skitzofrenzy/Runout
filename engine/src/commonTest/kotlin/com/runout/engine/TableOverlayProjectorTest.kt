package com.runout.engine

import com.runout.engine.math.Vec2
import com.runout.engine.model.Ball
import com.runout.engine.model.PocketId
import com.runout.engine.model.TableLayout
import com.runout.engine.model.TableSpec
import com.runout.engine.physics.GhostBallAiming
import com.runout.engine.physics.PocketGeometry
import com.runout.engine.vision.AimSpec
import com.runout.engine.vision.CameraIntrinsicsSpec
import com.runout.engine.vision.OverlayPrimitive
import com.runout.engine.vision.OverlayRequest
import com.runout.engine.vision.OverlayRole
import com.runout.engine.vision.PerspectiveHomography
import com.runout.engine.vision.TableOverlayProjector
import com.runout.engine.vision.Vec3
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sqrt
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Independent pinhole camera for synthetic perspective tests (x right, y down, z forward). */
private class OverlayTestCamera(
    val position: Vec3,
    target: Vec3,
    val intrinsics: CameraIntrinsicsSpec,
) {
    private val forward: Vec3 = unit(sub(target, position))
    private val right: Vec3 = unit(cross(forward, Vec3(0.0, 0.0, 1.0)))
    private val down: Vec3 = cross(forward, right)

    fun project(p: Vec3): Vec2 {
        val d = sub(p, position)
        val xc = dot(d, right)
        val yc = dot(d, down)
        val zc = dot(d, forward)
        return Vec2(
            intrinsics.principalPointPx.x + intrinsics.focalLengthPx * xc / zc,
            intrinsics.principalPointPx.y + intrinsics.focalLengthPx * yc / zc,
        )
    }

    fun tableCornersPx(table: TableSpec): List<Vec2> = listOf(
        project(Vec3(0.0, 0.0, 0.0)),
        project(Vec3(table.lengthMeters, 0.0, 0.0)),
        project(Vec3(table.lengthMeters, table.widthMeters, 0.0)),
        project(Vec3(0.0, table.widthMeters, 0.0)),
    )

    private companion object {
        fun sub(a: Vec3, b: Vec3) = Vec3(a.x - b.x, a.y - b.y, a.z - b.z)
        fun dot(a: Vec3, b: Vec3) = a.x * b.x + a.y * b.y + a.z * b.z
        fun cross(a: Vec3, b: Vec3) = Vec3(
            a.y * b.z - a.z * b.y,
            a.z * b.x - a.x * b.z,
            a.x * b.y - a.y * b.x,
        )
        fun unit(a: Vec3): Vec3 {
            val n = sqrt(dot(a, a))
            return Vec3(a.x / n, a.y / n, a.z / n)
        }
    }
}

class TableOverlayProjectorTest {

    private val poolTable = TableSpec.nineFootPool()
    private val poolR = poolTable.ballRadiusMeters

    private fun scaledTopDownHomography(
        table: TableSpec,
        scalePxPerMeter: Double,
        offsetX: Double = 0.0,
        offsetY: Double = 0.0,
    ): PerspectiveHomography = PerspectiveHomography.fromTableQuad(
        imageCornersPx = listOf(
            Vec2(offsetX, offsetY),
            Vec2(offsetX + scalePxPerMeter * table.lengthMeters, offsetY),
            Vec2(offsetX + scalePxPerMeter * table.lengthMeters, offsetY + scalePxPerMeter * table.widthMeters),
            Vec2(offsetX, offsetY + scalePxPerMeter * table.widthMeters),
        ),
        table = table,
    )

    @Test
    fun identityLikeHomographyProjectsBallsDiamondsLinesAndRulerAnalytically() {
        val k = 500.0
        val homography = scaledTopDownHomography(poolTable, scalePxPerMeter = k)
        val imageWidth = 1400
        val imageHeight = 800

        val cueBall = Ball(number = 0, position = Vec2(0.40, 0.50), radiusMeters = poolR)
        val objectBall = Ball(number = 3, position = Vec2(1.50, 0.50), radiusMeters = poolR)
        val pocket = poolTable.pocketById(PocketId.FOOT_RIGHT)
        val layout = TableLayout(poolTable, listOf(cueBall, objectBall))
        val aim = AimSpec(cueBall = cueBall, targetBall = objectBall, pocket = pocket)
        val cueTarget = Vec2(1.20, 0.85)
        val cueTargetRadius = 0.15

        val primitives = TableOverlayProjector.project(
            homography = homography,
            request = OverlayRequest(
                layout = layout,
                aim = aim,
                cueTarget = cueTarget,
                cueTargetRadiusMeters = cueTargetRadius,
                rulerStepMeters = 0.10,
                rulerLabelEveryMeters = 0.50,
            ),
            imageWidth = imageWidth,
            imageHeight = imageHeight,
        )

        // Ball spots: exact circles of radius k * R at k * (x, y).
        val cueSpot = primitives.filterIsInstance<OverlayPrimitive.Ellipse>()
            .single { it.role == OverlayRole.CUE_BALL_SPOT }
        assertEquals("0", cueSpot.label)
        assertEquals(k * cueBall.position.x, cueSpot.center.x, 1e-9)
        assertEquals(k * cueBall.position.y, cueSpot.center.y, 1e-9)
        assertEquals(k * poolR, cueSpot.radiusX, 1e-9)
        assertEquals(k * poolR, cueSpot.radiusY, 1e-9)

        val objectSpot = primitives.filterIsInstance<OverlayPrimitive.Ellipse>()
            .single { it.role == OverlayRole.BALL_SPOT }
        assertEquals("3", objectSpot.label)
        assertEquals(k * objectBall.position.x, objectSpot.center.x, 1e-9)
        assertEquals(k * objectBall.position.y, objectSpot.center.y, 1e-9)
        assertEquals(k * poolR, objectSpot.radiusX, 1e-9)
        assertEquals(k * poolR, objectSpot.radiusY, 1e-9)

        // Ghost ball matches GhostBallAiming contact position.
        val expectedAim = GhostBallAiming.computeAimGeometry(cueBall, objectBall, pocket, layout.balls, table = poolTable)
        val ghostSpot = primitives.filterIsInstance<OverlayPrimitive.Ellipse>()
            .single { it.role == OverlayRole.GHOST_BALL }
        assertNull(ghostSpot.label)
        assertEquals(k * expectedAim.ghostBallCenter.x, ghostSpot.center.x, 1e-9)
        assertEquals(k * expectedAim.ghostBallCenter.y, ghostSpot.center.y, 1e-9)
        assertEquals(k * poolR, ghostSpot.radiusX, 1e-9)
        assertEquals(k * poolR, ghostSpot.radiusY, 1e-9)

        // Cue target zone: circle of radius k * 0.15 on cloth.
        val targetZone = primitives.filterIsInstance<OverlayPrimitive.Ellipse>()
            .single { it.role == OverlayRole.CUE_TARGET_ZONE }
        assertNull(targetZone.label)
        assertEquals(k * cueTarget.x, targetZone.center.x, 1e-9)
        assertEquals(k * cueTarget.y, targetZone.center.y, 1e-9)
        assertEquals(k * cueTargetRadius, targetZone.radiusX, 1e-9)
        assertEquals(k * cueTargetRadius, targetZone.radiusY, 1e-9)

        // Aim line and object path endpoints.
        val aimLine = primitives.filterIsInstance<OverlayPrimitive.Polyline>()
            .single { it.role == OverlayRole.AIM_LINE }
        assertTrue(aimLine.points.first().distanceTo(cueBall.position * k) < 1e-9)
        assertTrue(aimLine.points.last().distanceTo(expectedAim.ghostBallCenter * k) < 1e-9)

        val expectedPocketAim = PocketGeometry.aimPoint(objectBall.position, pocket, objectBall.radiusMeters)
        val objectPath = primitives.filterIsInstance<OverlayPrimitive.Polyline>()
            .single { it.role == OverlayRole.OBJECT_PATH }
        assertTrue(objectPath.points.first().distanceTo(objectBall.position * k) < 1e-9)
        assertTrue(objectPath.points.last().distanceTo(expectedPocketAim * k) < 1e-9)

        // Diamond lines: 7 across-width at x = m * L / 8 (m=1..7) and 3 along-length at y = n * W / 4 (n=1..3).
        val diamonds = primitives.filterIsInstance<OverlayPrimitive.Polyline>()
            .filter { it.role == OverlayRole.DIAMOND_LINE }
        assertEquals(10, diamonds.size)
        val verticalXs = diamonds
            .filter { abs(it.points.first().x - it.points.last().x) < 1e-9 }
            .map { it.points.first().x }
            .sorted()
        assertEquals(7, verticalXs.size)
        for (m in 1..7) {
            assertEquals(k * m * poolTable.lengthMeters / 8.0, verticalXs[m - 1], 1e-9)
        }
        val horizontalYs = diamonds
            .filter { abs(it.points.first().y - it.points.last().y) < 1e-9 }
            .map { it.points.first().y }
            .sorted()
        assertEquals(3, horizontalYs.size)
        for (n in 1..3) {
            assertEquals(k * n * poolTable.widthMeters / 4.0, horizontalYs[n - 1], 1e-9)
        }

        // Table outline is present and spans the nose rectangle.
        val outline = primitives.filterIsInstance<OverlayPrimitive.Polyline>()
            .single { it.role == OverlayRole.TABLE_OUTLINE }
        assertTrue(outline.points.first().distanceTo(Vec2(0.0, 0.0)) < 1e-9)
        assertTrue(outline.points.last().distanceTo(Vec2(0.0, 0.0)) < 1e-9)

        // Ruler ticks: spaced every 0.10 * k = 50 px along aim line and object path.
        val rulerTicks = primitives.filterIsInstance<OverlayPrimitive.Tick>()
            .filter { it.role == OverlayRole.RULER }
        val aimTickCount = (expectedAim.cueToGhostDistanceMeters / 0.10).toInt()
        val objTickCount = (expectedAim.objectToPocketDistanceMeters / 0.10).toInt()
        assertEquals(aimTickCount + objTickCount, rulerTicks.size)

        val aimTicks = rulerTicks.take(aimTickCount)
        val aimDirImg = (expectedAim.ghostBallCenter - cueBall.position).normalized()
        for (i in aimTicks.indices) {
            val expectedPos = (cueBall.position + aimDirImg * ((i + 1) * 0.10)) * k
            assertTrue(aimTicks[i].at.distanceTo(expectedPos) < 1e-9)
            assertEquals(1.0, aimTicks[i].direction.length(), 1e-9)
            assertEquals(0.0, aimTicks[i].direction.dot(aimDirImg), 1e-9)
            if (i > 0) {
                assertEquals(0.10 * k, aimTicks[i].at.distanceTo(aimTicks[i - 1].at), 1e-9)
            }
        }
        assertEquals("50 cm", aimTicks[4].label)
        assertEquals("1 m", aimTicks[9].label)
        assertNull(aimTicks[0].label)
        assertTrue(aimTicks[4].lengthPx > aimTicks[0].lengthPx)

        val objTicks = rulerTicks.drop(aimTickCount)
        val objDirImg = (expectedPocketAim - objectBall.position).normalized()
        for (i in objTicks.indices) {
            val expectedPos = (objectBall.position + objDirImg * ((i + 1) * 0.10)) * k
            assertTrue(objTicks[i].at.distanceTo(expectedPos) < 1e-9)
            assertEquals(1.0, objTicks[i].direction.length(), 1e-9)
            assertEquals(0.0, objTicks[i].direction.dot(objDirImg), 1e-9)
            if (i > 0) {
                assertEquals(0.10 * k, objTicks[i].at.distanceTo(objTicks[i - 1].at), 1e-9)
            }
        }
        assertEquals("50 cm", objTicks[4].label)
        assertEquals("1 m", objTicks[9].label)
    }

    @Test
    fun perspectiveHomographyRoundTripsClothPointsAndMatchesBallCenterInverse() {
        val intrinsics = CameraIntrinsicsSpec(
            focalLengthPx = 1000.0,
            principalPointPx = Vec2(960.0, 540.0),
            imageWidthPx = 1920,
            imageHeightPx = 1080,
        )
        val camera = OverlayTestCamera(
            position = Vec3(-0.50, poolTable.widthMeters * 0.5, 1.65),
            target = Vec3(poolTable.lengthMeters * 0.5, poolTable.widthMeters * 0.5, 0.0),
            intrinsics = intrinsics,
        )
        val homography = PerspectiveHomography.fromTableQuad(camera.tableCornersPx(poolTable), poolTable)

        // Projecting a cloth point then mapping back with imageToTable returns it within 1e-9 m.
        val probePoints = listOf(
            Vec2(0.0, 0.0),
            Vec2(poolTable.lengthMeters, poolTable.widthMeters),
            Vec2(0.60, 0.25),
            Vec2(1.27, 0.635),
            Vec2(2.30, 1.05),
        )
        for (tablePt in probePoints) {
            val imgPt = homography.tableClothToImage(tablePt)
            val roundTripped = TableOverlayProjector.imageToTable(homography, imgPt)
            assertTrue(
                roundTripped.distanceTo(tablePt) < 1e-9,
                "Expected round-trip error < 1e-9 m, got ${roundTripped.distanceTo(tablePt)} m for $tablePt",
            )
        }

        val cueBall = Ball(number = 0, position = Vec2(0.60, 0.45), radiusMeters = poolR)
        val objectBall = Ball(number = 8, position = Vec2(1.85, 0.80), radiusMeters = poolR)
        val pocket = poolTable.pocketById(PocketId.FOOT_RIGHT)
        val layout = TableLayout(poolTable, listOf(cueBall, objectBall))
        val aim = AimSpec(cueBall, objectBall, pocket)
        val request = OverlayRequest(layout = layout, aim = aim, cueTarget = Vec2(1.30, 0.50))

        // Both via intrinsics recovery and via explicit camera pose, ball-spot centres match ballCenterMetersToImage within 1e-6 px.
        val viaIntrinsics = TableOverlayProjector.project(
            homography = homography,
            request = request,
            imageWidth = intrinsics.imageWidthPx,
            imageHeight = intrinsics.imageHeightPx,
            intrinsics = intrinsics,
        )
        val viaExplicitCamera = TableOverlayProjector.project(
            homography = homography,
            request = request,
            imageWidth = intrinsics.imageWidthPx,
            imageHeight = intrinsics.imageHeightPx,
            cameraPositionMeters = camera.position,
        )
        val expectedAim = GhostBallAiming.computeAimGeometry(cueBall, objectBall, pocket, layout.balls, table = poolTable)

        for (primitives in listOf(viaIntrinsics, viaExplicitCamera)) {
            val ellipses = primitives.filterIsInstance<OverlayPrimitive.Ellipse>()
            val cueSpot = ellipses.single { it.role == OverlayRole.CUE_BALL_SPOT }
            val ballSpot = ellipses.single { it.role == OverlayRole.BALL_SPOT }
            val ghostSpot = ellipses.single { it.role == OverlayRole.GHOST_BALL }

            val expectedCuePx = homography.ballCenterMetersToImage(cueBall.position, poolR, camera.position)
            val expectedObjPx = homography.ballCenterMetersToImage(objectBall.position, poolR, camera.position)
            val expectedGhostPx = homography.ballCenterMetersToImage(expectedAim.ghostBallCenter, poolR, camera.position)

            assertTrue(cueSpot.center.distanceTo(expectedCuePx) < 1e-6)
            assertTrue(ballSpot.center.distanceTo(expectedObjPx) < 1e-6)
            assertTrue(ghostSpot.center.distanceTo(expectedGhostPx) < 1e-6)

            // Also agrees with independent 3D pinhole projection of (x, y, R).
            assertTrue(cueSpot.center.distanceTo(camera.project(Vec3(cueBall.position.x, cueBall.position.y, poolR))) < 1e-3)
            assertTrue(ballSpot.center.distanceTo(camera.project(Vec3(objectBall.position.x, objectBall.position.y, poolR))) < 1e-3)

            // Perspective foreshortening produces a valid ellipse (semi-major >= semi-minor > 0).
            assertTrue(ballSpot.radiusX >= ballSpot.radiusY && ballSpot.radiusY > 0.0)
            assertTrue(ballSpot.radiusX > ballSpot.radiusY * 1.1)
        }

        // Default 4-argument call (without intrinsics or explicit pose) also produces a clean, complete overlay.
        val viaDefault = TableOverlayProjector.project(
            homography = homography,
            request = request,
            imageWidth = intrinsics.imageWidthPx,
            imageHeight = intrinsics.imageHeightPx,
        )
        assertTrue(viaDefault.any { it.role == OverlayRole.CUE_BALL_SPOT })
        assertTrue(viaDefault.any { it.role == OverlayRole.BALL_SPOT })
        assertTrue(viaDefault.any { it.role == OverlayRole.GHOST_BALL })
        assertTrue(viaDefault.any { it.role == OverlayRole.AIM_LINE })
        assertTrue(viaDefault.any { it.role == OverlayRole.OBJECT_PATH })
        assertTrue(viaDefault.any { it.role == OverlayRole.RULER })
    }

    @Test
    fun farBallsProjectSmallerThanNearBallsMonotonically() {
        val intrinsics = CameraIntrinsicsSpec(
            focalLengthPx = 1000.0,
            principalPointPx = Vec2(960.0, 540.0),
            imageWidthPx = 1920,
            imageHeightPx = 1080,
        )
        val camera = OverlayTestCamera(
            position = Vec3(-0.50, poolTable.widthMeters * 0.5, 1.65),
            target = Vec3(poolTable.lengthMeters * 0.5, poolTable.widthMeters * 0.5, 0.0),
            intrinsics = intrinsics,
        )
        val homography = PerspectiveHomography.fromTableQuad(camera.tableCornersPx(poolTable), poolTable)

        val xs = listOf(0.40, 0.90, 1.40, 1.90, 2.30)
        val balls = xs.mapIndexed { idx, x ->
            Ball(number = idx + 1, position = Vec2(x, poolTable.widthMeters * 0.5), radiusMeters = poolR)
        }
        val layout = TableLayout(poolTable, balls)
        val request = OverlayRequest(layout = layout, include = setOf(OverlayRole.BALL_SPOT))

        for (primitives in listOf(
            TableOverlayProjector.project(homography, request, 1920, 1080, intrinsics = intrinsics),
            TableOverlayProjector.project(homography, request, 1920, 1080),
        )) {
            val spotsByNumber = primitives
                .filterIsInstance<OverlayPrimitive.Ellipse>()
                .associateBy { requireNotNull(it.label).toInt() }
            assertEquals(xs.size, spotsByNumber.size)

            for (i in 1 until xs.size) {
                val nearer = requireNotNull(spotsByNumber[i])
                val farther = requireNotNull(spotsByNumber[i + 1])
                assertTrue(
                    farther.radiusX < nearer.radiusX,
                    "Expected far ball #${i + 1} radiusX (${farther.radiusX}) < near ball #$i (${nearer.radiusX})",
                )
                assertTrue(
                    farther.radiusY < nearer.radiusY,
                    "Expected far ball #${i + 1} radiusY (${farther.radiusY}) < near ball #$i (${nearer.radiusY})",
                )
                val areaNear = PI * nearer.radiusX * nearer.radiusY
                val areaFar = PI * farther.radiusX * farther.radiusY
                assertTrue(areaFar < areaNear)
            }
        }
    }

    @Test
    fun snookerTableProducesNoDiamondLines() {
        val snookerTable = TableSpec.fullSizeSnooker()
        val snookerR = snookerTable.ballRadiusMeters
        val k = 300.0
        val homography = scaledTopDownHomography(snookerTable, scalePxPerMeter = k, offsetX = 50.0, offsetY = 50.0)
        val layout = TableLayout(
            table = snookerTable,
            balls = listOf(
                Ball(number = 0, position = Vec2(0.75, 0.89), radiusMeters = snookerR),
                Ball(number = 1, position = Vec2(2.60, 0.89), radiusMeters = snookerR),
            ),
        )

        val primitives = TableOverlayProjector.project(
            homography = homography,
            request = OverlayRequest(layout = layout),
            imageWidth = 1300,
            imageHeight = 700,
        )

        assertTrue(primitives.none { it.role == OverlayRole.DIAMOND_LINE })
        assertTrue(primitives.any { it.role == OverlayRole.TABLE_OUTLINE })
        val redBall = primitives.filterIsInstance<OverlayPrimitive.Ellipse>()
            .single { it.role == OverlayRole.BALL_SPOT }
        assertEquals(k * snookerR, redBall.radiusX, 1e-9)
        assertEquals(k * snookerR, redBall.radiusY, 1e-9)
    }

    @Test
    fun clippingDropsOffscreenPrimitivesAndClipsPolylinesToImageBounds() {
        val k = 500.0
        // Table spans x in [0, 1270] px, y in [0, 635] px; image is cropped to [0, 600] x [0, 400].
        val homography = scaledTopDownHomography(poolTable, scalePxPerMeter = k)
        val imageWidth = 600
        val imageHeight = 400

        val inBoundsCue = Ball(number = 0, position = Vec2(0.40, 0.40), radiusMeters = poolR) // (200, 200)
        val outOfBoundsBall = Ball(number = 7, position = Vec2(2.00, 1.00), radiusMeters = poolR) // (1000, 500)
        val layout = TableLayout(poolTable, listOf(inBoundsCue, outOfBoundsBall))
        val aim = AimSpec(inBoundsCue, outOfBoundsBall, poolTable.pocketById(PocketId.FOOT_RIGHT))

        val primitives = TableOverlayProjector.project(
            homography = homography,
            request = OverlayRequest(
                layout = layout,
                aim = aim,
                cueTarget = Vec2(2.20, 1.10), // (1100, 550) - completely outside
                cueTargetRadiusMeters = 0.15,
            ),
            imageWidth = imageWidth,
            imageHeight = imageHeight,
        )

        // Off-screen ball, ghost ball and cue target zone are dropped; in-bounds cue ball remains.
        val ellipses = primitives.filterIsInstance<OverlayPrimitive.Ellipse>()
        assertEquals(1, ellipses.size)
        assertEquals(OverlayRole.CUE_BALL_SPOT, ellipses.single().role)

        // Every polyline vertex lies inside [0, imageWidth] x [0, imageHeight].
        val polylines = primitives.filterIsInstance<OverlayPrimitive.Polyline>()
        assertTrue(polylines.isNotEmpty())
        for (poly in polylines) {
            assertTrue(poly.points.size >= 2)
            for (pt in poly.points) {
                assertTrue(pt.x in 0.0..imageWidth.toDouble(), "x out of bounds: ${pt.x}")
                assertTrue(pt.y in 0.0..imageHeight.toDouble(), "y out of bounds: ${pt.y}")
            }
        }

        // Aim line starts at (200, 200) and is clipped cleanly at the image border.
        val clippedAim = polylines.single { it.role == OverlayRole.AIM_LINE }
        assertTrue(clippedAim.points.first().distanceTo(Vec2(200.0, 200.0)) < 1e-9)
        val endPt = clippedAim.points.last()
        assertTrue(
            abs(endPt.x - imageWidth) < 1e-6 || abs(endPt.y - imageHeight) < 1e-6,
            "Clipped aim line endpoint should lie on image boundary, got $endPt",
        )

        // Object path (from (1000, 500) to foot-right pocket) is completely outside and dropped.
        assertTrue(polylines.none { it.role == OverlayRole.OBJECT_PATH })

        // Every retained ruler tick intersects the image bounds.
        val ticks = primitives.filterIsInstance<OverlayPrimitive.Tick>()
        assertTrue(ticks.isNotEmpty())
        for (tick in ticks) {
            val half = tick.direction * (tick.lengthPx * 0.5)
            val a = tick.at - half
            val b = tick.at + half
            val minX = minOf(a.x, b.x)
            val maxX = maxOf(a.x, b.x)
            val minY = minOf(a.y, b.y)
            val maxY = maxOf(a.y, b.y)
            assertTrue(maxX >= 0.0 && minX <= imageWidth && maxY >= 0.0 && minY <= imageHeight)
        }
    }

    @Test
    fun roleFilteringNullAimAimSpecHelperAndValidationBehaveCorrectly() {
        val k = 400.0
        val homography = scaledTopDownHomography(poolTable, scalePxPerMeter = k)
        val cueBall = Ball(number = 0, position = Vec2(0.30, 0.635), radiusMeters = poolR)
        val nineBall = Ball(number = 9, position = Vec2(2.40, 0.635), radiusMeters = poolR)
        val layout = TableLayout(poolTable, listOf(cueBall, nineBall))

        // AimSpec.fromLayout lookup.
        val resolved = AimSpec.fromLayout(layout, targetBallNumber = 9, pocketId = PocketId.FOOT_RIGHT)
        assertNotNull(resolved)
        assertEquals(0, resolved.cueBall.number)
        assertEquals(9, resolved.targetBall.number)
        assertEquals(PocketId.FOOT_RIGHT, resolved.pocket.id)
        assertNull(AimSpec.fromLayout(layout, targetBallNumber = 5, pocketId = PocketId.FOOT_RIGHT))

        // Layout-only (aim = null) omits aim-dependent roles.
        val layoutOnly = TableOverlayProjector.project(
            homography = homography,
            request = OverlayRequest(layout = layout, aim = null),
            imageWidth = 1200,
            imageHeight = 600,
        )
        assertTrue(layoutOnly.none {
            it.role in setOf(OverlayRole.GHOST_BALL, OverlayRole.AIM_LINE, OverlayRole.OBJECT_PATH, OverlayRole.RULER)
        })
        assertEquals(2, layoutOnly.count { it.role == OverlayRole.BALL_SPOT || it.role == OverlayRole.CUE_BALL_SPOT })

        // Role subset filtering.
        val ballsOnly = TableOverlayProjector.project(
            homography = homography,
            request = OverlayRequest(
                layout = layout,
                aim = resolved,
                include = setOf(OverlayRole.BALL_SPOT, OverlayRole.CUE_BALL_SPOT),
            ),
            imageWidth = 1200,
            imageHeight = 600,
        )
        assertEquals(2, ballsOnly.size)
        assertTrue(ballsOnly.all { it.role == OverlayRole.BALL_SPOT || it.role == OverlayRole.CUE_BALL_SPOT })

        // Long shot (> 2 m aim line + > 0.5 m object path) emits centimetre and metre ruler labels.
        val rulerOnly = TableOverlayProjector.project(
            homography = homography,
            request = OverlayRequest(
                layout = layout,
                aim = resolved,
                include = setOf(OverlayRole.RULER),
            ),
            imageWidth = 1200,
            imageHeight = 600,
        ).filterIsInstance<OverlayPrimitive.Tick>()
        val labels = rulerOnly.mapNotNull { it.label }
        assertEquals(listOf("50 cm", "1 m", "1.5 m", "2 m", "50 cm"), labels)

        // Sub-metre and quarter-metre labels format cleanly without trailing zeros.
        val fineRulerLabels = TableOverlayProjector.project(
            homography = homography,
            request = OverlayRequest(
                layout = layout,
                aim = resolved,
                rulerStepMeters = 0.25,
                rulerLabelEveryMeters = 0.25,
                include = setOf(OverlayRole.RULER),
            ),
            imageWidth = 1200,
            imageHeight = 600,
        ).filterIsInstance<OverlayPrimitive.Tick>().mapNotNull { it.label }
        assertEquals(
            listOf("25 cm", "50 cm", "75 cm", "1 m", "1.25 m", "1.5 m", "1.75 m", "2 m", "25 cm", "50 cm"),
            fineRulerLabels,
        )

        // Non-positive dimensions are rejected.
        assertFailsWith<IllegalArgumentException> {
            TableOverlayProjector.project(homography, OverlayRequest(layout), imageWidth = 0, imageHeight = 600)
        }
        assertFailsWith<IllegalArgumentException> {
            TableOverlayProjector.project(homography, OverlayRequest(layout), imageWidth = 600, imageHeight = -10)
        }
    }
}
