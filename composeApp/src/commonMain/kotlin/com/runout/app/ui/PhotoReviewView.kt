package com.runout.app.ui

import androidx.compose.animation.core.animate
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.inset
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.AwaitPointerEventScope
import androidx.compose.ui.input.pointer.PointerEvent
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.testTag
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.runout.engine.math.Vec2
import com.runout.engine.model.TableSpec
import com.runout.engine.vision.PerspectiveHomography
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Test tag of the photo view. */
internal const val PHOTO_REVIEW_VIEW_TAG: String = "photoReviewView"

/** Test tag of the zoom read-out bubble. */
internal const val PHOTO_ZOOM_BUBBLE_TAG: String = "photoZoomBubble"

/** Prefix of the test tag of a found ball's accessibility node (followed by the detection id). */
internal const val PHOTO_BALL_TAG_PREFIX: String = "photoBall"

private const val HOLD_TO_AIM_MS = 400L
private const val REFUSAL_FLASH_MS = 400L
private const val ZOOM_BUBBLE_MS = 1_000L
private const val ZOOM_ANIMATION_MS = 150
private const val EDGE_ZONE_DP = 24f
private const val EDGE_PAN_DP_PER_SECOND = 300f
private const val LOUPE_ZOOM = 2.5f

/** The inset of the dark viewfinder backdrop around the photo at `1×`. */
internal val PHOTO_VIEW_INSET = 12.dp

private val BackdropInk = Color(0xFF0F172A)
private val LightInk = Color(0xFFF1F5F9)

/**
 * A found ball as the photo shows it.
 *
 * @property candidateId The detection it is.
 * @property number The number it carries (`0` is the cue ball).
 * @property centreImagePx Its centre on the photo, in image pixels.
 * @property radiusImagePx The table's ball radius as it is on the photo at that spot, in image pixels.
 * @property color The ball's colour.
 * @property isStripe Whether the ball is a stripe.
 * @property needsReview The scan was not sure of the ball.
 * @property isDuplicate Another ball carries the same number.
 * @property isBlockingDuplicate The duplicate is one that blocks planning (a second cue ball).
 * @property isMoved The player moved the ball on the table view, so it is drawn where the player put it.
 */
internal data class PhotoBallMark(
    val candidateId: Int,
    val number: Int,
    val centreImagePx: Vec2,
    val radiusImagePx: Double,
    val color: Color,
    val isStripe: Boolean,
    val needsReview: Boolean = false,
    val isDuplicate: Boolean = false,
    val isBlockingDuplicate: Boolean = false,
    val isMoved: Boolean = false,
)

/**
 * The zoom and pan of the photo view, kept by whoever shows the view so that going to the next step and back keeps them.
 * Zoom and focus are in photo terms and do not depend on the size of the view.
 */
internal class PhotoViewportState(val imageWidthPx: Int, val imageHeightPx: Int) {
    /** The magnification, `1.0` to `6.0`. */
    var zoom: Double by mutableStateOf(1.0)
        private set

    /** The photo point at the centre of the view, in image pixels. */
    var focusX: Double by mutableStateOf(imageWidthPx / 2.0)
        private set
    var focusY: Double by mutableStateOf(imageHeightPx / 2.0)
        private set

    /** The size of the view and of the inset, as the view last reported them. */
    var viewSize: Size by mutableStateOf(Size.Zero)
    var insetPx: Float by mutableStateOf(0f)

    private var animation: Job? = null

    /** The mapping for a view of [view] pixels. */
    fun transform(view: Size = viewSize, inset: Float = insetPx): PhotoViewTransform = PhotoViewTransform(
        imageWidthPx = imageWidthPx.toDouble(),
        imageHeightPx = imageHeightPx.toDouble(),
        viewWidthPx = view.width.toDouble().coerceAtLeast(1.0),
        viewHeightPx = view.height.toDouble().coerceAtLeast(1.0),
        insetPx = inset.toDouble(),
        zoom = zoom,
        focusX = focusX,
        focusY = focusY,
    ).clamped()

    /** Makes [target] the zoom and pan. */
    fun apply(target: PhotoViewTransform) {
        zoom = target.zoom
        focusX = target.focusX
        focusY = target.focusY
    }

    /** Ends a zoom that is animating, as a touch on the photo does. */
    fun stopAnimation() {
        animation?.cancel()
        animation = null
    }

    /** Goes to [target], over 150 ms unless [instant] (animations are off). */
    fun animateTo(scope: CoroutineScope, target: PhotoViewTransform, instant: Boolean) {
        stopAnimation()
        val start = transform(Size(target.viewWidthPx.toFloat(), target.viewHeightPx.toFloat()), target.insetPx.toFloat())
        if (instant) {
            apply(target)
            return
        }
        animation = scope.launch {
            animate(0f, 1f, animationSpec = tween(ZOOM_ANIMATION_MS)) { fraction, _ ->
                val f = fraction.toDouble()
                apply(
                    target.copy(
                        zoom = start.zoom + (target.zoom - start.zoom) * f,
                        focusX = start.focusX + (target.focusX - start.focusX) * f,
                        focusY = start.focusY + (target.focusY - start.focusY) * f,
                    ).clamped(),
                )
            }
        }
    }

