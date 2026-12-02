package com.runout.engine.profile

import kotlin.math.max
import kotlin.math.min

/** The kinds of activity that earn XP. Each has [xp] per unit and a [dailyLimit] of units a day (`null` for none). */
enum class XpSource(val xp: Int, val dailyLimit: Int?, val fromActivityLog: Boolean = false) {
    /** A shot recorded with a made or missed outcome. */
    RECORD_SHOT(10, 50),

    /** On a recorded shot, the cue ball was moved by hand more than 5 mm before the table was updated. Earned with the shot. */
    UPDATE_BY_HAND(5, 50),

    /** On a recorded shot, the table after was taken from a photo (in place of [UPDATE_BY_HAND]). Earned with the shot. */
    UPDATE_FROM_PHOTO(10, 50),

    /** On a missed shot, a reason was chosen. Earned with the shot. */
    SAY_HOW_IT_MISSED(2, 50),

    /** A rack played through with every shot recorded and the table updated. */
    PLAY_RACK(50, 4),

    /** A drill set saved in the practice log. */
    LOG_DRILL_SET(30, 6),

    /** The first counted shot, rack, drill set or scorekeeper rack of a day. */
    ACTIVE_DAY(25, 1),

    /** A new saved table that is named; once per table. */
    SAVE_TABLE(25, 2),

    /** A table described (*How does this table play?*); once per table a day. */
    DESCRIBE_TABLE(15, 3),

    /** A photo scan confirmed as a new table. */
    SCAN_TABLE_PHOTO(15, 4, fromActivityLog = true),

    /** A rack or frame added on the scorekeeper. */
    KEEP_SCORE(10, 10, fromActivityLog = true),

    /** A lesson played to its last step; once per lesson ever. */
    FINISH_LESSON(20, 5, fromActivityLog = true),

    /** The calibration drills saved for a table; once per table in [PracticeStages.CALIBRATION_REPEAT_DAYS] days. */
    CALIBRATE_TABLE(40, null, fromActivityLog = true),
}

/**
 * Something the player did that can earn XP, at [atEpochMs]. Events are plain values the app builds from what it stores;
 * none of them carries a measure of skill, so none can earn more for playing better.
 */
sealed interface XpEvent {
    val atEpochMs: Long

    /**
     * A shot recorded with `Played`. [made] is `null` for a skipped question, which earns nothing; a made and a missed shot
     * earn the same. [updateSource] says how the table after was entered, [cueBallPlaced] whether the cue ball was moved
     * more than 5 mm from where the update started it (`null` for a shot recorded before that was stored, which never earns
     * the by-hand bonus) and [missReason] the reason chosen for a miss.
     */
    data class ShotRecorded(
        override val atEpochMs: Long,
        val made: Boolean?,
        val updateSource: UpdateSource,
        val cueBallPlaced: Boolean?,
        val missReason: MissReason?,
    ) : XpEvent

    /**
     * A rack of [shotCount] shots that ended ([finished]) with `Rack complete` or a recorded foul, with every shot recorded
     * and the table updated. A rack of fewer than [PracticeStages.MIN_RACK_SHOTS] shots or one that was left earns nothing.
     */
    data class RackPlayed(override val atEpochMs: Long, val shotCount: Int, val finished: Boolean) : XpEvent

    /** A drill set of [drillId] saved in the practice log; [builtInSample] entries never count. */
    data class DrillSetLogged(override val atEpochMs: Long, val drillId: String, val builtInSample: Boolean = false) : XpEvent

    /** The saved table [tableId] was named. */
    data class TableSaved(override val atEpochMs: Long, val tableId: String) : XpEvent

    /** A description of table [tableId] was saved. */
    data class TableDescribed(override val atEpochMs: Long, val tableId: String) : XpEvent

    /** A photo scan was confirmed as a new table. */
    data class PhotoScanned(override val atEpochMs: Long) : XpEvent

    /** A rack or frame was added on the scorekeeper, or, when [takeBack], one was taken back with the `-1` correction. */
    data class ScorekeeperRack(override val atEpochMs: Long, val takeBack: Boolean = false) : XpEvent

    /** The lesson [lessonId] was played to its last step. */
    data class LessonFinished(override val atEpochMs: Long, val lessonId: String) : XpEvent

    /** The calibration drills were saved for table [tableId]. */
    data class TableCalibrated(override val atEpochMs: Long, val tableId: String) : XpEvent
}

/** [xp] granted for [source] on local day [day], at [atEpochMs]; negative for a taken-back scorekeeper rack. */
data class XpGrant(val day: Long, val source: XpSource, val xp: Int, val atEpochMs: Long)

