package com.runout.engine

import com.runout.engine.math.Vec2
import com.runout.engine.model.Ball
import com.runout.engine.model.TableLayout
import com.runout.engine.model.TableSpec
import com.runout.engine.vision.ArgbImageFrame
import com.runout.engine.vision.BallIdentificationAndAssignment
import com.runout.engine.vision.CameraIntrinsicsSpec
import com.runout.engine.vision.CameraPoseEstimate
import com.runout.engine.vision.CameraPoseSolver
import com.runout.engine.vision.CameraPoseSource
import com.runout.engine.vision.CushionEdge
import com.runout.engine.vision.PerspectiveHomography
import com.runout.engine.vision.PinholeCamera
import com.runout.engine.vision.RawFrameDetectionSummary
import com.runout.engine.vision.RawImageTableDetector
import com.runout.engine.vision.RawImageTableDetector.SyntheticCushionStyle
import com.runout.engine.vision.TableEdgeAssignment
import com.runout.engine.vision.TableEdgeObservation
import com.runout.engine.vision.TableErrorBudget
import com.runout.engine.vision.TableQuadDetection
import com.runout.engine.vision.TableRail
import com.runout.engine.vision.Vec3
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.round
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tan
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Camera pose per photo: the pinhole fit to the table edges, the cushion edge each detected side is,
 * the ball-height correction with the fitted camera, and what one pixel means on the table.
 *
 * Renders use [SyntheticCushionStyle.RAISED] from real pinhole cameras, so the cushions have height
 * and the detector meets the same edges it meets in photos.
 */
class CameraPoseEstimationTest {
    private val table = TableSpec.nineFootPool()
    private val r = table.ballRadiusMeters
    private val l = table.lengthMeters
    private val w = table.widthMeters
    private val noseHeight = CushionEdge.noseHeightMeters(table)

    private class SyntheticView(val name: String, val camera: PinholeCamera, val width: Int, val height: Int, val endOn: Boolean)

    /**
     * A camera looking at the table centre from [elevationDeg] above the bed: on the long axis beyond
     * the foot rail ([endOn]) or beyond the right long rail, as close as lets the table and its
     * cushions fill the frame.
     */
    private fun view(elevationDeg: Double, endOn: Boolean, fovDeg: Double = 50.0, width: Int = 960, height: Int = 540): SyntheticView {
        val f = 0.5 * width / tan(0.5 * fovDeg * PI / 180.0)
        val principal = Vec2(0.5 * width, 0.5 * height)
        val centre = Vec3(0.5 * l, 0.5 * w, 0.0)
        val e = elevationDeg * PI / 180.0
        var distance = 1.0
        while (true) {
            val position = if (endOn) {
                Vec3(centre.x + distance * cos(e), centre.y, distance * sin(e))
            } else {
                Vec3(centre.x, centre.y + distance * cos(e), distance * sin(e))
            }
            val hint = if (endOn) Vec3(0.0, -1.0, 0.0) else Vec3(1.0, 0.0, 0.0)
            val camera = PinholeCamera.lookingAt(position, centre, hint, f, principal)
            val margin = 0.12
            val fits = listOf(Vec2(-margin, -margin), Vec2(l + margin, -margin), Vec2(l + margin, w + margin), Vec2(-margin, w + margin))
                .all { c ->
                    val p = camera.project(Vec3(c.x, c.y, 0.0))
                    p != null && p.x in 0.04 * width..0.96 * width && p.y in 0.04 * height..0.96 * height
                }
            if (fits) return SyntheticView((if (endOn) "end-on " else "side ") + "${elevationDeg.toInt()} deg", camera, width, height, endOn)
            distance += 0.05
        }
    }

    private fun ball(number: Int, x: Double, y: Double) = Ball(number, Vec2(x, y), r)

    /** One ball frozen to each rail (4 head, 5 foot, 2 left, 3 right) and two in open table. */
    private fun railLayout() = TableLayout(
        table,
        listOf(
            ball(0, 0.80, 0.50),
            ball(2, 1.30, r + 0.0005),
            ball(3, 1.00, w - r - 0.0005),
            ball(4, r + 0.0005, 0.40),
            ball(5, l - r - 0.0005, 0.85),
            ball(9, 1.50, 0.70),
        ),
    )

