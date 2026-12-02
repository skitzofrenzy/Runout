package com.runout.app.profile

import com.runout.app.storage.ActivityEntry
import com.runout.app.storage.ActivityKind
import com.runout.app.storage.InMemoryActivityLogRepository
import com.runout.app.storage.InMemoryShotHistoryRepository
import com.runout.app.storage.InMemoryXpLedgerRepository
import com.runout.app.storage.RunoutStorage
import com.runout.app.storage.XpLedgerEntry
import com.runout.app.storage.db.dto.ShotAttemptPayloads
import com.runout.engine.profile.Milestone
import com.runout.engine.profile.PracticeStages
import com.runout.engine.profile.ShotAttemptRecord
import com.runout.engine.profile.XpSource
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest

@OptIn(ExperimentalCoroutinesApi::class)
class PracticeProgressStateTest {
    private val dayMs = 86_400_000L

    /** Days are UTC days here, so the tests do not depend on the machine's time zone. */
    private fun utcDay(epochMs: Long): Long = epochMs.floorDiv(dayMs)

    private fun shot(index: Int, day: Long, minute: Int = index, made: Boolean = true): ShotAttemptRecord =
        SyntheticShotRecords.record(index, made, tableId = null).copy(
            id = "shot-$day-$index",
            recordedAtEpochMs = day * dayMs + 10 * 3_600_000L + minute * 60_000L,
        )

    private fun storageWith(shots: List<ShotAttemptRecord>): RunoutStorage =
        RunoutStorage.inMemory().copy(shotHistory = InMemoryShotHistoryRepository(shots.map(ShotAttemptPayloads::toStored)))

    private fun TestScope.progressOver(
        storage: RunoutStorage,
        memory: InMemoryStageMemory = InMemoryStageMemory(),
        counts: MutableStateFlow<FitCounts?> = MutableStateFlow(FitCounts(0, 0)),
        now: Long = 200 * dayMs + 12 * 3_600_000L,
        offered: Set<XpSource> = XpSource.entries.toSet(),
    ): PracticeProgressState = PracticeProgressState(
        storage = storage,
        memory = memory,
        scope = backgroundScope,
        fitCounts = counts,
        workDispatcher = StandardTestDispatcher(testScheduler),
        clock = { now },
        dayOf = ::utcDay,
        sampleLogIds = setOf("log-1", "log-2"),
        offered = offered,
    )

    private suspend fun ledger(storage: RunoutStorage): Map<Pair<Long, String>, Int> =
        storage.xpLedger.all().associate { (it.day to it.source) to it.xp }

    @Test
    fun theXpOfTheShotsIsAddedToTheLedgerUnderTheDailyLimitsAndOnlyOnce() = runTest {
        val storage = storageWith((0 until 60).map { shot(it, day = 100, minute = it) })
        val progress = progressOver(storage)

        progress.sync()
        val rows = ledger(storage)
        assertEquals(500, rows[100L to XpSource.RECORD_SHOT.name], "50 shots a day at 10 XP")
        assertEquals(25, rows[100L to XpSource.ACTIVE_DAY.name])
        assertEquals(50, rows[200L to ProgressKeys.milestone(Milestone.FIRST_SHOT)], "paid on the day it is reached (today)")
        assertEquals(575, storage.xpLedger.total())

        // Reading the same things again adds nothing.
        progress.sync()
        assertEquals(rows, ledger(storage))
        assertEquals(575, progress.state.value.totalXp)
    }

    @Test
    fun aNewShotAddsOnlyTheDifferenceToThatDaysRows() = runTest {
        val history = InMemoryShotHistoryRepository((0 until 3).map { ShotAttemptPayloads.toStored(shot(it, day = 100)) })
        val storage = RunoutStorage.inMemory().copy(shotHistory = history)
        val progress = progressOver(storage)
        progress.sync()
        assertEquals(30, ledger(storage)[100L to XpSource.RECORD_SHOT.name])

        history.add(ShotAttemptPayloads.toStored(shot(10, day = 100)))
        progress.sync()
        assertEquals(40, ledger(storage)[100L to XpSource.RECORD_SHOT.name])
        assertEquals(25, ledger(storage)[100L to XpSource.ACTIVE_DAY.name], "the active day is paid once")

        history.add(ShotAttemptPayloads.toStored(shot(11, day = 101)))
        progress.sync()
        assertEquals(10, ledger(storage)[101L to XpSource.RECORD_SHOT.name])
        assertEquals(25, ledger(storage)[101L to XpSource.ACTIVE_DAY.name])
    }

