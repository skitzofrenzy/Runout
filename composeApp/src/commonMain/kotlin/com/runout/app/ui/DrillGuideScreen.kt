package com.runout.app.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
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
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.runout.app.camera.CapturedTablePhoto
import com.runout.app.camera.FrameGrabber
import com.runout.app.camera.ImportedPhotoFrame
import com.runout.app.camera.LiveCameraPreview
import com.runout.app.camera.PHOTO_ANALYSIS_FAILED_MESSAGE
import com.runout.app.camera.PhotoCaptureEvaluator
import com.runout.app.camera.SAMPLE_PHOTO_FAILED_MESSAGE
import com.runout.app.camera.SampleCapturedPhotos
import com.runout.app.camera.downscaledToMaxSide
import com.runout.app.camera.logPhotoFailure
import com.runout.app.camera.rememberCameraPermission
import com.runout.app.camera.rememberPlatformPhotoPicker
import com.runout.app.camera.rememberTakePhotoFlow
import com.runout.app.camera.toComposeImageBitmap
import com.runout.app.navigation.DrillGuideAim
import com.runout.app.navigation.DrillGuideSource
import com.runout.app.navigation.DrillGuideStep
import com.runout.app.tools.PracticeDrillSpec
import com.runout.engine.math.Vec2
import com.runout.engine.model.BallSetProfile
import com.runout.engine.model.GameRulesState
import com.runout.engine.model.TableKind
import com.runout.engine.model.TableLayout
import com.runout.engine.model.TableSpec
import com.runout.engine.planner.MultiShotPlanner
import com.runout.engine.vision.ArgbImageFrame
import com.runout.engine.vision.AimSpec
import com.runout.engine.vision.CameraIntrinsicsSpec
import com.runout.engine.vision.OverlayPrimitive
import com.runout.engine.vision.OverlayRequest
import com.runout.engine.vision.OverlayRole
import com.runout.engine.vision.PerspectiveHomography
import com.runout.engine.vision.RawImageTableDetector
import com.runout.engine.vision.TableOverlayProjector
import com.runout.engine.vision.Vec3
import kotlin.coroutines.cancellation.CancellationException
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

// ---------------------------------------------------------------------------------------------------------------------
// What the guide draws
// ---------------------------------------------------------------------------------------------------------------------

/** The four groups of overlay the chip row switches on and off. */
internal enum class GuideLayer(val label: String) {
    BALLS("Balls"),
    AIM("Aim"),
    DIAMONDS("Diamonds"),
    RULER("Ruler"),
}

/** Simple shows the balls and the aim line; Pro starts with everything on. */
internal fun defaultGuideLayers(mode: AppDisplayMode): Set<GuideLayer> = when (mode) {
    AppDisplayMode.SIMPLE -> setOf(GuideLayer.BALLS, GuideLayer.AIM)
    AppDisplayMode.PRO -> GuideLayer.entries.toSet()
}

/** [layers] with [layer] switched on or off. */
internal fun toggledGuideLayers(layers: Set<GuideLayer>, layer: GuideLayer): Set<GuideLayer> =
    if (layer in layers) layers - layer else layers + layer

/** The overlay roles to project for [layers]; the outline of the table box is always part of it. */
internal fun overlayRolesFor(layers: Set<GuideLayer>): Set<OverlayRole> = buildSet {
    add(OverlayRole.TABLE_OUTLINE)
    if (GuideLayer.BALLS in layers) {
        add(OverlayRole.BALL_SPOT)
        add(OverlayRole.CUE_BALL_SPOT)
    }
    if (GuideLayer.AIM in layers) {
        add(OverlayRole.AIM_LINE)
        add(OverlayRole.OBJECT_PATH)
        add(OverlayRole.GHOST_BALL)
        add(OverlayRole.CUE_TARGET_ZONE)
    }
    if (GuideLayer.DIAMONDS in layers) add(OverlayRole.DIAMOND_LINE)
    if (GuideLayer.RULER in layers) add(OverlayRole.RULER)
}

/** The table, balls and shot the guide sets up. */
internal data class DrillGuideTarget(
    val title: String,
    val layout: TableLayout,
    val aim: DrillGuideAim?,
    /** Where the cue ball should finish, drawn as a target zone, when the shot has one. */
    val cueTarget: Vec2? = null,
)

/**
 * The shot a drill is about: the first legal target ball into the pocket it can be played into from the shortest
 * distance. Null on a snooker table, where the ball numbers mean something else, and when no ball can be potted.
 */
internal fun defaultDrillAim(layout: TableLayout, rules: GameRulesState): DrillGuideAim? {
    if (layout.table.kind != TableKind.POOL) return null
    val target = rules.legalTargetBalls(layout).firstOrNull() ?: return null
    val pocketId = MultiShotPlanner.playablePocketsForTarget(layout, target)
        .minByOrNull { id -> layout.table.pocketById(id).mouthCenter.distanceTo(target.position) }
        ?: return null
    return DrillGuideAim(targetBallNumber = target.number, pocketId = pocketId)
}

/**
 * The target of [source], or null when it names a drill that is not in [drills] or the plan has nothing to show.
 * [currentPlan] is the table and shot of the focused step on the Plan tab.
 */
internal fun resolveDrillGuideTarget(
    source: DrillGuideSource,
    drills: List<PracticeDrillSpec>,
    currentPlan: DrillGuideTarget?,
): DrillGuideTarget? = when (source) {
    is DrillGuideSource.Drill -> drills.firstOrNull { it.id == source.drillId }?.let { drill ->
        DrillGuideTarget(
            title = drill.title,
            layout = drill.drillLayout,
            aim = defaultDrillAim(drill.drillLayout, drill.drillRulesState),
        )
    }
    DrillGuideSource.CurrentPlan -> currentPlan
    is DrillGuideSource.Layout -> DrillGuideTarget(title = source.title, layout = source.layout, aim = source.aim)
}

// ---------------------------------------------------------------------------------------------------------------------
// Corners
// ---------------------------------------------------------------------------------------------------------------------

/** What the player is asked to tap, in order, when the corners are tapped in one by one. */
internal val DRILL_GUIDE_TAP_PROMPTS: List<String> = listOf(
    "Tap the corner of the cushions at the near-left pocket",
    "Tap the corner of the cushions at the near-right pocket",
    "Tap the corner of the cushions at the far-right pocket",
    "Tap the corner of the cushions at the far-left pocket",
)

/**
 * Puts four tapped corners (in any order) into the order the table box is kept in, `[headLeft, footLeft, footRight,
 * headRight]`, the way a detected box is: sorted around the photo first, then oriented by the shape of the box.
 */
internal fun orderTappedCorners(taps: List<Vec2>, table: TableSpec): List<Vec2> {
    if (taps.size != 4) return taps
    val byY = taps.sortedBy { it.y }
    val top = byY.take(2).sortedBy { it.x }
    val bottom = byY.drop(2).sortedBy { it.x }
    val clockwiseFromTopLeft = listOf(top[0], top[1], bottom[1], bottom[0])
    return RawImageTableDetector.orientQuadForHomography(clockwiseFromTopLeft, table).first
}

/** The box turned half a turn, so the end taken for the head end becomes the foot end. */
internal fun flippedEnds(corners: List<Vec2>): List<Vec2> =
    if (corners.size != 4) corners else listOf(corners[2], corners[3], corners[0], corners[1])

/** True when the four corners, taken in order, make a quadrilateral that bends the same way at every corner. */
internal fun isConvexQuad(corners: List<Vec2>): Boolean {
    if (corners.size != 4) return false
    var sign = 0
    for (i in 0 until 4) {
        val a = corners[i]
        val b = corners[(i + 1) % 4]
        val c = corners[(i + 2) % 4]
        val cross = (b.x - a.x) * (c.y - b.y) - (b.y - a.y) * (c.x - b.x)
        val s = when {
            cross > 1e-6 -> 1
            cross < -1e-6 -> -1
            else -> return false
        }
        if (sign == 0) sign = s else if (s != sign) return false
    }
    return true
}

/** Shown on the photo step when the camera permission was not given. */
internal const val LIVE_CAMERA_DENIED_MESSAGE =
    "The camera permission wasn't given, so the live view can't open. Take a photo or choose one instead, " +
        "or allow the camera for Runout in the phone's settings."

/** Said under the live view: the guide is fixed to the screen, so a moved phone needs the corners set again. */
internal const val LIVE_GUIDE_HINT =
    "The guide doesn't follow the phone. Rest it on something steady, or drag the corners again."

/** What the detector is given of a live frame: the longer side is brought down to this, like a photo from the phone. */
internal const val LIVE_ANALYSIS_MAX_SIDE_PX = 960

/**
 * Where the guide is: the photo (or the live view), the corners and the tap-in sequence, and which step is showing.
 * Nothing here is saved; [reset] drops the photo and the live view.
 *
 * With the live view on ([isLive]) there is no photo: [photo] stands for the view, its size is the size of the live
 * view in pixels, and [corners] are in view pixels. [freeze] turns the live view into a still photo.
 */
internal class DrillGuideState {
    var step: DrillGuideStep by mutableStateOf(DrillGuideStep.PHOTO)
        private set

    var photo: CapturedTablePhoto? by mutableStateOf(null)
        private set

    /** The picture of the photo for drawing; null on a platform that cannot make one. */
    var image: ImageBitmap? by mutableStateOf(null)
        private set

    /** The box corners in photo pixels, `[headLeft, footLeft, footRight, headRight]`; fewer while being tapped in. */
    var corners: List<Vec2> by mutableStateOf(emptyList())
        private set

