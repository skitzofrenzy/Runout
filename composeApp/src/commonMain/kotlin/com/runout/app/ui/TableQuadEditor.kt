package com.runout.app.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import com.runout.engine.math.Vec2
import com.runout.engine.model.TableSpec
import com.runout.engine.vision.PerspectiveHomography
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.roundToInt

/** Short names of the four table corners, in the order the corner list is kept: head left, foot left, foot right, head right. */
internal val TABLE_QUAD_CORNER_LABELS: List<String> = listOf("HL", "FL", "FR", "HR")

/** Corner names while the corners are being tapped in: the order they are asked for. */
internal val TABLE_QUAD_TAP_LABELS: List<String> = listOf("1", "2", "3", "4")

private const val TABLE_QUAD_SIDE_LABEL = "along the cushion's front edge"
private const val CORNER_TAP_HIT_RADIUS_PX = 34f
private const val CORNER_DRAG_HIT_RADIUS_PX = 40f

/**
 * What the magnifying loupe follows while something other than a corner is dragged: the position on the canvas,
 * the badge text and the accent colour.
 */
internal data class QuadEditorLoupeTarget(
    val focusCanvasPos: Offset,
    val badge: String,
    val accent: Color,
)

/**
 * The table box on a photo: four draggable corners joined by the box outline, the projected head string, centre
 * line and pocket-mouth ticks, a magnifying loupe while a corner is dragged and, optionally, one-tap placement of
 * the corners.
 *
 * The editor keeps no state of its own. The corners, the corner being dragged and the mode all come from the caller
 * and every change goes back through a callback. A caller that needs more on the same canvas adds it through
 * [drawSceneExtras] (drawn between the corner marks and the handles, and inside the loupe), and handles a tap or a
 * drag that did not start on a corner through [onBackgroundTap] and the `onBackgroundDrag*` callbacks.
 *
 * @param cornersPx The corners in image pixels, `[headLeft, footLeft, footRight, headRight]` (fewer than four while
 * they are being tapped in).
 * @param onCornersChange Receives the whole corner list after a corner is dragged.
 * @param imageWidthPx Width of the photo in pixels; the canvas keeps this aspect ratio.
 * @param imageHeightPx Height of the photo in pixels.
 * @param table The table the box is for; its size gives the projected guide lines.
 * @param gestureKey Restarts the gesture handling when the photo changes.
 * @param image The photo; [drawPlaceholderBackdrop] is drawn instead while there is none.
 * @param activeCornerIndex The corner being dragged, or null.
 * @param onActiveCornerChange Called with the corner a drag started on, and with null when it ends.
 * @param isGeometryInvalid Draws the box in the warning colour.
 * @param cornerNeedsReview Marks a corner (by index) whose position was only estimated.
 * @param cornerLabels Names drawn beside the handles.
 * @param showSideLabel Names what the sides of the box follow, on the longest side.
 * @param tapToPlace When true a tap reports a position through [onTapPlace] and dragging is off.
 * @param onCornerDragStart Called once when a drag starts on a corner.
 * @param onBackgroundTap A tap that was not on a corner (not called in tap-to-place mode); gets the canvas position
 * and the canvas size.
 * @param onBackgroundDragStart A drag that did not start on a corner; gets the start position and the canvas size.
 * @param onBackgroundDrag Movement of such a drag, with the movement in image pixels.
 * @param onBackgroundDragEnd Called when such a drag ends or is cancelled.
 * @param extraLoupeTarget Where the loupe goes when no corner is being dragged, or null for no loupe.
 */