    /** Goes to `1×`, centred. */
    fun fit(scope: CoroutineScope, instant: Boolean) {
        animateTo(scope, transform().fitted(), instant)
    }

    /** One step in or out, around [anchor] (a point of the view). */
    fun step(scope: CoroutineScope, up: Boolean, anchor: Offset, instant: Boolean) {
        val current = transform()
        val next = nextZoomStep(current.zoom, up)
        if (next == current.zoom) return
        animateTo(scope, current.zoomedAround(anchor, next), instant)
    }
}

/** The read-out for a zoom level: `2×`, `2.5×`. */
internal fun formatZoom(zoom: Double): String {
    val tenths = (zoom * 10.0).roundToInt()
    return if (tenths % 10 == 0) "${tenths / 10}×" else "${tenths / 10}.${tenths % 10}×"
}

/** The zoom in words for a screen reader: "2.5 times", "1 time". */
internal fun zoomInWords(zoom: Double): String =
    if (abs(zoom - 1.0) < 1e-6) "1 time" else formatZoom(zoom).removeSuffix("×") + " times"

/** What the player is aiming at while a press is held on the photo. */
private data class AimState(val viewPoint: Offset)

/** A corner being dragged: which, how far the finger is from the handle's centre, and where the finger is. */
private class CornerDrag(val index: Int, val grab: Offset, finger: Offset) {
    var finger: Offset by mutableStateOf(finger)
}

/** A tap that was refused: where, on the view. */
private data class RefusalFlash(val id: Int, val viewPoint: Offset)

/**
 * The photo of the table with the box, the found balls and the corner handles, for the review step.
 *
 * The photo is for detection: the only thing a finger can drag is a corner handle. A tap on a found ball selects it, a
 * tap on empty cloth asks [onTapCloth], a press held for 400 ms aims with the magnifier, a pinch zooms, and a drag pans
 * the photo when it is zoomed in (at `1×` it is left to the screen, which scrolls).
 *
 * @param viewport The zoom and pan.
 * @param photoId Restarts the gestures when the photo changes.
 * @param image The photo, or null (a built-in sample) to draw [drawPlaceholder] instead.
 * @param cornersPx The corners of the box in image pixels, `[headLeft, footLeft, footRight, headRight]`.
 * @param homography The mapping of the box, for the guides drawn on the photo; null when the box is twisted.
 * @param balls The balls the scan found.
 * @param outlinesOnly Draw the balls as outlines: the player's choice. While a corner is dragged they are outlines anyway.
 * @param maxHeightPx The most the view may be tall, or null.
 * @param onTapCloth A tap on empty cloth, at an image point. Returns false when it is refused, which flashes a mark.
 * @param onCornerDragStart A corner's handle was grabbed.
 * @param onCornerMoved A corner was moved to an image point.
 * @param onCornerDragEnd The finger was lifted.
 * @param onCornerDragCancelled A second finger came down: the corners are those at the start of the drag.
 * @param onBallDragAttempt A drag began on a ball, zoomed in or not: balls do not move on the photo.
 * @param onSelectBall A tap on a found ball.
 * @param onRemoveBall The accessibility action that removes a found ball.
 * @param onZoomAction The accessibility actions of the view: `+1` zoom in, `-1` zoom out, `0` fit.
 */