    var isTapMode: Boolean by mutableStateOf(false)
        private set

    private var cornersBeforeTap: List<Vec2> = emptyList()

    /** True while the live camera view takes the place of the photo. */
    var isLive: Boolean by mutableStateOf(false)
        private set

    /** True while the corners are locked against changes (live view only). */
    var isLocked: Boolean by mutableStateOf(false)
        private set

    /** True while the player is asked why the camera is needed, before the system asks for the permission. */
    var showCameraRationale: Boolean by mutableStateOf(false)
        private set

    /** What to tell the player about the live view: permission refused, camera unavailable, or a frame problem. */
    var liveMessage: String? by mutableStateOf(null)
        private set

    /** The corner the tap sequence asks for next, or null when the corners are not being tapped in. */
    val nextTapIndex: Int? get() = if (isTapMode) corners.size else null

    val canUndoTap: Boolean get() = isTapMode && corners.isNotEmpty()

    /** The photo is ready: its detected box becomes the corners and the corner step opens. */
    fun photoReady(photo: CapturedTablePhoto, image: ImageBitmap?) {
        this.photo = photo
        this.image = image
        corners = photo.detectedQuadCornersPx
        isTapMode = false
        isLive = false
        isLocked = false
        liveMessage = null
        step = DrillGuideStep.CORNERS
    }

    // -- Live camera ------------------------------------------------------------------------------------------------

    /**
     * The player chose Live camera. With the permission ([permissionGranted]) the live view opens; without it the
     * player is first told why the camera is needed. Does nothing when the live view is already open.
     */
    fun requestLiveCamera(permissionGranted: Boolean) {
        if (isLive || step != DrillGuideStep.PHOTO) return
        liveMessage = null
        if (permissionGranted) startLive() else showCameraRationale = true
    }

    /** The player backed out of the explanation: the guide stays on a photo. */
    fun dismissCameraRationale() {
        showCameraRationale = false
    }

    /** The system answered the permission request: the live view opens, or the guide stays on a photo with a message. */
    fun onCameraPermissionResult(granted: Boolean) {
        showCameraRationale = false
        if (isLive || step != DrillGuideStep.PHOTO) return
        if (granted) {
            liveMessage = null
            startLive()
        } else {
            liveMessage = LIVE_CAMERA_DENIED_MESSAGE
        }
    }

    /**
     * The live view cannot be shown: back to the photo step with [reason] as the message. Works from any step, since
     * the camera can fail after it opened.
     */
    fun liveUnavailable(reason: String) {
        if (!isLive) return
        reset()
        liveMessage = reason
    }

    private fun startLive() {
        photo = null
        image = null
        corners = emptyList()
        cornersBeforeTap = emptyList()
        isLive = true
        isLocked = false
        // The corners are tapped in from the start: there is no detected box on a live view.
        isTapMode = true
        step = DrillGuideStep.CORNERS
    }

    /**
     * The live view is [widthPx] by [heightPx] pixels (and shows [table]). The first size makes the view's stand-in
     * photo; a new size moves the corners along with the view so they stay on the same spot of the picture.
     */
    fun liveViewSized(widthPx: Int, heightPx: Int, table: TableSpec) {
        if (!isLive || widthPx <= 0 || heightPx <= 0) return
        val current = photo
        if (current == null) {
            photo = liveViewPhoto(widthPx, heightPx, table)
            return
        }
        val oldWidth = current.intrinsics.imageWidthPx
        val oldHeight = current.intrinsics.imageHeightPx
        if (oldWidth == widthPx && oldHeight == heightPx) return
        val sx = widthPx.toDouble() / oldWidth
        val sy = heightPx.toDouble() / oldHeight
        photo = current.resizedTo(widthPx, heightPx)
        corners = scaledPoints(corners, sx, sy)
        cornersBeforeTap = scaledPoints(cornersBeforeTap, sx, sy)
    }

    /** Locks the corners against changes, or unlocks them. Only the live view locks. */
    fun lockCorners(locked: Boolean) {
        isLocked = locked && isLive
    }

    /**
     * The table found in a frame of the live view, as a photo of the live view's size ([found] is sized like the
     * view, see [CapturedTablePhoto.resizedTo]): its box becomes the corners. Ignored while the corners are locked.
     */
    fun liveTableFound(found: CapturedTablePhoto) {
        if (!isLive || isLocked || found.detectedQuadCornersPx.size != 4) return
        val view = photo ?: return
        if (found.intrinsics.imageWidthPx != view.intrinsics.imageWidthPx ||
            found.intrinsics.imageHeightPx != view.intrinsics.imageHeightPx
        ) {
            return
        }
        photo = found
        corners = found.detectedQuadCornersPx
        isTapMode = false
    }

    /** Shows [message] to the player, or clears it. */
    fun showLiveMessage(message: String?) {
        liveMessage = message
    }

    /**
     * Turns the live view into a still: [still] is a photo of one frame, [image] its picture. The corners the player
     * set (scaled from the view to the still, as they sit on the same spot of the picture) stay; without four of them
     * the still's own box is used. Opens the guide when the corners can be used and stays on the corners otherwise.
     * True when the live view was open.
     */
    fun freeze(still: CapturedTablePhoto, image: ImageBitmap?, table: TableSpec): Boolean {
        if (!isLive) return false
        val view = photo
        val placed = if (view != null && !isTapMode && corners.size == 4) {
            scaledPoints(
                corners,
                still.intrinsics.imageWidthPx.toDouble() / view.intrinsics.imageWidthPx,
                still.intrinsics.imageHeightPx.toDouble() / view.intrinsics.imageHeightPx,
            )
        } else {
            still.detectedQuadCornersPx
        }
        photo = still
        this.image = image
        corners = placed
        cornersBeforeTap = emptyList()
        isTapMode = false
        isLive = false
        isLocked = false
        liveMessage = null
        step = if (canContinue(table)) DrillGuideStep.GUIDE else DrillGuideStep.CORNERS
        return true
    }

    // -- Corners ----------------------------------------------------------------------------------------------------

    /** The corners after a drag. */
    fun dragCorners(updated: List<Vec2>) {
        if (!isTapMode && !isLocked) corners = updated
    }

    /** Back to the box the detector found (on a photo; the live view finds the table in a frame, see [liveTableFound]). */
    fun findTable() {
        if (isLocked || isLive) return
        val detected = photo?.detectedQuadCornersPx ?: return
        if (detected.size != 4) return
        isTapMode = false
        corners = detected
    }

    /** Starts the tap-in sequence with no corners placed. */
    fun startTapMode() {
        if (photo == null || isTapMode || isLocked) return
        cornersBeforeTap = corners
        corners = emptyList()
        isTapMode = true
    }

    /**
     * Places the next tapped corner at [point]. After the fourth the corners are put in order for [table] and the
     * sequence ends, so the corners can be dragged.
     */
    fun placeTap(point: Vec2, table: TableSpec) {
        if (!isTapMode || isLocked || corners.size >= 4) return
        val placed = corners + point
        if (placed.size == 4) {
            corners = orderTappedCorners(placed, table)
            isTapMode = false
        } else {
            corners = placed
        }
    }

    /** Removes the last tapped corner. */
    fun undoTap() {
        if (canUndoTap && !isLocked) corners = corners.dropLast(1)
    }

    /** Leaves the tap-in sequence and takes back the corners from before it. */
    fun cancelTap() {
        if (!isTapMode) return
        corners = cornersBeforeTap
        isTapMode = false
    }

    /** Turns the box half a turn: the end taken for the head end becomes the foot end. */
    fun flipEnds() {
        if (!isTapMode && !isLocked) corners = flippedEnds(corners)
    }

    /** True when the corners can be used to project the table onto the photo. */
    fun canContinue(table: TableSpec): Boolean {
        val current = photo ?: return false
        return !isTapMode && isConvexQuad(corners) && guideProjection(current, corners, table) != null
    }

    /** Opens the guide when the corners can be used; true when it did. */
    fun next(table: TableSpec): Boolean {
        if (step != DrillGuideStep.CORNERS || !canContinue(table)) return false
        step = DrillGuideStep.GUIDE
        return true
    }

    /** From the guide back to the corners. */
    fun adjustCorners() {
        if (step == DrillGuideStep.GUIDE) step = DrillGuideStep.CORNERS
    }

    /** One step back: guide to corners, corners to photo (which drops the photo). False on the photo step. */
    fun stepBack(): Boolean = when (step) {
        DrillGuideStep.GUIDE -> {
            step = DrillGuideStep.CORNERS
            true
        }
        DrillGuideStep.CORNERS -> {
            reset()
            true
        }
        DrillGuideStep.PHOTO -> false
    }

    /** Forgets the photo (or the live view) and everything set on it, and goes to the photo step. */
    fun reset() {
        photo = null
        image = null
        corners = emptyList()
        cornersBeforeTap = emptyList()
        isTapMode = false
        isLive = false
        isLocked = false
        showCameraRationale = false
        liveMessage = null
        step = DrillGuideStep.PHOTO
    }
}

// ---------------------------------------------------------------------------------------------------------------------
// Live view
// ---------------------------------------------------------------------------------------------------------------------

/** [points] with every x multiplied by [sx] and every y by [sy]. */
internal fun scaledPoints(points: List<Vec2>, sx: Double, sy: Double): List<Vec2> =
    points.map { Vec2(it.x * sx, it.y * sy) }

/**
 * The stand-in photo of a live view that is [widthPx] by [heightPx] pixels: no detection, and a camera of typical
 * field of view (the one a photo gets when its camera could not be fitted). The camera position is worked out from
 * the corners, see [guideProjection].
 */
