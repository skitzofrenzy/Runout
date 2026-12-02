package com.runout.app.ui

import com.runout.app.profile.PracticeProgressUi
import com.runout.app.profile.SourceRow
import com.runout.engine.profile.Milestone
import com.runout.engine.profile.PracticeStages
import com.runout.engine.profile.Stage
import com.runout.engine.profile.StageProgress
import com.runout.engine.profile.StageReward
import com.runout.engine.profile.XpSource

/**
 * The words of the practice stage card and the Practice stages sheet, kept apart from the layout so they can be checked
 * without a screen. A stage is *"Stage N"* and the page's heading *"Practice stage"*; the stages are never called levels.
 */
internal object PracticeStagesWording {
    const val SHEET_TITLE: String = "Practice stages"
    const val CARD_TITLE: String = "Practice stage"
    const val HOW_TO_EARN: String = "How to earn XP"
    const val SHEET_INTRO: String =
        "Stages show how much you practise and track with Runout. They don't measure skill: your Runout Rating does that."
    const val HOW_YOU_EARN: String = "How you earn XP"
    const val LIMITS_NOTE: String =
        "Each kind of XP has a daily limit, so steady practice counts most. Limits never change your stats or rating."
    const val MILESTONES_TITLE: String = "One-time rewards"
    const val STAGES_TITLE: String = "Stages"
    const val MORE_STAGES: String = "More stages come with updates. XP past Stage 12 is kept."
    const val NO_XP_TODAY: String = "Record a shot to earn XP today."
    const val TODAY_FULL: String = "Today's XP is full. Shots still count for your stats and rating."
    const val TOP_NOTE: String = "New stages come with updates. The XP you earn now counts toward them."
    const val FULL_FOR_TODAY: String = "Full for today"
    const val YOU_ARE_HERE: String = "You are here"
    const val CALENDAR_TITLE: String = "Practice calendar"
    const val YEAR_TITLE: String = "Year in practice"
    const val RECAP_TITLE: String = "Last session"
    const val MONTH_TITLE: String = "Month in review"

    /** The open stages' count, for "Stage 4 of 12". */
    val OPEN_STAGES: Int = PracticeStages.OPEN_STAGES

    /** [value] with thousands separated by commas: `2,390`. */
    fun thousands(value: Int): String {
        val digits = kotlin.math.abs(value).toString()
        val grouped = digits.reversed().chunked(3).joinToString(",").reversed()
        return if (value < 0) "-$grouped" else grouped
    }

    /** `Stage 4 of 12`. */
    fun stageOfOpen(number: Int): String = "Stage $number of $OPEN_STAGES"

    /** `Stage 5 · Regular`. */
    fun stageRow(stage: Stage): String = "Stage ${stage.number} · ${stage.name}"

    /** `2,390 of 2,800 XP · 410 to Stage 5`, or on the top open stage `Top stage for now · 2,140 XP toward stages to come`. */
    fun xpLine(progress: StageProgress): String {
        val next = progress.next
            ?: return "Top stage for now · ${thousands(progress.xpPastTop)} XP toward stages to come"
        return "${thousands(progress.totalXp)} of ${thousands(next.xpToReach)} XP · ${thousands(progress.xpToNext)} to Stage ${next.number}"
    }

    /** The line under the XP line: the new thing, today's XP, or what to do for some. */
    fun todayLine(ui: PracticeProgressUi): String = when {
        ui.todayFull -> TODAY_FULL
        ui.todayXp > 0 -> "Today +${thousands(ui.todayXp)} XP"
        else -> NO_XP_TODAY
    }

    /** Pro's line: `This week 1,020 XP · 4 active days`. */
    fun weekLine(ui: PracticeProgressUi): String =
        "This week ${thousands(ui.weekXp)} XP · ${ui.weekActiveDays} active ${if (ui.weekActiveDays == 1) "day" else "days"}"