    private fun SyntheticView.render(layout: TableLayout, contrast: Double = 1.0): ArgbImageFrame {
        val radiusPx = (camera.focalLengthPx * r / camera.depthMeters(Vec3(0.5 * l, 0.5 * w, r))).toInt().coerceAtLeast(4)
        return RawImageTableDetector.renderSyntheticTablePhotoArgb(
            layout = layout,
            quadCornersPx = assertNotNull(camera.bedQuadCornersPx(table)),
            cameraPoseMeters = camera.positionMeters,
            width = width,
            height = height,
            ballRadiusPx = radiusPx,
            cushions = SyntheticCushionStyle.RAISED,
            cushionWidthMeters = RawImageTableDetector.CUSHION_TOP_WIDTH_METERS,
            cushionContrast = contrast,
        )
    }

    /**
     * Error of the nearest detection to each ball, by ball number. End-on results are in the
     * detector's mirrored table coordinates, so the truth is mirrored for them.
     */
    private fun errorsByBall(layout: TableLayout, found: List<Vec2>, mirrored: Boolean): Map<Int, Double> =
        layout.balls.associate { b ->
            val truth = if (mirrored) Vec2(b.position.x, w - b.position.y) else b.position
            b.number to (found.minOfOrNull { it.distanceTo(truth) } ?: Double.POSITIVE_INFINITY)
        }

    /** Positions through the nose quad and the nominal pose, as before the camera was fitted. */
    private fun nominalPositions(summary: RawFrameDetectionSummary): List<Vec2> {
        val (oriented, pose) = RawImageTableDetector.orientQuadForHomography(summary.detectedQuadCornersPx, table, summary.endOnView)
        val h = PerspectiveHomography.fromTableQuad(oriented, table)
        return summary.detectedCandidates.map { h.imageToBallCenterMeters(it.imageCenterPx, r, pose) }
    }

    /** Metres as millimetres with one decimal. */
    private fun mm(v: Double): String = if (v.isFinite()) (round(v * 10000.0) / 10.0).toString() else "none"

    /** Image segment of the 3D line of [edge] along [rail], seen by [camera]. */
    private fun edgeSegment(camera: PinholeCamera, rail: TableRail, edge: CushionEdge): Pair<Vec2, Vec2> {
        val o = edge.outwardOffsetMeters
        val z = edge.heightMeters(table)
        val (a, b) = when (rail) {
            TableRail.HEAD -> Vec3(-o, 0.0, z) to Vec3(-o, w, z)
            TableRail.FOOT -> Vec3(l + o, 0.0, z) to Vec3(l + o, w, z)
            TableRail.LEFT -> Vec3(0.0, -o, z) to Vec3(l, -o, z)
            TableRail.RIGHT -> Vec3(0.0, w + o, z) to Vec3(l, w + o, z)
        }
        return assertNotNull(camera.project(a)) to assertNotNull(camera.project(b))
    }

    private fun observations(camera: PinholeCamera, edges: TableEdgeAssignment, noisePx: Double = 0.0): List<TableEdgeObservation> =
        TableRail.entries.mapIndexed { k, rail ->
            val (a, b) = edgeSegment(camera, rail, edges[rail])
            val n = (b - a).normalized().let { Vec2(-it.y, it.x) }
            // Deterministic noise of alternating sign on the two ends.
            val s = if (k % 2 == 0) noisePx else -noisePx
            TableEdgeObservation(rail, edges[rail], a + n * s, b - n * s)
        }

    private fun CameraPoseEstimate.focalLengthPx(): Double = intrinsics.focalLengthPx

    private fun Vec3.distanceTo(o: Vec3): Double {
        val dx = x - o.x
        val dy = y - o.y
        val dz = z - o.z
        return sqrt(dx * dx + dy * dy + dz * dz)
    }

    // -----------------------------------------------------------------------------------------
    // The fit on exact and noisy edges
    // -----------------------------------------------------------------------------------------