@Composable
internal fun TableQuadEditor(
    cornersPx: List<Vec2>,
    onCornersChange: (List<Vec2>) -> Unit,
    imageWidthPx: Int,
    imageHeightPx: Int,
    table: TableSpec,
    gestureKey: Any,
    modifier: Modifier = Modifier,
    image: ImageBitmap? = null,
    drawPlaceholderBackdrop: (DrawScope.() -> Unit)? = null,
    activeCornerIndex: Int? = null,
    onActiveCornerChange: (Int?) -> Unit = {},
    isGeometryInvalid: Boolean = false,
    cornerNeedsReview: (Int) -> Boolean = { false },
    cornerLabels: List<String> = TABLE_QUAD_CORNER_LABELS,
    showSideLabel: Boolean = false,
    tapToPlace: Boolean = false,
    onTapPlace: (Vec2) -> Unit = {},
    onCornerDragStart: () -> Unit = {},
    onBackgroundTap: (tap: Offset, canvasSize: Size) -> Unit = { _, _ -> },
    onBackgroundDragStart: (start: Offset, canvasSize: Size) -> Unit = { _, _ -> },
    onBackgroundDrag: (change: PointerInputChange, dragImagePx: Vec2) -> Unit = { _, _ -> },
    onBackgroundDragEnd: () -> Unit = {},
    drawSceneExtras: (DrawScope.(toCanvas: (Vec2) -> Offset) -> Unit)? = null,
    extraLoupeTarget: ((toCanvas: (Vec2) -> Offset) -> QuadEditorLoupeTarget?)? = null,
) {
    val frameWidthPx = imageWidthPx.toFloat().coerceAtLeast(1f)
    val frameHeightPx = imageHeightPx.toFloat().coerceAtLeast(1f)
    val frameAspectRatio = frameWidthPx / frameHeightPx

    val textMeasurer = rememberTextMeasurer()
    val density = LocalDensity.current

    val latestCorners by rememberUpdatedState(cornersPx)
    val latestFrameW by rememberUpdatedState(frameWidthPx)
    val latestFrameH by rememberUpdatedState(frameHeightPx)
    val latestTapToPlace by rememberUpdatedState(tapToPlace)
    val latestOnTapPlace by rememberUpdatedState(onTapPlace)
    val latestOnCornersChange by rememberUpdatedState(onCornersChange)
    val latestOnActiveCornerChange by rememberUpdatedState(onActiveCornerChange)
    val latestOnCornerDragStart by rememberUpdatedState(onCornerDragStart)
    val latestOnBackgroundTap by rememberUpdatedState(onBackgroundTap)
    val latestOnBackgroundDragStart by rememberUpdatedState(onBackgroundDragStart)
    val latestOnBackgroundDrag by rememberUpdatedState(onBackgroundDrag)
    val latestOnBackgroundDragEnd by rememberUpdatedState(onBackgroundDragEnd)

    val cornerHomography = remember(cornersPx, table) {
        runCatching {
            PerspectiveHomography.fromTableQuad(cornersPx, table)
        }.getOrNull()
    }

    val tapModifier = Modifier.pointerInput(gestureKey) {
        detectTapGestures { tapOffset ->
            val canvasW = size.width.toFloat().coerceAtLeast(1f)
            val canvasH = size.height.toFloat().coerceAtLeast(1f)
            val scaleX = canvasW / latestFrameW
            val scaleY = canvasH / latestFrameH

            if (latestTapToPlace) {
                latestOnTapPlace(
                    Vec2(
                        x = (tapOffset.x.toDouble() / scaleX.toDouble()).coerceIn(0.0, latestFrameW.toDouble()),
                        y = (tapOffset.y.toDouble() / scaleY.toDouble()).coerceIn(0.0, latestFrameH.toDouble()),
                    ),
                )
                return@detectTapGestures
            }

            val hitCorner = latestCorners.any { c ->
                hypot(tapOffset.x - c.x.toFloat() * scaleX, tapOffset.y - c.y.toFloat() * scaleY) <=
                    CORNER_TAP_HIT_RADIUS_PX
            }
            if (hitCorner) return@detectTapGestures
            latestOnBackgroundTap(tapOffset, Size(canvasW, canvasH))
        }
    }

    val dragModifier = Modifier.pointerInput(gestureKey) {
        var draggedCorner: Int? = null
        var draggedBackground = false
        detectDragGestures(
            onDragStart = { startOffset ->
                if (latestTapToPlace) {
                    draggedCorner = null
                    draggedBackground = false
                    return@detectDragGestures
                }
                val canvasW = size.width.toFloat().coerceAtLeast(1f)
                val canvasH = size.height.toFloat().coerceAtLeast(1f)
                val scaleX = canvasW / latestFrameW
                val scaleY = canvasH / latestFrameH
                val hitCornerIdx = latestCorners.indices
                    .map { idx ->
                        val c = latestCorners[idx]
                        val cx = c.x.toFloat() * scaleX
                        val cy = c.y.toFloat() * scaleY
                        idx to hypot(startOffset.x - cx, startOffset.y - cy)
                    }
                    .filter { (_, dist) -> dist <= CORNER_DRAG_HIT_RADIUS_PX }
                    .minByOrNull { (_, dist) -> dist }
                    ?.first

                if (hitCornerIdx != null) {
                    draggedCorner = hitCornerIdx
                    draggedBackground = false
                    latestOnCornerDragStart()
                    latestOnActiveCornerChange(hitCornerIdx)
                } else {
                    draggedCorner = null
                    draggedBackground = true
                    latestOnActiveCornerChange(null)
                    latestOnBackgroundDragStart(startOffset, Size(canvasW, canvasH))
                }
            },
            onDrag = { change, dragAmount ->
                val canvasW = size.width.toFloat().coerceAtLeast(1f)
                val canvasH = size.height.toFloat().coerceAtLeast(1f)
                val dxImg = dragAmount.x.toDouble() * (latestFrameW.toDouble() / canvasW.toDouble())
                val dyImg = dragAmount.y.toDouble() * (latestFrameH.toDouble() / canvasH.toDouble())
                val idx = draggedCorner
                if (idx != null) {
                    change.consume()
                    val current = latestCorners
                    if (idx in current.indices) {
                        val prev = current[idx]
                        val updatedCorner = Vec2(
                            x = (prev.x + dxImg).coerceIn(0.0, latestFrameW.toDouble()),
                            y = (prev.y + dyImg).coerceIn(0.0, latestFrameH.toDouble()),
                        )
                        val nextList = current.toMutableList()
                        nextList[idx] = updatedCorner
                        latestOnCornersChange(nextList)
                    }
                } else if (draggedBackground) {
                    latestOnBackgroundDrag(change, Vec2(dxImg, dyImg))
                }
            },
            onDragEnd = {
                draggedCorner = null
                draggedBackground = false
                latestOnActiveCornerChange(null)
                latestOnBackgroundDragEnd()
            },
            onDragCancel = {
                draggedCorner = null
                draggedBackground = false
                latestOnActiveCornerChange(null)
                latestOnBackgroundDragEnd()
            },
        )
    }

    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .aspectRatio(frameAspectRatio)
            .clip(RoundedCornerShape(10.dp))
            .then(dragModifier)
            .then(tapModifier),
    ) {
        val scaleX = size.width / frameWidthPx
        val scaleY = size.height / frameHeightPx
        fun toCanvas(imagePt: Vec2): Offset = Offset(
            x = (imagePt.x * scaleX).toFloat(),
            y = (imagePt.y * scaleY).toFloat(),
        )

        val handleLabelSp = with(density) { 10.dp.toSp() }

        fun DrawScope.drawQuadScene() {
            // 1. Backdrop: the photo, or the caller's placeholder when there is none.
            drawRect(color = ViewfinderBackdropColor)
            if (image != null) {
                drawImage(
                    image = image,
                    dstSize = IntSize(
                        width = size.width.roundToInt().coerceAtLeast(1),
                        height = size.height.roundToInt().coerceAtLeast(1),
                    ),
                )
            } else {
                drawPlaceholderBackdrop?.invoke(this)
            }

            // 2. Table surface quadrilateral connecting HL, FL, FR, HR
            if (cornersPx.size == 4) {
                val pts = cornersPx.map(::toCanvas)
                val quadPath = Path().apply {
                    moveTo(pts[0].x, pts[0].y)
                    lineTo(pts[1].x, pts[1].y)
                    lineTo(pts[2].x, pts[2].y)
                    lineTo(pts[3].x, pts[3].y)
                    close()
                }
                drawPath(
                    path = quadPath,
                    color = if (image != null) Color(0x18137547) else Color(0x52137547),
                )
                drawPath(
                    path = quadPath,
                    color = if (isGeometryInvalid) ErrorRedColor else GuideCyanColor,
                    style = Stroke(
                        width = 3.5f,
                        cap = StrokeCap.Round,
                        join = StrokeJoin.Round,
                    ),
                )

                // Until the first corner drag, name what the box's sides follow.
                if (showSideLabel) {
                    drawSideAlignmentLabel(
                        quadCanvasPts = pts,
                        textMeasurer = textMeasurer,
                        fontSizeSp = handleLabelSp,
                    )
                }

                // Project table head string and centre line onto the angled view when valid
                if (cornerHomography != null) {
                    drawProjectedTableGuides(
                        homography = cornerHomography,
                        table = table,
                        toCanvas = ::toCanvas,
                    )
                }

                // Corner marks: short ticks along both cushion noses meeting at each corner
                for (index in pts.indices) {
                    drawCushionCornerMark(
                        corner = pts[index],
                        towardPrevious = pts[(index + 3) % 4],
                        towardNext = pts[(index + 1) % 4],
                        color = if (cornerNeedsReview(index)) WarningAmberColor else Color.White,
                        dashed = cornerNeedsReview(index),
                    )
                }
            } else if (cornersPx.size > 1) {
                // Corners still being tapped in: join the ones placed so far.
                val pts = cornersPx.map(::toCanvas)
                for (index in 0 until pts.size - 1) {
                    drawLine(
                        color = GuideCyanColor,
                        start = pts[index],
                        end = pts[index + 1],
                        strokeWidth = 3f,
                        cap = StrokeCap.Round,
                    )
                }
            }

            // 3. Whatever the caller adds on the photo (it sits under the handles).
            drawSceneExtras?.invoke(this, ::toCanvas)

            // 4. Corner handles
            cornersPx.forEachIndexed { index, cornerPx ->
                val label = cornerLabels.getOrElse(index) { "C$index" }
                val center = toCanvas(cornerPx)
                val isActive = activeCornerIndex == index
                val handleColor = if (isActive) WarningAmberColor else GuideCyanColor
                drawCircle(
                    color = handleColor.copy(alpha = if (isActive) 0.34f else 0.20f),
                    radius = if (isActive) 22f else 17f,
                    center = center,
                )
                drawCircle(
                    color = handleColor,
                    radius = if (isActive) 10f else 8f,
                    center = center,
                )
                drawCircle(
                    color = ViewfinderBackdropColor,
                    radius = 3.5f,
                    center = center,
                )
                val tagLayout = textMeasurer.measure(
                    text = label,
                    style = TextStyle(
                        color = handleColor,
                        fontSize = handleLabelSp,
                        fontWeight = FontWeight.Bold,
                    ),
                )
                val tagX = (center.x + 12f).coerceIn(
                    4f,
                    (size.width - tagLayout.size.width - 4f).coerceAtLeast(4f),
                )
                val tagY = (center.y - tagLayout.size.height - 8f).coerceIn(
                    4f,
                    (size.height - tagLayout.size.height - 4f).coerceAtLeast(4f),
                )
                drawText(
                    textLayoutResult = tagLayout,
                    topLeft = Offset(tagX, tagY),
                )
            }
        }

        drawQuadScene()

        // Floating magnifying glass loupe when dragging a table corner (or whatever the caller drags)
        val loupeTarget: QuadEditorLoupeTarget? = when {
            activeCornerIndex != null && activeCornerIndex in cornersPx.indices -> {
                val label = cornerLabels.getOrElse(activeCornerIndex) { "C$activeCornerIndex" }
                QuadEditorLoupeTarget(
                    toCanvas(cornersPx[activeCornerIndex]),
                    "$label · where cushion edges cross",
                    WarningAmberColor,
                )
            }
            else -> extraLoupeTarget?.invoke(::toCanvas)
        }

        if (loupeTarget != null) {
            val loupeR = minOf(with(density) { 56.dp.toPx() }, size.minDimension * 0.25f)
            val clearance = with(density) { 42.dp.toPx() }
            val loupeCenter = computeLoupeCenter(
                targetCanvasPos = loupeTarget.focusCanvasPos,
                canvasSize = size,
                loupeRadiusPx = loupeR,
                fingerClearancePx = clearance,
            )
            drawPrecisionLoupe(
                focusCanvasPos = loupeTarget.focusCanvasPos,
                loupeCenter = loupeCenter,
                loupeRadiusPx = loupeR,
                zoom = 2.5f,
                accentColor = loupeTarget.accent,
                badgeLabel = loupeTarget.badge,
                showCenterRedDot = true,
                showCrosshair = true,
                textMeasurer = textMeasurer,
                labelFontSp = handleLabelSp,
                drawZoomedScene = { drawQuadScene() },
            )
        }
    }
}