    /**
     * What the stage brings, in the words of the *New at Stage N* line, or `null` for what this version does not offer (the
     * cloth colours and the best set per drill are not built yet) and for Stage 1, whose news is the card itself.
     */
    fun newThing(reward: StageReward?): String? = when (reward) {
        StageReward.PRACTICE_CALENDAR -> "your practice calendar"
        StageReward.LAST_SESSION_RECAP -> "your last-session recap"
        StageReward.MONTH_IN_REVIEW -> "your month in review"
        StageReward.SILVER_BADGE_RING -> "a silver badge ring"
        StageReward.YEAR_IN_PRACTICE -> "your year in practice"
        StageReward.GOLD_BADGE_RING -> "a gold badge ring"
        StageReward.STAGE_CARD,
        StageReward.BLUE_CLOTH,
        StageReward.GREY_CLOTH,
        StageReward.CAMEL_CLOTH,
        StageReward.CHARCOAL_CLOTH,
        StageReward.BEST_SET_PER_DRILL,
        null,
        -> null
    }

    /** `New at Stage 4: your last-session recap`, or `null` when the stage brings nothing this version offers. */
    fun newLine(stage: Stage): String? = newThing(stage.reward)?.let { "New at Stage ${stage.number}: $it" }

    /** The stage row's second line: `2,800 XP` and, where this version has it, `· New: practice calendar`. */
    fun stageDetail(stage: Stage): String {
        val xp = "${thousands(stage.xpToReach)} XP"
        val news = when (stage.reward) {
            StageReward.PRACTICE_CALENDAR -> "Practice calendar"
            StageReward.LAST_SESSION_RECAP -> "Last-session recap"
            StageReward.MONTH_IN_REVIEW -> "Month in review"
            StageReward.SILVER_BADGE_RING -> "Silver badge ring"
            StageReward.YEAR_IN_PRACTICE -> "Year in practice"
            StageReward.GOLD_BADGE_RING -> "Gold badge ring"
            else -> null
        }
        return if (news == null) xp else "$xp · New: $news"
    }

    /** The reading of the whole card for a screen reader. */
    fun cardDescription(ui: PracticeProgressUi, pro: Boolean): String = buildString {
        val progress = ui.progress
        append("Practice stage ${progress.stage.number} of $OPEN_STAGES, ${progress.stage.name}. ")
        val next = progress.next
        if (next == null) {
            append("Top stage for now, ${thousands(progress.xpPastTop)} XP toward stages to come. ")
        } else {
            append("${thousands(progress.totalXp)} of ${thousands(next.xpToReach)} XP, ${thousands(progress.xpToNext)} to stage ${next.number}. ")
        }
        val news = newLine(progress.stage).takeIf { ui.newAtStage == progress.stage.number }
        append(
            when {
                news != null -> news.replace("New at Stage", "New at stage")
                ui.todayFull -> TODAY_FULL
                ui.todayXp > 0 -> "Today ${thousands(ui.todayXp)} XP"
                else -> NO_XP_TODAY
            },
        )
        if (pro) append(". ${weekLine(ui)}")
        append(". Double-tap for all stages.")
    }

    /** `Stage 5 reached: Regular`. */
    fun stageReached(stage: Stage): String = "Stage ${stage.number} reached: ${stage.name}"

    /** [message], the shot's own snackbar line, joined with the stage: `Shot recorded · Stage 5 reached`. */
    fun shotAndStage(message: String, stage: Stage): String = "$message · Stage ${stage.number} reached"

    // The sources the sheet lists. Each is a title, the detail under it and the unit its all-time count is in.

    /** `Record a shot`. */
    fun sourceTitle(source: XpSource): String = when (source) {
        XpSource.RECORD_SHOT -> "Record a shot"
        XpSource.UPDATE_BY_HAND -> "Update the table by hand"
        XpSource.UPDATE_FROM_PHOTO -> "Update the table from a photo"
        XpSource.SAY_HOW_IT_MISSED -> "Say how it missed"
        XpSource.PLAY_RACK -> "Play a rack through"
        XpSource.LOG_DRILL_SET -> "Log a drill set"
        XpSource.ACTIVE_DAY -> "Active day"
        XpSource.SAVE_TABLE -> "Save a table"
        XpSource.DESCRIBE_TABLE -> "Describe a table"
        XpSource.SCAN_TABLE_PHOTO -> "Scan a table photo"
        XpSource.KEEP_SCORE -> "Keep score"
        XpSource.FINISH_LESSON -> "Finish a lesson"
        XpSource.CALIBRATE_TABLE -> "Calibrate a table"
    }

