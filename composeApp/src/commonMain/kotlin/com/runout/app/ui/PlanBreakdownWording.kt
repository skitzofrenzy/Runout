package com.runout.app.ui

import com.runout.app.profile.StatsSettled
import com.runout.engine.model.ExperienceLevel
import com.runout.engine.model.PlayerProfile
import com.runout.engine.planner.PlannedShotStep
import com.runout.engine.planner.SeriesStep
import com.runout.engine.planner.ShotDifficultyTier
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.min
import kotlin.math.roundToInt

/** One line of an expanded breakdown row: a name and its value, which are read together. */
internal data class BreakdownLine(val name: String, val value: String)

/**
 * The words of the plan breakdown: the header, the figures of a row and the Shot and Position lines of an expanded row, in
 * Simple's words or Pro's numbers. Pure, so every threshold can be checked without a screen.
 */
internal object PlanBreakdownWording {
    const val TITLE: String = "Plan breakdown"
    const val FIRST_LINE: String =
        "Each row is one shot. The rings average these rows; a run-out needs every shot in a row, so its chance is " +
            "lower. It assumes you play every ball."
    const val LEVEL_GUIDE: String = "The lowest level that clears these exact shots more often than not. A guide, not a rating."
    const val FOOTER: String = "Later shots are planned as you go."
    const val NOT_WORKING: String = "Doesn't work as set"
    const val LAST_BALL_POSITION: String = "Last ball: no position to play."
    const val YOUR_LEVEL: String = "(your level)"

    /** "Shots 3–5 · from the shot on the table", or "Shots 3–9 · to the end of the rack". */
    fun subtitle(firstShot: Int, lastShot: Int, toEndOfRack: Boolean): String {
        val range = if (firstShot == lastShot) "Shot $firstShot" else "Shots $firstShot–$lastShot"
        return "$range · " + if (toEndOfRack) "to the end of the rack" else "from the shot on the table"
    }

    /** The first line of a row: "Shot 3 · #3 → Foot Right", plus " · on the table" or " · edited". */
    fun rowTitle(step: PlannedShotStep, onTable: Boolean, edited: Boolean): String = buildString {
        append("Shot ${step.stepNumber} · #${step.targetBall.number} → ${step.pocketId.displayName}")
        if (onTable) append(" · on the table")
        if (edited) append(" · edited")
    }

    /** "Make 87 % Easy" and "Position 75 % Easy" (or "Last ball"), the way the step bar words them. */
    fun makeText(make: Double): String = "Make ${PlanGlanceWording.percent(make)} ${PlanGlanceWording.tier(make).label}"

    fun positionText(position: Double?): String =
        if (position == null) PlanGlanceWording.LAST_BALL else "Position ${PlanGlanceWording.percent(position)} ${PlanGlanceWording.tier(position).label}"

    /** Pro's line for the player's own figures: "You: make 80 % · position 70 %". */
    fun youProLine(you: SeriesStep, settled: StatsSettled?): String {
        val position = you.positionChance?.let { " · position ${PlanGlanceWording.percent(it)}" }.orEmpty()
        return "You: make ${PlanGlanceWording.percent(you.makeProbability)}$position" + noteSuffix(settled)
    }

    /**
     * Simple's line for the player's own figures, in words against the level figures; the larger gap of the two decides.
     * Under 3 points either way is "about the same".
     */
    fun youSimpleLine(level: SeriesStep, you: SeriesStep, settled: StatsSettled?): String {
        val makeGap = (you.makeProbability - level.makeProbability) * 100.0
        val levelPosition = level.positionChance
        val youPosition = you.positionChance
        val positionGap = if (levelPosition != null && youPosition != null) (youPosition - levelPosition) * 100.0 else 0.0
        val gap = if (abs(positionGap) > abs(makeGap)) positionGap else makeGap
        val words = when {
            abs(gap) < 3.0 -> "about the same"
            gap > 0.0 -> "easier"
            gap >= -10.0 -> "a bit harder"
            else -> "harder"
        }
        return "With your stats: $words" + noteSuffix(settled)
    }

