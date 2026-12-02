package com.runout.app.ui

import com.runout.app.profile.StatsSettled
import com.runout.engine.model.ExperienceLevel
import com.runout.engine.planner.PlanGlance
import com.runout.engine.planner.RunoutOdds
import com.runout.engine.planner.ShotDifficultyTier

/** The term the card's `ⓘ` opens. */
internal const val AVERAGE_OR_RUNOUT_TERM: String = "Average or run-out?"

/** What the card's `ⓘ` says about the rings and the run-out chance. */
internal const val AVERAGE_OR_RUNOUT_EXPLANATION: String =
    "The rings average each shot. A run-out needs every shot in a row, so it is lower: three shots at 90 % clear about 73 %."

/** The words of the plan-at-a-glance card and of the breakdown's header: pure, so they can be checked without a screen. */
internal object PlanGlanceWording {
    const val OVERLINE: String = "PER SHOT, ON AVERAGE"
    const val LAST_BALL: String = "Last ball"
    const val PLANNING: String = "Planning…"
    const val WORKING_IT_OUT: String = LoadingPhrases.WORKING_IT_OUT
    const val NOT_WORKING_AS_SET: String = "This shot doesn't work as set"
    const val EMPTY_FIGURE: String = "–"
    const val LEVEL_EVERY: String = "Every level"
    const val LEVEL_NONE: String = "Hard at every level"

    /** The level's name as the welcome tour words it. */
    fun levelName(level: ExperienceLevel): String = when (level) {
        ExperienceLevel.BEGINNER -> "New to Pool"
        ExperienceLevel.INTERMEDIATE -> "Casual / League"
        ExperienceLevel.ADVANCED -> "Advanced / Competitive"
    }

    /** [probability] as a whole percentage with a space before the sign: "87 %". */
    fun percent(probability: Double): String = "${wholePercent(probability)} %"

    fun tier(probability: Double): ShotDifficultyTier = ShotDifficultyTier.fromProbability(probability)

    /** The label over the run-out figure: the whole rack, the next shots, or one shot. */
    fun runoutLabel(shotsCounted: Int, coversWholeRack: Boolean?): String = when {
        coversWholeRack != false -> "Run-out chance"
        shotsCounted <= 1 -> "This shot"
        else -> "Next $shotsCounted shots"
    }

    /** The run-out figure: Simple "about 60 %" (to the nearest 5, "under 5 %" when that is 0), Pro "61 %". */
    fun runoutFigure(chance: Double, simple: Boolean): String =
        if (simple) roughChanceText(chance) else percent(chance)

    /** The label over the level value, by what the shots counted cover. */
    fun levelLabel(shotsCounted: Int, coversWholeRack: Boolean?): String = when {
        coversWholeRack != false -> "Likely to run out"
        shotsCounted <= 1 -> "Likely to make this shot"
        else -> "Likely to clear these $shotsCounted"
    }

    /** The lowest level at 50 % or more, in words; never the player's own level singled out. */
    fun levelValue(likely: ExperienceLevel?): String = when (likely) {
        ExperienceLevel.BEGINNER -> LEVEL_EVERY
        ExperienceLevel.INTERMEDIATE -> "${levelName(ExperienceLevel.INTERMEDIATE)} and up"
        ExperienceLevel.ADVANCED -> levelName(ExperienceLevel.ADVANCED)
        null -> LEVEL_NONE
    }

    /** True when [chance] reaches the level threshold: the same test the likely level uses. */
    fun isLikely(chance: Double): Boolean = chance >= RunoutOdds.LIKELY_LEVEL_THRESHOLD

    /** "With your stats: likely" or "... under half the time"; Pro adds the figure. */
    fun youLine(chance: Double, simple: Boolean): String {
        val words = if (isLikely(chance)) "likely" else "under half the time"
        return if (simple) "With your stats: $words" else "With your stats: $words (${percent(chance)})"
    }

    /** The legend's name for the player's own series, with the note on how settled it is. */
    fun legendYou(settled: StatsSettled?): String = when (settled) {
        StatsSettled.EARLY -> "You · early estimate"
        StatsSettled.PROVISIONAL -> "You · provisional"
        StatsSettled.SETTLED, null -> "You"
    }

    /** Pro's caption under a ring: "you 78 %", with "· early" while the estimate is early. */
    fun youCaption(probability: Double, settled: StatsSettled?): String =
        "you ${percent(probability)}" + if (settled == StatsSettled.EARLY) " · early" else ""

    /** The note on how settled the figures are, in the words the breakdown's you lines end with; `null` when settled. */
    fun settledNote(settled: StatsSettled?): String? = when (settled) {
        StatsSettled.EARLY -> "early estimate"
        StatsSettled.PROVISIONAL -> "provisional"
        StatsSettled.SETTLED, null -> null
    }

    /** What TalkBack hears for the "you" figure of a ring: "with your stats, early estimate, 78 percent". */
    private fun spokenYou(probability: Double, settled: StatsSettled?): String =
        "with your stats, " + (settledNote(settled)?.let { "$it, " } ?: "") + "${wholePercent(probability)} percent"

    /**
     * The merged card's one reading (the rings and the legend are decorative inside it). Locked: both figures at the level,
     * the run-out chance and the likely level; unlocked: each figure reads the level first and then "with your stats".
     */
    fun cardDescription(
        glance: PlanGlance,
        experience: ExperienceLevel,
        simple: Boolean,
        showRunoutChance: Boolean,
        settled: StatsSettled?,
    ): String = buildString {
        append("Plan at a glance. ")
        val level = glance.level
        val name = levelName(experience)
        level.averageMake?.let { make ->
            append("Make, ${wholePercent(make)} percent on average at $name level, ${tier(make).label.lowercase()}")
            glance.you?.averageMake?.let { append("; ${spokenYou(it, settled)}") }
            append(". ")
        }
        if (glance.lastBallOnly) {
            append("Position, last ball. ")
        } else {
            level.averagePosition?.let { position ->
                append("Position, ${wholePercent(position)} percent on average, ${tier(position).label.lowercase()}")
                glance.you?.averagePosition?.let { append("; ${spokenYou(it, settled)}") }
                append(". ")
            }
        }
        if (showRunoutChance) {
            level.runoutChance?.let { chance ->
                val spoken = if (simple) roughChanceText(chance).replace(" %", " percent") else "${wholePercent(chance)} percent"
                append("${runoutLabel(glance.shotsCounted, glance.coversWholeRack)} $spoken")
                glance.you?.runoutChance?.let { yours ->
                    val likely = if (isLikely(yours)) "likely" else "under half the time"
                    append(if (simple) "; with your stats, $likely" else "; with your stats, $likely, ${wholePercent(yours)} percent")
                }
                append(". ")
            }
        }
        glance.levelChances?.let {
            append("${levelLabel(glance.shotsCounted, glance.coversWholeRack)}: ${levelValue(glance.likelyLevel)}. ")
        }
        append("Double-tap for the plan breakdown.")
    }

    /** The unlock line, "Unlock your stats: 12 of 20 shots". */
    fun unlockLine(progress: String): String = "Unlock your stats: $progress"

    /** The unlock line as TalkBack hears it. */
    fun unlockDescription(progress: String): String = "Unlock your stats, $progress. Double-tap to see how."
}
