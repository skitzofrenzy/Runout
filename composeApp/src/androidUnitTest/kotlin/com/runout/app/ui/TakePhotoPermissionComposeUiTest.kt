package com.runout.app.ui

import android.os.Looper
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.AndroidUiDispatcher
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import com.runout.app.camera.CameraPermissionState
import com.runout.app.camera.TAKE_PHOTO_ALLOW_LABEL
import com.runout.app.camera.TAKE_PHOTO_DENIED_MESSAGE
import com.runout.app.camera.TAKE_PHOTO_IMPORT_LABEL
import com.runout.app.camera.TAKE_PHOTO_NOT_NOW_LABEL
import com.runout.app.camera.TAKE_PHOTO_OPEN_SETTINGS_LABEL
import com.runout.app.camera.TAKE_PHOTO_RATIONALE_TEXT
import com.runout.app.camera.TAKE_PHOTO_RATIONALE_TITLE
import com.runout.app.camera.rememberTakePhotoFlow
import com.runout.engine.model.BallSetProfile
import com.runout.engine.model.GameType
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** Take photo behind the camera permission: the dialog, the system's answer and what the screen says after a refusal. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w384dp-h891dp-xxhdpi")
class TakePhotoPermissionComposeUiTest {

    @get:Rule
    val composeRule = createComposeRule()

    /**
     * Background work can finish just after a test; its result is handed to the main thread through Compose's shared UI
     * dispatcher. If that hand-over is still queued when the test runner clears the main looper between tests, the
     * dispatcher keeps waiting for it and every later test that changes state from outside a composition never becomes
     * idle. Keep the main looper turning for a moment so late results land here.
     */
    @After
    fun letLateBackgroundWorkLand() {
        repeat(DRAIN_ROUNDS) {
            CoroutineScope(AndroidUiDispatcher.Main).launch { }
            shadowOf(Looper.getMainLooper()).idle()
            Thread.sleep(DRAIN_PAUSE_MS)
        }
        shadowOf(Looper.getMainLooper()).idle()
    }

    /** The system's permission question, answered by the test instead of by a dialog. */
    private class FakePermission(var permanentlyDenied: Boolean = false) : CameraPermissionState {
        var asked = 0
        var settingsOpened = 0
        var onResult: (Boolean) -> Unit = {}
        override var isGranted: Boolean = false
        override val isPermanentlyDenied: Boolean get() = permanentlyDenied

        override fun request() {
            asked++
        }

        override fun openSettings() {
            settingsOpened++
        }
    }

    private var cameraLaunches by mutableIntStateOf(0)
    private var galleryOpened by mutableIntStateOf(0)

    private fun showScreen(permission: FakePermission) {
        composeRule.setContent {
            MaterialTheme(colorScheme = RunoutDarkColorScheme) {
                val flow = rememberTakePhotoFlow(
                    launchCamera = { cameraLaunches++ },
                    rememberPermission = { onResult ->
                        permission.onResult = onResult
                        remember { permission }
                    },
                )
                var imported by remember { mutableStateOf(false) }
                Column {
                    TakePhotoRationaleDialog(flow)
                    Button(onClick = flow::start) { Text("Take photo") }
                    TakePhotoDeniedCard(
                        flow = flow,
                        onImport = {
                            galleryOpened++
                            imported = true
                        },
                    )
                    if (imported) Text("Gallery opened")
                }
            }
        }
    }

    @Test
    fun rationaleExplainsTheCameraBeforeAskingAndAllowAsksTheSystem() {
        val permission = FakePermission()
        showScreen(permission)

        composeRule.onNodeWithText("Take photo").performClick()
        composeRule.onNodeWithText(TAKE_PHOTO_RATIONALE_TITLE).assertIsDisplayed()
        composeRule.onNodeWithText(TAKE_PHOTO_RATIONALE_TEXT).assertIsDisplayed()
        assertEquals("The system must not be asked before the player has read why.", 0, permission.asked)

        composeRule.onNodeWithText(TAKE_PHOTO_ALLOW_LABEL).assertHeightIsAtLeast(48.dp).performClick()
        composeRule.waitForIdle()
        assertEquals(1, permission.asked)
        composeRule.onNodeWithText(TAKE_PHOTO_RATIONALE_TITLE).assertDoesNotExist()
    }

