package com.runout.app.ui

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.res.Configuration
import android.database.ContentObserver
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext

@Composable
actual fun LockLandscapeEffect(lockLandscape: Boolean) {
    val activity = LocalContext.current.findActivity() ?: return
    val orientation = remember(activity) { FullscreenOrientation(ActivityOrientationHost(activity)) }
    DisposableEffect(orientation) { onDispose { orientation.release() } }
    DisposableEffect(orientation, lockLandscape) {
        if (lockLandscape) orientation.enter() else orientation.exit()
        onDispose { }
    }
}

private class ActivityOrientationHost(private val activity: Activity) : OrientationHost {
    private val handler = Handler(Looper.getMainLooper())

    override var requestedOrientation: Int
        get() = activity.requestedOrientation
        set(value) {
            activity.requestedOrientation = value
        }

    override val isPortrait: Boolean
        get() = activity.resources.configuration.orientation == Configuration.ORIENTATION_PORTRAIT

    override val autoRotateOn: Boolean
        get() = Settings.System.getInt(activity.contentResolver, Settings.System.ACCELEROMETER_ROTATION, 1) == 1

    override fun postDelayed(delayMs: Long, action: () -> Unit): () -> Unit {
        val runnable = Runnable { action() }
        handler.postDelayed(runnable, delayMs)
        return { handler.removeCallbacks(runnable) }
    }

    override fun observeAutoRotate(onChange: () -> Unit): () -> Unit {
        val observer = object : ContentObserver(handler) {
            override fun onChange(selfChange: Boolean) = onChange()
        }
        val resolver = activity.contentResolver
        resolver.registerContentObserver(Settings.System.getUriFor(Settings.System.ACCELEROMETER_ROTATION), false, observer)
        return { resolver.unregisterContentObserver(observer) }
    }
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}
