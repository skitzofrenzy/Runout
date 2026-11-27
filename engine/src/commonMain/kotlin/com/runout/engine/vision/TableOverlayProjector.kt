package com.runout.engine.vision

import com.runout.engine.math.Vec2
import com.runout.engine.model.Ball
import com.runout.engine.model.PocketId
import com.runout.engine.model.PocketSpec
import com.runout.engine.model.TableKind
import com.runout.engine.model.TableLayout
import com.runout.engine.model.TableSpec
import com.runout.engine.physics.GhostBallAiming
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.round
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Semantic role of a projected image-space overlay primitive.
 */
enum class OverlayRole {
    BALL_SPOT,
    CUE_BALL_SPOT,
    GHOST_BALL,
    AIM_LINE,
    OBJECT_PATH,
    CUE_TARGET_ZONE,
    DIAMOND_LINE,
    RULER,
    TABLE_OUTLINE,
}

/**
 * Image-space drawing primitives produced by [TableOverlayProjector] in pixel coordinates.
 */
sealed interface OverlayPrimitive {
    val role: OverlayRole

    /**
     * Connected polyline in image pixel coordinates, clipped to the image bounds.
     */
    data class Polyline(
        val points: List<Vec2>,
        override val role: OverlayRole,
    ) : OverlayPrimitive

    /**
     * Projected circle outline in image pixel coordinates.
     *
     * [center] is the projected centre of the table circle; [radiusX] (`>= radiusY`) and [radiusY]
     * are the semi-major and semi-minor axes in pixels, and [rotationRad] is the angle of the
     * semi-major axis from the image `+x` axis.
     */
    data class Ellipse(
        val center: Vec2,
        val radiusX: Double,
        val radiusY: Double,
        val rotationRad: Double,
        override val role: OverlayRole,
        val label: String? = null,
    ) : OverlayPrimitive

    /**
     * Ruler tick mark at image position [at], oriented along unit vector [direction] (perpendicular
     * to the shot line in image space) with total pixel length [lengthPx].
     */
    data class Tick(
        val at: Vec2,
        val direction: Vec2,
        val lengthPx: Double,
        val label: String?,
        override val role: OverlayRole,
    ) : OverlayPrimitive
}

/**
 * Shot aiming inputs for projecting the ghost ball, aim line, object-ball path and ruler.
 */
data class AimSpec(
    val cueBall: Ball,
    val targetBall: Ball,
    val pocket: PocketSpec,
) {
    companion object {
        /**
         * Resolves an [AimSpec] from [layout] for [targetBallNumber] into [pocketId], or returns
         * `null` if either ball or the pocket is not present.
         */
        fun fromLayout(
            layout: TableLayout,
            targetBallNumber: Int,
            pocketId: PocketId,
            cueBallNumber: Int = 0,
        ): AimSpec? {
            val cue = layout.ballByNumber(cueBallNumber) ?: return null
            val target = layout.ballByNumber(targetBallNumber) ?: return null
            val pocket = layout.table.pockets.firstOrNull { it.id == pocketId } ?: return null
            return AimSpec(cueBall = cue, targetBall = target, pocket = pocket)
        }
    }
}

/**
 * Inputs describing which table elements and shot guides to project onto a table image.
 *
 * All distances and coordinates are in SI metres following the table coordinate convention
 * (origin at the head-end left cushion nose, `x` along the length, `y` across the width).
 */
data class OverlayRequest(
    val layout: TableLayout,
    val aim: AimSpec? = null,
    val cueTarget: Vec2? = null,
    val cueTargetRadiusMeters: Double = 0.15,
    val rulerStepMeters: Double = 0.10,
    val rulerLabelEveryMeters: Double = 0.50,
    val include: Set<OverlayRole> = OverlayRole.entries.toSet(),
)

/**
 * Projects a table layout and optional shot guide from table coordinates (SI metres) into
 * image-space drawing primitives (pixels) through a [PerspectiveHomography].
 *
 * Features lying on the cloth (`TABLE_OUTLINE`, `DIAMOND_LINE`, `CUE_TARGET_ZONE`) are projected at
 * `z = 0` via [PerspectiveHomography.tableClothToImage]. Ball spots, the ghost ball, the aim line,
 * the object path and ruler ticks are projected at ball-centre height `z = R` via
 * [PerspectiveHomography.ballCenterMetersToImage] so elevated centres align with balls in a
 * perspective photo.
 *
 * **Accuracy limits:** overlay accuracy is bounded by the placement of the four cushion-nose
 * corners and by how accurately the camera pose is known. On low, end-on photos, one pixel near the
 * far rail spans roughly 7 to 14 mm and an estimated camera pose can leave far-rail positions
 * several centimetres off.
 */