/** One local day's XP: [xpBySource] earned and [countBySource] units counted against each source's limit. */
data class XpDay(val day: Long, val xpBySource: Map<XpSource, Int>, val countBySource: Map<XpSource, Int>) {
    /** The day's XP from all sources, which never exceeds [PracticeStages.DAILY_XP_CAP]. */
    val totalXp: Int get() = xpBySource.values.sum()

    /** `true` when the day's 1,000 XP are earned. */
    val capReached: Boolean get() = totalXp >= PracticeStages.DAILY_XP_CAP

    /** Units of [source] counted today. */
    fun countOf(source: XpSource): Int = countBySource[source] ?: 0

    /** `true` when [source] has reached its daily limit (never for a source without one). */
    fun isFull(source: XpSource): Boolean = source.dailyLimit?.let { countOf(source) >= it } ?: false
}

/**
 * The XP [earn] works out: every [grants] entry in time order and the [days] they fall on. [totalXp] is the XP of the
 * events given; the app keeps its own running total, to which it adds what is new.
 */
data class XpResult(val grants: List<XpGrant>, val days: Map<Long, XpDay>) {
    val totalXp: Int get() = grants.sumOf { it.xp }

    /** The XP earned on [day]; `0` for a day with none. */
    fun xpOnDay(day: Long): Int = days[day]?.totalXp ?: 0
}

/** A milestone: a one-time reward of [xp] for how much the player has recorded, never for how well they played. */
enum class Milestone(val xp: Int) {
    FIRST_SHOT(50),
    STATS_UNLOCKED(100),
    FIFTY_SHOTS(150),
    HUNDRED_SHOTS(200),
    FORTY_PLACED_MADE(150),
}

/**
 * The counts the milestones read: [recordedShots] with a made or missed outcome, [shotsUsed] the shots the aim fit used,
 * [hardCuts] the cuts of half-ball or thinner among them and [madeWithCueBallPlaced] the made shots whose cue ball was
 * placed by hand or taken from a photo.
 */
data class MilestoneCounts(
    val recordedShots: Int,
    val shotsUsed: Int,
    val hardCuts: Int,
    val madeWithCueBallPlaced: Int,
)

/** The colour of a stage badge's ring: the standard ring, silver from Stage 10 and gold from Stage 12. Decoration only. */
enum class BadgeTier { STANDARD, SILVER, GOLD }

/** What a stage brings, besides its place on the list. */
enum class StageReward {
    STAGE_CARD,
    PRACTICE_CALENDAR,
    BLUE_CLOTH,
    LAST_SESSION_RECAP,
    GREY_CLOTH,
    BEST_SET_PER_DRILL,
    CAMEL_CLOTH,
    MONTH_IN_REVIEW,
    CHARCOAL_CLOTH,
    SILVER_BADGE_RING,
    YEAR_IN_PRACTICE,
    GOLD_BADGE_RING,
}

/**
 * Practice stage [number]: its [name], the XP needed to reach it, its badge ring, what it brings ([reward], `null` for
 * the stages that are defined but not yet open) and whether it is [open] in this version.
 */
data class Stage(
    val number: Int,
    val name: String,
    val xpToReach: Int,
    val open: Boolean,
    val badge: BadgeTier,
    val reward: StageReward?,
)

/**
 * Where [totalXp] puts the player: the current [stage], the next one ([next], `null` on the top open stage),
 * [xpIntoStage] since the current stage was reached, [xpToNext] still needed (`0` on the top open stage) and
 * [fraction] of the way from this stage to the next (`1.0` on the top open stage). [xpPastTop] is the XP beyond the top
 * open stage's threshold, kept for the stages that open later.
 */
data class StageProgress(
    val totalXp: Int,
    val stage: Stage,
    val next: Stage?,
    val xpIntoStage: Int,
    val xpToNext: Int,
    val fraction: Double,
    val xpPastTop: Int,
) {
    /** `true` on the last stage open in this version. */
    val isTopForNow: Boolean get() = next == null
}