@Composable
internal fun PhotoReviewView(
    viewport: PhotoViewportState,
    photoId: String,
    image: ImageBitmap?,
    cornersPx: List<Vec2>,
    table: TableSpec,
    homography: PerspectiveHomography?,
    balls: List<PhotoBallMark>,
    selectedCandidateId: Int?,
    activeCornerIndex: Int?,
    outlinesOnly: Boolean,
    isGeometryInvalid: Boolean,
    cornerNeedsReview: (Int) -> Boolean,
    showSideLabel: Boolean,
    qualityAcceptable: Boolean,
    maxHeightPx: Int?,
    onTapCloth: (imagePoint: Vec2) -> Boolean,
    onCornerDragStart: (index: Int) -> Unit,
    onCornerMoved: (index: Int, imagePoint: Vec2) -> Unit,
    onCornerDragEnd: () -> Unit,
    onCornerDragCancelled: (startCorners: List<Vec2>) -> Unit,
    onBallDragAttempt: () -> Unit,
    onSelectBall: (candidateId: Int) -> Unit,
    onRemoveBall: (candidateId: Int) -> Unit,
    onZoomAction: (direction: Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val density = LocalDensity.current
    val haptic = LocalHapticFeedback.current
    val reducedMotion = rememberReducedMotion()
    val textMeasurer = rememberTextMeasurer()
    val insetPx = with(density) { PHOTO_VIEW_INSET.toPx() }
    val scope = rememberCoroutineScope()

    val latestCorners by rememberUpdatedState(cornersPx)
    val latestBalls by rememberUpdatedState(balls)
    val latestOnTapCloth by rememberUpdatedState(onTapCloth)
    val latestOnCornerDragStart by rememberUpdatedState(onCornerDragStart)
    val latestOnCornerMoved by rememberUpdatedState(onCornerMoved)
    val latestOnCornerDragEnd by rememberUpdatedState(onCornerDragEnd)
    val latestOnCornerDragCancelled by rememberUpdatedState(onCornerDragCancelled)
    val latestOnBallDragAttempt by rememberUpdatedState(onBallDragAttempt)
    val latestOnSelectBall by rememberUpdatedState(onSelectBall)

    var aim by remember(photoId) { mutableStateOf<AimState?>(null) }
    var cornerDrag by remember(photoId) { mutableStateOf<CornerDrag?>(null) }
    var edgeVelocity by remember(photoId) { mutableStateOf(Offset.Zero) }
    var flash by remember(photoId) { mutableStateOf<RefusalFlash?>(null) }
    var flashCounter by remember(photoId) { mutableStateOf(0) }

    // The read-out bubble: on while the zoom changes and for a second after.
    var bubbleShown by remember(photoId) { mutableStateOf(false) }
    var firstZoomSeen by remember(photoId) { mutableStateOf(false) }
    LaunchedEffect(viewport.zoom) {
        if (!firstZoomSeen) {
            firstZoomSeen = true
            return@LaunchedEffect
        }
        bubbleShown = true
        delay(ZOOM_BUBBLE_MS)
        bubbleShown = false
    }

    LaunchedEffect(flash?.id) {
        if (flash != null) {
            delay(REFUSAL_FLASH_MS)
            flash = null
        }
    }

    // While a corner is held near the edge of the view, the view pans toward that edge and the corner keeps its place
    // under the finger.
    val edgePanning = edgeVelocity != Offset.Zero
    LaunchedEffect(edgePanning, photoId) {
        if (!edgePanning) return@LaunchedEffect
        var last = withFrameNanos { it }
        while (true) {
            val now = withFrameNanos { it }
            val seconds = (now - last) / 1_000_000_000.0
            last = now
            val drag = cornerDrag ?: break
            val velocity = edgeVelocity
            val before = viewport.transform()
            val after = before.panned(-velocity.x * seconds, -velocity.y * seconds)
            viewport.apply(after)
            val target = after.viewToImage(drag.finger + drag.grab)
            latestOnCornerMoved(drag.index, clampImagePoint(target, viewport))
        }
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .layout { measurable, constraints ->
                val width = constraints.maxWidth
                val height = photoViewHeightPx(width, viewport.imageWidthPx, viewport.imageHeightPx, insetPx.roundToInt(), maxHeightPx)
                val placeable = measurable.measure(Constraints.fixed(width, height))
                layout(width, height) { placeable.place(0, 0) }
            }
            .clip(RoundedCornerShape(10.dp))
            .semantics {
                testTag = PHOTO_REVIEW_VIEW_TAG
                contentDescription = "Table photo, " + if (balls.size == 1) "1 ball found" else "${balls.size} balls found"
                stateDescription = "Zoom ${zoomInWords(viewport.zoom)}"
                customActions = listOf(
                    CustomAccessibilityAction("Zoom in") { onZoomAction(1); true },
                    CustomAccessibilityAction("Zoom out") { onZoomAction(-1); true },
                    CustomAccessibilityAction("Fit whole photo") { onZoomAction(0); true },
                )
            },
    ) {
        Canvas(
            modifier = Modifier
                .fillMaxSize()
                .onSizeChanged {
                    viewport.viewSize = Size(it.width.toFloat(), it.height.toFloat())
                    viewport.insetPx = insetPx
                }
                .pointerInput(photoId) {
                    val slop = viewConfiguration.touchSlop
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        viewport.stopAnimation()
                        val view = Size(size.width.toFloat(), size.height.toFloat())
                        val start = viewport.transform(view, insetPx)
                        val cornerViews = latestCorners.map { start.imageToView(it) }
                        val handle = cornerAt(down.position, cornerViews, CORNER_TARGET_RADIUS_DP * density.density)
                        val ballTouched = ballAt(down.position, ballTargets(latestBalls, start, density.density)) != null

                        fun tapAt(point: Offset) {
                            val current = viewport.transform(view, insetPx)
                            val ballId = ballAt(point, ballTargets(latestBalls, current, density.density))
                            if (ballId != null) {
                                latestOnSelectBall(ballId)
                                return
                            }
                            val corners = latestCorners.map { current.imageToView(it) }
                            if (cornerAt(point, corners, CORNER_TARGET_RADIUS_DP * density.density) != null) return
                            if (!latestOnTapCloth(current.viewToImage(point))) {
                                flashCounter += 1
                                flash = RefusalFlash(flashCounter, point)
                            }
                        }

                        var lastEvent: PointerEvent? = null
                        val first = withTimeoutOrNull(HOLD_TO_AIM_MS) {
                            var result: Int? = null
                            while (result == null) {
                                val event = awaitPointerEvent()
                                lastEvent = event
                                val pressed = event.changes.filter { it.pressed }
                                result = when {
                                    pressed.isEmpty() -> PRESS_LIFTED
                                    pressed.size >= 2 -> PRESS_PINCH
                                    (pressed.first().position - down.position).getDistance() > slop -> PRESS_MOVED
                                    else -> null
                                }
                            }
                            result
                        }

                        when (first) {
                            PRESS_LIFTED -> tapAt(down.position)
                            PRESS_PINCH -> pinchUntilUp(viewport, view, insetPx, lastEvent)
                            PRESS_MOVED -> {
                                if (handle != null) {
                                    val grab = cornerViews[handle] - down.position
                                    val startCorners = latestCorners
                                    val drag = CornerDrag(handle, grab, lastEvent?.changes?.firstOrNull()?.position ?: down.position)
                                    cornerDrag = drag
                                    latestOnCornerDragStart(handle)
                                    var cancelled = false
                                    try {
                                        var event: PointerEvent? = lastEvent
                                        while (true) {
                                            val current = event ?: awaitPointerEvent()
                                            event = null
                                            val pressed = current.changes.filter { it.pressed }
                                            if (pressed.isEmpty()) break
                                            if (pressed.size >= 2) {
                                                cancelled = true
                                                latestOnCornerDragCancelled(startCorners)
                                                pinchUntilUp(viewport, view, insetPx, current)
                                                break
                                            }
                                            val finger = pressed.first().position
                                            pressed.first().consume()
                                            drag.finger = finger
                                            val t = viewport.transform(view, insetPx)
                                            latestOnCornerMoved(handle, clampImagePoint(t.viewToImage(finger + grab), viewport))
                                            edgeVelocity = edgePanVelocity(
                                                finger,
                                                view,
                                                EDGE_ZONE_DP * density.density,
                                                EDGE_PAN_DP_PER_SECOND * density.density,
                                            )
                                        }
                                    } finally {
                                        edgeVelocity = Offset.Zero
                                        cornerDrag = null
                                        if (!cancelled) latestOnCornerDragEnd()
                                    }
                                } else if (viewport.zoom > 1.01) {
                                    // Zoomed in the drag pans the photo; the player is told once where balls move.
                                    if (ballTouched) latestOnBallDragAttempt()
                                    var event: PointerEvent? = lastEvent
                                    var previous = down.position
                                    while (true) {
                                        val current = event ?: awaitPointerEvent()
                                        event = null
                                        val pressed = current.changes.filter { it.pressed }
                                        if (pressed.isEmpty()) break
                                        if (pressed.size >= 2) {
                                            pinchUntilUp(viewport, view, insetPx, current)
                                            break
                                        }
                                        val change = pressed.first()
                                        val delta = change.position - previous
                                        previous = change.position
                                        change.consume()
                                        viewport.apply(viewport.transform(view, insetPx).panned(delta.x.toDouble(), delta.y.toDouble()))
                                    }
                                } else if (ballTouched) {
                                    // At 1x the screen scrolls; the player is told once where balls move.
                                    latestOnBallDragAttempt()
                                }
                            }
                            else -> {
                                // Held for 400 ms without moving: aim with the magnifier.
                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                val startPoint = lastEvent?.changes?.firstOrNull { it.pressed }?.position ?: down.position
                                aim = AimState(startPoint)
                                try {
                                    while (true) {
                                        val event = awaitPointerEvent()
                                        val pressed = event.changes.filter { it.pressed }
                                        if (pressed.size >= 2) {
                                            pinchUntilUp(viewport, view, insetPx, event)
                                            break
                                        }
                                        if (pressed.isEmpty()) {
                                            val at = aim?.viewPoint
                                            if (at != null && at.x in 0f..view.width && at.y in 0f..view.height) tapAt(at)
                                            break
                                        }
                                        val change = pressed.first()
                                        change.consume()
                                        val point = change.position
                                        if (point.x !in 0f..view.width || point.y !in 0f..view.height) {
                                            // Sliding out of the view cancels the aim.
                                            break
                                        }
                                        aim = AimState(point)
                                    }
                                } finally {
                                    aim = null
                                }
                            }
                        }
                    }
                },
        ) {
            val t = viewport.transform(size, insetPx)
            val loupe = loupeFor(aim, cornerDrag, activeCornerIndex, t, cornersPx, balls, density.density)
            val scene: DrawScope.() -> Unit = {
                drawPhotoScene(
                    t = t,
                    image = image,
                    cornersPx = cornersPx,
                    table = table,
                    homography = homography,
                    balls = balls,
                    selectedCandidateId = selectedCandidateId,
                    activeCornerIndex = activeCornerIndex,
                    outlines = outlinesOnly || activeCornerIndex != null || cornerDrag != null,
                    isGeometryInvalid = isGeometryInvalid,
                    cornerNeedsReview = cornerNeedsReview,
                    showSideLabel = showSideLabel && !isGeometryInvalid,
                    qualityAcceptable = qualityAcceptable,
                    textMeasurer = textMeasurer,
                )
            }
            scene()
            flash?.let { if (!reducedMotion) drawRefusalMark(it.viewPoint) }
            if (loupe != null) {
                val loupeRadius = min(56.dp.toPx(), size.minDimension * 0.25f)
                val loupeCentre = computeLoupeCenter(
                    targetCanvasPos = loupe.focus,
                    canvasSize = size,
                    loupeRadiusPx = loupeRadius,
                    fingerClearancePx = 42.dp.toPx(),
                )
                drawPrecisionLoupe(
                    focusCanvasPos = loupe.focus,
                    loupeCenter = loupeCentre,
                    loupeRadiusPx = loupeRadius,
                    zoom = LOUPE_ZOOM,
                    accentColor = loupe.accent,
                    badgeLabel = loupe.badge,
                    showCenterRedDot = true,
                    showCrosshair = true,
                    textMeasurer = textMeasurer,
                    labelFontSp = 10.sp,
                    drawZoomedScene = scene,
                )
            }
        }

        // The found balls, for a screen reader: invisible 48 dp nodes where the marks are, with no touch handling.
        Box(modifier = Modifier.fillMaxSize()) {
            val t = viewport.transform()
            val boxPx = with(density) { 48.dp.toPx() }
            balls.forEach { ball ->
                val centre = t.imageToView(ball.centreImagePx)
                Box(
                    modifier = Modifier
                        .offset { IntOffset((centre.x - boxPx / 2f).roundToInt(), (centre.y - boxPx / 2f).roundToInt()) }
                        .size(48.dp)
                        .semantics {
                            testTag = "$PHOTO_BALL_TAG_PREFIX${ball.candidateId}"
                            role = Role.Button
                            contentDescription = ballDescription(ball)
                            onClick(label = "Select") { onSelectBall(ball.candidateId); true }
                            customActions = listOf(CustomAccessibilityAction("Remove") { onRemoveBall(ball.candidateId); true })
                        },
                )
            }
        }

        if (bubbleShown) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .offset(y = 8.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(Color(0xE60F172A))
                    .clearAndSetSemantics { testTag = PHOTO_ZOOM_BUBBLE_TAG },
            ) {
                Text(
                    text = formatZoom(viewport.zoom),
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                    style = MaterialTheme.typography.labelLarge.copy(fontFeatureSettings = "tnum"),
                    color = Color.White,
                )
            }
        }
    }
}

