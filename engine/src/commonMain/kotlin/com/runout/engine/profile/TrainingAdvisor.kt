package com.runout.engine.profile

import com.runout.engine.model.PlayerProfile
import kotlin.math.abs
import kotlin.math.roundToInt

/** What a drill trains. */
enum class TrainingFocus {
    STRAIGHT_POT,
    CUT_HALF,
    CUT_THIN,
    LONG_POT,
    SPEED_CONTROL,
    STUN,
    FOLLOW,
    DRAW,
    SIDE_SPIN,
    RAIL_SHOT,
    POSITION,
}

/** A drill of the catalogue: its [id], [title] and what it trains. */
data class TrainingDrill(val id: String, val title: String, val focuses: Set<TrainingFocus>)

/** A recommended drill: [drillId], the [focus] it was chosen for and a one-line [reason] in plain English. */
data class TrainingItem(val drillId: String, val focus: TrainingFocus, val reason: String)

/** The last missed shot: its [type] and its name in plain English ([ShotClassifier.plainName]). */
data class LastMiss(val type: ShotType, val plainName: String)

/**
 * The advisor's answer: up to [MAX_ITEMS][TrainingAdvisor.MAX_ITEMS] drills ([items], the weak spots first), the
 * [lastMiss] and [adviceLines], plain sentences about the speed tendency, the weakest shot and position. Without
 * [TrainingAdvisor.MIN_RECORDS_FOR_ADVICE] counted shots [items] and [adviceLines] are empty.
 */
data class TrainingAdvice(
    val items: List<TrainingItem>,
    val lastMiss: LastMiss?,
    val adviceLines: List<String>,
)

/**
 * Chooses drills and says what the player's record shows.
 *
 * **Weak spots.** Each weak row of the statistics ([StatFlag.WEAK]) is mapped to the focuses it calls for and credits them
 * its deficit `e - k` (the shots the planner expected to be made beyond those made):
 *
 * | Row | Focuses |
 * |---|---|
 * | cut full | [TrainingFocus.STRAIGHT_POT] |
 * | cut three-quarter or half | [TrainingFocus.CUT_HALF] |
 * | cut quarter or thin | [TrainingFocus.CUT_THIN] |
 * | distance long | [TrainingFocus.LONG_POT] (besides the cut's, for a group) |
 * | spin stun, follow, draw | [TrainingFocus.STUN], [TrainingFocus.FOLLOW], [TrainingFocus.DRAW] |
 * | side spin | [TrainingFocus.SIDE_SPIN] |
 * | along the rail | [TrainingFocus.RAIL_SHOT] |
 *
 * The focuses are ranked by their total credit (ties in the order of [TrainingFocus]). A shot that is in a weak group and
 * a weak spin row counts in both rows, which is the intended weighting of the ranking, not a count of misses.
 *
 * **Other focuses.** [TrainingFocus.SPEED_CONTROL] is added when the speed tendency is notable
 * ([SpeedEstimate.isNotable]: `|median s - 1| >= 0.08` over at least 8 shots) and [TrainingFocus.POSITION] when the
 * position success rate is below [POSITION_SHORTFALL] (0.8) of its expected rate over at least
 * [POSITION_MIN_SHOTS] (15) shots.
 *
 * **Items.** At most [MAX_ITEMS] (3): the other focuses that apply come last and keep their place; the weak-spot focuses,
 * best first, fill the rest (at least one place when there is a weak spot). For each focus the first drill of the
 * catalogue that trains it is taken, once; a focus no drill trains is passed over.
 */
object TrainingAdvisor {
    const val MAX_ITEMS: Int = 3

    /** Fewest counted shots for any advice. */
    const val MIN_RECORDS_FOR_ADVICE: Int = 8

    const val POSITION_SHORTFALL: Double = 0.8
    const val POSITION_MIN_SHOTS: Int = 15

