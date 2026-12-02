package com.runout.app.ui

import com.runout.app.planning.ChosenStopOutcome
import com.runout.app.planning.ChosenStopResult
import com.runout.app.planning.NextBallLeave
import com.runout.app.planning.PlannerStroke
import com.runout.engine.model.CushionId
import com.runout.engine.model.PlayerProfile
import com.runout.engine.physics.CueBallSpinPreset
import com.runout.engine.physics.TipOffset
import com.runout.engine.planner.RestTargetCandidate
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * The words for the result of choosing where the cue ball stops, in one place so the shot card, the step bar, the
 * "Your stop" sheet and the screen reader all say the same thing. Simple mode speaks plain English; Pro adds the
 * figures. Every function is pure: it reads a [ChosenStopResult] (or a part of it) and returns text.
 */
internal object ChosenStopWording {
    const val HEADER: String = "Your stop"
    const val WORKING: String = LoadingPhrases.WORKING_IT_OUT
    const val FAILED: String = "Couldn't work out a stroke for that spot. The plan is unchanged."
    const val CLOSEST_LABEL: String = "Closest"
    const val DETAILS: String = "Details"
    const val HANDLE_DESCRIPTION: String =
        "Cue ball stop. Double-tap for details. Double-tap and hold, then drag to choose where it stops."
    const val HANDLE_CLICK_LABEL: String = "Show details"
    const val HANDLE_PLANNED_STATE: String = DEFAULT_HANDLE_STATE
    const val LOUPE_BADGE_SIMPLE: String = "Cue ball stop"

    private const val NOT_REACHED: String = "No stroke stops there."
    private const val USE_THE_RING: String = "Drag the stop to the amber ring to use it."
    private const val PLAN_UNCHANGED: String = "The plan is unchanged."

    /** Under this miss the Simple card says the stroke lands right on the spot. */
    private const val RIGHT_ON_SPOT_METERS: Double = 0.02

    /** Under this miss the Pro title says "under 1 cm" (or "under 0.4 in"). */
    private const val UNDER_A_CM_METERS: Double = 0.01

    private const val NEARER_OR_FURTHER_METERS: Double = 0.10
    private const val CUT_CHANGE_DEGREES: Double = 5.0
    private const val MAKE_CHANGE_POINTS: Double = 3.0

    /** A tip height change under this is not worth a word. */
    private const val SAME_HEIGHT_RATIO: Double = 0.10
    private const val A_LITTLE_RATIO: Double = 0.30
    private const val SIDE_CHANGE_RATIO: Double = 0.10
    private const val NO_SIDE_RATIO: Double = 0.05

    /** The cue ball's line from the spot to the closest stop is "short" or "past" when this close to along the line of travel. */
    private const val ALONG_TRAVEL_COSINE: Double = 0.5

    // ---- Distances ---------------------------------------------------------------------------------------------

    /**
     * How far the stop is from the spot, as the screen reader's state description puts it: `"Your spot, stops 4
     * centimetres away"` (Imperial: `"Your spot, stops 2 inches away"`).
     */
    fun handleStateDescription(result: ChosenStopResult?, units: UnitSystem): String {
        val miss = result?.takeIf { it.outcome == ChosenStopOutcome.APPLIED }?.missMeters
        return if (miss == null) {
            HANDLE_PLANNED_STATE
        } else {
            "Your spot, stops ${units.distance(miss.coerceAtLeast(0.0), spoken = true)} away"
        }
    }

    // ---- The stroke --------------------------------------------------------------------------------------------

    /** The speed change as a phrase (`"a touch softer"`, `"much harder"`), or `null` when the speed is the same. */
    fun speedChange(plannedUnits: Double, chosenUnits: Double): String? {
        val quarters = ((chosenUnits - plannedUnits) / PlayerProfile.SPEED_UNIT_STEP).roundToInt()
        val size = when (abs(quarters)) {
            0 -> return null
            in 1..3 -> "a touch "
            in 4..8 -> ""
            else -> "much "
        }
        return size + if (quarters < 0) "softer" else "harder"
    }

    /**
     * The spin change as a phrase (`"a little more draw"`, `"with draw instead of follow"` is built by the caller from
     * the parts), or `null` when the spin is, for the player's purposes, the same.
     *
     * - The same family: a tip height change under `0.10 R` is left out; otherwise "more" or "less" of the family, with
     *   "a little" in front when the change is under `0.30 R`. Stun to stun is left out.
     * - A different family: `"draw instead of follow"` and the like.
     * - Side, when it changes by `0.10 R` or more: `"a little right side"`, `"right side"`, `"less side"` or `"no side"`.
     */
    fun spinChange(planned: PlannerStroke, chosen: RestTargetCandidate): String? {
        val parts = listOfNotNull(familyChange(planned, chosen), sideChange(planned.tip, chosen.tip))
        return parts.takeIf { it.isNotEmpty() }?.joinToString(" and ")
    }

