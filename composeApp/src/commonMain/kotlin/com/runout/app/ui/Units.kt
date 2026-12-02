package com.runout.app.ui

import androidx.compose.runtime.staticCompositionLocalOf
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * The measurement system the app shows lengths and speeds in. The engine works in SI throughout (metres, seconds,
 * kilograms); this is the one place a value turns into display text, so every screen, and every line a screen reader
 * speaks, agrees. Table sizes keep their names (`"9 ft Pool"`) in either system.
 *
 * Each function rounds for the quantity it shows, so the figure keeps its meaning in both systems:
 *
 * | Quantity | Function | Imperial | Metric |
 * |---|---|---|---|
 * | A point on the table | [coordinate], [position] | `1 ft 11 in` (nearest inch) | `0.58 m` |
 * | A distance, a travel | [distance] | `4.5 in`, `20 in`, `5 ft 3 in`, `61 ft` | `18 cm`, `1.2 m` |
 * | A long travel, a leg of a shot | [travel] | `9.4 ft`, `61 ft` | `2.86 m`, `18.5 m` |
 * | A tolerance | [tolerance] | `±2.8 in` | `±7 cm` |
 * | A speed | [speed] | `4.7 ft/s` | `1.43 m/s` |
 * | A break speed | [breakSpeed] | `23.4 mph` | `37.4 km/h` |
 * | A pocket opening | [pocketSize] | `4.5 in` | `114 mm` |
 * | A measured error | [fineLength] | `0.48 in` | `12.3 mm` |
 *
 * Pass `spoken = true` for text a screen reader reads: whole words, singular where it is one (`"1 foot 11 inches"`,
 * `"4.7 feet per second"`, `"58 centimetres"`).
 */
enum class UnitSystem(val storageKey: String, val label: String) {
    /** Feet and inches, ft/s, mph for a break. The default. */
    IMPERIAL("imperial", "Imperial"),

    /** Metres and centimetres, m/s, km/h for a break. */
    METRIC("metric", "Metric"),
    ;

    /** `"1 ft 11 in"` / `"0.58 m"`: where a ball or a spot lies along one axis of the table. */
    fun coordinate(meters: Double, spoken: Boolean = false): String = when (this) {
        IMPERIAL -> {
            val totalInches = (abs(meters) / METERS_PER_INCH).roundToInt()
            val feet = totalInches / INCHES_PER_FOOT
            val inches = totalInches % INCHES_PER_FOOT
            val sign = if (meters < 0.0 && totalInches != 0) "-" else ""
            sign + withUnit(feet.toString(), "ft", "foot", "feet", spoken) + " " +
                withUnit(inches.toString(), "in", "inch", "inches", spoken)
        }
        METRIC -> withUnit(fixed(meters, 2), "m", "metre", "metres", spoken)
    }

    /** `"(1 ft 11 in, 1 ft 7 in)"` / `"(0.58 m, 0.48 m)"`: a point on the table. */
    fun position(x: Double, y: Double, spoken: Boolean = false): String =
        if (spoken) {
            "x ${coordinate(x, spoken = true)}, y ${coordinate(y, spoken = true)}"
        } else {
            "(${coordinate(x)}, ${coordinate(y)})"
        }

    /**
     * How far apart two things are, or how far a ball travels.
     *
     * - Imperial: inches with one decimal under 10 in (`"4.5 in"`), whole inches up to 3 ft (`"20 in"`), feet and
     *   inches up to 10 ft (`"5 ft 3 in"`), whole feet beyond (`"61 ft"`).
     * - Metric: whole centimetres under a metre (`"18 cm"`), metres with one decimal from a metre up (`"1.2 m"`).
     *
     * A negative [meters] keeps its sign.
     */
    fun distance(meters: Double, spoken: Boolean = false): String {
        val text = magnitude(abs(meters), spoken)
        // A distance that rounds to nothing carries no sign.
        return if (meters < 0.0 && !text.startsWith("0 ")) "-$text" else text
    }