/**
 * Practice stages: how much a player practises and tracks with Runout, never how well they play.
 *
 * **XP.** [earn] works out the XP of a list of events. Each [XpSource] has XP per unit and a daily limit; the XP from all
 * sources together is capped at [DAILY_XP_CAP] a day, over local days. A day is whatever the `dayOf` function says: the
 * app maps a time to its local day number (see [dayKey]); nothing here reads a clock or a time zone. Events are taken in
 * time order, so a limit or the cap is filled by the earlier events of the day.
 *
 * **Honesty.** A missed shot earns what a made one does, and saying how it missed earns a little more. No make rate,
 * rating, drill score or rack result earns XP, and XP never enters the rating. The limits change only XP: a shot over
 * its limit still counts for the stats. A skipped question and a built-in sample drill earn nothing. The shots, tables
 * and drills the app never records as events (opening a screen, the break-speed meter) earn nothing by being absent.
 * The stage is a function of a running total the app keeps, which only grows: [stageReached] never gives a lower stage
 * than the one before.
 *
 * **Milestones** ([Milestone]) are one-time and outside the daily cap; [newMilestones] says which counts have reached one
 * the app has not paid yet.
 *
 * **Stages.** The XP needed to reach stage `n` is `150 * (n - 1)^2 + 100 * (n - 1)` ([xpForStage]). [STAGES] defines
 * [DEFINED_STAGES] of them; only the first [OPEN_STAGES] are open in this version, but XP past the last open one is
 * kept and places the player at once when more open ([stageOf]'s `openStages`).
 */
object PracticeStages {
    /** The most XP the limited sources give on one local day. */
    const val DAILY_XP_CAP: Int = 1000

    /** The stages this version defines. */
    const val DEFINED_STAGES: Int = 20

    /** The stages open in this version. */
    const val OPEN_STAGES: Int = 12

    /** The fewest shots of a rack that earns [XpSource.PLAY_RACK]. */
    const val MIN_RACK_SHOTS: Int = 5

    /** The most sets of one drill that earn [XpSource.LOG_DRILL_SET] in a day. */
    const val DRILL_SET_LIMIT_PER_DRILL: Int = 2

    /** Local days before a table's calibration earns [XpSource.CALIBRATE_TABLE] again. */
    const val CALIBRATION_REPEAT_DAYS: Int = 30

    private const val DAY_MS: Long = 24L * 60L * 60L * 1000L

    /** The local day number of [epochMs] for a zone [utcOffsetMs] ahead of UTC at that moment (days since 1970-01-01 there). */
    fun dayKey(epochMs: Long, utcOffsetMs: Long): Long = (epochMs + utcOffsetMs).floorDiv(DAY_MS)

    /** The XP needed to reach stage [n] (1 or more): `150 * (n - 1)^2 + 100 * (n - 1)`. */
    fun xpForStage(n: Int): Int {
        require(n >= 1) { "stage numbers start at 1" }
        val k = n - 1
        return 150 * k * k + 100 * k
    }

    private val NAMES: List<String> = listOf(
        "Chalked Up", "Warm-Up", "Open Table", "Back Again", "Regular", "Note Keeper", "Table Time", "Habit Formed",
        "Own Cue", "House Regular", "Cue Case", "Late Session", "Worn Tip", "Long Haul", "Closing Time", "Fixture",
        "Key Holder", "Devoted", "Marathon", "Part of the Furniture",
    )

    private val REWARDS: List<StageReward> = listOf(
        StageReward.STAGE_CARD, StageReward.PRACTICE_CALENDAR, StageReward.BLUE_CLOTH, StageReward.LAST_SESSION_RECAP,
        StageReward.GREY_CLOTH, StageReward.BEST_SET_PER_DRILL, StageReward.CAMEL_CLOTH, StageReward.MONTH_IN_REVIEW,
        StageReward.CHARCOAL_CLOTH, StageReward.SILVER_BADGE_RING, StageReward.YEAR_IN_PRACTICE, StageReward.GOLD_BADGE_RING,
    )

    /** The badge ring of stage [n]: silver from Stage 10, gold from Stage 12. */
    fun badgeOf(n: Int): BadgeTier = when {
        n >= 12 -> BadgeTier.GOLD
        n >= 10 -> BadgeTier.SILVER
        else -> BadgeTier.STANDARD
    }

    /** Every defined stage, 1 to [DEFINED_STAGES], with its name, threshold, badge and reward. */
    val STAGES: List<Stage> = (1..DEFINED_STAGES).map { n ->
        Stage(
            number = n,
            name = NAMES[n - 1],
            xpToReach = xpForStage(n),
            open = n <= OPEN_STAGES,
            badge = badgeOf(n),
            reward = REWARDS.getOrNull(n - 1),
        )
    }

    /** The stage numbered [n], or `null` when it is not defined. */
    fun stage(n: Int): Stage? = STAGES.getOrNull(n - 1)

