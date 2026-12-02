package com.runout.app.storage.db

import com.runout.app.storage.ActivityEntry
import com.runout.app.storage.ActivityKind
import com.runout.app.storage.ActivityLogRepository
import com.runout.app.storage.RatingHistoryRepository
import com.runout.app.storage.RatingSnapshot
import com.runout.app.storage.RatingStateRepository
import com.runout.app.storage.XpLedgerEntry
import com.runout.app.storage.XpLedgerRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

class RoomActivityLogRepository(
    private val dao: ActivityLogDao,
) : ActivityLogRepository {
    override suspend fun add(entry: ActivityEntry) {
        dao.insert(ActivityLogEntity(kind = entry.kind.name, atEpochMs = entry.atEpochMs, subject = entry.subject))
    }

    override suspend fun all(): List<ActivityEntry> = dao.all().mapNotNull { it.toDomainOrNull() }

    override fun observeAll(): Flow<List<ActivityEntry>> =
        dao.observeAll().map { rows -> rows.mapNotNull { it.toDomainOrNull() } }

    override suspend fun deleteAll() {
        dao.deleteAll()
    }
}

/** The entry, or `null` for a kind this build does not know (a later build may add kinds). */
private fun ActivityLogEntity.toDomainOrNull(): ActivityEntry? {
    val known = ActivityKind.entries.firstOrNull { it.name == kind } ?: return null
    return ActivityEntry(kind = known, atEpochMs = atEpochMs, subject = subject)
}

class RoomXpLedgerRepository(
    private val dao: XpLedgerDao,
) : XpLedgerRepository {
    override suspend fun add(entries: List<XpLedgerEntry>) {
        val nonZero = entries.filter { it.xp != 0 }
        if (nonZero.isEmpty()) return
        dao.addAll(nonZero.map { XpLedgerEntity(day = it.day, source = it.source, xp = it.xp) })
    }

    override suspend fun all(): List<XpLedgerEntry> =
        dao.all().map { XpLedgerEntry(day = it.day, source = it.source, xp = it.xp) }

    override suspend fun total(): Int = dao.total()

    override fun observeTotal(): Flow<Int> = dao.observeTotal()
}

class RoomRatingHistoryRepository(
    private val dao: RatingSnapshotDao,
) : RatingHistoryRepository {
    override suspend fun record(snapshot: RatingSnapshot, replacingSessionEnd: Long?) {
        dao.replaceAndInsert(snapshot.toEntity(), replacingSessionEnd)
    }

    override suspend fun all(): List<RatingSnapshot> = dao.all().map { it.toDomain() }

    override fun observeAll(): Flow<List<RatingSnapshot>> = dao.observeAll().map { rows -> rows.map { it.toDomain() } }

    override suspend fun deleteAll() {
        dao.deleteAll()
    }
}

private fun RatingSnapshot.toEntity(): RatingSnapshotEntity = RatingSnapshotEntity(
    sessionEndEpochMs = sessionEndEpochMs,
    rating = rating,
    plusMinus = plusMinus,
    shotsUsed = shotsUsed,
    physicsVersion = physicsVersion,
)

private fun RatingSnapshotEntity.toDomain(): RatingSnapshot = RatingSnapshot(
    sessionEndEpochMs = sessionEndEpochMs,
    rating = rating,
    plusMinus = plusMinus,
    shotsUsed = shotsUsed,
    physicsVersion = physicsVersion,
)

class RoomRatingStateRepository(
    private val dao: RatingStateDao,
) : RatingStateRepository {
    override suspend fun skippedShots(): Int = dao.get(SKIPPED_SHOTS) ?: 0

    override fun observeSkippedShots(): Flow<Int> = dao.observe(SKIPPED_SHOTS).map { it ?: 0 }

    override suspend fun addSkippedShot() {
        dao.incrementOrCreate(SKIPPED_SHOTS)
    }

    override suspend fun lastShownPhysicsVersion(): Int? = dao.get(LAST_SHOWN_PHYSICS_VERSION)

    override suspend fun setLastShownPhysicsVersion(version: Int) {
        dao.put(RatingStateEntity(name = LAST_SHOWN_PHYSICS_VERSION, number = version))
    }

    override suspend fun deleteAll() {
        dao.deleteAll()
    }

    private companion object {
        const val SKIPPED_SHOTS: String = "skipped_shots"
        const val LAST_SHOWN_PHYSICS_VERSION: String = "last_shown_physics_version"
    }
}
