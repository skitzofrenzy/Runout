package com.runout.app.camera

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** What Take photo does for each state of the camera permission. */
class TakePhotoPermissionTest {

    /** A camera permission the test controls; the system's answer is given through [answer]. */
    private class FakePermission(
        override var isGranted: Boolean = false,
        override var isPermanentlyDenied: Boolean = false,
    ) : CameraPermissionState {
        var requests = 0
        var settingsOpened = 0
        lateinit var flow: TakePhotoFlow

        override fun request() {
            requests++
        }

        override fun openSettings() {
            settingsOpened++
        }

        /** The player answers the system's question. */
        fun answer(granted: Boolean) {
            isGranted = granted
            flow.onPermissionResult(granted)
        }
    }

    private class Harness(val permission: FakePermission) {
        var cameraLaunches = 0
        val flow = TakePhotoFlow { cameraLaunches++ }.also {
            it.bind(permission)
            permission.flow = it
        }
    }

    @Test
    fun grantedPermissionOpensTheCameraAtOnce() {
        assertEquals(TakePhotoStep.LAUNCH_CAMERA, takePhotoStepFor(permissionGranted = true))
    }

    @Test
    fun missingPermissionExplainsBeforeAsking() {
        assertEquals(TakePhotoStep.EXPLAIN_THEN_ASK, takePhotoStepFor(permissionGranted = false))
    }

    @Test
    fun grantedAnswerLeavesNoDenial() {
        assertNull(denialAfterAnswer(granted = true, permanentlyDenied = false))
        assertNull(denialAfterAnswer(granted = true, permanentlyDenied = true))
    }

    @Test
    fun refusalThatCanBeAskedAgainOffersImportOnly() {
        val denial = denialAfterAnswer(granted = false, permanentlyDenied = false)
        assertEquals(CameraDenial.DENIED, denial)
        assertFalse(denial!!.offersOpenSettings)
    }

    @Test
    fun refusalTheSystemWillNotAskAgainAlsoOffersSettings() {
        val denial = denialAfterAnswer(granted = false, permanentlyDenied = true)
        assertEquals(CameraDenial.DENIED_PERMANENTLY, denial)
        assertTrue(denial!!.offersOpenSettings)
    }

    @Test
    fun deniedMessageIsThePlainSentenceWithTheNextStep() {
        assertEquals(
            "Runout needs the camera to take a photo. You can import one from your gallery instead.",
            TAKE_PHOTO_DENIED_MESSAGE,
        )
    }

    @Test
    fun startWithPermissionOpensTheCameraWithoutADialog() {
        val h = Harness(FakePermission(isGranted = true))
        h.flow.start()
        assertEquals(1, h.cameraLaunches)
        assertFalse(h.flow.showRationale)
        assertEquals(0, h.permission.requests)
    }

    @Test
    fun startWithoutPermissionShowsTheRationaleAndAsksNothingYet() {
        val h = Harness(FakePermission())
        h.flow.start()
        assertTrue(h.flow.showRationale)
        assertEquals(0, h.permission.requests)
        assertEquals(0, h.cameraLaunches)
    }

    @Test
    fun allowingInTheDialogAsksTheSystemAndOpensTheCameraOnGrant() {
        val h = Harness(FakePermission())
        h.flow.start()
        h.flow.confirmRationale()
        assertFalse(h.flow.showRationale)
        assertEquals(1, h.permission.requests)
        h.permission.answer(granted = true)
        assertEquals(1, h.cameraLaunches)
        assertNull(h.flow.denial)
    }

    @Test
    fun notNowKeepsTheScreenAsItWasAndAsksNothing() {
        val h = Harness(FakePermission())
        h.flow.start()
        h.flow.dismissRationale()
        assertFalse(h.flow.showRationale)
        assertNull(h.flow.denial)
        assertEquals(0, h.permission.requests)
        assertEquals(0, h.cameraLaunches)
    }

    @Test
    fun refusalStaysOnTheScreenWithTheDenial() {
        val h = Harness(FakePermission())
        h.flow.start()
        h.flow.confirmRationale()
        h.permission.answer(granted = false)
        assertEquals(CameraDenial.DENIED, h.flow.denial)
        assertEquals(0, h.cameraLaunches)
    }

    @Test
    fun refusalWithNoFurtherQuestionOffersSettings() {
        val h = Harness(FakePermission(isPermanentlyDenied = true))
        h.flow.start()
        h.flow.confirmRationale()
        h.permission.answer(granted = false)
        assertEquals(CameraDenial.DENIED_PERMANENTLY, h.flow.denial)
        h.flow.openSettings()
        assertEquals(1, h.permission.settingsOpened)
    }

    @Test
    fun tappingTakePhotoAgainClearsTheDenialAndExplainsAgain() {
        val h = Harness(FakePermission())
        h.flow.start()
        h.flow.confirmRationale()
        h.permission.answer(granted = false)
        h.flow.start()
        assertNull(h.flow.denial)
        assertTrue(h.flow.showRationale)
    }

    @Test
    fun allowingInSettingsLetsTheNextTapOpenTheCamera() {
        val h = Harness(FakePermission(isPermanentlyDenied = true))
        h.flow.start()
        h.flow.confirmRationale()
        h.permission.answer(granted = false)
        h.permission.isGranted = true
        h.permission.isPermanentlyDenied = false
        h.flow.start()
        assertEquals(1, h.cameraLaunches)
        assertNull(h.flow.denial)
    }

    @Test
    fun importingInsteadClearsTheDenial() {
        val h = Harness(FakePermission())
        h.flow.start()
        h.flow.confirmRationale()
        h.permission.answer(granted = false)
        h.flow.clearDenial()
        assertNull(h.flow.denial)
    }

    @Test
    fun playerFacingPhotoMessagesArePlainSentences() {
        val messages = listOf(
            CAMERA_UNAVAILABLE_MESSAGE,
            CAPTURED_PHOTO_UNREADABLE_MESSAGE,
            GALLERY_PHOTO_UNREADABLE_MESSAGE,
            GALLERY_UNAVAILABLE_MESSAGE,
            PHOTO_ANALYSIS_FAILED_MESSAGE,
            SAMPLE_PHOTO_FAILED_MESSAGE,
            TAKE_PHOTO_DENIED_MESSAGE,
        )
        for (m in messages) {
            assertTrue(m.endsWith("."), "A plain sentence: $m")
            assertFalse(m.contains("Exception", ignoreCase = true), m)
            assertFalse(m.contains("android.", ignoreCase = true), m)
            assertFalse(m.contains("Denial", ignoreCase = true), m)
        }
    }
}
