package com.runout.app.navigation

import com.runout.app.camera.GALLERY_PHOTO_UNREADABLE_MESSAGE
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.test.assertIs

class IncomingPhotoTest {
    private val photo = "content://media/external/images/media/42"
    private val other = "content://media/external/images/media/43"

    private fun refused(reason: IncomingPhotoRefusal) = IncomingPhoto.Refused(reason)

    @Test
    fun aSharedImageIsOpenedWhateverTheImageType() {
        for (type in listOf("image/jpeg", "image/png", "image/webp", "image/heic", "image/*", "IMAGE/JPEG", "image/jpeg; charset=binary")) {
            assertEquals(IncomingPhoto.Image(photo, hadSeveral = false), incomingPhotoFor(IncomingPhotoAction.SEND, type, listOf(photo)), type)
        }
    }

    @Test
    fun anOpenWithOfAnImageIsOpened() {
        assertEquals(
            IncomingPhoto.Image(photo, hadSeveral = false),
            incomingPhotoFor(IncomingPhotoAction.VIEW, "image/jpeg", listOf(photo)),
        )
    }

    @Test
    fun severalSharedImagesOpenTheFirstAndSayThereWereMore() {
        assertEquals(
            IncomingPhoto.Image(photo, hadSeveral = true),
            incomingPhotoFor(IncomingPhotoAction.SEND_MULTIPLE, "image/*", listOf(photo, other)),
        )
        assertEquals(
            IncomingPhoto.Image(photo, hadSeveral = false),
            incomingPhotoFor(IncomingPhotoAction.SEND_MULTIPLE, "image/*", listOf(photo)),
            "one photo in a multiple share is just a photo",
        )
        assertEquals(
            IncomingPhoto.Image(photo, hadSeveral = true),
            incomingPhotoFor(IncomingPhotoAction.SEND, "image/jpeg", listOf(photo, other)),
        )
    }

    @Test
    fun anOpenWithIsForOnePhotoWhateverElseCame() {
        assertEquals(
            IncomingPhoto.Image(photo, hadSeveral = false),
            incomingPhotoFor(IncomingPhotoAction.VIEW, "image/png", listOf(photo, other)),
        )
    }

    @Test
    fun onlyTheFirstOfSeveralIsLookedAt() {
        assertEquals(
            refused(IncomingPhotoRefusal.SOURCE_NOT_ALLOWED),
            incomingPhotoFor(IncomingPhotoAction.SEND_MULTIPLE, "image/*", listOf("file:///data/photo.jpg", other)),
            "a refused first address is not skipped for a later good one",
        )
    }

    @Test
    fun aFileAddressAndAnyOtherSchemeAreRefused() {
        val refusedAddresses = listOf(
            "file:///storage/emulated/0/photo.jpg",
            "FILE:///data/data/com.example/files/secret.jpg",
            "file:/data/photo.jpg",
            "http://example.com/photo.jpg",
            "https://example.com/photo.jpg",
            "ftp://example.com/photo.jpg",
            "android.resource://com.example/drawable/photo",
            "intent:#Intent;end",
            "/storage/emulated/0/photo.jpg",
            "photo.jpg",
            "javascript:alert(1)",
            "contentx://media/1",
            " content://media/1",
            "://media/1",
        )
        for (address in refusedAddresses) {
            for (action in IncomingPhotoAction.entries) {
                assertEquals(
                    refused(IncomingPhotoRefusal.SOURCE_NOT_ALLOWED),
                    incomingPhotoFor(action, "image/jpeg", listOf(address)),
                    "$action $address",
                )
            }
        }
    }

    @Test
    fun aContentAddressInAnyCaseIsAccepted() {
        assertEquals(
            IncomingPhoto.Image("CONTENT://media/1", hadSeveral = false),
            incomingPhotoFor(IncomingPhotoAction.SEND, "image/jpeg", listOf("CONTENT://media/1")),
        )
    }

    @Test
    fun aTypeThatIsNotAnImageIsRefusedWhateverTheAddress() {
        for (type in listOf("text/plain", "application/pdf", "video/mp4", "*/*", "image", "image/", "", " ", null)) {
            assertEquals(
                refused(IncomingPhotoRefusal.NOT_AN_IMAGE),
                incomingPhotoFor(IncomingPhotoAction.SEND, type, listOf(photo)),
                "type $type",
            )
        }
        assertEquals(
            refused(IncomingPhotoRefusal.NOT_AN_IMAGE),
            incomingPhotoFor(IncomingPhotoAction.VIEW, "application/pdf", listOf("file:///x.pdf")),
            "the type is judged first",
        )
    }

    @Test
    fun noAddressIsNoPhoto() {
        for (action in IncomingPhotoAction.entries) {
            assertEquals(refused(IncomingPhotoRefusal.NO_PHOTO), incomingPhotoFor(action, "image/jpeg", emptyList()), "$action")
            assertEquals(refused(IncomingPhotoRefusal.NO_PHOTO), incomingPhotoFor(action, "image/jpeg", listOf("  ")), "$action blank")
        }
    }

    @Test
    fun theRefusalsAreToldInPlainSentences() {
        assertEquals(
            "Runout can only open photos shared from your gallery or another app.",
            incomingPhotoMessage(IncomingPhotoRefusal.SOURCE_NOT_ALLOWED),
        )
        assertEquals(INCOMING_PHOTO_REFUSED_MESSAGE, incomingPhotoMessage(IncomingPhotoRefusal.NOT_AN_IMAGE))
        assertEquals(GALLERY_PHOTO_UNREADABLE_MESSAGE, incomingPhotoMessage(IncomingPhotoRefusal.NO_PHOTO))
        assertEquals("Runout opened the first of the photos you shared.", INCOMING_PHOTO_FIRST_ONLY_MESSAGE)
    }

    @Test
    fun theInboxKeepsTheNewestPhotoUntilItIsTaken() {
        val inbox = IncomingPhotoInbox { Result.failure(IllegalStateException("not used")) }
        assertNull(inbox.pending)
        val first = IncomingPhoto.Image(photo, hadSeveral = false)
        val second = IncomingPhoto.Image(other, hadSeveral = false)

        inbox.offer(first)
        inbox.offer(second)
        inbox.consume(first)
        assertEquals(second, inbox.pending, "a photo that arrived meanwhile is not dropped by taking the older one")

        inbox.consume(second)
        assertNull(inbox.pending)
    }

    @Test
    fun aReaderThatNeverReturnsIsGivenUpOnAfterTheTimeoutAndTheResultIsAFailure() = runTest {
        val hangs = IncomingPhotoReader { awaitCancellation() }

        val result = readIncomingPhoto(hangs, photo)

        assertTrue(result.isFailure)
        assertIs<kotlinx.coroutines.TimeoutCancellationException>(result.exceptionOrNull())
        assertEquals(INCOMING_PHOTO_READ_TIMEOUT_MS, currentTime, "it waited the timeout, in virtual time, and no longer")
        assertEquals(15_000L, INCOMING_PHOTO_READ_TIMEOUT_MS)
    }

    @Test
    fun aReaderThatFailsOrThrowsGivesAFailureAndNeverAnException() = runTest {
        val failing = IncomingPhotoReader { Result.failure(IllegalStateException("revoked")) }
        val throwing = IncomingPhotoReader { throw IllegalArgumentException("revoked") }

        assertTrue(readIncomingPhoto(failing, photo).isFailure)
        assertTrue(readIncomingPhoto(throwing, photo).isFailure)
    }
}
