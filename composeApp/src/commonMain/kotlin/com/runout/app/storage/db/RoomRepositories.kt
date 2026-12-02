package com.runout.app.storage.db

import com.runout.app.storage.HardShotFeel
import com.runout.app.storage.PocketFeel
import com.runout.app.storage.PracticeLogRepository
import com.runout.app.storage.RailFeel
import com.runout.app.storage.ShotHistoryRepository
import com.runout.app.storage.StoredShotAttempt
import com.runout.app.storage.TableFeedback
import com.runout.app.storage.TableFeedbackRepository
import com.runout.app.storage.TableProfileRepository
import com.runout.app.storage.TableSpeedFeel
import com.runout.app.storage.currentEpochMillis
import com.runout.app.storage.db.dto.StoragePayloads
import com.runout.app.tools.PracticeLogEntry
import com.runout.engine.calibration.SavedTableProfile
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

class RoomShotHistoryRepository(
    private val dao: ShotAttemptDao,
) : ShotHistoryRepository {
    override suspend fun add(attempt: StoredShotAttempt) {
        dao.insert(attempt.toEntity())
    }

    override fun observeRecent(limit: Int): Flow<List<StoredShotAttempt>> =
        dao.observeRecent(limit.coerceAtLeast(0)).map { rows -> rows.map { it.toDomain() } }

    override suspend fun all(): List<StoredShotAttempt> =
        dao.all().map { it.toDomain() }

    override suspend fun count(): Int = dao.count()

    override suspend fun deleteAll() {
        dao.deleteAll()
    }
}

class RoomTableProfileRepository(
    private val dao: TableProfileDao,
    private val clockEpochMs: () -> Long = ::currentEpochMillis,
) : TableProfileRepository {
    override fun observeAll(): Flow<List<SavedTableProfile>> =
        dao.observeAll().map { rows ->
            rows.map { StoragePayloads.decodeSavedTableProfile(it.payload) }
        }

    override suspend fun upsert(p: SavedTableProfile) {
        val now = clockEpochMs()
        val createdAt = dao.findCreatedAt(p.id) ?: now
        dao.upsert(
            TableProfileEntity(
                id = p.id,
                name = p.profileName,
                createdAt = createdAt,
                updatedAt = now,
                payload = StoragePayloads.encodeSavedTableProfile(p),
            ),
        )
    }

    override suspend fun delete(id: String) {
        dao.deleteById(id)
    }

    override fun observeCreatedAt(): Flow<Map<String, Long>> =
        dao.observeCreatedAt().map { rows -> rows.associate { it.id to it.createdAt } }
}

class RoomTableFeedbackRepository(
    private val dao: TableFeedbackDao,
) : TableFeedbackRepository {
    override suspend fun add(f: TableFeedback) {
        dao.insert(f.toEntity())
    }

    override suspend fun latestFor(tableId: String): TableFeedback? =
        dao.latestFor(tableId)?.toDomain()

    override fun observeFor(tableId: String): Flow<List<TableFeedback>> =
        dao.observeFor(tableId).map { rows -> rows.map { it.toDomain() } }

    override fun observeAll(): Flow<List<TableFeedback>> =
        dao.observeAll().map { rows -> rows.map { it.toDomain() } }

    override suspend fun deleteAll() {
        dao.deleteAll()
    }
}

class RoomPracticeLogRepository(
    private val dao: PracticeLogDao,
) : PracticeLogRepository {
    override fun observeAll(): Flow<List<PracticeLogEntry>> =
        dao.observeAll().map { rows -> rows.map { it.toDomain() } }

    override suspend fun add(e: PracticeLogEntry) {
        dao.insert(e.toEntity())
    }

    override suspend fun deleteAll() {
        dao.deleteAll()
    }
}

private fun StoredShotAttempt.toEntity(): ShotAttemptEntity = ShotAttemptEntity(
    id = id,
    recordedAt = recordedAtEpochMs,
    tableProfileId = tableProfileId,
    gameType = gameType,
    made = made,
    source = source,
    payload = payloadJson,
)

private fun ShotAttemptEntity.toDomain(): StoredShotAttempt = StoredShotAttempt(
    id = id,
    recordedAtEpochMs = recordedAt,
    tableProfileId = tableProfileId,
    gameType = gameType,
    made = made,
    source = source,
    payloadJson = payload,
)

private fun TableFeedback.toEntity(): TableFeedbackEntity = TableFeedbackEntity(
    id = id,
    tableProfileId = tableProfileId,
    recordedAt = recordedAtEpochMs,
    speed = speed?.name,
    pockets = pockets?.name,
    rails = rails?.name,
    hardShots = hardShots?.name,
    hardShotLimitMps = hardShotLimitMps,
    note = note,
)

private fun TableFeedbackEntity.toDomain(): TableFeedback = TableFeedback(
    id = id,
    tableProfileId = tableProfileId,
    recordedAtEpochMs = recordedAt,
    speed = speed?.let { raw -> TableSpeedFeel.entries.firstOrNull { it.name == raw } },
    pockets = pockets?.let { raw -> PocketFeel.entries.firstOrNull { it.name == raw } },
    rails = rails?.let { raw -> RailFeel.entries.firstOrNull { it.name == raw } },
    hardShots = hardShots?.let { raw -> HardShotFeel.entries.firstOrNull { it.name == raw } },
    hardShotLimitMps = hardShotLimitMps,
    note = note,
)

private fun PracticeLogEntry.toEntity(): PracticeLogEntity = PracticeLogEntity(
    id = id,
    drillId = drillId,
    drillTitle = drillTitle,
    dateIso = dateIso,
    successes = successes,
    attempts = attempts,
    notes = notes,
)

private fun PracticeLogEntity.toDomain(): PracticeLogEntry = PracticeLogEntry(
    id = id,
    drillId = drillId,
    drillTitle = drillTitle,
    dateIso = dateIso,
    successes = successes,
    attempts = attempts,
    notes = notes,
)
