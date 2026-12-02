package com.runout.app.profile

import com.runout.app.storage.InMemoryShotHistoryRepository
import com.runout.app.storage.InMemoryTableFeedbackRepository
import com.runout.app.storage.db.dto.ShotAttemptPayloads
import com.runout.app.tools.TutorialsAndDrillsCatalog
import com.runout.engine.profile.AimErrorEstimator
import com.runout.engine.profile.ShotAttemptRecord
import com.runout.engine.profile.nominalTable
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest

/**
 * One counting rule: My Stats gates on the shots the aim fit used ([AimErrorEstimator.usableRecords]), as the plan card
 * and the unlock do, so no screen says "Needs 20 shots (you have 23)" about shots the fit cannot rebuild.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class PlayerStatsCountingRuleTest {
    private val drills = TutorialsAndDrillsCatalog.allDrills().map { it.toTrainingDrill() }

    /** A shot that has an outcome but whose planned pocket is no longer a pocket, so the fit cannot rebuild it. */
    private fun ShotAttemptRecord.thatNoLongerRebuilds(): ShotAttemptRecord = copy(planned = planned.copy(pocketIndex = 99))

    private fun shots(usable: Int, unusable: Int, tableId: (Int) -> String? = { null }): List<ShotAttemptRecord> =
        (0 until usable + unusable).map { i ->
            val shot = SyntheticShotRecords.record(index = i, made = i % 3 != 0, tableId = tableId(i))
            if (i >= usable) shot.thatNoLongerRebuilds() else shot
        }

    private fun TestScope.stateOver(records: List<ShotAttemptRecord>): PlayerStatsState = PlayerStatsState(
        history = InMemoryShotHistoryRepository(records.map(ShotAttemptPayloads::toStored)),
        feedback = InMemoryTableFeedbackRepository(),
        scope = backgroundScope,
        drills = drills,
        workDispatcher = StandardTestDispatcher(testScheduler),
    ).also { it.start() }

    private suspend fun PlayerStatsState.settled(
        condition: (PlayerStatsUiState) -> Boolean = { true },
    ): PlayerStatsUiState = state.first { it.loaded && !it.working && condition(it) }

    @Test
    fun twentyFiveShotsOfWhichNineteenRebuildAreNineteenForTheFitTheUnlockAndTheProgress() = runTest {
        val records = shots(usable = 19, unusable = 6)
        assertEquals(19, AimErrorEstimator.usableRecords(records, { it.nominalTable() }).size, "the fixture")
        val state = stateOver(records)
        state.requestAimFit()

        val ui = state.settled { it.aim is AimFitState.NeedsMore }

        assertEquals(25, ui.counted, "the numbers are still shares of every shot with an outcome")
        assertEquals(19, ui.unlock.shots)
        assertFalse(ui.unlock.unlocked)
        assertEquals(AimFitState.NeedsMore(19), ui.aim, "not \"you have 25\": the fit would use 19")
        assertFalse(ui.planFitPending, "no fit is on its way for 19 usable shots")
    }

    @Test
    fun twentyUsableShotsAmongOthersGiveAFitOfExactlyThoseTwenty() = runTest {
        val records = shots(usable = 20, unusable = 5)
        val state = stateOver(records)
        state.requestAimFit()

        val ui = state.settled { it.aim is AimFitState.Ready }

        assertEquals(20, ui.unlock.shots)
        assertTrue(ui.unlock.unlocked)
        assertEquals(20, (ui.aim as AimFitState.Ready).fit.recordCount)
        assertEquals(ui.unlock.shots, ui.planFit?.recordCount, "the progress figure and the fit agree")
    }

    @Test
    fun aSelectedTableIsGatedOnItsOwnUsableShots() = runTest {
        // 30 usable shots, 10 of them on table-a; table-b has 14 more that no longer rebuild.
        val records = shots(usable = 30, unusable = 14) { i -> if (i < 10) "table-a" else if (i < 30) "table-c" else "table-b" }
        val state = stateOver(records)
        state.requestAimFit()
        state.selectTable("table-b")

        val onTableB = state.settled { it.tableFilter == "table-b" && it.aim is AimFitState.NeedsMore }

        assertEquals(14, onTableB.counted)
        assertEquals(AimFitState.NeedsMore(0), onTableB.aim, "none of table-b's shots can be used")
        assertEquals(30, onTableB.unlock.shots, "the unlock stays over every table")

        state.selectTable("table-a")
        val onTableA = state.settled { it.tableFilter == "table-a" && it.aim is AimFitState.NeedsMore }
        assertEquals(AimFitState.NeedsMore(10), onTableA.aim)
    }

    @Test
    fun theFitThatPlansMayUseStaysOffWhileTheUsableShotsAreFewerThanTwenty() = runTest {
        val state = stateOver(shots(usable = 12, unusable = 12))
        state.requestAimFit()
        val ui = state.settled { it.aim is AimFitState.NeedsMore }
        assertEquals(24, ui.recordCount)
        assertEquals(null, ui.planFit)
        assertFalse(ui.planFitPending)
    }
}
