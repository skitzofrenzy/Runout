package com.runout.app.storage

import com.runout.app.calibration.SampleCalibrationSessions
import com.runout.app.planning.TableSession
import com.runout.app.ui.PlanningHorizonOption
import com.runout.app.ui.SampleLayouts
import com.runout.engine.math.Vec2
import com.runout.engine.model.Ball
import com.runout.engine.model.ClothParams
import com.runout.engine.model.EightBallGroup
import com.runout.engine.model.GameRulesState
import com.runout.engine.model.GameType
import com.runout.engine.model.PocketPreset
import com.runout.engine.model.TableLayout
import com.runout.engine.model.TableSpec
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class SavedWorkingTableTest {
    private val scenarios = SampleLayouts.all
    private val profile = SampleCalibrationSessions.defaultSavedProfiles().first()

    private fun eightBallTable(): SavedWorkingTable {
        val table = TableSpec.eightFootPool(
            cloth = ClothParams(rollingResistanceMuR = 0.0123, cushionRestitutionEc = 0.71),
            pocketPreset = PocketPreset.BAR_BOX,
        ).withHardShotLimit(3.4)
        val balls = listOf(
            Ball(0, Vec2(0.61, 0.52)),
            Ball(3, Vec2(1.52, 0.31)),
            Ball(8, Vec2(1.7, 0.56)),
            Ball(12, Vec2(1.44, 0.81)),
        )
        return SavedWorkingTable(
            layout = TableLayout(table, balls),
            rules = GameRulesState(GameType.EIGHT_BALL, EightBallGroup.STRIPES),
            activeProfileId = profile.id,
            planLength = PlanningHorizonOption.FIVE_BALL,
        )
    }

    @Test
    fun anEightBallTableWithAGroupAndASavedTableRoundTrips() {
        val saved = eightBallTable()

        val restored = assertNotNull(WorkingTablePayloads.decodeOrNull(WorkingTablePayloads.encode(saved)))

        assertEquals(saved, restored)
        assertEquals(EightBallGroup.STRIPES, restored.rules.eightBallGroup)
        assertEquals(profile.id, restored.activeProfileId)
        assertEquals(PlanningHorizonOption.FIVE_BALL, restored.planLength)
        assertEquals(PocketPreset.BAR_BOX, restored.layout.table.pocketPreset)
        assertEquals(3.4, restored.layout.table.hardShotLimitMps)
    }

    @Test
    fun aSnookerTableAndATableWithNoSavedTableOrPlanLengthRoundTrip() {
        val snooker = TableSpec.fullSizeSnooker()
        val saved = SavedWorkingTable(
            layout = TableLayout(snooker, listOf(Ball(0, snooker.headSpot(), snooker.ballRadiusMeters))),
            rules = GameRulesState(GameType.TEN_BALL),
        )

        val restored = assertNotNull(WorkingTablePayloads.decodeOrNull(WorkingTablePayloads.encode(saved)))

        assertEquals(saved, restored)
        assertNull(restored.activeProfileId)
        assertNull(restored.planLength)
    }

    @Test
    fun everySampleLayoutRoundTripsAsASession() {
        for ((index, scenario) in scenarios.withIndex()) {
            val session = TableSession.initial(index, scenario, scenario.rulesState, null)

            val saved = session.toSavedWorkingTable(PlanningHorizonOption.TWO_BALL)
            val restored = assertNotNull(WorkingTablePayloads.decodeOrNull(WorkingTablePayloads.encode(saved)), scenario.title)

            assertEquals(saved, restored, scenario.title)
            assertEquals(session.layout, TableSession.restore(restored).layout, scenario.title)
            assertEquals(session.rules, TableSession.restore(restored).rules, scenario.title)
        }
    }

    @Test
    fun aRestoredSessionKeepsTheProfileAndMarksTheBallsAsNotFromAPreset() {
        val session = TableSession.initial(0, scenarios[0], scenarios[0].rulesState, TableSpec.nineFootPool())
            .applyProfile(profile)

        val restored = TableSession.restore(session.toSavedWorkingTable())

        assertEquals(profile.id, restored.activeProfileId)
        assertEquals(session.table, restored.table)
        assertEquals(-1, restored.presetIndex)
    }

    @Test
    fun theStoredValueCarriesItsVersion() {
        val json = WorkingTablePayloads.encode(eightBallTable())

        assertTrue(json.contains("\"v\":1"), json)
    }

    @Test
    fun aValueThatIsNotJsonIsDropped() {
        assertNull(WorkingTablePayloads.decodeOrNull("this is not json"))
        assertNull(WorkingTablePayloads.decodeOrNull(""))
        assertNull(WorkingTablePayloads.decodeOrNull("{}"))
        assertNull(WorkingTablePayloads.decodeOrNull("""{"v":1,"table":"nope"}"""))
    }

    @Test
    fun aValueCutShortIsDropped() {
        val json = WorkingTablePayloads.encode(eightBallTable())

        assertNull(WorkingTablePayloads.decodeOrNull(json.substring(0, json.length / 2)))
    }

    @Test
    fun aValueOfAnotherVersionIsDropped() {
        val json = WorkingTablePayloads.encode(eightBallTable())

        assertNull(WorkingTablePayloads.decodeOrNull(json.replace("\"v\":1", "\"v\":2")))
    }

    @Test
    fun aValueNamingAnUnknownGroupGameOrPlanLengthIsDropped() {
        val json = WorkingTablePayloads.encode(eightBallTable())

        assertNull(WorkingTablePayloads.decodeOrNull(json.replace("\"STRIPES\"", "\"CHECKERS\"")))
        assertNull(WorkingTablePayloads.decodeOrNull(json.replace("\"EIGHT_BALL\"", "\"SIXTEEN_BALL\"")))
        assertNull(WorkingTablePayloads.decodeOrNull(json.replace("\"FIVE_BALL\"", "\"SEVEN_BALL\"")))
    }

    @Test
    fun aValueThatCannotDescribeATableIsDropped() {
        val saved = eightBallTable()
        val json = WorkingTablePayloads.encode(saved)

        // A ball number that does not exist, a repeated ball and a table with no size.
        assertNull(WorkingTablePayloads.decodeOrNull(json.replace("\"number\":12", "\"number\":99")))
        assertNull(WorkingTablePayloads.decodeOrNull(json.replace("\"number\":12", "\"number\":3")))
        assertNull(WorkingTablePayloads.decodeOrNull(json.replace("\"lengthMeters\":2.24", "\"lengthMeters\":0.0")))
        // A hard-shot limit that the table refuses.
        assertNull(WorkingTablePayloads.decodeOrNull(json.replace("\"hardShotLimitMps\":3.4", "\"hardShotLimitMps\":0.1")))
    }

    @Test
    fun anUnreadableStoredValueIsRemovedAndReadsAsNoTable() {
        val store = WorkingTableStore("{\"v\":1,")

        assertNull(store.loadWorkingTable())
        assertNull(store.json, "the unreadable value is not kept")
    }

    @Test
    fun aReadableStoredValueIsKept() {
        val saved = eightBallTable()
        val store = WorkingTableStore(null)

        store.saveWorkingTable(saved)

        assertEquals(saved, store.loadWorkingTable())
        assertNotNull(store.json)
    }

    @Test
    fun savingNoTableClearsTheStoredOne() {
        val store = WorkingTableStore(null)
        store.saveWorkingTable(eightBallTable())

        store.saveWorkingTable(null)

        assertNull(store.json)
        assertNull(store.loadWorkingTable())
    }

    @Test
    fun aTableThatCannotBeWrittenLeavesTheStoredOneAlone() {
        val saved = eightBallTable()
        val store = WorkingTableStore(null)
        store.saveWorkingTable(saved)
        val broken = saved.copy(layout = saved.layout.copy(balls = listOf(Ball(0, Vec2(Double.NaN, 0.5)))))

        store.saveWorkingTable(broken)

        assertEquals(saved, store.loadWorkingTable())
    }

    @Test
    fun savingTheSetupPreferencesLeavesTheWorkingTableAlone() {
        val key = WorkingTableKeys.KEY_WORKING_TABLE

        assertTrue(key !in SavedSetupPreferences.ALL_KEYS)
        assertTrue(key !in SavedSetupPreferences.LEGACY_KEYS)
        assertTrue(key !in SavedSetupPreferences().toKeyValueMap().keys)
    }
}

/** A store that keeps only the working table, as a string. */
private class WorkingTableStore(var json: String?) : SetupPreferencesStore {
    override fun load(): SavedSetupPreferences? = null

    override fun save(preferences: SavedSetupPreferences) = Unit

    override fun loadAcceptedTermsVersion(): String? = null

    override fun saveAcceptedTermsVersion(version: String) = Unit

    override fun loadWorkingTableJson(): String? = json

    override fun saveWorkingTableJson(json: String?) {
        this.json = json
    }
}
