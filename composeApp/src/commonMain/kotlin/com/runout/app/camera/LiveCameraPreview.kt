package com.runout.app.camera

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.runout.engine.vision.ArgbImageFrame
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Takes one picture of what a live camera preview is showing right now.
 *
 * The frame has the size of the preview view and shows what the view shows, with the same crop and rotation, so a
 * point in the frame is a point in the view. The caller owns the frame; nothing is kept here after the call.
 */
fun interface FrameGrabber {
    /** The picture on screen, or null while the preview has not started or has been closed. Safe to call from any thread. */
    suspend fun grab(): ArgbImageFrame?
}

/**
 * A live camera picture that fills [modifier] (centre-cropped), bound to the screen it is shown on: the camera opens
 * when this enters composition and is released when it leaves. Nothing is recorded, stored or sent.
 *
 * @param onFrameGrabber Called once the preview is on screen, with the grabber for it.
 * @param onUnavailable Called with a short reason shown to the player when there is no live picture to show: the
 * platform has none or the camera could not be opened.
 * @param onStreaming Called when the first picture is on screen; until then the view is black and the screen that shows
 * it says that the camera is starting.
 */
@Composable
expect fun LiveCameraPreview(
    modifier: Modifier = Modifier,
    onFrameGrabber: (FrameGrabber) -> Unit,
    onUnavailable: (reason: String) -> Unit,
    onStreaming: () -> Unit = {},
)

/** The camera permission of the platform, as far as the live preview and taking a photo need it. */
interface CameraPermissionState {
    /** True when the camera may be used now, or when the platform asks for nothing. */
    val isGranted: Boolean

    /**
     * True when the player has refused and the system will not show its question again, so only the app's page in the
     * phone's settings can allow the camera. Meaningful after a [request] was answered.
     */
    val isPermanentlyDenied: Boolean

    /** Asks the player for the permission; the result goes to the callback given to [rememberCameraPermission]. */
    fun request()

    /** Opens the app's page in the phone's settings, where the permission can be changed. */
    fun openSettings()
}

/**
 * The camera permission. It is asked for only when [CameraPermissionState.request] is called, which the screen does
 * after it has told the player why. It serves the live view and Take photo alike.
 */
@Composable
expect fun rememberCameraPermission(onResult: (granted: Boolean) -> Unit): CameraPermissionState

/**
 * This frame with its longer side at most [maxSidePx], each new pixel the average of the pixels it covers; the frame
 * itself when it is small enough already. The aspect ratio is kept to within a pixel.
 */
internal fun ArgbImageFrame.downscaledToMaxSide(maxSidePx: Int): ArgbImageFrame {
    require(maxSidePx > 0) { "maxSidePx must be positive." }
    val longest = max(width, height)
    if (longest <= maxSidePx) return this
    val scale = maxSidePx.toDouble() / longest.toDouble()
    val newWidth = (width * scale).roundToInt().coerceAtLeast(1)
    val newHeight = (height * scale).roundToInt().coerceAtLeast(1)
    val out = IntArray(newWidth * newHeight)
    for (y in 0 until newHeight) {
        val y0 = (y.toLong() * height / newHeight).toInt()
        val y1 = max(y0 + 1, ((y + 1).toLong() * height / newHeight).toInt()).coerceAtMost(height)
        for (x in 0 until newWidth) {
            val x0 = (x.toLong() * width / newWidth).toInt()
            val x1 = max(x0 + 1, ((x + 1).toLong() * width / newWidth).toInt()).coerceAtMost(width)
            var a = 0L
            var r = 0L
            var g = 0L
            var b = 0L
            for (sy in y0 until y1) {
                val row = sy * width
                for (sx in x0 until x1) {
                    val p = argbPixels[row + sx]
                    a += (p ushr 24) and 0xFF
                    r += (p shr 16) and 0xFF
                    g += (p shr 8) and 0xFF
                    b += p and 0xFF
                }
            }
            val n = ((y1 - y0) * (x1 - x0)).toLong()
            out[y * newWidth + x] =
                (((a / n).toInt()) shl 24) or (((r / n).toInt()) shl 16) or (((g / n).toInt()) shl 8) or (b / n).toInt()
        }
    }
    return ArgbImageFrame(newWidth, newHeight, out)
}