    /**
     * The advice for a player with [stats] and the speed [speed] (the estimate of the table in use, or the overall one;
     * `null` when there is none). [lastMissedRecord] is the player's last missed shot, [drills] the catalogue and
     * [onThisTable] whether the speed tendency belongs to the table in use ("on this table ...").
     */
    fun advise(
        stats: PlayerStats,
        speed: SpeedEstimate?,
        lastMissedRecord: ShotAttemptRecord?,
        drills: List<TrainingDrill>,
        onThisTable: Boolean = true,
    ): TrainingAdvice {
        val lastMiss = lastMissedRecord?.let {
            val type = ShotClassifier.classify(it)
            LastMiss(type, ShotClassifier.plainName(type))
        }
        if (stats.overall.attempts < MIN_RECORDS_FOR_ADVICE) return TrainingAdvice(emptyList(), lastMiss, emptyList())

        val weakCredit = weakSpotCredit(stats)
        val weakRanked = TrainingFocus.entries
            .filter { (weakCredit[it] ?: 0.0) > 0.0 }
            .sortedWith(compareByDescending<TrainingFocus> { weakCredit.getValue(it) }.thenBy { it.ordinal })

        val speedAdvice = speed?.takeIf { it.isNotable }
        val position = stats.position
        val positionWeak = position.expectedRate?.let {
            position.evaluated >= POSITION_MIN_SHOTS && (position.rate ?: 1.0) < POSITION_SHORTFALL * it
        } ?: false

        val others = buildList {
            if (speedAdvice != null) add(TrainingFocus.SPEED_CONTROL)
            if (positionWeak) add(TrainingFocus.POSITION)
        }
        val weakSlots = (MAX_ITEMS - others.size).coerceAtLeast(1)
        val focuses = weakRanked.take(weakSlots) + others

        val chosen = HashSet<String>()
        val items = ArrayList<TrainingItem>()
        for (focus in focuses) {
            if (items.size >= MAX_ITEMS) break
            val drill = drills.firstOrNull { focus in it.focuses && it.id !in chosen } ?: continue
            chosen += drill.id
            items += TrainingItem(drill.id, focus, reasonFor(focus, stats, speedAdvice, onThisTable))
        }

        val lines = ArrayList<String>()
        if (speedAdvice != null) lines += speedSentence(speedAdvice, onThisTable)
        weakestGroupSentence(stats)?.let { lines += it }
        if (positionWeak) lines += positionSentence(stats)
        return TrainingAdvice(items, lastMiss, lines)
    }

    /**
     * The sentence about a speed tendency: how much faster or slower than planned the cue ball runs, and what to play
     * instead where the plan says the median planned speed, e.g. "On this table your cue ball runs about 15 % faster
     * than planned. Play a touch softer: about speed 4.5 where the plan says 5." The speed to play is the planned one
     * divided by the ratio, on the player's scale ([PlayerProfile.unitsForSpeed], [PlayerProfile.formatSpeedUnits]).
     */
    fun speedSentence(speed: SpeedEstimate, onThisTable: Boolean = true): String {
        val percent = (abs(speed.medianRatio - 1.0) * 100.0).roundToInt()
        val where = if (onThisTable) "On this table your" else "Your"
        val planned = PlayerProfile.unitsForSpeed(speed.medianPlannedSpeedMps)
        val adjusted = PlayerProfile.unitsForSpeed(speed.medianPlannedSpeedMps / speed.medianRatio)
        val plan = PlayerProfile.formatSpeedUnits(planned)
        val play = PlayerProfile.formatSpeedUnits(adjusted)
        return if (speed.medianRatio > 1.0) {
            "$where cue ball runs about $percent % faster than planned. " +
                "Play a touch softer: about speed $play where the plan says $plan."
        } else {
            "$where cue ball runs about $percent % slower than planned. " +
                "Play a touch firmer: about speed $play where the plan says $plan."
        }
    }

    /** A weak row of the statistics as the advisor reads it: what to call it and its counts. */
    private class WeakRow(val label: String, val made: Int, val attempts: Int, val expected: Double) {
        val deficit: Double get() = expected - made
    }

