package com.runout.app.storage

import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import com.runout.app.storage.db.RoomActivityLogRepository
import com.runout.app.storage.db.RoomPracticeLogRepository
import com.runout.app.storage.db.RoomRatingHistoryRepository
import com.runout.app.storage.db.RoomRatingStateRepository
import com.runout.app.storage.db.RoomShotHistoryRepository
import com.runout.app.storage.db.RoomTableFeedbackRepository
import com.runout.app.storage.db.RoomTableProfileRepository
import com.runout.app.storage.db.RoomXpLedgerRepository
import com.runout.app.storage.db.RunoutDatabase
import com.runout.app.tools.PracticeLogEntry
import com.runout.engine.calibration.SavedTableProfile
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update

data class StoredShotAttempt(
    val id: String,
    val recordedAtEpochMs: Long,
    val tableProfileId: String?,
    val gameType: String,
    val made: Boolean?,
    val source: String,
    val payloadJson: String,
)

interface ShotHistoryRepository {
    suspend fun add(attempt: StoredShotAttempt)
    fun observeRecent(limit: Int): Flow<List<StoredShotAttempt>>
    suspend fun all(): List<StoredShotAttempt>
    suspend fun count(): Int
    suspend fun deleteAll()
}

interface TableProfileRepository {
    fun observeAll(): Flow<List<SavedTableProfile>>
    suspend fun upsert(p: SavedTableProfile)
    suspend fun delete(id: String)

    /** When each saved table was first saved, by table id, again after each change (the practice stages read it). */
    fun observeCreatedAt(): Flow<Map<String, Long>>
}

data class TableFeedback(
    val id: String,
    val tableProfileId: String,
    val recordedAtEpochMs: Long,
    val speed: TableSpeedFeel?,
    val pockets: PocketFeel?,
    val rails: RailFeel?,
    val hardShots: HardShotFeel?,
    val hardShotLimitMps: Double?,
    val note: String?,
)

enum class TableSpeedFeel { SLOW, NORMAL, FAST }

enum class PocketFeel { GENEROUS, NORMAL, TIGHT }

enum class RailFeel { DEAD, NORMAL, LIVELY }

enum class HardShotFeel { STAY_ON, SOMETIMES_JUMP }

interface TableFeedbackRepository {
    suspend fun add(f: TableFeedback)
    suspend fun latestFor(tableId: String): TableFeedback?
    fun observeFor(tableId: String): Flow<List<TableFeedback>>

    /** Every note about every table, newest first, again after each change. */
    fun observeAll(): Flow<List<TableFeedback>>
    suspend fun deleteAll()
}

interface PracticeLogRepository {
    fun observeAll(): Flow<List<PracticeLogEntry>>
    suspend fun add(e: PracticeLogEntry)
    suspend fun deleteAll()
}

/**
 * Bundles the on-device repositories for shot history, saved table profiles, table feedback, drill practice logs and what
 * the practice stages and the Runout Rating keep (activity log, XP, rating history and its counters).
 */
data class RunoutStorage(
    val shotHistory: ShotHistoryRepository,
    val tableProfiles: TableProfileRepository,
    val tableFeedback: TableFeedbackRepository,
    val practiceLog: PracticeLogRepository,
    val activityLog: ActivityLogRepository,
    val xpLedger: XpLedgerRepository,
    val ratingHistory: RatingHistoryRepository,
    val ratingState: RatingStateRepository,
) {
    /**
     * "Delete my shot history": removes the recorded shots, the table notes, the activity log, the rating history and
     * the rating's counters (skipped shots, the physics version last shown). It leaves the XP total and its log, so the
     * practice stage stays, and the saved tables and the practice log.
     *
     * The parts are removed one after another, not as one transaction: if the app stops part way, deleting again finishes
     * the job, and the shots (the data the rest is worked out from) go first.
     */
    suspend fun deleteShotHistory() {
        shotHistory.deleteAll()
        tableFeedback.deleteAll()
        activityLog.deleteAll()
        ratingHistory.deleteAll()
        ratingState.deleteAll()
    }

    companion object {
        fun fromDatabase(
            database: RunoutDatabase,
            clockEpochMs: () -> Long = ::currentEpochMillis,
        ): RunoutStorage = RunoutStorage(
            shotHistory = RoomShotHistoryRepository(database.shotAttemptDao()),
            tableProfiles = RoomTableProfileRepository(database.tableProfileDao(), clockEpochMs),
            tableFeedback = RoomTableFeedbackRepository(database.tableFeedbackDao()),
            practiceLog = RoomPracticeLogRepository(database.practiceLogDao()),
            activityLog = RoomActivityLogRepository(database.activityLogDao()),
            xpLedger = RoomXpLedgerRepository(database.xpLedgerDao()),
            ratingHistory = RoomRatingHistoryRepository(database.ratingSnapshotDao()),
            ratingState = RoomRatingStateRepository(database.ratingStateDao()),
        )

        fun inMemory(
            clockEpochMs: () -> Long = ::currentEpochMillis,
        ): RunoutStorage = RunoutStorage(
            shotHistory = InMemoryShotHistoryRepository(),
            tableProfiles = InMemoryTableProfileRepository(clockEpochMs),
            tableFeedback = InMemoryTableFeedbackRepository(),
            practiceLog = InMemoryPracticeLogRepository(),
            activityLog = InMemoryActivityLogRepository(),
            xpLedger = InMemoryXpLedgerRepository(),
            ratingHistory = InMemoryRatingHistoryRepository(),
            ratingState = InMemoryRatingStateRepository(),
        )
    }
}

