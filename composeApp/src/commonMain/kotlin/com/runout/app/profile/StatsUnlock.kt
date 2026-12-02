package com.runout.app.profile

import com.runout.engine.profile.AimErrorEstimator
import com.runout.engine.profile.CutBand
import com.runout.engine.profile.RatingResult
import com.runout.engine.profile.RatingState
import com.runout.engine.profile.RunoutRating
import com.runout.engine.profile.ShotAttemptRecord
import com.runout.engine.profile.ShotClassifier

/** How settled the player's own figures are; the same states as the Runout Rating's. */
internal enum class StatsSettled {
    /** [StatsUnlock.UNLOCK_SHOTS] or more recorded shots. */
    EARLY,

    /** [StatsUnlock.PROVISIONAL_SHOTS] or more, [StatsUnlock.PROVISIONAL_CUTS] of them half-ball cuts or thinner. */
    PROVISIONAL,

    /** [StatsUnlock.SETTLED_SHOTS] or more, [StatsUnlock.SETTLED_CUTS] of them half-ball cuts or thinner. */
    SETTLED,
}

/**
 * Whether the player has recorded enough of their own shots for their figures to stand beside their level's.
 *
 * Only recorded shots count, and only the ones the aim fit actually uses ([AimErrorEstimator.usableRecords]): a shot
 * recorded with Played that the fit cannot rebuild (a missing ball, an aim that is no longer a pot) counts for nothing,
 * so the number on screen is the number the fit will use.
 *
 * @property shots The recorded shots the aim fit uses.
 * @property halfBallOrThinnerShots How many of them are half-ball cuts or thinner (a planned cut of 22.5 degrees or more).
 * @property ratingState The state of the Runout Rating the counts belong to (see [of]), `null` when only counts are
 * known. With a state, [settled] is that state, so the plan card, Defaults and the rating say the same thing: the range
 * and the cuts check take part, not only the counts. Without one, [settled] reads the counts alone.
 */
internal data class StatsUnlock(
    val shots: Int,
    val halfBallOrThinnerShots: Int = 0,
    val ratingState: RatingState? = null,
) {
    init {
        require(shots >= 0 && halfBallOrThinnerShots in 0..shots) { "$halfBallOrThinnerShots of $shots shots" }
    }

    /** True once [UNLOCK_SHOTS] shots are recorded: the player's own series, and the rating, are on. */
    val unlocked: Boolean
        get() = shots >= UNLOCK_SHOTS

    /** Shots still to record, 0 once unlocked. */
    val remaining: Int
        get() = (UNLOCK_SHOTS - shots).coerceAtLeast(0)

    /** The progress read-out, capped at the goal: "12 of 20 shots". */
    val progressText: String
        get() = "${shots.coerceAtMost(UNLOCK_SHOTS)} of $UNLOCK_SHOTS shots"

    /** How settled the figures are, or `null` while the stats are locked. */
    val settled: StatsSettled?
        get() = when {
            !unlocked -> null
            ratingState != null -> when (ratingState) {
                RatingState.LOCKED -> null
                RatingState.EARLY -> StatsSettled.EARLY
                RatingState.PROVISIONAL -> StatsSettled.PROVISIONAL
                RatingState.SETTLED -> StatsSettled.SETTLED
            }
            shots >= SETTLED_SHOTS && halfBallOrThinnerShots >= SETTLED_CUTS -> StatsSettled.SETTLED
            shots >= PROVISIONAL_SHOTS && halfBallOrThinnerShots >= PROVISIONAL_CUTS -> StatsSettled.PROVISIONAL
            else -> StatsSettled.EARLY
        }

    companion object {
        /** Recorded shots that unlock the player's own figures. */
        const val UNLOCK_SHOTS: Int = RunoutRating.UNLOCK_SHOTS
        const val PROVISIONAL_SHOTS: Int = RunoutRating.PROVISIONAL_SHOTS
        const val PROVISIONAL_CUTS: Int = RunoutRating.PROVISIONAL_CUTS
        const val SETTLED_SHOTS: Int = RunoutRating.SETTLED_SHOTS
        const val SETTLED_CUTS: Int = RunoutRating.SETTLED_CUTS

        val Locked: StatsUnlock = StatsUnlock(0)

        /** The unlock state of [usable], the records the aim fit uses (see [AimErrorEstimator.usableRecords]). */
        fun of(usable: List<ShotAttemptRecord>): StatsUnlock = StatsUnlock(
            shots = usable.size,
            halfBallOrThinnerShots = usable.count { isHalfBallOrThinner(it) },
        )

        /**
         * The unlock state of [rating]: the shots its fit used, the cuts of half-ball or thinner among them and its state.
         * The same figures the rating page shows.
         */
        fun of(rating: RatingResult): StatsUnlock = StatsUnlock(rating.shotsUsed, rating.cutsUsed, rating.state)

        /** True when the planned cut of [record] is half-ball or thinner. */
        fun isHalfBallOrThinner(record: ShotAttemptRecord): Boolean =
            ShotClassifier.cutBand(record.planned.cutAngleRad).ordinal >= CutBand.HALF.ordinal
    }
}