    /**
     * The stage [totalXp] reaches, among the first [openStages] stages (the ones open in this version by default): the
     * highest whose threshold [totalXp] has reached. Below 0 XP is Stage 1.
     */
    fun stageOf(totalXp: Int, openStages: Int = OPEN_STAGES): Int {
        val top = openStages.coerceIn(1, DEFINED_STAGES)
        var stage = 1
        while (stage < top && totalXp >= xpForStage(stage + 1)) stage++
        return stage
    }

    /** The stage after [previousStage] and [totalXp]: never lower than [previousStage], so the stage never goes down. */
    fun stageReached(previousStage: Int, totalXp: Int, openStages: Int = OPEN_STAGES): Int =
        max(previousStage, stageOf(totalXp, openStages))

    /** The progress of [totalXp] through the stages open in this version (or the first [openStages] of them). */
    fun progress(totalXp: Int, openStages: Int = OPEN_STAGES): StageProgress {
        val number = stageOf(totalXp, openStages)
        val current = STAGES[number - 1]
        val top = openStages.coerceIn(1, DEFINED_STAGES)
        val clamped = max(totalXp, 0)
        if (number >= top) {
            return StageProgress(totalXp, current, null, clamped - current.xpToReach, 0, 1.0, clamped - current.xpToReach)
        }
        val next = STAGES[number]
        val span = next.xpToReach - current.xpToReach
        val into = clamped - current.xpToReach
        return StageProgress(totalXp, current, next, into, next.xpToReach - clamped, into.toDouble() / span, 0)
    }

    /** The milestones that [counts] have reached, in order. Counts only: nothing about how well the player played. */
    fun milestonesReached(counts: MilestoneCounts): List<Milestone> = buildList {
        if (counts.recordedShots >= 1) add(Milestone.FIRST_SHOT)
        if (counts.shotsUsed >= RunoutRating.UNLOCK_SHOTS) add(Milestone.STATS_UNLOCKED)
        if (counts.shotsUsed >= RunoutRating.PROVISIONAL_SHOTS && counts.hardCuts >= RunoutRating.PROVISIONAL_CUTS) {
            add(Milestone.FIFTY_SHOTS)
        }
        if (counts.shotsUsed >= RunoutRating.SETTLED_SHOTS && counts.hardCuts >= RunoutRating.SETTLED_CUTS) {
            add(Milestone.HUNDRED_SHOTS)
        }
        if (counts.madeWithCueBallPlaced >= PLACED_MADE_SHOTS) add(Milestone.FORTY_PLACED_MADE)
    }

    /** The milestones [counts] have reached that are not in [alreadyPaid], in order. */
    fun newMilestones(counts: MilestoneCounts, alreadyPaid: Set<Milestone>): List<Milestone> =
        milestonesReached(counts).filter { it !in alreadyPaid }

    /** Made shots with the cue ball placed or from a photo that [Milestone.FORTY_PLACED_MADE] asks for. */
    const val PLACED_MADE_SHOTS: Int = 40

    private class DayState {
        val counts = HashMap<XpSource, Int>()
        val xp = HashMap<XpSource, Int>()
        var total = 0
        val drillSets = HashMap<String, Int>()
        val described = HashSet<String>()
        val scoreGrants = ArrayList<Int>()

        fun count(source: XpSource): Int = counts[source] ?: 0
        fun hasRoom(source: XpSource): Boolean = source.dailyLimit?.let { count(source) < it } ?: true
    }

