package com.runout.app

import android.content.ClipData
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import androidx.core.content.IntentCompat
import com.runout.app.navigation.IncomingPhoto
import com.runout.app.navigation.IncomingPhotoAction
import com.runout.app.navigation.IncomingPhotoRefusal
import com.runout.app.navigation.incomingPhotoFor

/**
 * What [intent] asks Runout to open: `null` when it is not a share or an "open with" of a photo (the launcher's own
 * start, for one), else the photo or why it is refused.
 *
 * The address is read as given and never opened here. Beyond the rules of [incomingPhotoFor], an address on one of
 * Runout's own content providers is refused: inside its own process Runout can read what those serve without anyone's
 * permission, so another app must not be able to name one. That is an authority that is [ownPackage] or starts with
 * it, and, when [packageManager] is given, any authority the system says belongs to [ownPackage].
 */
internal fun incomingPhotoFromIntent(
    intent: Intent?,
    ownPackage: String,
    packageManager: PackageManager? = null,
): IncomingPhoto? {
    intent ?: return null
    val action = when (intent.action) {
        Intent.ACTION_SEND -> IncomingPhotoAction.SEND
        Intent.ACTION_SEND_MULTIPLE -> IncomingPhotoAction.SEND_MULTIPLE
        Intent.ACTION_VIEW -> IncomingPhotoAction.VIEW
        else -> return null
    }
    // A malformed extra from another app must end as a plain message, never as a crash.
    val uris = runCatching { addressesOf(intent, action) }.getOrDefault(emptyList())
    val mapped = incomingPhotoFor(action, intent.type, uris.map { it.toString() })
    if (mapped is IncomingPhoto.Image && isOwnProvider(Uri.parse(mapped.handle), ownPackage, packageManager)) {
        return IncomingPhoto.Refused(IncomingPhotoRefusal.SOURCE_NOT_ALLOWED)
    }
    return mapped
}

private fun addressesOf(intent: Intent, action: IncomingPhotoAction): List<Uri> = when (action) {
    IncomingPhotoAction.VIEW -> listOfNotNull(intent.data)
    IncomingPhotoAction.SEND -> listOfNotNull(
        IntentCompat.getParcelableExtra(intent, Intent.EXTRA_STREAM, Uri::class.java),
    ).ifEmpty { clipAddresses(intent.clipData) }
    IncomingPhotoAction.SEND_MULTIPLE ->
        IntentCompat.getParcelableArrayListExtra(intent, Intent.EXTRA_STREAM, Uri::class.java).orEmpty()
            .ifEmpty { clipAddresses(intent.clipData) }
}

private fun clipAddresses(clip: ClipData?): List<Uri> =
    if (clip == null) emptyList() else (0 until clip.itemCount).mapNotNull { clip.getItemAt(it).uri }

/** True when [uri] names a content provider of this app, by its authority's name or by what the system resolves it to. */
private fun isOwnProvider(uri: Uri, ownPackage: String, packageManager: PackageManager?): Boolean {
    // An authority may carry a user id in front ("10@authority"); the system serves the part after it.
    val authority = uri.authority?.substringAfterLast('@') ?: return false
    val own = ownPackage.lowercase()
    val name = authority.lowercase()
    if (name == own || name.startsWith("$own.")) return true
    // A provider that is not visible to Runout, or that is not found, is not Runout's own.
    val owner = runCatching { packageManager?.resolveContentProvider(authority, 0)?.packageName }.getOrNull()
    return owner == ownPackage
}