    @Test
    fun refusalStaysOnTheScreenWithTheMessageAndImport() {
        val permission = FakePermission()
        showScreen(permission)

        composeRule.onNodeWithText("Take photo").performClick()
        composeRule.onNodeWithText(TAKE_PHOTO_ALLOW_LABEL).performClick()
        composeRule.runOnIdle { permission.onResult(false) }
        composeRule.waitForIdle()

        composeRule.onNodeWithText(TAKE_PHOTO_DENIED_MESSAGE).assertIsDisplayed()
        composeRule.onNodeWithText(TAKE_PHOTO_IMPORT_LABEL).assertIsDisplayed().assertHeightIsAtLeast(48.dp)
        composeRule.onNodeWithText(TAKE_PHOTO_OPEN_SETTINGS_LABEL).assertDoesNotExist()
        composeRule.onNodeWithText("Take photo").assertIsDisplayed()
        assertEquals(0, cameraLaunches)

        composeRule.onNodeWithText(TAKE_PHOTO_IMPORT_LABEL).performClick()
        composeRule.waitForIdle()
        assertEquals(1, galleryOpened)
        composeRule.onNodeWithText(TAKE_PHOTO_DENIED_MESSAGE).assertDoesNotExist()
    }

    @Test
    fun permanentRefusalAlsoOffersOpenSettings() {
        val permission = FakePermission(permanentlyDenied = true)
        showScreen(permission)

        composeRule.onNodeWithText("Take photo").performClick()
        composeRule.onNodeWithText(TAKE_PHOTO_ALLOW_LABEL).performClick()
        composeRule.runOnIdle { permission.onResult(false) }
        composeRule.waitForIdle()

        composeRule.onNodeWithText(TAKE_PHOTO_DENIED_MESSAGE).assertIsDisplayed()
        composeRule.onNodeWithText(TAKE_PHOTO_IMPORT_LABEL).assertIsDisplayed()
        composeRule.onNodeWithText(TAKE_PHOTO_OPEN_SETTINGS_LABEL)
            .assertIsDisplayed()
            .assertHeightIsAtLeast(48.dp)
            .performClick()
        assertEquals(1, permission.settingsOpened)
    }

    @Test
    fun grantOpensTheCamera() {
        val permission = FakePermission()
        showScreen(permission)

        composeRule.onNodeWithText("Take photo").performClick()
        composeRule.onNodeWithText(TAKE_PHOTO_ALLOW_LABEL).performClick()
        composeRule.runOnIdle {
            permission.isGranted = true
            permission.onResult(true)
        }
        composeRule.waitForIdle()

        assertEquals(1, cameraLaunches)
        composeRule.onNodeWithText(TAKE_PHOTO_DENIED_MESSAGE).assertDoesNotExist()
    }

    @Test
    fun notNowLeavesTheScreenWithoutAMessage() {
        val permission = FakePermission()
        showScreen(permission)

        composeRule.onNodeWithText("Take photo").performClick()
        composeRule.onNodeWithText(TAKE_PHOTO_NOT_NOW_LABEL).assertHeightIsAtLeast(48.dp).performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithText(TAKE_PHOTO_RATIONALE_TITLE).assertDoesNotExist()
        composeRule.onNodeWithText(TAKE_PHOTO_DENIED_MESSAGE).assertDoesNotExist()
        assertEquals(0, permission.asked)
        assertEquals(0, cameraLaunches)
    }

    @Test
    fun allowedPermissionOpensTheCameraWithoutADialog() {
        val permission = FakePermission().apply { isGranted = true }
        showScreen(permission)

        composeRule.onNodeWithText("Take photo").performClick()
        composeRule.waitForIdle()

        assertEquals(1, cameraLaunches)
        composeRule.onNodeWithText(TAKE_PHOTO_RATIONALE_TITLE).assertDoesNotExist()
    }

    /** The photo scan itself, on a phone that has not allowed the camera: Take Table Photo explains first. */
    @Test
    fun photoScanExplainsTheCameraBeforeOpeningIt() {
        composeRule.setContent {
            MaterialTheme(colorScheme = RunoutDarkColorScheme) {
                PhotoCaptureAndConfirmScreen(
                    ballSet = BallSetProfile.standardPool(),
                    lastPlayedGameType = GameType.NINE_BALL,
                    onConfirmScannedLayout = { _, _, _, _ -> },
                )
            }
        }

        composeRule.onNodeWithText("Take Table Photo").performClick()
        composeRule.onNodeWithText(TAKE_PHOTO_RATIONALE_TITLE).assertIsDisplayed()
        composeRule.onNodeWithText(TAKE_PHOTO_NOT_NOW_LABEL).performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText(TAKE_PHOTO_RATIONALE_TITLE).assertDoesNotExist()
        composeRule.onNodeWithText("Take Table Photo").assertIsDisplayed()
    }
}

private const val DRAIN_ROUNDS = 60
private const val DRAIN_PAUSE_MS = 25L
