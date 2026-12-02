package com.runout.app.ui

import android.graphics.Bitmap
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import kotlin.math.abs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The plan ring as drawn: the arc runs round the edge of its 64 dp square, not round the figure in its centre. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xxhdpi")
class PlanRingDrawingComposeUiTest {

    @get:Rule(order = 0)
    val settleBackgroundWork = SettleBackgroundWorkRule()

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    /** The ring's pixels, drawn the way the window draws it (capturing waits for a frame the test thread never sees). */
    private fun ringPixels(): Pair<Int, (Int, Int) -> Color> {
        val bounds = composeRule.onNodeWithTag("ring").fetchSemanticsNode().boundsInWindow
        val view = composeRule.activity.window.decorView
        val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        composeRule.runOnUiThread { view.draw(android.graphics.Canvas(bitmap)) }
        val left = bounds.left.toInt()
        val top = bounds.top.toInt()
        assertEquals("the ring is square", bounds.width.toInt(), bounds.height.toInt())
        return bounds.width.toInt() to { x, y -> Color(bitmap.getPixel(left + x, top + y)) }
    }

    private fun Color.isNear(other: Color): Boolean =
        abs(red - other.red) < 0.08f && abs(green - other.green) < 0.08f && abs(blue - other.blue) < 0.08f

    @Test
    fun aFullRingIsDrawnAtTheEdgeOfItsSquare() {
        composeRule.setContent {
            MaterialTheme(colorScheme = RunoutDarkColorScheme) {
                Box(modifier = Modifier.background(Color.Black)) {
                    PlanRing(level = 1.0, you = null, lastBall = false, modifier = Modifier.testTag("ring"))
                }
            }
        }
        composeRule.waitForIdle()
        val (side, pixel) = ringPixels()
        // The 6 dp track's centre line lies 3 dp in from each edge (9 px at xxhdpi); sample on it.
        val inset = side * 9 / 192
        val samples = listOf(
            side / 2 to inset, // top
            side - 1 - inset to side / 2, // right
            side / 2 to side - 1 - inset, // bottom
            inset to side / 2, // left
        )
        for ((x, y) in samples) {
            val color = pixel(x, y)
            assertTrue("($x, $y) of $side px should be the level colour, was $color", color.isNear(RunoutColors.LevelSeries))
        }
    }

    @Test
    fun anEmptyRingShowsOnlyTheTrackAtTheEdge() {
        composeRule.setContent {
            MaterialTheme(colorScheme = RunoutDarkColorScheme) {
                Box(modifier = Modifier.background(Color.Black)) {
                    PlanRing(level = 0.0, you = null, lastBall = false, modifier = Modifier.testTag("ring"))
                }
            }
        }
        composeRule.waitForIdle()
        val (side, pixel) = ringPixels()
        val color = pixel(side / 2, side * 9 / 192)
        assertTrue("the top of the track should be the track colour, was $color", color.isNear(RunoutColors.SurfaceHigh))
    }
}
