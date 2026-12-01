package com.runout.app.camera

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.hardware.display.DisplayManager
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Observer
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import com.runout.engine.vision.ArgbImageFrame
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** The picture of [PreviewView], taken the way the player sees it, and the pixels read off the main thread. */
private class PreviewViewFrameGrabber(private val previewView: PreviewView) : FrameGrabber {
    override suspend fun grab(): ArgbImageFrame? {
        // PreviewView.getBitmap must be called on the main thread; it is a copy of what the view shows.
        val bitmap = withContext(Dispatchers.Main.immediate) { runCatching { previewView.bitmap }.getOrNull() }
            ?: return null
        return withContext(Dispatchers.Default) {
            try {
                bitmap.toArgbFrame()
            } finally {
                bitmap.recycle()
            }
        }
    }
}

private fun Bitmap.toArgbFrame(): ArgbImageFrame {
    val pixels = IntArray(width * height)
    getPixels(pixels, 0, width, 0, 0, width, height)
    // The preview is opaque; make sure of it, so the detector never reads a transparent pixel as black.
    for (i in pixels.indices) pixels[i] = pixels[i] or OPAQUE_ALPHA
    return ArgbImageFrame(width, height, pixels)
}

private const val OPAQUE_ALPHA: Int = 0xFF shl 24

@Composable
actual fun LiveCameraPreview(
    modifier: Modifier,
    onFrameGrabber: (FrameGrabber) -> Unit,
    onUnavailable: (reason: String) -> Unit,
    onStreaming: () -> Unit,
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val latestOnFrameGrabber by rememberUpdatedState(onFrameGrabber)
    val latestOnUnavailable by rememberUpdatedState(onUnavailable)
    val latestOnStreaming by rememberUpdatedState(onStreaming)

    // COMPATIBLE is a TextureView, which is what lets PreviewView.getBitmap return what is on screen.
    val previewView = remember(context) {
        PreviewView(context).apply {
            implementationMode = PreviewView.ImplementationMode.COMPATIBLE
            scaleType = PreviewView.ScaleType.FILL_CENTER
        }
    }

    LaunchedEffect(previewView) {
        latestOnFrameGrabber(PreviewViewFrameGrabber(previewView))
    }

    // The view is black until the camera delivers its first picture.
    DisposableEffect(lifecycleOwner, previewView) {
        val observer = Observer<PreviewView.StreamState> { streamState ->
            if (streamState == PreviewView.StreamState.STREAMING) latestOnStreaming()
        }
        previewView.previewStreamState.observe(lifecycleOwner, observer)
        onDispose { previewView.previewStreamState.removeObserver(observer) }
    }

    // Opens the camera for the lifetime of this composable and releases it when the composable leaves or the
    // screen's lifecycle ends. Only the preview is bound: no analysis, no capture, no recording.
    DisposableEffect(lifecycleOwner, previewView) {
        val mainExecutor = ContextCompat.getMainExecutor(context)
        val providerFuture = ProcessCameraProvider.getInstance(context)
        val preview = Preview.Builder().build()
        var provider: ProcessCameraProvider? = null
        var disposed = false

        providerFuture.addListener(
            {
                if (disposed) return@addListener
                try {
                    val cameraProvider = providerFuture.get()
                    provider = cameraProvider
                    if (!cameraProvider.hasCamera(CameraSelector.DEFAULT_BACK_CAMERA)) {
                        latestOnUnavailable("This phone has no back camera to show the live view with.")
                        return@addListener
                    }
                    preview.surfaceProvider = previewView.surfaceProvider
                    cameraProvider.bindToLifecycle(lifecycleOwner, CameraSelector.DEFAULT_BACK_CAMERA, preview)
                } catch (failure: Exception) {
                    latestOnUnavailable("The camera could not be opened. Take or choose a photo instead.")
                }
            },
            mainExecutor,
        )

        // Keep the picture upright when the phone is turned without the activity being recreated.
        val displayManager = context.getSystemService(Context.DISPLAY_SERVICE) as? DisplayManager
        val displayListener = object : DisplayManager.DisplayListener {
            override fun onDisplayAdded(displayId: Int) = Unit

            override fun onDisplayRemoved(displayId: Int) = Unit

            override fun onDisplayChanged(displayId: Int) {
                val display = previewView.display ?: return
                if (display.displayId == displayId) preview.targetRotation = display.rotation
            }
        }
        displayManager?.registerDisplayListener(displayListener, Handler(Looper.getMainLooper()))

        onDispose {
            disposed = true
            displayManager?.unregisterDisplayListener(displayListener)
            preview.surfaceProvider = null
            provider?.unbind(preview)
        }
    }

    AndroidView(factory = { previewView }, modifier = modifier)
}

@Composable
actual fun rememberCameraPermission(onResult: (granted: Boolean) -> Unit): CameraPermissionState {
    val context = LocalContext.current
    val latestOnResult by rememberUpdatedState(onResult)
    // The system's "should show rationale" is false both before the first question and after "don't ask again", so
    // a refusal counts as permanent only once the system has been asked.
    var asked by rememberSaveable { mutableStateOf(false) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        latestOnResult(granted)
    }
    return remember(context, launcher) {
        object : CameraPermissionState {
            override val isGranted: Boolean
                get() = ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
                    PackageManager.PERMISSION_GRANTED

            override val isPermanentlyDenied: Boolean
                get() {
                    if (isGranted || !asked) return false
                    val activity = context.findActivity() ?: return false
                    return !ActivityCompat.shouldShowRequestPermissionRationale(
                        activity,
                        Manifest.permission.CAMERA,
                    )
                }

            override fun request() {
                if (isGranted) {
                    latestOnResult(true)
                } else {
                    asked = true
                    launcher.launch(Manifest.permission.CAMERA)
                }
            }

            override fun openSettings() {
                val intent = Intent(
                    Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                    Uri.fromParts("package", context.packageName, null),
                ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                runCatching { context.startActivity(intent) }
                    .onFailure { logPhotoFailure("open app settings", it) }
            }
        }
    }
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}
