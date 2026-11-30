package com.runout.app.profile

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import com.runout.engine.model.PlayerProfile
import com.runout.engine.profile.AimErrorFit
import com.runout.engine.profile.SpeedEstimate
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * The profile the planner plays with: the one made from the setup questions, or, when the player has chosen to use their
 * own stats and a fit of their recorded shots exists, that profile with the fitted aim error and speed-accuracy slope.
 *
 * Only those two numbers change. The speed scale is the same for everyone and the controlled-speed ceiling stays what the
 * questions set, so the stats can make the plan more or less cautious about a hard stroke but never move a speed unit.
 *
 * The result is a value: the same inputs give an equal profile, so an unchanged profile does not plan again.
 *
 * @param questionnaire The profile made from the setup questions.
 * @param useMyStats The "Use my stats in plans" setting.
 * @param fit The fit over all the player's recorded shots, `null` when there are too few.
 */
internal fun effectivePlayerProfile(
    questionnaire: PlayerProfile,
    useMyStats: Boolean,
    fit: AimErrorFit?,
): PlayerProfile {
    if (!useMyStats || fit == null) return questionnaire
    return questionnaire.copy(
        aimErrorStdRad = fit.aimErrorStdRad,
        speedAccuracySlope = fit.speedAccuracySlope,
    )
}

/**
 * [effectivePlayerProfile], kept while its inputs are the same. Anything keyed on the result (the plan that starts again
 * when the profile changes) therefore starts again once per real change of the aim error or the setting, never on a
 * recomposition and never for a new fit that has the same numbers.
 */
@Composable
internal fun rememberPlanProfile(
    questionnaire: PlayerProfile,
    useMyStats: Boolean,
    fit: AimErrorFit?,
): PlayerProfile = remember(questionnaire, useMyStats, fit) {
    effectivePlayerProfile(questionnaire, useMyStats, fit)
}

/**
 * The speed tendency of the table the player is on, ready to word as a line on the shot card.
 *
 * [ratio] is the median factor on the planned speed at which the player's strokes reproduce where the cue ball stopped
 * (above 1: the cue ball runs further than planned) and [shots] the shots it is taken over. The planner's stroke is not
 * touched; the advised speed is the plan's speed divided by [ratio], on the quarter-unit speed scale.
 */
data class SpeedAdvice(val ratio: Double, val shots: Int) {

    /**
     * The speed unit to play to match the plan on this table, or `null` when it rounds to the plan's own unit (nothing to
     * say). [planUnits] is the unit the plan recommends.
     */
    fun advisedUnits(planUnits: Double): Double? {
        val planned = PlayerProfile.snapSpeedUnits(planUnits)
        val advised = PlayerProfile.unitsForSpeed(PlayerProfile.speedForUnits(planned) / ratio)
        return advised.takeIf { abs(it - planned) > 1e-9 }
    }

    /** The one line of the Simple card, or `null` when there is nothing to advise. */
    fun simpleLine(planUnits: Double): String? {
        val advised = advisedUnits(planUnits) ?: return null
        val softer = ratio > 1.0
        return "Play this a touch ${if (softer) "softer" else "harder"}: about speed " +
            "${PlayerProfile.formatSpeedUnits(advised)} (your shots run ${if (softer) "long" else "short"} on this table)"
    }

    /** The one line of the Pro card, or `null` when there is nothing to advise. */
    fun proLine(planUnits: Double): String? {
        val advised = advisedUnits(planUnits) ?: return null
        val percent = ((ratio - 1.0) * 100.0).roundToInt()
        val signed = if (percent >= 0) "+$percent" else "$percent"
        return "Play speed ${PlayerProfile.formatSpeedUnits(advised)} " +
            "(plan ${PlayerProfile.formatSpeedUnits(planUnits)} · your strokes run $signed % here, $shots shots)"
    }

    companion object {
        /**
         * The advice for the table the player is on, or `null`. It needs the setting on, a saved table that is the active
         * one ([activeTableId]; `null` for a table that was never saved) and a tendency on that table that is worth
         * advice (at least 8 shots, at least 8 % away from the plan). Another table's tendency never applies.
         */
        fun forActiveTable(
            enabled: Boolean,
            activeTableId: String?,
            speedByTable: Map<String, SpeedEstimate>,
        ): SpeedAdvice? {
            if (!enabled || activeTableId == null) return null
            val estimate = speedByTable[activeTableId]?.takeIf { it.isNotable } ?: return null
            return SpeedAdvice(ratio = estimate.medianRatio, shots = estimate.count)
        }
    }
}