private fun ballDescription(ball: PhotoBallMark): String {
    val parts = buildList {
        add(if (ball.number == 0) "Cue ball" else "Ball ${ball.number}")
        if (ball.isDuplicate) add("duplicate")
        if (ball.needsReview) add("needs review")
    }
    return parts.joinToString(", ")
}

private fun clampImagePoint(point: Vec2, viewport: PhotoViewportState): Vec2 = Vec2(
    point.x.coerceIn(0.0, viewport.imageWidthPx.toDouble()),
    point.y.coerceIn(0.0, viewport.imageHeightPx.toDouble()),
)

private const val PRESS_LIFTED = 1
private const val PRESS_PINCH = 2
private const val PRESS_MOVED = 3

/** The targets of the found balls in the view: their centres, and `max(24 dp, r + 8 dp)` around each. */
private fun ballTargets(balls: List<PhotoBallMark>, t: PhotoViewTransform, density: Float): List<BallTarget> = balls.map { ball ->
    val radiusPx = (ball.radiusImagePx * t.scale).toFloat()
    BallTarget(ball.candidateId, t.imageToView(ball.centreImagePx), ballTargetRadiusDp(radiusPx / density) * density)
}

/** Pinch zooms and two fingers pan, until every finger is up. [first] is the event that showed the second finger. */
private suspend fun AwaitPointerEventScope.pinchUntilUp(
    viewport: PhotoViewportState,
    view: Size,
    insetPx: Float,
    first: PointerEvent?,
) {
    var event: PointerEvent? = first
    while (true) {
        val current = event ?: awaitPointerEvent()
        event = null
        val pressed = current.changes.filter { it.pressed }
        if (pressed.isEmpty()) return
        if (pressed.size >= 2) {
            val zoomChange = current.calculateZoom()
            val pan = current.calculatePan()
            val centroid = current.calculateCentroid(useCurrent = false)
            if (centroid != Offset.Unspecified) {
                viewport.apply(viewport.transform(view, insetPx).zoomedAndPanned(centroid, zoomChange.toDouble(), pan))
            }
            current.changes.forEach { if (it.positionChanged()) it.consume() }
        }
    }
}