object TableOverlayProjector {
    private const val CIRCLE_SAMPLE_COUNT: Int = 24
    private const val LINE_SAMPLE_STEP_METERS: Double = 0.05
    private const val AFFINE_PERSPECTIVE_TOLERANCE: Double = 1e-9
    private const val DEFAULT_FOCAL_LENGTH_FRACTION: Double = 0.85
    private const val MINOR_TICK_METERS: Double = 0.015
    private const val MAJOR_TICK_METERS: Double = 0.025
    private const val MIN_MINOR_TICK_PX: Double = 6.0
    private const val MAX_MINOR_TICK_PX: Double = 24.0
    private const val MIN_MAJOR_TICK_PX: Double = 10.0
    private const val MAX_MAJOR_TICK_PX: Double = 36.0
    private const val POOL_LONG_RAIL_DIVISIONS: Int = 8
    private const val POOL_SHORT_RAIL_DIVISIONS: Int = 4

    /**
     * Maps an image pixel coordinate [imagePoint] onto the table cloth plane (`z = 0`) in SI metres.
     */
    fun imageToTable(homography: PerspectiveHomography, imagePoint: Vec2): Vec2 =
        homography.imageToTableCloth(imagePoint)

    /**
     * Projects the elements requested by [request] into clipped image-space [OverlayPrimitive]s
     * within `[0, imageWidth] x [0, imageHeight]`.
     *
     * For ball-height projection (`z = R`):
     * - If [cameraPositionMeters] is supplied, it is used directly.
     * - Else if [intrinsics] is supplied, the camera pose is estimated via
     *   [PerspectiveHomography.estimateCameraPositionMeters].
     * - Else if [homography] is purely affine (no perspective foreshortening, e.g. a scaled
     *   top-down mapping), no height-parallax shift is applied.
     * - Otherwise a default phone-camera focal length is used with
     *   [PerspectiveHomography.estimateCameraPositionMeters].
     */
    fun project(
        homography: PerspectiveHomography,
        request: OverlayRequest,
        imageWidth: Int,
        imageHeight: Int,
        cameraPositionMeters: Vec3? = null,
        intrinsics: CameraIntrinsicsSpec? = null,
    ): List<OverlayPrimitive> {
        require(imageWidth > 0 && imageHeight > 0) {
            "Image dimensions must be positive (got ${imageWidth}x${imageHeight})."
        }

        val table = request.layout.table
        val resolvedCamera = resolveCameraPosition(
            homography = homography,
            table = table,
            imageWidth = imageWidth,
            imageHeight = imageHeight,
            cameraPositionMeters = cameraPositionMeters,
            intrinsics = intrinsics,
        )
        val projector = PlaneProjector(
            homography = homography,
            table = table,
            cameraPositionMeters = resolvedCamera,
            maxX = imageWidth.toDouble(),
            maxY = imageHeight.toDouble(),
        )

        val primitives = ArrayList<OverlayPrimitive>()
        val include = request.include

        if (OverlayRole.TABLE_OUTLINE in include) {
            primitives += projector.projectTableOutline(table)
        }

        if (OverlayRole.DIAMOND_LINE in include && table.kind == TableKind.POOL) {
            primitives += projector.projectDiamondLines(table)
        }

        val cueTarget = request.cueTarget
        if (
            OverlayRole.CUE_TARGET_ZONE in include &&
            cueTarget != null &&
            request.cueTargetRadiusMeters > 0.0
        ) {
            projector.projectCircle(
                centerMeters = cueTarget,
                radiusMeters = request.cueTargetRadiusMeters,
                heightMeters = 0.0,
                role = OverlayRole.CUE_TARGET_ZONE,
                label = null,
            )?.let(primitives::add)
        }

        val aim = request.aim
        val aimGeometry = if (aim != null) {
            GhostBallAiming.computeAimGeometry(
                cueBall = aim.cueBall,
                objectBall = aim.targetBall,
                pocket = aim.pocket,
                otherBalls = request.layout.balls,
                table = table,
            )
        } else {
            null
        }

        if (aim != null && aimGeometry != null) {
            if (OverlayRole.AIM_LINE in include && aimGeometry.cueToGhostDistanceMeters > 1e-6) {
                primitives += projector.projectSegment(
                    startMeters = aimGeometry.cueBallPos,
                    endMeters = aimGeometry.ghostBallCenter,
                    heightMeters = aim.cueBall.radiusMeters,
                    role = OverlayRole.AIM_LINE,
                )
            }
            if (OverlayRole.OBJECT_PATH in include && aimGeometry.objectToPocketDistanceMeters > 1e-6) {
                primitives += projector.projectSegment(
                    startMeters = aimGeometry.objectBallPos,
                    endMeters = aimGeometry.pocketAimPos,
                    heightMeters = aim.targetBall.radiusMeters,
                    role = OverlayRole.OBJECT_PATH,
                )
            }
            if (OverlayRole.RULER in include && request.rulerStepMeters > 0.0) {
                if (aimGeometry.cueToGhostDistanceMeters > 1e-6) {
                    primitives += projector.projectRulerTicks(
                        startMeters = aimGeometry.cueBallPos,
                        endMeters = aimGeometry.ghostBallCenter,
                        heightMeters = aim.cueBall.radiusMeters,
                        stepMeters = request.rulerStepMeters,
                        labelEveryMeters = request.rulerLabelEveryMeters,
                    )
                }
                if (aimGeometry.objectToPocketDistanceMeters > 1e-6) {
                    primitives += projector.projectRulerTicks(
                        startMeters = aimGeometry.objectBallPos,
                        endMeters = aimGeometry.pocketAimPos,
                        heightMeters = aim.targetBall.radiusMeters,
                        stepMeters = request.rulerStepMeters,
                        labelEveryMeters = request.rulerLabelEveryMeters,
                    )
                }
            }
            if (OverlayRole.GHOST_BALL in include && aimGeometry.objectToPocketDistanceMeters > 1e-6) {
                projector.projectCircle(
                    centerMeters = aimGeometry.ghostBallCenter,
                    radiusMeters = aim.cueBall.radiusMeters,
                    heightMeters = aim.cueBall.radiusMeters,
                    role = OverlayRole.GHOST_BALL,
                    label = null,
                )?.let(primitives::add)
            }
        }

        for (ball in request.layout.balls) {
            val role = if (ball.isCueBall) OverlayRole.CUE_BALL_SPOT else OverlayRole.BALL_SPOT
            if (role !in include) continue
            projector.projectCircle(
                centerMeters = ball.position,
                radiusMeters = ball.radiusMeters,
                heightMeters = ball.radiusMeters,
                role = role,
                label = ball.number.toString(),
            )?.let(primitives::add)
        }

        return primitives
    }

