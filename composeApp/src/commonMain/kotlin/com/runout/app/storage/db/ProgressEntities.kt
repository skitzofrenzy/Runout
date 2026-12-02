package com.runout.app.storage.db

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/** One line of the activity log (see [com.runout.app.storage.ActivityEntry]). [kind] is the name of an `ActivityKind`. */
@Entity(
    tableName = "activity_log",
    indices = [
        Index(value = ["at_epoch_ms"]),
    ],
)
data class ActivityLogEntity(
    @PrimaryKey(autoGenerate = true)
    @ColumnInfo(name = "id")
    val id: Long = 0,
    @ColumnInfo(name = "kind")
    val kind: String,
    @ColumnInfo(name = "at_epoch_ms")
    val atEpochMs: Long,
    @ColumnInfo(name = "subject")
    val subject: String?,
)

/** XP earned from one source on one local day; [day] counts days since 1970-01-01 in the phone's time zone. */
@Entity(tableName = "xp_ledger", primaryKeys = ["day", "source"])
data class XpLedgerEntity(
    @ColumnInfo(name = "day")
    val day: Long,
    @ColumnInfo(name = "source")
    val source: String,
    @ColumnInfo(name = "xp")
    val xp: Int,
)

/** The Runout Rating at the end of one session (see [com.runout.app.storage.RatingSnapshot]). */
@Entity(tableName = "rating_snapshot")
data class RatingSnapshotEntity(
    @PrimaryKey
    @ColumnInfo(name = "session_end_ms")
    val sessionEndEpochMs: Long,
    @ColumnInfo(name = "rating")
    val rating: Double,
    @ColumnInfo(name = "plus_minus")
    val plusMinus: Int,
    @ColumnInfo(name = "shots_used")
    val shotsUsed: Int,
    @ColumnInfo(name = "physics_version")
    val physicsVersion: Int,
)

/** A small named whole number kept for the rating: the skipped-shot count and the physics version last shown. */
@Entity(tableName = "rating_state")
data class RatingStateEntity(
    @PrimaryKey
    @ColumnInfo(name = "name")
    val name: String,
    @ColumnInfo(name = "number")
    val number: Int,
)
