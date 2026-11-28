package com.runout.engine.vision

import com.runout.engine.math.Vec2
import com.runout.engine.model.TableSpec
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sign
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tan

/**
 * Immutable 3D vector in SI metres.
 *
 * In table coordinates `x` and `y` follow the table convention (origin at the head-left cushion nose)
 * and `z` is the height above the cloth.
 */
data class Vec3(
    val x: Double,
    val y: Double,
    val z: Double,
)

/**
 * Pinhole camera intrinsics in pixels (square pixels, no skew or distortion).
 */
data class CameraIntrinsicsSpec(
    val focalLengthPx: Double,
    val principalPointPx: Vec2,
    val imageWidthPx: Int = 1920,
    val imageHeightPx: Int = 1080,
)

/** A rail of the table, named by the table side it runs along (`docs/README.md` conventions). */
enum class TableRail {
    /** The head rail, `x = 0`. */
    HEAD,

    /** The foot rail, `x = lengthMeters`. */
    FOOT,

    /** The left long rail, `y = 0`. */
    LEFT,

    /** The right long rail, `y = widthMeters`. */
    RIGHT,
}

/**
 * The physical edge of a cushion that a straight line found in a photo lies on.
 *
 * Every edge is a straight line parallel to its rail, [outwardOffsetMeters] beyond the nose line
 * (away from the playing surface) and [heightMeters] above the bed. Which edge a detected line is
 * matters most on the rail far from the camera: a line at height `h` seen at elevation `phi` lands
 * `h / tan(phi)` further away on the bed plane than its true position (about 100 mm for the nose tip
 * at 20 degrees).
 */
enum class CushionEdge {
    /** Where the cushion face meets the bed: on the nose line, on the bed. */
    BED_FOOT,

    /** The nose tip: on the nose line, at the nose height (see [noseHeightMeters]). */
    NOSE_TIP,

    /**
     * The back of the cushion top, where the cloth meets the rail: one cushion-top width
     * ([RawImageTableDetector.CUSHION_TOP_WIDTH_METERS]) beyond the nose line, taken to be level with
     * the nose. This is where the outline of the cloth region runs when the cushions are covered in
     * the bed cloth.
     */
    CUSHION_BACK,
    ;

    /** Height of this edge above the bed on [table], in metres. */
    fun heightMeters(table: TableSpec): Double = if (this == BED_FOOT) 0.0 else noseHeightMeters(table)

    /** Distance of this edge beyond the nose line, in metres. */
    val outwardOffsetMeters: Double
        get() = if (this == CUSHION_BACK) RawImageTableDetector.CUSHION_TOP_WIDTH_METERS else 0.0

    companion object {
        /** Nose height above the bed: the ball diameter times the cloth's nose-height ratio (about 36 mm on pool). */
        fun noseHeightMeters(table: TableSpec): Double =
            2.0 * table.ballRadiusMeters * table.cloth.cushionNoseHeightRatio
    }
}

/** Which [CushionEdge] the detected line of each rail lies on. */
data class TableEdgeAssignment(
    val head: CushionEdge = CushionEdge.BED_FOOT,
    val foot: CushionEdge = CushionEdge.BED_FOOT,
    val left: CushionEdge = CushionEdge.BED_FOOT,
    val right: CushionEdge = CushionEdge.BED_FOOT,
) {
    operator fun get(rail: TableRail): CushionEdge = when (rail) {
        TableRail.HEAD -> head
        TableRail.FOOT -> foot
        TableRail.LEFT -> left
        TableRail.RIGHT -> right
    }

    /** A copy with [rail] assigned to [edge]. */
    fun with(rail: TableRail, edge: CushionEdge): TableEdgeAssignment = when (rail) {
        TableRail.HEAD -> copy(head = edge)
        TableRail.FOOT -> copy(foot = edge)
        TableRail.LEFT -> copy(left = edge)
        TableRail.RIGHT -> copy(right = edge)
    }

    companion object {
        /** Every line on the bed: the planar assumption of a plain homography. */
        val ALL_BED_FOOT: TableEdgeAssignment = TableEdgeAssignment()

        /** Every line on the nose tip: what a player lines up with on the confirm screen. */
        val ALL_NOSE_TIP: TableEdgeAssignment = TableEdgeAssignment(
            CushionEdge.NOSE_TIP,
            CushionEdge.NOSE_TIP,
            CushionEdge.NOSE_TIP,
            CushionEdge.NOSE_TIP,
        )
    }
}

/**
 * A straight table edge seen in a photo: two image points on it, the rail it belongs to and the
 * cushion edge it is taken to be. [weight] scales its say in the pose fit (1 for a measured nose line).
 */
data class TableEdgeObservation(
    val rail: TableRail,
    val edge: CushionEdge,
    val imageStartPx: Vec2,
    val imageEndPx: Vec2,
    val weight: Double = 1.0,
)

/**
 * Image points that lie on the image of the 3D line through [startMeters] and [endMeters] (table
 * coordinates, height in `z`), such as the middle of a side pocket's mouth seen at a few places
 * across the cushion top. [weight] scales each point's say in the pose fit, as for
 * [TableEdgeObservation].
 */
data class TableLinePointsObservation(
    val startMeters: Vec3,
    val endMeters: Vec3,
    val imagePointsPx: List<Vec2>,
    val weight: Double = 1.0,
)

/**
 * A pinhole camera (square pixels, no skew or lens distortion) placed in table coordinates.
 *
 * The table frame `(x, y, height)` is left-handed (x towards the foot, y to the right of a player at
 * the head, height up), so the camera works in the right-handed frame `(x, y, -height)`:
 * camera coordinates are `rotation * (x - cx, y - cy, -(height - cz))` with the camera axes pointing
 * right, down and forward in the image. [rotationRowMajor] is that world-to-camera matrix.
 */