private class LoupeFocus(val focus: Offset, val accent: Color, val badge: String)

private fun loupeFor(
    aim: AimState?,
    cornerDrag: CornerDrag?,
    activeCornerIndex: Int?,
    t: PhotoViewTransform,
    cornersPx: List<Vec2>,
    balls: List<PhotoBallMark>,
    density: Float,
): LoupeFocus? {
    val index = cornerDrag?.index ?: activeCornerIndex
    if (index != null && index in cornersPx.indices) {
        val label = TABLE_QUAD_CORNER_LABELS.getOrElse(index) { "C$index" }
        return LoupeFocus(t.imageToView(cornersPx[index]), WarningAmberColor, "$label · where cushion edges cross")
    }
    if (aim != null) {
        val ballId = ballAt(aim.viewPoint, ballTargets(balls, t, density))
        val ball = balls.firstOrNull { it.candidateId == ballId }
        return LoupeFocus(aim.viewPoint, GuideCyanColor, if (ball != null) photoBallTitle(ball.number) else "Add a ball here")
    }
    return null
}

// ---------------------------------------------------------------------------------------------------------------------
// Drawing
// ---------------------------------------------------------------------------------------------------------------------

private fun DrawScope.drawRefusalMark(at: Offset) {
    val radius = 12.dp.toPx()
    val stroke = 2.dp.toPx()
    drawCircle(RunoutColors.DangerCoral, radius, at, style = Stroke(width = stroke))
    val arm = radius * 0.55f
    drawLine(RunoutColors.DangerCoral, Offset(at.x - arm, at.y - arm), Offset(at.x + arm, at.y + arm), strokeWidth = stroke, cap = StrokeCap.Round)
    drawLine(RunoutColors.DangerCoral, Offset(at.x - arm, at.y + arm), Offset(at.x + arm, at.y - arm), strokeWidth = stroke, cap = StrokeCap.Round)
}

