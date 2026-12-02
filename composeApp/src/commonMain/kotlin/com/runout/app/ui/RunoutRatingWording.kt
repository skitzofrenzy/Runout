package com.runout.app.ui

import com.runout.app.storage.RatingSnapshot
import com.runout.app.storage.isoDateOfDayNumber
import com.runout.app.storage.localDayNumber
import com.runout.engine.model.ExperienceLevel
import com.runout.engine.model.PlayerProfile
import com.runout.engine.profile.RatingHold
import com.runout.engine.profile.RatingResult
import com.runout.engine.profile.RatingState
import com.runout.engine.profile.RunoutRating
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * The words of the Runout Rating card and page, kept apart from the layout so they can be checked without a screen.
 *
 * The rating is always *Runout Rating*, always with its own-measure line, and is never compared with another rating
 * system: there is no word here that names one, converts to one or calls the figure official, certified, accurate or an
 * average. No trademark sign is written until the name has been cleared.
 */
internal object RunoutRatingWording {
    const val NAME: String = "Runout Rating"
    const val CARD_OWN_MEASURE: String = "Runout's own measure, from your recorded shots."
    const val PAGE_OWN_MEASURE: String =
        "Worked out on this phone from the shots you have recorded. It is Runout's own measure, not a league or tournament rating."
    const val FOOTER: String =
        "Runout's rating is separate from the ratings and handicaps that leagues and tournaments use, and can't be compared " +
            "with them. It isn't affiliated with or endorsed by any rating organisation."
    const val SCALE_MIN: String = "0"
    const val SCALE_MAX: String = "999.9"
    const val HOW_SURE: String = "How sure is this?"
    const val OVER_TIME: String = "Your rating over time"
    const val WHAT_IT_MEASURES: String = "What it measures"
    const val HOW_WORKED_OUT: String = "How it's worked out"
    const val SHOW_AS_LIST: String = "Show as list"
    const val SHOW_AS_CHART: String = "Show as chart"
    const val HISTORY_STARTS_LATER: String = "Your history starts after your next session."
    const val RECALCULATED_LABEL: String = "Recalculated"
    const val RECALCULATED_BANNER: String =
        "Recalculated with improved physics. This change isn't progress or a slip: your shots were scored again."
    const val CUTS_TERM: String = "Cut of half-ball or thinner"
    const val CUTS_EXPLANATION: String = "A cut of about 22° or more, where the cue ball hits half the object ball or less."
    const val TURN_ON_PLAYED: String = "Turn on Played"
    const val PLAYED_ON_MESSAGE: String = "Played is on"
    const val LOCKED_TITLE: String = "Unlocks with your stats at 20 recorded shots"
    const val LOCKED_HELP: String = "Made and missed shots both count. Record them with Played on the Plan screen."
    const val SCALE_STAYS: String = "The scale stays the same as more is measured."

    /** The three steps of *How sure is this?*, in order. */
    val STEPS: List<RatingState> = listOf(RatingState.EARLY, RatingState.PROVISIONAL, RatingState.SETTLED)

    /** `561.4`: [rating] to one decimal, with no locale in it. */
    fun figure(rating: Double): String {
        val tenths = (RunoutRating.roundToTenth(rating) * 10.0).roundToInt()
        return "${tenths / 10}.${tenths % 10}"
    }

    /** `± 93`. */
    fun plusMinus(value: Int): String = "± $value"

    /** The state as a word: *Early estimate*, *Provisional* or *Settled*. */
    fun stateWord(state: RatingState): String = when (state) {
        RatingState.LOCKED -> "Locked"
        RatingState.EARLY -> "Early estimate"
        RatingState.PROVISIONAL -> "Provisional"
        RatingState.SETTLED -> "Settled"
    }

    /** The step label in *How sure is this?*: `Early`, `Provisional`, `Settled`. */
    fun stepWord(state: RatingState): String = when (state) {
        RatingState.EARLY -> "Early"
        RatingState.PROVISIONAL -> "Provisional"
        RatingState.SETTLED -> "Settled"
        RatingState.LOCKED -> "Locked"
    }

    /** `Unlocks with your stats at 20 shots: 12 of 20`. */
    fun lockedCardLine(shots: Int): String =
        "Unlocks with your stats at ${RunoutRating.UNLOCK_SHOTS} shots: ${shots.coerceAtMost(RunoutRating.UNLOCK_SHOTS)} of ${RunoutRating.UNLOCK_SHOTS}"

    /** `12 of 20 shots · about 2 full racks with Played`. */
    fun lockedProgress(shots: Int): String =
        "${shots.coerceAtMost(RunoutRating.UNLOCK_SHOTS)} of ${RunoutRating.UNLOCK_SHOTS} shots · about 2 full racks with Played"

