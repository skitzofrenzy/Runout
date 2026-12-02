package com.runout.app.storage.db

import androidx.room.AutoMigration
import androidx.room.ConstructedBy
import androidx.room.Database
import androidx.room.RoomDatabase
import androidx.room.RoomDatabaseConstructor

internal const val RUNOUT_DB_NAME: String = "runout.db"

/**
 * On-device Room database for shot history, saved table profiles, table feedback, drill practice logs, and what the
 * practice stages and the Runout Rating keep (activity log, XP ledger, rating snapshots and counters).
 *
 * Schema changes require bumping [Database.version], exporting the new schema JSON under `composeApp/schemas/`,
 * and adding a migration (destructive migrations are not permitted). Version 2 adds four tables and changes none of the
 * existing ones, so Room writes that migration itself ([AutoMigration]).
 */
@Database(
    entities = [
        ShotAttemptEntity::class,
        TableProfileEntity::class,
        TableFeedbackEntity::class,
        PracticeLogEntity::class,
        ActivityLogEntity::class,
        XpLedgerEntity::class,
        RatingSnapshotEntity::class,
        RatingStateEntity::class,
    ],
    version = 2,
    exportSchema = true,
    autoMigrations = [
        AutoMigration(from = 1, to = 2),
    ],
)
@ConstructedBy(RunoutDatabaseConstructor::class)
abstract class RunoutDatabase : RoomDatabase() {
    abstract fun shotAttemptDao(): ShotAttemptDao
    abstract fun tableProfileDao(): TableProfileDao
    abstract fun tableFeedbackDao(): TableFeedbackDao
    abstract fun practiceLogDao(): PracticeLogDao
    abstract fun activityLogDao(): ActivityLogDao
    abstract fun xpLedgerDao(): XpLedgerDao
    abstract fun ratingSnapshotDao(): RatingSnapshotDao
    abstract fun ratingStateDao(): RatingStateDao
}

// The Room KSP processor generates the platform-specific `actual` implementations.
@Suppress("NO_ACTUAL_FOR_EXPECT", "EXPECT_ACTUAL_CLASSIFIERS_ARE_IN_BETA_WARNING")
expect object RunoutDatabaseConstructor : RoomDatabaseConstructor<RunoutDatabase> {
    override fun initialize(): RunoutDatabase
}