    /**
     * How far a ball rolls, or one leg of a shot, where the figure is a few feet or metres.
     *
     * - Imperial: feet with one decimal under 10 ft (`"9.4 ft"`), whole feet from there (`"61 ft"`).
     * - Metric: metres with two decimals under 10 m (`"2.86 m"`), one decimal from there (`"18.5 m"`).
     */
    fun travel(meters: Double, spoken: Boolean = false): String = when (this) {
        IMPERIAL -> {
            val feet = meters / METERS_PER_FOOT
            val text = if (abs(feet) < WHOLE_FEET_FROM_FEET) fixed(feet, 1) else feet.roundToInt().toString()
            withUnit(text, "ft", "foot", "feet", spoken)
        }
        METRIC -> withUnit(fixed(meters, if (abs(meters) < WHOLE_METRES_BELOW) 2 else 1), "m", "metre", "metres", spoken)
    }

    /** `"±2.8 in"` / `"±7 cm"`: a tolerance or a spread, whatever the sign of [meters]. */
    fun tolerance(meters: Double, spoken: Boolean = false): String =
        (if (spoken) "plus or minus " else "±") + magnitude(abs(meters), spoken)

    /** The smallest distance the Pro figures name, for a phrase such as `"under 1 cm"` / `"under 0.4 in"`. */
    fun underTinyDistance(spoken: Boolean = false): String = when (this) {
        IMPERIAL -> "under " + withUnit("0.4", "in", "inch", "inches", spoken)
        METRIC -> "under " + withUnit("1", "cm", "centimetre", "centimetres", spoken)
    }

    /** `"2.9 ft"` / `"0.88 m"`: one side of a table, shown with its size. */
    fun tableDimension(meters: Double, spoken: Boolean = false): String = when (this) {
        IMPERIAL -> withUnit(fixed(meters / METERS_PER_FOOT, 1), "ft", "foot", "feet", spoken)
        METRIC -> withUnit(fixed(meters, 2), "m", "metre", "metres", spoken)
    }

    /** `"4.5 in"` / `"114 mm"`: the mouth of a pocket. */
    fun pocketSize(meters: Double, spoken: Boolean = false): String = when (this) {
        IMPERIAL -> withUnit(fixed(meters / METERS_PER_INCH, 1), "in", "inch", "inches", spoken)
        METRIC -> withUnit(((meters * MM_PER_METER).roundToInt()).toString(), "mm", "millimetre", "millimetres", spoken)
    }

    /** `"0.48 in"` / `"12.3 mm"`: a small measured error, where a whole inch or centimetre would hide the figure. */
    fun fineLength(meters: Double, spoken: Boolean = false): String = when (this) {
        IMPERIAL -> withUnit(fixed(meters / METERS_PER_INCH, 2), "in", "inch", "inches", spoken)
        METRIC -> withUnit(fixed(meters * MM_PER_METER, 1), "mm", "millimetre", "millimetres", spoken)
    }

    /**
     * `"4.7 ft/s"` / `"1.43 m/s"`: a ball or cue speed. Metric shows [metricDecimals] decimals; Imperial
     * [imperialDecimals], one by default, which is a similar step (0.1 ft/s is 3 cm/s).
     */
    fun speed(
        metersPerSecond: Double,
        spoken: Boolean = false,
        metricDecimals: Int = 2,
        imperialDecimals: Int = 1,
    ): String = when (this) {
        IMPERIAL -> withUnit(
            fixed(metersPerSecond * FEET_PER_METER, imperialDecimals),
            "ft/s",
            "foot per second",
            "feet per second",
            spoken,
        )
        METRIC -> withUnit(fixed(metersPerSecond, metricDecimals), "m/s", "metre per second", "metres per second", spoken)
    }

    /** `"23.4 mph"` / `"37.4 km/h"`: how fast a break leaves the cue ball. */
    fun breakSpeed(metersPerSecond: Double, spoken: Boolean = false): String = when (this) {
        IMPERIAL -> withUnit(fixed(metersPerSecond * MPH_PER_MPS, 1), "mph", "mile per hour", "miles per hour", spoken)
        METRIC -> withUnit(fixed(metersPerSecond * KMH_PER_MPS, 1), "km/h", "kilometre per hour", "kilometres per hour", spoken)
    }

    /** The unit a plain speed is shown in: `"ft/s"` / `"m/s"`. */
    val speedLabel: String get() = if (this == IMPERIAL) "ft/s" else "m/s"

