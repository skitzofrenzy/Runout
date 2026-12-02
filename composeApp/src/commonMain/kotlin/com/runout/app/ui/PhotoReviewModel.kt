package com.runout.app.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import com.runout.engine.math.Vec2
import com.runout.engine.model.TableSpec
import com.runout.engine.vision.DetectedBallCandidate
import com.runout.engine.vision.PerspectiveHomography
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/*
 * The logic of the photo review step that does not need a screen: the edit history, where a tap lands on the table,
 * the zoom and pan of the photo, how big a ball's mark is and where labels go. Everything here is plain data and
 * functions, so it is tested without a UI.
 */

// ---------------------------------------------------------------------------------------------------------------------
// Edit history
// ---------------------------------------------------------------------------------------------------------------------

/** The most entries the review's edit history keeps; the oldest drops off. */
internal const val PHOTO_REVIEW_HISTORY_LIMIT: Int = 50

/**
 * Everything one entry of the edit history puts back: the box, the balls the scan found in it, the balls as the player
 * has them, their numbers and where the player moved them on the table view.
 *
 * @property cornersPx The corners of the box, in image pixels.
 * @property rawDetections The balls on the photo: what was found or added, less what was removed.
 * @property detectedBaseline What the scan found in the box [cornersPx]: [rawDetections] goes back to it on a reset.
 * @property numberOverrides The number the player gave a ball (or pinned it to), by detection id.
 * @property movedBallPositions Where the player dragged a ball on the table view, in table metres, by detection id.
 */
internal data class PhotoReviewSnapshot(
    val cornersPx: List<Vec2>,
    val rawDetections: List<DetectedBallCandidate>,
    val detectedBaseline: List<DetectedBallCandidate>,
    val numberOverrides: Map<Int, Int>,
    val movedBallPositions: Map<Int, Vec2>,
)

/** One edit: [label] says what it did ("removed ball #3"), [before] and [after] are the review either side of it. */
internal data class PhotoReviewEntry(
    val label: String,
    val before: PhotoReviewSnapshot,
    val after: PhotoReviewSnapshot,
)

/**
 * The single edit history of one photo's review, shared by the photo, the table view and the list: [undoable] holds
 * the entries that can be undone (the newest last), [redoable] the ones that were undone (the next to redo last).
 * Recording an edit clears what could be redone; no more than [PHOTO_REVIEW_HISTORY_LIMIT] entries are kept.
 */
internal data class PhotoReviewHistory(
    val undoable: List<PhotoReviewEntry> = emptyList(),
    val redoable: List<PhotoReviewEntry> = emptyList(),
) {
    val canUndo: Boolean get() = undoable.isNotEmpty()
    val canRedo: Boolean get() = redoable.isNotEmpty()

    /** What Undo would take back, in words ("removed ball #3"), or `null` when there is nothing to undo. */
    val undoLabel: String? get() = undoable.lastOrNull()?.label

    /** What Redo would put back again, or `null`. */
    val redoLabel: String? get() = redoable.lastOrNull()?.label

    /** The history with [entry] added; what could be redone is gone. */
    fun record(entry: PhotoReviewEntry): PhotoReviewHistory =
        PhotoReviewHistory(undoable = (undoable + entry).takeLast(PHOTO_REVIEW_HISTORY_LIMIT), redoable = emptyList())

    /** The entry to take back and the history after taking it back, or `null` with nothing to undo. */
    fun undone(): Pair<PhotoReviewEntry, PhotoReviewHistory>? {
        val entry = undoable.lastOrNull() ?: return null
        return entry to PhotoReviewHistory(undoable = undoable.dropLast(1), redoable = redoable + entry)
    }

    /** The entry to put back and the history after putting it back, or `null` with nothing to redo. */
    fun redone(): Pair<PhotoReviewEntry, PhotoReviewHistory>? {
        val entry = redoable.lastOrNull() ?: return null
        return entry to PhotoReviewHistory(undoable = undoable + entry, redoable = redoable.dropLast(1))
    }
}

