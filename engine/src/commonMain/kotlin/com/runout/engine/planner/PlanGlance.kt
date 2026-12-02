package com.runout.engine.planner

import com.runout.engine.model.ExperienceLevel

/**
 * The plan on screen summed up: per-shot averages and run-out chance for the player's level series and, once the
 * player's own figures are available, for the player's own series, with the run-out chance of each skill level and the
 * level likely to run the shots out.
 *
 * **Shots counted.** The shots of the plan on screen: the shot on the table and every shot planned after it, the same
 * shots the run-out chance covers. Accepted shots are not counted: pass the window's shots (and series built from them),
 * not the accepted ones. [shotsCounted] is how many there are.
 *
 * [level] and [you] are [Series] of those shots. [levelChances] are the run-out chances of the same shots by each level's
 * starting profile ([RunoutOdds.estimateByLevel]), `null` until they are worked out; [likelyLevel] the lowest level at
 * [RunoutOdds.LIKELY_LEVEL_THRESHOLD] or more ([RunoutOdds.likelyLevel]), `null` when no level reaches it or the
 * chances are not known yet.
 *
 * [coversWholeRack] says whether the shots counted reach the end of the rack ([RunoutEstimate.coversWholeRack]), `null`
 * when the run-out estimate is not known; [lastBallOnly] is true when the only shot counted is the rack's last ball
 * (then no shot has a position, and [Series.averagePosition] is `null`).
 */
data class PlanGlance(
    val shotsCounted: Int,
    val level: Series,
    val you: Series?,
    val levelChances: Map<ExperienceLevel, Double>?,
    val likelyLevel: ExperienceLevel?,
    val coversWholeRack: Boolean?,
    val lastBallOnly: Boolean,
) {
    /**
     * One series of the shots counted.
     *
     * [averageMake] is the arithmetic mean of the shots' make probabilities, `null` when no shot is counted.
     * [averagePosition] is the mean of the position chances over the shots that have one (every shot but the rack's last
     * ball, and none that does not pot as planned), `null` when no shot has one. [positionShots] is how many shots that
     * mean is over. [runoutChance] is the position-aware run-out chance of the same shots ([RunoutEstimate.positionAware]),
     * `null` when it is not known. Averages are of the unrounded figures.
     */
    data class Series(
        val averageMake: Double?,
        val averagePosition: Double?,
        val positionShots: Int,
        val runoutChance: Double?,
    ) {
        companion object {
            /**
             * The series of shots whose make probabilities are [makes] and whose position chances are [positions] (one
             * per shot, `null` where a shot has none), with [runoutChance].
             */
            fun of(makes: List<Double>, positions: List<Double?>, runoutChance: Double?): Series {
                val held = positions.filterNotNull()
                return Series(
                    averageMake = if (makes.isEmpty()) null else makes.sum() / makes.size,
                    averagePosition = if (held.isEmpty()) null else held.sum() / held.size,
                    positionShots = held.size,
                    runoutChance = runoutChance,
                )
            }

            /** The series of [series]' shots, with its run-out chance. */
            fun of(series: PlanSeries): Series = of(
                makes = series.steps.map { it.makeProbability },
                positions = series.steps.map { it.positionChance },
                runoutChance = series.runoutChance,
            )
        }
    }

    companion object {
        /**
         * The glance of the plan on screen: [level] is the level series of its shots, [you] the player's own series of
         * the same shots once unlocked, [levelChances] the level chances once worked out.
         */
        fun of(
            level: PlanSeries,
            you: PlanSeries? = null,
            levelChances: Map<ExperienceLevel, Double>? = null,
        ): PlanGlance = of(
            makes = level.steps.map { it.makeProbability },
            positions = level.steps.map { it.positionChance },
            levelRunoutChance = level.runoutChance,
            coversWholeRack = level.estimate.coversWholeRack,
            you = you?.let { Series.of(it) },
            levelChances = levelChances,
        )

        /**
         * The glance of shots whose level make probabilities are [makes] and level position chances are [positions]
         * (one per shot counted, in playing order, `null` where a shot has none): for a plan whose run-out estimate is
         * not known yet ([levelRunoutChance] and [coversWholeRack] `null`), or for figures held elsewhere.
         */
        fun of(
            makes: List<Double>,
            positions: List<Double?>,
            levelRunoutChance: Double? = null,
            coversWholeRack: Boolean? = null,
            you: Series? = null,
            levelChances: Map<ExperienceLevel, Double>? = null,
        ): PlanGlance {
            require(makes.size == positions.size) { "One position chance (or null) per shot: ${makes.size} makes, ${positions.size} positions." }
            val level = Series.of(makes, positions, levelRunoutChance)
            return PlanGlance(
                shotsCounted = makes.size,
                level = level,
                you = you,
                levelChances = levelChances,
                likelyLevel = levelChances?.let { RunoutOdds.likelyLevel(it) },
                coversWholeRack = coversWholeRack,
                lastBallOnly = makes.size == 1 && positions.single() == null && coversWholeRack != false,
            )
        }
    }
}