private fun DrawScope.drawPhotoScene(
    t: PhotoViewTransform,
    image: ImageBitmap?,
    cornersPx: List<Vec2>,
    table: TableSpec,
    homography: PerspectiveHomography?,
    balls: List<PhotoBallMark>,
    selectedCandidateId: Int?,
    activeCornerIndex: Int?,
    outlines: Boolean,
    isGeometryInvalid: Boolean,
    cornerNeedsReview: (Int) -> Boolean,
    showSideLabel: Boolean,
    qualityAcceptable: Boolean,
    textMeasurer: TextMeasurer,
) {
    val view = size
    drawRect(color = ViewfinderBackdropColor)

    // The photo, or the sample's placeholder, over the backdrop.
    val origin = t.origin
    val photoSize = t.photoSizeInView
    if (image != null) {
        drawImage(
            image = image,
            dstOffset = IntOffset(origin.x.roundToInt(), origin.y.roundToInt()),
            dstSize = IntSize(photoSize.width.roundToInt().coerceAtLeast(1), photoSize.height.roundToInt().coerceAtLeast(1)),
        )
    } else {
        inset(
            left = origin.x,
            top = origin.y,
            right = view.width - origin.x - photoSize.width,
            bottom = view.height - origin.y - photoSize.height,
        ) {
            drawRect(color = ViewfinderBackdropColor.copy(alpha = 1f))
            drawFramingGuideReticle(isAcceptable = qualityAcceptable)
        }
    }

    val corners = cornersPx.map { t.imageToView(it) }
    if (corners.size == 4) {
        val quadPath = Path().apply {
            moveTo(corners[0].x, corners[0].y)
            lineTo(corners[1].x, corners[1].y)
            lineTo(corners[2].x, corners[2].y)
            lineTo(corners[3].x, corners[3].y)
            close()
        }
        drawPath(quadPath, color = if (image != null) Color(0x18137547) else Color(0x52137547))
        drawPath(
            quadPath,
            color = if (isGeometryInvalid) ErrorRedColor else GuideCyanColor,
            style = Stroke(width = 3.5f, cap = StrokeCap.Round, join = StrokeJoin.Round),
        )
        if (homography != null && !isGeometryInvalid) {
            drawProjectedTableGuides(homography = homography, table = table, toCanvas = { t.imageToView(it) })
        }
        for (index in corners.indices) {
            drawCushionCornerMark(
                corner = corners[index],
                towardPrevious = corners[(index + 3) % 4],
                towardNext = corners[(index + 1) % 4],
                color = if (cornerNeedsReview(index)) WarningAmberColor else Color.White,
                dashed = cornerNeedsReview(index),
            )
        }
    }

    // The corner and side labels are placed first, clear of the balls' marks; the number tags then keep clear of them.
    val marks = ballMarkReaches(balls, t, selectedCandidateId, outlines, 1.dp.toPx())
    val ballObstacles = balls.indices.map { LabelObstacle(t.imageToView(balls[it].centreImagePx), marks[it]) }
    val labels = planCornerAndSideLabels(
        corners = corners,
        ballObstacles = ballObstacles,
        activeCornerIndex = activeCornerIndex,
        cornerNeedsReview = cornerNeedsReview,
        showSideLabel = showSideLabel,
        textMeasurer = textMeasurer,
    )
    drawBallMarks(balls, t, selectedCandidateId, outlines, textMeasurer, marks, labels.rects)
    drawHandlesAndLabels(corners = corners, labels = labels, activeCornerIndex = activeCornerIndex, cornerNeedsReview = cornerNeedsReview)
}

/** The distance a label keeps from a ball's marks (dp). */
private const val LABEL_BALL_CLEARANCE_DP = 4f

/** How far each ball's marks reach from its centre, in view pixels: see [ballMarkReachPx]. */
private fun ballMarkReaches(
    balls: List<PhotoBallMark>,
    t: PhotoViewTransform,
    selectedCandidateId: Int?,
    outlines: Boolean,
    dp: Float,
): List<Float> = balls.map { ball ->
    ballMarkReachPx(
        ballRadiusPx = (ball.radiusImagePx * t.scale).toFloat().coerceAtLeast(1f),
        dpPx = dp,
        outlines = outlines,
        flagged = ball.isDuplicate || ball.needsReview,
        selected = ball.candidateId == selectedCandidateId,
    )
}