internal fun liveViewPhoto(widthPx: Int, heightPx: Int, table: TableSpec): CapturedTablePhoto = CapturedTablePhoto(
    id = "live",
    title = "Live camera",
    subtitle = "Live view (${widthPx}×$heightPx)",
    tableSpec = table,
    intrinsics = CameraIntrinsicsSpec(
        focalLengthPx = widthPx.toDouble() * 0.9,
        principalPointPx = Vec2(widthPx * 0.5, heightPx * 0.5),
        imageWidthPx = widthPx,
        imageHeightPx = heightPx,
    ),
    trueCameraPoseMeters = Vec3(-0.5, table.widthMeters * 0.5, 1.65),
    detectedQuadCornersPx = emptyList(),
    rawDetections = emptyList(),
    groundTruthBallPositionsMeters = emptyMap(),
    sharpnessScore = 1.0,
    glareFraction = 0.0,
)

/**
 * This photo for a picture of [widthPx] by [heightPx] pixels instead: the corners, the bed corners and the camera
 * intrinsics move with the picture. The camera position (metres) does not depend on the size of the picture.
 */
internal fun CapturedTablePhoto.resizedTo(widthPx: Int, heightPx: Int): CapturedTablePhoto {
    val sx = widthPx.toDouble() / intrinsics.imageWidthPx
    val sy = heightPx.toDouble() / intrinsics.imageHeightPx
    return copy(
        intrinsics = CameraIntrinsicsSpec(
            focalLengthPx = intrinsics.focalLengthPx * sx,
            principalPointPx = Vec2(intrinsics.principalPointPx.x * sx, intrinsics.principalPointPx.y * sy),
            imageWidthPx = widthPx,
            imageHeightPx = heightPx,
        ),
        detectedQuadCornersPx = scaledPoints(detectedQuadCornersPx, sx, sy),
        bedQuadCornersPx = scaledPoints(bedQuadCornersPx, sx, sy),
        rawDetections = emptyList(),
    )
}

/** One frame of the live view: the frame as the detector sees it, and the photo made from it when that worked. */
internal class LiveFrameAnalysis(
    val frame: ArgbImageFrame,
    /** The table found in [frame], in the pixels of [frame]; null when the detector failed on it. */
    val photo: CapturedTablePhoto?,
)

/**
 * Takes one frame from [grabber], brings it down to [LIVE_ANALYSIS_MAX_SIDE_PX] and looks for the table in it, off
 * the main thread. Null when there is no frame to take yet. The full-size frame is not kept.
 */