class PinholeCamera(
    val focalLengthPx: Double,
    val principalPointPx: Vec2,
    rotationRowMajor: DoubleArray,
    val positionMeters: Vec3,
) {
    private val r = rotationRowMajor.copyOf()

    init {
        require(r.size == 9) { "The rotation must have exactly 9 elements." }
    }

    /** World-to-camera rotation, row-major, in the frame `(x, y, -height)`. */
    val rotationRowMajor: DoubleArray get() = r.copyOf()

    /** Distance of [point] in front of the camera along its optical axis, in metres (negative behind it). */
    fun depthMeters(point: Vec3): Double {
        val dx = point.x - positionMeters.x
        val dy = point.y - positionMeters.y
        val dz = positionMeters.z - point.z
        return r[6] * dx + r[7] * dy + r[8] * dz
    }

    /** Image position of the table point [point] (height in `z`), or null when it is behind the camera. */
    fun project(point: Vec3): Vec2? {
        val dx = point.x - positionMeters.x
        val dy = point.y - positionMeters.y
        val dz = positionMeters.z - point.z
        val zc = r[6] * dx + r[7] * dy + r[8] * dz
        if (zc <= 1e-9) return null
        val xc = r[0] * dx + r[1] * dy + r[2] * dz
        val yc = r[3] * dx + r[4] * dy + r[5] * dz
        return Vec2(principalPointPx.x + focalLengthPx * xc / zc, principalPointPx.y + focalLengthPx * yc / zc)
    }

    /**
     * Where the viewing ray through [imagePointPx] crosses the horizontal plane [heightMeters] above
     * the bed, in table metres; null when the ray never reaches that plane in front of the camera.
     */
    fun pointAtHeight(imagePointPx: Vec2, heightMeters: Double): Vec2? {
        val ux = (imagePointPx.x - principalPointPx.x) / focalLengthPx
        val uy = (imagePointPx.y - principalPointPx.y) / focalLengthPx
        // World direction of the ray: rotation transposed times (ux, uy, 1), in (x, y, -height).
        val wx = r[0] * ux + r[3] * uy + r[6]
        val wy = r[1] * ux + r[4] * uy + r[7]
        val wDown = r[2] * ux + r[5] * uy + r[8]
        if (wDown <= 1e-12) return null
        val s = (positionMeters.z - heightMeters) / wDown
        if (s <= 0.0) return null
        return Vec2(positionMeters.x + s * wx, positionMeters.y + s * wy)
    }

    /** Elevation of the camera seen from the bed point [tablePoint], in degrees. */
    fun elevationDegreesAt(tablePoint: Vec2): Double {
        val horizontal = hypot(positionMeters.x - tablePoint.x, positionMeters.y - tablePoint.y)
        return atan2(positionMeters.z, horizontal) * 180.0 / PI
    }

    /**
     * Image corners of the playing surface on the bed, `[headLeft, footLeft, footRight, headRight]`,
     * or null when one is behind the camera.
     */
    fun bedQuadCornersPx(table: TableSpec): List<Vec2>? = tableCorners(table).map { project(it) ?: return null }

    /** Image corners of the nose-tip rectangle, in the order of [bedQuadCornersPx]. */
    fun noseTipQuadCornersPx(table: TableSpec): List<Vec2>? {
        val h = CushionEdge.noseHeightMeters(table)
        return tableCorners(table).map { project(Vec3(it.x, it.y, h)) ?: return null }
    }

    /** Cloth-plane homography of this camera: the bed rectangle mapped through [bedQuadCornersPx]. */
    fun bedHomography(table: TableSpec): PerspectiveHomography? {
        val corners = bedQuadCornersPx(table) ?: return null
        return try {
            PerspectiveHomography.fromTableQuad(corners, table)
        } catch (e: IllegalArgumentException) {
            null
        }
    }

    private fun tableCorners(table: TableSpec): List<Vec3> = listOf(
        Vec3(0.0, 0.0, 0.0),
        Vec3(table.lengthMeters, 0.0, 0.0),
        Vec3(table.lengthMeters, table.widthMeters, 0.0),
        Vec3(0.0, table.widthMeters, 0.0),
    )

    companion object {
        /**
         * A camera at [positionMeters] looking at [lookAtMeters], with the image's right-hand side
         * towards [rightHint] (any vector not along the viewing direction).
         */
        fun lookingAt(
            positionMeters: Vec3,
            lookAtMeters: Vec3,
            rightHint: Vec3,
            focalLengthPx: Double,
            principalPointPx: Vec2,
        ): PinholeCamera {
            // Work in (x, y, -height).
            val fwd = normalize(doubleArrayOf(
                lookAtMeters.x - positionMeters.x,
                lookAtMeters.y - positionMeters.y,
                positionMeters.z - lookAtMeters.z,
            ))
            val hint = doubleArrayOf(rightHint.x, rightHint.y, -rightHint.z)
            val along = hint[0] * fwd[0] + hint[1] * fwd[1] + hint[2] * fwd[2]
            val right = normalize(doubleArrayOf(hint[0] - along * fwd[0], hint[1] - along * fwd[1], hint[2] - along * fwd[2]))
            val down = cross3(fwd, right)
            val rotation = doubleArrayOf(
                right[0], right[1], right[2],
                down[0], down[1], down[2],
                fwd[0], fwd[1], fwd[2],
            )
            return PinholeCamera(focalLengthPx, principalPointPx, rotation, positionMeters)
        }

        private fun normalize(v: DoubleArray): DoubleArray {
            val n = sqrt(v[0] * v[0] + v[1] * v[1] + v[2] * v[2])
            require(n > 1e-12) { "Camera axis vector must be non-zero." }
            return doubleArrayOf(v[0] / n, v[1] / n, v[2] / n)
        }

        internal fun cross3(u: DoubleArray, v: DoubleArray): DoubleArray = doubleArrayOf(
            u[1] * v[2] - u[2] * v[1],
            u[2] * v[0] - u[0] * v[2],
            u[0] * v[1] - u[1] * v[0],
        )
    }
}

/** How a [CameraPoseEstimate] was obtained. */
enum class CameraPoseSource {
    /** The focal length was given (reported by the platform camera); the six pose values were fitted. */
    KNOWN_INTRINSICS,

    /**
     * The focal length was searched over the horizontal field-of-view range
     * [CameraPoseSolver.MIN_HORIZONTAL_FOV_DEGREES] to [CameraPoseSolver.MAX_HORIZONTAL_FOV_DEGREES]
     * and the one whose pose fits the table edges best was kept. The table's known length and width
     * are what make one focal length fit better than another.
     */
    SELF_CALIBRATED_FOV,

    /** No pose could be fitted; a nominal standing position behind the near rail was used. */
    DEGENERATE_FALLBACK,
}

/**
 * The camera of one table photo.
 *
 * [reprojectionRmsPx] is the weighted root-mean-square distance in pixels between the detected
 * table edges and the edges the fitted camera predicts. [focalLengthRangePx] is the range of focal
 * lengths whose best fit is within [CameraPoseSolver.FOCAL_RANGE_RMS_TOLERANCE_PX] of the best: a
 * wide range means the photo hardly constrains the field of view (only the given focal length when
 * it was known). [camera] is null only for [CameraPoseSource.DEGENERATE_FALLBACK].
 */
data class CameraPoseEstimate(
    val camera: PinholeCamera?,
    val cameraPositionMeters: Vec3,
    val intrinsics: CameraIntrinsicsSpec,
    val horizontalFovDegrees: Double,
    val reprojectionRmsPx: Double,
    val focalLengthRangePx: ClosedFloatingPointRange<Double>,
    val source: CameraPoseSource,
)