    private fun noteSuffix(settled: StatsSettled?): String = PlanGlanceWording.settledNote(settled)?.let { " ($it)" }.orEmpty()

    /** The level chances line of Pro's header: "New to Pool 18 % · Casual / League 52 % · Advanced / Competitive 81 %". */
    fun levelChancesPieces(chances: Map<ExperienceLevel, Double>): List<Pair<ExperienceLevel, String>> =
        ExperienceLevel.entries.mapNotNull { level ->
            chances[level]?.let { level to "${PlanGlanceWording.levelName(level)} ${PlanGlanceWording.percent(it)}" }
        }

    // ---- The Shot block --------------------------------------------------------------------------------------------

    /** What an expanded row needs to word its lines beyond the step itself. */
    class Context(
        val simple: Boolean,
        val tableLengthMeters: Double,
        val levelProfile: PlayerProfile,
        val youProfile: PlayerProfile?,
        val levelStep: SeriesStep?,
        val youStep: SeriesStep?,
        /** The make chance the next row shows, when that row pots the ball this shot leaves; see [nextShotLine]. */
        val nextStepMake: Double? = null,
    )

    /** The cut: Simple "Gentle cut", Pro "23°". */
    fun cutLine(step: PlannedShotStep, simple: Boolean): BreakdownLine {
        val degrees = abs(step.compensatedAim.geometricAim.cutAngleRadians) * 180.0 / PI
        val value = if (simple) {
            when {
                degrees < 10.0 -> "Almost straight"
                degrees < 30.0 -> "Gentle cut"
                degrees < 50.0 -> "Medium cut"
                else -> "Thin cut"
            }
        } else {
            "${degrees.roundToInt()}°"
        }
        return BreakdownLine("Cut", value)
    }

    /** The distance: the two legs added together, in table lengths for Simple. */
    fun distanceLine(step: PlannedShotStep, simple: Boolean, tableLengthMeters: Double): BreakdownLine {
        val aim = step.compensatedAim.geometricAim
        val cueLeg = aim.cueToGhostDistanceMeters
        val pocketLeg = aim.objectToPocketDistanceMeters
        val value = if (simple) {
            val lengths = (cueLeg + pocketLeg) / tableLengthMeters
            when {
                lengths < 0.5 -> "Short"
                lengths <= 1.0 -> "Medium"
                else -> "Long"
            }
        } else {
            "Cue ball to ball ${meters(cueLeg)} · ball to pocket ${meters(pocketLeg)}"
        }
        return BreakdownLine("Distance", value)
    }

    /** The room for error: the smaller aim margin against the level's cue-line spread at this speed; `null` without margins. */
    fun roomLine(step: PlannedShotStep, ctx: Context): BreakdownLine? {
        val low = step.aimMarginLowRad ?: return null
        val high = step.aimMarginHighRad ?: return null
        val spread = ctx.levelProfile.cueLineSpreadAt(step.cueSpeedMps)
        val ratio = if (spread > 0.0) min(abs(low), abs(high)) / spread else Double.POSITIVE_INFINITY
        val value = if (ctx.simple) {
            when {
                ratio >= 2.0 -> "Plenty of room"
                ratio >= 1.0 -> "Some room"
                else -> "Very little room"
            }
        } else {
            val yours = ctx.youProfile?.let { ", yours ${tenthsDegrees(it.cueLineSpreadAt(step.cueSpeedMps))}" }.orEmpty()
            "Aim window ${signedTenthsDegrees(low)} to ${signedTenthsDegrees(high)} · level spread ${tenthsDegrees(spread)}$yours"
        }
        return BreakdownLine("Room for error", value)
    }

    /** What stands in the way of the pocket: Simple only when blocked; Pro also says "Clear". */
    fun inTheWayLine(step: PlannedShotStep, simple: Boolean): BreakdownLine? {
        val balls = step.shadowingBallNumbers
        val share = step.windowShadowShare ?: 0.0
        val blocked = balls.isNotEmpty() && share > 0.0
        val list = balls.joinToString(", ") { "#$it" }
        return when {
            simple -> if (blocked) BreakdownLine("In the way", "Partly blocked by $list") else null
            blocked -> BreakdownLine("In the way", "$list ${if (balls.size == 1) "covers" else "cover"} ${PlanGlanceWording.percent(share)} of the pocket")
            else -> BreakdownLine("In the way", "Clear")
        }
    }

