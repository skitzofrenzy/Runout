package com.runout.app.ui

import androidx.compose.ui.unit.IntRect
import com.runout.engine.model.PlayerProfile
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import org.junit.Test

/** Where the value bubble goes, and the text it shows for each slider in the app. */
class RunoutControlsPlacementTest {

    // The numbers are pixels at a density of 1, so they read as dp.
    private val portrait = IntRect(0, 0, 384, 800)
    private val landscape = IntRect(0, 0, 1280, 600)

    private fun place(thumbX: Int, thumbY: Int, window: IntRect, width: Int = 100) = placeBubble(
        thumbX = thumbX,
        thumbY = thumbY,
        bubbleWidth = width,
        bubbleHeight = 38,
        safeArea = window,
        edgeMargin = 8,
        rise = 48,
        sideGap = 40,
        sideRise = 24,
        tailHeight = 6,
        tailInset = 20,
    )

    @Test
    fun theBubbleIsCentredAboveTheThumbInTheMiddleOfTheScreen() {
        val placed = place(thumbX = 192, thumbY = 400, window = portrait)
        assertEquals(142, placed.left)
        assertEquals(400 - 48 - 38, placed.top)
        assertEquals(50, placed.tailCenterX)
    }

    @Test
    fun aThumbAtTheLeftEndKeepsTheBubbleInsideTheWindowOn384dp() {
        val placed = place(thumbX = 10, thumbY = 400, window = portrait)
        assertEquals(8, placed.left)
        assertEquals(20, placed.tailCenterX)
    }

    @Test
    fun aThumbAtTheRightEndKeepsTheBubbleInsideTheWindowOn384dp() {
        val placed = place(thumbX = 374, thumbY = 400, window = portrait)
        assertEquals(384 - 8 - 100, placed.left)
        assertEquals(80, placed.tailCenterX)
    }

    @Test
    fun theBubbleStaysInsideAWideLandscapeWindowAtBothEnds() {
        val atStart = place(thumbX = 24, thumbY = 300, window = landscape)
        assertEquals(8, atStart.left)
        val atEnd = place(thumbX = 1256, thumbY = 300, window = landscape)
        assertEquals(1280 - 8 - 100, atEnd.left)
        assertNotNull(atEnd.tailCenterX)
    }

    @Test
    fun aThumbInTheMiddleOfAWideWindowIsCentredNotPushed() {
        val placed = place(thumbX = 640, thumbY = 300, window = landscape)
        assertEquals(590, placed.left)
        assertEquals(50, placed.tailCenterX)
    }

    @Test
    fun theTailSlidesToStayOverTheThumbWhenTheBubbleIsPushedIn() {
        val placed = place(thumbX = 40, thumbY = 400, window = portrait)
        // Pushed to the 8 dp margin, the bubble's tail sits 32 dp in, still under the thumb's x.
        assertEquals(8, placed.left)
        assertEquals(40, 8 + assertNotNull(placed.tailCenterX))
    }

    @Test
    fun theBubbleKeepsOutOfTheSystemBars() {
        val withBars = IntRect(left = 24, top = 0, right = 384 - 24, bottom = 800)
        val atStart = place(thumbX = 10, thumbY = 400, window = withBars)
        assertEquals(32, atStart.left)
        val atEnd = place(thumbX = 374, thumbY = 400, window = withBars)
        assertEquals(384 - 24 - 8 - 100, atEnd.left)
    }

    @Test
    fun withNoRoomAboveTheBubbleMovesBesideTheThumbOnTheSideWithMoreRoom() {
        val right = place(thumbX = 300, thumbY = 60, window = landscape)
        assertNull(right.tailCenterX)
        assertEquals(340, right.left)
        val left = place(thumbX = 900, thumbY = 60, window = landscape)
        assertEquals(900 - 40 - 100, left.left)
        // The middle of the 32 dp body is 24 dp above the thumb's centre: 60 - 24 - 16 = 20.
        assertEquals(20, right.top)
    }

    @Test
    fun aBesideBubbleIsStillClampedInsideTheWindow() {
        val placed = place(thumbX = 1250, thumbY = 60, window = landscape)
        assertTrue(placed.left + 100 <= 1280 - 8)
        val tight = place(thumbX = 30, thumbY = 60, window = IntRect(0, 0, 120, 600))
        assertTrue(tight.left >= 8)
    }

    @Test
    fun theThumbSitsInsideTheTrackByHalfItsWidthAtBothEnds() {
        assertEquals(10f, thumbCenterX(trackWidthPx = 300f, fraction = 0f, thumbHalfWidthPx = 10f))
        assertEquals(290f, thumbCenterX(trackWidthPx = 300f, fraction = 1f, thumbHalfWidthPx = 10f))
        assertEquals(150f, thumbCenterX(trackWidthPx = 300f, fraction = 0.5f, thumbHalfWidthPx = 10f))
        assertEquals(0.5f, fractionOf(5f, 0f..10f))
        assertEquals(0f, fractionOf(3f, 3f..3f))
    }

    @Test
    fun theSpeedBubbleShowsTheSpeedAndItsWord() {
        assertEquals("7.25 · Firm", formatSpeedBubble(7.25, AppDisplayMode.SIMPLE, unitSystem = UnitSystem.METRIC))
        assertEquals("7 · Medium", formatSpeedBubble(7.0, AppDisplayMode.SIMPLE, unitSystem = UnitSystem.METRIC))
        assertEquals("0 · Touch", formatSpeedBubble(0.0, AppDisplayMode.SIMPLE, unitSystem = UnitSystem.METRIC))
        assertEquals("10 · Power", formatSpeedBubble(10.0, AppDisplayMode.SIMPLE, unitSystem = UnitSystem.METRIC))
    }

    @Test
    fun theProSpeedBubbleAddsMetresPerSecond() {
        val mps = PlayerProfile.speedForUnits(7.25)
        val text = formatSpeedBubble(7.25, AppDisplayMode.PRO, unitSystem = UnitSystem.METRIC)
        assertTrue(text.startsWith("7.25 · Firm · "), text)
        assertTrue(text.endsWith(" m/s"), text)
        val shown = text.removePrefix("7.25 · Firm · ").removeSuffix(" m/s").toDouble()
        assertEquals(mps, shown, 0.005)
    }

    @Test
    fun theSpeedStateDescriptionIsWordsNotJustANumber() {
        assertEquals("7.25, Firm", formatSpeedStateDescription(7.25, AppDisplayMode.SIMPLE, unitSystem = UnitSystem.METRIC))
        assertTrue(formatSpeedStateDescription(7.25, AppDisplayMode.PRO, unitSystem = UnitSystem.METRIC).endsWith("metres per second"))
    }

    @Test
    fun theTimelineBubbleShowsSecondsIntoTheReplay() {
        assertEquals("1.24 s", formatTimelineBubble(0.5f, 2.48))
        assertEquals("0.00 s", formatTimelineBubble(0f, 2.48))
        assertEquals("2.48 s", formatTimelineBubble(1f, 2.48))
        assertEquals("0.00 s", formatTimelineBubble(0.7f, 0.0))
    }

    @Test
    fun theJumpLimitBubbleShowsTheSpeed() {
        assertEquals("Speed 8", formatJumpLimitBubble(8.0))
        assertEquals("Speed 5.25", formatJumpLimitBubble(5.2))
    }
}
