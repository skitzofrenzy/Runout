package com.runout.app.profile

import com.runout.app.navigation.DrillGuideAim
import com.runout.app.navigation.DrillGuideSource
import com.runout.app.planning.TableFeedbackEffects
import com.runout.app.planning.toEngineSpeedFeel
import com.runout.app.storage.RatingStateRepository
import com.runout.app.storage.ShotHistoryRepository
import com.runout.app.storage.TableFeedbackRepository
import com.runout.app.storage.currentEpochMillis
import com.runout.app.storage.db.dto.ShotAttemptPayloads
import com.runout.engine.calibration.SavedTableProfile
import com.runout.engine.model.PlayerProfile
import com.runout.engine.model.PocketId
import com.runout.engine.model.ShaftType
import com.runout.engine.model.TableSpec
import com.runout.engine.physics.PHYSICS_VERSION
import com.runout.engine.profile.AimErrorEstimator
import com.runout.engine.profile.AimErrorFit
import com.runout.engine.profile.FoulKind
import com.runout.engine.profile.FoulSummary
import com.runout.engine.profile.MissReason
import com.runout.engine.profile.PlayerStats
import com.runout.engine.profile.PlayerStatsAggregator
import com.runout.engine.profile.RatingResult
import com.runout.engine.profile.RatingShotCache
import com.runout.engine.profile.RunoutRating
import com.runout.engine.profile.ShotAttemptRecord
import com.runout.engine.profile.ShotClassifier
import com.runout.engine.profile.SpeedEstimate
import com.runout.engine.profile.SpeedTendency
import com.runout.engine.profile.TableSpeedFeel as EngineTableSpeedFeel
import com.runout.engine.profile.TrainingAdvice
import com.runout.engine.profile.TrainingAdvisor
import com.runout.engine.profile.TrainingDrill
import com.runout.engine.profile.nominalTable
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * What the statistics read besides the shot records: the player's saved tables (the records name them by id), the
 * aim error the player's profile starts from, and the shaft the player plays with.
 */
internal data class StatsInputs(
    val tables: List<SavedTableProfile> = emptyList(),
    val questionnaireAimErrorStdRad: Double = PlayerProfile.DEFAULT_AIM_ERROR_STD_RAD,
    val shaftType: ShaftType = ShaftType.STANDARD,
)

/** A saved table the statistics can be limited to. */
internal data class StatsTable(val id: String, val name: String)

/** One drill of the training plan with the reason it was chosen. */
internal data class TrainingPlanRow(val drillId: String, val drillTitle: String, val reason: String)

/** The first drill of the training plan, as the Home screen shows it. */
data class HomeTrainingPlan(val drillId: String, val drillTitle: String, val reason: String)

/** Where the personal aim error stands: it is worked out after the first numbers and only when the Pro view asks. */
internal sealed interface AimFitState {
    /** Nobody has asked for it yet. */
    data object NotRequested : AimFitState

    /** Fewer than [AimErrorEstimator.MIN_RECORDS] shots the fit can use ([have]). */
    data class NeedsMore(val have: Int) : AimFitState

    /** Being worked out. */
    data object Computing : AimFitState

    /** The fit and the shots it used. */
    data class Ready(val fit: AimErrorFit) : AimFitState
}