/**
 * The cloth-plane homography and camera of one photo, with the cushion edge each detected side line
 * was taken to be.
 *
 * [bedHomography] maps the bed (`z = 0`) and [cameraPositionMeters] corrects ball centres for their
 * height, so both are what ball positions should be computed with. Both, and the rail names of
 * [edges], are in the table coordinates the photo's quad was oriented to. When [mirrored] is true
 * those are the mirror image of the real table across its long axis (`y` becomes `width - y`), and
 * [pose] (fitted in the real frame) differs from them by that mirror.
 *
 * [trusted] is true when every side that took part in the fit was placed by an edge measured in
 * the photo (a nose line, or for the far short side the two side pockets instead), and the fit
 * agrees with them within [MAX_TRUSTED_RMS_PX]. A side placed only where the cloth colour ends
 * (the cushion-width fallback) can be far off: beyond the far rail of a broadcast view the
 * surroundings are often cloth-coloured.
 */
data class RectifiedTablePose(
    val bedHomography: PerspectiveHomography,
    val cameraPositionMeters: Vec3,
    val pose: CameraPoseEstimate,
    val edges: TableEdgeAssignment,
    val mirrored: Boolean = false,
    val trusted: Boolean = false,
) {
    companion object {
        /** Largest reprojection RMS, in pixels, of a fit that can be [trusted]. */
        const val MAX_TRUSTED_RMS_PX: Double = 1.5
    }

    /** Table position of a ball whose visual centre is at [imagePointPx] (see [PerspectiveHomography.imageToBallCenterMeters]). */
    fun ballCenterMeters(imagePointPx: Vec2, ballRadiusMeters: Double): Vec2 =
        bedHomography.imageToBallCenterMeters(imagePointPx, ballRadiusMeters, cameraPositionMeters)

    /** Bed corners in the image, `[headLeft, footLeft, footRight, headRight]`. */
    fun bedQuadCornersPx(table: TableSpec): List<Vec2> = listOf(
        Vec2(0.0, 0.0),
        Vec2(table.lengthMeters, 0.0),
        Vec2(table.lengthMeters, table.widthMeters),
        Vec2(0.0, table.widthMeters),
    ).map { bedHomography.tableClothToImage(it) }
}

/**
 * Resolution of one photo at the middle of one rail.
 *
 * [alongRailMmPerPx] is how far a point on the bed moves along the rail for one pixel along the
 * rail's image; [acrossRailMmPerPx] how far it moves across the rail for one pixel across it (the
 * direction that decides whether a ball is frozen). [elevationDegrees] is the camera's elevation
 * seen from there, and [edgeHeightShiftPerMm] (`1 / tan(elevation)`) how many millimetres a line
 * moves on the bed plane for each millimetre its assumed height is wrong by.
 */
data class RailScaleBudget(
    val alongRailMmPerPx: Double,
    val acrossRailMmPerPx: Double,
    val elevationDegrees: Double,
    val edgeHeightShiftPerMm: Double,
)

/**
 * What one pixel means on the table for one photo: a [RailScaleBudget] per rail, the coarsest
 * direction at the table centre, and the rail with the coarsest across-rail resolution (the far
 * rail of an end-on view).
 */
data class TableErrorBudget(
    val headRail: RailScaleBudget,
    val footRail: RailScaleBudget,
    val leftRail: RailScaleBudget,
    val rightRail: RailScaleBudget,
    val centerMmPerPx: Double,
    val farRail: TableRail,
    val farRailMmPerPx: Double,
    val farRailElevationDegrees: Double,
) {
    operator fun get(rail: TableRail): RailScaleBudget = when (rail) {
        TableRail.HEAD -> headRail
        TableRail.FOOT -> footRail
        TableRail.LEFT -> leftRail
        TableRail.RIGHT -> rightRail
    }

    companion object {
        /** The budget of [camera] on [table]; null when part of the table is behind the camera. */
        fun of(camera: PinholeCamera, table: TableSpec): TableErrorBudget? {
            val l = table.lengthMeters
            val w = table.widthMeters

            // Pixels per metre along the two table axes at a bed point.
            fun jacobian(p: Vec2): Pair<Vec2, Vec2>? {
                val d = 0.001
                val p0 = camera.project(Vec3(p.x, p.y, 0.0)) ?: return null
                val px = camera.project(Vec3(p.x + d, p.y, 0.0)) ?: return null
                val py = camera.project(Vec3(p.x, p.y + d, 0.0)) ?: return null
                return (px - p0) / d to (py - p0) / d
            }

            fun rail(mid: Vec2, alongX: Boolean): RailScaleBudget? {
                val (jx, jy) = jacobian(mid) ?: return null
                val along = if (alongX) jx else jy
                val across = if (alongX) jy else jx
                val alongPxPerM = along.length()
                val area = abs(along.cross(across))
                if (alongPxPerM < 1e-9 || area < 1e-9) return null
                val elevation = camera.elevationDegreesAt(mid)
                return RailScaleBudget(
                    alongRailMmPerPx = 1000.0 / alongPxPerM,
                    acrossRailMmPerPx = 1000.0 * alongPxPerM / area,
                    elevationDegrees = elevation,
                    edgeHeightShiftPerMm = 1.0 / tan(elevation * PI / 180.0),
                )
            }

            val head = rail(Vec2(0.0, 0.5 * w), alongX = false) ?: return null
            val foot = rail(Vec2(l, 0.5 * w), alongX = false) ?: return null
            val left = rail(Vec2(0.5 * l, 0.0), alongX = true) ?: return null
            val right = rail(Vec2(0.5 * l, w), alongX = true) ?: return null
            val (cx, cy) = jacobian(Vec2(0.5 * l, 0.5 * w)) ?: return null
            // Smallest singular value of the 2x2 Jacobian: the coarsest direction at the centre.
            val a = cx.lengthSquared()
            val b = cx.dot(cy)
            val c = cy.lengthSquared()
            val minEigen = 0.5 * (a + c) - sqrt(max(0.0, 0.25 * (a - c) * (a - c) + b * b))
            if (minEigen <= 1e-12) return null
            val byRail = mapOf(TableRail.HEAD to head, TableRail.FOOT to foot, TableRail.LEFT to left, TableRail.RIGHT to right)
            val far = byRail.maxByOrNull { it.value.acrossRailMmPerPx } ?: return null
            return TableErrorBudget(
                headRail = head,
                footRail = foot,
                leftRail = left,
                rightRail = right,
                centerMmPerPx = 1000.0 / sqrt(minEigen),
                farRail = far.key,
                farRailMmPerPx = far.value.acrossRailMmPerPx,
                farRailElevationDegrees = far.value.elevationDegrees,
            )
        }
    }
}


/**
 * Planar projective mapping between image pixels and table-cloth coordinates in metres.
 *
 * Both matrices are row-major 3x3 homogeneous transforms:
 * - [matrix] maps image `(u, v, 1)` to table `(X, Y, 1)`.
 * - [inverseMatrix] maps table `(X, Y, 1)` to image `(u, v, 1)`.
 */