    private fun familyChange(planned: PlannerStroke, chosen: RestTargetCandidate): String? {
        if (planned.family != chosen.family) {
            return "${familyWord(chosen.family)} instead of ${familyWord(planned.family)}"
        }
        if (chosen.family == CueBallSpinPreset.STUN) return null
        val change = chosen.tip.verticalRatio - planned.tip.verticalRatio
        if (abs(change) < SAME_HEIGHT_RATIO) return null
        // Draw is a lower tip, follow a higher one.
        val more = if (chosen.family == CueBallSpinPreset.DRAW) change < 0.0 else change > 0.0
        val amount = if (more) "more" else "less"
        val little = if (abs(change) < A_LITTLE_RATIO) "a little " else ""
        return "$little$amount ${familyWord(chosen.family)}"
    }

    private fun sideChange(planned: TipOffset, chosen: TipOffset): String? {
        val before = planned.sideRatio
        val after = chosen.sideRatio
        if (abs(after - before) < SIDE_CHANGE_RATIO) return null
        if (abs(after) < NO_SIDE_RATIO) return "no side"
        val lessOfTheSame = before * after > 0.0 && abs(after) < abs(before)
        if (lessOfTheSame) return "less side"
        val name = if (after < 0.0) "left" else "right"
        return if (abs(after) < A_LITTLE_RATIO) "a little $name side" else "$name side"
    }

    /**
     * How the chosen stroke differs from the planner's, as one phrase: `"a touch softer with a little more draw"`,
     * `"the same speed with more draw"`, `"a touch softer, same spin"`, or `"the planned stroke"` when nothing differs.
     * `null` when the planner's stroke is not known.
     */
    fun strokeChange(planned: PlannerStroke?, chosen: RestTargetCandidate): String? {
        if (planned == null) return null
        val speed = speedChange(planned.speedUnits, chosen.speedUnits)
        val spin = spinChange(planned, chosen)
        return when {
            speed == null && spin == null -> "the planned stroke"
            spin == null -> "$speed, same spin"
            speed == null -> "the same speed with $spin"
            else -> "$speed with $spin"
        }
    }

    /** The Simple card's sentence for a stroke that reaches the spot, with the route and how close it lands. */
    fun strokeSentence(result: ChosenStopResult, units: UnitSystem, spoken: Boolean = false): String {
        val applied = result.applied ?: return ""
        val change = strokeChange(result.plannerStroke, applied)
        val speed = "speed ${PlayerProfile.formatSpeedUnits(applied.speedUnits)}"
        val head = if (change == null) "To stop here: $speed" else "To stop here: $change ($speed)"
        return "$head${cushionsInSentence(applied.cushions)}. ${landsLine(applied.missMeters, units, spoken)}"
    }

    /** `"Lands about 4 cm away."`, or `"Lands right on the spot."` under 2 cm. */
    fun landsLine(missMeters: Double, units: UnitSystem, spoken: Boolean = false): String =
        if (missMeters < RIGHT_ON_SPOT_METERS) {
            "Lands right on the spot."
        } else {
            "Lands about ${units.distance(missMeters, spoken)} away."
        }

    // ---- Cushions ----------------------------------------------------------------------------------------------

    /** The Simple sentence's route: `", with no cushion"`, `", off the right long cushion, then the foot cushion"`, `", off 3 cushions"`. */
    fun cushionsInSentence(cushions: List<CushionId>): String = when {
        cushions.isEmpty() -> ", with no cushion"
        cushions.size >= 3 -> ", off ${cushions.size} cushions"
        else -> ", off " + cushions.joinToString(", then ") { "the ${it.label} cushion" }
    }

    /** The Pro route line: `"Route: no cushion"`, `"Route: off the right long cushion, then the foot cushion"`, `"Route: 3 cushions (right long, foot, left long)"`. */
    fun routeLine(cushions: List<CushionId>): String = when {
        cushions.isEmpty() -> "Route: no cushion"
        cushions.size >= 3 -> "Route: ${cushions.size} cushions (${cushions.joinToString(", ") { it.label }})"
        else -> "Route: off " + cushions.joinToString(", then ") { "the ${it.label} cushion" }
    }