internal suspend fun analyzeLiveFrame(
    grabber: FrameGrabber,
    table: TableSpec,
    ballSet: BallSetProfile,
): LiveFrameAnalysis? = withContext(Dispatchers.Default) {
    val grabbed = grabber.grab() ?: return@withContext null
    val frame = grabbed.downscaledToMaxSide(LIVE_ANALYSIS_MAX_SIDE_PX)
    val photo = try {
        PhotoCaptureEvaluator.createCapturedPhotoFromRawFrame(
            id = "live_frame",
            title = "Live camera",
            subtitle = "Live frame (${frame.width}×${frame.height})",
            frame = frame,
            tableSpec = table,
            baseBallSet = ballSet,
        ).photo
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (failure: Exception) {
        null
    }
    LiveFrameAnalysis(frame, photo)
}

// ---------------------------------------------------------------------------------------------------------------------
// Projection
// ---------------------------------------------------------------------------------------------------------------------

/** The table-to-photo mapping for the current corners: the homography of the bed and where the camera is. */
internal class GuideProjection(
    val homography: PerspectiveHomography,
    val cameraPositionMeters: Vec3,
)

/**
 * The projection for [corners] on [photo]. The bed corners the camera was fitted to move by as much as the player
 * moved the matching corner; the fitted camera position is kept while the corners are as detected. Null when the
 * corners cannot be mapped onto [table].
 */
internal fun guideProjection(photo: CapturedTablePhoto, corners: List<Vec2>, table: TableSpec): GuideProjection? {
    if (corners.size != 4) return null
    val detected = photo.detectedQuadCornersPx
    val bed = photo.bedQuadCornersPx
    val bedCorners = if (bed.size == 4 && detected.size == 4) {
        bed.mapIndexed { i, corner -> corner + (corners[i] - detected[i]) }
    } else {
        corners
    }
    val homography = runCatching { PerspectiveHomography.fromTableQuad(bedCorners, table) }.getOrNull()
        ?: return null
    val camera = if (corners == detected && photo.tableSpec == table) {
        photo.trueCameraPoseMeters
    } else {
        homography.estimateCameraPositionMeters(table, photo.intrinsics)
    }
    return GuideProjection(homography, camera)
}

/** The overlay primitives for the guide, with the projection they came from. */
internal class GuideOverlay(
    val projection: GuideProjection,
    val primitives: List<OverlayPrimitive>,
)

/** Projects [target] onto [photo] for the current [corners], drawing only what [layers] switches on. */
internal fun projectGuideOverlay(
    photo: CapturedTablePhoto,
    corners: List<Vec2>,
    target: DrillGuideTarget,
    layers: Set<GuideLayer>,
): GuideOverlay? {
    val table = target.layout.table
    val projection = guideProjection(photo, corners, table) ?: return null
    val aim = target.aim?.let { AimSpec.fromLayout(target.layout, it.targetBallNumber, it.pocketId) }
    val request = OverlayRequest(
        layout = target.layout,
        aim = aim,
        cueTarget = target.cueTarget,
        include = overlayRolesFor(layers),
    )
    val primitives = runCatching {
        TableOverlayProjector.project(
            homography = projection.homography,
            request = request,
            imageWidth = photo.intrinsics.imageWidthPx,
            imageHeight = photo.intrinsics.imageHeightPx,
            cameraPositionMeters = projection.cameraPositionMeters,
        )
    }.getOrNull() ?: return null
    return GuideOverlay(projection, primitives)
}

/**
 * The table position (metres) of a ball whose centre appears at [imagePoint] in the photo, using the camera
 * position to undo the height of the ball centre; the position on the cloth when that cannot be done.
 */
internal fun tablePositionAtImagePoint(
    projection: GuideProjection,
    imagePoint: Vec2,
    ballRadiusMeters: Double,
): Vec2 = runCatching {
    projection.homography.imageToBallCenterMeters(imagePoint, ballRadiusMeters, projection.cameraPositionMeters)
}.getOrElse { projection.homography.imageToTableCloth(imagePoint) }

// ---------------------------------------------------------------------------------------------------------------------
// Zoom and pan
// ---------------------------------------------------------------------------------------------------------------------

private const val MAX_GUIDE_ZOOM = 6.0

/**
 * The one mapping between the photo and the canvas, used for the picture and for everything drawn over it: the
 * photo is fitted into the canvas, then magnified by [zoom] about the photo point [focusX], [focusY] that stays at
 * the centre of the canvas.
 */
internal data class GuideViewTransform(
    val imageWidthPx: Double,
    val imageHeightPx: Double,
    val canvasWidthPx: Double,
    val canvasHeightPx: Double,
    val zoom: Double = 1.0,
    val focusX: Double = imageWidthPx / 2.0,
    val focusY: Double = imageHeightPx / 2.0,
) {
    /** Canvas pixels per photo pixel. */
    val scale: Double
        get() = min(canvasWidthPx / imageWidthPx, canvasHeightPx / imageHeightPx) * zoom

    /** Where the photo's top-left corner lands on the canvas. */
    val originX: Double get() = canvasWidthPx / 2.0 - focusX * scale
    val originY: Double get() = canvasHeightPx / 2.0 - focusY * scale

    fun imageToCanvas(p: Vec2): Offset = Offset(
        (canvasWidthPx / 2.0 + (p.x - focusX) * scale).toFloat(),
        (canvasHeightPx / 2.0 + (p.y - focusY) * scale).toFloat(),
    )

    fun canvasToImage(o: Offset): Vec2 = Vec2(
        focusX + (o.x - canvasWidthPx / 2.0) / scale,
        focusY + (o.y - canvasHeightPx / 2.0) / scale,
    )

    /**
     * The transform after a pinch or drag: the photo point under [centroid] stays under it, moved by [pan], while
     * the magnification changes by [zoomChange]. The view never shows more than the photo, nor leaves it.
     */
    fun zoomedAndPanned(centroid: Offset, zoomChange: Double, pan: Offset): GuideViewTransform {
        val anchor = canvasToImage(centroid)
        val newZoom = (zoom * zoomChange).coerceIn(1.0, MAX_GUIDE_ZOOM)
        val fit = scale / zoom
        val newScale = fit * newZoom
        val newFocusX = anchor.x - (centroid.x + pan.x - canvasWidthPx / 2.0) / newScale
        val newFocusY = anchor.y - (centroid.y + pan.y - canvasHeightPx / 2.0) / newScale
        return copy(zoom = newZoom, focusX = newFocusX, focusY = newFocusY).clamped()
    }

    /** [focusX] and [focusY] moved back so the view stays inside the photo (centred on an axis that fits whole). */
    fun clamped(): GuideViewTransform {
        val halfW = canvasWidthPx / (2.0 * scale)
        val halfH = canvasHeightPx / (2.0 * scale)
        val x = if (2.0 * halfW >= imageWidthPx) imageWidthPx / 2.0 else focusX.coerceIn(halfW, imageWidthPx - halfW)
        val y = if (2.0 * halfH >= imageHeightPx) imageHeightPx / 2.0 else focusY.coerceIn(halfH, imageHeightPx - halfH)
        return copy(focusX = x, focusY = y)
    }
}

/** A distance in metres as `1.24 m`. */
internal fun formatMetres(value: Double): String {
    val cm = (abs(value) * 100.0).roundToInt()
    val sign = if (value < 0.0 && cm != 0) "-" else ""
    return "$sign${cm / 100}.${(cm % 100).toString().padStart(2, '0')} m"
}

// ---------------------------------------------------------------------------------------------------------------------
// Screen
// ---------------------------------------------------------------------------------------------------------------------

private const val GUIDE_TIP =
    "Put each real ball inside its ring. On a low photo the far rail can be a few centimetres off."
private const val PHOTO_TIP = "Stand at one end; get all four corners in view."

private val GuideOutlineColor = Color(0xE6070D17)

private fun DrillGuideStep.headline(): String = when (this) {
    DrillGuideStep.PHOTO -> "Choose a Photo"
    DrillGuideStep.CORNERS -> "Set the Corners"
    DrillGuideStep.GUIDE -> "Place the Balls"
}

/**
 * The drill guide: a photo of the real table, the four corners of its playing surface, and then the drill's balls,
 * aim line, diamond lines and a ruler drawn on the photo so the balls can be placed exactly.
 *
 * The photo stays in memory only and is dropped when the screen leaves composition. [state] holds the step, the
 * photo and the corners; the caller reads [DrillGuideState.step] to decide what Back does.
 */
@Composable
internal fun DrillGuideScreen(
    target: DrillGuideTarget,
    state: DrillGuideState,
    ballSet: BallSetProfile,
    displayMode: AppDisplayMode,
    modifier: Modifier = Modifier,
) {
    DisposableEffect(state) {
        onDispose { state.reset() }
    }
    Column(
        modifier = modifier.fillMaxSize(),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = RunoutSpacing.Margin, vertical = RunoutSpacing.Element),
        ) {
            Text(
                text = "Step ${state.step.stepNumber} of 3 • ${state.step.headline()}",
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.primary,
            )
            Text(
                text = target.title,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (state.isLive && state.step != DrillGuideStep.PHOTO) {
            // One call for both steps, so the camera stays open when the player moves between them.
            DrillGuideLiveStep(target, state, ballSet, displayMode, Modifier.weight(1f))
        } else {
            when (state.step) {
                DrillGuideStep.PHOTO -> DrillGuidePhotoStep(target, state, ballSet, Modifier.weight(1f))
                DrillGuideStep.CORNERS -> DrillGuideCornersStep(target, state, Modifier.weight(1f))
                DrillGuideStep.GUIDE -> DrillGuideOverlayStep(target, state, ballSet, displayMode, Modifier.weight(1f))
            }
        }
    }
}

/** Decodes and analyses a frame off the main thread: the captured photo and a picture of it to draw. */
private suspend fun analyzeGuidePhoto(
    frame: ArgbImageFrame,
    id: String,
    title: String,
    subtitle: String,
    table: TableSpec,
    ballSet: BallSetProfile,
): Pair<CapturedTablePhoto, ImageBitmap?> = withContext(Dispatchers.Default) {
    val bundle = PhotoCaptureEvaluator.createCapturedPhotoFromRawFrame(
        id = id,
        title = title,
        subtitle = subtitle,
        frame = frame,
        tableSpec = table,
        baseBallSet = ballSet,
    )
    bundle.photo to frame.toComposeImageBitmap()
}

@Composable
private fun DrillGuidePhotoStep(
    target: DrillGuideTarget,
    state: DrillGuideState,
    ballSet: BallSetProfile,
    modifier: Modifier = Modifier,
) {
    var pendingImport by remember { mutableStateOf<ImportedPhotoFrame?>(null) }
    var pendingSample by remember { mutableStateOf<CapturedTablePhoto?>(null) }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    val samples = remember {
        SampleCapturedPhotos.allPresets().filter {
            it.sharpnessScore >= PhotoCaptureEvaluator.MIN_SHARPNESS_SCORE &&
                it.glareFraction <= PhotoCaptureEvaluator.MAX_GLARE_FRACTION
        }
    }
    val photoPicker = rememberPlatformPhotoPicker(
        onPhotoImported = { imported ->
            errorMessage = null
            pendingImport = imported
        },
        onError = { message -> errorMessage = message },
    )
    val takePhoto = rememberTakePhotoFlow(launchCamera = photoPicker::launchCamera)
    TakePhotoRationaleDialog(takePhoto)
    val isAnalyzing = pendingImport != null || pendingSample != null
    val cameraPermission = rememberCameraPermission(onResult = state::onCameraPermissionResult)

    if (state.showCameraRationale) {
        AlertDialog(
            onDismissRequest = state::dismissCameraRationale,
            title = { Text("Camera Permission Needed") },
            text = {
                Text(
                    text = "Runout uses the camera to show the guide over your table. Nothing is saved or sent.",
                    style = MaterialTheme.typography.bodyMedium,
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        state.dismissCameraRationale()
                        cameraPermission.request()
                    },
                    modifier = Modifier.defaultMinSize(minHeight = RunoutSpacing.MinTouchTarget),
                ) {
                    Text("Allow camera")
                }
            },
            dismissButton = {
                TextButton(
                    onClick = state::dismissCameraRationale,
                    modifier = Modifier.defaultMinSize(minHeight = RunoutSpacing.MinTouchTarget),
                ) {
                    Text("Not now")
                }
            },
        )
    }

    LaunchedEffect(pendingImport) {
        val imported = pendingImport ?: return@LaunchedEffect
        try {
            val (photo, image) = analyzeGuidePhoto(
                frame = imported.frame,
                id = imported.id,
                title = imported.title,
                subtitle = imported.subtitle,
                table = target.layout.table,
                ballSet = ballSet,
            )
            state.photoReady(photo, image)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            logPhotoFailure("drill guide photo could not be analysed", failure)
            errorMessage = PHOTO_ANALYSIS_FAILED_MESSAGE
        } finally {
            pendingImport = null
        }
    }

    LaunchedEffect(pendingSample) {
        val preset = pendingSample ?: return@LaunchedEffect
        try {
            val (photo, image) = withContext(Dispatchers.Default) {
                val frame = SampleCapturedPhotos.renderPresetAsRawArgbFrame(preset)
                analyzeGuidePhoto(
                    frame = frame,
                    id = "sample_${preset.id}",
                    title = preset.title,
                    subtitle = preset.subtitle,
                    table = preset.tableSpec,
                    ballSet = ballSet,
                )
            }
            state.photoReady(photo, image)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            logPhotoFailure("drill guide sample photo could not be prepared", failure)
            errorMessage = SAMPLE_PHOTO_FAILED_MESSAGE
        } finally {
            pendingSample = null
        }
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = RunoutSpacing.Margin, vertical = RunoutSpacing.Card),
        verticalArrangement = Arrangement.spacedBy(RunoutSpacing.Card),
    ) {
        Button(
            onClick = {
                errorMessage = null
                takePhoto.start()
            },
            enabled = !isAnalyzing && photoPicker.supportsCameraCapture,
            modifier = Modifier
                .fillMaxWidth()
                .height(56.dp),
        ) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                RunoutVectorIcon(
                    icon = RunoutIcon.CAMERA,
                    tint = MaterialTheme.colorScheme.onPrimary,
                    modifier = Modifier.size(22.dp),
                )
                Text(
                    text = "Take photo",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                )
            }
        }
        OutlinedButton(
            onClick = {
                errorMessage = null
                takePhoto.clearDenial()
                photoPicker.launchGallery()
            },
            enabled = !isAnalyzing && photoPicker.supportsGalleryImport,
            modifier = Modifier
                .fillMaxWidth()
                .height(56.dp),
        ) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                RunoutVectorIcon(
                    icon = RunoutIcon.GALLERY,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(22.dp),
                )
                Text(
                    text = "Choose photo",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                )
            }
        }

        OutlinedButton(
            onClick = {
                errorMessage = null
                takePhoto.clearDenial()
                state.requestLiveCamera(permissionGranted = cameraPermission.isGranted)
            },
            enabled = !isAnalyzing,
            modifier = Modifier
                .fillMaxWidth()
                .height(56.dp),
        ) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                RunoutVectorIcon(
                    icon = RunoutIcon.CAMERA,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(22.dp),
                )
                Text(
                    text = "Live camera",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                )
            }
        }

        Text(
            text = PHOTO_TIP,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            text = "A photo is used on this screen only and is dropped when you leave it. The live camera shows " +
                "the guide over what the camera sees; no picture is saved or sent.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        if (isAnalyzing) {
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(12.dp),
                colors = CardDefaults.cardColors(containerColor = RunoutColors.SurfaceMid),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(RunoutSpacing.Margin),
                    horizontalArrangement = Arrangement.spacedBy(RunoutSpacing.Card),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    CircularProgressIndicator(modifier = Modifier.size(24.dp), strokeWidth = 2.5.dp)
                    Text(
                        text = "Analyzing table photo…",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                }
            }
        }

        TakePhotoDeniedCard(
            flow = takePhoto,
            onImport = {
                errorMessage = null
                photoPicker.launchGallery()
            },
        )

        (errorMessage ?: state.liveMessage)?.let { message ->
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(12.dp),
                color = ErrorRedColor.copy(alpha = 0.14f),
                border = BorderStroke(1.dp, ErrorRedColor.copy(alpha = 0.50f)),
            ) {
                Text(
                    text = message,
                    modifier = Modifier.padding(RunoutSpacing.Margin),
                    style = MaterialTheme.typography.bodySmall,
                    color = ErrorRedColor,
                )
            }
        }

        CollapsibleSectionCard(
            title = "No table nearby? Try a built-in sample photo",
            summary = "A rendered table to try the guide on",
            initiallyExpanded = false,
        ) {
            samples.forEach { preset ->
                OutlinedButton(
                    onClick = {
                        errorMessage = null
                        pendingSample = preset
                    },
                    enabled = !isAnalyzing,
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = RunoutSpacing.MinTouchTarget),
                ) {
                    Text(text = preset.title, fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }
}

@Composable
private fun DrillGuideCornersStep(
    target: DrillGuideTarget,
    state: DrillGuideState,
    modifier: Modifier = Modifier,
) {
    val photo = state.photo
    val table = target.layout.table
    var activeCorner by remember { mutableStateOf<Int?>(null) }
    val corners = state.corners
    val isBoxUsable = state.isTapMode || corners.size != 4 ||
        (isConvexQuad(corners) && photo != null && guideProjection(photo, corners, table) != null)
    val cornersToCheck = if (photo == null || state.isTapMode) {
        emptyList()
    } else {
        corners.indices.filter { index ->
            photo.cornersNeedingReview.getOrElse(index) { false } &&
                corners.getOrNull(index) == photo.detectedQuadCornersPx.getOrNull(index)
        }.map { TABLE_QUAD_CORNER_LABELS.getOrElse(it) { "C$it" } }
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = RunoutSpacing.Margin, vertical = RunoutSpacing.Card),
        verticalArrangement = Arrangement.spacedBy(RunoutSpacing.Card),
    ) {
        Text(
            text = "Match the box to the playing surface",
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurface,
        )

        if (state.isTapMode) {
            val nextIndex = state.nextTapIndex ?: 0
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(12.dp),
                color = RunoutColors.SurfaceMid,
                border = BorderStroke(1.dp, RunoutColors.SurfaceHigh),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(RunoutSpacing.Card),
                    horizontalArrangement = Arrangement.spacedBy(RunoutSpacing.Card),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    TapCornerDiagram(
                        placedCount = state.corners.size,
                        nextIndex = state.nextTapIndex,
                        modifier = Modifier.size(width = 104.dp, height = 76.dp),
                    )
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(RunoutSpacing.Micro),
                    ) {
                        Text(
                            text = "Corner ${nextIndex + 1} of 4",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.SemiBold,
                            color = WarningAmberColor,
                        )
                        Text(
                            text = DRILL_GUIDE_TAP_PROMPTS[nextIndex.coerceIn(0, 3)],
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                    }
                }
            }
        } else {
            Text(
                text = "Drag each corner to where two cushion front edges cross. The magnifier shows the spot while you drag.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        if (photo != null) {
            TableQuadEditor(
                cornersPx = corners,
                onCornersChange = state::dragCorners,
                imageWidthPx = photo.intrinsics.imageWidthPx,
                imageHeightPx = photo.intrinsics.imageHeightPx,
                table = table,
                gestureKey = photo.id,
                image = state.image,
                activeCornerIndex = activeCorner,
                onActiveCornerChange = { activeCorner = it },
                isGeometryInvalid = !isBoxUsable,
                cornerNeedsReview = { index ->
                    photo.cornersNeedingReview.getOrElse(index) { false } &&
                        corners.getOrNull(index) == photo.detectedQuadCornersPx.getOrNull(index)
                },
                cornerLabels = if (state.isTapMode) TABLE_QUAD_TAP_LABELS else TABLE_QUAD_CORNER_LABELS,
                showSideLabel = !TableBoxGuideSession.hasDraggedCorner && isBoxUsable && !state.isTapMode,
                tapToPlace = state.isTapMode,
                onTapPlace = { point -> state.placeTap(point, table) },
                onCornerDragStart = { TableBoxGuideSession.hasDraggedCorner = true },
            )
        }

        if (!isBoxUsable) {
            Text(
                text = "The box is twisted. Drag the corners back to where the cushion front edges cross, or tap Find table.",
                style = MaterialTheme.typography.labelSmall,
                color = ErrorRedColor,
            )
        } else if (cornersToCheck.isNotEmpty()) {
            Text(
                text = "Check corners ${cornersToCheck.joinToString(", ")}: a cushion edge was hard to see, " +
                    "so they were estimated from the rail. Line each side up with a cushion's front edge.",
                style = MaterialTheme.typography.labelSmall,
                color = WarningAmberColor,
            )
        }

        if (state.isTapMode) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(RunoutSpacing.Element),
            ) {
                OutlinedButton(
                    onClick = state::undoTap,
                    enabled = state.canUndoTap,
                    modifier = Modifier
                        .weight(1f)
                        .defaultMinSize(minHeight = RunoutSpacing.MinTouchTarget),
                ) {
                    Text("Undo", maxLines = 1)
                }
                OutlinedButton(
                    onClick = state::cancelTap,
                    modifier = Modifier
                        .weight(1f)
                        .defaultMinSize(minHeight = RunoutSpacing.MinTouchTarget),
                ) {
                    Text("Cancel", maxLines = 1)
                }
            }
        } else {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(RunoutSpacing.Element),
            ) {
                OutlinedButton(
                    onClick = state::findTable,
                    modifier = Modifier
                        .weight(1f)
                        .defaultMinSize(minHeight = RunoutSpacing.MinTouchTarget),
                ) {
                    Text("Find table", maxLines = 1)
                }
                OutlinedButton(
                    onClick = state::startTapMode,
                    modifier = Modifier
                        .weight(1f)
                        .defaultMinSize(minHeight = RunoutSpacing.MinTouchTarget),
                ) {
                    Text("Tap corners", maxLines = 1)
                }
            }
            OutlinedButton(
                onClick = state::flipEnds,
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = RunoutSpacing.MinTouchTarget),
            ) {
                Text("Flip ends", maxLines = 1)
            }
            Text(
                text = "The head end is the end you break from, with the foot spot at the other end. " +
                    "If the guide shows the table the wrong way round, flip the ends.",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        TableBoxGuide(
            expanded = !TableBoxGuideSession.collapsed,
            onToggle = { TableBoxGuideSession.collapsed = !TableBoxGuideSession.collapsed },
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(RunoutSpacing.Card),
        ) {
            OutlinedButton(
                onClick = { state.stepBack() },
                modifier = Modifier
                    .weight(1f)
                    .height(52.dp),
            ) {
                Text("Back", fontWeight = FontWeight.SemiBold)
            }
            Button(
                onClick = { state.next(table) },
                enabled = state.canContinue(table),
                modifier = Modifier
                    .weight(2f)
                    .height(52.dp),
            ) {
                Text("Next: Guide", fontWeight = FontWeight.Bold)
            }
        }
    }
}