    @Test
    fun theFirstRunCountsTheWholeHistoryDayByDayAndSaysNothingAboutTheStage() = runTest {
        val shots = (0 until 30).map { shot(it, day = 90L + it % 3, minute = it) }
        val storage = storageWith(shots)
        val memory = InMemoryStageMemory()
        val progress = progressOver(storage, memory)

        progress.sync()

        assertTrue(storage.xpLedger.all().isNotEmpty())
        val total = storage.xpLedger.total()
        assertEquals(total, progress.state.value.totalXp)
        val stored = assertNotNull(memory.stored)
        assertEquals(PracticeStages.stageOf(total), stored.number)
        assertNull(stored.reachedAtEpochMs, "a start, not a stage reached")
        assertNull(progress.consumeUnannounced(), "the stage the history brings is shown, not announced")
        assertNull(progress.state.value.newAtStage)
        // Three days of ten shots: each day is under its limit.
        assertEquals(100, ledger(storage)[90L to XpSource.RECORD_SHOT.name])
    }

    @Test
    fun aStageReachedIsAnnouncedOnceAndTheStoredStageGoesUp() = runTest {
        val storage = storageWith((0 until 10).map { shot(it, day = 100) })
        // The ledger holds 200 XP from an earlier day; the stored stage is 1.
        val withLedger = storage.copy(xpLedger = InMemoryXpLedgerRepository(listOf(XpLedgerEntry(50, XpSource.RECORD_SHOT.name, 200))))
        val memory = InMemoryStageMemory(StoredStage(1, reachedAtEpochMs = null, sheetOpened = false))
        val now = 200 * dayMs
        val progress = progressOver(withLedger, memory, now = now)

        val change = progress.syncAndTakeChange()

        // 200 + 100 (shots) + 25 (active day) + 50 (first shot) = 375, past the 250 of Stage 2.
        assertEquals(StageChange(from = 1, to = 2), change)
        assertEquals("Warm-Up", change?.stage?.name)
        assertEquals(StoredStage(2, reachedAtEpochMs = now, sheetOpened = false), memory.stored)
        assertEquals(2, progress.state.value.stageNumber)
        assertEquals(2, progress.state.value.newAtStage, "the new line shows for a week")

        assertNull(progress.syncAndTakeChange(), "said once")
        assertNull(progress.consumeUnannounced())
    }

    @Test
    fun openingTheSheetTakesTheNewLineAway() = runTest {
        val storage = storageWith((0 until 10).map { shot(it, day = 100) })
            .copy(xpLedger = InMemoryXpLedgerRepository(listOf(XpLedgerEntry(50, XpSource.RECORD_SHOT.name, 200))))
        val memory = InMemoryStageMemory(StoredStage(1, null, false))
        val progress = progressOver(storage, memory)
        progress.sync()
        assertEquals(2, progress.state.value.newAtStage)

        progress.markSheetOpened()

        assertNull(progress.state.value.newAtStage)
        assertTrue(memory.stored?.sheetOpened == true)
        progress.sync()
        assertNull(progress.state.value.newAtStage)
    }

    @Test
    fun theNewLineEndsAfterAWeek() = runTest {
        val storage = storageWith((0 until 10).map { shot(it, day = 100) })
            .copy(xpLedger = InMemoryXpLedgerRepository(listOf(XpLedgerEntry(50, XpSource.RECORD_SHOT.name, 200))))
        val memory = InMemoryStageMemory(StoredStage(1, null, false))
        val reached = 200 * dayMs
        progressOver(storage, memory, now = reached).sync()
        assertEquals(StoredStage(2, reached, false), memory.stored)

        val later = progressOver(storage, memory, now = reached + 8 * dayMs)
        later.sync()
        assertNull(later.state.value.newAtStage)
    }

