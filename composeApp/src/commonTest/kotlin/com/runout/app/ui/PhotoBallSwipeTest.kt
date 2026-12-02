package com.runout.app.ui

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class PhotoBallSwipeTest {

    @Test
    fun swipeCommitThresholdClampsWithinMinMaxAndNarrowRowBounds() {
        // Typical phone width (1080 px row at 3x density -> min 288 px, max 432 px; 36% = 388.8 px)
        val phoneThreshold = computeSwipeRemoveCommitThresholdPx(
            rowWidthPx = 1080f,
            minThresholdPx = 288f,
            maxThresholdPx = 432f,
        )
        assertEquals(1080f * SWIPE_REMOVE_COMMIT_FRACTION, phoneThreshold, 0.01f)

        // Wide tablet row clamps at maxThresholdPx
        val tabletThreshold = computeSwipeRemoveCommitThresholdPx(
            rowWidthPx = 2400f,
            minThresholdPx = 288f,
            maxThresholdPx = 432f,
        )
        assertEquals(432f, tabletThreshold, 0.01f)

        // Very narrow split-screen row stays reachable at <= 60% of row width
        val narrowThreshold = computeSwipeRemoveCommitThresholdPx(
            rowWidthPx = 300f,
            minThresholdPx = 288f,
            maxThresholdPx = 432f,
        )
        assertEquals(180f, narrowThreshold, 0.01f)
    }

    @Test
    fun swipeArmsOnlyOnLeftwardDragAtOrBeyondThreshold() {
        val threshold = 120f
        assertFalse(isSwipeRemoveArmed(offsetX = 0f, commitThresholdPx = threshold))
        assertFalse(isSwipeRemoveArmed(offsetX = 150f, commitThresholdPx = threshold))
        assertFalse(isSwipeRemoveArmed(offsetX = -119.5f, commitThresholdPx = threshold))
        assertTrue(isSwipeRemoveArmed(offsetX = -120f, commitThresholdPx = threshold))
        assertTrue(isSwipeRemoveArmed(offsetX = -180f, commitThresholdPx = threshold))
    }
}
