package com.runout.app.profile

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class StoredStageTest {
    @Test
    fun theStageRoundTripsAndBadTextReadsAsNone() {
        val stage = StoredStage(5, 1234L, sheetOpened = true)
        assertEquals(stage, StoredStage.decode(stage.encode()))
        assertEquals(StoredStage(2, null, false), StoredStage.decode(StoredStage(2, null, false).encode()))
        assertNull(StoredStage.decode(null))
        assertNull(StoredStage.decode("x;1;0"))
        assertNull(StoredStage.decode("0;-;0"))
        assertNull(StoredStage.decode("3;-"))
    }
}