/**
 * Whether the balls differ from what the scan found in the box: a ball added or removed, a number changed (a ball whose
 * number is not the one the scan gave it) or a ball moved.
 *
 * @param assignedNumberDiffers True when some ball carries a number other than the one the scan gave it.
 */
internal fun photoBallsDifferFromDetected(
    current: PhotoReviewSnapshot,
    assignedNumberDiffers: Boolean,
): Boolean = current.rawDetections != current.detectedBaseline ||
    current.movedBallPositions.isNotEmpty() ||
    assignedNumberDiffers

// ---------------------------------------------------------------------------------------------------------------------
// Words
// ---------------------------------------------------------------------------------------------------------------------

/** A ball in a sentence: "ball #3", "the cue ball". */
internal fun photoBallName(number: Int): String = if (number == 0) "the cue ball" else "ball #$number"

/** A ball as a title: "Ball #3", "Cue ball". */
internal fun photoBallTitle(number: Int): String = if (number == 0) "Cue ball" else "Ball #$number"

/** The words of the status line under the photo strip. */
internal object PhotoReviewMessages {
    const val OUTSIDE_SURFACE: String = "That's outside the playing surface. Tap the cloth inside the cushions."
    const val NO_BALL_ON_CLOTH: String = "No ball found on the cloth there."
    const val BALLS_MOVE_ON_TABLE: String = "Balls move on the table view below. Drag them there."
    const val BOX_CHANGED: String = "The box changed, so the balls were found again. Undo brings back your edits."
    const val RESET_TO_DETECTED: String = "Balls are back to what was detected."
    const val BOX_TWISTED: String =
        "The box is twisted. Drag the corners back to where the cushion front edges cross, or tap Reset corners."

    fun found(numbers: List<Int>): String = when (numbers.size) {
        1 -> "Found ${photoBallName(numbers.single())} here."
        else -> "Found ${numbers.size} balls here (${listNumbers(numbers)})."
    }

    fun addedFromColour(number: Int): String =
        "Added a ball here as #$number from its colour. Tap it if the number is wrong."

    fun addedWithSharedNumber(number: Int): String =
        "Added a ball here as #$number. Another ball is also #$number."

    fun removed(number: Int): String = "Removed ${photoBallName(number)}."

    fun numberChanged(from: Int, to: Int, alsoUsedByAnother: Boolean): String {
        val base = "${photoBallTitle(from)} is now ${if (to == 0) "the cue ball" else "#$to"}."
        return if (alsoUsedByAnother) "$base Another ball is also ${if (to == 0) "the cue ball" else "#$to"}." else base
    }

    fun cleared(count: Int): String =
        if (count == 1) "Cleared 1 ball. Tap the cloth to add balls." else "Cleared $count balls. Tap the cloth to add balls."

    fun undone(label: String): String = "Undone: $label."

    fun redone(label: String): String = "Redone: $label."

    private fun listNumbers(numbers: List<Int>): String = joinWithAnd(numbers.map { if (it == 0) "the cue ball" else "#$it" })

    private fun joinWithAnd(names: List<String>): String = when (names.size) {
        0, 1 -> names.joinToString()
        else -> names.dropLast(1).joinToString(", ") + " and " + names.last()
    }
}

// ---------------------------------------------------------------------------------------------------------------------
// Where a tap lands
// ---------------------------------------------------------------------------------------------------------------------

/** Where on the table a tap on the photo falls. */
internal enum class TapZone {
    /** On the playing surface: a ball can rest there. */
    ON_SURFACE,

    /** Within one ball radius outside the surface: a fingertip on a ball frozen to a cushion lands here. */
    JUST_OUTSIDE,

    /** Further out: the cushion, the rail, a pocket hole or beyond the table. */
    OUTSIDE,
}