    private fun resolveCameraPosition(
        homography: PerspectiveHomography,
        table: TableSpec,
        imageWidth: Int,
        imageHeight: Int,
        cameraPositionMeters: Vec3?,
        intrinsics: CameraIntrinsicsSpec?,
    ): Vec3? {
        if (cameraPositionMeters != null) return cameraPositionMeters
        if (intrinsics != null) return homography.estimateCameraPositionMeters(table, intrinsics)
        if (isAffineHomography(homography, table)) return null
        val defaultIntrinsics = CameraIntrinsicsSpec(
            focalLengthPx = DEFAULT_FOCAL_LENGTH_FRACTION * max(imageWidth, imageHeight),
            principalPointPx = Vec2(imageWidth * 0.5, imageHeight * 0.5),
            imageWidthPx = imageWidth,
            imageHeightPx = imageHeight,
        )
        return homography.estimateCameraPositionMeters(table, defaultIntrinsics)
    }

    private fun isAffineHomography(homography: PerspectiveHomography, table: TableSpec): Boolean {
        val m = homography.inverseMatrix
        val w0 = abs(m[8])
        if (w0 < 1e-15) return false
        val maxDeltaW = abs(m[6]) * table.lengthMeters + abs(m[7]) * table.widthMeters
        return maxDeltaW <= AFFINE_PERSPECTIVE_TOLERANCE * w0
    }

