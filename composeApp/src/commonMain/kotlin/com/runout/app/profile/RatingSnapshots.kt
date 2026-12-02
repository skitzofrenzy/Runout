package com.runout.app.profile

import com.runout.app.storage.RatingHistoryRepository
import com.runout.app.storage.RatingSnapshot
import com.runout.engine.profile.RatingResult
import com.runout.engine.profile.RunoutRating

/** The snapshot to store and, when the session already has one, the end time it was stored under (it is replaced). */
internal data class SnapshotPlan(val snapshot: RatingSnapshot, val replacingSessionEnd: Long?)

/**
 * The rating history: one snapshot per session, as the Runout Rating stood at that session's end. A session ends after
 * [RunoutRating.SESSION_GAP_MS] without a recorded shot. While a session goes on, its snapshot is stored again with the
 * newest shot's time, so the history keeps one point for it; the first shot after a gap starts the next point.
 */
internal object RatingSnapshots {
    /** When the latest session of shots at [shotTimesEpochMs] (any order) began, or `null` without shots. */
    fun latestSessionStart(shotTimesEpochMs: List<Long>): Long? {
        if (shotTimesEpochMs.isEmpty()) return null
        val times = shotTimesEpochMs.sorted()
        var start = times.size - 1
        while (start > 0 && times[start] - times[start - 1] <= RunoutRating.SESSION_GAP_MS) start--
        return times[start]
    }

    /**
     * What to store for [rating], given the [stored] snapshots (oldest first) and [sessionStart], the start of the latest
     * session of shots: `null` when the rating is still locked, has no shot, or the history already says exactly this.
     * A stored snapshot that belongs to the latest session (its end is at or after [sessionStart]) is the one replaced, so
     * a rating worked out again under newer physics replaces the session's earlier point too.
     */
    fun plan(rating: RatingResult, sessionStart: Long?, stored: List<RatingSnapshot>, physicsVersion: Int): SnapshotPlan? {
        val figure = rating.rating ?: return null
        val newest = rating.newestShotEpochMs ?: return null
        val snapshot = RatingSnapshot(
            sessionEndEpochMs = newest,
            rating = figure,
            plusMinus = rating.plusMinus ?: 0,
            shotsUsed = rating.shotsUsed,
            physicsVersion = physicsVersion,
        )
        val last = stored.lastOrNull()
        if (last == snapshot) return null
        val sameSession = last != null && sessionStart != null && last.sessionEndEpochMs >= sessionStart
        val replacing = if (sameSession && last != null && last.sessionEndEpochMs != newest) last.sessionEndEpochMs else null
        return SnapshotPlan(snapshot, replacing)
    }

    /** Stores the snapshot [plan] says [rating] needs, if any. */
    suspend fun record(
        history: RatingHistoryRepository,
        rating: RatingResult,
        sessionStart: Long?,
        physicsVersion: Int,
    ) {
        val plan = plan(rating, sessionStart, history.all(), physicsVersion) ?: return
        history.record(plan.snapshot, plan.replacingSessionEnd)
    }
}
