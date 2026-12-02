package com.runout.app.ui

import com.runout.engine.model.PlayerProfile
import com.runout.engine.model.TableSpec
import com.runout.engine.profile.ShotClassifier
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class SpeedReadoutTest {

    private val nineFoot = TableSpec.nineFootPool()

    @Test
    fun simpleReadoutUsesWordsAndTableLengthsOnly() {
        assertEquals(
            "Speed 5 · Medium · about 2 table lengths",
            formatSpeedReadout(5.0, nineFoot, AppDisplayMode.SIMPLE, unitSystem = UnitSystem.METRIC),
        )
        assertEquals(
            "Speed 4 · Soft · about one table length",
            formatSpeedReadout(4.0, nineFoot, AppDisplayMode.SIMPLE, unitSystem = UnitSystem.METRIC),
        )
        for (units in PlayerProfile.SPEED_UNITS) {
            val text = formatSpeedReadout(units, nineFoot, AppDisplayMode.SIMPLE, unitSystem = UnitSystem.METRIC)
            assertFalse(text.contains("m/s"), "Simple readout must not show m/s: $text")
            assertFalse(text.contains(" m "), "Simple readout must not show metres: $text")
            assertFalse(text.contains("/10"), "Simple readout must not show a /10 fraction: $text")
        }
    }

    @Test
    fun proReadoutShowsUnitRollingMetresAndSpeed() {
        assertEquals(
            "Speed 5/10 · 5.08 m roll · 1.00 m/s",
            formatSpeedReadout(5.0, nineFoot, AppDisplayMode.PRO, unitSystem = UnitSystem.METRIC),
        )
        assertEquals(
            "Speed 10/10 · 89.9 m roll · 4.20 m/s",
            formatSpeedReadout(10.0, nineFoot, AppDisplayMode.PRO, unitSystem = UnitSystem.METRIC),
        )
    }

    @Test
    fun readoutSnapsToQuarterUnitsAndClampsToTheScale() {
        assertEquals(
            formatSpeedReadout(7.5, nineFoot, AppDisplayMode.PRO, unitSystem = UnitSystem.METRIC),
            formatSpeedReadout(7.4, nineFoot, AppDisplayMode.PRO, unitSystem = UnitSystem.METRIC),
        )
        assertEquals(
            formatSpeedReadout(7.25, nineFoot, AppDisplayMode.PRO, unitSystem = UnitSystem.METRIC),
            formatSpeedReadout(7.3, nineFoot, AppDisplayMode.PRO, unitSystem = UnitSystem.METRIC),
        )
        assertEquals(
            formatSpeedReadout(10.0, nineFoot, AppDisplayMode.PRO, unitSystem = UnitSystem.METRIC),
            formatSpeedReadout(14.0, nineFoot, AppDisplayMode.PRO, unitSystem = UnitSystem.METRIC),
        )
        assertEquals(
            formatSpeedReadout(0.0, nineFoot, AppDisplayMode.PRO, unitSystem = UnitSystem.METRIC),
            formatSpeedReadout(-3.0, nineFoot, AppDisplayMode.PRO, unitSystem = UnitSystem.METRIC),
        )
    }

    @Test
    fun speedsReadWithUpToTwoDecimalsAndNoTrailingZero() {
        assertTrue(formatSpeedReadout(7.25, nineFoot, AppDisplayMode.SIMPLE, unitSystem = UnitSystem.METRIC).startsWith("Speed 7.25 · "))
        assertTrue(formatSpeedReadout(7.5, nineFoot, AppDisplayMode.SIMPLE, unitSystem = UnitSystem.METRIC).startsWith("Speed 7.5 · "))
        assertTrue(formatSpeedReadout(8.0, nineFoot, AppDisplayMode.SIMPLE, unitSystem = UnitSystem.METRIC).startsWith("Speed 8 · "))
        assertTrue(formatSpeedReadout(7.25, nineFoot, AppDisplayMode.PRO, unitSystem = UnitSystem.METRIC).startsWith("Speed 7.25/10 · "))
        assertTrue(formatSpeedReadout(7.5, nineFoot, AppDisplayMode.PRO, unitSystem = UnitSystem.METRIC).startsWith("Speed 7.5/10 · "))
        assertTrue(formatSpeedReadout(8.0, nineFoot, AppDisplayMode.PRO, unitSystem = UnitSystem.METRIC).startsWith("Speed 8/10 · "))
        for (units in PlayerProfile.SPEED_UNITS) {
            val text = PlayerProfile.formatSpeedUnits(units)
            assertFalse(text.endsWith("0") && text.contains('.'), "No trailing zero after the point: $text")
            assertEquals(units, text.toDouble(), "The text reads back as the same speed: $text")
        }
    }

    @Test
    fun proRollSummaryMatchesTheEngineMappingForEveryUnit() {
        for (units in PlayerProfile.SPEED_UNITS) {
            val expectedMeters = PlayerProfile.rollingDistanceMeters(units, nineFoot.cloth)
            val expectedSpeed = PlayerProfile.speedForUnits(units)
            val pro = formatSpeedRollSummary(units, nineFoot, AppDisplayMode.PRO, unitSystem = UnitSystem.METRIC)
            val metres = pro.substringBefore(" m roll").toDouble()
            val tolerance = if (expectedMeters >= 10.0) 0.051 else 0.0051
            assertTrue(abs(metres - expectedMeters) <= tolerance, pro)
            val mps = pro.substringAfter("· ").substringBefore(" m/s").toDouble()
            assertTrue(abs(mps - expectedSpeed) <= 0.0051, pro)
        }
    }

    @Test
    fun simpleLengthsScaleWithTheTableInUse() {
        val sevenFoot = TableSpec.sevenFootPool()
        assertEquals("about 2 table lengths", formatSpeedRollSummary(5.0, nineFoot, AppDisplayMode.SIMPLE, unitSystem = UnitSystem.METRIC))
        assertTrue(
            formatSpeedRollSummary(5.0, sevenFoot, AppDisplayMode.SIMPLE, unitSystem = UnitSystem.METRIC) !=
                formatSpeedRollSummary(5.0, nineFoot, AppDisplayMode.SIMPLE, unitSystem = UnitSystem.METRIC),
        )
    }

    @Test
    fun tableLengthWordingBands() {
        val length = 2.54
        assertEquals("under a quarter table length", formatRollingDistanceTableLengths(0.2, length))
        assertEquals("about a quarter table length", formatRollingDistanceTableLengths(0.64, length))
        assertEquals("about half a table length", formatRollingDistanceTableLengths(1.27, length))
        assertEquals("about three-quarters of a table length", formatRollingDistanceTableLengths(1.9, length))
        assertEquals("about one table length", formatRollingDistanceTableLengths(2.54, length))
        assertEquals("about 1.5 table lengths", formatRollingDistanceTableLengths(3.8, length))
        assertEquals("about 2 table lengths", formatRollingDistanceTableLengths(5.08, length))
        assertEquals("about 7 table lengths", formatRollingDistanceTableLengths(17.98, length))
    }

    @Test
    fun effortWordsRiseWithTheUnit() {
        assertEquals("Touch", speedWordForUnits(0.0))
        assertEquals("Soft", speedWordForUnits(3.0))
        assertEquals("Soft", speedWordForUnits(4.25))
        assertEquals("Medium", speedWordForUnits(4.75))
        assertEquals("Medium", speedWordForUnits(5.0))
        assertEquals("Firm", speedWordForUnits(8.0))
        assertEquals("Power", speedWordForUnits(10.0))
    }

    @Test
    fun theWordsAndEdgesAreThoseOfTheStatsSpeedBands() {
        assertEquals(41, PlayerProfile.SPEED_UNITS.size)
        for (units in PlayerProfile.SPEED_UNITS) {
            assertEquals(ShotClassifier.speedBandOfUnits(units).word, speedWordForUnits(units), "speed $units")
        }
        // On an edge the mark keeps the lower word; the next mark takes the higher one.
        assertEquals("Touch", speedWordForUnits(2.0))
        assertEquals("Soft", speedWordForUnits(2.25))
        assertEquals("Soft", speedWordForUnits(4.5))
        assertEquals("Medium", speedWordForUnits(4.75))
        assertEquals("Medium", speedWordForUnits(7.0))
        assertEquals("Firm", speedWordForUnits(7.25))
        assertEquals("Firm", speedWordForUnits(8.5))
        assertEquals("Power", speedWordForUnits(8.75))
    }

    @Test
    fun proReadoutInImperialShowsFeetAndFeetPerSecond() {
        assertEquals(
            "Speed 5/10 · 17 ft roll · 3.3 ft/s",
            formatSpeedReadout(5.0, nineFoot, AppDisplayMode.PRO, unitSystem = UnitSystem.IMPERIAL),
        )
        assertEquals(
            "Speed 10/10 · 295 ft roll · 13.8 ft/s",
            formatSpeedReadout(10.0, nineFoot, AppDisplayMode.PRO, unitSystem = UnitSystem.IMPERIAL),
        )
    }

    @Test
    fun withImperialSetNoSpeedTextNamesAMetricUnit() {
        val metricUnit = Regex("""(\bm/s\b|\bkm/h\b|\d m\b|metre)""")
        for (units in PlayerProfile.SPEED_UNITS) {
            for (mode in AppDisplayMode.entries) {
                val texts = listOf(
                    formatSpeedReadout(units, nineFoot, mode, UnitSystem.IMPERIAL),
                    formatSpeedRollSummary(units, nineFoot, mode, UnitSystem.IMPERIAL),
                    formatSpeedBubble(units, mode, UnitSystem.IMPERIAL),
                    formatSpeedStateDescription(units, mode, UnitSystem.IMPERIAL),
                )
                for (text in texts) assertFalse(metricUnit.containsMatchIn(text), "$mode $units: $text")
            }
        }
        assertTrue(formatSpeedStateDescription(7.25, AppDisplayMode.PRO, UnitSystem.IMPERIAL).endsWith("feet per second"))
        assertTrue(formatSpeedBubble(7.25, AppDisplayMode.PRO, UnitSystem.IMPERIAL).endsWith(" ft/s"))
    }
}
