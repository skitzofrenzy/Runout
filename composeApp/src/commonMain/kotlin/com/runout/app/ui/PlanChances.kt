package com.runout.app.ui

import com.runout.engine.planner.FallbackAdvice
import com.runout.engine.planner.FallbackKind
import com.runout.engine.planner.RunoutEstimate
import com.runout.engine.planner.SafetySuccess
import com.runout.engine.planner.SimulatedRunout
import kotlin.math.roundToInt

/** The tap-for-more text beside the Pro plan card's run-out figure (under 25 words). */
internal const val RUNOUT_CHANCE_INFO: String =
    "Chance to pot every ball in this plan, allowing for where the cue ball really stops. Assumes you play every ball."

/**
 * What the Plan screens say about the chances of the plan on screen, and whether they say it.
 *
 * @property runoutEstimate The position-aware run-out estimate of the plan on screen, or `null` while there is none.
 * @property showRunoutChance The "Show run-out chance" default.
 * @property showSafetyChance The "Show safety success" default.
 * @property displayMode Simple rounds every chance to 5 %; Pro shows whole percentages and the numbers behind them.
 */
data class PlanChances(
    val runoutEstimate: RunoutEstimate? = null,
    val showRunoutChance: Boolean = true,
    val showSafetyChance: Boolean = true,
    val displayMode: AppDisplayMode = AppDisplayMode.SIMPLE,
) {
    val isSimple: Boolean
        get() = displayMode == AppDisplayMode.SIMPLE

    /** The line under the step bar, or `null` when the switch is off or there is no estimate. */
    fun runoutLine(): String? = if (showRunoutChance) runoutEstimate?.let { runoutChanceText(it, isSimple) } else null
}

/** [probability] as a whole percentage, `0..100`. */
internal fun wholePercent(probability: Double): Int = (probability.coerceIn(0.0, 1.0) * 100.0).roundToInt()

/**
 * [probability] as a percentage rounded to the nearest 5 (`0..100`): a figure that does not claim more precision than
 * the model has. A chance too small to round to 5 is not shown as 0; see [roughChanceText].
 */
internal fun percentToNearestFive(probability: Double): Int =
    ((probability.coerceIn(0.0, 1.0) * 100.0 / 5.0).roundToInt() * 5).coerceIn(0, 100)

/** "about 40 %" for Simple mode; "under 5 %" for a chance above 0 that would round to 0. */
internal fun roughChanceText(probability: Double): String {
    val clamped = probability.coerceIn(0.0, 1.0)
    val rounded = percentToNearestFive(clamped)
    return if (rounded == 0 && clamped > 0.0) "under 5 %" else "about $rounded %"
}

private fun chanceFigure(probability: Double, simple: Boolean): String =
    if (simple) roughChanceText(probability) else "${wholePercent(probability)} %"

/**
 * The step bar's run-out line. A window that reaches the end of the rack reads "Run-out chance 42 %" (Simple:
 * "Run-out chance: about 40 %"); a shorter one reads "Next 5 shots: 61 %" (a single shot: "This shot: 61 %").
 */
internal fun runoutChanceText(estimate: RunoutEstimate, simple: Boolean): String {
    val figure = chanceFigure(estimate.positionAware, simple)
    return when {
        estimate.coversWholeRack -> if (simple) "Run-out chance: $figure" else "Run-out chance $figure"
        estimate.shotsCovered <= 1 -> "This shot: $figure"
        else -> "Next ${estimate.shotsCovered} shots: $figure"
    }
}

/**
 * "Safety works 41 %" (Simple: "Safety works about 40 %"); Pro adds " · legal hit 78 %".
 */
internal fun safetyWorksText(success: SafetySuccess, simple: Boolean): String {
    val works = if (simple) "Safety works ${roughChanceText(success.successRate)}" else "Safety works ${wholePercent(success.successRate)} %"
    return if (simple) works else "$works · legal hit ${wholePercent(success.legalRate)} %"
}

/**
 * The chance figure of a fallback card, or `null` to leave it out (a safety while "Show safety success" is off). A safety
 * with sampled results reads [safetyWorksText]; every other case is [legacy], the figure the card showed before.
 */
internal fun fallbackChanceLine(advice: FallbackAdvice, chances: PlanChances, legacy: String): String? = when {
    advice.kind != FallbackKind.SAFETY -> legacy
    !chances.showSafetyChance -> null
    else -> advice.safetySuccess?.takeIf { it.samplesRun > 0 }?.let { safetyWorksText(it, chances.isSimple) } ?: legacy
}

/** The standard error of [result]'s rate in whole percentage points, as shown after "±". */
internal fun standardErrorPoints(result: SimulatedRunout): Int = (result.standardError * 100.0).roundToInt()

/** The shot (1 is the first) where most simulated racks ended, or `null` when none of them failed. */
internal fun mostFailuresShot(result: SimulatedRunout): Int? {
    val most = result.failureShotHistogram.maxOrNull() ?: return null
    if (most <= 0) return null
    return result.failureShotHistogram.indexOfFirst { it == most } + 1
}

/** "Simulated: 38 % ± 5 · most failures at shot 4". */
internal fun simulatedRunoutText(result: SimulatedRunout): String {
    if (result.trialsRun == 0) return "Simulated: no racks played"
    val base = "Simulated: ${wholePercent(result.rate)} % ± ${standardErrorPoints(result)}"
    val shot = mostFailuresShot(result) ?: return base
    return "$base · most failures at shot $shot"
}
