package com.runout.app.storage

import com.runout.app.ui.PathChipPosition
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class PathChipPositionStoreTest {

    /** A store that keeps only the chip text, as a stand-in for the platform storage. */
    private class MemoryStore(var text: String? = null) : SetupPreferencesStore {
        override fun load(): SavedSetupPreferences? = null
        override fun save(preferences: SavedSetupPreferences) = Unit
        override fun loadAcceptedTermsVersion(): String? = null
        override fun saveAcceptedTermsVersion(version: String) = Unit
        override fun loadPathChipPositionText(): String? = text
        override fun savePathChipPositionText(text: String?) {
            this.text = text
        }
    }

    @Test
    fun aStoredPositionComesBackAsSaved() {
        val store = MemoryStore()
        val moved = PathChipPosition(0.8125f, 0.375f)

        store.savePathChipPosition(moved)

        assertEquals(moved, store.loadPathChipPosition())
        assertEquals(moved, decodePathChipPosition(moved.encode()))
    }

    @Test
    fun nothingStoredMeansTheDefaultAppliesAndNothingIsReturned() {
        assertNull(MemoryStore().loadPathChipPosition())
    }

    @Test
    fun aStoredPositionOutsideTheCanvasIsHeldInside() {
        assertEquals(PathChipPosition(1f, 0f), decodePathChipPosition("3.5,-2"))
    }

    @Test
    fun anUnreadableStoredValueIsDroppedAndNotTriedAgain() {
        for (raw in listOf("", "0.5", "a,b", "0.5,0.5,0.5", "NaN,0.2", "0.2,Infinity")) {
            val store = MemoryStore(raw)
            assertNull(store.loadPathChipPosition(), "raw value '$raw'")
            assertNull(store.text, "raw value '$raw' is removed")
        }
    }

    @Test
    fun theStorageKeyIsNotOneOfTheSetupKeysSoSavingSetupLeavesItAlone() {
        assertEquals("path_chip_position", PathChipKeys.KEY_PATH_CHIP_POSITION)
        assertEquals(false, PathChipKeys.KEY_PATH_CHIP_POSITION in SavedSetupPreferences.ALL_KEYS)
    }

    @Test
    fun clampingAndTheCornerToggle() {
        assertEquals(PathChipPosition(0f, 1f), PathChipPosition(-1f, 2f).clamped())
        assertEquals(PathChipPosition.Default, PathChipPosition(Float.NaN, Float.NaN).clamped())
        assertEquals(PathChipPosition.OtherCorner, PathChipPosition.Default.toggledCorner())
        assertEquals(PathChipPosition.Default, PathChipPosition.OtherCorner.toggledCorner())
        assertEquals(PathChipPosition.OtherCorner, PathChipPosition(0.3f, 0.7f).toggledCorner())
        assertEquals(PathChipPosition.Default, PathChipPosition(0.9f, 0.7f).toggledCorner())
    }
}
