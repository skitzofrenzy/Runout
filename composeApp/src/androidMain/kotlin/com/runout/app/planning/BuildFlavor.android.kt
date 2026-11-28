package com.runout.app.planning

import android.annotation.SuppressLint
import android.app.Application
import android.content.pm.ApplicationInfo

@Volatile
private var cachedDebugBuild: Boolean? = null

/**
 * Checks [ApplicationInfo.FLAG_DEBUGGABLE] on the running [Application] so debug APKs emit timing
 * logs while release APKs stay silent, without requiring generated `BuildConfig`.
 */
@SuppressLint("PrivateApi")
internal actual fun isDebugBuild(): Boolean {
    cachedDebugBuild?.let { return it }
    return try {
        val activityThread = Class.forName("android.app.ActivityThread")
        val application = activityThread.getMethod("currentApplication").invoke(null) as? Application
            ?: return false
        val debuggable = (application.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE) != 0
        cachedDebugBuild = debuggable
        debuggable
    } catch (_: Throwable) {
        false
    }
}
