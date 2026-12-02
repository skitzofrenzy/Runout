package com.runout.app.ui

import com.runout.app.planning.TableFeedbackChoice
import com.runout.app.storage.HardShotFeel
import com.runout.engine.model.PocketPreset
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse

/** The Pro lines of the table feel sheet in both unit systems. */
class TableFeedbackWordingTest {
    @Test
    fun pocketSizesAreMillimetresInMetricAndInchesInImperial() {
        assertEquals(
            "Tournament pockets, corner mouth 114 mm, throat 94 mm",
            pocketDetail(PocketPreset.TOURNAMENT, UnitSystem.METRIC),
        )
        assertEquals(
            "Tournament pockets, corner mouth 4.5 in, throat 3.7 in",
            pocketDetail(PocketPreset.TOURNAMENT, UnitSystem.IMPERIAL),
        )
        assertEquals("Custom pockets", pocketDetail(null, UnitSystem.IMPERIAL))
    }

    @Test
    fun theJumpLimitIsInMetresPerSecondOrFeetPerSecond() {
        val jump = TableFeedbackChoice(hardShots = HardShotFeel.SOMETIMES_JUMP, hardShotUnits = 8.0)
        assertEquals("Jump limit speed 8 (2.5 m/s)", hardShotDetail(jump, 2.5, UnitSystem.METRIC))
        assertEquals("Jump limit speed 8 (8.2 ft/s)", hardShotDetail(jump, 2.5, UnitSystem.IMPERIAL))
        assertEquals("Jump limit unchanged (2.5 m/s)", hardShotDetail(TableFeedbackChoice(), 2.5, UnitSystem.METRIC))
        assertEquals("Jump limit unchanged (8.2 ft/s)", hardShotDetail(TableFeedbackChoice(), 2.5, UnitSystem.IMPERIAL))
        assertFalse("m/s" in hardShotDetail(jump, 2.5, UnitSystem.IMPERIAL))
    }
}