    @Test
    fun exactEdgesRecoverTheCameraWithAndWithoutTheFocalLength() {
        for (v in listOf(view(25.0, endOn = true), view(45.0, endOn = false), view(70.0, endOn = true, fovDeg = 65.0))) {
            val obs = observations(v.camera, TableEdgeAssignment.ALL_BED_FOOT)
            val known = CameraIntrinsicsSpec(v.camera.focalLengthPx, v.camera.principalPointPx, v.width, v.height)
            val withF = assertNotNull(CameraPoseSolver.solve(obs, table, v.width, v.height, known), v.name)
            assertEquals(CameraPoseSource.KNOWN_INTRINSICS, withF.source)
            assertTrue(withF.cameraPositionMeters.distanceTo(v.camera.positionMeters) < 0.001, "${v.name}: ${withF.cameraPositionMeters}")

            val searched = assertNotNull(CameraPoseSolver.solve(obs, table, v.width, v.height), v.name)
            assertEquals(CameraPoseSource.SELF_CALIBRATED_FOV, searched.source)
            assertTrue(abs(searched.focalLengthPx() / v.camera.focalLengthPx - 1.0) < 0.005, "${v.name}: f ${searched.focalLengthPx()}")
            assertTrue(searched.cameraPositionMeters.distanceTo(v.camera.positionMeters) < 0.01, "${v.name}: ${searched.cameraPositionMeters}")
            assertTrue(searched.reprojectionRmsPx < 0.01)
        }
    }

    @Test
    fun aNoseTipTakenForTheBedMovesTheFarRailByTheNoseHeightOverTheTangentOfTheElevation() {
        val v = view(20.0, endOn = true)
        val truth = TableEdgeAssignment(head = CushionEdge.NOSE_TIP, foot = CushionEdge.NOSE_TIP)
        val obs = observations(v.camera, truth)
        val planar = assertNotNull(CameraPoseSolver.solve(obs.map { it.copy(edge = CushionEdge.BED_FOOT) }, table, v.width, v.height))
        val fitted = assertNotNull(CameraPoseSolver.solve(obs, table, v.width, v.height))

        val headMid = Vec2(0.0, 0.5 * w)
        val trueHead = assertNotNull(v.camera.project(Vec3(headMid.x, headMid.y, 0.0)))
        fun headShiftMeters(camera: PinholeCamera): Double =
            assertNotNull(camera.bedHomography(table)).imageToTableCloth(trueHead).x - headMid.x
        val expected = noseHeight / tan(v.camera.elevationDegreesAt(headMid) * PI / 180.0)
        val planarShift = headShiftMeters(assertNotNull(planar.camera))
        // The planar fit puts the true bed edge inside the table by about h / tan(elevation).
        assertTrue(planarShift > 0.6 * expected && planarShift < 1.4 * expected, "planar shift $planarShift, h / tan $expected")
        assertTrue(abs(headShiftMeters(assertNotNull(fitted.camera))) < 0.001)
    }

    @Test
    fun halfAPixelOfEdgeNoiseStaysWithinTheErrorBudgetAtTheFarRail() {
        for (v in listOf(view(20.0, endOn = true), view(30.0, endOn = true), view(45.0, endOn = false))) {
            val edges = TableEdgeAssignment(head = CushionEdge.NOSE_TIP, foot = CushionEdge.NOSE_TIP)
            val fit = assertNotNull(CameraPoseSolver.solve(observations(v.camera, edges, noisePx = 0.5), table, v.width, v.height))
            val budget = assertNotNull(TableErrorBudget.of(v.camera, table))
            val bed = assertNotNull(assertNotNull(fit.camera).bedHomography(table))
            val farMid = when (budget.farRail) {
                TableRail.HEAD -> Vec2(0.0, 0.5 * w)
                TableRail.FOOT -> Vec2(l, 0.5 * w)
                TableRail.LEFT -> Vec2(0.5 * l, 0.0)
                TableRail.RIGHT -> Vec2(0.5 * l, w)
            }
            val seen = bed.imageToTableCloth(assertNotNull(v.camera.project(Vec3(farMid.x, farMid.y, 0.0))))
            val errorMm = 1000.0 * seen.distanceTo(farMid)
            assertTrue(errorMm < 2.0 * budget.farRailMmPerPx, "${v.name}: far rail error $errorMm mm, budget ${budget.farRailMmPerPx} mm/px")
        }
    }