    /** The short form for rows: `"no cushion"`, `"right long"`, `"right long, foot"`, `"3 cushions"`. */
    fun cushionsShort(cushions: List<CushionId>): String = when {
        cushions.isEmpty() -> "no cushion"
        cushions.size >= 3 -> "${cushions.size} cushions"
        else -> cushions.joinToString(", ") { it.label }
    }

    /** The step bar's Pro count: `"no cushion"`, `"1 cushion"`, `"2 cushions"`. */
    fun cushionCount(cushions: List<CushionId>): String = when (cushions.size) {
        0 -> "no cushion"
        1 -> "1 cushion"
        else -> "${cushions.size} cushions"
    }

    // ---- Pro figures -------------------------------------------------------------------------------------------

    /** The Pro title: `"Stops 4 cm from your spot"`, `"Stops under 1 cm from your spot"`. */
    fun proTitle(missMeters: Double, units: UnitSystem, spoken: Boolean = false): String =
        if (missMeters < UNDER_A_CM_METERS) {
            "Stops ${units.underTinyDistance(spoken)} from your spot"
        } else {
            "Stops ${units.distance(missMeters, spoken)} from your spot"
        }

    /** `"Speed 6.25 · 1.43 m/s · tip side 0.00 R, height −0.30 R"`. [speedMps] is the cue speed of the stroke. */
    fun proStrokeLine(candidate: RestTargetCandidate, speedMps: Double, units: UnitSystem, spoken: Boolean = false): String =
        "Speed ${PlayerProfile.formatSpeedUnits(candidate.speedUnits)} · ${units.speed(speedMps, spoken)} · " +
            "tip side ${fixed(candidate.tip.sideRatio, 2)} R, height ${fixed(candidate.tip.verticalRatio, 2)} R"

    /** `"Change from plan: speed −0.75 (7 → 6.25), height −0.20 R"`, or `"Change from plan: none"`. */
    fun proChangeLine(planned: PlannerStroke, chosen: RestTargetCandidate): String {
        val parts = ArrayList<String>(3)
        val speedDelta = chosen.speedUnits - planned.speedUnits
        if (abs(speedDelta) >= PlayerProfile.SPEED_UNIT_STEP / 2.0) {
            val sign = if (speedDelta < 0.0) "−" else "+"
            parts += "speed $sign${PlayerProfile.formatSpeedUnits(abs(speedDelta))} (${PlayerProfile.formatSpeedUnits(planned.speedUnits)} → " +
                "${PlayerProfile.formatSpeedUnits(chosen.speedUnits)})"
        }
        val sideDelta = chosen.tip.sideRatio - planned.tip.sideRatio
        if (abs(sideDelta) >= TIP_FIGURE_ROUNDING) parts += "side ${signed(sideDelta)} R"
        val heightDelta = chosen.tip.verticalRatio - planned.tip.verticalRatio
        if (abs(heightDelta) >= TIP_FIGURE_ROUNDING) parts += "height ${signed(heightDelta)} R"
        return "Change from plan: " + if (parts.isEmpty()) "none" else parts.joinToString(", ")
    }

    // ---- The next ball -----------------------------------------------------------------------------------------

    /**
     * The next ball from the new leave against the planner's: Simple `"Next ball #4: closer, a straighter angle, an easier pot."`,
     * Pro `"Next ball #4: 40 cm away, 15° cut, 94 % (plan: 85 cm, 32°, 86 %)"`. `null` when the plan has no next shot.
     */
    fun nextBallLine(result: ChosenStopResult, simple: Boolean, units: UnitSystem, spoken: Boolean = false): String? {
        val now = result.appliedLeave ?: return null
        val plan = result.plannerLeave
        return if (simple) nextBallSimple(now, plan) else nextBallPro(now, plan, units, spoken)
    }

