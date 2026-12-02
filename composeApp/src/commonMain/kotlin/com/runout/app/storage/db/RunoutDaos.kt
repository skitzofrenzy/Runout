package com.runout.app.storage.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface ShotAttemptDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(entity: ShotAttemptEntity)

    @Query("SELECT * FROM shot_attempt ORDER BY recorded_at DESC, id DESC LIMIT :limit")
    fun observeRecent(limit: Int): Flow<List<ShotAttemptEntity>>

    @Query("SELECT * FROM shot_attempt ORDER BY recorded_at DESC, id DESC")
    suspend fun all(): List<ShotAttemptEntity>

    @Query("SELECT COUNT(*) FROM shot_attempt")
    suspend fun count(): Int

    @Query("DELETE FROM shot_attempt")
    suspend fun deleteAll()
}

@Dao
interface TableProfileDao {
    @Query("SELECT * FROM table_profile ORDER BY updated_at DESC, id ASC")
    fun observeAll(): Flow<List<TableProfileEntity>>

    @Query("SELECT created_at FROM table_profile WHERE id = :id LIMIT 1")
    suspend fun findCreatedAt(id: String): Long?

    @Query("SELECT id AS id, created_at AS createdAt FROM table_profile")
    fun observeCreatedAt(): Flow<List<TableCreatedRow>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: TableProfileEntity)

    @Query("DELETE FROM table_profile WHERE id = :id")
    suspend fun deleteById(id: String)
}

@Dao
interface TableFeedbackDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(entity: TableFeedbackEntity)

    @Query("SELECT * FROM table_feedback WHERE table_profile_id = :tableId ORDER BY recorded_at DESC, id DESC LIMIT 1")
    suspend fun latestFor(tableId: String): TableFeedbackEntity?

    @Query("SELECT * FROM table_feedback ORDER BY recorded_at DESC, id DESC")
    fun observeAll(): Flow<List<TableFeedbackEntity>>

    @Query("SELECT * FROM table_feedback WHERE table_profile_id = :tableId ORDER BY recorded_at DESC, id DESC")
    fun observeFor(tableId: String): Flow<List<TableFeedbackEntity>>

    @Query("DELETE FROM table_feedback")
    suspend fun deleteAll()
}

@Dao
interface PracticeLogDao {
    @Query("SELECT * FROM practice_log ORDER BY rowid DESC")
    fun observeAll(): Flow<List<PracticeLogEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(entity: PracticeLogEntity)

    @Query("DELETE FROM practice_log")
    suspend fun deleteAll()
}
