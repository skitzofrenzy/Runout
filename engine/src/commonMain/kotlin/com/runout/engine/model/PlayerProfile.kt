package com.runout.engine.model

import com.runout.engine.physics.MotionPhysics
import kotlin.math.ln
import kotlin.math.pow
import kotlin.math.roundToInt

/**
 * Player skill tier used to initialize default aim-error and cue-control parameters.
 */
enum class ExperienceLevel {
    BEGINNER,
    INTERMEDIATE,
    ADVANCED,
}

/**
 * Cue shaft deflection class used to adjust baseline aim error.
 */
enum class ShaftType {
    STANDARD,
    LOW_DEFLECTION,
}

/**
 * Calibrated player stroke profile in SI units (metres/second, radians).
 *
 * The speed scale (`0..10` in quarter-unit steps) is shared by every player and defined geometrically by rolling
 * distance on the reference cloth (`mu_r = 0.010`):
 * - Unit `5` is lag speed: a rolling ball stops after two lengths of a 9 ft table (`5.08 m`), `v_5 ≈ 1.00 m/s`.
 * - Unit `10` is `4.20 m/s` (a firm break-range stroke).
 * - Each unit multiplies speed by `(4.20 / v_5)^(1/5) ≈ 1.333` and rolling distance by `≈ 1.777`.
 *
 * Skill level does not move the speed scale; it sets [aimErrorStdRad], [maxEffectiveDrawRatio] and
 * [maxSuggestedSpeedUnits], the highest speed unit the planners will suggest for this player.
 *
 * [aimErrorStdRad] is the standard deviation of the angle between the cue line the player means to play and the one he
 * plays. The defaults are not measured: they are anchored to drill percentages estimated for each level, on straight-in
 * pots into a tournament corner pocket on a 9 ft table played at pocket speed. With 1 m from cue ball to object ball
 * and 1 m from object ball to pocket a beginner makes about 1 in 3, an intermediate about 2 in 3 and an advanced
 * player about 9 in 10; on the long straight-in drill (1.2 m and 1.2 m) about 1 in 5, 1 in 2 and 7 in 10. The
 * player's own calibration replaces them.
 *
 * The aim error grows with the speed of the stroke. Schmidt et al. (1979) found that the spread of the end point of a
 * rapid aimed movement grows linearly with its speed, so the cue-line error at a stroke of `v` is
 * `aimErrorStdRad * ((1 - speedAccuracySlope) + speedAccuracySlope * v / REFERENCE_STROKE_SPEED_MPS)`
 * ([cueLineSpreadAt]): [aimErrorStdRad] is the spread at [REFERENCE_STROKE_SPEED_MPS], and [speedAccuracySlope] says how
 * much of it follows the speed (`0` makes the error speed independent). The default slope is an estimate, not a
 * measurement: no pool-specific value is known, and the player's own data replaces it.
 */