private fun DrawScope.drawBallMarks(
    balls: List<PhotoBallMark>,
    t: PhotoViewTransform,
    selectedCandidateId: Int?,
    outlines: Boolean,
    textMeasurer: TextMeasurer,
    marks: List<Float>,
    reservedLabels: List<Rect>,
) {
    val dp = 1.dp.toPx()
    val numberStyle = TextStyle(color = Color.White, fontSize = 8.sp, fontWeight = FontWeight.Bold)
    val outlineStyle = numberStyle.copy(
        color = BackdropInk,
        drawStyle = Stroke(width = 2f * dp, join = StrokeJoin.Round),
    )
    val centres = balls.map { t.imageToView(it.centreImagePx) }
    val radii = balls.map { (it.radiusImagePx * t.scale).toFloat().coerceAtLeast(1f) }

    // Rings that say what a ball is: selected, to review, duplicate.
    balls.forEachIndexed { index, ball ->
        val centre = centres[index]
        val r = radii[index]
        if (ball.isDuplicate) {
            val colour = if (ball.isBlockingDuplicate) RunoutColors.DangerCoral else WarningAmberColor
            drawCircle(
                colour,
                r + 7 * dp,
                centre,
                style = Stroke(width = 1.5f * dp, pathEffect = PathEffect.dashPathEffect(floatArrayOf(3 * dp, 2 * dp), 0f)),
            )
        } else if (ball.needsReview) {
            drawCircle(WarningAmberColor, r + 7 * dp, centre, style = Stroke(width = 1.5f * dp))
        }
        if (ball.candidateId == selectedCandidateId) {
            drawCircle(RunoutColors.PrimaryCyan, r + 4 * dp, centre, style = Stroke(width = 2f * dp))
        }
    }

    if (outlines) {
        balls.forEachIndexed { index, ball ->
            val centre = centres[index]
            val ringRadius = radii[index] + 1 * dp
            val halo = if (ball.color.luminance() < DARK_BALL_LUMINANCE) LightInk.copy(alpha = 0.70f) else BackdropInk.copy(alpha = 0.70f)
            val dashEffect = if (ball.isMoved) PathEffect.dashPathEffect(floatArrayOf(2 * dp, 2 * dp), 0f) else null
            drawCircle(halo, ringRadius, centre, style = Stroke(width = 3f * dp, pathEffect = dashEffect))
            if (ball.isStripe) {
                drawCircle(Color.White, ringRadius, centre, style = Stroke(width = 1.5f * dp))
                drawCircle(
                    ball.color,
                    ringRadius,
                    centre,
                    style = Stroke(width = 1.5f * dp, pathEffect = PathEffect.dashPathEffect(floatArrayOf(3 * dp, 3 * dp), 0f)),
                )
            } else {
                drawCircle(ball.color, ringRadius, centre, style = Stroke(width = 1.5f * dp, pathEffect = dashEffect))
            }
        }
        // Number tags beside the rings, set clear of one another, of the other labels and of every ball's marks.
        val numbered = balls.indices.filter { balls[it].number != 0 }
        val layouts = numbered.associateWith { textMeasurer.measure(balls[it].number.toString(), numberStyle) }
        val anchors = numbered.map { index ->
            val layout = layouts.getValue(index)
            TagAnchor(
                centre = centres[index],
                ringRadiusPx = radii[index] + 2 * dp,
                tagSize = Size(layout.size.width + 6 * dp, layout.size.height + 2 * dp),
                markRadiusPx = marks[index],
            )
        }
        // The balls that carry no tag (the cue ball) are not among the anchors, so their marks are obstacles.
        val untagged = balls.indices.filter { balls[it].number == 0 }.map { LabelObstacle(centres[it], marks[it]) }
        val tagRects = placeOutlineTags(anchors, size, gapPx = 2 * dp, obstacles = untagged, taken = reservedLabels)
        numbered.forEachIndexed { position, index ->
            val rect = tagRects[position]
            drawRoundRect(
                color = BackdropInk.copy(alpha = 0.86f),
                topLeft = rect.topLeft,
                size = rect.size,
                cornerRadius = CornerRadius(6 * dp, 6 * dp),
            )
            if (balls[index].isDuplicate) {
                drawRoundRect(
                    color = if (balls[index].isBlockingDuplicate) RunoutColors.DangerCoral else WarningAmberColor,
                    topLeft = rect.topLeft,
                    size = rect.size,
                    cornerRadius = CornerRadius(6 * dp, 6 * dp),
                    style = Stroke(width = 1 * dp),
                )
            }
            drawText(layouts.getValue(index), topLeft = Offset(rect.left + 3 * dp, rect.top + 1 * dp))
        }
        return
    }

    balls.forEachIndexed { index, ball ->
        val centre = centres[index]
        val discRadius = max(radii[index] * 0.8f, 3 * dp)
        if (ball.isStripe) {
            drawCircle(Color(0xFFF8FAFC), discRadius, centre)
            val clipCircle = Path().apply {
                addOval(Rect(center = centre, radius = discRadius))
            }
            clipPath(clipCircle) {
                val bandHalf = discRadius * 0.56f
                drawRect(
                    color = ball.color,
                    topLeft = Offset(centre.x - discRadius, centre.y - bandHalf),
                    size = Size(discRadius * 2f, bandHalf * 2f),
                )
            }
        } else {
            drawCircle(ball.color, discRadius, centre)
        }
        drawCircle(
            color = BackdropInk.copy(alpha = 0.67f),
            radius = discRadius,
            center = centre,
            style = Stroke(
                width = 1 * dp,
                pathEffect = if (ball.isMoved) PathEffect.dashPathEffect(floatArrayOf(2 * dp, 2 * dp), 0f) else null,
            ),
        )
        if (ball.number != 0) {
            val text = ball.number.toString()
            val outlineLayout = textMeasurer.measure(text, outlineStyle)
            val fillLayout = textMeasurer.measure(text, numberStyle)
            val fontPx = 8.sp.toPx()
            val top = centeredDigitTopY(centre.y, fillLayout, fontPx)
            val left = centre.x - fillLayout.size.width / 2f
            drawText(outlineLayout, topLeft = Offset(left, top))
            drawText(fillLayout, topLeft = Offset(left, top))
        }
    }
}