    private fun nextBallSimple(now: NextBallLeave, plan: NextBallLeave?): String {
        if (plan == null) return "Next ball #${now.ballNumber}."
        val lead = if (now.ballNumber == plan.ballNumber) {
            "Next ball #${now.ballNumber}:"
        } else {
            "Next shot is now #${now.ballNumber} (was #${plan.ballNumber}):"
        }
        val nearer = now.distanceMeters <= plan.distanceMeters - NEARER_OR_FURTHER_METERS
        val further = now.distanceMeters >= plan.distanceMeters + NEARER_OR_FURTHER_METERS
        val straighter = degrees(now.cutAngleRadians) <= degrees(plan.cutAngleRadians) - CUT_CHANGE_DEGREES
        val wider = degrees(now.cutAngleRadians) >= degrees(plan.cutAngleRadians) + CUT_CHANGE_DEGREES
        val easier = (now.makeProbability - plan.makeProbability) * 100.0 >= MAKE_CHANGE_POINTS - POINT_EPSILON
        val harder = (plan.makeProbability - now.makeProbability) * 100.0 >= MAKE_CHANGE_POINTS - POINT_EPSILON
        if (!nearer && !further && !straighter && !wider && !easier && !harder && now.ballNumber == plan.ballNumber) {
            return "$lead about the same leave as the plan's."
        }
        val distance = if (nearer) "closer" else if (further) "further away" else "about as close"
        val angle = if (straighter) "a straighter angle" else if (wider) "a wider angle" else "about the same angle"
        val pot = if (easier) "an easier pot" else if (harder) "a harder pot" else "about as easy to pot"
        return "$lead $distance, $angle, $pot."
    }

    private fun nextBallPro(now: NextBallLeave, plan: NextBallLeave?, units: UnitSystem, spoken: Boolean): String {
        val figures = "${units.distance(now.distanceMeters, spoken)} away, ${degrees(now.cutAngleRadians).roundToInt()}° cut, " +
            "${wholePercent(now.makeProbability)} %"
        val head = "Next ball #${now.ballNumber}: $figures"
        if (plan == null) return head
        val ball = if (plan.ballNumber == now.ballNumber) "" else "#${plan.ballNumber}, "
        return "$head (plan: $ball${units.distance(plan.distanceMeters, spoken)}, ${degrees(plan.cutAngleRadians).roundToInt()}°, " +
            "${wholePercent(plan.makeProbability)} %)"
    }

    // ---- A spot no stroke reaches ------------------------------------------------------------------------------

    /** Where the closest stop lies against the spot, along the cue ball's last direction of travel. */
    enum class Direction(val word: String) { SHORT("short"), PAST("past"), SIDE("to the side") }

    /** Whether the closest stop of [result] is short of the spot, past it or to the side of it; `null` when that is not known. */
    fun closestDirection(result: ChosenStopResult): Direction? {
        val closest = result.closest ?: return null
        val heading = closest.finalHeading ?: return null
        val toStop = closest.achievedRest - result.target
        val distance = sqrt(toStop.x * toStop.x + toStop.y * toStop.y)
        val travel = sqrt(heading.x * heading.x + heading.y * heading.y)
        if (distance < 1e-9 || travel < 1e-9) return null
        val cosine = (toStop.x * heading.x + toStop.y * heading.y) / (distance * travel)
        return when {
            cosine <= -ALONG_TRAVEL_COSINE -> Direction.SHORT
            cosine >= ALONG_TRAVEL_COSINE -> Direction.PAST
            else -> Direction.SIDE
        }
    }

    /** `"No stroke stops there. Closest: 18 cm short."`, or just the first sentence when no stroke gets anywhere near. */
    fun notReachedMessage(result: ChosenStopResult, units: UnitSystem, spoken: Boolean = false): String {
        val closest = result.closest ?: return NOT_REACHED
        val direction = closestDirection(result)?.let { " ${it.word}" } ?: " away"
        return "$NOT_REACHED Closest: ${units.distance(closest.missMeters.coerceAtLeast(0.0), spoken)}$direction."
    }

    /** The lines of a spot that cannot be reached: the message, how to use the hint, and in Pro the closest stroke. */
    fun notReachedLines(result: ChosenStopResult, simple: Boolean, units: UnitSystem): List<String> {
        val closest = result.closest ?: return listOf(notReachedMessage(result, units))
        val lines = mutableListOf(notReachedMessage(result, units), USE_THE_RING)
        if (!simple) {
            lines += "Closest stroke: ${familyLabel(closest.family)} · speed ${PlayerProfile.formatSpeedUnits(closest.speedUnits)} · " +
                cushionsShort(closest.cushions)
        }
        return lines
    }

    // ---- The step bar ------------------------------------------------------------------------------------------

    /** The one line under the step bar for a finished request: reached, not reached or failed. */
    fun stepBarLine(result: ChosenStopResult, simple: Boolean, units: UnitSystem): String = when (result.outcome) {
        ChosenStopOutcome.FAILED -> FAILED
        ChosenStopOutcome.NOT_REACHED -> notReachedMessage(result, units)
        ChosenStopOutcome.APPLIED -> {
            val miss = result.applied?.missMeters ?: 0.0
            if (simple) {
                if (miss < RIGHT_ON_SPOT_METERS) "Stops right on your spot" else "Stops about ${units.distance(miss)} from your spot"
            } else {
                "${proTitle(miss, units)} · ${cushionCount(result.applied?.cushions.orEmpty())}"
            }
        }
    }

