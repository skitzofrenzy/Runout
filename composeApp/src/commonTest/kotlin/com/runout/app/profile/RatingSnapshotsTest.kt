package com.runout.app.profile

import com.runout.app.storage.InMemoryRatingHistoryRepository
import com.runout.app.storage.RatingSnapshot
import com.runout.engine.profile.RatingResult
import com.runout.engine.profile.RatingState
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlinx.coroutines.test.runTest

class RatingSnapshotsTest {
    private val hour = 3_600_000L

    private fun result(rating: Double?, newest: Long?, shots: Int = 30) = RatingResult(
        state = if (rating == null) RatingState.LOCKED else RatingState.EARLY,
        rating = rating, plusMinus = rating?.let { 90 }, range = null, fit = null, shotsUsed = shots,
        effectiveShots = 0.0, cutsUsed = 0, cutsCheck = null, hold = null, progress = null,
        closestStartingProfile = null, changeSinceLastSession = null, newestShotEpochMs = newest,
        stale = false, provisionalAgain = false, shotsSinceLongBreak = null, recalculated = false,
    )

    @Test
    fun sessionsAreSplitAfterTwoHoursAndTheLatestStartsAfterTheLastGap() {
        assertNull(RatingSnapshots.latestSessionStart(emptyList()))
        assertEquals(10L * hour, RatingSnapshots.latestSessionStart(listOf(12 * hour, 0L, 10 * hour, 11 * hour)))
        assertEquals(0L, RatingSnapshots.latestSessionStart(listOf(0L, hour, 2 * hour)))
    }

    @Test
    fun aLockedRatingStoresNothing() {
        assertNull(RatingSnapshots.plan(result(null, 5), 0L, emptyList(), 1))
    }

    @Test
    fun aSessionKeepsOneSnapshotReplacedAsItGoesOnAndTheNextSessionAddsAPoint() = runTest {
        val history = InMemoryRatingHistoryRepository()
        RatingSnapshots.record(history, result(500.0, 1 * hour), 0L, 1)
        RatingSnapshots.record(history, result(510.0, 2 * hour, 31), 0L, 1)
        assertEquals(listOf(RatingSnapshot(2 * hour, 510.0, 90, 31, 1)), history.all())

        RatingSnapshots.record(history, result(510.0, 2 * hour, 31), 0L, 1)
        assertEquals(1, history.all().size, "the same figure is not stored twice")

        RatingSnapshots.record(history, result(530.0, 10 * hour), 10 * hour, 1)
        assertEquals(listOf(2 * hour, 10 * hour), history.all().map { it.sessionEndEpochMs })
    }

    @Test
    fun aRatingWorkedOutAgainUnderNewPhysicsReplacesTheSessionsPoint() = runTest {
        val history = InMemoryRatingHistoryRepository(listOf(RatingSnapshot(2 * hour, 510.0, 90, 30, 1)))
        RatingSnapshots.record(history, result(480.0, 2 * hour), 0L, 2)
        assertEquals(listOf(RatingSnapshot(2 * hour, 480.0, 90, 30, 2)), history.all())
    }
}