    /** A firm stroke widens the cue-line spread: Simple says so from a ratio of 1.25, Pro always gives the factor. */
    fun speedLine(step: PlannedShotStep, ctx: Context): BreakdownLine? {
        val base = ctx.levelProfile.aimErrorStdRad
        val ratio = if (base > 0.0) ctx.levelProfile.cueLineSpreadAt(step.cueSpeedMps) / base else 1.0
        return if (ctx.simple) {
            if (ratio >= 1.25) BreakdownLine("Speed", "Firm speed makes aiming harder") else null
        } else {
            BreakdownLine("Speed", "Speed ${PlayerProfile.formatSpeedUnits(step.recommendedSpeedUnits)} · aim spread ×${oneDecimal(ratio)}")
        }
    }

    /** Pro: the pocket's entry window at this speed. */
    fun pocketLine(step: PlannedShotStep): BreakdownLine? =
        step.pocketWindowRad?.let { BreakdownLine("Pocket", "Pocket window ${tenthsDegrees(it)} at this speed") }

    /** Pro: the spin's effects, already in the aim; left out when there is none. */
    fun spinLine(step: PlannedShotStep): BreakdownLine? {
        val aim = step.compensatedAim
        val squirt = aim.squirtAngleRadians
        val swerve = aim.swerveAngleRadians
        val throwAngle = aim.totalThrowAngleRadians
        if (listOf(squirt, swerve, throwAngle).all { abs(it) * 180.0 / PI < 0.05 }) return null
        return BreakdownLine(
            "Spin",
            "Squirt ${signedTenthsDegrees(squirt)} · swerve ${signedTenthsDegrees(swerve)} · throw ${signedTenthsDegrees(throwAngle)} (in the aim)",
        )
    }

    /**
     * The Shot block. Simple shows at most four lines (Cut, Distance, Room for error, then In the way when the pot is
     * blocked, otherwise Speed when it applies); Pro at most six, with numbers.
     */
    fun shotLines(step: PlannedShotStep, ctx: Context): List<BreakdownLine> {
        val lines = if (ctx.simple) {
            val tail = inTheWayLine(step, simple = true) ?: speedLine(step, ctx)
            listOfNotNull(cutLine(step, true), distanceLine(step, true, ctx.tableLengthMeters), roomLine(step, ctx), tail)
        } else {
            listOfNotNull(
                cutLine(step, false),
                distanceLine(step, false, ctx.tableLengthMeters),
                roomLine(step, ctx),
                inTheWayLine(step, false),
                pocketLine(step),
                spinLine(step),
                speedLine(step, ctx),
            )
        }
        return lines.take(if (ctx.simple) 4 else 6)
    }

    // ---- The Position block ----------------------------------------------------------------------------------------

    /**
     * The next shot the leave gives: Simple names its tier, Pro the make chance from the planned spot and on average.
     *
     * The step's next-shot figures come from the search's quick estimate of the next pot (one stroke), while the next
     * row shows that pot with its refined stroke. When the next row pots this ball, [nextStepMake] is its make chance:
     * the line then uses it from the planned spot and scales the average by the same ratio, so it agrees with the row.
     */
    fun nextShotLine(step: PlannedShotStep, simple: Boolean, nextStepMake: Double? = null): BreakdownLine {
        val ball = step.nextBallNumber
        val quick = step.nominalNextMake
        if (ball == null || quick == null) return BreakdownLine("Next shot", "Leaves no pot")
        val nominal = nextStepMake ?: quick
        val scale = if (nextStepMake != null && quick > 1e-6) nextStepMake / quick else 1.0
        if (simple) {
            val word = when (PlanGlanceWording.tier(nominal)) {
                ShotDifficultyTier.EASY -> "an easy pot"
                ShotDifficultyTier.MEDIUM -> "a medium pot"
                ShotDifficultyTier.HARD -> "a hard pot"
            }
            return BreakdownLine("Next shot", "Leaves #$ball $word")
        }
        val average = step.expectedNextMake?.let {
            " · ${PlanGlanceWording.percent((it * scale).coerceIn(0.0, 1.0))} on average where it may stop"
        }.orEmpty()
        return BreakdownLine("Next shot", "#$ball: ${PlanGlanceWording.percent(nominal)} from the planned spot$average")
    }