    @Test
    fun theErrorBudgetOfAnOverheadCameraIsItsHeightOverTheFocalLength() {
        val f = 800.0
        val height = 3.0
        val camera = PinholeCamera.lookingAt(Vec3(0.5 * l, 0.5 * w, height), Vec3(0.5 * l, 0.5 * w, 0.0), Vec3(1.0, 0.0, 0.0), f, Vec2(960.0, 540.0))
        val budget = assertNotNull(TableErrorBudget.of(camera, table))
        val expectedMmPerPx = 1000.0 * height / f
        assertEquals(expectedMmPerPx, budget.centerMmPerPx, 1e-3)
        for (rail in TableRail.entries) {
            assertTrue(abs(budget[rail].alongRailMmPerPx - budget[rail].acrossRailMmPerPx) < 0.35 * expectedMmPerPx)
            assertTrue(budget[rail].elevationDegrees > 60.0)
        }
    }

    // -----------------------------------------------------------------------------------------
    // Rendered photos
    // -----------------------------------------------------------------------------------------

    @Test
    fun ballsFrozenToEachRailMapWithinSixMillimetresFromTwentyToSeventyDegrees() {
        val layout = railLayout()
        val views = listOf(20.0, 25.0, 30.0, 35.0, 45.0).map { view(it, endOn = true) } +
            listOf(30.0, 45.0, 60.0, 70.0).map { view(it, endOn = false) }
        println("view | far rail mm/px | nominal pose head/foot/left/right/open mm | fitted head/foot/left/right/open mm | fitted fov deg")
        for (v in views) {
            val frame = v.render(layout)
            val summary = RawImageTableDetector.analyzeArgbFrame(frame, table = table)
            assertEquals(v.endOn, summary.endOnView, v.name)
            val pose = RawImageTableDetector.estimateTablePose(frame, summary, table)
            assertTrue(pose.trusted, v.name)
            // Blobs that are not balls on the table (pocket openings on the band) are rejected by position.
            val placed = BallIdentificationAndAssignment.rectifyAndIdentifyBalls(
                summary.detectedCandidates, pose.bedHomography, table, cameraPositionMeters = pose.cameraPositionMeters,
            )
            assertEquals(layout.balls.size, placed.layout.balls.size, v.name)
            val before = errorsByBall(layout, nominalPositions(summary), summary.endOnView)
            val after = errorsByBall(layout, summary.detectedCandidates.map { pose.ballCenterMeters(it.imageCenterPx, r) }, summary.endOnView)
            val budget = assertNotNull(TableErrorBudget.of(v.camera, table))
            fun row(e: Map<Int, Double>) = listOf(4, 5, 2, 3, 0).joinToString("/") { mm(e.getValue(it)) }
            println("${v.name} | ${mm(budget.farRailMmPerPx / 1000.0)} | ${row(before)} | ${row(after)} | ${mm(pose.pose.horizontalFovDegrees / 1000.0)}")
            for ((number, error) in after) {
                assertTrue(error < 0.006, "${v.name}: ball $number is ${mm(error)} mm off (nominal pose ${mm(before.getValue(number))} mm)")
            }
            val farBall = if (v.endOn) 4 else 2
            assertTrue(after.getValue(farBall) < before.getValue(farBall), v.name)
        }
    }

    @Test
    fun theFarCushionEdgeIsTheNoseTipAtLowAnglesAndTheFootOfTheFaceHigher() {
        for ((v, expected) in listOf(view(25.0, endOn = true) to CushionEdge.NOSE_TIP, view(45.0, endOn = true) to CushionEdge.BED_FOOT)) {
            val frame = v.render(TableLayout(table, emptyList()))
            val summary = RawImageTableDetector.analyzeArgbFrame(frame, table = table)
            val pose = RawImageTableDetector.estimateTablePose(frame, summary, table)
            assertEquals(expected, pose.edges.head, v.name)
            // The camera stands behind the foot rail and sees only the top of that cushion.
            assertEquals(CushionEdge.NOSE_TIP, pose.edges.foot, v.name)
            assertTrue(pose.mirrored)
        }
    }

