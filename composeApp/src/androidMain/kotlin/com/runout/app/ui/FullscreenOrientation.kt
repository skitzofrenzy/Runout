package com.runout.app.ui

import android.content.pm.ActivityInfo

/**
 * What [FullscreenOrientation] needs from the screen it turns: the activity's orientation request, whether the display is
 * upright now, the system's auto-rotate setting and a way to run something later.
 */
internal interface OrientationHost {
    var requestedOrientation: Int

    /** True while the display is taller than wide. */
    val isPortrait: Boolean

    /** True while the system's auto-rotate setting is on. */
    val autoRotateOn: Boolean

    /** Runs [action] after [delayMs] on the main thread; the result cancels it. */
    fun postDelayed(delayMs: Long, action: () -> Unit): () -> Unit

    /** Calls [onChange] when the auto-rotate setting changes; the result stops it. */
    fun observeAutoRotate(onChange: () -> Unit): () -> Unit
}

/**
 * Turns the screen to landscape for the fullscreen table and gives it back the way it was.
 *
 * Asking for `SENSOR_LANDSCAPE` and then for `UNSPECIFIED` is not enough: with auto-rotate off some systems keep the
 * rotation they were last forced to, so the app stays on its side. Leaving a table entered from portrait therefore asks for
 * portrait first, waits until the display is upright, and only then goes back to the request the app had before. While
 * auto-rotate is off the portrait request is kept (the display was locked upright anyway) and given up when auto-rotate is
 * turned on, so a player who unlocks the screen later is not held in portrait. Entered from landscape, the previous request
 * is restored at once.
 */
internal class FullscreenOrientation(private val host: OrientationHost) {
    /** The request to go back to; set from the first [enter] until it has been given back. */
    private var before: Int? = null
    private var enteredUpright = false
    private var cancelWait: (() -> Unit)? = null
    private var stopObserving: (() -> Unit)? = null

    fun enter() {
        stopWaiting()
        if (before == null) {
            before = host.requestedOrientation
            enteredUpright = host.isPortrait
        }
        host.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
    }

    fun exit() {
        if (before == null) return
        stopWaiting()
        if (!enteredUpright) {
            release()
            return
        }
        host.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
        waitForUpright(polls = 0)
    }

    /** Gives back the request the app had before the table, whatever state the turn is in. */
    fun release() {
        stopWaiting()
        before?.let { host.requestedOrientation = it }
        before = null
    }

    private fun waitForUpright(polls: Int) {
        if (host.isPortrait || polls >= MAX_POLLS) {
            if (host.autoRotateOn) release() else holdUntilAutoRotate()
            return
        }
        cancelWait = host.postDelayed(POLL_MS) { waitForUpright(polls + 1) }
    }

    private fun holdUntilAutoRotate() {
        stopObserving = host.observeAutoRotate { if (host.autoRotateOn) release() }
    }

    private fun stopWaiting() {
        cancelWait?.invoke()
        cancelWait = null
        stopObserving?.invoke()
        stopObserving = null
    }

    companion object {
        /** How often, and how many times, to look for the display being upright: three seconds in all. */
        const val POLL_MS: Long = 100L
        const val MAX_POLLS: Int = 30
    }
}
