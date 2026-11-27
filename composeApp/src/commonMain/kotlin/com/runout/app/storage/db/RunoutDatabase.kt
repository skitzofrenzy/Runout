package com.runout.app.storage.db

import androidx.room.ConstructedBy
import androidx.room.Database
import androidx.room.RoomDatabase
import androidx.room.RoomDatabaseConstructor

internal const val RUNOUT_DB_NAME: String = "runout.db"

/**
 * On-device Room database for shot history, saved table profiles, table feedback, and drill practice logs.
 *
 * Schema changes require bumping [Database.version], exporting the new schema JSON under `composeApp/schemas/`,
 * and adding an explicit migration (destructive migrations are not permitted).
 */
@Database(
    entities = [
        ShotAttemptEntity::class,
        TableProfileEntity::class,
        TableFeedbackEntity::class,
        PracticeLogEntity::class,
    ],
    version = 1,
    exportSchema = true,
)
@ConstructedBy(RunoutDatabaseConstructor::class)
abstract class RunoutDatabase : RoomDatabase() {
    abstract fun shotAttemptDao(): ShotAttemptDao
    abstract fun tableProfileDao(): TableProfileDao
    abstract fun tableFeedbackDao(): TableFeedbackDao
    abstract fun practiceLogDao(): PracticeLogDao
}

// The Room KSP processor generates the platform-specific `actual` implementations.
@Suppress("NO_ACTUAL_FOR_EXPECT", "EXPECT_ACTUAL_CLASSIFIERS_ARE_IN_BETA_WARNING")
expect object RunoutDatabaseConstructor : RoomDatabaseConstructor<RunoutDatabase> {
    override fun initialize(): RunoutDatabase
}
