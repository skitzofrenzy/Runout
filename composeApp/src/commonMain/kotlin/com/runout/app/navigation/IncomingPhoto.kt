package com.runout.app.navigation

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.runout.app.camera.GALLERY_PHOTO_UNREADABLE_MESSAGE
import com.runout.app.camera.ImportedPhotoFrame
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.withTimeout

/** What the player was told when several photos were shared and Runout took the first. */
internal const val INCOMING_PHOTO_FIRST_ONLY_MESSAGE: String = "Runout opened the first of the photos you shared."

/** What the player is told when the shared thing is not a photo from a gallery or another app. */
internal const val INCOMING_PHOTO_REFUSED_MESSAGE: String =
    "Runout can only open photos shared from your gallery or another app."

/** The three ways another app hands a photo to Runout. */
enum class IncomingPhotoAction {
    /** One photo shared with Runout. */
    SEND,

    /** Several photos shared at once. */
    SEND_MULTIPLE,

    /** A photo opened with Runout. */
    VIEW,
}

/** Why a shared photo is not opened. */
enum class IncomingPhotoRefusal {
    /** The shared thing is not an image (or its type is not given). */
    NOT_AN_IMAGE,

    /** The photo is not on a `content://` address, so it did not come from a gallery or another app's sharing. */
    SOURCE_NOT_ALLOWED,

    /** Nothing was shared with it. */
    NO_PHOTO,
}

/** What another app handed to Runout, with no platform types: the photo as an opaque handle, or why it is refused. */
sealed interface IncomingPhoto {
    /**
     * A photo to open. [handle] is only meaningful to the [IncomingPhotoReader] of the platform that made it;
     * [hadSeveral] is true when more photos came with it and only this first one is used.
     */
    data class Image(val handle: String, val hadSeveral: Boolean) : IncomingPhoto

    /** Nothing to open: [reason] says why. */
    data class Refused(val reason: IncomingPhotoRefusal) : IncomingPhoto
}

/** The plain sentence that tells the player why [reason] was refused. */
internal fun incomingPhotoMessage(reason: IncomingPhotoRefusal): String = when (reason) {
    IncomingPhotoRefusal.NOT_AN_IMAGE,
    IncomingPhotoRefusal.SOURCE_NOT_ALLOWED,
    -> INCOMING_PHOTO_REFUSED_MESSAGE

    IncomingPhotoRefusal.NO_PHOTO -> GALLERY_PHOTO_UNREADABLE_MESSAGE
}

private const val CONTENT_SCHEME: String = "content"

/** True for an image media type: a concrete one such as `image/jpeg`, or the image wildcard; no type is not. */
private fun isImageType(type: String?): Boolean {
    val mediaType = type?.substringBefore(';')?.trim()?.lowercase() ?: return false
    return mediaType.startsWith("image/") && mediaType.length > "image/".length
}

/** The scheme of [uri] in lower case, or `null` when it has none. */
private fun schemeOf(uri: String): String? {
    val colon = uri.indexOf(':')
    if (colon <= 0) return null
    val scheme = uri.substring(0, colon)
    // A scheme is letters, digits, plus, minus and dot, starting with a letter; a space or slash before the colon is no scheme.
    if (!scheme[0].isLetter() || scheme.any { !(it.isLetterOrDigit() || it == '+' || it == '-' || it == '.') }) return null
    return scheme.lowercase()
}

/**
 * What a share or an "open with" of [action] with media type [type] and the addresses [uris] means for Runout.
 *
 * - The type must be an image type (a concrete one such as `image/jpeg`, or the image wildcard); no type is refused.
 * - Only the first address is looked at, and it must be a `content://` one: a `file://` or any other scheme is
 *   refused, so another app cannot make Runout read a path in its own storage.
 * - When more than one address came with a share, the first is used and [IncomingPhoto.Image.hadSeveral] is set.
 */
internal fun incomingPhotoFor(action: IncomingPhotoAction, type: String?, uris: List<String>): IncomingPhoto {
    if (!isImageType(type)) return IncomingPhoto.Refused(IncomingPhotoRefusal.NOT_AN_IMAGE)
    val first = uris.firstOrNull()?.takeIf { it.isNotBlank() }
        ?: return IncomingPhoto.Refused(IncomingPhotoRefusal.NO_PHOTO)
    if (schemeOf(first) != CONTENT_SCHEME) return IncomingPhoto.Refused(IncomingPhotoRefusal.SOURCE_NOT_ALLOWED)
    // An "open with" is for one photo, whatever else the sender attached.
    val several = action != IncomingPhotoAction.VIEW && uris.size > 1
    return IncomingPhoto.Image(handle = first, hadSeveral = several)
}

/** Reads the photo behind an [IncomingPhoto.Image] handle into memory: downsampled, nothing stored. */
fun interface IncomingPhotoReader {
    suspend fun read(handle: String): Result<ImportedPhotoFrame>
}

/** How long a shared photo may take to be read before it is given up on: a provider that hangs must not hang Runout. */
internal const val INCOMING_PHOTO_READ_TIMEOUT_MS: Long = 15_000L

/**
 * Reads the photo behind [handle] with [reader], giving up after [timeoutMs]. Anything that goes wrong, a timeout
 * included, is a failed [Result]; only the cancellation of the caller itself is passed on. A [reader] that blocks must
 * itself leave the blocking to another thread, or the timeout cannot take effect.
 */
internal suspend fun readIncomingPhoto(
    reader: IncomingPhotoReader,
    handle: String,
    timeoutMs: Long = INCOMING_PHOTO_READ_TIMEOUT_MS,
): Result<ImportedPhotoFrame> = try {
    withTimeout(timeoutMs) { reader.read(handle) }
} catch (timedOut: TimeoutCancellationException) {
    Result.failure(timedOut)
} catch (cancelled: CancellationException) {
    throw cancelled
} catch (failure: Exception) {
    Result.failure(failure)
}

/**
 * Where a platform leaves what another app handed to Runout until the app can deal with it: the app is not ready
 * while the "Before you start" notice or the first-run setup is still to be done, and it takes the photo when it is.
 * The newest one replaces an older one that was never taken.
 */
class IncomingPhotoInbox(internal val reader: IncomingPhotoReader) {
    /** The photo waiting to be dealt with, if any. */
    var pending: IncomingPhoto? by mutableStateOf(null)
        private set

    /** Leaves [photo] to be dealt with. */
    fun offer(photo: IncomingPhoto) {
        pending = photo
    }

    /** Marks [photo] as dealt with; a newer one that arrived meanwhile is kept. */
    internal fun consume(photo: IncomingPhoto) {
        if (pending === photo) pending = null
    }
}