val LocalRunoutStorage = compositionLocalOf<RunoutStorage> {
    RunoutStorage.inMemory()
}

@Composable
expect fun rememberRunoutStorage(): RunoutStorage

internal expect fun currentEpochMillis(): Long

/**
 * The offset of the phone's time zone from UTC at [epochMs], in milliseconds (daylight saving time included), so that a
 * moment can be placed on the player's own calendar day.
 */
internal expect fun localUtcOffsetMillis(epochMs: Long): Long

class InMemoryShotHistoryRepository(
    initial: List<StoredShotAttempt> = emptyList(),
) : ShotHistoryRepository {
    private val items = MutableStateFlow(initial.associateBy { it.id })

    override suspend fun add(attempt: StoredShotAttempt) {
        items.update { current -> current + (attempt.id to attempt) }
    }

    override fun observeRecent(limit: Int): Flow<List<StoredShotAttempt>> {
        val safeLimit = limit.coerceAtLeast(0)
        return items.map { map -> sorted(map.values).take(safeLimit) }
    }

    override suspend fun all(): List<StoredShotAttempt> = sorted(items.value.values)

    override suspend fun count(): Int = items.value.size

    override suspend fun deleteAll() {
        items.value = emptyMap()
    }

    private fun sorted(values: Collection<StoredShotAttempt>): List<StoredShotAttempt> =
        values.sortedWith(
            compareByDescending<StoredShotAttempt> { it.recordedAtEpochMs }
                .thenByDescending { it.id },
        )
}

class InMemoryTableProfileRepository(
    private val clockEpochMs: () -> Long = ::currentEpochMillis,
    initial: List<SavedTableProfile> = emptyList(),
) : TableProfileRepository {
    private data class Record(
        val profile: SavedTableProfile,
        val createdAt: Long,
        val updatedAt: Long,
    )

    private val items = MutableStateFlow(
        initial.associate { profile ->
            val now = clockEpochMs()
            profile.id to Record(profile = profile, createdAt = now, updatedAt = now)
        },
    )

    override fun observeAll(): Flow<List<SavedTableProfile>> =
        items.map { map ->
            map.values
                .sortedWith(
                    compareByDescending<Record> { it.updatedAt }
                        .thenBy { it.profile.id },
                )
                .map { it.profile }
        }

    override suspend fun upsert(p: SavedTableProfile) {
        val now = clockEpochMs()
        items.update { current ->
            val createdAt = current[p.id]?.createdAt ?: now
            current + (p.id to Record(profile = p, createdAt = createdAt, updatedAt = now))
        }
    }

    override suspend fun delete(id: String) {
        items.update { current -> current - id }
    }

    override fun observeCreatedAt(): Flow<Map<String, Long>> =
        items.map { map -> map.mapValues { it.value.createdAt } }
}

class InMemoryTableFeedbackRepository(
    initial: List<TableFeedback> = emptyList(),
) : TableFeedbackRepository {
    private val items = MutableStateFlow(initial.associateBy { it.id })

    override suspend fun add(f: TableFeedback) {
        items.update { current -> current + (f.id to f) }
    }

    override suspend fun latestFor(tableId: String): TableFeedback? =
        sortedFor(items.value.values, tableId).firstOrNull()

    override fun observeFor(tableId: String): Flow<List<TableFeedback>> =
        items.map { map -> sortedFor(map.values, tableId) }

    override fun observeAll(): Flow<List<TableFeedback>> =
        items.map { map ->
            map.values.sortedWith(compareByDescending<TableFeedback> { it.recordedAtEpochMs }.thenByDescending { it.id })
        }

    override suspend fun deleteAll() {
        items.value = emptyMap()
    }

    private fun sortedFor(
        values: Collection<TableFeedback>,
        tableId: String,
    ): List<TableFeedback> =
        values
            .filter { it.tableProfileId == tableId }
            .sortedWith(
                compareByDescending<TableFeedback> { it.recordedAtEpochMs }
                    .thenByDescending { it.id },
            )
}

class InMemoryPracticeLogRepository(
    initial: List<PracticeLogEntry> = emptyList(),
) : PracticeLogRepository {
    private val items = MutableStateFlow(initial)

    override fun observeAll(): Flow<List<PracticeLogEntry>> = items

    override suspend fun add(e: PracticeLogEntry) {
        items.update { current ->
            listOf(e) + current.filterNot { it.id == e.id }
        }
    }

    override suspend fun deleteAll() {
        items.value = emptyList()
    }
}
