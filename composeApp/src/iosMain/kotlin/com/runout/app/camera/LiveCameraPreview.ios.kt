package com.runout.app.camera

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier

internal const val LIVE_CAMERA_UNAVAILABLE_ON_IOS = "Live camera isn't available on iOS yet"

@Composable
actual fun LiveCameraPreview(
    modifier: Modifier,
    onFrameGrabber: (FrameGrabber) -> Unit,
    onUnavailable: (reason: String) -> Unit,
    onStreaming: () -> Unit,
) {
    val latestOnUnavailable by rememberUpdatedState(onUnavailable)
    LaunchedEffect(Unit) {
        latestOnUnavailable(LIVE_CAMERA_UNAVAILABLE_ON_IOS)
    }
}

@Composable
actual fun rememberCameraPermission(onResult: (granted: Boolean) -> Unit): CameraPermissionState {
    val latestOnResult by rememberUpdatedState(onResult)
    // There is no live preview here, so nothing is asked for; the preview reports that it is unavailable.
    return remember {
        object : CameraPermissionState {
            override val isGranted: Boolean = true

            override val isPermanentlyDenied: Boolean = false

            override fun request() {
                latestOnResult(true)
            }

            override fun openSettings() = Unit
        }
    }
}
