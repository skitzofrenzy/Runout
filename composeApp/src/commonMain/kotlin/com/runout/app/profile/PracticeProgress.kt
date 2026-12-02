package com.runout.app.profile

import com.runout.app.storage.RunoutStorage
import com.runout.app.storage.XpLedgerEntry
import com.runout.app.storage.currentEpochMillis
import com.runout.app.storage.isoDateOfDayNumber
import com.runout.app.storage.localDayNumber
import com.runout.app.tools.TutorialsAndDrillsCatalog
import com.runout.engine.profile.Milestone
import com.runout.engine.profile.MilestoneCounts
import com.runout.engine.profile.PracticeStages
import com.runout.engine.profile.RunoutRating
import com.runout.engine.profile.Stage
import com.runout.engine.profile.StageProgress
import com.runout.engine.profile.XpEvent
import com.runout.engine.profile.XpSource
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** The stage went up from [from] to [to]; the app says so once. */
internal data class StageChange(val from: Int, val to: Int) {
    /** The stage that was reached. */
    val stage: Stage get() = PracticeStages.STAGES[to - 1]
}

/**
 * The practice stage the app last recorded for the player ([number]), when ([reachedAtEpochMs], `null` for the first
 * record, which is a start and not a stage reached) and whether the Practice stages sheet has been opened since
 * ([sheetOpened]). It is what makes a stage announced once and never taken back.
 */
internal data class StoredStage(val number: Int, val reachedAtEpochMs: Long?, val sheetOpened: Boolean) {
    /** The text the device keeps: `stage;time-or-minus;0-or-1`. */
    fun encode(): String = "$number;${reachedAtEpochMs ?: "-"};${if (sheetOpened) 1 else 0}"

    companion object {
        /** The stage in [text], or `null` when it is not what [encode] writes. */
        fun decode(text: String?): StoredStage? {
            val parts = text?.split(';') ?: return null
            if (parts.size != 3) return null
            val number = parts[0].toIntOrNull()?.takeIf { it >= 1 } ?: return null
            val at = if (parts[1] == "-") null else parts[1].toLongOrNull() ?: return null
            return StoredStage(number, at, sheetOpened = parts[2] == "1")
        }
    }
}

/** Where the app keeps the [StoredStage]. */
internal interface StageMemory {
    fun load(): StoredStage?
    fun save(stage: StoredStage)
}

/** A [StageMemory] that keeps the stage in memory (tests and previews). */
internal class InMemoryStageMemory(var stored: StoredStage? = null) : StageMemory {
    override fun load(): StoredStage? = stored

    override fun save(stage: StoredStage) {
        stored = stage
    }
}

/**
 * What the milestones read from the aim fit: the [shotsUsed] by the fit and the [hardCuts] (half-ball or thinner) among
 * them. They come from the statistics, which work them out once for every screen.
 */
internal data class FitCounts(val shotsUsed: Int, val hardCuts: Int)

/** One source of XP as the Practice stages sheet lists it, with today's count against its limit and the totals. */
internal data class SourceRow(
    val source: XpSource,
    val todayCount: Int,
    val full: Boolean,
    val allTimeCount: Int,
    val allTimeXp: Int,
)

/** A one-time milestone and whether it has been reached. */
internal data class MilestoneRow(val milestone: Milestone, val reached: Boolean)

/** The last session: its shots, finished racks and drill sets that day, and the local day it ended on. */
internal data class SessionRecap(val shots: Int, val racks: Int, val drillSets: Int, val dayNumber: Long)

/** One calendar month: days with activity, shots, finished racks and drill sets. */
internal data class MonthRecap(val activeDays: Int, val shots: Int, val racks: Int, val drillSets: Int) {
    val isEmpty: Boolean get() = activeDays == 0 && shots == 0 && racks == 0 && drillSets == 0
}

