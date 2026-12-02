package com.runout.app.tools

import com.runout.engine.model.PlayerProfile
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/**
 * Tutorials and walkthroughs once named a speed on the earlier per-player linear scale (`0.6 m/s` at unit 1,
 * rising by `0.4 m/s` per unit for the default player). Each one now names a mark on the shared rolling-distance scale
 * that is within one quarter step of the mark closest to the same physical speed (the stored half marks are also
 * quarter marks, so they keep their values).
 */
class TutorialSpeedConversionTest {

    private fun legacyMps(oldUnit: Int): Double = 0.6 + (oldUnit - 1) * 0.4

    private val oldUnitByTutorialId = mapOf(
        "tutorial-aiming-ghost-ball" to 4,
        "tutorial-stance-stroke" to 5,
        "tutorial-speed-control" to 4,
        "tutorial-spin-physics" to 5,
        "tutorial-tangent-rules" to 6,
        "tutorial-pattern-heat-zones" to 4,
        "tutorial-safety-two-way" to 3,
        "tutorial-break-technique" to 9,
    )

    private val oldUnitByWalkthroughId = mapOf(
        "walkthrough-8ball-open-table-choice" to 4,
        "walkthrough-8ball-key-ball-planning" to 4,
        "walkthrough-8ball-cluster-breakout-insurance" to 6,
        "walkthrough-8ball-legal-safety-rail-rule" to 3,
        "walkthrough-8ball-ball-in-hand-placement" to 4,
        "walkthrough-8ball-final-eight-avoid-scratch" to 6,
    )

    private fun assertSameSpeed(id: String, oldUnit: Int, newUnits: Double) {
        val oldMps = legacyMps(oldUnit)
        val nearest = PlayerProfile.unitsForSpeed(oldMps)
        assertTrue(
            abs(nearest - newUnits) <= PlayerProfile.SPEED_UNIT_STEP + 1e-9,
            "$id: old unit $oldUnit ($oldMps m/s) maps to $nearest, within a quarter step of $newUnits",
        )
        assertEquals(newUnits, PlayerProfile.snapSpeedUnits(newUnits), "$id: must sit on a quarter-unit mark")
        // Rounding to a half unit moves the speed by at most about 7 %.
        val newMps = PlayerProfile.speedForUnits(newUnits)
        assertTrue(abs(newMps - oldMps) / oldMps < 0.10, "$id: $oldMps m/s became $newMps m/s")
    }

    @Test
    fun everyTutorialKeepsItsOldSpeedInMetresPerSecond() {
        val tutorials = TutorialsAndDrillsCatalog.allTutorials().associateBy { it.id }
        assertEquals(oldUnitByTutorialId.keys, tutorials.keys)
        for ((id, oldUnit) in oldUnitByTutorialId) {
            assertSameSpeed(id, oldUnit, assertNotNull(tutorials[id]).recommendedSpeedScale)
        }
    }

    @Test
    fun everyWalkthroughKeepsItsOldSpeedInMetresPerSecond() {
        val walkthroughs = TutorialsAndDrillsCatalog.eightBallWalkthroughs().associateBy { it.id }
        assertEquals(oldUnitByWalkthroughId.keys, walkthroughs.keys)
        for ((id, oldUnit) in oldUnitByWalkthroughId) {
            assertSameSpeed(id, oldUnit, assertNotNull(walkthroughs[id]).recommendedSpeedScale)
        }
    }

    @Test
    fun convertedUnitsMatchTheConversionTable() {
        // The nearest quarter marks; the tutorials keep the half marks they stored (6.0, 7.0, 7.5, 8.5, 9.5), each of
        // which is within one quarter step of these.
        val expected = mapOf(3 to 6.25, 4 to 7.0, 5 to 7.75, 6 to 8.25, 9 to 9.75)
        for ((oldUnit, newUnit) in expected) {
            assertEquals(newUnit, PlayerProfile.unitsForSpeed(legacyMps(oldUnit)), "old unit $oldUnit")
        }
    }

    @Test
    fun speedTextInTutorialStagesNamesTheConvertedUnit() {
        val tutorials = TutorialsAndDrillsCatalog.allTutorials().associateBy { it.id }
        val aiming = assertNotNull(tutorials["tutorial-aiming-ghost-ball"])
        assertTrue(aiming.visualStages.any { "7/10" in it.explanationText })
        assertTrue(aiming.visualStages.none { "(4/10)" in it.explanationText })
    }
}