class PerspectiveHomography(
    val matrix: DoubleArray,
    val inverseMatrix: DoubleArray,
) {
    init {
        require(matrix.size == 9 && inverseMatrix.size == 9) {
            "Homography matrices must have exactly 9 elements."
        }
    }

    /** Projects an image point onto the cloth plane (`z = 0`) in table metres. */
    fun imageToTableCloth(imagePoint: Vec2): Vec2 = applyProjective(matrix, imagePoint)

    /** Projects a cloth-plane table point (`z = 0`) into image pixels. */
    fun tableClothToImage(tablePoint: Vec2): Vec2 = applyProjective(inverseMatrix, tablePoint)

    /**
     * Converts the image position of a ball's visual centre (which lies at height [ballRadiusMeters]
     * above the cloth) to the ball-centre position in table metres.
     *
     * The cloth-plane projection of an elevated point is displaced away from the camera; this
     * intersects the camera ray with the plane `z = ballRadiusMeters` to undo that displacement.
     */
    fun imageToBallCenterMeters(
        imagePoint: Vec2,
        ballRadiusMeters: Double,
        cameraPositionMeters: Vec3,
    ): Vec2 {
        require(ballRadiusMeters >= 0.0) { "ballRadiusMeters must be non-negative." }
        require(cameraPositionMeters.z > ballRadiusMeters) {
            "Camera must be above the ball centre plane."
        }
        val clothPoint = imageToTableCloth(imagePoint)
        val factor = ballRadiusMeters / cameraPositionMeters.z
        return Vec2(
            clothPoint.x - factor * (clothPoint.x - cameraPositionMeters.x),
            clothPoint.y - factor * (clothPoint.y - cameraPositionMeters.y),
        )
    }

    /**
     * Inverse of [imageToBallCenterMeters]: the image position of the 3D ball centre
     * `(x, y, ballRadiusMeters)`.
     */
    fun ballCenterMetersToImage(
        ballCenterMeters: Vec2,
        ballRadiusMeters: Double,
        cameraPositionMeters: Vec3,
    ): Vec2 {
        require(cameraPositionMeters.z > ballRadiusMeters) {
            "Camera must be above the ball centre plane."
        }
        val scale = cameraPositionMeters.z / (cameraPositionMeters.z - ballRadiusMeters)
        val clothPoint = Vec2(
            cameraPositionMeters.x + scale * (ballCenterMeters.x - cameraPositionMeters.x),
            cameraPositionMeters.y + scale * (ballCenterMeters.y - cameraPositionMeters.y),
        )
        return tableClothToImage(clothPoint)
    }

    /**
     * Estimates the camera position in table coordinates (metres) by decomposing the table-to-image
     * homography as `K * [r1 r2 t]` for the given [intrinsics].
     *
     * Falls back to a typical standing position at the head end if the decomposition is degenerate.
     */
    fun estimateCameraPositionMeters(table: TableSpec, intrinsics: CameraIntrinsicsSpec): Vec3 {
        val fallback = Vec3(-0.50, table.widthMeters * 0.5, 1.65)
        val fx = intrinsics.focalLengthPx
        if (abs(fx) < 1e-9) return fallback
        val cx = intrinsics.principalPointPx.x
        val cy = intrinsics.principalPointPx.y

        fun column(j: Int): DoubleArray {
            val hu = inverseMatrix[j]
            val hv = inverseMatrix[3 + j]
            val hw = inverseMatrix[6 + j]
            return doubleArrayOf((hu - cx * hw) / fx, (hv - cy * hw) / fx, hw)
        }

        val b1 = column(0)
        val b2 = column(1)
        val b3 = column(2)
        val norm1 = norm(b1)
        val norm2 = norm(b2)
        if (norm1 < 1e-12 || norm2 < 1e-12) return fallback

        var scale = 1.0 / sqrt(norm1 * norm2)
        // The table origin must lie in front of the camera.
        if (b3[2] < 0.0) scale = -scale

        val r1 = doubleArrayOf(scale * b1[0], scale * b1[1], scale * b1[2])
        val r2 = doubleArrayOf(scale * b2[0], scale * b2[1], scale * b2[2])
        val r3 = cross(r1, r2)
        val t = doubleArrayOf(scale * b3[0], scale * b3[1], scale * b3[2])

        // C = -R^T t, with R = [r1 r2 r3] (columns).
        val cxm = -dot(r1, t)
        val cym = -dot(r2, t)
        val czm = abs(-dot(r3, t))
        if (!cxm.isFinite() || !cym.isFinite() || !czm.isFinite() || czm <= 0.3) return fallback
        return Vec3(cxm, cym, czm)
    }

    companion object {
        /**
         * Solves the 8-DOF homography mapping four [sourcePoints] to four [targetPoints] (direct linear
         * transform with `h22 = 1`) using Gaussian elimination with partial pivoting.
         *
         * @throws IllegalArgumentException if the point configuration is degenerate (e.g. collinear points).
         */
        fun fromPointCorrespondences(
            sourcePoints: List<Vec2>,
            targetPoints: List<Vec2>,
        ): PerspectiveHomography {
            require(sourcePoints.size == 4 && targetPoints.size == 4) {
                "Exactly four source and four target points are required."
            }
            val a = Array(8) { DoubleArray(8) }
            val b = DoubleArray(8)
            for (i in 0 until 4) {
                val x = sourcePoints[i].x
                val y = sourcePoints[i].y
                val px = targetPoints[i].x
                val py = targetPoints[i].y
                val r0 = 2 * i
                val r1 = r0 + 1
                a[r0][0] = x
                a[r0][1] = y
                a[r0][2] = 1.0
                a[r0][6] = -px * x
                a[r0][7] = -px * y
                b[r0] = px
                a[r1][3] = x
                a[r1][4] = y
                a[r1][5] = 1.0
                a[r1][6] = -py * x
                a[r1][7] = -py * y
                b[r1] = py
            }
            val h = solveLinearSystem(a, b)
            require(h != null) { "Point correspondences are degenerate; homography is not solvable." }
            val forward = doubleArrayOf(h[0], h[1], h[2], h[3], h[4], h[5], h[6], h[7], 1.0)
            val inverse = invert3x3(forward)
            require(inverse != null) { "Homography is singular." }
            return PerspectiveHomography(forward, inverse)
        }

        /**
         * Builds the image-to-table homography from the four table corners in the image, ordered
         * `[headLeftPx, footLeftPx, footRightPx, headRightPx]`.
         */
        fun fromTableQuad(imageCornersPx: List<Vec2>, table: TableSpec): PerspectiveHomography {
            require(imageCornersPx.size == 4) { "Exactly four table corners are required." }
            return fromPointCorrespondences(
                sourcePoints = imageCornersPx,
                targetPoints = listOf(
                    Vec2(0.0, 0.0),
                    Vec2(table.lengthMeters, 0.0),
                    Vec2(table.lengthMeters, table.widthMeters),
                    Vec2(0.0, table.widthMeters),
                ),
            )
        }

        private fun applyProjective(m: DoubleArray, p: Vec2): Vec2 {
            val xh = m[0] * p.x + m[1] * p.y + m[2]
            val yh = m[3] * p.x + m[4] * p.y + m[5]
            val w = m[6] * p.x + m[7] * p.y + m[8]
            return Vec2(xh / w, yh / w)
        }

        /** Gaussian elimination with partial pivoting; returns null when the system is singular. */
        private fun solveLinearSystem(a: Array<DoubleArray>, b: DoubleArray): DoubleArray? {
            val n = b.size
            val m = Array(n) { r -> a[r].copyOf() }
            val rhs = b.copyOf()
            for (col in 0 until n) {
                var pivotRow = col
                var pivotAbs = abs(m[col][col])
                for (r in col + 1 until n) {
                    val v = abs(m[r][col])
                    if (v > pivotAbs) {
                        pivotAbs = v
                        pivotRow = r
                    }
                }
                if (pivotAbs < 1e-12) return null
                if (pivotRow != col) {
                    val tmpRow = m[col]
                    m[col] = m[pivotRow]
                    m[pivotRow] = tmpRow
                    val tmpB = rhs[col]
                    rhs[col] = rhs[pivotRow]
                    rhs[pivotRow] = tmpB
                }
                for (r in col + 1 until n) {
                    val factor = m[r][col] / m[col][col]
                    if (factor == 0.0) continue
                    for (c in col until n) {
                        m[r][c] -= factor * m[col][c]
                    }
                    rhs[r] -= factor * rhs[col]
                }
            }
            val x = DoubleArray(n)
            for (r in n - 1 downTo 0) {
                var sum = rhs[r]
                for (c in r + 1 until n) {
                    sum -= m[r][c] * x[c]
                }
                x[r] = sum / m[r][r]
            }
            return if (x.all { it.isFinite() }) x else null
        }

        /** Inverts a row-major 3x3 matrix, normalised so that element `[8] == 1` where possible. */
        private fun invert3x3(m: DoubleArray): DoubleArray? {
            val a = m[0]
            val b = m[1]
            val c = m[2]
            val d = m[3]
            val e = m[4]
            val f = m[5]
            val g = m[6]
            val h = m[7]
            val i = m[8]
            val c00 = e * i - f * h
            val c01 = c * h - b * i
            val c02 = b * f - c * e
            val c10 = f * g - d * i
            val c11 = a * i - c * g
            val c12 = c * d - a * f
            val c20 = d * h - e * g
            val c21 = b * g - a * h
            val c22 = a * e - b * d
            val det = a * c00 + b * c10 + c * c20
            if (abs(det) < 1e-18 || !det.isFinite()) return null
            val inv = doubleArrayOf(
                c00 / det, c01 / det, c02 / det,
                c10 / det, c11 / det, c12 / det,
                c20 / det, c21 / det, c22 / det,
            )
            if (abs(inv[8]) > 1e-12) {
                val s = inv[8]
                for (k in inv.indices) inv[k] = inv[k] / s
            }
            return inv
        }

        private fun norm(v: DoubleArray): Double = sqrt(dot(v, v))

        private fun dot(u: DoubleArray, v: DoubleArray): Double = u[0] * v[0] + u[1] * v[1] + u[2] * v[2]

        private fun cross(u: DoubleArray, v: DoubleArray): DoubleArray = doubleArrayOf(
            u[1] * v[2] - u[2] * v[1],
            u[2] * v[0] - u[0] * v[2],
            u[0] * v[1] - u[1] * v[0],
        )
    }
}