    /** What a screen reader says once when a request ends: the whole result, in the order the guide gives. */
    fun announcement(result: ChosenStopResult, simple: Boolean, units: UnitSystem): String = when (result.outcome) {
        ChosenStopOutcome.FAILED -> FAILED
        ChosenStopOutcome.NOT_REACHED -> "${notReachedMessage(result, units, spoken = true)} $PLAN_UNCHANGED"
        ChosenStopOutcome.APPLIED -> {
            val applied = result.applied
            val parts = if (applied == null) {
                emptyList()
            } else if (simple) {
                listOfNotNull(
                    strokeSentence(result, units, spoken = true),
                    nextBallLine(result, simple = true, units = units, spoken = true),
                )
            } else {
                listOfNotNull(
                    proTitle(applied.missMeters, units, spoken = true),
                    proStrokeLine(
                        applied,
                        result.appliedSpeedMps ?: PlayerProfile.speedForUnits(applied.speedUnits),
                        units,
                        spoken = true,
                    ),
                    routeLine(applied.cushions),
                    nextBallLine(result, simple = false, units = units, spoken = true),
                )
            }
            parts.joinToString(". ") { it.trimEnd('.') } + "."
        }
    }

    // ---- Ways to get there -------------------------------------------------------------------------------------

    /** The header above the alternatives, or `null` when there is only one way (then no list is shown). */
    fun waysHeader(count: Int): String? = if (count > 1) "Ways to get there ($count)" else null

    /** Line 1 of a way: `"Draw · speed 6.25 · right long, foot"`. */
    fun wayStroke(candidate: RestTargetCandidate): String =
        "${familyLabel(candidate.family)} · speed ${PlayerProfile.formatSpeedUnits(candidate.speedUnits)} · " +
            cushionsShort(candidate.cushions)

    /** Line 2 of a way: `"4 cm off · make 88 %"`. */
    fun wayOutcome(candidate: RestTargetCandidate, units: UnitSystem): String {
        val off = if (candidate.missMeters < UNDER_A_CM_METERS) units.underTinyDistance() else units.distance(candidate.missMeters)
        return "$off off · make ${wholePercent(candidate.makeProbability)} %"
    }

    /** The spin family as a heading: `"Draw"`, `"Stun"`, `"Follow"`. */
    fun familyLabel(family: CueBallSpinPreset): String = familyWord(family).replaceFirstChar { it.uppercase() }

    private fun familyWord(family: CueBallSpinPreset): String = when (family) {
        CueBallSpinPreset.DRAW -> "draw"
        CueBallSpinPreset.STUN -> "stun"
        CueBallSpinPreset.FOLLOW -> "follow"
    }

    // ---- The magnifier badge -----------------------------------------------------------------------------------

    /** The magnifier's badge: `"Cue ball stop"` in Simple, the distance to the next ball in Pro (`"38 cm to #4"`). */
    fun loupeBadge(simple: Boolean, distanceToNextMeters: Double?, nextBallNumber: Int?, units: UnitSystem): String =
        if (simple || distanceToNextMeters == null || nextBallNumber == null) {
            LOUPE_BADGE_SIMPLE
        } else {
            "${units.distance(distanceToNextMeters)} to #$nextBallNumber"
        }

    // ---- Number formats ----------------------------------------------------------------------------------------

    /** Tip figures under this round to `0.00`, so a zero change is not printed as `+0.00`. */
    private const val TIP_FIGURE_ROUNDING: Double = 0.005

    private const val POINT_EPSILON: Double = 1e-9

    private fun degrees(radians: Double): Double = abs(radians) * 180.0 / PI

    /** [value] with [decimals] decimals and a real minus sign; a value that rounds to zero carries no sign. */
    private fun fixed(value: Double, decimals: Int): String {
        var scale = 1
        repeat(decimals) { scale *= 10 }
        val scaled = (abs(value) * scale).roundToInt()
        val text = "${scaled / scale}.${(scaled % scale).toString().padStart(decimals, '0')}"
        return if (value < 0.0 && scaled != 0) "−$text" else text
    }

    /** [value] with two decimals and an explicit sign (`"+0.15"`, `"−0.75"`). */
    private fun signed(value: Double): String {
        val text = fixed(value, 2)
        return if (text.startsWith("−")) text else "+$text"
    }
}
