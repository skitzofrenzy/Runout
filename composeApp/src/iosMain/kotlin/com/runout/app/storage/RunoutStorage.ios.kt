package com.runout.app.storage

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.room.Room
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import com.runout.app.storage.db.RUNOUT_DB_NAME
import com.runout.app.storage.db.RunoutDatabase
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import platform.Foundation.NSDate
import platform.Foundation.NSDocumentDirectory
import platform.Foundation.NSFileManager
import platform.Foundation.NSTimeZone
import platform.Foundation.NSUserDomainMask
import platform.Foundation.dateWithTimeIntervalSince1970
import platform.Foundation.localTimeZone
import platform.Foundation.timeIntervalSince1970

private object IosRunoutDatabaseHolder {
    private var instance: RunoutDatabase? = null

    fun getOrCreate(): RunoutDatabase {
        instance?.let { return it }
        return buildDatabase().also { instance = it }
    }

    @OptIn(ExperimentalForeignApi::class)
    private fun documentDirectoryPath(): String {
        val url = NSFileManager.defaultManager.URLForDirectory(
            directory = NSDocumentDirectory,
            inDomain = NSUserDomainMask,
            appropriateForURL = null,
            create = false,
            error = null,
        )
        return requireNotNull(url?.path) { "iOS documents directory path is unavailable." }
    }

    private fun buildDatabase(): RunoutDatabase {
        val dbFilePath = "${documentDirectoryPath()}/$RUNOUT_DB_NAME"
        return Room.databaseBuilder<RunoutDatabase>(
            name = dbFilePath,
        )
            .setDriver(BundledSQLiteDriver())
            .setQueryCoroutineContext(Dispatchers.IO)
            .build()
    }
}

@Composable
actual fun rememberRunoutStorage(): RunoutStorage = remember {
    RunoutStorage.fromDatabase(IosRunoutDatabaseHolder.getOrCreate())
}

internal actual fun currentEpochMillis(): Long = (NSDate().timeIntervalSince1970 * 1000.0).toLong()

internal actual fun localUtcOffsetMillis(epochMs: Long): Long =
    NSTimeZone.localTimeZone.secondsFromGMTForDate(NSDate.dateWithTimeIntervalSince1970(epochMs / 1000.0)) * 1000L
