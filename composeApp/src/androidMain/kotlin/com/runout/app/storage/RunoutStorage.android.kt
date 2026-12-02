package com.runout.app.storage

import android.content.Context
import android.os.Build
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.room.Room
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import com.runout.app.storage.db.RUNOUT_DB_NAME
import com.runout.app.storage.db.RunoutDatabase
import java.util.TimeZone
import kotlinx.coroutines.Dispatchers

private object AndroidRunoutDatabaseHolder {
    @Volatile
    private var cachedPath: String? = null

    @Volatile
    private var instance: RunoutDatabase? = null

    fun getOrCreate(context: Context): RunoutDatabase {
        val appContext = context.applicationContext
        val dbFile = appContext.getDatabasePath(RUNOUT_DB_NAME)
        val path = dbFile.absolutePath
        val existing = instance
        if (existing != null && cachedPath == path) {
            return existing
        }
        return synchronized(this) {
            val current = instance
            if (current != null && cachedPath == path) {
                current
            } else {
                dbFile.parentFile?.mkdirs()
                val builder = Room.databaseBuilder<RunoutDatabase>(
                    context = appContext,
                    name = path,
                )
                    .setQueryCoroutineContext(Dispatchers.IO)
                // BundledSQLiteDriver loads Android .so libraries that are unavailable on a desktop JVM running
                // Robolectric; on Android devices and emulators it is always used.
                if (!Build.FINGERPRINT.equals("robolectric", ignoreCase = true)) {
                    builder.setDriver(BundledSQLiteDriver())
                }
                builder.build().also { created ->
                    instance = created
                    cachedPath = path
                }
            }
        }
    }
}

@Composable
actual fun rememberRunoutStorage(): RunoutStorage {
    val appContext = LocalContext.current.applicationContext
    return remember(appContext) {
        RunoutStorage.fromDatabase(AndroidRunoutDatabaseHolder.getOrCreate(appContext))
    }
}

internal actual fun currentEpochMillis(): Long = System.currentTimeMillis()

internal actual fun localUtcOffsetMillis(epochMs: Long): Long = TimeZone.getDefault().getOffset(epochMs).toLong()
