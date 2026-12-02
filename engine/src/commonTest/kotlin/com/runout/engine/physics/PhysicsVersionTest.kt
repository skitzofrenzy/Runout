package com.runout.engine.physics

import com.runout.engine.profile.ShotAttemptRecord
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class PhysicsVersionTest {
    @Test
    fun theShotModelHasAPositiveVersionTheAppCanRead() {
        assertTrue(PHYSICS_VERSION >= 1)
    }

    @Test
    fun aCueBallMovedMoreThanFiveMillimetresIsPlaced() {
        assertEquals(0.005, ShotAttemptRecord.CUE_BALL_PLACED_MIN_METERS)
    }
}