    /** How far the cue ball may stop from the planned spot: the level's figure, then "yours" when unlocked. */
    fun landingLine(step: PlannedShotStep, ctx: Context): BreakdownLine {
        val spread = step.uncertainty.landingSpreadRadiusMeters
        val value = if (ctx.simple) {
            when {
                spread <= 0.15 -> "Stops close to the planned spot"
                spread <= 0.40 -> "Stops near the planned spot"
                else -> "Can stop well off the planned spot"
            }
        } else {
            val yours = ctx.youStep?.let { " (yours ${centimetres(it.landingSpreadRadiusMeters)})" }.orEmpty()
            "Within ${centimetres(ctx.levelStep?.landingSpreadRadiusMeters ?: spread)} of the planned spot$yours"
        }
        return BreakdownLine("Landing", value)
    }

    /** The scratch risk: Simple warns from 10 %, Pro always gives the figure when it is not zero. */
    fun scratchLine(step: PlannedShotStep, simple: Boolean): BreakdownLine? {
        val scratch = step.uncertainty.scratchProbability
        return when {
            simple -> if (scratch >= 0.10) BreakdownLine("Scratch", "Watch the scratch") else null
            scratch > 0.0 -> BreakdownLine("Scratch", "Scratch ${PlanGlanceWording.percent(scratch)}")
            else -> null
        }
    }

    /** The balls this shot moves besides its own: Simple names them, Pro adds how far each goes. */
    fun movesLine(step: PlannedShotStep, simple: Boolean): BreakdownLine? {
        val moved = step.disturbedBalls.filter { it.pocketedIn == null }
        if (moved.isEmpty()) return null
        val value = if (simple) {
            "Moves " + moved.joinToString(", ") { "#${it.ballNumber}" }
        } else {
            "Moves " + moved.joinToString(", ") { ball ->
                val travel = ball.points.zipWithNext { a, b -> a.distanceTo(b) }.sum()
                "#${ball.ballNumber} about ${centimetres(travel)}"
            }
        }
        return BreakdownLine("Moves other balls", value)
    }

    /**
     * The Position block of a shot that has one: Next shot, Landing, then Scratch when it applies and the balls it moves.
     * Simple shows at most four lines, Pro at most six.
     */
    fun positionLines(step: PlannedShotStep, ctx: Context): List<BreakdownLine> =
        listOfNotNull(
            nextShotLine(step, ctx.simple, ctx.nextStepMake),
            landingLine(step, ctx),
            scratchLine(step, ctx.simple),
            movesLine(step, ctx.simple),
        ).take(if (ctx.simple) 4 else 6)

    // ---- Number formats --------------------------------------------------------------------------------------------

    private fun oneDecimal(value: Double): String {
        val tenths = (value * 10.0).roundToInt()
        return "${tenths / 10}.${abs(tenths % 10)}"
    }

    private fun meters(value: Double): String = "${oneDecimal2(value)} m"

    private fun oneDecimal2(value: Double): String {
        val hundredths = (value * 100.0).roundToInt()
        return "${hundredths / 100}.${abs(hundredths % 100).toString().padStart(2, '0')}"
    }

    private fun centimetres(value: Double): String = "${(value * 100.0).roundToInt()} cm"

    private fun tenthsDegrees(radians: Double): String = "${oneDecimal(radians * 180.0 / PI)}°"

    private fun signedTenthsDegrees(radians: Double): String {
        val tenths = (radians * 180.0 / PI * 10.0).roundToInt()
        val sign = if (tenths < 0) "−" else "+"
        return "$sign${abs(tenths) / 10}.${abs(tenths) % 10}°"
    }
}
