package com.runout.app

import android.content.ClipData
import android.content.ComponentName
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import androidx.test.core.app.ApplicationProvider
import com.runout.app.navigation.IncomingPhoto
import com.runout.app.navigation.IncomingPhotoRefusal
import com.runout.app.ui.SettleBackgroundWorkRule
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** What the activity makes of the intents other apps send it, and that the manifest offers it only for photos. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class IncomingPhotoIntentTest {
    // The activity offers the shared photo to the app's state (a snapshot write) when it is created; the rule lets the
    // hand-over that write queues on Compose's UI dispatcher run before the test runner empties the main looper.
    @get:Rule
    val settleBackgroundWork = SettleBackgroundWorkRule()

    private val ownPackage = "com.runout.app"
    private val photo = Uri.parse("content://media/external/images/media/42")
    private val other = Uri.parse("content://media/external/images/media/43")

    private fun share(type: String?, vararg uris: Uri): Intent = Intent(Intent.ACTION_SEND).apply {
        this.type = type
        if (uris.isNotEmpty()) putExtra(Intent.EXTRA_STREAM, uris.first())
    }

    private fun shareMany(type: String?, vararg uris: Uri): Intent = Intent(Intent.ACTION_SEND_MULTIPLE).apply {
        this.type = type
        putParcelableArrayListExtra(Intent.EXTRA_STREAM, ArrayList(uris.toList()))
    }

    private fun view(type: String, uri: Uri): Intent = Intent(Intent.ACTION_VIEW).setDataAndType(uri, type)

    private fun incoming(intent: Intent?) = incomingPhotoFromIntent(intent, ownPackage)

    @Test
    fun aShareOfOnePhotoIsAPhoto() {
        assertEquals(IncomingPhoto.Image(photo.toString(), hadSeveral = false), incoming(share("image/jpeg", photo)))
    }

    @Test
    fun aShareOfSeveralPhotosIsTheFirstWithANote() {
        assertEquals(
            IncomingPhoto.Image(photo.toString(), hadSeveral = true),
            incoming(shareMany("image/*", photo, other)),
        )
    }

    @Test
    fun anOpenWithIsAPhoto() {
        assertEquals(IncomingPhoto.Image(photo.toString(), hadSeveral = false), incoming(view("image/png", photo)))
    }

    @Test
    fun theClipOfAShareIsReadWhenTheStreamExtraIsMissing() {
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "image/jpeg"
            clipData = ClipData.newRawUri("photo", photo)
        }
        assertEquals(IncomingPhoto.Image(photo.toString(), hadSeveral = false), incoming(intent))
    }

    @Test
    fun aFileAddressIsRefusedInAShareAndInAnOpenWith() {
        val file = Uri.parse("file:///data/data/com.runout.app/databases/runout.db")
        val refused = IncomingPhoto.Refused(IncomingPhotoRefusal.SOURCE_NOT_ALLOWED)
        assertEquals(refused, incoming(share("image/jpeg", file)))
        assertEquals(refused, incoming(shareMany("image/*", file, photo)))
        assertEquals(refused, incoming(view("image/jpeg", file)))
    }

    @Test
    fun aShareOfAnythingButAnImageIsRefused() {
        val refused = IncomingPhoto.Refused(IncomingPhotoRefusal.NOT_AN_IMAGE)
        assertEquals(refused, incoming(share("text/plain", photo)))
        assertEquals(refused, incoming(share(null, photo)))
        assertEquals(refused, incoming(view("application/pdf", photo)))
    }

    @Test
    fun aShareWithNothingToOpenIsNoPhoto() {
        assertEquals(IncomingPhoto.Refused(IncomingPhotoRefusal.NO_PHOTO), incoming(share("image/jpeg")))
        assertEquals(IncomingPhoto.Refused(IncomingPhotoRefusal.NO_PHOTO), incoming(shareMany("image/*")))
    }

    @Test
    fun aStreamExtraOfTheWrongKindIsNoPhotoAndNeverACrash() {
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "image/jpeg"
            putExtra(Intent.EXTRA_STREAM, "content://media/external/images/media/42")
        }
        assertEquals(IncomingPhoto.Refused(IncomingPhotoRefusal.NO_PHOTO), incoming(intent))

        val badBundle = Intent(Intent.ACTION_SEND).apply {
            type = "image/jpeg"
            putExtra(Intent.EXTRA_STREAM, Bundle())
        }
        assertEquals(IncomingPhoto.Refused(IncomingPhotoRefusal.NO_PHOTO), incoming(badBundle))
    }

    @Test
    fun anAddressOnRunoutsOwnProvidersIsRefused() {
        val refused = IncomingPhoto.Refused(IncomingPhotoRefusal.SOURCE_NOT_ALLOWED)
        for (address in listOf(
            "content://com.runout.app.fileprovider/camera_temp/capture_1.jpg",
            "content://COM.RUNOUT.APP.fileprovider/camera_temp/capture_1.jpg",
            "content://0@com.runout.app.fileprovider/camera_temp/capture_1.jpg",
            "content://com.runout.app/x",
        )) {
            assertEquals(refused, incoming(share("image/jpeg", Uri.parse(address))), address)
        }
        // Another app's provider, even one whose name merely starts alike, is fine.
        assertEquals(
            IncomingPhoto.Image("content://com.runout.apparel.provider/1", hadSeveral = false),
            incoming(share("image/jpeg", Uri.parse("content://com.runout.apparel.provider/1"))),
        )
    }

    @Test
    fun anAuthorityTheSystemResolvesToThisPackageIsRefusedWhateverItIsCalled() {
        val pm = ApplicationProvider.getApplicationContext<android.content.Context>().packageManager
        shadowOf(pm).addOrUpdateProvider(
            android.content.pm.ProviderInfo().apply {
                authority = "shared.pictures.alias"
                packageName = ownPackage
                name = "com.runout.app.SomeProvider"
                applicationInfo = android.content.pm.ApplicationInfo().apply { packageName = ownPackage }
            },
        )
        val intent = share("image/jpeg", Uri.parse("content://shared.pictures.alias/1"))

        assertEquals(
            IncomingPhoto.Refused(IncomingPhotoRefusal.SOURCE_NOT_ALLOWED),
            incomingPhotoFromIntent(intent, ownPackage, pm),
        )
        assertEquals(
            IncomingPhoto.Image("content://shared.pictures.alias/1", hadSeveral = false),
            incomingPhotoFromIntent(intent, ownPackage),
            "without the package manager only the name is checked",
        )
    }

    @Test
    fun anAuthorityOfAnotherPackageOrOfNoneIsNotRefused() {
        val pm = ApplicationProvider.getApplicationContext<android.content.Context>().packageManager
        shadowOf(pm).addOrUpdateProvider(
            android.content.pm.ProviderInfo().apply {
                authority = "other.gallery.media"
                packageName = "com.example.gallery"
                name = "com.example.gallery.Provider"
                applicationInfo = android.content.pm.ApplicationInfo().apply { packageName = "com.example.gallery" }
            },
        )
        for (address in listOf("content://other.gallery.media/1", "content://nobody.knows.this/1")) {
            assertEquals(
                IncomingPhoto.Image(address, hadSeveral = false),
                incomingPhotoFromIntent(share("image/jpeg", Uri.parse(address)), ownPackage, pm),
                address,
            )
        }
    }

    @Test
    fun otherIntentsAreNotPhotos() {
        assertNull(incoming(null))
        assertNull(incoming(Intent(Intent.ACTION_MAIN)))
        assertNull(incoming(Intent()))
        assertNull(incoming(Intent(Intent.ACTION_SENDTO).apply { type = "image/jpeg" }))
    }

    // ---- the manifest ---------------------------------------------------------------------------------------------

    private val packageManager get() = ApplicationProvider.getApplicationContext<android.content.Context>().packageManager

    private fun activitiesFor(intent: Intent): List<String> =
        packageManager.queryIntentActivities(intent, PackageManager.MATCH_DEFAULT_ONLY).map { it.activityInfo.name }

    private val mainActivity = MainActivity::class.java.name

    @Test
    fun theManifestOffersRunoutForSharedAndOpenedImages() {
        assertTrue(mainActivity in activitiesFor(share("image/jpeg", photo)))
        assertTrue(mainActivity in activitiesFor(share("image/*", photo)))
        assertTrue(mainActivity in activitiesFor(shareMany("image/png", photo, other)))
        assertTrue(mainActivity in activitiesFor(view("image/jpeg", photo)))
    }

    @Test
    fun theManifestDoesNotOfferRunoutForOtherTypesOrForFilePaths() {
        assertTrue(mainActivity !in activitiesFor(share("text/plain", photo)))
        assertTrue(mainActivity !in activitiesFor(share("video/mp4", photo)))
        assertTrue(mainActivity !in activitiesFor(view("application/pdf", photo)))
        assertTrue(mainActivity !in activitiesFor(view("image/jpeg", Uri.parse("file:///sdcard/photo.jpg"))))
        assertTrue(mainActivity !in activitiesFor(view("image/jpeg", Uri.parse("https://example.com/photo.jpg"))))
    }

    @Test
    fun theImageFiltersAreNotBrowsableAndAskForNoPermission() {
        val info = packageManager.getPackageInfo(ownPackage, PackageManager.GET_PERMISSIONS)
        val requested = info.requestedPermissions?.toList().orEmpty()
        assertTrue("android.permission.CAMERA" in requested, "the camera permission is still asked for")
        assertEquals(
            listOf("android.permission.CAMERA"),
            requested.filter { it.startsWith("android.permission.") },
            "sharing needs no permission of its own: no storage or media access",
        )

        val browsable = Intent(Intent.ACTION_VIEW).addCategory(Intent.CATEGORY_BROWSABLE)
            .setDataAndType(photo, "image/jpeg")
        assertTrue(mainActivity !in activitiesFor(browsable), "a web page cannot start the activity")
    }

    @Test
    fun theActivityStartedByAShareHoldsThePhotoUntilTheAppTakesIt() {
        val controller = Robolectric.buildActivity(MainActivity::class.java, share("image/jpeg", photo)).create()
        val activity = controller.get()
        assertEquals(IncomingPhoto.Image(photo.toString(), hadSeveral = false), activity.incomingPhotos.pending)
        assertEquals(ComponentName(ownPackage, mainActivity).className, activity.componentName.className)
    }

    @Test
    fun anActivityRestoredByTheSystemIgnoresTheShareItWasStartedWith() {
        val intent = share("image/jpeg", photo)
        val activity = Robolectric.buildActivity(MainActivity::class.java, intent).create(Bundle()).get()
        assertNull(activity.incomingPhotos.pending)
    }

    @Test
    fun aShareToAnActivityThatIsAlreadyOpenArrivesThroughNewIntent() {
        val controller = Robolectric.buildActivity(MainActivity::class.java, Intent(Intent.ACTION_MAIN)).create()
        val activity = controller.get()
        assertNull(activity.incomingPhotos.pending)

        controller.newIntent(share("image/jpeg", photo))
        assertEquals(IncomingPhoto.Image(photo.toString(), hadSeveral = false), activity.incomingPhotos.pending)
    }

    @Test
    fun theOldShareTheSystemHandsOverFromTheRecentAppsListIsNotANewOne() {
        val intent = share("image/jpeg", photo).addFlags(Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY)
        val activity = Robolectric.buildActivity(MainActivity::class.java, intent).create().get()
        assertNull(activity.incomingPhotos.pending)
    }
}
