package com.runout.app.ui

import android.content.pm.ActivityInfo
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import kotlin.test.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * The fullscreen table's orientation lock on a real activity: landscape while the table is up, and on leaving it the screen
 * returns to the orientation the app had, also with auto-rotate off. What a particular phone does with the request (the
 * display turning, a system that keeps the last forced rotation) needs a device.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xxhdpi")
class LockLandscapeEffectComposeUiTest {

    @get:Rule(order = 0)
    val settleBackgroundWork = SettleBackgroundWorkRule()

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private var locked by mutableStateOf(false)

    private fun launch(autoRotate: Boolean) {
        Settings.System.putInt(
            composeRule.activity.contentResolver,
            Settings.System.ACCELEROMETER_ROTATION,
            if (autoRotate) 1 else 0,
        )
        composeRule.setContent { LockLandscapeEffect(lockLandscape = locked) }
        composeRule.waitForIdle()
    }

    private fun orientation() = composeRule.activity.requestedOrientation

    @Test
    fun theTableIsLockedToLandscapeAndLeavingGivesTheOldRequestBackWithAutoRotateOn() {
        launch(autoRotate = true)
        assertEquals(ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED, orientation(), "nothing is asked for before the table")

        locked = true
        composeRule.waitForIdle()
        assertEquals(ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE, orientation())

        locked = false
        composeRule.waitForIdle()
        assertEquals(ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED, orientation())
    }

    @Test
    fun withAutoRotateOffLeavingAPortraitScreenKeepsItUpright() {
        launch(autoRotate = false)
        locked = true
        composeRule.waitForIdle()
        assertEquals(ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE, orientation())

        locked = false
        composeRule.waitForIdle()
        assertEquals(ActivityInfo.SCREEN_ORIENTATION_PORTRAIT, orientation(), "the app is not left to the system's kept rotation")
    }

    @Test
    fun anEarlierRequestOfTheAppIsTheOneThatComesBack() {
        composeRule.activity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_USER
        launch(autoRotate = true)
        locked = true
        composeRule.waitForIdle()
        locked = false
        composeRule.waitForIdle()
        assertEquals(ActivityInfo.SCREEN_ORIENTATION_USER, orientation())
    }
}