/**
 * Fits the camera of a table photo to straight table edges seen in it.
 *
 * Each [TableEdgeObservation] is a line in the image that should be the image of a known 3D line:
 * its rail's [CushionEdge], at that edge's offset and height; each [TablePointObservation] a point
 * that should be the image of a known table point. The camera is a pinhole with its
 * principal point at the image centre. Its six pose values (rotation and position) are fitted by
 * damped Gauss-Newton to the perpendicular distances between the detected lines' end points and the
 * predicted lines (and the distances of the points from their predictions), starting from the
 * decomposition of the table homography. An observation of weight 0 only helps build that start.
 *
 * With a known focal length that is the whole fit ([CameraPoseSource.KNOWN_INTRINSICS]). Without
 * one, the fit is repeated over a grid of horizontal fields of view and refined around the best
 * ([CameraPoseSource.SELF_CALIBRATED_FOV]): four table edges give eight constraints for seven
 * unknowns, and the table's known aspect ratio is what the spare one checks. Extra lines (the
 * backs of the cushion tops) and points (the side pockets) add constraints; with them a side can
 * be left out of the fit.
 */
object CameraPoseSolver {
    /** Narrowest horizontal field of view searched, in degrees (a long telephoto broadcast lens). */
    const val MIN_HORIZONTAL_FOV_DEGREES: Double = 6.0

    /** Widest horizontal field of view searched, in degrees (an ultra-wide phone lens). */
    const val MAX_HORIZONTAL_FOV_DEGREES: Double = 120.0

    /** RMS margin over the best fit, in pixels, that defines [CameraPoseEstimate.focalLengthRangePx]. */
    const val FOCAL_RANGE_RMS_TOLERANCE_PX: Double = 0.5

    /** Lowest camera height above the bed accepted for a fitted pose, in metres. */
    const val MIN_CAMERA_HEIGHT_METERS: Double = 0.2

    private const val FOV_GRID_STEPS = 48
    private const val GOLDEN_ITERATIONS = 24
    private const val MAX_ITERATIONS = 60
    private const val JACOBIAN_STEP = 1e-6