    private fun magnitude(meters: Double, spoken: Boolean): String = when (this) {
        IMPERIAL -> imperialMagnitude(meters, spoken)
        METRIC -> metricMagnitude(meters, spoken)
    }

    private fun metricMagnitude(meters: Double, spoken: Boolean): String {
        val centimetres = (meters * CM_PER_METER).roundToInt()
        if (centimetres >= CM_PER_METRE_WHOLE) {
            return withUnit(fixed(meters, 1), "m", "metre", "metres", spoken)
        }
        return withUnit(centimetres.toString(), "cm", "centimetre", "centimetres", spoken)
    }

    private fun imperialMagnitude(meters: Double, spoken: Boolean): String {
        val inches = meters / METERS_PER_INCH
        val tenths = (inches * 10.0).roundToInt()
        if (tenths == 0) return withUnit("0", "in", "inch", "inches", spoken)
        if (tenths < SHOW_TENTHS_BELOW_TENTHS) {
            return withUnit(fixed(inches, 1), "in", "inch", "inches", spoken)
        }
        val wholeInches = inches.roundToInt()
        if (wholeInches < FEET_AND_INCHES_FROM_INCHES) {
            return withUnit(wholeInches.toString(), "in", "inch", "inches", spoken)
        }
        if (wholeInches < WHOLE_FEET_FROM_INCHES) {
            return coordinate(meters, spoken)
        }
        return withUnit((meters / METERS_PER_FOOT).roundToInt().toString(), "ft", "foot", "feet", spoken)
    }

    companion object {
        /** The system a new install, and an install from before this setting, uses. */
        val DEFAULT: UnitSystem = IMPERIAL

        /** The system stored under [key], or [DEFAULT] when [key] is missing or unknown. */
        fun fromStorageKey(key: String?): UnitSystem = entries.firstOrNull { it.storageKey == key } ?: DEFAULT

        private const val METERS_PER_INCH: Double = 0.0254
        private const val METERS_PER_FOOT: Double = 0.3048
        private const val INCHES_PER_FOOT: Int = 12
        private const val FEET_PER_METER: Double = 1.0 / METERS_PER_FOOT
        private const val CM_PER_METER: Double = 100.0
        private const val CM_PER_METRE_WHOLE: Int = 100
        private const val MM_PER_METER: Double = 1000.0
        private const val KMH_PER_MPS: Double = 3.6
        private const val MPH_PER_MPS: Double = 2.2369362920544

        /** Below this many tenths of an inch (10 in) a distance keeps its decimal. */
        private const val SHOW_TENTHS_BELOW_TENTHS: Int = 100

        /** From 3 ft a distance is feet and inches rather than inches alone. */
        private const val FEET_AND_INCHES_FROM_INCHES: Int = 36

        /** From 10 ft a travel is whole feet. */
        private const val WHOLE_FEET_FROM_FEET: Double = 10.0

        /** From 10 m a travel is metres with one decimal. */
        private const val WHOLE_METRES_BELOW: Double = 10.0

        /** From 10 ft a distance is whole feet. */
        private const val WHOLE_FEET_FROM_INCHES: Int = 120
    }
}

/**
 * The system the screens below show lengths and speeds in. [App] provides the stored choice; a screen that is shown
 * without it (a preview, a test) reads the default, Imperial.
 */
internal val LocalUnitSystem = staticCompositionLocalOf { UnitSystem.DEFAULT }

/** [value] with [decimals] decimals and a minus sign only when the rounded figure is not zero. */
private fun fixed(value: Double, decimals: Int): String {
    var scale = 1
    repeat(decimals) { scale *= 10 }
    val scaled = (abs(value) * scale).roundToInt()
    val text = if (decimals == 0) {
        scaled.toString()
    } else {
        "${scaled / scale}.${(scaled % scale).toString().padStart(decimals, '0')}"
    }
    return if (value < 0.0 && scaled != 0) "-$text" else text
}

/** [number] and its unit: the short form (`"4 ft"`), or in words (`"4 feet"`, `"1 foot"`) when [spoken]. */
private fun withUnit(number: String, short: String, singular: String, plural: String, spoken: Boolean): String {
    if (!spoken) return "$number $short"
    return "$number ${if (number == "1") singular else plural}"
}