/**
 * Where a ball centred at [centre] (table metres) falls against [table]'s playing surface: the cloth between the cushions
 * plus each pocket's mouth up to its fall edge. A centre that is not on it but within [radius] of it is
 * [TapZone.JUST_OUTSIDE].
 */
internal fun classifyTap(table: TableSpec, centre: Vec2, radius: Double): TapZone {
    if (!centre.x.isFinite() || !centre.y.isFinite()) return TapZone.OUTSIDE
    val surface = table.playingSurface
    if (surface.contains(centre, radius)) return TapZone.ON_SURFACE
    val nearest = surface.nearestOnSurface(centre, radius)
    return if (nearest.distanceTo(centre) <= radius) TapZone.JUST_OUTSIDE else TapZone.OUTSIDE
}

/**
 * [desired] kept on [table]'s playing surface and clear of the balls at [others] (centres, table metres), or `null` when
 * the ball would overlap one of them: a ball dragged on the table view stays where it was instead of riding over another.
 */
internal fun placeMovedBall(
    table: TableSpec,
    desired: Vec2,
    radius: Double,
    others: List<Vec2>,
    otherRadius: Double = radius,
): Vec2? {
    val onSurface = table.playingSurface.nearestOnSurface(desired, radius)
    val clearance = radius + otherRadius - MOVED_BALL_CLEARANCE_TOLERANCE_METERS
    return if (others.any { it.distanceTo(onSurface) < clearance }) null else onSurface
}

private const val MOVED_BALL_CLEARANCE_TOLERANCE_METERS = 1e-4

/**
 * How many image pixels one ball radius is where a ball centred at [centre] (table metres) sits: the radius mapped through
 * [homography] across the table and along it, averaged.
 */
internal fun projectedBallRadiusImagePx(homography: PerspectiveHomography, centre: Vec2, radius: Double): Double {
    fun span(dx: Double, dy: Double): Double {
        val a = homography.tableClothToImage(Vec2(centre.x - dx, centre.y - dy))
        val b = homography.tableClothToImage(Vec2(centre.x + dx, centre.y + dy))
        return hypot(b.x - a.x, b.y - a.y) / 2.0
    }
    val across = span(0.0, radius)
    val along = span(radius, 0.0)
    val mean = (across + along) / 2.0
    return if (mean.isFinite()) mean else 0.0
}

// ---------------------------------------------------------------------------------------------------------------------
// Targets
// ---------------------------------------------------------------------------------------------------------------------

/** The radius of the circle (screen dp) a touch must land in to count as being on a corner handle. */
internal const val CORNER_TARGET_RADIUS_DP: Float = 24f

/** The smallest radius (screen dp) of a ball's target. */
internal const val BALL_TARGET_MIN_RADIUS_DP: Float = 24f

/** How far a ball's target reaches beyond the ball's own radius (dp). */
internal const val BALL_TARGET_MARGIN_DP: Float = 8f

/** The radius of a ball's target: `max(24 dp, r + 8 dp)`, with the ball's projected radius [ballRadiusDp] in dp. */
internal fun ballTargetRadiusDp(ballRadiusDp: Float): Float = max(BALL_TARGET_MIN_RADIUS_DP, ballRadiusDp + BALL_TARGET_MARGIN_DP)

/** A ball's place on screen: its [centre] and the radius of its target. */
internal data class BallTarget(val candidateId: Int, val centre: Offset, val targetRadiusPx: Float)

/** The ball whose target holds [point], the nearest centre winning where targets overlap; `null` if none does. */
internal fun ballAt(point: Offset, targets: List<BallTarget>): Int? = targets
    .map { it to hypot(point.x - it.centre.x, point.y - it.centre.y) }
    .filter { (target, distance) -> distance <= target.targetRadiusPx }
    .minByOrNull { (_, distance) -> distance }
    ?.first
    ?.candidateId