    /** Every weak row, with the focuses it maps to (see the class notes). */
    private fun weakRows(stats: PlayerStats): List<Pair<TrainingFocus, WeakRow>> {
        val rows = ArrayList<Pair<TrainingFocus, WeakRow>>()
        for (row in stats.groups) {
            if (row.flag != StatFlag.WEAK) continue
            val weak = WeakRow(ShotClassifier.plainGroupName(row.key) + "s", row.made, row.attempts, row.expectedMade)
            rows += cutFocus(row.key.cut) to weak
            if (row.key.distance == DistanceBand.LONG) rows += TrainingFocus.LONG_POT to weak
        }
        for (row in stats.bySpin) {
            if (row.flag != StatFlag.WEAK) continue
            val (focus, label) = when (row.key) {
                SpinClass.STUN -> TrainingFocus.STUN to "Stun shots"
                SpinClass.FOLLOW -> TrainingFocus.FOLLOW to "Shots with follow"
                SpinClass.DRAW -> TrainingFocus.DRAW to "Shots with draw"
            }
            rows += focus to WeakRow(label, row.made, row.attempts, row.expectedMade)
        }
        for (row in stats.bySideSpin) {
            if (row.key && row.flag == StatFlag.WEAK) {
                rows += TrainingFocus.SIDE_SPIN to WeakRow("Shots with side spin", row.made, row.attempts, row.expectedMade)
            }
        }
        for (row in stats.byAlongRail) {
            if (row.key && row.flag == StatFlag.WEAK) {
                rows += TrainingFocus.RAIL_SHOT to WeakRow("Shots along the rail", row.made, row.attempts, row.expectedMade)
            }
        }
        return rows
    }

    /** The deficit `e - k` of every weak row, credited to the focuses it maps to (see the class notes). */
    private fun weakSpotCredit(stats: PlayerStats): Map<TrainingFocus, Double> {
        val credit = HashMap<TrainingFocus, Double>()
        for ((focus, row) in weakRows(stats)) credit[focus] = (credit[focus] ?: 0.0) + row.deficit
        return credit
    }

    private fun cutFocus(cut: CutBand): TrainingFocus = when (cut) {
        CutBand.FULL -> TrainingFocus.STRAIGHT_POT
        CutBand.THREE_QUARTER, CutBand.HALF -> TrainingFocus.CUT_HALF
        CutBand.QUARTER, CutBand.THIN -> TrainingFocus.CUT_THIN
    }

    private fun weakestGroupSentence(stats: PlayerStats): String? {
        val weakest = stats.groups
            .filter { it.flag == StatFlag.WEAK }
            .maxByOrNull { it.expectedMade - it.made } ?: return null
        return "Your ${ShotClassifier.plainGroupName(weakest.key)}s are your weakest: ${weakest.made} made from " +
            "${weakest.attempts}, where about ${weakest.expectedMade.roundToInt()} were expected."
    }

    private fun positionSentence(stats: PlayerStats): String {
        val position = stats.position
        val expected = ((position.expectedRate ?: 0.0) * 100.0).roundToInt()
        return "Your cue ball stopped where the plan wanted it on ${position.held} of ${position.evaluated} shots; " +
            "about $expected % was expected."
    }

    private fun reasonFor(
        focus: TrainingFocus,
        stats: PlayerStats,
        speed: SpeedEstimate?,
        onThisTable: Boolean,
    ): String = when (focus) {
        TrainingFocus.SPEED_CONTROL -> speed?.let { speedSentence(it, onThisTable).substringBefore(". ") + "." }
            ?: "Your speed does not match the plan."
        TrainingFocus.POSITION -> positionSentence(stats)
        else -> {
            val weak = weakRows(stats).filter { it.first == focus }.map { it.second }.maxByOrNull { it.deficit }
            if (weak != null) {
                "${weak.label.replaceFirstChar { it.uppercase() }}: ${weak.made} made from ${weak.attempts}, " +
                    "about ${weak.expected.roundToInt()} expected."
            } else {
                "This shot type is made less often than the plan expects."
            }
        }
    }
}