/**
 * Everything the My Stats & Training screen and the Home training card show.
 *
 * @property loaded False until the first numbers are in.
 * @property working True while numbers are being worked out again.
 * @property recordCount Shots saved on this device that could be read, over all tables.
 * @property unreadable Saved shots that could not be read and were left out.
 * @property tableFilter The saved table the numbers are limited to, or `null` for all tables.
 * @property tables The saved tables to filter by.
 * @property stats The statistics of the selected shots, `null` when none counts yet.
 * @property counted Shots of the selection with a known outcome.
 * @property speed The speed tendency of the selected table (or of all shots), `null` when none is known.
 * @property speedByTable The speed tendency of every table that has one, by table id.
 * @property advice What the advisor says about the selection.
 * @property plan The drills the advisor recommends, with their titles.
 * @property lastMiss The last missed shot of the selection.
 * @property aim The personal aim error.
 * @property planFit The aim error fitted to the shots of all tables, which plans may use: the Runout Rating's own fit
 * (the 300 newest shots, newer ones counting more). It is kept while a table is selected and while a new fit is being
 * worked out, so that it only changes when a new fit is ready (or when too few shots remain); `null` until then.
 * @property unlock How many of the recorded shots the aim fit can use, over all tables whatever table is selected, and
 * how settled the rating is: the count behind "Unlock your stats" ([StatsUnlock]).
 * @property rating The Runout Rating of the shots of all tables, whatever table is selected; `null` until the first
 * numbers are in.
 * @property ratingSessionStartEpochMs When the latest session of shots with an outcome began (a session ends after 2
 * hours without a shot), `null` without shots: where the rating history decides whether a snapshot is the same session's.
 *
 * One counting rule runs through the statistics: a shot counts toward the aim fit, the unlock and every "needs 20 shots"
 * message only when the aim fit can use it ([AimErrorEstimator.usableRecords], which [RunoutRating] applies too).
 * [counted] (shots with a known outcome) is what the numbers on the page are shares of, and is not a gate.
 */
internal data class PlayerStatsUiState(
    val loaded: Boolean = false,
    val working: Boolean = false,
    val recordCount: Int = 0,
    val unreadable: Int = 0,
    val tableFilter: String? = null,
    val tables: List<StatsTable> = emptyList(),
    val stats: PlayerStats? = null,
    val counted: Int = 0,
    val speed: SpeedEstimate? = null,
    val speedByTable: Map<String, SpeedEstimate> = emptyMap(),
    val advice: TrainingAdvice = TrainingAdvice(emptyList(), null, emptyList()),
    val plan: List<TrainingPlanRow> = emptyList(),
    val lastMiss: ShotAttemptRecord? = null,
    val aim: AimFitState = AimFitState.NotRequested,
    val planFit: AimErrorFit? = null,
    val unlock: StatsUnlock = StatsUnlock.Locked,
    val rating: RatingResult? = null,
    val ratingSessionStartEpochMs: Long? = null,
) {
    /** True when nothing is recorded to show (no shot with a known outcome in the selection). */
    val isEmpty: Boolean get() = loaded && counted == 0

    /**
     * True while the fit that plans may use is on its way: enough shots the fit can use are recorded for one, there is
     * none yet, and the numbers have not said that the shots cannot give one. It is false once the fit lands or is known
     * to be out of reach.
     */
    val planFitPending: Boolean
        get() = planFit == null && unlock.shots >= AimErrorEstimator.MIN_RECORDS && aim !is AimFitState.NeedsMore

    /** The first drill of the plan for the Home screen, once enough shots are recorded; `null` otherwise. */
    fun homeTrainingPlan(): HomeTrainingPlan? {
        if (tableFilter != null || recordCount < HOME_PLAN_MIN_RECORDS) return null
        val first = plan.firstOrNull() ?: return null
        return HomeTrainingPlan(first.drillId, first.drillTitle, first.reason)
    }

    companion object {
        /** Shots that have to be recorded before the Home screen offers the training plan. */
        const val HOME_PLAN_MIN_RECORDS: Int = 20
    }
}

/**
 * The player's own numbers, worked out in memory from the shots recorded with Played. Nothing is stored: the records are
 * read from [history] (and read again when one is added or removed), decoded off the main thread, and every number
 * here is computed from them each time.
 *
 * The first numbers (statistics, speed tendency, advice, last miss) are worked out together; the personal aim error is
 * worked out after them, and only once [requestAimFit] has been called. Records that cannot be decoded are skipped and
 * counted in [PlayerStatsUiState.unreadable]. Only the [maxRecords] most recent records are used.
 *
 * **The Runout Rating.** The unlock count and the rating are one calculation, [RunoutRating.compute] over the shots of
 * all tables, so the plan card, My Stats, Defaults and the rating page agree. It runs with every change of the records
 * (not only when the aim fit is asked for) on one [RatingShotCache] that this class alone uses, so a new shot costs the
 * preparation of that one shot. The fit that plans may use for all tables is that rating's own fit (newer shots count
 * more); the fit of a single table is the plain one. [ratingState] says which physics version the rating was last shown
 * under, and [physicsVersion] the one in force.
 */