/**
 * Labels the longest side of the box on the photo so the player sees that the sides, not just the
 * corners, are what to line up.
 */
private fun DrawScope.drawSideAlignmentLabel(
    quadCanvasPts: List<Offset>,
    textMeasurer: TextMeasurer,
    fontSizeSp: TextUnit,
) {
    if (quadCanvasPts.size != 4) return
    val side = quadCanvasPts.indices.maxByOrNull { i ->
        val a = quadCanvasPts[i]
        val b = quadCanvasPts[(i + 1) % 4]
        hypot(b.x - a.x, b.y - a.y)
    } ?: return
    val a = quadCanvasPts[side]
    val b = quadCanvasPts[(side + 1) % 4]
    val mid = Offset((a.x + b.x) / 2f, (a.y + b.y) / 2f)
    val centroid = Offset(quadCanvasPts.map { it.x }.average().toFloat(), quadCanvasPts.map { it.y }.average().toFloat())
    val towardInside = Offset(centroid.x - mid.x, centroid.y - mid.y)
    val len = hypot(towardInside.x, towardInside.y).coerceAtLeast(1f)
    val layout = textMeasurer.measure(
        text = TABLE_QUAD_SIDE_LABEL,
        style = TextStyle(color = GuideCyanColor, fontSize = fontSizeSp, fontWeight = FontWeight.SemiBold),
    )
    val pad = 4f
    val anchor = Offset(mid.x + towardInside.x / len * 18f, mid.y + towardInside.y / len * 18f)
    val left = (anchor.x - layout.size.width / 2f)
        .coerceIn(pad, (size.width - layout.size.width - pad).coerceAtLeast(pad))
    val top = (anchor.y - layout.size.height / 2f)
        .coerceIn(pad, (size.height - layout.size.height - pad).coerceAtLeast(pad))
    drawRoundRect(
        color = ViewfinderBackdropColor.copy(alpha = 0.72f),
        topLeft = Offset(left - pad, top - pad / 2f),
        size = Size(layout.size.width + 2 * pad, layout.size.height + pad),
        cornerRadius = CornerRadius(6f, 6f),
    )
    drawText(layout, topLeft = Offset(left, top))
}