    /** `Based on 23 recorded shots.` */
    fun countLine(shots: Int): String = "Based on $shots recorded ${if (shots == 1) "shot" else "shots"}."

    /** `Pro`: `From 62 shots · 18 cuts of half-ball or thinner`. */
    fun proCardLine(shots: Int, cuts: Int): String =
        "From $shots ${if (shots == 1) "shot" else "shots"} · $cuts ${if (cuts == 1) "cut" else "cuts"} of half-ball or thinner"

    /** The `From July` words of a stale rating: the month, with the year when it is not [nowEpochMs]'s year. */
    fun fromMonth(newestShotEpochMs: Long, nowEpochMs: Long): String {
        val (year, month, _) = dateParts(localDayNumber(newestShotEpochMs))
        val (thisYear, _, _) = dateParts(localDayNumber(nowEpochMs))
        val name = PracticeStagesWording.MONTHS_LONG[month - 1]
        return if (year == thisYear) "From $name" else "From $name $year"
    }

    /** `Your newest counted shot is from 14 July. Record shots to bring it up to date.` */
    fun staleLine(newestShotEpochMs: Long, nowEpochMs: Long): String {
        val (year, month, day) = dateParts(localDayNumber(newestShotEpochMs))
        val (thisYear, _, _) = dateParts(localDayNumber(nowEpochMs))
        val date = "$day ${PracticeStagesWording.MONTHS_LONG[month - 1]}" + if (year == thisYear) "" else " $year"
        return "Your newest counted shot is from $date. Record shots to bring it up to date."
    }

    private fun dateParts(dayNumber: Long): Triple<Int, Int, Int> {
        val iso = isoDateOfDayNumber(dayNumber)
        return Triple(iso.substring(0, 4).toInt(), iso.substring(5, 7).toInt(), iso.substring(8, 10).toInt())
    }

    /**
     * The change line, `+12.6 since your last session`, `−4.1 since your last session` (a true minus sign) or
     * `No change since your last session` for a change under 0.05; `null` when there is no change to show.
     */
    fun changeLine(change: Double?): String? {
        if (change == null) return null
        if (abs(change) < 0.05) return "No change since your last session"
        val size = figure(abs(change))
        return if (change > 0) "+$size since your last session" else "−$size since your last session"
    }

    /** `Up 12.6 since your last session`, for a screen reader. */
    fun changeSpoken(change: Double?): String? {
        if (change == null) return null
        if (abs(change) < 0.05) return "No change since your last session"
        val size = figure(abs(change))
        return if (change > 0) "Up $size since your last session" else "Down $size since your last session"
    }

    /** The hero card as one reading for a screen reader. */
    fun heroDescription(result: RatingResult, stale: String?, showChange: Boolean): String = buildString {
        val rating = result.rating ?: return@buildString
        append("$NAME, ${figure(rating)}")
        if (result.state != RatingState.SETTLED) result.plusMinus?.let { append(", plus or minus $it") }
        append(", ${stateWord(result.state).lowercase()}")
        stale?.let { append(", ${it.replaceFirstChar { c -> c.lowercase() }}") }
        append(". ${countLine(result.shotsUsed)} ")
        if (showChange) changeSpoken(result.changeSinceLastSession)?.let { append("$it. ") }
        append(PAGE_OWN_MEASURE)
    }

    /** The rating card on My Stats as one reading for a screen reader. */
    fun cardDescription(result: RatingResult?, shots: Int): String {
        val rating = result?.rating
        if (result == null || rating == null) {
            return "$NAME, unlocks with your stats at ${RunoutRating.UNLOCK_SHOTS} shots, " +
                "${shots.coerceAtMost(RunoutRating.UNLOCK_SHOTS)} of ${RunoutRating.UNLOCK_SHOTS}. Double-tap for details."
        }
        val pm = if (result.state != RatingState.SETTLED) result.plusMinus?.let { ", plus or minus $it" }.orEmpty() else ""
        return "$NAME, ${figure(rating)}$pm, ${stateWord(result.state).lowercase()}. $CARD_OWN_MEASURE Double-tap for details."
    }

    /** `Likely range 468 to 654`. */
    fun rangeLine(result: RatingResult): String? =
        result.range?.let { "Likely range ${it.lowWhole} to ${it.highWhole}" }