internal class PlayerStatsState(
    private val history: ShotHistoryRepository,
    private val feedback: TableFeedbackRepository,
    private val scope: CoroutineScope,
    private val drills: List<TrainingDrill>,
    private val workDispatcher: CoroutineDispatcher = Dispatchers.Default,
    private val maxRecords: Int = MAX_RECORDS,
    private val ratingState: RatingStateRepository? = null,
    private val physicsVersion: Int = PHYSICS_VERSION,
    private val clock: () -> Long = ::currentEpochMillis,
) {
    private val mutableState = MutableStateFlow(PlayerStatsUiState())

    /** The numbers to show. */
    val state: StateFlow<PlayerStatsUiState> = mutableState.asStateFlow()

    private val filter = MutableStateFlow<String?>(null)
    private val inputs = MutableStateFlow(StatsInputs())
    private val aimWanted = MutableStateFlow(false)
    private var job: Job? = null

    // The speed tendency does not depend on the table filter: it is kept while the records and the tables stay the same.
    private var tendencyCache: TendencyCache? = null

    private class Loaded(val records: List<ShotAttemptRecord>, val unreadable: Int)

    private class Request(
        val loaded: Loaded,
        val filter: String?,
        val inputs: StatsInputs,
        val aimWanted: Boolean,
    )

    private class RatingCache(
        val records: List<ShotAttemptRecord>,
        val inputs: StatsInputs,
        val shownPhysicsVersion: Int?,
        val rating: RatingResult,
    )

    private var ratingCache: RatingCache? = null

    // One cache of prepared shots for the whole session, used only from the work in `compute` (one pass at a time).
    private val ratingShotCache = RatingShotCache()

    private class TendencyCache(
        val records: List<ShotAttemptRecord>,
        val inputs: StatsInputs,
        val feel: Map<String, EngineTableSpeedFeel>,
        val tendency: SpeedTendency,
    )

    /** Starts reading the records; the numbers follow every change until [stop]. */
    fun start() {
        if (job?.isActive == true) return
        job = scope.launch { observe() }
    }

    /** Stops reading the records. */
    fun stop() {
        job?.cancel()
        job = null
    }

    /** Limits the numbers to the saved table [tableId], or to all tables for `null`. */
    fun selectTable(tableId: String?) {
        filter.value = tableId
    }

    /** Tells the state about the saved tables and the player's profile. */
    fun updateInputs(newInputs: StatsInputs) {
        inputs.value = newInputs
    }

    /** Asks for the personal aim error (Pro). It is worked out from then on. */
    fun requestAimFit() {
        aimWanted.value = true
    }

    private suspend fun observe() {
        val loadedFlow = history.observeRecent(maxRecords)
            .map { stored ->
                val decoded = stored.map { ShotAttemptPayloads.decodeOrNull(it.payloadJson) }
                Loaded(records = decoded.filterNotNull(), unreadable = decoded.count { it == null })
            }
            .flowOn(workDispatcher)
        combine(loadedFlow, filter, inputs, aimWanted) { loaded, selected, readInputs, wantAim ->
            Request(loaded, selected, readInputs, wantAim)
        }.collectLatest { request -> compute(request) }
    }

    private suspend fun compute(request: Request) {
        val records = request.loaded.records
        val selected = request.filter
        val tables = request.inputs.tables.map { StatsTable(it.id, it.profileName) }
        mutableState.update {
            it.copy(
                working = true,
                recordCount = records.size,
                unreadable = request.loaded.unreadable,
                tableFilter = selected,
                tables = tables,
            )
        }
        val feel = request.inputs.tables.mapNotNull { profile ->
            feedback.latestFor(profile.id)?.speed?.let { profile.id to it.toEngineSpeedFeel() }
        }.toMap()

        val core = withContext(workDispatcher) { computeCore(records, selected, request.inputs, feel) }
        // The shots the aim fit can use decide every gate below: the unlock, the fit's "needs more" and its progress.
        // For all tables that is the rating's own count; for one table, the shots of that table the fit can use.
        val shownVersion = ratingState?.lastShownPhysicsVersion()
        val rating = withContext(workDispatcher) { ratingFor(records, request.inputs, shownVersion) }
        val unlock = StatsUnlock.of(rating)
        val fitShots = if (selected == null) {
            rating.shotsUsed
        } else {
            withContext(workDispatcher) { usableOnTable(records, selected, request.inputs) }
        }
        // All tables: the rating's fit is ready already, so asking for it needs no further work.
        val readyFit = if (selected == null && request.aimWanted) rating.fit else null
        mutableState.update {
            it.copy(
                loaded = true,
                working = false,
                unlock = unlock,
                rating = rating,
                ratingSessionStartEpochMs = latestSessionStart(records),
                stats = core.stats,
                counted = core.counted,
                speed = core.speed,
                speedByTable = core.speedByTable,
                advice = core.advice,
                plan = core.plan,
                lastMiss = core.lastMiss,
                planFit = when {
                    selected == null && fitShots < AimErrorEstimator.MIN_RECORDS -> null
                    readyFit != null -> readyFit
                    else -> it.planFit
                },
                aim = when {
                    fitShots < AimErrorEstimator.MIN_RECORDS -> AimFitState.NeedsMore(fitShots)
                    readyFit != null -> AimFitState.Ready(readyFit)
                    request.aimWanted -> AimFitState.Computing
                    else -> AimFitState.NotRequested
                },
            )
        }

        if (request.aimWanted && selected != null && fitShots >= AimErrorEstimator.MIN_RECORDS) {
            val fit = withContext(workDispatcher) { fitAimError(records, selected, request.inputs) }
            mutableState.update {
                it.copy(aim = if (fit != null) AimFitState.Ready(fit) else AimFitState.NeedsMore(fitShots))
            }
        }
    }

    /** The Runout Rating of [records] (all tables), kept while the records, the inputs and the shown version stay the same. */
    private fun ratingFor(records: List<ShotAttemptRecord>, readInputs: StatsInputs, shownVersion: Int?): RatingResult {
        val cached = ratingCache
        if (cached != null && cached.records == records && cached.inputs == readInputs && cached.shownPhysicsVersion == shownVersion) {
            return cached.rating
        }
        val profiles = readInputs.tables.associateBy { it.id }
        return RunoutRating.compute(
            records = records,
            questionnaireAimErrorStdRad = readInputs.questionnaireAimErrorStdRad,
            nowEpochMs = clock(),
            physicsVersion = physicsVersion,
            shownPhysicsVersion = shownVersion,
            tableFor = { tableForRecord(it, profiles) },
            shaftType = readInputs.shaftType,
            cache = ratingShotCache,
        ).also { ratingCache = RatingCache(records, readInputs, shownVersion, it) }
    }

    /** How many shots on the saved table [tableId] the aim fit can use. */
    private fun usableOnTable(records: List<ShotAttemptRecord>, tableId: String, readInputs: StatsInputs): Int {
        val profiles = readInputs.tables.associateBy { it.id }
        return AimErrorEstimator.usableRecords(
            records = records.filter { it.tableProfileId == tableId },
            tableFor = { tableForRecord(it, profiles) },
            shaftType = readInputs.shaftType,
        ).size
    }

    /** When the latest session of the shots in [records] with an outcome began, or `null` without any. */
    private fun latestSessionStart(records: List<ShotAttemptRecord>): Long? =
        RatingSnapshots.latestSessionStart(records.filter { it.made != null }.map { it.recordedAtEpochMs })

    private class Core(
        val stats: PlayerStats?,
        val counted: Int,
        val speed: SpeedEstimate?,
        val speedByTable: Map<String, SpeedEstimate>,
        val advice: TrainingAdvice,
        val plan: List<TrainingPlanRow>,
        val lastMiss: ShotAttemptRecord?,
    )

    private suspend fun computeCore(
        records: List<ShotAttemptRecord>,
        selected: String?,
        readInputs: StatsInputs,
        feel: Map<String, EngineTableSpeedFeel>,
    ): Core {
        val profiles = readInputs.tables.associateBy { it.id }
        val tableFor = { record: ShotAttemptRecord -> tableForRecord(record, profiles) }
        val inSelection = if (selected == null) records else records.filter { it.tableProfileId == selected }
        val counted = inSelection.count { it.made != null }
        if (counted == 0) {
            return Core(null, 0, null, emptyMap(), TrainingAdvice(emptyList(), null, emptyList()), emptyList(), null)
        }
        currentCoroutineContext().ensureActive()
        val stats = PlayerStatsAggregator.aggregate(records, selected, tableFor)
        currentCoroutineContext().ensureActive()

        val cached = tendencyCache
        val tendency = if (cached != null && cached.records == records && cached.inputs == readInputs && cached.feel == feel) {
            cached.tendency
        } else {
            val calibrated = readInputs.tables.filter { TableFeedbackEffects.isMeasured(it) }.map { it.id }.toSet()
            SpeedTendency.of(records, tableFor, feel, calibrated, readInputs.shaftType).also {
                tendencyCache = TendencyCache(records, readInputs, feel, it)
            }
        }
        val speed = if (selected == null) tendency.overall else tendency.byTable[selected]
        currentCoroutineContext().ensureActive()

        val lastMiss = inSelection.filter { it.made == false }.maxByOrNull { it.recordedAtEpochMs }
        val advice = TrainingAdvisor.advise(stats, speed, lastMiss, drills, onThisTable = selected != null)
        val titles = drills.associate { it.id to it.title }
        val plan = advice.items.mapNotNull { item ->
            titles[item.drillId]?.let { TrainingPlanRow(item.drillId, it, item.reason) }
        }
        return Core(stats, counted, speed, tendency.byTable, advice, plan, lastMiss)
    }

    private fun fitAimError(records: List<ShotAttemptRecord>, selected: String?, readInputs: StatsInputs): AimErrorFit? {
        val profiles = readInputs.tables.associateBy { it.id }
        val inSelection = if (selected == null) records else records.filter { it.tableProfileId == selected }
        return AimErrorEstimator.fit(
            records = inSelection,
            questionnaireAimErrorStdRad = readInputs.questionnaireAimErrorStdRad,
            tableFor = { tableForRecord(it, profiles) },
            shaftType = readInputs.shaftType,
        )
    }

    companion object {
        /** The most recent records the numbers are worked out from: older ones are left out to keep it quick. */
        const val MAX_RECORDS: Int = 300
    }
}