private const val DARK_BALL_LUMINANCE = 0.12f

/** The corner labels and the side label as they are drawn: their text and the pills they sit on. */
private class PhotoLabelPlan(
    val cornerLayouts: List<TextLayoutResult>,
    val cornerRects: List<Rect>,
    val sideLayout: TextLayoutResult?,
    val sideRect: Rect?,
) {
    /** Every pill, for what is placed after them. */
    val rects: List<Rect> get() = cornerRects + listOfNotNull(sideRect)
}

/**
 * Works out where the corner labels and the side label go: on the diagonal outside the box, or inside it, wherever they
 * stay clear of every ball's marks ([ballObstacles]) and of one another. The side label is dropped when no place is free.
 */
private fun DrawScope.planCornerAndSideLabels(
    corners: List<Offset>,
    ballObstacles: List<LabelObstacle>,
    activeCornerIndex: Int?,
    cornerNeedsReview: (Int) -> Boolean,
    showSideLabel: Boolean,
    textMeasurer: TextMeasurer,
): PhotoLabelPlan {
    val dp = 1.dp.toPx()
    val labelStyle = TextStyle(fontSize = 10.sp, fontWeight = FontWeight.Bold)

    val cornerLayouts = corners.indices.map { index ->
        val handleColor = handleColorFor(index, activeCornerIndex, cornerNeedsReview)
        textMeasurer.measure(TABLE_QUAD_CORNER_LABELS.getOrElse(index) { "C$index" }, labelStyle.copy(color = handleColor))
    }
    val cornerRects = placeCornerLabels(
        corners = corners,
        labelSizes = cornerLayouts.map { Size(it.size.width + 8 * dp, it.size.height + 4 * dp) },
        view = size,
        gapPx = 14 * dp,
        obstacles = ballObstacles,
        clearancePx = LABEL_BALL_CLEARANCE_DP * dp,
    )

    // The side label, until the first corner drag.
    var sideLayout: TextLayoutResult? = null
    var sideRect: Rect? = null
    if (showSideLabel && corners.size == 4) {
        val sideLength = longestSideLength(corners)
        val layout = textMeasurer.measure(
            text = "along the cushion's front edge",
            style = TextStyle(color = GuideCyanColor, fontSize = 10.sp, fontWeight = FontWeight.SemiBold),
            constraints = Constraints(maxWidth = max(1f, 0.6f * sideLength - 8 * dp).roundToInt()),
        )
        val pill = Size(layout.size.width + 8 * dp, layout.size.height + 4 * dp)
        sideRect = sideLabelRect(
            boxCorners = corners,
            labelSize = pill,
            inwardPx = 24 * dp,
            clearancePx = 8 * dp,
            cornerLabels = cornerRects,
            handleRadiusPx = CORNER_TARGET_RADIUS_DP * dp,
            balls = ballObstacles,
        )
        sideLayout = layout
    }
    return PhotoLabelPlan(cornerLayouts, cornerRects, sideLayout, sideRect)
}

private fun DrawScope.drawHandlesAndLabels(
    corners: List<Offset>,
    labels: PhotoLabelPlan,
    activeCornerIndex: Int?,
    cornerNeedsReview: (Int) -> Boolean,
) {
    val dp = 1.dp.toPx()

    val sideRect = labels.sideRect
    val sideLayout = labels.sideLayout
    if (sideRect != null && sideLayout != null) {
        drawRoundRect(BackdropInk.copy(alpha = 0.72f), sideRect.topLeft, sideRect.size, CornerRadius(6 * dp, 6 * dp))
        drawText(sideLayout, topLeft = Offset(sideRect.left + 4 * dp, sideRect.top + 2 * dp))
    }

    corners.indices.forEach { index ->
        val rect = labels.cornerRects[index]
        drawRoundRect(BackdropInk.copy(alpha = 0.72f), rect.topLeft, rect.size, CornerRadius(6 * dp, 6 * dp))
        drawText(labels.cornerLayouts[index], topLeft = Offset(rect.left + 4 * dp, rect.top + 2 * dp))
    }

    // Handles: a dot inside a halo.
    corners.forEachIndexed { index, corner ->
        val dragged = activeCornerIndex == index
        val colour = handleColorFor(index, activeCornerIndex, cornerNeedsReview)
        drawCircle(colour.copy(alpha = if (dragged) 0.34f else 0.22f), radius = (if (dragged) 9 else 7) * dp, center = corner)
        drawCircle(colour, radius = (if (dragged) 4 else 3) * dp, center = corner)
        drawCircle(ViewfinderBackdropColor, radius = 1.2f * dp, center = corner)
    }
}

private fun handleColorFor(index: Int, activeCornerIndex: Int?, cornerNeedsReview: (Int) -> Boolean): Color =
    if (activeCornerIndex == index || cornerNeedsReview(index)) WarningAmberColor else GuideCyanColor
