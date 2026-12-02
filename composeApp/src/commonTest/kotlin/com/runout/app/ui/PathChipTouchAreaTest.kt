package com.runout.app.ui

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class PathChipTouchAreaTest {
    /** A 100 by 48 box with a 100 by 21 pill in the middle of it: 13.5 above and below. */
    private val outer = Rect(0f, 0f, 100f, 48f)
    private val pill = Rect(0f, 13.5f, 100f, 34.5f)

    @Test
    fun withNothingToKeepClearOfTheWholeBoxTakesPresses() {
        assertEquals(outer, pathChipTouchRect(pill, outer, emptyList()))
    }

    @Test
    fun aBlockedAreaBelowCutsTheTargetShortOfItButKeepsTheRoomAbove() {
        val ball = Rect(20f, 40f, 60f, 80f)

        val touch = pathChipTouchRect(pill, outer, listOf(ball))

        assertEquals(Rect(0f, 0f, 100f, 40f), touch)
    }

    @Test
    fun aBlockedAreaAboveCutsTheTargetShortOfItButKeepsTheRoomBelow() {
        val pocket = Rect(10f, -30f, 50f, 8f)

        val touch = pathChipTouchRect(pill, outer, listOf(pocket))

        assertEquals(Rect(0f, 8f, 100f, 48f), touch)
    }

    @Test
    fun theClothOverlappingThePillStillLeavesTheRoomOnTheOtherSide() {
        // The cloth starts 3 above the pill's lower edge: nothing below it is free, the room above still is.
        val cloth = Rect(-50f, 31.5f, 400f, 300f)

        val touch = pathChipTouchRect(pill, outer, listOf(cloth))

        assertEquals(Rect(0f, 0f, 100f, 34.5f), touch)
    }

    @Test
    fun aBlockedAreaOverThePillLeavesThePillAlone() {
        val ballUnderThePill = Rect(30f, 5f, 70f, 45f)

        val touch = pathChipTouchRect(pill, outer, listOf(ballUnderThePill))

        // It is not above or below the pill alone: it covers it. The room above and below stops at the pill.
        assertEquals(pill, touch)
    }

    @Test
    fun theTargetNeverShrinksBelowThePillWhateverIsBlocked() {
        val blockers = listOf(
            Rect(-20f, -20f, 120f, 70f),
            Rect(40f, 0f, 60f, 48f),
            Rect(0f, 30f, 100f, 31f),
        )

        val touch = pathChipTouchRect(pill, outer, blockers)

        assertTrue(touch.left <= pill.left && touch.top <= pill.top && touch.right >= pill.right && touch.bottom >= pill.bottom)
        assertTrue(touch.left >= outer.left && touch.top >= outer.top && touch.right <= outer.right && touch.bottom <= outer.bottom)
    }

    @Test
    fun blockedAreasFarFromTheBoxAreIgnored() {
        val far = listOf(Rect(300f, 300f, 340f, 340f), Rect(0f, 100f, 100f, 140f), Rect(-90f, 0f, -10f, 48f))

        assertEquals(outer, pathChipTouchRect(pill, outer, far))
    }

    @Test
    fun aNarrowPillIsGivenWidthAsWellAsHeightUnlessSomethingIsBesideIt() {
        val narrowOuter = Rect(0f, 0f, 48f, 48f)
        val narrowPill = Rect(10f, 13.5f, 38f, 34.5f)

        assertEquals(narrowOuter, pathChipTouchRect(narrowPill, narrowOuter, emptyList()))
        val beside = Rect(-30f, 0f, 8f, 48f)
        assertEquals(Rect(8f, 0f, 48f, 48f), pathChipTouchRect(narrowPill, narrowOuter, listOf(beside)))
    }

    @Test
    fun theTouchAreasHoldTheClothAndASquareRoundEachCircle() {
        val geometry = TableCanvasGeometry(
            railPaddingPx = 20f,
            pxPerMeter = 100f,
            playLeft = 50f,
            playTop = 40f,
            playWidth = 200f,
            playHeight = 100f,
        )

        val areas = tableTouchAreas(
            geometry = geometry,
            canvasSize = Size(300f, 180f),
            zoomScale = 1f,
            panOffset = Offset.Zero,
            circles = listOf(TouchCircle(Offset(10f, 20f), 5f)),
        )

        assertEquals(listOf(Rect(50f, 40f, 250f, 140f), Rect(5f, 15f, 15f, 25f)), areas)
    }

    @Test
    fun theClothFollowsTheZoomAndPan() {
        val geometry = TableCanvasGeometry(
            railPaddingPx = 20f,
            pxPerMeter = 100f,
            playLeft = 50f,
            playTop = 40f,
            playWidth = 200f,
            playHeight = 100f,
        )

        val cloth = tableTouchAreas(geometry, Size(300f, 180f), 2f, Offset(10f, -6f), emptyList()).single()

        // About the middle of the canvas (150, 90): x = 150 + (50 - 150) * 2 + 10, y = 90 + (40 - 90) * 2 - 6.
        assertEquals(Rect(-40f, -16f, 360f, 184f), cloth)
    }
}