/**
 * Draws an L-shaped mark at a table [corner]: two short ticks running along the cushion noses
 * towards the neighbouring corners, so the player can see which two edges the corner joins.
 */
internal fun DrawScope.drawCushionCornerMark(
    corner: Offset,
    towardPrevious: Offset,
    towardNext: Offset,
    color: Color,
    dashed: Boolean,
) {
    val maxTick = 28.dp.toPx()
    for (target in listOf(towardPrevious, towardNext)) {
        val dx = target.x - corner.x
        val dy = target.y - corner.y
        val length = hypot(dx, dy)
        if (length < 1f) continue
        val tick = minOf(maxTick, 0.16f * length)
        drawLine(
            color = color,
            start = corner,
            end = Offset(corner.x + dx / length * tick, corner.y + dy / length * tick),
            strokeWidth = 3.5f,
            cap = StrokeCap.Round,
            pathEffect = if (dashed) PathEffect.dashPathEffect(floatArrayOf(5f, 4f), 0f) else null,
        )
    }
}

internal fun DrawScope.drawProjectedTableGuides(
    homography: PerspectiveHomography,
    table: TableSpec,
    toCanvas: (Vec2) -> Offset,
) {
    fun safeProject(tablePt: Vec2): Offset? {
        val img = homography.tableClothToImage(tablePt)
        if (!img.x.isFinite() || !img.y.isFinite()) return null
        if (abs(img.x) > 1e5 || abs(img.y) > 1e5) return null
        return toCanvas(img)
    }

    val headStart = safeProject(Vec2(table.lengthMeters * 0.25, 0.0))
    val headEnd = safeProject(Vec2(table.lengthMeters * 0.25, table.widthMeters))
    if (headStart != null && headEnd != null) {
        drawLine(
            color = Color(0x66E2E8F0),
            start = headStart,
            end = headEnd,
            strokeWidth = 1.4f,
            pathEffect = PathEffect.dashPathEffect(floatArrayOf(6f, 6f), 0f),
        )
    }

    val sideStart = safeProject(Vec2(table.lengthMeters * 0.5, 0.0))
    val sideEnd = safeProject(Vec2(table.lengthMeters * 0.5, table.widthMeters))
    if (sideStart != null && sideEnd != null) {
        drawLine(
            color = Color(0x44E2E8F0),
            start = sideStart,
            end = sideEnd,
            strokeWidth = 1.2f,
        )
    }

    val footSpot = safeProject(table.footSpot())
    if (footSpot != null) {
        drawCircle(
            color = Color(0x88E2E8F0),
            radius = 3.5f,
            center = footSpot,
        )
    }

    // Pocket mouths: a bright tick at each jaw tip and a thin line across the mouth, so the box can be
    // checked against the cushion ends in the photo.
    val tickHalf = 7.dp.toPx()
    for (pocket in table.pockets) {
        val a = safeProject(pocket.jawTipA) ?: continue
        val b = safeProject(pocket.jawTipB) ?: continue
        drawLine(color = Color(0x99FDE68A), start = a, end = b, strokeWidth = 1.2f)
        val dx = b.x - a.x
        val dy = b.y - a.y
        val length = hypot(dx, dy)
        if (length < 1f) continue
        val nx = -dy / length * tickHalf
        val ny = dx / length * tickHalf
        for (tip in listOf(a, b)) {
            drawLine(
                color = Color(0xFFFDE68A),
                start = Offset(tip.x - nx, tip.y - ny),
                end = Offset(tip.x + nx, tip.y + ny),
                strokeWidth = 3f,
                cap = StrokeCap.Round,
            )
        }
    }
}

