package com.runout.app.ui

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class UnitsTest {
    private val imperial = UnitSystem.IMPERIAL
    private val metric = UnitSystem.METRIC

    // ---- The setting ------------------------------------------------------------------------------------------------

    @Test
    fun imperialIsTheDefaultAndAnUnknownOrMissingKeyReadsAsImperial() {
        assertEquals(UnitSystem.IMPERIAL, UnitSystem.DEFAULT)
        assertEquals(UnitSystem.IMPERIAL, UnitSystem.fromStorageKey(null))
        assertEquals(UnitSystem.IMPERIAL, UnitSystem.fromStorageKey(""))
        assertEquals(UnitSystem.IMPERIAL, UnitSystem.fromStorageKey("furlongs"))
    }

    @Test
    fun everySystemRoundTripsThroughItsStorageKey() {
        for (system in UnitSystem.entries) {
            assertEquals(system, UnitSystem.fromStorageKey(system.storageKey))
        }
        assertEquals(listOf("imperial", "metric"), UnitSystem.entries.map { it.storageKey })
    }

    // ---- Positions --------------------------------------------------------------------------------------------------

    @Test
    fun aPositionIsFeetAndInchesToTheNearestInchOrMetresToTheCentimetre() {
        assertEquals("(1 ft 11 in, 1 ft 7 in)", imperial.position(0.58, 0.48))
        assertEquals("(0.58 m, 0.48 m)", metric.position(0.58, 0.48))
    }

    @Test
    fun aCoordinateJustUnderAFootRoundsUpToTheNextFoot() {
        // 11.9 in is 0.30226 m.
        assertEquals("1 ft 0 in", imperial.coordinate(0.30226))
        assertEquals("0 ft 11 in", imperial.coordinate(0.29))
        assertEquals("0.30 m", metric.coordinate(0.30226))
    }

    @Test
    fun aCoordinateOfZeroOrNearlyZeroCarriesNoSign() {
        assertEquals("0 ft 0 in", imperial.coordinate(0.0))
        assertEquals("0 ft 0 in", imperial.coordinate(-0.001))
        assertEquals("0.00 m", metric.coordinate(0.0))
        assertEquals("0.00 m", metric.coordinate(-0.001))
    }

    @Test
    fun aNegativeCoordinateKeepsItsSign() {
        assertEquals("-1 ft 1 in", imperial.coordinate(-0.32))
        assertEquals("-0.32 m", metric.coordinate(-0.32))
    }

    @Test
    fun aPositionIsSpokenInWordsWithSingularsWhereItIsOne() {
        assertEquals("1 foot 1 inch", imperial.coordinate(0.33, spoken = true))
        assertEquals("x 1 foot 11 inches, y 1 foot 7 inches", imperial.position(0.58, 0.48, spoken = true))
        assertEquals("x 0.58 metres, y 0.48 metres", metric.position(0.58, 0.48, spoken = true))
    }

    // ---- Distances --------------------------------------------------------------------------------------------------

    @Test
    fun aMetricDistanceIsWholeCentimetresUnderAMetreAndMetresWithADecimalFromThere() {
        assertEquals("18 cm", metric.distance(0.18))
        assertEquals("0 cm", metric.distance(0.004))
        assertEquals("99 cm", metric.distance(0.99))
        assertEquals("1.0 m", metric.distance(0.996))
        assertEquals("1.2 m", metric.distance(1.2))
        assertEquals("1.0 m", metric.distance(1.0))
    }

    @Test
    fun anImperialDistanceKeepsItsDecimalUnderTenInchesThenWholeInchesThenFeetAndInchesThenWholeFeet() {
        assertEquals("0 in", imperial.distance(0.0))
        assertEquals("0.2 in", imperial.distance(0.004))
        assertEquals("7.1 in", imperial.distance(0.18))
        assertEquals("9.8 in", imperial.distance(0.25))
        assertEquals("10 in", imperial.distance(0.2545))
        assertEquals("20 in", imperial.distance(0.5))
        assertEquals("35 in", imperial.distance(0.9))
        assertEquals("3 ft 0 in", imperial.distance(0.92))
        assertEquals("3 ft 11 in", imperial.distance(1.2))
        assertEquals("9 ft 10 in", imperial.distance(3.0))
        assertEquals("10 ft", imperial.distance(3.1))
        assertEquals("61 ft", imperial.distance(18.5))
    }

    @Test
    fun aNegativeDistanceKeepsItsSignUnlessItRoundsToNothing() {
        assertEquals("-18 cm", metric.distance(-0.18))
        assertEquals("-2.8 in", imperial.distance(-0.07))
        assertEquals("0 cm", metric.distance(-0.001))
        assertEquals("0 in", imperial.distance(-0.0001))
    }

    @Test
    fun aDistanceIsSpokenInWords() {
        assertEquals("4 centimetres", metric.distance(0.04, spoken = true))
        assertEquals("1 centimetre", metric.distance(0.01, spoken = true))
        assertEquals("1.2 metres", metric.distance(1.2, spoken = true))
        assertEquals("1.6 inches", imperial.distance(0.04, spoken = true))
        assertEquals("3 feet 11 inches", imperial.distance(1.2, spoken = true))
        assertEquals("61 feet", imperial.distance(18.5, spoken = true))
    }

    // ---- Travel -----------------------------------------------------------------------------------------------------

    @Test
    fun aTravelIsMetresWithTwoDecimalsUnderTenThenOneDecimalInMetricAndFeetInImperial() {
        assertEquals("2.86 m", metric.travel(2.86))
        assertEquals("18.5 m", metric.travel(18.5))
        assertEquals("9.4 ft", imperial.travel(2.86))
        assertEquals("9.8 ft", imperial.travel(3.0))
        assertEquals("10 ft", imperial.travel(3.05))
        assertEquals("61 ft", imperial.travel(18.5))
    }

    // ---- Tolerances -------------------------------------------------------------------------------------------------

    @Test
    fun aToleranceIsPlusOrMinusWhateverItsSign() {
        assertEquals("±7 cm", metric.tolerance(0.07))
        assertEquals("±7 cm", metric.tolerance(-0.07))
        assertEquals("±2.8 in", imperial.tolerance(0.07))
        assertEquals("±2.8 in", imperial.tolerance(-0.07))
        assertEquals("±0 cm", metric.tolerance(0.0))
        assertEquals("±0 in", imperial.tolerance(0.0))
    }

    @Test
    fun aToleranceIsSpokenAsPlusOrMinus() {
        assertEquals("plus or minus 7 centimetres", metric.tolerance(0.07, spoken = true))
        assertEquals("plus or minus 2.8 inches", imperial.tolerance(0.07, spoken = true))
    }

    @Test
    fun theSmallestNamedDistanceIsAboutOneCentimetre() {
        assertEquals("under 1 cm", metric.underTinyDistance())
        assertEquals("under 0.4 in", imperial.underTinyDistance())
        assertEquals("under 1 centimetre", metric.underTinyDistance(spoken = true))
        assertEquals("under 0.4 inches", imperial.underTinyDistance(spoken = true))
    }

    // ---- Speeds -----------------------------------------------------------------------------------------------------

    @Test
    fun aSpeedIsMetresPerSecondToTheCentimetreOrFeetPerSecondToATenth() {
        assertEquals("1.43 m/s", metric.speed(1.43))
        assertEquals("4.7 ft/s", imperial.speed(1.43))
        assertEquals("0.00 m/s", metric.speed(0.0))
        assertEquals("0.0 ft/s", imperial.speed(0.0))
    }

    @Test
    fun aSpeedTakesTheDecimalsTheCallerAsksFor() {
        assertEquals("1.4 m/s", metric.speed(1.43, metricDecimals = 1))
        assertEquals("0.123 m/s", metric.speed(0.1234, metricDecimals = 3))
        assertEquals("0.40 ft/s", imperial.speed(0.1234, imperialDecimals = 2))
    }

    @Test
    fun aSpeedIsSpokenInWords() {
        assertEquals("1.43 metres per second", metric.speed(1.43, spoken = true))
        assertEquals("4.7 feet per second", imperial.speed(1.43, spoken = true))
    }

    @Test
    fun aBreakSpeedIsMphOrKmhToATenth() {
        assertEquals("23.3 mph", imperial.breakSpeed(10.4))
        assertEquals("37.4 km/h", metric.breakSpeed(10.4))
        assertEquals("23.3 miles per hour", imperial.breakSpeed(10.4, spoken = true))
        assertEquals("37.4 kilometres per hour", metric.breakSpeed(10.4, spoken = true))
    }

    @Test
    fun theBreakMeterShowsOneCoherentPairOfSpeedsPerSystem() {
        val mps = 8.2
        assertEquals("18.3 mph", imperial.breakSpeed(mps))
        assertEquals("26.9 ft/s", imperial.speed(mps))
        assertEquals("29.5 km/h", metric.breakSpeed(mps))
        assertEquals("8.20 m/s", metric.speed(mps))
    }

    // ---- Small lengths ----------------------------------------------------------------------------------------------

    @Test
    fun aPocketOpeningIsWholeMillimetresOrInchesToATenth() {
        assertEquals("114 mm", metric.pocketSize(0.114))
        assertEquals("4.5 in", imperial.pocketSize(0.114))
        assertEquals("4.5 inches", imperial.pocketSize(0.114, spoken = true))
    }

    @Test
    fun aMeasuredErrorKeepsOneDecimalOfAMillimetreOrTwoOfAnInch() {
        assertEquals("12.3 mm", metric.fineLength(0.0123))
        assertEquals("0.48 in", imperial.fineLength(0.0123))
        assertEquals("57.2 mm", metric.fineLength(0.0572))
        assertEquals("2.25 in", imperial.fineLength(0.0572))
        assertEquals("0.0 mm", metric.fineLength(0.0))
        assertEquals("0.00 in", imperial.fineLength(0.0))
    }

    @Test
    fun aTableSideIsFeetToATenthOrMetresToTheCentimetre() {
        assertEquals("8.3 ft", imperial.tableDimension(2.54))
        assertEquals("4.2 ft", imperial.tableDimension(1.27))
        assertEquals("2.54 m", metric.tableDimension(2.54))
    }

    // ---- Nothing of the other system leaks through ------------------------------------------------------------------

    @Test
    fun noImperialFigureNamesAMetricUnitAndNoMetricFigureNamesAnImperialOne() {
        val metricUnit = Regex("""(\bm/s\b|\bkm/h\b|\bcm\b|\bmm\b|\d m\b)""")
        val imperialUnit = Regex("""(\bft\b|\bin\b|\bmph\b)""")
        val samples = listOf(0.0, 0.004, 0.07, 0.18, 0.58, 0.9, 1.2, 3.1, 18.5)
        for (meters in samples) {
            val imperialTexts = listOf(
                imperial.coordinate(meters), imperial.distance(meters), imperial.travel(meters),
                imperial.tolerance(meters), imperial.speed(meters), imperial.breakSpeed(meters),
                imperial.pocketSize(meters), imperial.fineLength(meters), imperial.tableDimension(meters),
                imperial.position(meters, meters), imperial.underTinyDistance(),
            )
            for (text in imperialTexts) assertFalse(metricUnit.containsMatchIn(text), text)
            val metricTexts = listOf(
                metric.coordinate(meters), metric.distance(meters), metric.travel(meters),
                metric.tolerance(meters), metric.speed(meters), metric.breakSpeed(meters),
                metric.pocketSize(meters), metric.fineLength(meters), metric.tableDimension(meters),
                metric.position(meters, meters), metric.underTinyDistance(),
            )
            for (text in metricTexts) assertFalse(imperialUnit.containsMatchIn(text), text)
        }
        assertTrue(metricUnit.containsMatchIn(metric.distance(0.18)))
    }
}
