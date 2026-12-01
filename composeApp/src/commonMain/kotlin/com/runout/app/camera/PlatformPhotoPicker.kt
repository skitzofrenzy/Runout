package com.runout.app.camera

import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.ImageBitmap
import com.runout.engine.vision.ArgbImageFrame

/**
 * Decoded photo frame returned from the device camera or photo gallery, stripped of location metadata.
 */
data class ImportedPhotoFrame(
    val id: String,
    val title: String,
    val subtitle: String,
    val frame: ArgbImageFrame,
)

/**
 * Platform photo capture and gallery picker trigger handle.
 */
interface PlatformPhotoPickerState {
    val supportsCameraCapture: Boolean
    val supportsGalleryImport: Boolean

    /**
     * True while a photo that was picked or captured is being read into memory, between the system picker or camera app
     * closing and the photo arriving (or failing). Nothing else shows that work, so the screen that owns the picker does.
     */
    val isDecoding: Boolean
        get() = false

    fun launchCamera()
    fun launchGallery()
}

/**
 * Registers platform-native camera capture and photo library import launchers in Compose.
 */
@Composable
expect fun rememberPlatformPhotoPicker(
    onPhotoImported: (ImportedPhotoFrame) -> Unit,
    onError: (String) -> Unit,
): PlatformPhotoPickerState

/**
 * Converts a decoded [ArgbImageFrame] into a Compose [ImageBitmap] for preview overlay rendering.
 */
expect fun ArgbImageFrame.toComposeImageBitmap(): ImageBitmap?