    /**
     * Fits the camera to [observations] (at least one per rail, possibly of weight 0) and [points]
     * in an image of [imageWidthPx] x [imageHeightPx]. With [intrinsics] the focal length and
     * principal point are taken from it; otherwise the focal length is searched. Returns null when
     * the weighted observations are too few (fewer than eight constraints, six with [intrinsics]) or
     * no plausible pose fits (the camera would be below the bed or the table behind it).
     */
    fun solve(
        observations: List<TableEdgeObservation>,
        table: TableSpec,
        imageWidthPx: Int,
        imageHeightPx: Int,
        intrinsics: CameraIntrinsicsSpec? = null,
        points: List<TableLinePointsObservation> = emptyList(),
    ): CameraPoseEstimate? {
        if (TableRail.entries.any { rail -> observations.none { it.rail == rail && it.weight >= 0.0 } }) return null
        val lines = observations.filter { it.weight > 0.0 }.map { prepare(it, table) }
        val marks = points.filter { it.weight > 0.0 }.flatMap { o ->
            o.imagePointsPx.map { image ->
                PreparedPoint(
                    doubleArrayOf(o.startMeters.x, o.startMeters.y, -o.startMeters.z),
                    doubleArrayOf(o.endMeters.x, o.endMeters.y, -o.endMeters.z),
                    image,
                    sqrt(o.weight),
                )
            }
        }
        val constraints = 2 * lines.size + marks.size
        if (constraints < if (intrinsics == null) 8 else 6) return null
        val principal = intrinsics?.principalPointPx ?: Vec2(0.5 * imageWidthPx, 0.5 * imageHeightPx)
        val tableToImage = initialHomography(observations, table) ?: return null
        val totalWeight = lines.sumOf { 2.0 * it.weight } + marks.sumOf { it.sqrtWeight * it.sqrtWeight }

        fun fit(f: Double, warm: Pose?): Fit? {
            val start = warm ?: initialPose(f, principal, tableToImage) ?: return null
            val refined = refine(f, principal, start, lines, marks) ?: return null
            if (!isPlausible(f, principal, refined.first, table)) return null
            return Fit(f, refined.first, refined.second)
        }

        fun rms(fit: Fit): Double = sqrt(fit.cost / totalWeight)

        if (intrinsics != null) {
            val f = intrinsics.focalLengthPx
            val best = fit(f, null) ?: return null
            return estimate(best, principal, imageWidthPx, imageHeightPx, rms(best), f..f, CameraPoseSource.KNOWN_INTRINSICS)
        }

        val halfWidth = 0.5 * imageWidthPx
        val fMin = halfWidth / tan(0.5 * MAX_HORIZONTAL_FOV_DEGREES * PI / 180.0)
        val fMax = halfWidth / tan(0.5 * MIN_HORIZONTAL_FOV_DEGREES * PI / 180.0)
        val logMin = ln(fMin)
        val logMax = ln(fMax)
        val grid = (0..FOV_GRID_STEPS).map { k -> exp(logMin + (logMax - logMin) * k / FOV_GRID_STEPS) }
        val fits = grid.map { fit(it, null) }
        val bestIndex = fits.indices.filter { fits[it] != null }.minByOrNull { fits[it]!!.cost } ?: return null
        var best = fits[bestIndex]!!

        // Golden-section refinement on log f between the neighbours of the best grid point.
        var lo = ln(grid[max(0, bestIndex - 1)])
        var hi = ln(grid[min(grid.size - 1, bestIndex + 1)])
        val ratio = (sqrt(5.0) - 1.0) / 2.0
        var a = hi - ratio * (hi - lo)
        var b = lo + ratio * (hi - lo)
        var fa = fit(exp(a), best.pose)
        var fb = fit(exp(b), best.pose)
        repeat(GOLDEN_ITERATIONS) {
            val costA = fa?.cost ?: Double.POSITIVE_INFINITY
            val costB = fb?.cost ?: Double.POSITIVE_INFINITY
            if (costA <= costB) {
                hi = b
                b = a
                fb = fa
                a = hi - ratio * (hi - lo)
                fa = fit(exp(a), best.pose)
            } else {
                lo = a
                a = b
                fa = fb
                b = lo + ratio * (hi - lo)
                fb = fit(exp(b), best.pose)
            }
        }
        for (candidate in listOfNotNull(fa, fb)) if (candidate.cost < best.cost) best = candidate

        // The range of focal lengths whose fit is nearly as good: how well the photo pins the field of view.
        val bestRms = rms(best)
        var rangeLo = best.focalLengthPx
        var rangeHi = best.focalLengthPx
        for ((k, candidate) in fits.withIndex()) {
            if (candidate == null || rms(candidate) > bestRms + FOCAL_RANGE_RMS_TOLERANCE_PX) continue
            rangeLo = min(rangeLo, grid[k])
            rangeHi = max(rangeHi, grid[k])
        }
        return estimate(best, principal, imageWidthPx, imageHeightPx, bestRms, rangeLo..rangeHi, CameraPoseSource.SELF_CALIBRATED_FOV)
    }

    /**
     * Fits the camera to the four sides of a table quad `[headLeft, footLeft, footRight, headRight]`
     * whose sides lie on the cushion edges of [edges] (all on the bed by default, as for a plain
     * homography).
     */
    fun solveTableQuad(
        orientedCornersPx: List<Vec2>,
        table: TableSpec,
        imageWidthPx: Int,
        imageHeightPx: Int,
        intrinsics: CameraIntrinsicsSpec? = null,
        edges: TableEdgeAssignment = TableEdgeAssignment.ALL_BED_FOOT,
    ): CameraPoseEstimate? {
        if (orientedCornersPx.size != 4) return null
        val (hl, fl, fr, hr) = orientedCornersPx
        val observations = listOf(
            TableEdgeObservation(TableRail.HEAD, edges.head, hl, hr),
            TableEdgeObservation(TableRail.FOOT, edges.foot, fl, fr),
            TableEdgeObservation(TableRail.LEFT, edges.left, hl, fl),
            TableEdgeObservation(TableRail.RIGHT, edges.right, hr, fr),
        )
        return solve(observations, table, imageWidthPx, imageHeightPx, intrinsics)
    }

    /** Weighted sum of squared pixel distances of [observations] from the lines [camera] predicts; null if one is behind it. */
    fun reprojectionCost(camera: PinholeCamera, observations: List<TableEdgeObservation>, table: TableSpec): Double? {
        val lines = observations.filter { it.weight > 0.0 }.map { prepare(it, table) }
        val pose = Pose(camera.rotationRowMajor, doubleArrayOf(camera.positionMeters.x, camera.positionMeters.y, -camera.positionMeters.z))
        val out = DoubleArray(2 * lines.size)
        if (!residuals(camera.focalLengthPx, camera.principalPointPx, pose, lines, emptyList(), out)) return null
        return out.sumOf { it * it }
    }

    // -----------------------------------------------------------------------------------------
    // Internals. Positions are kept in the right-handed frame (x, y, -height).
    // -----------------------------------------------------------------------------------------

    private class Pose(val r: DoubleArray, val c: DoubleArray)

    private class Fit(val focalLengthPx: Double, val pose: Pose, val cost: Double)

    /** An observation with its 3D line as two points in (x, y, -height) and the square root of its weight. */
    private class PreparedLine(
        val a: DoubleArray,
        val b: DoubleArray,
        val start: Vec2,
        val end: Vec2,
        val weight: Double,
    ) {
        val sqrtWeight = sqrt(weight)
    }

    /** An image point on the image of the 3D line a-b, in (x, y, -height), with the square root of its weight. */
    private class PreparedPoint(val a: DoubleArray, val b: DoubleArray, val image: Vec2, val sqrtWeight: Double)