    /** Formats a distance in metres as `"50 cm"`, `"1 m"`, `"1.5 m"`, etc. */
    internal fun formatRulerLabel(distanceMeters: Double): String {
        if (distanceMeters < 1.0 - 1e-6) {
            val cm = distanceMeters * 100.0
            val roundedCm = round(cm)
            return if (abs(cm - roundedCm) < 1e-4) {
                "${roundedCm.toInt()} cm"
            } else {
                val tenths = round(cm * 10.0).toInt()
                "${tenths / 10}.${tenths % 10} cm"
            }
        }
        val totalCm = round(distanceMeters * 100.0).toInt()
        val wholeMeters = totalCm / 100
        val remCm = totalCm % 100
        return when {
            remCm == 0 -> "$wholeMeters m"
            remCm % 10 == 0 -> "$wholeMeters.${remCm / 10} m"
            else -> "$wholeMeters.${remCm.toString().padStart(2, '0')} m"
        }
    }

    private class PlaneProjector(
        private val homography: PerspectiveHomography,
        table: TableSpec,
        private val cameraPositionMeters: Vec3?,
        private val maxX: Double,
        private val maxY: Double,
    ) {
        private val wSign: Double

        init {
            val m = homography.inverseMatrix
            val wCenter = m[6] * (table.lengthMeters * 0.5) + m[7] * (table.widthMeters * 0.5) + m[8]
            wSign = if (wCenter >= 0.0) 1.0 else -1.0
        }

        private fun projectClothPoint(tablePoint: Vec2): Vec2? {
            val m = homography.inverseMatrix
            val w = m[6] * tablePoint.x + m[7] * tablePoint.y + m[8]
            if (wSign * w <= 1e-9 || !w.isFinite()) return null
            val px = homography.tableClothToImage(tablePoint)
            return if (px.x.isFinite() && px.y.isFinite()) px else null
        }

        private fun projectPoint(tablePoint: Vec2, heightMeters: Double): Vec2? {
            if (heightMeters <= 0.0) return projectClothPoint(tablePoint)
            val cam = cameraPositionMeters ?: return projectClothPoint(tablePoint)
            if (cam.z <= heightMeters) return null
            val scale = cam.z / (cam.z - heightMeters)
            val clothPoint = Vec2(
                cam.x + scale * (tablePoint.x - cam.x),
                cam.y + scale * (tablePoint.y - cam.y),
            )
            val m = homography.inverseMatrix
            val w = m[6] * clothPoint.x + m[7] * clothPoint.y + m[8]
            if (wSign * w <= 1e-9 || !w.isFinite()) return null
            val px = homography.ballCenterMetersToImage(tablePoint, heightMeters, cam)
            return if (px.x.isFinite() && px.y.isFinite()) px else null
        }

        fun projectTableOutline(table: TableSpec): List<OverlayPrimitive.Polyline> {
            val l = table.lengthMeters
            val w = table.widthMeters
            val corners = listOf(
                Vec2(0.0, 0.0),
                Vec2(l, 0.0),
                Vec2(l, w),
                Vec2(0.0, w),
            )
            val sampled = ArrayList<Vec2?>()
            for (edge in 0 until 4) {
                val start = corners[edge]
                val end = corners[(edge + 1) % 4]
                val steps = max(1, ceil(start.distanceTo(end) / LINE_SAMPLE_STEP_METERS).toInt())
                val firstIndex = if (edge == 0) 0 else 1
                for (i in firstIndex..steps) {
                    val t = i.toDouble() / steps
                    sampled += projectClothPoint(start.lerp(end, t))
                }
            }
            return clipPolyline(sampled, OverlayRole.TABLE_OUTLINE)
        }

        fun projectDiamondLines(table: TableSpec): List<OverlayPrimitive.Polyline> {
            val l = table.lengthMeters
            val w = table.widthMeters
            val result = ArrayList<OverlayPrimitive.Polyline>()
            for (k in 1 until POOL_LONG_RAIL_DIVISIONS) {
                val x = k * l / POOL_LONG_RAIL_DIVISIONS
                result += projectSegment(
                    startMeters = Vec2(x, 0.0),
                    endMeters = Vec2(x, w),
                    heightMeters = 0.0,
                    role = OverlayRole.DIAMOND_LINE,
                )
            }
            for (k in 1 until POOL_SHORT_RAIL_DIVISIONS) {
                val y = k * w / POOL_SHORT_RAIL_DIVISIONS
                result += projectSegment(
                    startMeters = Vec2(0.0, y),
                    endMeters = Vec2(l, y),
                    heightMeters = 0.0,
                    role = OverlayRole.DIAMOND_LINE,
                )
            }
            return result
        }

        fun projectSegment(
            startMeters: Vec2,
            endMeters: Vec2,
            heightMeters: Double,
            role: OverlayRole,
        ): List<OverlayPrimitive.Polyline> {
            val distance = startMeters.distanceTo(endMeters)
            if (distance <= 1e-9) return emptyList()
            val steps = max(1, ceil(distance / LINE_SAMPLE_STEP_METERS).toInt())
            val sampled = ArrayList<Vec2?>(steps + 1)
            for (i in 0..steps) {
                val t = i.toDouble() / steps
                sampled += projectPoint(startMeters.lerp(endMeters, t), heightMeters)
            }
            return clipPolyline(sampled, role)
        }

        fun projectCircle(
            centerMeters: Vec2,
            radiusMeters: Double,
            heightMeters: Double,
            role: OverlayRole,
            label: String?,
        ): OverlayPrimitive.Ellipse? {
            val centerPx = projectPoint(centerMeters, heightMeters) ?: return null
            val samples = ArrayList<Vec2>(CIRCLE_SAMPLE_COUNT)
            var sumX = 0.0
            var sumY = 0.0
            for (i in 0 until CIRCLE_SAMPLE_COUNT) {
                val theta = 2.0 * PI * i / CIRCLE_SAMPLE_COUNT
                val sampleMeters = Vec2(
                    centerMeters.x + radiusMeters * cos(theta),
                    centerMeters.y + radiusMeters * sin(theta),
                )
                val samplePx = projectPoint(sampleMeters, heightMeters) ?: return null
                samples += samplePx
                sumX += samplePx.x
                sumY += samplePx.y
            }

            val meanX = sumX / CIRCLE_SAMPLE_COUNT
            val meanY = sumY / CIRCLE_SAMPLE_COUNT
            var mxx = 0.0
            var myy = 0.0
            var mxy = 0.0
            for (pt in samples) {
                val dx = pt.x - meanX
                val dy = pt.y - meanY
                mxx += dx * dx
                myy += dy * dy
                mxy += dx * dy
            }
            mxx /= CIRCLE_SAMPLE_COUNT
            myy /= CIRCLE_SAMPLE_COUNT
            mxy /= CIRCLE_SAMPLE_COUNT

            val trace = mxx + myy
            val diff = mxx - myy
            val disc = hypot(diff, 2.0 * mxy)
            val lambda1 = max(0.0, 0.5 * (trace + disc))
            val lambda2 = max(0.0, 0.5 * (trace - disc))
            val radiusX = sqrt(2.0 * lambda1)
            val radiusY = sqrt(2.0 * lambda2)
            val rotationRad = if (disc < 1e-12) 0.0 else 0.5 * atan2(2.0 * mxy, diff)

            if (!radiusX.isFinite() || !radiusY.isFinite() || !rotationRad.isFinite()) return null
            if (!ellipseIntersectsBounds(centerPx, radiusX, radiusY, rotationRad)) return null

            return OverlayPrimitive.Ellipse(
                center = centerPx,
                radiusX = radiusX,
                radiusY = radiusY,
                rotationRad = rotationRad,
                role = role,
                label = label,
            )
        }

        fun projectRulerTicks(
            startMeters: Vec2,
            endMeters: Vec2,
            heightMeters: Double,
            stepMeters: Double,
            labelEveryMeters: Double,
        ): List<OverlayPrimitive.Tick> {
            val delta = endMeters - startMeters
            val totalDistance = delta.length()
            if (totalDistance <= stepMeters + 1e-6) return emptyList()
            val dir = delta / totalDistance
            val eps = min(0.01, stepMeters * 0.25)

            val ticks = ArrayList<OverlayPrimitive.Tick>()
            var index = 1
            while (true) {
                val d = index * stepMeters
                if (d >= totalDistance - 1e-6) break

                val atMeters = startMeters + dir * d
                val atPx = projectPoint(atMeters, heightMeters)
                val d0 = max(0.0, d - eps)
                val d1 = min(totalDistance, d + eps)
                val p0 = projectPoint(startMeters + dir * d0, heightMeters)
                val p1 = projectPoint(startMeters + dir * d1, heightMeters)

                if (atPx != null && p0 != null && p1 != null && d1 > d0 + 1e-9) {
                    val tangentVec = p1 - p0
                    val tangentLen = tangentVec.length()
                    if (tangentLen > 1e-9) {
                        val tangent = tangentVec / tangentLen
                        val perp = Vec2(-tangent.y, tangent.x)
                        val pxPerMeter = tangentLen / (d1 - d0)

                        val isMajor = if (labelEveryMeters > 0.0) {
                            val multiple = round(d / labelEveryMeters)
                            multiple >= 1.0 &&
                                abs(d - multiple * labelEveryMeters) <= max(1e-6, stepMeters * 1e-4)
                        } else {
                            false
                        }
                        val lengthPx = if (isMajor) {
                            (MAJOR_TICK_METERS * pxPerMeter).coerceIn(MIN_MAJOR_TICK_PX, MAX_MAJOR_TICK_PX)
                        } else {
                            (MINOR_TICK_METERS * pxPerMeter).coerceIn(MIN_MINOR_TICK_PX, MAX_MINOR_TICK_PX)
                        }

                        val halfTick = perp * (lengthPx * 0.5)
                        if (clipSegmentToBounds(atPx - halfTick, atPx + halfTick) != null) {
                            ticks += OverlayPrimitive.Tick(
                                at = atPx,
                                direction = perp,
                                lengthPx = lengthPx,
                                label = if (isMajor) formatRulerLabel(d) else null,
                                role = OverlayRole.RULER,
                            )
                        }
                    }
                }
                index++
            }
            return ticks
        }

        private fun ellipseIntersectsBounds(
            center: Vec2,
            radiusX: Double,
            radiusY: Double,
            rotationRad: Double,
        ): Boolean {
            val c = cos(rotationRad)
            val s = sin(rotationRad)
            val halfW = hypot(radiusX * c, radiusY * s)
            val halfH = hypot(radiusX * s, radiusY * c)
            return center.x + halfW >= 0.0 &&
                center.x - halfW <= maxX &&
                center.y + halfH >= 0.0 &&
                center.y - halfH <= maxY
        }

        private fun clipPolyline(
            points: List<Vec2?>,
            role: OverlayRole,
        ): List<OverlayPrimitive.Polyline> {
            if (points.size < 2) return emptyList()
            val result = ArrayList<OverlayPrimitive.Polyline>()
            var currentRun: ArrayList<Vec2>? = null

            fun flush() {
                val run = currentRun
                if (run != null && run.size >= 2) {
                    result += OverlayPrimitive.Polyline(run, role)
                }
                currentRun = null
            }

            for (i in 0 until points.size - 1) {
                val a = points[i]
                val b = points[i + 1]
                if (a == null || b == null) {
                    flush()
                    continue
                }
                val clipped = clipSegmentToBounds(a, b)
                if (clipped == null) {
                    flush()
                    continue
                }
                val (c0, c1) = clipped
                if (c0.distanceTo(c1) <= 1e-9) {
                    continue
                }
                val run = currentRun
                if (run != null && run.last().distanceTo(c0) <= 1e-6) {
                    run.add(c1)
                } else {
                    flush()
                    currentRun = arrayListOf(c0, c1)
                }
            }
            flush()
            return result
        }

        /** Liang-Barsky segment clipping against `[0, maxX] x [0, maxY]`. */
        private fun clipSegmentToBounds(a: Vec2, b: Vec2): Pair<Vec2, Vec2>? {
            val dx = b.x - a.x
            val dy = b.y - a.y
            var t0 = 0.0
            var t1 = 1.0

            fun clipEdge(p: Double, q: Double): Boolean {
                if (p == 0.0) return q >= 0.0
                val r = q / p
                if (p < 0.0) {
                    if (r > t1) return false
                    if (r > t0) t0 = r
                } else {
                    if (r < t0) return false
                    if (r < t1) t1 = r
                }
                return true
            }

            if (!clipEdge(-dx, a.x)) return null
            if (!clipEdge(dx, maxX - a.x)) return null
            if (!clipEdge(-dy, a.y)) return null
            if (!clipEdge(dy, maxY - a.y)) return null

            val p0 = Vec2(
                (a.x + t0 * dx).coerceIn(0.0, maxX),
                (a.y + t0 * dy).coerceIn(0.0, maxY),
            )
            val p1 = Vec2(
                (a.x + t1 * dx).coerceIn(0.0, maxX),
                (a.y + t1 * dy).coerceIn(0.0, maxY),
            )
            return p0 to p1
        }
    }
}