    /** The detail of a source: when it counts, in a few words. */
    fun sourceDetail(source: XpSource): String = when (source) {
        XpSource.RECORD_SHOT -> "Made or missed, the same"
        XpSource.UPDATE_BY_HAND -> "With the shot, when you moved the cue ball"
        XpSource.UPDATE_FROM_PHOTO -> "With the shot, in place of the by-hand bonus"
        XpSource.SAY_HOW_IT_MISSED -> "With a missed shot you gave a reason for"
        XpSource.PLAY_RACK -> "Every shot recorded and the table updated, at least ${PracticeStages.MIN_RACK_SHOTS}"
        XpSource.LOG_DRILL_SET -> "Up to ${PracticeStages.DRILL_SET_LIMIT_PER_DRILL} sets of a drill a day"
        XpSource.ACTIVE_DAY -> "The first shot, rack or drill set of the day"
        XpSource.SAVE_TABLE -> "Once for each table"
        XpSource.DESCRIBE_TABLE -> "Once for each table a day"
        XpSource.SCAN_TABLE_PHOTO -> "A photo confirmed as a new table"
        XpSource.KEEP_SCORE -> "A rack or frame added on the scorekeeper"
        XpSource.FINISH_LESSON -> "Once for each lesson"
        XpSource.CALIBRATE_TABLE -> "Once for each table in ${PracticeStages.CALIBRATION_REPEAT_DAYS} days"
    }

    private fun unit(source: XpSource, count: Int): String {
        val one = count == 1
        return when (source) {
            XpSource.RECORD_SHOT -> if (one) "shot" else "shots"
            XpSource.UPDATE_BY_HAND, XpSource.UPDATE_FROM_PHOTO -> if (one) "update" else "updates"
            XpSource.SAY_HOW_IT_MISSED -> if (one) "reason" else "reasons"
            XpSource.PLAY_RACK -> if (one) "rack" else "racks"
            XpSource.LOG_DRILL_SET -> if (one) "set" else "sets"
            XpSource.ACTIVE_DAY -> if (one) "day" else "days"
            XpSource.SAVE_TABLE, XpSource.DESCRIBE_TABLE, XpSource.CALIBRATE_TABLE -> if (one) "table" else "tables"
            XpSource.SCAN_TABLE_PHOTO -> if (one) "scan" else "scans"
            XpSource.KEEP_SCORE -> if (one) "rack" else "racks"
            XpSource.FINISH_LESSON -> if (one) "lesson" else "lessons"
        }
    }

    /** `Record a shot · 10 XP`. */
    fun sourceHeadline(source: XpSource): String = "${sourceTitle(source)} · ${source.xp} XP"

    /** The count against the daily limit: `Today 22 of 50`, or `Today 1` for a source without a limit. */
    fun todayCount(row: SourceRow): String = row.source.dailyLimit?.let { "Today ${row.todayCount} of $it" } ?: "Today ${row.todayCount}"

    /** The second line of a source row: its detail and today's count, or the check and `Full for today`. */
    fun sourceSecondLine(row: SourceRow): String =
        if (row.full) "${sourceDetail(row.source)} · $FULL_FOR_TODAY" else "${sourceDetail(row.source)} · ${todayCount(row)}"

    /** Pro's all-time line: `All time: 412 shots · 4,120 XP`. */
    fun allTime(row: SourceRow): String =
        "All time: ${thousands(row.allTimeCount)} ${unit(row.source, row.allTimeCount)} · ${thousands(row.allTimeXp)} XP"

