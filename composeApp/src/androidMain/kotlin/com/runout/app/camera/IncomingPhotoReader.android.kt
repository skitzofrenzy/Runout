package com.runout.app.camera

import android.content.Context
import android.net.Uri
import com.runout.app.navigation.IncomingPhotoReader
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async

/** Where the blocking reads of shared photos run, away from the caller so that giving up on one does not wait for it. */
private val sharedPhotoReads = CoroutineScope(SupervisorJob() + Dispatchers.IO)

/**
 * Reads a photo shared to Runout, or opened with it, into memory through the same decoder as a gallery pick
 * ([decodeUriToArgbFrame]: downsampled, location tags not carried over). The handle must be a `content://` address; any
 * failure, a revoked permission included, comes back as a failed [Result] and is logged in debug builds only. Nothing is
 * stored. [context] is the activity the photo was shared to, so the permission it was handed with applies.
 *
 * The read blocks on the sender's content provider, so it runs on [Dispatchers.IO] in a scope of its own and the caller
 * only waits for its result: when the caller gives up on a provider that hangs (see `readIncomingPhoto`), it is free to
 * go on, and the stuck read ends whenever the provider lets it.
 */
internal fun androidIncomingPhotoReader(context: Context): IncomingPhotoReader = IncomingPhotoReader { handle ->
    val read = sharedPhotoReads.async {
        val uri = runCatching { Uri.parse(handle) }.getOrNull()
        if (uri == null || !uri.scheme.equals("content", ignoreCase = true)) {
            logPhotoFailure("shared photo address refused", null)
            return@async Result.failure(IllegalArgumentException("Not a content address."))
        }
        decodeUriToArgbFrame(context, uri)
            .onFailure { logPhotoFailure("shared photo could not be decoded", it) }
            .map { frame ->
                ImportedPhotoFrame(
                    id = "shared_${System.currentTimeMillis()}",
                    title = "Shared Photo",
                    subtitle = "Shared to Runout (${frame.width}×${frame.height}) • location tags stripped",
                    frame = frame,
                )
            }
    }
    try {
        read.await()
    } catch (cancelled: CancellationException) {
        // The caller stopped waiting: nobody wants the picture any more.
        read.cancel()
        throw cancelled
    }
}
