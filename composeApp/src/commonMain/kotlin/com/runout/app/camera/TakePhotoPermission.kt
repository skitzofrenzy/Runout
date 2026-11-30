package com.runout.app.camera

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import com.runout.app.planning.isDebugBuild

/** What the rationale dialog before the camera permission is titled. */
internal const val TAKE_PHOTO_RATIONALE_TITLE = "Camera Permission Needed"

/** What the rationale dialog says before the camera permission is asked for to take a photo. */
internal const val TAKE_PHOTO_RATIONALE_TEXT =
    "Runout uses the camera to take a photo of your table. Nothing is saved or sent."

/** Shown when the player did not allow the camera for Take photo. */
internal const val TAKE_PHOTO_DENIED_MESSAGE =
    "Runout needs the camera to take a photo. You can import one from your gallery instead."

internal const val TAKE_PHOTO_ALLOW_LABEL = "Allow camera"
internal const val TAKE_PHOTO_NOT_NOW_LABEL = "Not now"
internal const val TAKE_PHOTO_IMPORT_LABEL = "Import from gallery"
internal const val TAKE_PHOTO_OPEN_SETTINGS_LABEL = "Open settings"

/** The camera could not be started even though the permission is held (no camera app, or the system refused). */
internal const val CAMERA_UNAVAILABLE_MESSAGE =
    "Runout couldn't open the camera. You can import a photo from your gallery instead."

/** The photo the camera app returned could not be read back. */
internal const val CAPTURED_PHOTO_UNREADABLE_MESSAGE =
    "The photo couldn't be read from the camera. Try again, or import one from your gallery."

/** A photo chosen from the gallery could not be read. */
internal const val GALLERY_PHOTO_UNREADABLE_MESSAGE = "Runout couldn't read that photo. Try another one."

/** The gallery picker could not be opened. */
internal const val GALLERY_UNAVAILABLE_MESSAGE = "Runout couldn't open your gallery. Please try again."

/** A photo was read but the table could not be worked out of it. */
internal const val PHOTO_ANALYSIS_FAILED_MESSAGE =
    "Runout couldn't read a table from that photo. Try another photo, or use a sample photo."

/** A built-in sample photo could not be prepared. */
internal const val SAMPLE_PHOTO_FAILED_MESSAGE = "Runout couldn't prepare that sample photo. Try another one."

/**
 * Writes what went wrong to the debug log, so the player sees a plain sentence and a developer still sees the cause.
 * Release builds write nothing.
 */
internal fun logPhotoFailure(what: String, cause: Throwable?) {
    if (!isDebugBuild()) return
    println("RunoutPhoto what=$what cause=${cause?.let { "${it::class.simpleName}: ${it.message}" }}")
}

/** What the player has been told after the camera was not allowed for Take photo, and so which actions to offer. */
enum class CameraDenial {
    /** The system can still ask again, so the player stays on the screen with the message and Import. */
    DENIED,

    /** The system will not ask again: the same, and **Open settings** as well. */
    DENIED_PERMANENTLY,
    ;

    /** True when the app settings are the only place left to allow the camera. */
    val offersOpenSettings: Boolean get() = this == DENIED_PERMANENTLY
}

/** What Take photo does first. */
internal enum class TakePhotoStep {
    /** The camera is allowed: open it. */
    LAUNCH_CAMERA,

    /** The camera is not allowed yet: say why it is needed, then ask. */
    EXPLAIN_THEN_ASK,
}

/** The first step of Take photo for the camera permission as it is now. */
internal fun takePhotoStepFor(permissionGranted: Boolean): TakePhotoStep =
    if (permissionGranted) TakePhotoStep.LAUNCH_CAMERA else TakePhotoStep.EXPLAIN_THEN_ASK

/**
 * What the player is shown after the system answered the permission request: nothing (null) when the camera was
 * allowed, otherwise the message, with **Open settings** only when the system will not ask again.
 */
internal fun denialAfterAnswer(granted: Boolean, permanentlyDenied: Boolean): CameraDenial? = when {
    granted -> null
    permanentlyDenied -> CameraDenial.DENIED_PERMANENTLY
    else -> CameraDenial.DENIED
}

/**
 * Take photo with the camera permission in front of it: the rationale, the system request, and the camera when it is
 * allowed. The screen shows [showRationale] as a dialog and [denial] as a message with its actions, and calls
 * [start] when Take photo is tapped.
 *
 * @param launchCamera Opens the camera, called only once the permission is held.
 */
class TakePhotoFlow internal constructor(private val launchCamera: () -> Unit) {
    private var permission: CameraPermissionState? = null

    /** True while the dialog that says why the camera is needed is up. */
    var showRationale: Boolean by mutableStateOf(false)
        private set

    /** Set after the camera was not allowed; cleared when the player tries again or imports instead. */
    var denial: CameraDenial? by mutableStateOf(null)
        private set

    internal fun bind(permission: CameraPermissionState) {
        this.permission = permission
    }

    /** Take photo was tapped: opens the camera when it is allowed, otherwise explains first. */
    fun start() {
        denial = null
        val allowed = permission?.isGranted ?: false
        when (takePhotoStepFor(allowed)) {
            TakePhotoStep.LAUNCH_CAMERA -> launchCamera()
            TakePhotoStep.EXPLAIN_THEN_ASK -> showRationale = true
        }
    }

    /** The player agreed in the dialog: the system asks. */
    fun confirmRationale() {
        showRationale = false
        permission?.request()
    }

    /** The player backed out of the dialog: nothing is asked and the screen stays as it was. */
    fun dismissRationale() {
        showRationale = false
    }

    /** The system answered the request. */
    fun onPermissionResult(granted: Boolean) {
        showRationale = false
        denial = denialAfterAnswer(granted, permanentlyDenied = permission?.isPermanentlyDenied ?: false)
        if (granted) launchCamera()
    }

    /** The player chose to import from the gallery instead: the message has done its job. */
    fun clearDenial() {
        denial = null
    }

    /** Opens the app's page in the phone's settings, where the camera can be allowed. */
    fun openSettings() {
        permission?.openSettings()
    }
}

/**
 * Take photo behind the camera permission. [launchCamera] is called when the camera may be used; ask for it with the
 * returned [TakePhotoFlow.start].
 *
 * @param rememberPermission Gives the permission handle for a result callback; the platform's by default.
 */
@Composable
fun rememberTakePhotoFlow(
    launchCamera: () -> Unit,
    rememberPermission: @Composable (onResult: (Boolean) -> Unit) -> CameraPermissionState =
        { onResult -> rememberCameraPermission(onResult) },
): TakePhotoFlow {
    val latestLaunch by rememberUpdatedState(launchCamera)
    val flow = remember { TakePhotoFlow { latestLaunch() } }
    flow.bind(rememberPermission(flow::onPermissionResult))
    return flow
}