    private fun prepare(o: TableEdgeObservation, table: TableSpec): PreparedLine {
        val off = o.edge.outwardOffsetMeters
        val z = -o.edge.heightMeters(table)
        val l = table.lengthMeters
        val w = table.widthMeters
        val (a, b) = when (o.rail) {
            TableRail.HEAD -> doubleArrayOf(-off, 0.0, z) to doubleArrayOf(-off, w, z)
            TableRail.FOOT -> doubleArrayOf(l + off, 0.0, z) to doubleArrayOf(l + off, w, z)
            TableRail.LEFT -> doubleArrayOf(0.0, -off, z) to doubleArrayOf(l, -off, z)
            TableRail.RIGHT -> doubleArrayOf(0.0, w + off, z) to doubleArrayOf(l, w + off, z)
        }
        return PreparedLine(a, b, o.imageStartPx, o.imageEndPx, o.weight)
    }

    private fun estimate(
        fit: Fit,
        principal: Vec2,
        imageWidthPx: Int,
        imageHeightPx: Int,
        rmsPx: Double,
        range: ClosedFloatingPointRange<Double>,
        source: CameraPoseSource,
    ): CameraPoseEstimate {
        val position = Vec3(fit.pose.c[0], fit.pose.c[1], -fit.pose.c[2])
        val camera = PinholeCamera(fit.focalLengthPx, principal, fit.pose.r, position)
        return CameraPoseEstimate(
            camera = camera,
            cameraPositionMeters = position,
            intrinsics = CameraIntrinsicsSpec(fit.focalLengthPx, principal, imageWidthPx, imageHeightPx),
            horizontalFovDegrees = 2.0 * atan2(0.5 * imageWidthPx, fit.focalLengthPx) * 180.0 / PI,
            reprojectionRmsPx = rmsPx,
            focalLengthRangePx = range,
            source = source,
        )
    }

    /**
     * Table-to-image homography (row-major) of the rectangle formed by one line per rail, each
     * pushed out by its edge's offset; heights are ignored. Only a starting point for the fit.
     */
    private fun initialHomography(observations: List<TableEdgeObservation>, table: TableSpec): DoubleArray? {
        fun primary(rail: TableRail) = observations.filter { it.rail == rail && it.weight >= 0.0 }.maxByOrNull { it.weight }
        val head = primary(TableRail.HEAD) ?: return null
        val foot = primary(TableRail.FOOT) ?: return null
        val left = primary(TableRail.LEFT) ?: return null
        val right = primary(TableRail.RIGHT) ?: return null
        fun meet(p: TableEdgeObservation, q: TableEdgeObservation): Vec2? {
            val d1 = p.imageEndPx - p.imageStartPx
            val d2 = q.imageEndPx - q.imageStartPx
            val den = d1.cross(d2)
            if (abs(den) < 1e-12) return null
            val t = (q.imageStartPx - p.imageStartPx).cross(d2) / den
            return p.imageStartPx + d1 * t
        }
        val image = listOf(
            meet(head, left) ?: return null,
            meet(foot, left) ?: return null,
            meet(foot, right) ?: return null,
            meet(head, right) ?: return null,
        )
        val l = table.lengthMeters
        val w = table.widthMeters
        val oh = head.edge.outwardOffsetMeters
        val of = foot.edge.outwardOffsetMeters
        val ol = left.edge.outwardOffsetMeters
        val or = right.edge.outwardOffsetMeters
        val tablePoints = listOf(Vec2(-oh, -ol), Vec2(l + of, -ol), Vec2(l + of, w + or), Vec2(-oh, w + or))
        return try {
            PerspectiveHomography.fromPointCorrespondences(tablePoints, image).matrix
        } catch (e: IllegalArgumentException) {
            null
        }
    }

    /** Decomposes the table-to-image homography for focal length [f] into a rotation and position. */
    private fun initialPose(f: Double, principal: Vec2, h: DoubleArray): Pose? {
        fun column(j: Int) = doubleArrayOf(
            (h[j] - principal.x * h[6 + j]) / f,
            (h[3 + j] - principal.y * h[6 + j]) / f,
            h[6 + j],
        )
        val b1 = column(0)
        val b2 = column(1)
        val b3 = column(2)
        val n1 = norm(b1)
        val n2 = norm(b2)
        if (n1 < 1e-15 || n2 < 1e-15) return null
        var scale = 1.0 / sqrt(n1 * n2)
        if (b3[2] * scale < 0.0) scale = -scale
        val a = doubleArrayOf(b1[0] / n1, b1[1] / n1, b1[2] / n1).map { it * sign(scale) }.toDoubleArray()
        val b = doubleArrayOf(b2[0] / n2, b2[1] / n2, b2[2] / n2).map { it * sign(scale) }.toDoubleArray()
        // Closest orthonormal pair to (a, b), symmetric in both.
        val sum = doubleArrayOf(a[0] + b[0], a[1] + b[1], a[2] + b[2])
        val diff = doubleArrayOf(a[0] - b[0], a[1] - b[1], a[2] - b[2])
        val ns = norm(sum)
        val nd = norm(diff)
        if (ns < 1e-12 || nd < 1e-12) return null
        val k = 1.0 / sqrt(2.0)
        val r1 = DoubleArray(3) { k * (sum[it] / ns + diff[it] / nd) }
        val r2 = DoubleArray(3) { k * (sum[it] / ns - diff[it] / nd) }
        val r3 = PinholeCamera.cross3(r1, r2)
        val t = doubleArrayOf(scale * b3[0], scale * b3[1], scale * b3[2])
        // Rotation with columns r1, r2, r3 (camera = R * world + t); position C = -R^T t.
        val r = doubleArrayOf(
            r1[0], r2[0], r3[0],
            r1[1], r2[1], r3[1],
            r1[2], r2[2], r3[2],
        )
        val c = doubleArrayOf(-dot(r1, t), -dot(r2, t), -dot(r3, t))
        if (!c.all { it.isFinite() }) return null
        return Pose(r, c)
    }

    private fun isPlausible(f: Double, principal: Vec2, pose: Pose, table: TableSpec): Boolean {
        if (-pose.c[2] < MIN_CAMERA_HEIGHT_METERS) return false
        val corners = listOf(
            doubleArrayOf(0.0, 0.0, 0.0),
            doubleArrayOf(table.lengthMeters, 0.0, 0.0),
            doubleArrayOf(table.lengthMeters, table.widthMeters, 0.0),
            doubleArrayOf(0.0, table.widthMeters, 0.0),
        )
        return corners.all { project(f, principal, pose, it) != null }
    }

    private fun project(f: Double, principal: Vec2, pose: Pose, p: DoubleArray): Vec2? {
        val r = pose.r
        val dx = p[0] - pose.c[0]
        val dy = p[1] - pose.c[1]
        val dz = p[2] - pose.c[2]
        val zc = r[6] * dx + r[7] * dy + r[8] * dz
        if (zc <= 1e-6) return null
        val xc = r[0] * dx + r[1] * dy + r[2] * dz
        val yc = r[3] * dx + r[4] * dy + r[5] * dz
        return Vec2(principal.x + f * xc / zc, principal.y + f * yc / zc)
    }