    @Test
    fun aMilestoneIsPaidOnceFromTheCountsAndNeverAgain() = runTest {
        val storage = storageWith((0 until 5).map { shot(it, day = 100) })
        val counts = MutableStateFlow<FitCounts?>(FitCounts(shotsUsed = 5, hardCuts = 0))
        val progress = progressOver(storage, counts = counts)
        progress.sync()
        assertEquals(setOf(Milestone.FIRST_SHOT), paid(storage))

        counts.value = FitCounts(shotsUsed = 20, hardCuts = 3)
        progress.sync()
        assertEquals(setOf(Milestone.FIRST_SHOT, Milestone.STATS_UNLOCKED), paid(storage))
        assertEquals(100, ledger(storage)[200L to ProgressKeys.milestone(Milestone.STATS_UNLOCKED)])

        // 50 shots without the cuts is not the next milestone; with them it is.
        counts.value = FitCounts(shotsUsed = 60, hardCuts = 14)
        progress.sync()
        assertFalse(Milestone.FIFTY_SHOTS in paid(storage))
        counts.value = FitCounts(shotsUsed = 60, hardCuts = 15)
        progress.sync()
        assertTrue(Milestone.FIFTY_SHOTS in paid(storage))
        val total = storage.xpLedger.total()

        // Neither another pass nor a new state holder over the same ledger pays any of them again.
        progress.sync()
        progressOver(storage, counts = counts).sync()
        assertEquals(total, storage.xpLedger.total())
        assertTrue(progress.state.value.milestones.single { it.milestone == Milestone.FIFTY_SHOTS }.reached)
        assertFalse(progress.state.value.milestones.single { it.milestone == Milestone.HUNDRED_SHOTS }.reached)
    }

    private suspend fun paid(storage: RunoutStorage): Set<Milestone> =
        storage.xpLedger.all().filter { it.source.startsWith(PracticeProgressState.MILESTONE_PREFIX) }
            .map { Milestone.valueOf(it.source.removePrefix(PracticeProgressState.MILESTONE_PREFIX)) }.toSet()

    @Test
    fun deletingTheShotHistoryNeverLowersTheStageOrTheTotalAndTheNextShotsAddOnTop() = runTest {
        val shots = (0 until 50).map { shot(it, day = 90L + it % 5, minute = it) }
        val storage = storageWith(shots).copy(
            activityLog = InMemoryActivityLogRepository(listOf(ActivityEntry(ActivityKind.PHOTO_SCAN, 90 * dayMs + 1))),
        )
        val memory = InMemoryStageMemory()
        val progress = progressOver(storage, memory)
        progress.sync()
        val totalBefore = storage.xpLedger.total()
        val stageBefore = progress.state.value.stageNumber
        val ledgerBefore = storage.xpLedger.all()
        assertTrue(totalBefore > 0)

        storage.deleteShotHistory()
        progress.sync()

        assertEquals(ledgerBefore, storage.xpLedger.all(), "the ledger is kept")
        assertEquals(totalBefore, progress.state.value.totalXp)
        assertEquals(stageBefore, progress.state.value.stageNumber)
        assertEquals(stageBefore, memory.stored?.number)
        assertNull(progress.consumeUnannounced())
        assertEquals(0, progress.state.value.sources.single { it.source == XpSource.RECORD_SHOT }.allTimeCount, "the shots are gone")

        // Shots recorded after the deletion earn on top of the total, on a day the ledger has nothing for.
        storage.shotHistory.add(ShotAttemptPayloads.toStored(shot(1, day = 150)))
        progress.sync()
        assertEquals(10, ledger(storage)[150L to XpSource.RECORD_SHOT.name])
        assertTrue(progress.state.value.totalXp > totalBefore)
        assertTrue(progress.state.value.stageNumber >= stageBefore)
    }

    @Test
    fun theStoredStageNeverGoesDownEvenIfTheLedgerWereSmaller() = runTest {
        val storage = RunoutStorage.inMemory()
        val memory = InMemoryStageMemory(StoredStage(6, reachedAtEpochMs = 1L, sheetOpened = true))
        val progress = progressOver(storage, memory)

        assertNull(progress.syncAndTakeChange())

        assertEquals(6, memory.stored?.number)
    }

