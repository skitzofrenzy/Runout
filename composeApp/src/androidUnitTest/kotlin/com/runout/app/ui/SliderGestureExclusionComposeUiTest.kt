package com.runout.app.ui

import android.graphics.Rect
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import androidx.activity.ComponentActivity
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.platform.AndroidUiDispatcher
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** A slider keeps the system Back swipe off its row, so a drag that starts at a screen edge moves the slider. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w384dp-h800dp-xxhdpi")
class SliderGestureExclusionComposeUiTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    /**
     * Background work started by other tests can finish just after one ends; its result is handed to the main thread
     * through Compose's shared UI dispatcher. Keep the main looper turning for a moment so late results land here
     * instead of stalling a later test.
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

    private fun exclusionRects(view: View): List<Rect> {
        val own = view.systemGestureExclusionRects
        val group = view as? ViewGroup ?: return own
        return own + (0 until group.childCount).flatMap { exclusionRects(group.getChildAt(it)) }
    }

    @Test
    fun theSliderRowIsExcludedFromTheSystemGestures() {
        composeRule.setContent {
            MaterialTheme(colorScheme = RunoutDarkColorScheme) {
                RunoutSlider(
                    value = 0f,
                    onValueChange = {},
                    valueRange = 0f..1f,
                    steps = 0,
                    valueText = { it.toString() },
                    label = "Timeline",
                )
            }
        }
        composeRule.waitForIdle()

        val rects = exclusionRects(composeRule.activity.window.decorView)
        assertEquals("one exclusion rectangle for the slider row", 1, rects.size)
        val density = composeRule.activity.resources.displayMetrics.density
        assertTrue("the row is at least 48 dp high", rects.single().height() >= 48 * density - 1)
        assertTrue("the row spans the full width", rects.single().width() >= 384 * density - 1)
    }

    private companion object {
        const val DRAIN_ROUNDS = 60
        const val DRAIN_PAUSE_MS = 25L
    }
}