/**
 * The table of [record] for the inferences: the record's own size and pockets with the cloth of its saved table. A table
 * described only by feedback keeps the cloth it had before the feedback (the speed tendency is measured against the
 * unadjusted table, and the feedback is passed on separately); a measured table keeps its measured cloth and ball friction.
 */
internal fun tableForRecord(record: ShotAttemptRecord, profiles: Map<String, SavedTableProfile>): TableSpec {
    val nominal = record.nominalTable()
    val profile = record.tableProfileId?.let { profiles[it] } ?: return nominal
    return if (TableFeedbackEffects.isMeasured(profile)) {
        nominal.copy(
            cloth = profile.calibratedParams.cloth,
            ballContact = nominal.ballContact.copy(frictionMu = profile.calibratedParams.ballBallFrictionMuB),
        )
    } else {
        nominal.copy(cloth = profile.baseTableSpec.cloth)
    }
}

/**
 * The drill guide source for practising the shot of [record]: the table as it was before the shot, the planned target
 * ball and pocket, under a title that names the kind of shot.
 */
internal fun practiseSourceFor(record: ShotAttemptRecord): DrillGuideSource.Layout {
    val table = record.nominalTable()
    val pocketId = PocketId.entries.getOrNull(record.planned.pocketIndex)
    return DrillGuideSource.Layout(
        layout = record.layoutBefore.toLayout(table),
        aim = pocketId?.let { DrillGuideAim(record.planned.targetBall, it) },
        title = "Practise: " + PlayerStatsText.lastMissName(record),
    )
}

