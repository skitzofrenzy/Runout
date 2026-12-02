package com.runout.app.storage

import com.runout.app.storage.db.dto.StoragePayloads
import com.runout.engine.calibration.CalibratedTableParams
import com.runout.engine.calibration.SavedTableProfile
import com.runout.engine.calibration.TableSlopeMap
import com.runout.engine.model.ClothParams
import com.runout.engine.model.TableSpec
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class HardShotLimitStorageTest {
    private fun profileOn(table: TableSpec) = SavedTableProfile(
        id = "club-table",
        profileName = "Club table",
        baseTableSpec = table,
        calibratedParams = CalibratedTableParams(ClothParams(), ballBallFrictionMuB = 0.05),
        slopeMap = TableSlopeMap(cells = emptyList()),
        calibratedDateIso = "2026-11-27",
    )

    @Test
    fun aStoredProfileWithoutAHardShotLimitStillDecodesAndHasNoLimit() {
        val profile = profileOn(TableSpec.nineFootPool())
        val current = StoragePayloads.encodeSavedTableProfile(profile)
        // A payload written before the limit existed has no such key at all.
        val old = current.replace(",\"hardShotLimitMps\":null", "")
        assertFalse(old.contains("hardShotLimitMps"), "The key is gone from the old payload: $old")
        val decoded = StoragePayloads.decodeSavedTableProfile(old)
        assertNull(decoded.baseTableSpec.hardShotLimitMps)
        assertEquals(profile, decoded)
    }

    @Test
    fun aHardShotLimitSurvivesStorage() {
        val profile = profileOn(TableSpec.nineFootPool().withHardShotLimit(2.4))
        val encoded = StoragePayloads.encodeSavedTableProfile(profile)
        assertTrue(encoded.contains("\"hardShotLimitMps\":2.4"), encoded)
        val decoded = StoragePayloads.decodeSavedTableProfile(encoded)
        assertEquals(2.4, decoded.baseTableSpec.hardShotLimitMps)
        assertEquals(profile, decoded)
    }
}