/** The index of the corner whose handle target (radius [radiusPx]) holds [point], the nearest winning; `null` if none. */
internal fun cornerAt(point: Offset, corners: List<Offset>, radiusPx: Float): Int? = corners.indices
    .map { it to hypot(point.x - corners[it].x, point.y - corners[it].y) }
    .filter { (_, distance) -> distance <= radiusPx }
    .minByOrNull { (_, distance) -> distance }
    ?.first

/**
 * The speed (px per second) the view pans at while a corner is dragged with the finger at [finger]: zero further than
 * [zonePx] from every edge of [view], growing to [maxSpeedPxPerSecond] at the edge, towards that edge on each axis.
 */
internal fun edgePanVelocity(finger: Offset, view: Size, zonePx: Float, maxSpeedPxPerSecond: Float): Offset {
    fun axis(position: Float, length: Float): Float = when {
        position < zonePx -> -(1f - (position / zonePx).coerceIn(0f, 1f)) * maxSpeedPxPerSecond
        position > length - zonePx -> (1f - ((length - position) / zonePx).coerceIn(0f, 1f)) * maxSpeedPxPerSecond
        else -> 0f
    }
    return Offset(axis(finger.x, view.width), axis(finger.y, view.height))
}

// ---------------------------------------------------------------------------------------------------------------------
// Zoom and pan
// ---------------------------------------------------------------------------------------------------------------------

/** The zoom levels the buttons step through. A pinch can stop anywhere between them. */
internal val PHOTO_ZOOM_STEPS: List<Double> = listOf(1.0, 1.5, 2.0, 3.0, 4.0, 6.0)

internal const val PHOTO_MIN_ZOOM: Double = 1.0
internal const val PHOTO_MAX_ZOOM: Double = 6.0

/** The level one button press away from [zoom]: the next step up or down, or [zoom] when it is at the end. */
internal fun nextZoomStep(zoom: Double, up: Boolean): Double = if (up) {
    PHOTO_ZOOM_STEPS.firstOrNull { it > zoom + 1e-6 } ?: zoom
} else {
    PHOTO_ZOOM_STEPS.lastOrNull { it < zoom - 1e-6 } ?: zoom
}

/**
 * The one mapping between the photo and the view, used for the picture and everything drawn over it. The photo is fitted
 * into the view less [insetPx] on every side, then magnified by [zoom] about the photo point [focusX], [focusY], which
 * stays at the centre of the view. Panning stops when the inset reaches the edge of the view, so a handle on the photo's
 * edge always has its whole target in view.
 */
