package com.runout.app.storage.db

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "shot_attempt",
    indices = [
        Index(value = ["recorded_at"]),
        Index(value = ["table_profile_id"]),
    ],
)
data class ShotAttemptEntity(
    @PrimaryKey
    @ColumnInfo(name = "id")
    val id: String,
    @ColumnInfo(name = "recorded_at")
    val recordedAt: Long,
    @ColumnInfo(name = "table_profile_id")
    val tableProfileId: String?,
    @ColumnInfo(name = "game_type")
    val gameType: String,
    @ColumnInfo(name = "made")
    val made: Boolean?,
    @ColumnInfo(name = "source")
    val source: String,
    @ColumnInfo(name = "payload")
    val payload: String,
)

@Entity(tableName = "table_profile")
data class TableProfileEntity(
    @PrimaryKey
    @ColumnInfo(name = "id")
    val id: String,
    @ColumnInfo(name = "name")
    val name: String,
    @ColumnInfo(name = "created_at")
    val createdAt: Long,
    @ColumnInfo(name = "updated_at")
    val updatedAt: Long,
    @ColumnInfo(name = "payload")
    val payload: String,
)

/** The id of a saved table and when it was first saved: the part of its row the practice stages read. */
data class TableCreatedRow(
    @ColumnInfo(name = "id")
    val id: String,
    @ColumnInfo(name = "createdAt")
    val createdAt: Long,
)

@Entity(
    tableName = "table_feedback",
    indices = [
        Index(value = ["table_profile_id"]),
    ],
)
data class TableFeedbackEntity(
    @PrimaryKey
    @ColumnInfo(name = "id")
    val id: String,
    @ColumnInfo(name = "table_profile_id")
    val tableProfileId: String,
    @ColumnInfo(name = "recorded_at")
    val recordedAt: Long,
    @ColumnInfo(name = "speed")
    val speed: String?,
    @ColumnInfo(name = "pockets")
    val pockets: String?,
    @ColumnInfo(name = "rails")
    val rails: String?,
    @ColumnInfo(name = "hard_shots")
    val hardShots: String?,
    @ColumnInfo(name = "hard_shot_limit_mps")
    val hardShotLimitMps: Double?,
    @ColumnInfo(name = "note")
    val note: String?,
)

@Entity(tableName = "practice_log")
data class PracticeLogEntity(
    @PrimaryKey
    @ColumnInfo(name = "id")
    val id: String,
    @ColumnInfo(name = "drill_id")
    val drillId: String,
    @ColumnInfo(name = "drill_title")
    val drillTitle: String,
    @ColumnInfo(name = "date_iso")
    val dateIso: String,
    @ColumnInfo(name = "successes")
    val successes: Int,
    @ColumnInfo(name = "attempts")
    val attempts: Int,
    @ColumnInfo(name = "notes")
    val notes: String,
)