/** The words and numbers the My Stats & Training screen shows, kept apart from the layout so they can be tested. */
internal object PlayerStatsText {
    /** Fewest counted shots for a number to stand without a note that it rests on few shots. */
    const val THIN_DATA_SHOTS: Int = 20

    /** A speed that is off the plan by less than this share is called on plan. */
    private const val ON_PLAN_MARGIN: Double = 0.08

    /** [fraction] as a whole percent, e.g. "62 %". */
    fun percent(fraction: Double): String = "${(fraction.coerceIn(0.0, 1.0) * 100.0).roundToInt()} %"

    /** "Based on 12 shots" while [shots] is below [THIN_DATA_SHOTS], else `null`. */
    fun basedOn(shots: Int): String? = when {
        shots >= THIN_DATA_SHOTS -> null
        shots == 1 -> "Based on 1 shot"
        else -> "Based on $shots shots"
    }

    /**
     * The fouls line of the numbers card, "Fouls: 4 of 40 shots, most often no cushion", or `null` while no counted shot
     * has a foul. The kind is named only when [FoulSummary.mostCommon] has one.
     */
    fun foulsLine(fouls: FoulSummary): String? {
        if (fouls.count == 0) return null
        val shots = if (fouls.shots == 1) "1 shot" else "${fouls.shots} shots"
        val most = fouls.mostCommon?.let { ", most often ${foulPhrase(it)}" }.orEmpty()
        return "Fouls: ${fouls.count} of $shots$most"
    }