internal data class PhotoViewTransform(
    val imageWidthPx: Double,
    val imageHeightPx: Double,
    val viewWidthPx: Double,
    val viewHeightPx: Double,
    val insetPx: Double,
    val zoom: Double = 1.0,
    val focusX: Double = imageWidthPx / 2.0,
    val focusY: Double = imageHeightPx / 2.0,
) {
    /** View pixels per photo pixel when the whole photo fits. */
    val fitScale: Double
        get() = max(
            min(
                (viewWidthPx - 2.0 * insetPx) / imageWidthPx.coerceAtLeast(1.0),
                (viewHeightPx - 2.0 * insetPx) / imageHeightPx.coerceAtLeast(1.0),
            ),
            1e-6,
        )

    /** View pixels per photo pixel now. */
    val scale: Double get() = fitScale * zoom

    fun imageToView(p: Vec2): Offset = Offset(
        (viewWidthPx / 2.0 + (p.x - focusX) * scale).toFloat(),
        (viewHeightPx / 2.0 + (p.y - focusY) * scale).toFloat(),
    )

    fun viewToImage(o: Offset): Vec2 = Vec2(
        focusX + (o.x - viewWidthPx / 2.0) / scale,
        focusY + (o.y - viewHeightPx / 2.0) / scale,
    )

    /** The photo's top-left corner in the view. */
    val origin: Offset get() = imageToView(Vec2(0.0, 0.0))

    /** The photo's size in the view. */
    val photoSizeInView: Size get() = Size((imageWidthPx * scale).toFloat(), (imageHeightPx * scale).toFloat())

    /**
     * The transform after a pinch or a drag with two fingers: the photo point under [centroid] ends under `centroid + pan`,
     * and the zoom changes by the factor [zoomChange], kept within `1×` to `6×`.
     */
    fun zoomedAndPanned(centroid: Offset, zoomChange: Double, pan: Offset): PhotoViewTransform {
        val anchor = viewToImage(centroid)
        val newZoom = (zoom * zoomChange).coerceIn(PHOTO_MIN_ZOOM, PHOTO_MAX_ZOOM)
        val newScale = fitScale * newZoom
        return copy(
            zoom = newZoom,
            focusX = anchor.x - (centroid.x + pan.x - viewWidthPx / 2.0) / newScale,
            focusY = anchor.y - (centroid.y + pan.y - viewHeightPx / 2.0) / newScale,
        ).clamped()
    }

    /** The transform at zoom [newZoom] with the photo point under [anchor] staying under it. */
    fun zoomedAround(anchor: Offset, newZoom: Double): PhotoViewTransform =
        zoomedAndPanned(anchor, newZoom / zoom, Offset.Zero)

    /** The transform after the photo is dragged by ([dx], [dy]) view pixels. */
    fun panned(dx: Double, dy: Double): PhotoViewTransform =
        copy(focusX = focusX - dx / scale, focusY = focusY - dy / scale).clamped()

    /** The whole photo in view: zoom `1×`, centred. */
    fun fitted(): PhotoViewTransform = copy(zoom = 1.0, focusX = imageWidthPx / 2.0, focusY = imageHeightPx / 2.0)

    /** [focusX] and [focusY] moved back so the photo and its inset stay over the view (centred on an axis that fits). */
    fun clamped(): PhotoViewTransform {
        val halfW = (viewWidthPx / 2.0 - insetPx) / scale
        val halfH = (viewHeightPx / 2.0 - insetPx) / scale
        val x = if (imageWidthPx <= 2.0 * halfW) imageWidthPx / 2.0 else focusX.coerceIn(halfW, imageWidthPx - halfW)
        val y = if (imageHeightPx <= 2.0 * halfH) imageHeightPx / 2.0 else focusY.coerceIn(halfH, imageHeightPx - halfH)
        return copy(focusX = x, focusY = y)
    }
}

/** The height of the photo view: the photo's aspect at [widthPx] less the inset, plus the inset, at most [maxHeightPx]. */
internal fun photoViewHeightPx(
    widthPx: Int,
    imageWidthPx: Int,
    imageHeightPx: Int,
    insetPx: Int,
    maxHeightPx: Int?,
): Int {
    val aspect = imageWidthPx.toDouble().coerceAtLeast(1.0) / imageHeightPx.toDouble().coerceAtLeast(1.0)
    val natural = ((widthPx - 2 * insetPx) / aspect).toInt() + 2 * insetPx
    return if (maxHeightPx == null) natural else min(natural, maxHeightPx).coerceAtLeast(2 * insetPx + 1)
}

// ---------------------------------------------------------------------------------------------------------------------
// Labels
// ---------------------------------------------------------------------------------------------------------------------

/**
 * Where the pill of a corner's label goes: outside the box on the corner's diagonal, away from the box's centre
 * ([centroid]), its nearest edge [gapPx] from the handle's centre. It moves inside the box, on the same diagonal, when
 * that would leave [view]. The diagonal never runs along a side of the box.
 */
internal fun cornerLabelRect(corner: Offset, centroid: Offset, labelSize: Size, view: Size, gapPx: Float): Rect {
    val diagonal = diagonalAwayFrom(corner, centroid)
    val outside = labelRectOnDiagonal(corner, diagonal, labelSize, gapPx, 1f)
    return if (isInside(outside, view)) outside else labelRectOnDiagonal(corner, diagonal, labelSize, gapPx, -1f)
}