    private fun residuals(
        f: Double,
        principal: Vec2,
        pose: Pose,
        lines: List<PreparedLine>,
        points: List<PreparedPoint>,
        out: DoubleArray,
    ): Boolean {
        var k = 0
        for (point in points) {
            val pa = project(f, principal, pose, point.a) ?: return false
            val pb = project(f, principal, pose, point.b) ?: return false
            val d = pb - pa
            val len = d.length()
            if (len < 1e-9) return false
            out[k++] = point.sqrtWeight * ((point.image - pa).cross(d) / len)
        }
        for (line in lines) {
            val pa = project(f, principal, pose, line.a) ?: return false
            val pb = project(f, principal, pose, line.b) ?: return false
            val d = pb - pa
            val len = d.length()
            if (len < 1e-9) return false
            val nx = -d.y / len
            val ny = d.x / len
            out[k++] = line.sqrtWeight * (nx * (line.start.x - pa.x) + ny * (line.start.y - pa.y))
            out[k++] = line.sqrtWeight * (nx * (line.end.x - pa.x) + ny * (line.end.y - pa.y))
        }
        return true
    }

    /** Small rotation about the camera axes, then a shift of the position. */
    private fun applyDelta(pose: Pose, delta: DoubleArray): Pose {
        val wx = delta[0]
        val wy = delta[1]
        val wz = delta[2]
        val theta = sqrt(wx * wx + wy * wy + wz * wz)
        val rot = if (theta < 1e-15) {
            doubleArrayOf(1.0, -wz, wy, wz, 1.0, -wx, -wy, wx, 1.0)
        } else {
            val kx = wx / theta
            val ky = wy / theta
            val kz = wz / theta
            val s = sin(theta)
            val c = cos(theta)
            val v = 1.0 - c
            doubleArrayOf(
                c + kx * kx * v, kx * ky * v - kz * s, kx * kz * v + ky * s,
                ky * kx * v + kz * s, c + ky * ky * v, ky * kz * v - kx * s,
                kz * kx * v - ky * s, kz * ky * v + kx * s, c + kz * kz * v,
            )
        }
        val r = DoubleArray(9)
        for (i in 0 until 3) for (j in 0 until 3) {
            r[3 * i + j] = rot[3 * i] * pose.r[j] + rot[3 * i + 1] * pose.r[3 + j] + rot[3 * i + 2] * pose.r[6 + j]
        }
        return Pose(r, doubleArrayOf(pose.c[0] + delta[3], pose.c[1] + delta[4], pose.c[2] + delta[5]))
    }

    /** Damped Gauss-Newton (Levenberg-Marquardt) on the six pose values; returns the pose and its cost. */
    private fun refine(
        f: Double,
        principal: Vec2,
        start: Pose,
        lines: List<PreparedLine>,
        points: List<PreparedPoint>,
    ): Pair<Pose, Double>? {
        val n = 2 * lines.size + points.size
        val res = DoubleArray(n)
        if (!residuals(f, principal, start, lines, points, res)) return null
        var pose = start
        var cost = res.sumOf { it * it }
        var lambda = 1e-3
        val plus = DoubleArray(n)
        val minus = DoubleArray(n)
        val jac = Array(6) { DoubleArray(n) }
        val trial = DoubleArray(n)
        val unit = DoubleArray(6)
        for (iteration in 0 until MAX_ITERATIONS) {
            for (p in 0 until 6) {
                unit.fill(0.0)
                unit[p] = JACOBIAN_STEP
                val okPlus = residuals(f, principal, applyDelta(pose, unit), lines, points, plus)
                unit[p] = -JACOBIAN_STEP
                val okMinus = residuals(f, principal, applyDelta(pose, unit), lines, points, minus)
                if (!okPlus || !okMinus) return pose to cost
                for (i in 0 until n) jac[p][i] = (plus[i] - minus[i]) / (2.0 * JACOBIAN_STEP)
            }
            val a = Array(6) { DoubleArray(6) }
            val g = DoubleArray(6)
            for (p in 0 until 6) {
                for (q in p until 6) {
                    var s = 0.0
                    for (i in 0 until n) s += jac[p][i] * jac[q][i]
                    a[p][q] = s
                    a[q][p] = s
                }
                var s = 0.0
                for (i in 0 until n) s += jac[p][i] * res[i]
                g[p] = -s
            }
            var accepted = false
            var step = DoubleArray(6)
            for (attempt in 0 until 12) {
                val m = Array(6) { p -> DoubleArray(6) { q -> a[p][q] + if (p == q) lambda * (a[p][p] + 1e-12) else 0.0 } }
                step = solveSmall(m, g) ?: break
                val candidate = applyDelta(pose, step)
                if (residuals(f, principal, candidate, lines, points, trial)) {
                    val trialCost = trial.sumOf { it * it }
                    if (trialCost < cost) {
                        val improvement = cost - trialCost
                        pose = candidate
                        cost = trialCost
                        trial.copyInto(res)
                        lambda = max(lambda / 3.0, 1e-12)
                        accepted = true
                        if (improvement <= 1e-14 * (1.0 + cost)) return pose to cost
                        break
                    }
                }
                lambda *= 4.0
            }
            if (!accepted || step.all { abs(it) < 1e-13 }) break
        }
        return pose to cost
    }

    /** Gaussian elimination with partial pivoting on a small dense system; null when singular. */
    private fun solveSmall(a: Array<DoubleArray>, b: DoubleArray): DoubleArray? {
        val n = b.size
        val m = Array(n) { a[it].copyOf() }
        val rhs = b.copyOf()
        for (col in 0 until n) {
            var pivot = col
            for (r in col + 1 until n) if (abs(m[r][col]) > abs(m[pivot][col])) pivot = r
            if (abs(m[pivot][col]) < 1e-300) return null
            if (pivot != col) {
                val tmp = m[col]
                m[col] = m[pivot]
                m[pivot] = tmp
                val tb = rhs[col]
                rhs[col] = rhs[pivot]
                rhs[pivot] = tb
            }
            for (r in col + 1 until n) {
                val factor = m[r][col] / m[col][col]
                if (factor == 0.0) continue
                for (c in col until n) m[r][c] -= factor * m[col][c]
                rhs[r] -= factor * rhs[col]
            }
        }
        val x = DoubleArray(n)
        for (r in n - 1 downTo 0) {
            var s = rhs[r]
            for (c in r + 1 until n) s -= m[r][c] * x[c]
            x[r] = s / m[r][r]
        }
        return if (x.all { it.isFinite() }) x else null
    }

    private fun norm(v: DoubleArray): Double = sqrt(dot(v, v))

    private fun dot(u: DoubleArray, v: DoubleArray): Double = u[0] * v[0] + u[1] * v[1] + u[2] * v[2]
}