    private fun foulPhrase(kind: FoulKind): String = when (kind) {
        FoulKind.SCRATCH -> "scratch"
        FoulKind.NO_CUSHION -> "no cushion"
        FoulKind.WRONG_BALL_FIRST -> "wrong ball first"
        FoulKind.BALL_OFF_TABLE -> "ball off the table"
        FoulKind.OTHER -> "other fouls"
    }

    /** The name of the shot type of the last miss, with a capital letter ("Long thin cut, firm speed"). */
    fun lastMissName(record: ShotAttemptRecord): String =
        ShotClassifier.plainName(ShotClassifier.classify(record)).replaceFirstChar { it.uppercase() }

    /** What the player said about a miss, in one sentence, or `null` when they were not sure or did not say. */
    fun missReasonSentence(reason: MissReason?): String? = when (reason) {
        MissReason.THIN -> "You said you hit it too thin."
        MissReason.THICK -> "You said you hit it too full."
        MissReason.TOO_SOFT -> "You said it was too soft."
        MissReason.TOO_HARD -> "You said it was too hard."
        MissReason.RATTLED -> "You said it rattled in the pocket."
        MissReason.NOT_SURE, null -> null
    }

    /** The tile value and the sentence for the speed tendency in plain words. */
    class SpeedWords(val tile: String, val sentence: String)

    /**
     * The speed tendency in words. [estimate] is `null` or has fewer than [SpeedTendency.MIN_COUNT_FOR_ADVICE] shots when
     * nothing can be said yet. "Long" means the cue ball runs further than planned.
     */
    fun speedWords(estimate: SpeedEstimate?, onThisTable: Boolean): SpeedWords {
        if (estimate == null || estimate.count < SpeedTendency.MIN_COUNT_FOR_ADVICE) {
            return SpeedWords(
                tile = "–",
                sentence = "Update the table after a few more shots to see how your speed compares with the plan.",
            )
        }
        val away = estimate.medianRatio - 1.0
        val where = if (onThisTable) " on this table" else ""
        if (abs(away) < ON_PLAN_MARGIN - 1e-12) {
            return SpeedWords(tile = "On plan", sentence = "Your speed matches the plan$where.")
        }
        val percent = (abs(away) * 100.0).roundToInt()
        val direction = if (away > 0.0) "long" else "short"
        return SpeedWords(
            tile = "$percent % $direction",
            sentence = "Your shots run about $percent % $direction$where.",
        )
    }

    /** Radians as degrees with two decimals, e.g. "0.35°". For the Pro view only. */
    fun degrees(radians: Double): String {
        val hundredths = (radians * 180.0 / PI * 100.0).roundToInt()
        val whole = hundredths / 100
        val fraction = (hundredths % 100).toString().padStart(2, '0')
        return "$whole.$fraction°"
    }

    /** The personal aim error with its interval, e.g. "0.35° (0.25° to 0.50°)". For the Pro view only. */
    fun aimError(fit: AimErrorFit): String {
        val low = (if (fit.lowAtGridEdge) "under " else "") + degrees(fit.aimErrorLowRad)
        val high = (if (fit.highAtGridEdge) "over " else "") + degrees(fit.aimErrorHighRad)
        return "${degrees(fit.aimErrorStdRad)} ($low to $high)"
    }
}