/** The unit vector from [centroid] to [corner]; straight up when they coincide. */
private fun diagonalAwayFrom(corner: Offset, centroid: Offset): Offset =
    directionAwayFrom(corner, centroid) ?: Offset(0f, -1f)

/** The unit vector from [from] to [corner], or `null` when they coincide. */
private fun directionAwayFrom(corner: Offset, from: Offset): Offset? {
    val dx = corner.x - from.x
    val dy = corner.y - from.y
    val length = hypot(dx, dy)
    return if (length < 1e-3f) null else Offset(dx / length, dy / length)
}

/**
 * The pill of a corner's label on the ray from the corner along [diagonal] (a unit vector): [direction] `1` is that way,
 * `-1` the other, and the pill's nearest edge is [gapPx] from the handle's centre. For the corner's own diagonal `1` is
 * outside the box and `-1` inside it.
 */
private fun labelRectOnDiagonal(corner: Offset, diagonal: Offset, labelSize: Size, gapPx: Float, direction: Float): Rect {
    val ux = diagonal.x * direction
    val uy = diagonal.y * direction
    val reach = gapPx + abs(ux) * labelSize.width / 2f + abs(uy) * labelSize.height / 2f
    val centre = Offset(corner.x + ux * reach, corner.y + uy * reach)
    return Rect(
        centre.x - labelSize.width / 2f,
        centre.y - labelSize.height / 2f,
        centre.x + labelSize.width / 2f,
        centre.y + labelSize.height / 2f,
    )
}

/** How many times the corner label's gap it may be pushed out, in turn, to get clear of a ball's mark. */
private val CORNER_LABEL_GAP_STEPS: List<Float> = listOf(1f, 1.6f, 2.2f)

/** The gap, as a share of the usual one, of the spots along a cushion line: the usual gap, then a closer one. */
private val CORNER_LABEL_SIDE_GAP_STEPS: List<Float> = listOf(1f, 0.7f)

/**
 * The pill of each corner's label ([corners] in order, [labelSizes] the pills' sizes): where [cornerLabelRect] puts it,
 * unless that would cover a mark in [obstacles] (each kept [clearancePx] clear) or an earlier label. The label then moves
 * further out along the corner's diagonal, then inside the box on that diagonal, a step at a time, and then beyond the
 * corner along each of its two cushion lines (the sides of the box carried on past the corner, outside the box, at the
 * usual gap and a closer one), to the first spot that is inside [view] and clear of both. The diagonal never runs along a
 * side of the box. When no spot is clear the label goes where [cornerLabelRect] puts it.
 */
internal fun placeCornerLabels(
    corners: List<Offset>,
    labelSizes: List<Size>,
    view: Size,
    gapPx: Float,
    obstacles: List<LabelObstacle>,
    clearancePx: Float,
): List<Rect> {
    if (corners.isEmpty()) return emptyList()
    val centroid = Offset(corners.map { it.x }.average().toFloat(), corners.map { it.y }.average().toFloat())
    val placed = ArrayList<Rect>(corners.size)
    for ((index, corner) in corners.withIndex()) {
        val size = labelSizes[index]
        val diagonal = diagonalAwayFrom(corner, centroid)
        val onDiagonal = CORNER_LABEL_GAP_STEPS.flatMap { step ->
            listOf(1f, -1f).map { direction -> labelRectOnDiagonal(corner, diagonal, size, gapPx * step, direction) }
        }
        // Beyond the corner along each cushion line: away from the neighbouring corner, outside the box.
        val cushionLines = listOf(corners[(index + corners.size - 1) % corners.size], corners[(index + 1) % corners.size])
            .mapNotNull { neighbour -> directionAwayFrom(corner, neighbour) }
        val alongCushions = CORNER_LABEL_SIDE_GAP_STEPS.flatMap { step ->
            cushionLines.map { line -> labelRectOnDiagonal(corner, line, size, gapPx * step, 1f) }
        }
        val candidates = onDiagonal + alongCushions
        val free = candidates.firstOrNull { rect ->
            isInside(rect, view) &&
                placed.none { it.overlaps(rect) } &&
                obstacles.none { rectNearCircle(rect, clearancePx, it.centre, it.radiusPx) }
        }
        placed += free ?: cornerLabelRect(corner, centroid, size, view, gapPx)
    }
    return placed
}