data class PlayerProfile(
    val name: String = "Default Player",
    val experienceLevel: ExperienceLevel = ExperienceLevel.INTERMEDIATE,
    val shaftType: ShaftType = ShaftType.STANDARD,
    val maxEffectiveDrawRatio: Double = 1.5,
    val aimErrorStdRad: Double = DEFAULT_AIM_ERROR_STD_RAD,
    val maxSuggestedSpeedUnits: Double = DEFAULT_MAX_SUGGESTED_SPEED_UNITS,
    val speedAccuracySlope: Double = DEFAULT_SPEED_ACCURACY_SLOPE,
) {
    init {
        require(maxEffectiveDrawRatio >= 0.0) { "maxEffectiveDrawRatio must be non-negative." }
        require(aimErrorStdRad >= 0.0) { "aimErrorStdRad must be non-negative." }
        require(maxSuggestedSpeedUnits.isFinite() && maxSuggestedSpeedUnits in MIN_SPEED_UNITS..MAX_SPEED_UNITS) {
            "maxSuggestedSpeedUnits ($maxSuggestedSpeedUnits) must be in $MIN_SPEED_UNITS..$MAX_SPEED_UNITS."
        }
        require(speedAccuracySlope.isFinite() && speedAccuracySlope in MIN_SPEED_ACCURACY_SLOPE..MAX_SPEED_ACCURACY_SLOPE) {
            "speedAccuracySlope ($speedAccuracySlope) must be in $MIN_SPEED_ACCURACY_SLOPE..$MAX_SPEED_ACCURACY_SLOPE."
        }
    }

    /** Lowest speed on the shared rolling-distance scale (unit `0`), in m/s. */
    val speedScaleMinMps: Double
        get() = Companion.speedForUnits(MIN_SPEED_UNITS)

    /** Highest speed on the shared rolling-distance scale (unit `10`), in m/s. */
    val speedScaleMaxMps: Double
        get() = TOP_SPEED_MPS

    /**
     * Maximum stroke speed the planners will suggest for this player, in m/s: the controlled-speed ceiling. A stroke the
     * player chooses himself may be harder; it is then evaluated, with its lower make probability, not clamped.
     */
    val maxControlledSpeedMps: Double
        get() = Companion.speedForUnits(maxSuggestedSpeedUnits)

    /**
     * The entries of [grid] (speed units) a planner may suggest: those whose speed is no higher than
     * [maxControlledSpeedMps]. When none is, the ceiling itself, so that a planner always has a stroke to try.
     */
    fun suggestedSpeedUnits(grid: List<Double>): List<Double> =
        grid.filter { it <= maxSuggestedSpeedUnits + SPEED_UNITS_EPSILON }.ifEmpty { listOf(maxSuggestedSpeedUnits) }

    /**
     * Standard deviation, in radians, of the angle between the cue line the player means and the one he plays, for a
     * stroke at [speedMps] (Schmidt et al. 1979): [aimErrorStdRad] at [REFERENCE_STROKE_SPEED_MPS], scaled by
     * `(1 - speedAccuracySlope) + speedAccuracySlope * speedMps / REFERENCE_STROKE_SPEED_MPS`. Never below
     * [MIN_CUE_LINE_SPREAD_RAD] and, for a non-negative slope, never falling as the stroke gets harder. This is the
     * spread before the allowance for side spin that the make probability adds.
     */
    fun cueLineSpreadAt(speedMps: Double): Double {
        val speedRatio = if (speedMps.isFinite()) speedMps.coerceAtLeast(0.0) / REFERENCE_STROKE_SPEED_MPS else 1.0
        val scale = (1.0 - speedAccuracySlope) + speedAccuracySlope * speedRatio
        return (aimErrorStdRad * scale).coerceAtLeast(MIN_CUE_LINE_SPREAD_RAD)
    }

    /**
     * Maps an integer speed mark (`0..10`) geometrically to SI speed in m/s on the shared scale.
     */
    fun speedForScale(scale: Int): Double = Companion.speedForScale(scale)

    /**
     * Maps a speed unit (`0.0..10.0`, including quarter-unit marks) geometrically to SI speed in m/s
     * on the shared rolling-distance scale.
     */
    fun speedForUnits(units: Double): Double = Companion.speedForUnits(units)

    /**
     * Maps an SI speed in m/s to the nearest integer speed mark (`0..10`) on the shared scale.
     */
    fun scaleForSpeed(speedMps: Double): Int = Companion.scaleForSpeed(speedMps)

    /**
     * Maps an SI speed in m/s to the nearest quarter-unit speed mark (`0.0..10.0` in `0.25` steps).
     */
    fun unitsForSpeed(speedMps: Double): Double = Companion.unitsForSpeed(speedMps)

    /**
     * Closed-form rolling stopping distance in metres for a ball already rolling at [units] on [cloth].
     */
    fun rollingDistanceMeters(units: Double, cloth: ClothParams = ClothParams()): Double =
        Companion.rollingDistanceMeters(units, cloth)

    companion object {
        /** Reference cloth rolling resistance defining the shared speed scale (`mu_r = 0.010`). */
        const val REFERENCE_CLOTH_MU_R: Double = 0.010

        /** Anchor unit of the scale: lag speed (unit `5`). */
        const val LAG_ANCHOR_UNITS: Double = 5.0

        /**
         * Exact rolling distance on the reference cloth at [LAG_ANCHOR_UNITS]:
         * two lengths of a 9 ft table (`2 * 2.54 m = 5.08 m`).
         */
        const val LAG_ANCHOR_DISTANCE_METERS: Double = 5.08

        const val MIN_SPEED_SCALE: Int = 0
        const val MAX_SPEED_SCALE: Int = 10
        const val MIN_SPEED_UNITS: Double = 0.0
        const val MAX_SPEED_UNITS: Double = 10.0

        /** Step of the speed scale: every speed is a multiple of a quarter unit. */
        const val SPEED_UNIT_STEP: Double = 0.25

        /** Number of [SPEED_UNIT_STEP] steps from [MIN_SPEED_UNITS] to [MAX_SPEED_UNITS]. */
        const val SPEED_UNIT_STEP_COUNT: Int = 40

        /** Step of the original half-unit grid, kept for the legacy list and the questionnaire's per-rating offset. */
        private const val HALF_UNIT_STEP: Double = 0.5

        /** Top of the shared speed scale at unit `10`, in m/s (firm break-range stroke). */
        const val TOP_SPEED_MPS: Double = 4.20

        /**
         * Exact speed at unit `5` (lag speed) in m/s: `sqrt(2 * mu_r * g * 5.08)`,
         * so a ball already rolling at unit `5` stops at [LAG_ANCHOR_DISTANCE_METERS] on reference cloth.
         */
        val LAG_ANCHOR_SPEED_MPS: Double = MotionPhysics.initialRollingSpeedForDistance(
            distanceMeters = LAG_ANCHOR_DISTANCE_METERS,
            muR = REFERENCE_CLOTH_MU_R,
        )

        /** Multiplicative speed ratio per unit: `(TOP_SPEED_MPS / LAG_ANCHOR_SPEED_MPS)^(1 / 5)`. */
        val SPEED_RATIO_PER_UNIT: Double = (TOP_SPEED_MPS / LAG_ANCHOR_SPEED_MPS).pow(
            1.0 / (MAX_SPEED_UNITS - LAG_ANCHOR_UNITS),
        )

        /** Default highest speed unit suggested by planners for an intermediate player (`9.5`, ~3.64 m/s). */
        const val DEFAULT_MAX_SUGGESTED_SPEED_UNITS: Double = 9.5

        const val DEFAULT_AIM_ERROR_STD_RAD: Double = 0.0021

        /**
         * The stroke speed at which [aimErrorStdRad] is the cue-line spread, in m/s: the cue speed the make-probability
         * tests play their reference pots at. Strokes slower than it are steadier, harder ones wilder.
         */
        const val REFERENCE_STROKE_SPEED_MPS: Double = 2.0

        /**
         * Default share of the aim error that follows the stroke speed (`0` none, `1` all of it). An estimate, not a
         * measurement: no pool-specific value is known.
         */
        const val DEFAULT_SPEED_ACCURACY_SLOPE: Double = 0.5
        const val MIN_SPEED_ACCURACY_SLOPE: Double = 0.0
        const val MAX_SPEED_ACCURACY_SLOPE: Double = 2.0

        /** Smallest cue-line spread [cueLineSpreadAt] returns, so that a perfectly steady stroke still gives finite numbers, rad. */
        const val MIN_CUE_LINE_SPREAD_RAD: Double = 1e-4

        private const val SPEED_UNITS_EPSILON: Double = 1e-9

        /** All 41 quarter-unit speed marks (`0.0, 0.25, 0.5, ..., 10.0`). */
        val SPEED_UNITS: List<Double> = (0..SPEED_UNIT_STEP_COUNT).map { it * SPEED_UNIT_STEP }

        /** Legacy 20-point half-unit list (`0.5, 1.0, ..., 10.0`) retained for compatibility; prefer [SPEED_UNITS]. */
        val TWENTY_POINT_SPEED_UNITS: List<Double> = (1..20).map { it * HALF_UNIT_STEP }

        /**
         * Maps a speed unit (`0.0..10.0`) geometrically to SI speed in m/s on the shared rolling-distance scale:
         * `v(u) = v_5 * (v_10 / v_5)^((u - 5) / 5)`.
         */
        fun speedForUnits(units: Double): Double {
            val clamped = if (units.isFinite()) units.coerceIn(MIN_SPEED_UNITS, MAX_SPEED_UNITS) else LAG_ANCHOR_UNITS
            return LAG_ANCHOR_SPEED_MPS * (TOP_SPEED_MPS / LAG_ANCHOR_SPEED_MPS).pow(
                (clamped - LAG_ANCHOR_UNITS) / (MAX_SPEED_UNITS - LAG_ANCHOR_UNITS),
            )
        }

        /**
         * Maps an integer speed mark (`0..10`) to SI speed in m/s; matches [speedForUnits] at integer marks.
         */
        fun speedForScale(scale: Int): Double =
            speedForUnits(scale.coerceIn(MIN_SPEED_SCALE, MAX_SPEED_SCALE).toDouble())

        /**
         * Continuous inverse of [speedForUnits]: `u(v) = 5 + 5 * ln(v / v_5) / ln(v_10 / v_5)`.
         */
        private fun rawUnitsForSpeed(speedMps: Double): Double {
            if (!speedMps.isFinite() || speedMps <= 0.0) return MIN_SPEED_UNITS
            val spanRatio = TOP_SPEED_MPS / LAG_ANCHOR_SPEED_MPS
            return LAG_ANCHOR_UNITS +
                (MAX_SPEED_UNITS - LAG_ANCHOR_UNITS) * ln(speedMps / LAG_ANCHOR_SPEED_MPS) / ln(spanRatio)
        }

        /**
         * Maps an SI speed in m/s to the nearest integer speed mark (`0..10`).
         */
        fun scaleForSpeed(speedMps: Double): Int =
            rawUnitsForSpeed(speedMps).roundToInt().coerceIn(MIN_SPEED_SCALE, MAX_SPEED_SCALE)

        /**
         * Maps an SI speed in m/s to the nearest quarter-unit speed mark (`0.0..10.0` in `0.25` steps).
         */
        fun unitsForSpeed(speedMps: Double): Double = snapSpeedUnits(rawUnitsForSpeed(speedMps))

        /**
         * Closed-form rolling stopping distance in metres for a ball already rolling at [units] on [cloth]:
         * `d = v(u)^2 / (2 * mu_r * g)`.
         */
        fun rollingDistanceMeters(units: Double, cloth: ClothParams = ClothParams()): Double =
            MotionPhysics.rollingStoppingDistanceMeters(speedForUnits(units), cloth.rollingResistanceMuR)

        /** Snaps [units] to the nearest `0.25` increment inside `0.0..10.0`. */
        fun snapSpeedUnits(units: Double): Double {
            if (!units.isFinite()) return LAG_ANCHOR_UNITS
            val quarterSteps = (units / SPEED_UNIT_STEP).roundToInt().coerceIn(0, SPEED_UNIT_STEP_COUNT)
            return quarterSteps * SPEED_UNIT_STEP
        }

        /**
         * The speed [steps] quarter steps above (positive) or below (negative) [units], snapped and kept on the scale:
         * what a picker's step buttons move to.
         */
        fun steppedSpeedUnits(units: Double, steps: Int): Double =
            snapSpeedUnits(snapSpeedUnits(units) + steps * SPEED_UNIT_STEP)

        /**
         * Formats speed units with up to two decimals and no trailing zeros (`7.25` -> `"7.25"`, `7.5` -> `"7.5"`,
         * `8.0` -> `"8"`).
         */
        fun formatSpeedUnits(units: Double): String {
            val snapped = snapSpeedUnits(units)
            val hundredths = (snapped * 100.0).roundToInt()
            val whole = hundredths / 100
            val fraction = hundredths % 100
            return when {
                fraction == 0 -> "$whole"
                fraction % 10 == 0 -> "$whole.${fraction / 10}"
                else -> "$whole.${fraction.toString().padStart(2, '0')}"
            }
        }

        /**
         * Derives calibrated stroke and execution-error parameters from the quick-start questionnaire.
         *
         * Skill level and speed-control rating set [aimErrorStdRad] and [maxSuggestedSpeedUnits]; the shared
         * rolling-distance speed scale itself is identical for every player. [speedAccuracySlope] stays at its default for
         * every level.
         */
        fun fromQuestionnaire(
            experience: ExperienceLevel,
            shaft: ShaftType,
            speedControlRating: Int,
            spinRating: Int,
        ): PlayerProfile {
            val clampedSpeed = speedControlRating.coerceIn(1, 5)
            val clampedSpin = spinRating.coerceIn(1, 5)

            val (maxUnitsBase, aimBase, drawOffset) = when (experience) {
                ExperienceLevel.BEGINNER -> Triple(8.0, 0.0050, -0.10)
                ExperienceLevel.INTERMEDIATE -> Triple(DEFAULT_MAX_SUGGESTED_SPEED_UNITS, DEFAULT_AIM_ERROR_STD_RAD, 0.0)
                ExperienceLevel.ADVANCED -> Triple(MAX_SPEED_UNITS, 0.00133, 0.15)
            }

            val maxSuggested = snapSpeedUnits(
                (maxUnitsBase + (clampedSpeed - 3) * HALF_UNIT_STEP).coerceIn(6.0, MAX_SPEED_UNITS),
            )

            val baseDrawByRating = when (clampedSpin) {
                1 -> 0.50
                2 -> 0.75
                3 -> 1.15
                4 -> 1.50
                else -> 1.80
            }
            val maxDrawRatio = (baseDrawByRating + drawOffset).coerceAtLeast(0.20)

            val shaftFactor = if (shaft == ShaftType.LOW_DEFLECTION) 0.88 else 1.0
            val aimError = aimBase * shaftFactor

            return PlayerProfile(
                experienceLevel = experience,
                shaftType = shaft,
                maxEffectiveDrawRatio = maxDrawRatio,
                aimErrorStdRad = aimError,
                maxSuggestedSpeedUnits = maxSuggested,
            )
        }
    }
}