    /** `Scale from 0 to 999.9. Your rating 561.4, likely between 468 and 654.` (Pro adds the starting profiles.) */
    fun scaleDescription(result: RatingResult, pro: Boolean): String = buildString {
        val rating = result.rating ?: return@buildString
        append("Scale from $SCALE_MIN to $SCALE_MAX. Your rating ${figure(rating)}")
        result.range?.let { append(", likely between ${it.lowWhole} and ${it.highWhole}") }
        append(".")
        if (pro) {
            append(" Starting profiles: ")
            append(STARTING_PROFILES.joinToString(", ") { (level, at) -> "${PlanGlanceWording.levelName(level)} $at" })
            append(".")
        }
    }

    /** The three starting profiles and where each sits on the scale. */
    val STARTING_PROFILES: List<Pair<ExperienceLevel, Int>> = listOf(
        ExperienceLevel.BEGINNER to 250,
        ExperienceLevel.INTERMEDIATE to 500,
        ExperienceLevel.ADVANCED to 632,
    )

    /** `New to Pool start`. */
    fun startLabel(level: ExperienceLevel): String = "${PlanGlanceWording.levelName(level)} start"

    /** The text of the state under the steps (`bodySmall`); a hold, when there is one, replaces the state's own text. */
    fun stateText(result: RatingResult): String? {
        if (result.provisionalAgain) {
            val have = result.shotsSinceLongBreak ?: 0
            return "Last played over a year ago: provisional again until you record ${RunoutRating.NEW_SHOTS_AFTER_BREAK} " +
                "new shots ($have of ${RunoutRating.NEW_SHOTS_AFTER_BREAK})."
        }
        result.hold?.let { return holdText(it, result) }
        return when (result.state) {
            RatingState.EARLY ->
                "Early estimate: your rating can still move a lot. At ${RunoutRating.PROVISIONAL_SHOTS} shots, including " +
                    "${RunoutRating.PROVISIONAL_CUTS} cuts of half-ball or thinner, Runout can tell neighbouring skill levels apart."
            RatingState.PROVISIONAL ->
                "Provisional: the range is narrowing. It settles at ${RunoutRating.SETTLED_SHOTS} shots, including " +
                    "${RunoutRating.SETTLED_CUTS} cuts of half-ball or thinner."
            RatingState.SETTLED -> "Settled: new shots still move it, a little at a time."
            RatingState.LOCKED -> null
        }
    }

    private fun holdText(hold: RatingHold, result: RatingResult): String = when (hold) {
        RatingHold.RANGE_TOO_WIDE -> "A few more shots: your shots so far vary more than usual."
        RatingHold.RANGE_AT_EDGE ->
            "Your shots are at the edge of what Runout can measure yet. More shots will narrow the range."
        RatingHold.CUTS_CHECK_FAILED ->
            if (result.cutsCheck?.weakerThanExpected == false) {
                "Your cuts drop more often than your straight pots suggest, so the rating stays provisional. More cuts will settle it."
            } else {
                "Your cuts are weaker than your straight pots, so the rating stays provisional. Some half-ball and thinner cuts will help."
            }
    }

    /** `32 of 50 shots · 6 of 15 cuts`, or `null` once settled (and while the rating starts over after a long break). */
    fun progressLine(result: RatingResult): String? {
        val progress = result.progress ?: return null
        if (result.provisionalAgain) return null
        val shots = "${progress.shots.coerceAtMost(progress.shotsTarget)} of ${progress.shotsTarget} shots"
        return if (progress.cutsTarget > 0) {
            "$shots · ${progress.cuts.coerceAtMost(progress.cutsTarget)} of ${progress.cutsTarget} cuts"
        } else {
            shots
        }
    }

    /** The share of the way to the next state, by the less complete of the shots and the cuts (0 to 1). */
    fun progressFraction(result: RatingResult): Float {
        val progress = result.progress ?: return 1f
        val shots = progress.shots.toFloat() / progress.shotsTarget
        val cuts = if (progress.cutsTarget > 0) progress.cuts.toFloat() / progress.cutsTarget else 1f
        return minOf(shots, cuts).coerceIn(0f, 1f)
    }

    /** The steps as one reading: `Early estimate, step 1 of 3. Likely range 468 to 654. 32 of 50 shots, 6 of 15 cuts of half-ball or thinner.` */
    fun stepsDescription(result: RatingResult): String = buildString {
        val step = STEPS.indexOf(result.state) + 1
        append("${stateWord(result.state)}, step $step of 3.")
        rangeLine(result)?.let { append(" $it.") }
        progressLine(result)?.let { append(" ${it.replace(" · ", ", ").replace("cuts", "cuts of half-ball or thinner")}.") }
    }