private fun isInside(rect: Rect, view: Size): Boolean =
    rect.left >= 0f && rect.top >= 0f && rect.right <= view.width && rect.bottom <= view.height

/** A round mark on the photo, a ball and the rings around it, that a label has to stay clear of. */
internal data class LabelObstacle(val centre: Offset, val radiusPx: Float)

/**
 * How far the marks of a ball reach from its centre, in pixels: the filled disc (`0.8 r`, at least `3 dp`) or the outline
 * ring with its halo, and the review, duplicate and selection rings when the ball has them. [ballRadiusPx] is the ball's
 * projected radius and [dpPx] is one dp.
 */
internal fun ballMarkReachPx(
    ballRadiusPx: Float,
    dpPx: Float,
    outlines: Boolean,
    flagged: Boolean,
    selected: Boolean,
): Float {
    val body = if (outlines) ballRadiusPx + 2.5f * dpPx else max(ballRadiusPx * 0.8f, 3f * dpPx)
    val flag = if (flagged) ballRadiusPx + 7.75f * dpPx else 0f
    val selection = if (selected) ballRadiusPx + 5f * dpPx else 0f
    return max(body, max(flag, selection))
}

/** Whether [rect], grown by [clearancePx] on every side, meets the circle of radius [radiusPx] around [centre]. */
internal fun rectNearCircle(rect: Rect, clearancePx: Float, centre: Offset, radiusPx: Float): Boolean {
    val nearestX = centre.x.coerceIn(rect.left - clearancePx, rect.right + clearancePx)
    val nearestY = centre.y.coerceIn(rect.top - clearancePx, rect.bottom + clearancePx)
    return hypot(centre.x - nearestX, centre.y - nearestY) <= radiusPx
}

/**
 * Where the side label goes and whether it is drawn at all: inside the box, centred on the middle of the longest side
 * and [inwardPx] in from it. It is not drawn (`null`) when its pill, with [clearancePx] around it, comes near a corner
 * label ([cornerLabels]), a handle's target (each corner of the box, of radius [handleRadiusPx]) or a ball's mark
 * ([balls]).
 */
internal fun sideLabelRect(
    boxCorners: List<Offset>,
    labelSize: Size,
    inwardPx: Float,
    clearancePx: Float,
    cornerLabels: List<Rect>,
    handleRadiusPx: Float,
    balls: List<LabelObstacle> = emptyList(),
): Rect? {
    if (boxCorners.size != 4) return null
    val side = boxCorners.indices.maxByOrNull { i ->
        val a = boxCorners[i]
        val b = boxCorners[(i + 1) % 4]
        hypot(b.x - a.x, b.y - a.y)
    } ?: return null
    val a = boxCorners[side]
    val b = boxCorners[(side + 1) % 4]
    val middle = Offset((a.x + b.x) / 2f, (a.y + b.y) / 2f)
    val centroid = Offset(boxCorners.map { it.x }.average().toFloat(), boxCorners.map { it.y }.average().toFloat())
    val inward = Offset(centroid.x - middle.x, centroid.y - middle.y)
    val length = hypot(inward.x, inward.y).coerceAtLeast(1f)
    val centre = Offset(middle.x + inward.x / length * inwardPx, middle.y + inward.y / length * inwardPx)
    val rect = Rect(
        centre.x - labelSize.width / 2f,
        centre.y - labelSize.height / 2f,
        centre.x + labelSize.width / 2f,
        centre.y + labelSize.height / 2f,
    )
    val grown = Rect(rect.left - clearancePx, rect.top - clearancePx, rect.right + clearancePx, rect.bottom + clearancePx)
    if (cornerLabels.any { it.overlaps(grown) }) return null
    if (boxCorners.any { rectNearCircle(rect, clearancePx, it, handleRadiusPx) }) return null
    if (balls.any { rectNearCircle(rect, clearancePx, it.centre, it.radiusPx) }) return null
    return rect
}

