package com.runout.app.storage.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import kotlinx.coroutines.flow.Flow

@Dao
interface ActivityLogDao {
    @Insert
    suspend fun insert(entity: ActivityLogEntity)

    @Query("SELECT * FROM activity_log ORDER BY at_epoch_ms ASC, id ASC")
    suspend fun all(): List<ActivityLogEntity>

    @Query("SELECT * FROM activity_log ORDER BY at_epoch_ms ASC, id ASC")
    fun observeAll(): Flow<List<ActivityLogEntity>>

    @Query("DELETE FROM activity_log")
    suspend fun deleteAll()
}

@Dao
abstract class XpLedgerDao {
    @Query("INSERT OR IGNORE INTO xp_ledger (day, source, xp) VALUES (:day, :source, 0)")
    abstract suspend fun ensureRow(day: Long, source: String)

    @Query("UPDATE xp_ledger SET xp = xp + :xp WHERE day = :day AND source = :source")
    abstract suspend fun addXp(day: Long, source: String, xp: Int)

    /** Adds every entry's XP to its day and source in one transaction. */
    @Transaction
    open suspend fun addAll(entries: List<XpLedgerEntity>) {
        for (entry in entries) {
            ensureRow(entry.day, entry.source)
            addXp(entry.day, entry.source, entry.xp)
        }
    }

    @Query("SELECT * FROM xp_ledger ORDER BY day ASC, source ASC")
    abstract suspend fun all(): List<XpLedgerEntity>

    @Query("SELECT COALESCE(SUM(xp), 0) FROM xp_ledger")
    abstract suspend fun total(): Int

    @Query("SELECT COALESCE(SUM(xp), 0) FROM xp_ledger")
    abstract fun observeTotal(): Flow<Int>
}

@Dao
abstract class RatingSnapshotDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    abstract suspend fun insert(entity: RatingSnapshotEntity)

    @Query("DELETE FROM rating_snapshot WHERE session_end_ms = :sessionEndEpochMs")
    abstract suspend fun deleteByEnd(sessionEndEpochMs: Long)

    /** Removes the snapshot of [replacingSessionEnd], when given, and stores [entity], in one transaction. */
    @Transaction
    open suspend fun replaceAndInsert(entity: RatingSnapshotEntity, replacingSessionEnd: Long?) {
        if (replacingSessionEnd != null) deleteByEnd(replacingSessionEnd)
        insert(entity)
    }

    @Query("SELECT * FROM rating_snapshot ORDER BY session_end_ms ASC")
    abstract suspend fun all(): List<RatingSnapshotEntity>

    @Query("SELECT * FROM rating_snapshot ORDER BY session_end_ms ASC")
    abstract fun observeAll(): Flow<List<RatingSnapshotEntity>>

    @Query("DELETE FROM rating_snapshot")
    abstract suspend fun deleteAll()
}

@Dao
abstract class RatingStateDao {
    @Query("INSERT OR IGNORE INTO rating_state (name, number) VALUES (:name, 0)")
    abstract suspend fun ensure(name: String)

    @Query("UPDATE rating_state SET number = number + 1 WHERE name = :name")
    abstract suspend fun increment(name: String)

    /** Adds one to the number named [name], which starts at 0, in one transaction. */
    @Transaction
    open suspend fun incrementOrCreate(name: String) {
        ensure(name)
        increment(name)
    }

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    abstract suspend fun put(entity: RatingStateEntity)

    @Query("SELECT number FROM rating_state WHERE name = :name")
    abstract suspend fun get(name: String): Int?

    @Query("SELECT number FROM rating_state WHERE name = :name")
    abstract fun observe(name: String): Flow<Int?>

    @Query("DELETE FROM rating_state")
    abstract suspend fun deleteAll()
}