    /**
     * The XP earned by [events] (in any order; they are taken in time order, ties in the order given), with each time
     * turned into a local day by [dayOf].
     *
     * Per event: a recorded shot earns [XpSource.RECORD_SHOT] while the day has room, plus, with it, the photo bonus when
     * the table after came from a photo, else the by-hand bonus when the cue ball was placed by hand, plus the reason bonus
     * on a miss with a reason; a rack of at least [MIN_RACK_SHOTS] shots that finished earns [XpSource.PLAY_RACK]; a drill
     * set earns [XpSource.LOG_DRILL_SET] unless it is a built-in sample, up to [DRILL_SET_LIMIT_PER_DRILL] a drill a day;
     * a table saved earns once per table; a description once per table a day; a lesson once ever; a calibration once per
     * table in [CALIBRATION_REPEAT_DAYS] days. The first shot, rack, drill set or scorekeeper rack of a day also earns
     * [XpSource.ACTIVE_DAY]. A scorekeeper take-back removes the day's latest scorekeeper grant. A grant that would pass
     * the day's [DAILY_XP_CAP] is cut to what fits.
     */
    fun earn(events: List<XpEvent>, dayOf: (Long) -> Long): XpResult {
        val grants = ArrayList<XpGrant>()
        val days = HashMap<Long, DayState>()
        val savedTables = HashSet<String>()
        val finishedLessons = HashSet<String>()
        val calibratedOn = HashMap<String, Long>()

        for (event in events.sortedBy { it.atEpochMs }) {
            val day = dayOf(event.atEpochMs)
            val state = days.getOrPut(day) { DayState() }

            fun grant(source: XpSource): Int {
                val amount = min(source.xp, DAILY_XP_CAP - state.total)
                state.counts[source] = state.count(source) + 1
                if (amount <= 0) return 0
                state.total += amount
                state.xp[source] = (state.xp[source] ?: 0) + amount
                grants += XpGrant(day, source, amount, event.atEpochMs)
                return amount
            }

            fun activeDay() {
                if (state.count(XpSource.ACTIVE_DAY) == 0) grant(XpSource.ACTIVE_DAY)
            }

            when (event) {
                is XpEvent.ShotRecorded -> {
                    if (event.made == null || !state.hasRoom(XpSource.RECORD_SHOT)) continue
                    activeDay()
                    grant(XpSource.RECORD_SHOT)
                    when {
                        event.updateSource == UpdateSource.PHOTO -> grant(XpSource.UPDATE_FROM_PHOTO)
                        event.updateSource == UpdateSource.DRAG && event.cueBallPlaced == true -> grant(XpSource.UPDATE_BY_HAND)
                    }
                    if (event.made == false && event.missReason != null) grant(XpSource.SAY_HOW_IT_MISSED)
                }
                is XpEvent.RackPlayed -> {
                    if (!event.finished || event.shotCount < MIN_RACK_SHOTS || !state.hasRoom(XpSource.PLAY_RACK)) continue
                    activeDay()
                    grant(XpSource.PLAY_RACK)
                }
                is XpEvent.DrillSetLogged -> {
                    val sets = state.drillSets[event.drillId] ?: 0
                    if (event.builtInSample || sets >= DRILL_SET_LIMIT_PER_DRILL || !state.hasRoom(XpSource.LOG_DRILL_SET)) continue
                    state.drillSets[event.drillId] = sets + 1
                    activeDay()
                    grant(XpSource.LOG_DRILL_SET)
                }
                is XpEvent.TableSaved -> {
                    if (!savedTables.add(event.tableId) || !state.hasRoom(XpSource.SAVE_TABLE)) continue
                    grant(XpSource.SAVE_TABLE)
                }
                is XpEvent.TableDescribed -> {
                    if (event.tableId in state.described || !state.hasRoom(XpSource.DESCRIBE_TABLE)) continue
                    state.described += event.tableId
                    grant(XpSource.DESCRIBE_TABLE)
                }
                is XpEvent.PhotoScanned -> {
                    if (!state.hasRoom(XpSource.SCAN_TABLE_PHOTO)) continue
                    grant(XpSource.SCAN_TABLE_PHOTO)
                }
                is XpEvent.ScorekeeperRack -> {
                    if (event.takeBack) {
                        val given = state.scoreGrants.removeLastOrNull() ?: continue
                        state.total -= given
                        state.xp[XpSource.KEEP_SCORE] = (state.xp[XpSource.KEEP_SCORE] ?: 0) - given
                        state.counts[XpSource.KEEP_SCORE] = state.count(XpSource.KEEP_SCORE) - 1
                        grants += XpGrant(day, XpSource.KEEP_SCORE, -given, event.atEpochMs)
                    } else {
                        if (!state.hasRoom(XpSource.KEEP_SCORE)) continue
                        activeDay()
                        state.scoreGrants += grant(XpSource.KEEP_SCORE)
                    }
                }
                is XpEvent.LessonFinished -> {
                    if (event.lessonId in finishedLessons || !state.hasRoom(XpSource.FINISH_LESSON)) continue
                    finishedLessons += event.lessonId
                    grant(XpSource.FINISH_LESSON)
                }
                is XpEvent.TableCalibrated -> {
                    val last = calibratedOn[event.tableId]
                    if (last != null && day - last < CALIBRATION_REPEAT_DAYS) continue
                    calibratedOn[event.tableId] = day
                    grant(XpSource.CALIBRATE_TABLE)
                }
            }
        }

        val result = days.entries.filter { it.value.counts.isNotEmpty() }.sortedBy { it.key }.associate { (day, state) ->
            day to XpDay(day, state.xp.toMap(), state.counts.toMap())
        }
        return XpResult(grants, result)
    }
}