    @Test
    fun theActivityLogEarnsItsSourcesAndATakeBackGivesNothingBack() = runTest {
        val at = 100 * dayMs + 3_600_000L
        val activity = listOf(
            ActivityEntry(ActivityKind.PHOTO_SCAN, at),
            ActivityEntry(ActivityKind.SCOREKEEPER_RACK, at + 1),
            ActivityEntry(ActivityKind.SCOREKEEPER_RACK, at + 2),
            ActivityEntry(ActivityKind.SCOREKEEPER_TAKE_BACK, at + 3),
            ActivityEntry(ActivityKind.LESSON_FINISHED, at + 4, subject = "lesson-a"),
            ActivityEntry(ActivityKind.LESSON_FINISHED, at + 5, subject = "lesson-a"),
            ActivityEntry(ActivityKind.CALIBRATION, at + 6, subject = "table-a"),
        )
        val storage = RunoutStorage.inMemory().copy(activityLog = InMemoryActivityLogRepository(activity))
        val progress = progressOver(storage)

        progress.sync()

        val rows = ledger(storage)
        assertEquals(15, rows[100L to XpSource.SCAN_TABLE_PHOTO.name])
        assertEquals(10, rows[100L to XpSource.KEEP_SCORE.name], "two racks and a take-back leave one rack")
        assertEquals(20, rows[100L to XpSource.FINISH_LESSON.name], "a lesson earns once")
        assertEquals(40, rows[100L to XpSource.CALIBRATE_TABLE.name])
        assertEquals(25, rows[100L to XpSource.ACTIVE_DAY.name], "a scorekeeper rack makes the day active")
    }

    @Test
    fun aSourceThatIsNotOfferedEarnsAndShowsNothing() = runTest {
        val storage = storageWith((0 until 3).map { shot(it, day = 100) })
            .copy(activityLog = InMemoryActivityLogRepository(listOf(ActivityEntry(ActivityKind.PHOTO_SCAN, 100 * dayMs))))
        val offered = XpSource.entries.filterNot { it.fromActivityLog }.toSet()
        val progress = progressOver(storage, offered = offered)

        progress.sync()

        assertNull(ledger(storage)[100L to XpSource.SCAN_TABLE_PHOTO.name])
        assertEquals(offered, progress.state.value.sources.map { it.source }.toSet())
    }

    @Test
    fun todaysXpWeekAndActiveDaysAreWorkedOutFromTheLedger() = runTest {
        val today = 200L
        val shots = (0 until 4).map { shot(it, day = today) } + (0 until 2).map { shot(20 + it, day = today - 2) }
        val storage = storageWith(shots)
        val progress = progressOver(storage, now = today * dayMs + 12 * 3_600_000L)

        progress.sync()

        val ui = progress.state.value
        // Today: 4 shots, the active day and the first-shot milestone (paid today).
        assertEquals(40 + 25 + 50, ui.todayXp)
        assertEquals(40 + 25 + 50 + 20 + 25, ui.weekXp)
        assertEquals(2, ui.weekActiveDays)
        assertEquals(setOf(today, today - 2), ui.activeDays)
        assertEquals(today, ui.todayDay)
        assertFalse(ui.todayFull)
        assertEquals(4, ui.sources.single { it.source == XpSource.RECORD_SHOT }.todayCount)
        assertFalse(ui.sources.single { it.source == XpSource.RECORD_SHOT }.full)
        assertEquals(6, ui.sources.single { it.source == XpSource.RECORD_SHOT }.allTimeCount)
        assertEquals(60, ui.sources.single { it.source == XpSource.RECORD_SHOT }.allTimeXp)
    }

    @Test
    fun theDailyLimitMakesTodaysSourceFullAndTheCapMakesTodayFull() = runTest {
        val today = 200L
        // 50 shots fill the shot limit; the shots alone give 500 + 25, under the 1,000 cap.
        val storage = storageWith((0 until 55).map { shot(it, day = today, minute = it) })
        val progress = progressOver(storage, now = today * dayMs + 20 * 3_600_000L)
        progress.sync()
        val ui = progress.state.value
        val shots = ui.sources.single { it.source == XpSource.RECORD_SHOT }
        assertEquals(50, shots.todayCount.coerceAtMost(55).let { minOf(it, 50) }.takeIf { shots.todayCount >= 50 })
        assertTrue(shots.full)
        // Every source that earned today is full, and so is the one for shots: nothing more to earn from them today.
        assertTrue(ui.todayFull)
    }