    @Test
    fun theCushionBacksAndSidePocketsAreFoundWhereTheCameraSeesThem() {
        for (v in listOf(view(30.0, endOn = true), view(45.0, endOn = false))) {
            val frame = v.render(TableLayout(table, emptyList()))
            val summary = RawImageTableDetector.analyzeArgbFrame(frame, table = table)
            val quads = summary.toQuadDetection()
            val backs = RawImageTableDetector.measureCushionBacksPx(frame, summary.clothSurface, quads, table)
            // Image sides in [top, right, bottom, left] order, as real rails.
            val rails = if (v.endOn) {
                listOf(TableRail.HEAD, TableRail.LEFT, TableRail.FOOT, TableRail.RIGHT)
            } else {
                listOf(TableRail.LEFT, TableRail.FOOT, TableRail.RIGHT, TableRail.HEAD)
            }
            for (i in 0 until 4) {
                val back = assertNotNull(backs[i], "${v.name} side $i")
                val (a, b) = edgeSegment(v.camera, rails[i], CushionEdge.CUSHION_BACK)
                val n = (b - a).normalized().let { Vec2(-it.y, it.x) }
                val offset = abs(n.dot((back[0] + back[1]) * 0.5 - a))
                assertTrue(offset < 1.5, "${v.name} side $i: back $offset px from the true line")
            }
            val pockets = RawImageTableDetector.findSidePocketsPx(frame, summary.clothSurface, quads, backs, table)
            for (i in 0 until 4) {
                if (rails[i] == TableRail.HEAD || rails[i] == TableRail.FOOT) {
                    assertNull(pockets[i])
                    continue
                }
                val seen = assertNotNull(pockets[i], "${v.name} side $i")
                val y = if (rails[i] == TableRail.LEFT) 0.0 else w
                val outward = if (rails[i] == TableRail.LEFT) -1.0 else 1.0
                val a = assertNotNull(v.camera.project(Vec3(0.5 * l, y, noseHeight)))
                val b = assertNotNull(v.camera.project(Vec3(0.5 * l, y + outward * RawImageTableDetector.CUSHION_TOP_WIDTH_METERS, noseHeight)))
                val n = (b - a).normalized().let { Vec2(-it.y, it.x) }
                for (p in seen) assertTrue(abs(n.dot(p - a)) < 1.5, "${v.name} side $i: pocket ${abs(n.dot(p - a))} px off")
            }
        }
    }

    @Test
    fun aReportedFocalLengthIsUsedAsItIs() {
        val v = view(30.0, endOn = false)
        val frame = v.render(railLayout())
        val summary = RawImageTableDetector.analyzeArgbFrame(frame, table = table)
        val intrinsics = CameraIntrinsicsSpec(v.camera.focalLengthPx, v.camera.principalPointPx, v.width, v.height)
        val pose = RawImageTableDetector.estimateTablePose(frame, summary, table, intrinsics)
        assertEquals(CameraPoseSource.KNOWN_INTRINSICS, pose.pose.source)
        assertEquals(v.camera.focalLengthPx, pose.pose.intrinsics.focalLengthPx, 1e-9)
        assertTrue(pose.cameraPositionMeters.distanceTo(v.camera.positionMeters) < 0.05, "${pose.cameraPositionMeters}")
    }

    @Test
    fun aFitThatRestsOnTheCushionWidthFallbackIsNotTrusted() {
        val v = view(30.0, endOn = true)
        // Cushions the colour of the bed: no nose line can be measured.
        val frame = v.render(railLayout(), contrast = 0.0)
        val summary = RawImageTableDetector.analyzeArgbFrame(frame, table = table)
        assertTrue(summary.quadEdges.any { it.usedFallback })
        assertFalse(RawImageTableDetector.estimateTablePose(frame, summary, table).trusted)
    }

    @Test
    fun aQuadNoCameraCanSeeFallsBackToThePlanarHomographyAndTheNominalPose() {
        // A landscape quad turned upside down is the table's mirror image: only a camera below the
        // bed could see it.
        val quad = listOf(Vec2(50.0, 300.0), Vec2(590.0, 300.0), Vec2(550.0, 70.0), Vec2(90.0, 70.0))
        val quads = TableQuadDetection(noseQuadCornersPx = quad, outerQuadCornersPx = quad, edges = emptyList(), endOnView = false)
        val pose = RawImageTableDetector.estimateTablePose(quads, 640, 360, table)
        assertEquals(CameraPoseSource.DEGENERATE_FALLBACK, pose.pose.source)
        assertFalse(pose.trusted)
        assertEquals(RawImageTableDetector.orientQuadForHomography(quad, table, false).second, pose.cameraPositionMeters)
    }
}