/**
 * Everything the practice stage card, the Practice stages sheet and the rating page's *What it measures* need.
 *
 * @property progress Where [totalXp] puts the player among the stages.
 * @property todayXp XP earned today, milestones included.
 * @property todayFull Today's limits that the player can still reach are full: the cap is reached, or shots are full and
 * so is everything else that earned today.
 * @property weekXp XP earned over the last 7 days, today included, and [weekActiveDays] the days of them that were active.
 * @property stageReachedDay The local day each reached stage was reached on, by stage number.
 * @property activeDays The local days that were active (the first counted shot, rack, drill set or scorekeeper rack).
 * @property newAtStage The stage whose "new at this stage" line shows (reached within 7 days, sheet not opened since).
 * @property unannounced A stage reached that nobody has been told about yet; [PracticeProgressState.consumeUnannounced].
 */
internal data class PracticeProgressUi(
    val loaded: Boolean = false,
    val totalXp: Int = 0,
    val progress: StageProgress = PracticeStages.progress(0),
    val todayXp: Int = 0,
    val todayFull: Boolean = false,
    val weekXp: Int = 0,
    val weekActiveDays: Int = 0,
    val sources: List<SourceRow> = emptyList(),
    val milestones: List<MilestoneRow> = emptyList(),
    val stageReachedDay: Map<Int, Long> = emptyMap(),
    val activeDays: Set<Long> = emptySet(),
    val todayDay: Long = 0L,
    val lastSession: SessionRecap? = null,
    val thisMonth: MonthRecap? = null,
    val lastMonth: MonthRecap? = null,
    val placedMadeShots: Int = 0,
    val newAtStage: Int? = null,
    val unannounced: StageChange? = null,
) {
    /** The current stage number. */
    val stageNumber: Int get() = progress.stage.number
}

/**
 * The player's XP and practice stage, worked out from what the app stores and kept as a running total.
 *
 * **Flow.** Whenever a shot, a saved table, a note, a practice-log entry or an activity entry changes (or the statistics'
 * counts do), [sync] reads them all, turns them into events ([XpEvents]), works the XP out with
 * [PracticeStages.earn] under the phone's local days, and adds to the XP ledger only what the ledger does not already
 * hold for that day and source (a positive difference; a figure that comes out lower, because the shots were deleted, adds
 * nothing and takes nothing away). Milestones that the counts have reached and the ledger has not paid yet are paid once.
 * The stage is [PracticeStages.stageReached] of the stored stage and the ledger's total, so it never goes down.
 *
 * **First run.** With an empty ledger and shots recorded, the whole history is counted once, day by day under each day's
 * limits, and the stage is recorded without announcing it.
 *
 * Work runs on [workDispatcher], one pass at a time. Sources whose data this build does not keep are left out of [offered].
 */