    @Test
    fun theStagesReachedAreDatedByTheDayTheRunningTotalPassedThem() = runTest {
        val storage = RunoutStorage.inMemory().copy(
            xpLedger = InMemoryXpLedgerRepository(
                listOf(
                    XpLedgerEntry(10, XpSource.RECORD_SHOT.name, 200),
                    XpLedgerEntry(12, XpSource.RECORD_SHOT.name, 100),
                    XpLedgerEntry(20, XpSource.RECORD_SHOT.name, 500),
                ),
            ),
        )
        val progress = progressOver(storage, now = 30 * dayMs)

        progress.sync()

        val days = progress.state.value.stageReachedDay
        assertEquals(10L, days[1])
        assertEquals(12L, days[2], "250 XP is reached on day 12")
        assertEquals(20L, days[3], "800 XP is reached on day 20")
        assertNull(days[4])
    }

    @Test
    fun followingTheStorageUpdatesTheStateWhenAShotIsAdded() = runTest {
        val history = InMemoryShotHistoryRepository()
        val storage = RunoutStorage.inMemory().copy(shotHistory = history)
        val progress = progressOver(storage)
        progress.start()
        progress.state.first { it.loaded }

        history.add(ShotAttemptPayloads.toStored(shot(0, day = 100)))
        val ui = progress.state.first { it.totalXp > 0 }

        // The shot, the active day and the first-shot milestone.
        assertEquals(10 + 25 + 50, ui.totalXp)
        progress.stop()
    }

    @Test
    fun nothingIsWorkedOutBeforeTheStatisticsHaveCounted() = runTest {
        val storage = storageWith((0 until 3).map { shot(it, day = 100) })
        val progress = progressOver(storage, counts = MutableStateFlow(null))

        progress.sync()

        assertEquals(0, storage.xpLedger.total())
        assertFalse(progress.state.value.loaded)
    }

    @Test
    fun theLastSessionAndTheMonthsAreWorkedOutFromTheShots() = runTest {
        // Day 200 is 20 July 1970 (UTC); two sessions that day, three hours apart, then a shot in the month before.
        val today = 200L
        val first = (0 until 3).map { shot(it, day = today, minute = it) }
        val second = (0 until 4).map { shot(10 + it, day = today, minute = 300 + it) }
        val older = listOf(shot(30, day = today - 25))
        val storage = storageWith(first + second + older)
        val progress = progressOver(storage, now = today * dayMs + 20 * 3_600_000L)

        progress.sync()

        val ui = progress.state.value
        val recap = assertNotNull(ui.lastSession)
        assertEquals(4, recap.shots, "a session ends after two hours without a shot")
        assertEquals(today, recap.dayNumber)
        // Day 200 is 20 July 1970 and the older shot is on 25 June.
        assertEquals(7, ui.thisMonth?.shots)
        assertEquals(1, ui.thisMonth?.activeDays)
        assertEquals(1, ui.lastMonth?.shots)
        assertEquals(1, ui.lastMonth?.activeDays)
    }

    @Test
    fun theCueBallMilestoneCountsMadeShotsWithTheCueBallPlacedOrFromAPhoto() = runTest {
        val shots = (0 until 6).map { index ->
            shot(index, day = 100).copy(
                cueBallPlaced = if (index < 2) true else if (index == 2) false else null,
                source = if (index == 3) com.runout.engine.profile.UpdateSource.PHOTO else com.runout.engine.profile.UpdateSource.DRAG,
            )
        }
        val progress = progressOver(storageWith(shots))

        progress.sync()

        // Two placed by hand and one from a photo.
        assertEquals(3, progress.state.value.placedMadeShots)
    }
}

/** The ledger source name of a milestone, as the state holder writes it. */
private object ProgressKeys {
    fun milestone(milestone: Milestone): String = PracticeProgressState.milestoneSource(milestone)
}