@Composable
private fun DrillGuideOverlayStep(
    target: DrillGuideTarget,
    state: DrillGuideState,
    ballSet: BallSetProfile,
    displayMode: AppDisplayMode,
    modifier: Modifier = Modifier,
) {
    val photo = state.photo ?: return
    var layers by remember(displayMode) { mutableStateOf(defaultGuideLayers(displayMode)) }
    var measuredImagePoint by remember { mutableStateOf<Vec2?>(null) }
    val corners = state.corners
    val overlay = remember(photo, corners, target, layers) {
        projectGuideOverlay(photo, corners, target, layers)
    }
    val ballRadius = target.layout.balls.firstOrNull()?.radiusMeters ?: ballSet.ballRadiusMeters
    val aim = target.aim

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(RunoutSpacing.Element),
    ) {
        GuideCanvas(
            photoId = photo.id,
            imageWidthPx = photo.intrinsics.imageWidthPx,
            imageHeightPx = photo.intrinsics.imageHeightPx,
            image = state.image,
            overlay = overlay,
            table = target.layout.table,
            layers = layers,
            ballSet = ballSet,
            showRulerLabels = displayMode == AppDisplayMode.PRO,
            measuredImagePoint = measuredImagePoint,
            onMeasure = { point -> if (displayMode == AppDisplayMode.PRO) measuredImagePoint = point },
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
        )

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = RunoutSpacing.Margin),
            verticalArrangement = Arrangement.spacedBy(RunoutSpacing.Element),
        ) {
            GuideLayerChips(
                layers = layers,
                hasAim = aim != null,
                onToggle = { layer -> layers = toggledGuideLayers(layers, layer) },
            )

            if (aim == null) {
                Text(
                    text = "This setup has no shot to aim at, so the aim line and ruler are off.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else {
                Text(
                    text = "Aim: ball ${aim.targetBallNumber} into the ${aim.pocketId.displayName} pocket.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
            }
            val measured = measuredImagePoint
            if (displayMode == AppDisplayMode.PRO && measured != null && overlay != null) {
                val spot = tablePositionAtImagePoint(overlay.projection, measured, ballRadius)
                Text(
                    text = "Tapped spot: ${formatMetres(spot.x)} along the table, ${formatMetres(spot.y)} across, " +
                        "from the head-left corner.",
                    style = MaterialTheme.typography.bodySmall,
                    color = WarningAmberColor,
                )
            } else if (displayMode == AppDisplayMode.PRO) {
                Text(
                    text = "Tap the photo to read a spot's position on the table.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Text(
                text = "$GUIDE_TIP Pinch to zoom.",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            OutlinedButton(
                onClick = state::adjustCorners,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp),
            ) {
                Text("Adjust corners", fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

/**
 * The photo and the overlay on it, drawn through one [GuideViewTransform]; pinch zooms, a drag pans and, in Pro, a
 * tap marks a spot.
 */
@Composable
private fun GuideCanvas(
    photoId: String,
    imageWidthPx: Int,
    imageHeightPx: Int,
    image: ImageBitmap?,
    overlay: GuideOverlay?,
    table: TableSpec,
    layers: Set<GuideLayer>,
    ballSet: BallSetProfile,
    showRulerLabels: Boolean,
    measuredImagePoint: Vec2?,
    onMeasure: (Vec2?) -> Unit,
    modifier: Modifier = Modifier,
) {
    val textMeasurer = rememberTextMeasurer()
    val imageW = imageWidthPx.toDouble().coerceAtLeast(1.0)
    val imageH = imageHeightPx.toDouble().coerceAtLeast(1.0)
    var zoom by remember(photoId) { mutableFloatStateOf(1f) }
    var focus by remember(photoId) { mutableStateOf(Vec2(imageW / 2.0, imageH / 2.0)) }

    fun transformFor(size: IntSize): GuideViewTransform = GuideViewTransform(
        imageWidthPx = imageW,
        imageHeightPx = imageH,
        canvasWidthPx = size.width.toDouble().coerceAtLeast(1.0),
        canvasHeightPx = size.height.toDouble().coerceAtLeast(1.0),
        zoom = zoom.toDouble(),
        focusX = focus.x,
        focusY = focus.y,
    ).clamped()

    Canvas(
        modifier = modifier
            .clipToBounds()
            .semantics { contentDescription = "Photo of the table with the drill drawn on it" }
            .pointerInput(photoId) {
                detectTransformGestures { centroid, pan, gestureZoom, _ ->
                    val next = transformFor(size).zoomedAndPanned(centroid, gestureZoom.toDouble(), pan)
                    zoom = next.zoom.toFloat()
                    focus = Vec2(next.focusX, next.focusY)
                }
            }
            .pointerInput(photoId) {
                detectTapGestures { tap ->
                    onMeasure(transformFor(size).canvasToImage(tap))
                }
            },
    ) {
        val t = transformFor(IntSize(size.width.roundToInt(), size.height.roundToInt()))
        drawRect(color = ViewfinderBackdropColor)
        if (image != null) {
            withTransform({
                translate(left = t.originX.toFloat(), top = t.originY.toFloat())
                scale(scaleX = t.scale.toFloat(), scaleY = t.scale.toFloat(), pivot = Offset.Zero)
            }) {
                drawImage(
                    image = image,
                    dstSize = IntSize(imageW.roundToInt().coerceAtLeast(1), imageH.roundToInt().coerceAtLeast(1)),
                )
            }
        }
        if (overlay != null) {
            if (GuideLayer.DIAMONDS in layers) {
                drawTableMarkers(overlay.projection.homography, table, t)
            }
            drawGuideOverlay(overlay.primitives, t, ballSet, textMeasurer, showRulerLabels)
        }
        measuredImagePoint?.let { point ->
            val c = t.imageToCanvas(point)
            val arm = 10.dp.toPx()
            for (width in listOf(4.dp.toPx() to GuideOutlineColor, 2.dp.toPx() to WarningAmberColor)) {
                drawLine(width.second, Offset(c.x - arm, c.y), Offset(c.x + arm, c.y), strokeWidth = width.first, cap = StrokeCap.Round)
                drawLine(width.second, Offset(c.x, c.y - arm), Offset(c.x, c.y + arm), strokeWidth = width.first, cap = StrokeCap.Round)
            }
        }
    }
}

/** The chip row that switches the four groups of overlay on and off. */
@Composable
private fun GuideLayerChips(
    layers: Set<GuideLayer>,
    hasAim: Boolean,
    onToggle: (GuideLayer) -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(RunoutSpacing.Element),
    ) {
        GuideLayer.entries.forEach { layer ->
            FilterChip(
                selected = layer in layers,
                onClick = { onToggle(layer) },
                enabled = hasAim || (layer != GuideLayer.AIM && layer != GuideLayer.RULER),
                modifier = Modifier.defaultMinSize(minHeight = RunoutSpacing.MinTouchTarget),
                label = { Text(layer.label) },
            )
        }
    }
}

// ---------------------------------------------------------------------------------------------------------------------
// Live camera
// ---------------------------------------------------------------------------------------------------------------------

private const val LIVE_NO_FRAME_MESSAGE = "The camera picture isn't ready yet. Wait a moment and try again."
private const val LIVE_TABLE_NOT_FOUND_MESSAGE =
    "The table couldn't be found in this view. Drag the corners to it instead."
private const val LIVE_FRAME_FAILED_MESSAGE = "The camera picture couldn't be read. Try again."

/** A corner is picked up when a drag starts within this distance of it. */
private val LiveCornerGrabRadius = 40.dp

/**
 * Steps 2 and 3 on the live camera view. The view is pinned to the screen: the guide is drawn in view pixels over
 * the picture and is not tracked, so it stays where it was put when the phone moves. Corners are set by tapping them
 * in or by dragging them (on both steps, unless locked); Find table reads one frame; Freeze makes that frame a still
 * photo and carries on in photo mode.
 */
@Composable
private fun DrillGuideLiveStep(
    target: DrillGuideTarget,
    state: DrillGuideState,
    ballSet: BallSetProfile,
    displayMode: AppDisplayMode,
    modifier: Modifier = Modifier,
) {
    val table = target.layout.table
    val scope = rememberCoroutineScope()
    var grabber by remember { mutableStateOf<FrameGrabber?>(null) }
    var isWorking by remember { mutableStateOf(false) }
    var layers by remember(displayMode) { mutableStateOf(defaultGuideLayers(displayMode)) }
    val isGuide = state.step == DrillGuideStep.GUIDE
    val aim = target.aim
    val locked = state.isLocked

    /** Takes one frame off the live view and hands its analysis to [onAnalysis]; nothing is kept of the frame after. */
    fun withLiveFrame(onAnalysis: suspend (LiveFrameAnalysis) -> Unit) {
        val source = grabber
        if (isWorking) return
        if (source == null) {
            state.showLiveMessage(LIVE_NO_FRAME_MESSAGE)
            return
        }
        isWorking = true
        state.showLiveMessage(null)
        scope.launch {
            try {
                val analysis = analyzeLiveFrame(source, table, ballSet)
                if (analysis == null) state.showLiveMessage(LIVE_NO_FRAME_MESSAGE) else onAnalysis(analysis)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                state.showLiveMessage(LIVE_FRAME_FAILED_MESSAGE)
            } finally {
                isWorking = false
            }
        }
    }

    fun findTableInView() = withLiveFrame { analysis ->
        val found = analysis.photo
        val view = state.photo
        if (found == null || view == null) {
            state.showLiveMessage(LIVE_TABLE_NOT_FOUND_MESSAGE)
        } else {
            state.liveTableFound(found.resizedTo(view.intrinsics.imageWidthPx, view.intrinsics.imageHeightPx))
        }
    }

    fun freezeView() = withLiveFrame { analysis ->
        val still = analysis.photo ?: liveViewPhoto(analysis.frame.width, analysis.frame.height, table)
        val image = withContext(Dispatchers.Default) { analysis.frame.toComposeImageBitmap() }
        state.freeze(still, image, table)
    }

    Column(modifier = modifier.fillMaxSize()) {
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .clipToBounds()
                .onSizeChanged { size -> state.liveViewSized(size.width, size.height, table) },
        ) {
            LiveCameraPreview(
                modifier = Modifier.fillMaxSize(),
                onFrameGrabber = { grabber = it },
                onUnavailable = state::liveUnavailable,
            )
            LiveGuideLayer(
                state = state,
                target = target,
                ballSet = ballSet,
                layers = layers,
                showRulerLabels = displayMode == AppDisplayMode.PRO,
                modifier = Modifier.fillMaxSize(),
            )
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 300.dp)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = RunoutSpacing.Margin, vertical = RunoutSpacing.Element),
            verticalArrangement = Arrangement.spacedBy(RunoutSpacing.Element),
        ) {
            if (isGuide) {
                GuideLayerChips(
                    layers = layers,
                    hasAim = aim != null,
                    onToggle = { layer -> layers = toggledGuideLayers(layers, layer) },
                )
                Text(
                    text = if (aim == null) {
                        "This setup has no shot to aim at, so the aim line and ruler are off."
                    } else {
                        "Aim: ball ${aim.targetBallNumber} into the ${aim.pocketId.displayName} pocket."
                    },
                    style = if (aim == null) MaterialTheme.typography.bodySmall else MaterialTheme.typography.bodyMedium,
                    color = if (aim == null) {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    } else {
                        MaterialTheme.colorScheme.onSurface
                    },
                )
                Row(horizontalArrangement = Arrangement.spacedBy(RunoutSpacing.Element)) {
                    LiveLockButton(
                        locked = locked,
                        onToggle = { state.lockCorners(!locked) },
                        modifier = Modifier.weight(1f),
                    )
                    LiveActionButton(
                        text = "Freeze",
                        onClick = ::freezeView,
                        enabled = !isWorking,
                        modifier = Modifier.weight(1f),
                    )
                }
                LiveActionButton(
                    text = "Adjust corners",
                    onClick = state::adjustCorners,
                    modifier = Modifier.fillMaxWidth(),
                )
            } else {
                if (state.isTapMode) {
                    val nextIndex = state.nextTapIndex ?: 0
                    Text(
                        text = "Corner ${nextIndex + 1} of 4",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold,
                        color = WarningAmberColor,
                    )
                    Text(
                        text = DRILL_GUIDE_TAP_PROMPTS[nextIndex.coerceIn(0, 3)],
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(RunoutSpacing.Element)) {
                        LiveActionButton(
                            text = "Undo",
                            onClick = state::undoTap,
                            enabled = state.canUndoTap && !locked,
                            modifier = Modifier.weight(1f),
                        )
                        LiveActionButton(
                            text = "Cancel",
                            onClick = state::cancelTap,
                            enabled = !locked,
                            modifier = Modifier.weight(1f),
                        )
                    }
                } else {
                    Text(
                        text = "Drag each corner to where two cushion front edges cross, or tap Find table.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(RunoutSpacing.Element)) {
                        LiveActionButton(
                            text = "Find table",
                            onClick = ::findTableInView,
                            enabled = !locked && !isWorking,
                            modifier = Modifier.weight(1f),
                        )
                        LiveActionButton(
                            text = "Tap corners",
                            onClick = state::startTapMode,
                            enabled = !locked,
                            modifier = Modifier.weight(1f),
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(RunoutSpacing.Element)) {
                        LiveActionButton(
                            text = "Flip ends",
                            onClick = state::flipEnds,
                            enabled = !locked,
                            modifier = Modifier.weight(1f),
                        )
                        LiveLockButton(
                            locked = locked,
                            onToggle = { state.lockCorners(!locked) },
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(RunoutSpacing.Element)) {
                    LiveActionButton(
                        text = "Freeze",
                        onClick = ::freezeView,
                        enabled = !isWorking,
                        modifier = Modifier.weight(1f),
                    )
                    Button(
                        onClick = { state.next(table) },
                        enabled = state.canContinue(table),
                        modifier = Modifier
                            .weight(1f)
                            .defaultMinSize(minHeight = RunoutSpacing.MinTouchTarget),
                    ) {
                        Text("Next: Guide", fontWeight = FontWeight.Bold, maxLines = 1)
                    }
                }
            }

            if (isWorking) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(RunoutSpacing.Element),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                    Text(
                        text = "Reading the camera picture…",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            if (locked) {
                Text(
                    text = "The corners are locked. Unlock to move them.",
                    style = MaterialTheme.typography.labelSmall,
                    color = WarningAmberColor,
                )
            }
            state.liveMessage?.let { message ->
                Text(
                    text = message,
                    style = MaterialTheme.typography.labelSmall,
                    color = ErrorRedColor,
                )
            }
            Text(
                text = LIVE_GUIDE_HINT,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun LiveActionButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    OutlinedButton(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier.defaultMinSize(minHeight = RunoutSpacing.MinTouchTarget),
    ) {
        Text(text, maxLines = 1)
    }
}

@Composable
private fun LiveLockButton(locked: Boolean, onToggle: () -> Unit, modifier: Modifier = Modifier) {
    LiveActionButton(text = if (locked) "Unlock" else "Lock", onClick = onToggle, modifier = modifier)
}

/**
 * What is drawn over the live picture, in view pixels: the corners box with handles on the corner step, the guide
 * overlay (with small handles) on the guide step. It also takes the touches: a tap places a corner while corners are
 * being tapped in, a drag from a corner moves it (not while locked).
 */
@Composable
private fun LiveGuideLayer(
    state: DrillGuideState,
    target: DrillGuideTarget,
    ballSet: BallSetProfile,
    layers: Set<GuideLayer>,
    showRulerLabels: Boolean,
    modifier: Modifier = Modifier,
) {
    val photo = state.photo ?: return
    val table = target.layout.table
    val corners = state.corners
    val isGuide = state.step == DrillGuideStep.GUIDE
    val textMeasurer = rememberTextMeasurer()
    var activeCorner by remember { mutableStateOf<Int?>(null) }
    val overlay = remember(photo, corners, target, layers, isGuide) {
        if (isGuide) projectGuideOverlay(photo, corners, target, layers) else null
    }
    val boxHomography = remember(corners, table) {
        if (corners.size == 4 && isConvexQuad(corners)) {
            runCatching { PerspectiveHomography.fromTableQuad(corners, table) }.getOrNull()
        } else {
            null
        }
    }
    val imageW = photo.intrinsics.imageWidthPx.toDouble().coerceAtLeast(1.0)
    val imageH = photo.intrinsics.imageHeightPx.toDouble().coerceAtLeast(1.0)

    Canvas(
        modifier = modifier
            .semantics { contentDescription = "Live camera view with the drill drawn on it" }
            .pointerInput(state) {
                var dragged: Int? = null
                detectDragGestures(
                    onDragStart = { start ->
                        dragged = null
                        if (state.isTapMode || state.isLocked) return@detectDragGestures
                        val radius = LiveCornerGrabRadius.toPx()
                        val current = state.corners
                        dragged = current.indices
                            .map { i -> i to hypot(start.x - current[i].x, start.y - current[i].y) }
                            .filter { (_, distance) -> distance <= radius }
                            .minByOrNull { (_, distance) -> distance }
                            ?.first
                        activeCorner = dragged
                    },
                    onDrag = { change, amount ->
                        val index = dragged ?: return@detectDragGestures
                        change.consume()
                        val current = state.corners
                        if (index in current.indices) {
                            val moved = Vec2(
                                (current[index].x + amount.x).coerceIn(0.0, size.width.toDouble()),
                                (current[index].y + amount.y).coerceIn(0.0, size.height.toDouble()),
                            )
                            state.dragCorners(current.toMutableList().also { it[index] = moved })
                        }
                    },
                    onDragEnd = {
                        dragged = null
                        activeCorner = null
                    },
                    onDragCancel = {
                        dragged = null
                        activeCorner = null
                    },
                )
            }
            .pointerInput(state, table) {
                detectTapGestures { tap ->
                    if (state.isTapMode) {
                        state.placeTap(
                            Vec2(
                                tap.x.toDouble().coerceIn(0.0, size.width.toDouble()),
                                tap.y.toDouble().coerceIn(0.0, size.height.toDouble()),
                            ),
                            table,
                        )
                    }
                }
            },
    ) {
        // The guide is drawn in view pixels; the picture beneath is the view, so no other mapping is needed.
        val t = GuideViewTransform(imageW, imageH, size.width.toDouble(), size.height.toDouble())
        if (isGuide) {
            overlay?.let { guide ->
                if (GuideLayer.DIAMONDS in layers) drawTableMarkers(guide.projection.homography, table, t)
                drawGuideOverlay(guide.primitives, t, ballSet, textMeasurer, showRulerLabels)
            }
        } else {
            boxHomography?.let { drawTableMarkers(it, table, t) }
            drawLiveBox(corners, isUsable = state.isTapMode || corners.size != 4 || boxHomography != null)
        }
        drawLiveHandles(
            corners = corners,
            labels = if (state.isTapMode) TABLE_QUAD_TAP_LABELS else TABLE_QUAD_CORNER_LABELS,
            activeCorner = activeCorner,
            locked = state.isLocked,
            small = isGuide,
            textMeasurer = textMeasurer,
        )
    }
}

/** The outline of the corners box over the live picture, with a dark edge so it reads on any cloth. */
private fun DrawScope.drawLiveBox(corners: List<Vec2>, isUsable: Boolean) {
    if (corners.size < 2) return
    val points = corners.map { Offset(it.x.toFloat(), it.y.toFloat()) }
    val path = Path().apply {
        moveTo(points[0].x, points[0].y)
        for (i in 1 until points.size) lineTo(points[i].x, points[i].y)
        if (points.size == 4) close()
    }
    val style = { width: Float -> Stroke(width = width.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round) }
    drawPath(path, GuideOutlineColor, style = style(5f))
    drawPath(path, if (isUsable) GuideCyanColor else ErrorRedColor, style = style(2.5f))
}

/** A round handle and a short name at each corner; the corner being dragged is amber, locked corners are dimmed. */
private fun DrawScope.drawLiveHandles(
    corners: List<Vec2>,
    labels: List<String>,
    activeCorner: Int?,
    locked: Boolean,
    small: Boolean,
    textMeasurer: TextMeasurer,
) {
    corners.forEachIndexed { index, corner ->
        val center = Offset(corner.x.toFloat(), corner.y.toFloat())
        val isActive = activeCorner == index
        val color = when {
            isActive -> WarningAmberColor
            locked -> Color.White.copy(alpha = 0.65f)
            else -> GuideCyanColor
        }
        val radius = (if (small) 7.dp else 10.dp).toPx()
        drawCircle(color.copy(alpha = if (isActive) 0.34f else 0.20f), radius = radius * 2.1f, center = center)
        drawCircle(GuideOutlineColor, radius = radius + 1.5.dp.toPx(), center = center)
        drawCircle(color, radius = radius, center = center)
        drawCircle(ViewfinderBackdropColor, radius = radius * 0.35f, center = center)
        if (!small) {
            val label = textMeasurer.measure(
                text = labels.getOrElse(index) { "C$index" },
                style = TextStyle(color = color, fontSize = 11.sp, fontWeight = FontWeight.Bold),
            )
            val x = (center.x + radius + 4.dp.toPx()).coerceIn(2f, max(2f, size.width - label.size.width - 2f))
            val y = (center.y - label.size.height - radius).coerceIn(2f, max(2f, size.height - label.size.height - 2f))
            drawRoundRect(
                color = GuideOutlineColor,
                topLeft = Offset(x - 2.dp.toPx(), y),
                size = Size(label.size.width + 4.dp.toPx(), label.size.height.toFloat()),
                cornerRadius = CornerRadius(4.dp.toPx(), 4.dp.toPx()),
            )
            drawText(label, topLeft = Offset(x, y))
        }
    }
}

/** The head string and the foot spot, so the player can check which way round the table is drawn. */
private fun DrawScope.drawTableMarkers(
    homography: PerspectiveHomography,
    table: TableSpec,
    t: GuideViewTransform,
) {
    if (table.kind != TableKind.POOL) return
    fun at(p: Vec2): Offset? {
        val px = homography.tableClothToImage(p)
        if (!px.x.isFinite() || !px.y.isFinite() || abs(px.x) > 1e5 || abs(px.y) > 1e5) return null
        return t.imageToCanvas(px)
    }
    val headStart = at(Vec2(table.lengthMeters * 0.25, 0.0))
    val headEnd = at(Vec2(table.lengthMeters * 0.25, table.widthMeters))
    if (headStart != null && headEnd != null) {
        val dash = PathEffect.dashPathEffect(floatArrayOf(10f, 8f), 0f)
        drawLine(GuideOutlineColor, headStart, headEnd, strokeWidth = 4.dp.toPx(), pathEffect = dash)
        drawLine(Color.White.copy(alpha = 0.85f), headStart, headEnd, strokeWidth = 1.5.dp.toPx(), pathEffect = dash)
    }
    at(table.footSpot())?.let { spot ->
        drawCircle(GuideOutlineColor, radius = 6.dp.toPx(), center = spot)
        drawCircle(Color.White, radius = 3.5.dp.toPx(), center = spot)
    }
}

/** Draws the projected [primitives] through [t], each with a dark outline under it so it reads on any cloth. */
private fun DrawScope.drawGuideOverlay(
    primitives: List<OverlayPrimitive>,
    t: GuideViewTransform,
    ballSet: BallSetProfile,
    textMeasurer: TextMeasurer,
    showRulerLabels: Boolean,
) {
    val drawOrder = listOf(
        OverlayRole.TABLE_OUTLINE,
        OverlayRole.DIAMOND_LINE,
        OverlayRole.CUE_TARGET_ZONE,
        OverlayRole.OBJECT_PATH,
        OverlayRole.AIM_LINE,
        OverlayRole.RULER,
        OverlayRole.GHOST_BALL,
        OverlayRole.BALL_SPOT,
        OverlayRole.CUE_BALL_SPOT,
    )
    for (role in drawOrder) {
        for (primitive in primitives) {
            if (primitive.role != role) continue
            when (primitive) {
                is OverlayPrimitive.Polyline -> drawGuidePolyline(primitive, t)
                is OverlayPrimitive.Ellipse -> drawGuideEllipse(primitive, t, ballSet, textMeasurer)
                is OverlayPrimitive.Tick -> drawGuideTick(primitive, t, textMeasurer, showRulerLabels)
            }
        }
    }
}

private fun DrawScope.drawGuidePolyline(line: OverlayPrimitive.Polyline, t: GuideViewTransform) {
    if (line.points.size < 2) return
    val (color, widthDp) = when (line.role) {
        OverlayRole.AIM_LINE -> WarningAmberColor to 3.0f
        OverlayRole.OBJECT_PATH -> RunoutColors.SuccessGreen to 3.0f
        OverlayRole.DIAMOND_LINE -> Color.White.copy(alpha = 0.80f) to 1.5f
        else -> GuideCyanColor to 2.0f
    }
    val path = Path().apply {
        val first = t.imageToCanvas(line.points.first())
        moveTo(first.x, first.y)
        for (i in 1 until line.points.size) {
            val p = t.imageToCanvas(line.points[i])
            lineTo(p.x, p.y)
        }
    }
    val style = { width: Float -> Stroke(width = width.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round) }
    drawPath(path, GuideOutlineColor, style = style(widthDp + 2.5f))
    drawPath(path, color, style = style(widthDp))
}

private fun DrawScope.drawGuideEllipse(
    ellipse: OverlayPrimitive.Ellipse,
    t: GuideViewTransform,
    ballSet: BallSetProfile,
    textMeasurer: TextMeasurer,
) {
    val c = t.imageToCanvas(ellipse.center)
    val rx = (ellipse.radiusX * t.scale).toFloat().coerceAtLeast(4.dp.toPx())
    val ry = (ellipse.radiusY * t.scale).toFloat().coerceAtLeast(3.dp.toPx())
    val degrees = (ellipse.rotationRad * 180.0 / PI).toFloat()
    val isBall = ellipse.role == OverlayRole.BALL_SPOT || ellipse.role == OverlayRole.CUE_BALL_SPOT
    val number = ellipse.label?.toIntOrNull()
    val baseColor = when {
        isBall && number != null -> ballBaseColor(number, ballSet)
        ellipse.role == OverlayRole.CUE_TARGET_ZONE -> GuideCyanColor
        else -> Color.White
    }
    val ringColor = if (baseColor.luminance() < 0.12f) Color.White else baseColor
    val dashed = ellipse.role == OverlayRole.GHOST_BALL || ellipse.role == OverlayRole.CUE_TARGET_ZONE
    val dash = if (dashed) PathEffect.dashPathEffect(floatArrayOf(14f, 10f), 0f) else null
    val ovalTopLeft = Offset(c.x - rx, c.y - ry)
    val ovalSize = Size(rx * 2f, ry * 2f)
    rotate(degrees = degrees, pivot = c) {
        if (ellipse.role == OverlayRole.CUE_TARGET_ZONE) {
            drawOval(color = GuideCyanColor.copy(alpha = 0.12f), topLeft = ovalTopLeft, size = ovalSize, style = Fill)
        }
        drawOval(GuideOutlineColor, ovalTopLeft, ovalSize, style = Stroke(width = 5.dp.toPx(), pathEffect = dash))
        drawOval(ringColor, ovalTopLeft, ovalSize, style = Stroke(width = 2.5.dp.toPx(), pathEffect = dash))
    }
    if (isBall && number != null) {
        val text = if (number == 0) "Cue" else number.toString()
        val layout = textMeasurer.measure(
            text = text,
            style = TextStyle(
                color = if (baseColor.luminance() > 0.5f) Color(0xFF0F172A) else Color.White,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
            ),
        )
        val padX = 4.dp.toPx()
        val padY = 1.5.dp.toPx()
        val pillW = layout.size.width + 2 * padX
        val pillH = layout.size.height + 2 * padY
        val pillLeft = (c.x - pillW / 2f).coerceIn(0f, max(0f, size.width - pillW))
        val pillTop = (c.y - ry - pillH - 2.dp.toPx()).coerceAtLeast(0f)
        drawRoundRect(
            color = GuideOutlineColor,
            topLeft = Offset(pillLeft - 1.5.dp.toPx(), pillTop - 1.5.dp.toPx()),
            size = Size(pillW + 3.dp.toPx(), pillH + 3.dp.toPx()),
            cornerRadius = CornerRadius(7.dp.toPx(), 7.dp.toPx()),
        )
        drawRoundRect(
            color = baseColor,
            topLeft = Offset(pillLeft, pillTop),
            size = Size(pillW, pillH),
            cornerRadius = CornerRadius(6.dp.toPx(), 6.dp.toPx()),
        )
        drawText(layout, topLeft = Offset(pillLeft + padX, pillTop + padY))
    }
}

private fun DrawScope.drawGuideTick(
    tick: OverlayPrimitive.Tick,
    t: GuideViewTransform,
    textMeasurer: TextMeasurer,
    showLabel: Boolean,
) {
    val c = t.imageToCanvas(tick.at)
    val half = (tick.lengthPx * t.scale / 2.0).toFloat().coerceAtLeast(3.dp.toPx())
    val dx = tick.direction.x.toFloat() * half
    val dy = tick.direction.y.toFloat() * half
    drawLine(GuideOutlineColor, Offset(c.x - dx, c.y - dy), Offset(c.x + dx, c.y + dy), strokeWidth = 4.5.dp.toPx(), cap = StrokeCap.Round)
    drawLine(Color.White, Offset(c.x - dx, c.y - dy), Offset(c.x + dx, c.y + dy), strokeWidth = 2.dp.toPx(), cap = StrokeCap.Round)
    val label = tick.label
    if (showLabel && label != null) {
        val layout = textMeasurer.measure(
            text = label,
            style = TextStyle(color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.SemiBold),
        )
        val padX = 3.dp.toPx()
        val w = layout.size.width + 2 * padX
        val h = layout.size.height.toFloat()
        val left = (c.x + dx + 3.dp.toPx()).coerceIn(0f, max(0f, size.width - w))
        val top = (c.y + dy - h / 2f).coerceIn(0f, max(0f, size.height - h))
        drawRoundRect(
            color = GuideOutlineColor,
            topLeft = Offset(left, top),
            size = Size(w, h),
            cornerRadius = CornerRadius(4.dp.toPx(), 4.dp.toPx()),
        )
        drawText(layout, topLeft = Offset(left + padX, top))
    }
}

/**
 * A short list to pick what the drill guide sets up: the table as it is on the Plan tab, or one of the catalogue
 * drills.
 */
@Composable
internal fun DrillGuidePickerDialog(
    drills: List<PracticeDrillSpec>,
    onPick: (DrillGuideSource) -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Drill guide") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(RunoutSpacing.Micro),
            ) {
                Text(
                    text = "What do you want to set up on your table?",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                TextButton(
                    onClick = { onPick(DrillGuideSource.CurrentPlan) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = RunoutSpacing.MinTouchTarget),
                ) {
                    Text(
                        text = "Current table",
                        modifier = Modifier.fillMaxWidth(),
                        fontWeight = FontWeight.SemiBold,
                    )
                }
                drills.forEach { drill ->
                    TextButton(
                        onClick = { onPick(DrillGuideSource.Drill(drill.id)) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = RunoutSpacing.MinTouchTarget),
                    ) {
                        Text(text = drill.title, modifier = Modifier.fillMaxWidth())
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        },
    )
}