/** The longest side of the box ([boxCorners] in order), in view pixels. */
internal fun longestSideLength(boxCorners: List<Offset>): Float = boxCorners.indices.maxOfOrNull { i ->
    val a = boxCorners[i]
    val b = boxCorners[(i + 1) % boxCorners.size]
    hypot(b.x - a.x, b.y - a.y)
} ?: 0f

/**
 * A number tag next to a ball's outline: where the ring is and how big the tag is. [markRadiusPx] is how far everything
 * drawn around the ball reaches (its review, duplicate and selection rings too), which other tags keep clear of.
 */
internal data class TagAnchor(
    val centre: Offset,
    val ringRadiusPx: Float,
    val tagSize: Size,
    val markRadiusPx: Float = ringRadiusPx,
)

/**
 * The rectangle of each tag in [anchors]: up and to the right of its ring at 45°, [gapPx] clear of it; up-left, down-right,
 * then down-left when that would leave [view], cover a tag already placed, cover a rectangle in [taken] (the corner and
 * side labels), cover another ball's marks, or cover a mark in [obstacles] (the balls that carry no tag of their own).
 * When none is free the first choice is used.
 */
internal fun placeOutlineTags(
    anchors: List<TagAnchor>,
    view: Size,
    gapPx: Float,
    obstacles: List<LabelObstacle> = emptyList(),
    taken: List<Rect> = emptyList(),
): List<Rect> {
    val placed = ArrayList<Rect>(anchors.size)
    val root = sqrt(0.5f)
    for ((index, anchor) in anchors.withIndex()) {
        val reach = anchor.ringRadiusPx + gapPx
        val corner = Offset(anchor.centre.x, anchor.centre.y)
        val w = anchor.tagSize.width
        val h = anchor.tagSize.height
        val options = listOf(
            Offset(corner.x + root * reach, corner.y - root * reach).let { Rect(it.x, it.y - h, it.x + w, it.y) },
            Offset(corner.x - root * reach, corner.y - root * reach).let { Rect(it.x - w, it.y - h, it.x, it.y) },
            Offset(corner.x + root * reach, corner.y + root * reach).let { Rect(it.x, it.y, it.x + w, it.y + h) },
            Offset(corner.x - root * reach, corner.y + root * reach).let { Rect(it.x - w, it.y, it.x, it.y + h) },
        )
        val free = options.firstOrNull { rect ->
            isInside(rect, view) &&
                placed.none { it.overlaps(rect) } &&
                taken.none { it.overlaps(rect) } &&
                obstacles.none { rectNearCircle(rect, 0f, it.centre, it.radiusPx) } &&
                anchors.withIndex().none { (other, ring) ->
                    other != index && rectNearCircle(rect, 0f, ring.centre, ring.markRadiusPx)
                }
        }
        placed += free ?: options.first()
    }
    return placed
}

// ---------------------------------------------------------------------------------------------------------------------
// Numbers
// ---------------------------------------------------------------------------------------------------------------------

/** The numbers that appear more than once in [numbers]. */
internal fun repeatedNumbers(numbers: List<Int>): Set<Int> =
    numbers.groupingBy { it }.eachCount().filterValues { it > 1 }.keys

/** A scan session's memory of what the player has been told once: the hint that balls move on the table view. */
internal object PhotoReviewSession {
    /** True once the player has been told that balls move on the table view, not on the photo. */
    var ballDragHintShown: Boolean = false

    /** Found balls drawn as outlines only; kept for the app session. */
    var outlinesOnly: Boolean by mutableStateOf(false)

    /** Forgets everything, as a new app session does. */
    fun reset() {
        ballDragHintShown = false
        outlinesOnly = false
    }
}