    /** What a screen reader hears for a source row. */
    fun sourceDescription(row: SourceRow, pro: Boolean): String = buildString {
        append("${sourceTitle(row.source)}, ${row.source.xp} XP, ${sourceDetail(row.source).replaceFirstChar { it.lowercase() }}. ")
        append(if (row.full) "$FULL_FOR_TODAY." else "${todayCount(row)}.")
        if (pro) append(" ${allTime(row)}.")
    }

    /** The milestone's words: what the player has recorded. */
    fun milestoneTitle(milestone: Milestone): String = when (milestone) {
        Milestone.FIRST_SHOT -> "First recorded shot"
        Milestone.STATS_UNLOCKED -> "Stats unlocked: ${com.runout.engine.profile.RunoutRating.UNLOCK_SHOTS} shots the fit used"
        Milestone.FIFTY_SHOTS -> "50 shots the fit used, 15 of them cuts of half-ball or thinner"
        Milestone.HUNDRED_SHOTS -> "100 shots the fit used, 30 of them cuts of half-ball or thinner"
        Milestone.FORTY_PLACED_MADE -> "40 made shots with the cue ball placed or from a photo"
    }

    /** `150 XP`. */
    fun milestoneXp(milestone: Milestone): String = "${milestone.xp} XP"

    /**
     * The row of one open stage, for a screen reader: the end says whether it is current, was reached (on [reachedDate],
     * when it is known) or is ahead.
     */
    fun stageRowDescription(stage: Stage, current: Boolean, reached: Boolean, reachedDate: String?): String {
        val end = when {
            current -> "you are here"
            reached -> if (reachedDate != null) "reached $reachedDate" else "reached"
            else -> "not reached"
        }
        return "Stage ${stage.number}, ${stage.name}, ${stageDetail(stage).replace("·", ",")}, $end"
    }

    /** `Active on 18 of the last 84 days`. */
    fun calendarSentence(active: Int, days: Int): String = "Active on $active of the last $days days"

    /** `Last session: 32 shots · 3 racks · 1 drill set · 14 Nov`. */
    fun recapLine(shots: Int, racks: Int, drillSets: Int, date: String): String = buildString {
        append("$RECAP_TITLE: ${plural(shots, "shot", "shots")}")
        if (racks > 0) append(" · ${plural(racks, "rack", "racks")}")
        if (drillSets > 0) append(" · ${plural(drillSets, "drill set", "drill sets")}")
        append(" · $date")
    }

    /** `This month: 14 active days · 412 shots · 9 racks · 6 drill sets` (the label is `Last month` for the month before). */
    fun monthLine(label: String, activeDays: Int, shots: Int, racks: Int, drillSets: Int, short: Boolean = false): String =
        "$label: ${if (short) "$activeDays ${if (activeDays == 1) "day" else "days"}" else plural(activeDays, "active day", "active days")}" +
            " · ${plural(shots, "shot", "shots")} · ${plural(racks, "rack", "racks")} · ${plural(drillSets, "drill set", "drill sets")}"

    private fun plural(count: Int, one: String, many: String): String = "$count ${if (count == 1) one else many}"

    /** `14 Nov` for a local day number. */
    fun shortDate(dayNumber: Long): String {
        val iso = com.runout.app.storage.isoDateOfDayNumber(dayNumber)
        return "${iso.substring(8, 10).toInt()} ${MONTHS_SHORT[iso.substring(5, 7).toInt() - 1]}"
    }

    /** `12 November` for a local day number, for a screen reader. */
    fun longDate(dayNumber: Long): String {
        val iso = com.runout.app.storage.isoDateOfDayNumber(dayNumber)
        return "${iso.substring(8, 10).toInt()} ${MONTHS_LONG[iso.substring(5, 7).toInt() - 1]}"
    }

    val MONTHS_SHORT: List<String> = listOf("Jan", "Feb", "Mar", "Apr", "May", "Jun", "Jul", "Aug", "Sep", "Oct", "Nov", "Dec")
    val MONTHS_LONG: List<String> = listOf(
        "January", "February", "March", "April", "May", "June", "July", "August", "September", "October", "November", "December",
    )
}
