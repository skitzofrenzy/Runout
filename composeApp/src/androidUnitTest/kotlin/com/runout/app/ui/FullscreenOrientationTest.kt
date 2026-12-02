package com.runout.app.ui

import android.content.pm.ActivityInfo
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** Leaving the fullscreen table gives the screen back the way it was, also with auto-rotate off. */
class FullscreenOrientationTest {

    /** A screen whose display turns only when a test says so, and whose requests are logged. */
    private class FakeHost(
        var portrait: Boolean,
        var autoRotate: Boolean,
        override var requestedOrientation: Int = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED,
    ) : OrientationHost {
        private val pending = ArrayDeque<() -> Unit>()
        private var observer: (() -> Unit)? = null
        val isObserving: Boolean get() = observer != null

        override val isPortrait: Boolean get() = portrait
        override val autoRotateOn: Boolean get() = autoRotate

        override fun postDelayed(delayMs: Long, action: () -> Unit): () -> Unit {
            pending += action
            return { pending.remove(action) }
        }

        override fun observeAutoRotate(onChange: () -> Unit): () -> Unit {
            observer = onChange
            return { observer = null }
        }

        fun runNextPoll(): Unit? = pending.removeFirstOrNull()?.invoke()

        fun turnAutoRotate(on: Boolean) {
            autoRotate = on
            observer?.invoke()
        }
    }

    @Test
    fun enteringAsksForLandscape() {
        val host = FakeHost(portrait = true, autoRotate = true)
        FullscreenOrientation(host).enter()
        assertEquals(ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE, host.requestedOrientation)
    }

    @Test
    fun leavingFromPortraitAsksForPortraitThenWaitsForTheDisplayAndGivesTheEarlierRequestBack() {
        val host = FakeHost(portrait = true, autoRotate = true, requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_USER)
        val orientation = FullscreenOrientation(host)
        orientation.enter()
        host.portrait = false

        orientation.exit()
        assertEquals(ActivityInfo.SCREEN_ORIENTATION_PORTRAIT, host.requestedOrientation, "upright is asked for first")

        host.runNextPoll()
        assertEquals(ActivityInfo.SCREEN_ORIENTATION_PORTRAIT, host.requestedOrientation, "the display is still on its side")

        host.portrait = true
        host.runNextPoll()
        assertEquals(ActivityInfo.SCREEN_ORIENTATION_USER, host.requestedOrientation, "the request from before the table is back")
    }

    @Test
    fun withAutoRotateOffThePortraitRequestIsKeptUntilAutoRotateIsTurnedOn() {
        val host = FakeHost(portrait = true, autoRotate = false)
        val orientation = FullscreenOrientation(host)
        orientation.enter()
        host.portrait = false

        orientation.exit()
        host.portrait = true
        host.runNextPoll()
        assertEquals(
            ActivityInfo.SCREEN_ORIENTATION_PORTRAIT,
            host.requestedOrientation,
            "not handed back to a rotation the system may have kept",
        )
        assertEquals(true, host.isObserving)

        host.turnAutoRotate(true)
        assertEquals(ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED, host.requestedOrientation)
        assertEquals(false, host.isObserving)
    }

    @Test
    fun aDisplayThatNeverTurnsUprightIsGivenUpOnAfterThreeSeconds() {
        val host = FakeHost(portrait = true, autoRotate = true)
        val orientation = FullscreenOrientation(host)
        orientation.enter()
        host.portrait = false
        orientation.exit()

        repeat(FullscreenOrientation.MAX_POLLS) { host.runNextPoll() }
        assertEquals(ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED, host.requestedOrientation)
        assertNull(host.runNextPoll(), "nothing is left waiting")
    }

    @Test
    fun leavingATableEnteredOnItsSideGivesTheEarlierRequestBackAtOnce() {
        val host = FakeHost(portrait = false, autoRotate = false)
        val orientation = FullscreenOrientation(host)
        orientation.enter()
        orientation.exit()
        assertEquals(ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED, host.requestedOrientation)
        assertNull(host.runNextPoll(), "nothing is waiting for a display that was never turned")
    }

    @Test
    fun enteringAgainWhilePortraitIsHeldKeepsTheOriginalRequestToGoBackTo() {
        val host = FakeHost(portrait = true, autoRotate = false, requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_USER)
        val orientation = FullscreenOrientation(host)
        orientation.enter()
        host.portrait = false
        orientation.exit()
        host.portrait = true
        host.runNextPoll()

        orientation.enter()
        host.portrait = false
        orientation.exit()
        host.portrait = true
        host.runNextPoll()
        host.turnAutoRotate(true)

        assertEquals(ActivityInfo.SCREEN_ORIENTATION_USER, host.requestedOrientation)
    }

    @Test
    fun releaseGivesTheEarlierRequestBackWhateverTheStateAndLeavesNothingWaiting() {
        val host = FakeHost(portrait = true, autoRotate = true)
        val orientation = FullscreenOrientation(host)
        orientation.enter()
        host.portrait = false
        orientation.exit()

        orientation.release()
        assertEquals(ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED, host.requestedOrientation)
        assertNull(host.runNextPoll())
    }

    @Test
    fun leavingWithoutEverEnteringDoesNothing() {
        val host = FakeHost(portrait = true, autoRotate = true, requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_USER)
        FullscreenOrientation(host).exit()
        assertEquals(ActivityInfo.SCREEN_ORIENTATION_USER, host.requestedOrientation)
    }
}