    /** The whole of *What it measures*: what the rating covers, and what comes later. */
    fun whatItMeasures(placedMadeShots: Int, controlJoined: Boolean): List<String> = buildList {
        if (controlJoined) {
            add("Your rating measures potting and cue-ball control: how straight you send the cue ball, and how close it stops to where the plan wanted it.")
        } else {
            add("Right now your rating measures potting: how straight you send the cue ball, allowing for how hard each shot was.")
            add(
                "Cue-ball control joins it once Runout has $CONTROL_SHOTS made shots where you placed the cue ball where it stopped, " +
                    "or took a photo: ${placedMadeShots.coerceAtMost(CONTROL_SHOTS)} of $CONTROL_SHOTS.",
            )
        }
        add(SCALE_STAYS)
    }

    private const val CONTROL_SHOTS: Int = 40

    /** The five sentences of *How it's worked out* (the same in both modes). */
    val HOW_LINES: List<String> = listOf(
        "Every shot you record had a chance to drop that depends on how straight you send the cue ball.",
        "Runout finds the steadiness that best explains your makes and misses, allowing for how hard each shot was. " +
            "Missing a hard shot costs less than missing an easy one.",
        "Twice as steady adds 200 to your rating. 500 is the accuracy Runout assumes for ${PlanGlanceWording.levelName(ExperienceLevel.INTERMEDIATE)} " +
            "players before it knows you. It is not an average of players.",
        "Newer shots count more: a shot from ${RunoutRating.HALF_LIFE_SHOTS.toInt()} shots ago counts half as much.",
        "Made and missed shots count alike, so leaving out a miss makes the rating less true, not higher.",
    )

    /** Degrees to three decimals: `0.103°`. */
    fun degrees(radians: Double): String {
        val thousandths = (radians * 180.0 / PI * 1000.0).roundToInt()
        return "${thousandths / 1000}.${(thousandths % 1000).toString().padStart(3, '0')}°"
    }

    /** Pro's extra lines of *How it's worked out*. */
    fun proLines(result: RatingResult, units: UnitSystem, skippedShots: Int): List<String> = buildList {
        val fit = result.fit ?: return@buildList
        val speed = units.speed(PlayerProfile.REFERENCE_STROKE_SPEED_MPS, metricDecimals = 0)
        add("Your cue-line spread: ${degrees(fit.aimErrorStdRad)} (90 % range ${degrees(fit.aimErrorLowRad)}–${degrees(fit.aimErrorHighRad)}) at $speed")
        add(
            "${result.shotsUsed} shots used (worth about ${result.effectiveShots.roundToInt()}, with newer shots counting more) · " +
                "${result.cutsUsed} cuts of half-ball or thinner",
        )
        result.cutsCheck?.let {
            val tenths = (it.expectedMade * 10.0).roundToInt()
            add("Cuts check: ${it.made} made where ${tenths / 10}.${tenths % 10} were expected")
        }
        add("Scale: 500 + 200 × log₂(${degrees(RunoutRating.ANCHOR_SPREAD_RAD)} ÷ your spread)")
        result.closestStartingProfile?.let { add("Closest starting profile: ${PlanGlanceWording.levelName(it)}") }
        if (skippedShots > 0) add("Skipped without recording: $skippedShots ${if (skippedShots == 1) "shot" else "shots"}")
    }

    /** `28 Nov · 561.4 · 62 shots` (Pro: `28 Nov · 561.4 ± 62 · 62 shots`). */
    fun historyRow(snapshot: RatingSnapshot, pro: Boolean): String {
        val date = PracticeStagesWording.shortDate(localDayNumber(snapshot.sessionEndEpochMs))
        val figure = figure(snapshot.rating) + if (pro) " ± ${snapshot.plusMinus}" else ""
        return "$date · $figure · ${snapshot.shotsUsed} ${if (snapshot.shotsUsed == 1) "shot" else "shots"}"
    }

    /** The chart as one node: `Your rating over time: 8 sessions, from 512.3 on 2 September to 561.4 on 28 November.` */
    fun chartSummary(snapshots: List<RatingSnapshot>): String {
        val first = snapshots.first()
        val last = snapshots.last()
        return "$OVER_TIME: ${snapshots.size} sessions, from ${figure(first.rating)} on ${PracticeStagesWording.longDate(localDayNumber(first.sessionEndEpochMs))} " +
            "to ${figure(last.rating)} on ${PracticeStagesWording.longDate(localDayNumber(last.sessionEndEpochMs))}."
    }

    /** `2 Sep`: the label under a chart's first or last point. */
    fun chartDate(epochMs: Long): String = PracticeStagesWording.shortDate(localDayNumber(epochMs))
}