internal class PracticeProgressState(
    private val storage: RunoutStorage,
    private val memory: StageMemory,
    private val scope: CoroutineScope,
    private val fitCounts: StateFlow<FitCounts?>,
    private val workDispatcher: CoroutineDispatcher = Dispatchers.Default,
    private val clock: () -> Long = ::currentEpochMillis,
    private val dayOf: (Long) -> Long = ::localDayNumber,
    private val sampleLogIds: Set<String> = TutorialsAndDrillsCatalog.defaultPracticeLogs().map { it.id }.toSet(),
    val offered: Set<XpSource> = XpSource.entries.toSet(),
) {
    private val mutableState = MutableStateFlow(PracticeProgressUi())

    /** What the screens show. */
    val state: StateFlow<PracticeProgressUi> = mutableState.asStateFlow()

    private val mutex = Mutex()
    private var job: Job? = null
    private val factsCache = HashMap<String, ShotFacts>()

    /** Starts following the stored data; the stage and XP follow every change until [stop]. */
    fun start() {
        if (job?.isActive == true) return
        job = scope.launch { observe() }
    }

    /** Stops following the stored data. */
    fun stop() {
        job?.cancel()
        job = null
    }

    private suspend fun observe() {
        combine(
            listOf(
                storage.shotHistory.observeRecent(1),
                storage.tableProfiles.observeCreatedAt(),
                storage.tableFeedback.observeAll(),
                storage.practiceLog.observeAll(),
                storage.activityLog.observeAll(),
                fitCounts.filterNotNull(),
            ),
        ) { it.size }.collectLatest { sync() }
    }

    /** Works the XP and the stage out again now (one pass at a time) and updates [state]. */
    suspend fun sync() {
        mutex.withLock { withContext(workDispatcher) { pass() } }
    }

    /** [sync], then the stage reached that nobody was told about yet, if any: the caller announces it. */
    suspend fun syncAndTakeChange(): StageChange? {
        sync()
        return consumeUnannounced()
    }

    /** The stage reached that has not been announced, cleared so that it is announced once. */
    fun consumeUnannounced(): StageChange? {
        var taken: StageChange? = null
        mutableState.update { current ->
            taken = current.unannounced
            if (taken == null) current else current.copy(unannounced = null)
        }
        return taken
    }

    /** The sheet was opened: the "new at this stage" line goes. */
    fun markSheetOpened() {
        val stored = memory.load() ?: return
        if (!stored.sheetOpened) memory.save(stored.copy(sheetOpened = true))
        mutableState.update { it.copy(newAtStage = null) }
    }

    private suspend fun pass() {
        val counts = fitCounts.value ?: return
        val now = clock()
        val today = dayOf(now)

        val stored = storage.shotHistory.all()
        val present = stored.mapTo(HashSet()) { it.id }
        factsCache.keys.retainAll(present)
        val shots = stored.mapNotNull { shot ->
            factsCache[shot.id] ?: ShotFacts.ofStored(shot)?.also { factsCache[shot.id] = it }
        }
        val events = XpEvents.build(
            shots = shots,
            tableCreatedAt = storage.tableProfiles.observeCreatedAt().first(),
            notes = storage.tableFeedback.observeAll().first(),
            practiceLog = storage.practiceLog.observeAll().first(),
            sampleLogIds = sampleLogIds,
            activity = storage.activityLog.all(),
        )
        val result = PracticeStages.earn(events, dayOf)

        val ledgerBefore = storage.xpLedger.all()
        val backfill = ledgerBefore.isEmpty() && shots.any { it.made != null }
        val rows = ledgerRowsToAdd(result.days.values.toList(), ledgerBefore) + milestoneRows(shots, counts, ledgerBefore, today)
        if (rows.isNotEmpty()) storage.xpLedger.add(rows)
        val ledger = if (rows.isEmpty()) ledgerBefore else storage.xpLedger.all()
        val total = ledger.sumOf { it.xp }

        val storedStage = memory.load()
        val stage = PracticeStages.stageReached(storedStage?.number ?: 1, total)
        var change: StageChange? = null
        when {
            storedStage == null || backfill -> memory.save(StoredStage(stage, reachedAtEpochMs = null, sheetOpened = false))
            stage > storedStage.number -> {
                change = StageChange(storedStage.number, stage)
                memory.save(StoredStage(stage, reachedAtEpochMs = now, sheetOpened = false))
            }
        }
        val current = memory.load()
        val progress = PracticeStages.progress(total)
        val newAt = current?.takeIf {
            it.reachedAtEpochMs != null && !it.sheetOpened && it.number == progress.stage.number &&
                now - it.reachedAtEpochMs < NEW_LINE_MS
        }?.number

        val ui = buildUi(
            shots = shots,
            events = events,
            result = result.days,
            ledger = ledger,
            total = total,
            progress = progress,
            today = today,
            newAtStage = newAt,
        )
        mutableState.update { previous ->
            ui.copy(unannounced = change ?: previous.unannounced)
        }
    }

    /** The ledger rows for what [days] earned that the [ledger] does not already hold: positive differences only. */
    private fun ledgerRowsToAdd(days: List<com.runout.engine.profile.XpDay>, ledger: List<XpLedgerEntry>): List<XpLedgerEntry> {
        val held = HashMap<Pair<Long, String>, Int>()
        ledger.filterNot { it.source.startsWith(MILESTONE_PREFIX) }.forEach { held[it.day to it.source] = it.xp }
        return days.flatMap { day ->
            day.xpBySource.filterKeys { it in offered }.map { (source, xp) ->
                XpLedgerEntry(day.day, source.name, xp - (held[day.day to source.name] ?: 0))
            }
        }.filter { it.xp > 0 }
    }

    /** The milestones the counts have reached that the ledger has not paid, as rows dated today. */
    private fun milestoneRows(
        shots: List<ShotFacts>,
        counts: FitCounts,
        ledger: List<XpLedgerEntry>,
        today: Long,
    ): List<XpLedgerEntry> {
        val paid = paidMilestones(ledger)
        val reached = PracticeStages.newMilestones(milestoneCounts(shots, counts), paid)
        return reached.map { XpLedgerEntry(today, MILESTONE_PREFIX + it.name, it.xp) }
    }

    private fun buildUi(
        shots: List<ShotFacts>,
        events: List<XpEvent>,
        result: Map<Long, com.runout.engine.profile.XpDay>,
        ledger: List<XpLedgerEntry>,
        total: Int,
        progress: StageProgress,
        today: Long,
        newAtStage: Int?,
    ): PracticeProgressUi {
        val byDay = ledger.groupBy { it.day }
        val activeDays = ledger.filter { it.source == XpSource.ACTIVE_DAY.name && it.xp > 0 }.mapTo(HashSet()) { it.day }
        val week = (today - 6)..today
        val todayResult = result[today]
        val sources = XpSource.entries.filter { it in offered }.map { source ->
            SourceRow(
                source = source,
                todayCount = todayResult?.countOf(source) ?: 0,
                full = todayResult?.let { it.isFull(source) || it.capReached } == true,
                allTimeCount = result.values.sumOf { it.countOf(source) },
                allTimeXp = ledger.filter { it.source == source.name }.sumOf { it.xp },
            )
        }
        val todayFull = todayResult != null && (
            todayResult.capReached ||
                (
                    todayResult.isFull(XpSource.RECORD_SHOT) &&
                        sources.filter { it.todayCount > 0 }.all { it.full || it.source.dailyLimit == null }
                    )
            )
        val reachedMilestones = paidMilestones(ledger)
        return PracticeProgressUi(
            loaded = true,
            totalXp = total,
            progress = progress,
            todayXp = byDay[today]?.sumOf { it.xp } ?: 0,
            todayFull = todayFull,
            weekXp = week.sumOf { day -> byDay[day]?.sumOf { it.xp } ?: 0 },
            weekActiveDays = week.count { it in activeDays },
            sources = sources,
            milestones = Milestone.entries.map { MilestoneRow(it, it in reachedMilestones) },
            stageReachedDay = stageReachedDays(ledger, today),
            activeDays = activeDays,
            todayDay = today,
            lastSession = lastSessionOf(shots, events),
            thisMonth = monthRecap(today, shots, events, activeDays),
            lastMonth = monthRecap(previousMonthDay(today), shots, events, activeDays),
            placedMadeShots = shots.count { it.madeWithCueBallPlaced },
            newAtStage = newAtStage,
        )
    }

    private fun milestoneCounts(shots: List<ShotFacts>, counts: FitCounts): MilestoneCounts = MilestoneCounts(
        recordedShots = shots.count { it.made != null },
        shotsUsed = counts.shotsUsed,
        hardCuts = counts.hardCuts,
        madeWithCueBallPlaced = shots.count { it.madeWithCueBallPlaced },
    )

    /** The milestones the ledger has paid: the ones that have a row. */
    private fun paidMilestones(ledger: List<XpLedgerEntry>): Set<Milestone> =
        ledger.filter { it.source.startsWith(MILESTONE_PREFIX) && it.xp > 0 }
            .mapNotNull { row -> Milestone.entries.firstOrNull { it.name == row.source.removePrefix(MILESTONE_PREFIX) } }
            .toSet()

    /** For each open stage the player has reached, the first local day the running total of the ledger reached it. */
    private fun stageReachedDays(ledger: List<XpLedgerEntry>, today: Long): Map<Int, Long> {
        val daily = ledger.groupBy { it.day }.mapValues { (_, rows) -> rows.sumOf { it.xp } }.toSortedMap()
        val reached = HashMap<Int, Long>()
        var running = 0
        reached[1] = daily.keys.firstOrNull() ?: today
        for ((day, xp) in daily) {
            running += xp
            for (n in 2..PracticeStages.OPEN_STAGES) {
                if (n !in reached && running >= PracticeStages.xpForStage(n)) reached[n] = day
            }
        }
        return reached
    }

    private fun lastSessionOf(shots: List<ShotFacts>, events: List<XpEvent>): SessionRecap? {
        val counted = shots.filter { it.made != null }.sortedBy { it.atEpochMs }
        if (counted.isEmpty()) return null
        var start = counted.size - 1
        while (start > 0 && counted[start].atEpochMs - counted[start - 1].atEpochMs <= RunoutRating.SESSION_GAP_MS) start--
        val from = counted[start].atEpochMs
        val to = counted.last().atEpochMs
        val day = dayOf(to)
        return SessionRecap(
            shots = counted.size - start,
            racks = events.count { it is XpEvent.RackPlayed && it.isCounted() && it.atEpochMs in from..to },
            drillSets = events.count { it is XpEvent.DrillSetLogged && !it.builtInSample && dayOf(it.atEpochMs) == day },
            dayNumber = day,
        )
    }

    private fun monthRecap(inMonthOf: Long, shots: List<ShotFacts>, events: List<XpEvent>, activeDays: Set<Long>): MonthRecap {
        val key = monthKeyOf(inMonthOf)
        fun inMonth(epochMs: Long): Boolean = monthKeyOf(dayOf(epochMs)) == key
        return MonthRecap(
            activeDays = activeDays.count { monthKeyOf(it) == key },
            shots = shots.count { it.made != null && inMonth(it.atEpochMs) },
            racks = events.count { it is XpEvent.RackPlayed && it.isCounted() && inMonth(it.atEpochMs) },
            drillSets = events.count { it is XpEvent.DrillSetLogged && !it.builtInSample && inMonth(it.atEpochMs) },
        )
    }

    private fun XpEvent.RackPlayed.isCounted(): Boolean = finished && shotCount >= PracticeStages.MIN_RACK_SHOTS

    /** Some day in the month before the one [day] is in. */
    private fun previousMonthDay(day: Long): Long {
        val firstOfMonth = day - (isoDateOfDayNumber(day).substring(8, 10).toInt() - 1)
        return firstOfMonth - 1
    }

    /** `year * 12 + month - 1` of the calendar month [day] is in. */
    private fun monthKeyOf(day: Long): Long {
        val iso = isoDateOfDayNumber(day)
        return iso.substring(0, 4).toLong() * 12 + iso.substring(5, 7).toInt() - 1
    }

    companion object {
        /** The prefix of a ledger source that is a milestone, followed by the milestone's name. */
        const val MILESTONE_PREFIX: String = "milestone:"

        /** How long after a stage is reached its "new at this stage" line shows: 7 days. */
        const val NEW_LINE_MS: Long = 7L * 24L * 60L * 60L * 1000L

        /** The ledger source name of [milestone]. */
        fun milestoneSource(milestone: Milestone): String = MILESTONE_PREFIX + milestone.name
    }
}