/**
 * A small diagram of the table as the photo shows it (the near end at the bottom) with the four corners marked:
 * the ones already placed filled, [nextIndex] highlighted and the rest hollow. The corners are numbered in the
 * order they are asked for: near left, near right, far right, far left.
 */
@Composable
internal fun TapCornerDiagram(
    placedCount: Int,
    nextIndex: Int?,
    modifier: Modifier = Modifier,
) {
    val textMeasurer = rememberTextMeasurer()
    val density = LocalDensity.current
    val labelSp = with(density) { 11.dp.toSp() }
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        // A trapezoid: the far end is narrower, as in a photo taken from one end.
        val corners = listOf(
            Offset(w * 0.12f, h * 0.88f),
            Offset(w * 0.88f, h * 0.88f),
            Offset(w * 0.74f, h * 0.14f),
            Offset(w * 0.26f, h * 0.14f),
        )
        val outline = Path().apply {
            moveTo(corners[0].x, corners[0].y)
            for (i in 1 until corners.size) lineTo(corners[i].x, corners[i].y)
            close()
        }
        drawPath(outline, color = DiagramClothColor)
        drawPath(
            outline,
            color = RunoutColors.TextSecondary,
            style = Stroke(width = 2f, join = StrokeJoin.Round),
        )
        corners.forEachIndexed { index, point ->
            val placed = index < placedCount
            val isNext = index == nextIndex
            val color = when {
                isNext -> WarningAmberColor
                placed -> RunoutColors.SuccessGreen
                else -> RunoutColors.TextSecondary
            }
            if (isNext) {
                drawCircle(color = color.copy(alpha = 0.30f), radius = 17.dp.toPx(), center = point)
            }
            if (placed || isNext) {
                drawCircle(color = color, radius = 9.dp.toPx(), center = point)
            } else {
                drawCircle(color = color, radius = 9.dp.toPx(), center = point, style = Stroke(width = 2f))
            }
            val layout = textMeasurer.measure(
                text = TABLE_QUAD_TAP_LABELS[index],
                style = TextStyle(
                    color = if (placed || isNext) RunoutColors.OnPrimary else RunoutColors.TextSecondary,
                    fontSize = labelSp,
                    fontWeight = FontWeight.Bold,
                ),
            )
            drawText(
                textLayoutResult = layout,
                topLeft = Offset(point.x - layout.size.width / 2f, point.y - layout.size.height / 2f),
            )
        }
    }
}
