package com.runout.app.profile

import com.runout.app.navigation.DrillGuideAim
import com.runout.app.planning.TableFeedbackEffects
import com.runout.app.storage.InMemoryShotHistoryRepository
import com.runout.app.storage.InMemoryTableFeedbackRepository
import com.runout.app.storage.StoredShotAttempt
import com.runout.app.storage.db.dto.ShotAttemptPayloads
import com.runout.app.tools.TutorialsAndDrillsCatalog
import com.runout.engine.model.PocketId
import com.runout.engine.model.TableSpec
import com.runout.engine.profile.AimErrorEstimator
import com.runout.engine.profile.AimErrorFit
import com.runout.engine.profile.FoulKind
import com.runout.engine.profile.FoulSummary
import com.runout.engine.profile.PlayerStatsAggregator
import com.runout.engine.profile.RatingState
import com.runout.engine.profile.ShotAttemptRecord
import com.runout.engine.profile.SpeedEstimate
import com.runout.engine.profile.SpeedTendency
import com.runout.engine.profile.TrainingAdvisor
import com.runout.engine.profile.nominalTable
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest

@OptIn(ExperimentalCoroutinesApi::class)
class PlayerStatsStateTest {
    private val drills = TutorialsAndDrillsCatalog.allDrills().map { it.toTrainingDrill() }

    private fun record(
        index: Int,
        made: Boolean?,
        tableId: String?,
        cutAngleRad: Double = if (index % 2 == 0) 0.05 else 0.9,
        plannedMakeProbability: Double = 0.8,
    ): ShotAttemptRecord = SyntheticShotRecords.record(index, made, tableId, cutAngleRad, plannedMakeProbability)

    private fun thirtyRecords(): List<ShotAttemptRecord> = SyntheticShotRecords.thirty()

    private fun stored(records: List<ShotAttemptRecord>): List<StoredShotAttempt> = records.map(ShotAttemptPayloads::toStored)

    /** The state over [stored] records, reading them with the test's scheduler. */
    private fun TestScope.stateOver(
        stored: List<StoredShotAttempt>,
        history: InMemoryShotHistoryRepository = InMemoryShotHistoryRepository(stored),
    ): PlayerStatsState = PlayerStatsState(
        history = history,
        feedback = InMemoryTableFeedbackRepository(),
        scope = backgroundScope,
        drills = drills,
        workDispatcher = StandardTestDispatcher(testScheduler),
    ).also { it.start() }

    private suspend fun PlayerStatsState.settled(
        condition: (PlayerStatsUiState) -> Boolean = { true },
    ): PlayerStatsUiState = state.first { it.loaded && !it.working && condition(it) }

    @Test
    fun theNumbersAreTheOnesTheEngineAggregatorGivesForTheSameRecords() = runTest {
        val records = thirtyRecords()
        val ui = stateOver(stored(records)).settled()

        assertEquals(30, ui.recordCount)
        assertEquals(0, ui.unreadable)
        assertEquals(30, ui.counted)
        val expectedStats = PlayerStatsAggregator.aggregate(records)
        assertEquals(expectedStats, ui.stats)

        // The speed tendency, advice and last miss come from the same engine calls.
        val tendency = SpeedTendency.of(records, { it.nominalTable() })
        val lastMissed = records.filter { it.made == false }.maxByOrNull { it.recordedAtEpochMs }
        assertEquals("shot-27", lastMissed?.id)
        assertEquals(lastMissed, ui.lastMiss)
        assertEquals(tendency.overall, ui.speed)
        assertEquals(TrainingAdvisor.advise(expectedStats, tendency.overall, lastMissed, drills, onThisTable = false), ui.advice)
        assertEquals(ui.advice.items.map { it.drillId }, ui.plan.map { it.drillId })

        // 20 made out of 30.
        assertEquals(20, ui.stats?.overall?.made)
        assertEquals(30, ui.stats?.overall?.attempts)
    }

    @Test
    fun filteringByATableLimitsTheNumbersToThatTable() = runTest {
        val records = thirtyRecords()
        val state = stateOver(stored(records))
        state.settled()

        state.selectTable("table-a")
        val ui = state.settled { it.tableFilter == "table-a" }

        assertEquals(30, ui.recordCount, "the count of readable shots is over every table")
        assertEquals(12, ui.counted)
        assertEquals(PlayerStatsAggregator.aggregate(records, "table-a"), ui.stats)
        val lastMissOnA = records.filter { it.tableProfileId == "table-a" && it.made == false }.maxBy { it.recordedAtEpochMs }
        assertEquals(lastMissOnA, ui.lastMiss)
        assertNull(ui.homeTrainingPlan(), "the home card always reads every table")

        state.selectTable(null)
        val all = state.settled { it.tableFilter == null }
        assertEquals(30, all.counted)
        assertEquals(PlayerStatsAggregator.aggregate(records), all.stats)
    }

    @Test
    fun aPayloadThatCannotBeReadIsSkippedAndCounted() = runTest {
        val records = thirtyRecords()
        val broken = StoredShotAttempt(
            id = "broken-1",
            recordedAtEpochMs = 5L,
            tableProfileId = null,
            gameType = "NINE_BALL",
            made = true,
            source = "DRAG",
            payloadJson = "{ this is not a record",
        )
        val unknownGame = ShotAttemptPayloads.toStored(records.first()).let {
            it.copy(id = "broken-2", payloadJson = it.payloadJson.replace("\"NINE_BALL\"", "\"NO_SUCH_GAME\""))
        }
        val ui = stateOver(stored(records) + broken + unknownGame).settled()

        assertEquals(2, ui.unreadable)
        assertEquals(30, ui.recordCount)
        assertEquals(PlayerStatsAggregator.aggregate(records), ui.stats)
    }

    @Test
    fun withoutAnyRecordTheStateIsEmptyAndOffersNoPlan() = runTest {
        val ui = stateOver(emptyList()).settled()

        assertTrue(ui.isEmpty)
        assertNull(ui.stats)
        assertEquals(0, ui.recordCount)
        assertNull(ui.lastMiss)
        assertTrue(ui.plan.isEmpty())
        assertNull(ui.homeTrainingPlan())
    }

    @Test
    fun oneRecordIsEnoughToLeaveTheEmptyStateAndShowPartialNumbers() = runTest {
        val ui = stateOver(stored(listOf(record(0, made = false, tableId = null)))).settled()

        assertFalse(ui.isEmpty)
        assertEquals(1, ui.counted)
        assertEquals(0, ui.stats?.overall?.made)
        assertNotNull(ui.lastMiss)
        assertTrue(ui.plan.isEmpty(), "too few shots for a plan")
        assertEquals("Based on 1 shot", PlayerStatsText.basedOn(ui.counted))
    }

    @Test
    fun aRecordThatWasSkippedCountsForNothingAndTheStateStaysEmpty() = runTest {
        val ui = stateOver(stored(listOf(record(0, made = null, tableId = null)))).settled()

        assertTrue(ui.isEmpty)
        assertEquals(1, ui.recordCount)
        assertEquals(0, ui.counted)
    }

    private fun missedStraightPots(count: Int): List<ShotAttemptRecord> = SyntheticShotRecords.missedStraightPots(count)

    @Test
    fun theHomeTrainingPlanAppearsAtTwentyRecordsAndNotBefore() = runTest {
        val history = InMemoryShotHistoryRepository(stored(missedStraightPots(19)))
        val state = stateOver(emptyList(), history)

        val before = state.settled()
        assertEquals(19, before.recordCount)
        assertTrue(before.plan.isNotEmpty(), "the advice is there from 8 shots")
        assertNull(before.homeTrainingPlan(), "the home card waits for 20 records")

        history.add(ShotAttemptPayloads.toStored(missedStraightPots(20).last()))
        val after = state.settled { it.recordCount == 20 }
        val card = assertNotNull(after.homeTrainingPlan())
        assertEquals(after.plan.first().drillId, card.drillId)
        assertEquals(after.plan.first().reason, card.reason)
        assertTrue(card.drillTitle.isNotBlank())
    }

    @Test
    fun theNumbersFollowARecordThatIsAddedLater() = runTest {
        val history = InMemoryShotHistoryRepository(stored(thirtyRecords()))
        val state = stateOver(emptyList(), history)
        assertEquals(30, state.settled().counted)

        history.add(ShotAttemptPayloads.toStored(record(100, made = true, tableId = "table-a")))
        val ui = state.settled { it.counted == 31 }

        assertEquals(21, ui.stats?.overall?.made)
    }

    @Test
    fun theAimErrorIsOnlyWorkedOutWhenAskedForAndNeedsTwentyShots() = runTest {
        val few = stateOver(stored(thirtyRecords().take(10)))
        assertEquals(AimFitState.NeedsMore(10), few.settled().aim)

        val state = stateOver(stored(thirtyRecords()))
        assertEquals(AimFitState.NotRequested, state.settled().aim)

        state.requestAimFit()
        val ready = state.settled { it.aim is AimFitState.Ready || it.aim is AimFitState.NeedsMore }.aim
        val fit = (ready as? AimFitState.Ready)?.fit
        assertNotNull(fit, "30 shots are enough for a fit, got $ready")
        assertEquals(30, fit.recordCount)
        assertTrue(fit.aimErrorLowRad <= fit.aimErrorStdRad && fit.aimErrorStdRad <= fit.aimErrorHighRad)
    }

    @Test
    fun theFitForPlansIsOverAllTablesAndIsKeptWhileATableIsSelected() = runTest {
        val state = stateOver(stored(thirtyRecords()))
        assertNull(state.settled().planFit, "nothing is worked out until it is asked for")

        state.requestAimFit()
        val fit = assertNotNull(state.settled { it.planFit != null }.planFit)
        assertEquals(30, fit.recordCount)

        // A table with too few shots for a fit of its own leaves the fit for plans alone.
        state.selectTable("table-a")
        val onTable = state.settled { it.tableFilter == "table-a" }
        assertEquals(AimFitState.NeedsMore(12), onTable.aim)
        assertEquals(fit, onTable.planFit)

        state.selectTable(null)
        assertEquals(fit, state.settled { it.tableFilter == null && it.aim is AimFitState.Ready }.planFit)
    }

    @Test
    fun theFitForPlansIsPendingFromTheFirstNumbersUntilItLandsAndNeverWithTooFewShots() = runTest {
        val few = stateOver(stored(thirtyRecords().take(19)))
        few.requestAimFit()
        assertFalse(few.settled().planFitPending, "19 shots never give a fit, so nothing is on its way")

        val state = stateOver(stored(thirtyRecords().take(20)))
        assertTrue(state.settled().planFitPending, "enough shots, not asked for yet: the row waits")

        state.requestAimFit()
        val landed = state.settled { it.planFit != null }
        assertFalse(landed.planFitPending)
        assertEquals(20, landed.planFit?.recordCount)
    }

    @Test
    fun theFitForPlansGoesWhenTooFewShotsRemain() = runTest {
        val history = InMemoryShotHistoryRepository(stored(thirtyRecords()))
        val state = stateOver(emptyList(), history)
        state.requestAimFit()
        assertNotNull(state.settled { it.planFit != null }.planFit)

        history.deleteAll()
        assertNull(state.settled { it.counted == 0 }.planFit)
    }

    @Test
    fun aTableThatCarriesNoMeasurementKeepsItsClothFromBeforeTheFeedback() {
        val record = record(0, made = true, tableId = "table-a")
        val base = TableSpec.nineFootPool()
        val adjusted = base.cloth.withAdjustedRollAndRail(
            rollingResistanceMuR = base.cloth.rollingResistanceMuR * 0.8,
            cushionRestitutionEc = base.cloth.cushionRestitutionEc,
        )
        val saved = TableFeedbackEffects.profileFromTable("table-a", "Club table", base, "2026-11-01")
            .let { it.copy(calibratedParams = it.calibratedParams.copy(cloth = adjusted)) }

        assertEquals(base.cloth, tableForRecord(record, mapOf("table-a" to saved)).cloth)
        assertEquals(record.nominalTable(), tableForRecord(record, emptyMap()))
        assertEquals(record.nominalTable(), tableForRecord(record.copy(tableProfileId = null), mapOf("table-a" to saved)))
        assertNotEquals(base.cloth, adjusted)
    }

    @Test
    fun practisingAShotOpensTheTableAsItWasWithItsPlannedAim() {
        val record = record(3, made = false, tableId = "table-a")
        val source = practiseSourceFor(record)

        assertEquals(record.layoutBefore.toLayout(record.nominalTable()), source.layout)
        assertEquals(DrillGuideAim(targetBallNumber = 1, pocketId = PocketId.FOOT_RIGHT), source.aim)
        assertTrue(source.title.startsWith("Practise: "), source.title)
        assertTrue(source.title.contains("cut"), source.title)
    }

    @Test
    fun theSimpleWordsHaveNoGreekLettersRadiansOrMetresPerSecond() {
        val estimates = listOf(
            null,
            SpeedEstimate(1.0, 12, 0.95, 1.05, 1.6),
            SpeedEstimate(1.15, 12, 1.1, 1.2, 1.6),
            SpeedEstimate(0.85, 12, 0.8, 0.9, 1.6),
            SpeedEstimate(1.2, 3, 1.1, 1.3, 1.6),
        )
        for (estimate in estimates) for (onThisTable in listOf(true, false)) {
            val words = PlayerStatsText.speedWords(estimate, onThisTable)
            for (text in listOf(words.tile, words.sentence)) {
                assertFalse(text.contains('σ') || text.contains('μ'), text)
                assertFalse(Regex("\\brad\\b|m/s").containsMatchIn(text), text)
            }
        }
        val long = PlayerStatsText.speedWords(SpeedEstimate(1.15, 12, 1.1, 1.2, 1.6), onThisTable = true)
        assertEquals("15 % long", long.tile)
        assertEquals("Your shots run about 15 % long on this table.", long.sentence)
        val short = PlayerStatsText.speedWords(SpeedEstimate(0.85, 12, 0.8, 0.9, 1.6), onThisTable = false)
        assertEquals("Your shots run about 15 % short.", short.sentence)
        assertEquals("On plan", PlayerStatsText.speedWords(SpeedEstimate(1.03, 12, 1.0, 1.1, 1.6), true).tile)
        assertEquals("–", PlayerStatsText.speedWords(SpeedEstimate(1.3, 5, 1.2, 1.4, 1.6), true).tile)
    }

    @Test
    fun theFoulsLineCountsTheFoulsAndNamesTheMostCommonKind() {
        assertNull(PlayerStatsText.foulsLine(FoulSummary(count = 0, shots = 40)))
        assertEquals(
            "Fouls: 4 of 40 shots, most often no cushion",
            PlayerStatsText.foulsLine(FoulSummary(count = 4, shots = 40, mostCommon = FoulKind.NO_CUSHION)),
        )
        // With a tie no kind is named.
        assertEquals("Fouls: 4 of 40 shots", PlayerStatsText.foulsLine(FoulSummary(count = 4, shots = 40, mostCommon = null)))
        assertEquals("Fouls: 1 of 1 shot", PlayerStatsText.foulsLine(FoulSummary(count = 1, shots = 1)))
        val named = FoulKind.entries.associateWith { PlayerStatsText.foulsLine(FoulSummary(2, 10, it)) }
        assertEquals("Fouls: 2 of 10 shots, most often scratch", named[FoulKind.SCRATCH])
        assertEquals("Fouls: 2 of 10 shots, most often wrong ball first", named[FoulKind.WRONG_BALL_FIRST])
        assertEquals("Fouls: 2 of 10 shots, most often ball off the table", named[FoulKind.BALL_OFF_TABLE])
        assertEquals("Fouls: 2 of 10 shots, most often other fouls", named[FoulKind.OTHER])
    }

    @Test
    fun thinDataIsSaidAndThickDataIsNot() {
        assertEquals("Based on 12 shots", PlayerStatsText.basedOn(12))
        assertEquals("Based on 19 shots", PlayerStatsText.basedOn(19))
        assertNull(PlayerStatsText.basedOn(20))
        assertEquals("62 %", PlayerStatsText.percent(0.6249))
    }

    @Test
    fun aimErrorIsShownInDegreesWithItsIntervalAndTheGridEdgesAreSaid() {
        assertEquals("0.57°", PlayerStatsText.degrees(0.01))
        val fit = AimErrorFit(0.0025, 0.5, 0.0017, 0.0036, lowAtGridEdge = false, highAtGridEdge = false, recordCount = 30, madeCount = 20)
        assertEquals("0.14° (0.10° to 0.21°)", PlayerStatsText.aimError(fit))
        val atEdge = fit.copy(highAtGridEdge = true)
        assertTrue(PlayerStatsText.aimError(atEdge).contains("over 0.21°"))
    }

    @Test
    fun theUnlockCountsTheShotsTheAimFitCanUseOverEveryTableWhateverTableIsSelected() = runTest {
        val records = thirtyRecords()
        val state = stateOver(stored(records))
        val expected = StatsUnlock.of(AimErrorEstimator.usableRecords(records, { it.nominalTable() }))
        assertTrue(expected.shots > 0, "the synthetic shots can be rebuilt")

        val unlock = state.settled().unlock
        assertEquals(expected.shots, unlock.shots)
        assertEquals(expected.halfBallOrThinnerShots, unlock.halfBallOrThinnerShots)
        assertEquals(RatingState.EARLY, unlock.ratingState, "the state is the rating's own")
        state.selectTable("table-a")
        assertEquals(unlock, state.settled { it.tableFilter == "table-a" }.unlock)
    }

    @Test
    fun theRatingIsWorkedOutOverAllTablesWhateverTableIsSelectedAndItsFitIsThePlanFit() = runTest {
        val records = thirtyRecords()
        val state = stateOver(stored(records))
        state.requestAimFit()

        val ui = state.settled { it.planFit != null }
        val rating = assertNotNull(ui.rating)
        assertEquals(30, rating.shotsUsed)
        assertNotNull(rating.rating)
        assertEquals(rating.fit, ui.planFit, "plans use the rating's own fit")
        assertEquals(records.maxOf { it.recordedAtEpochMs }, rating.newestShotEpochMs)
        assertEquals(records.minOf { it.recordedAtEpochMs }, ui.ratingSessionStartEpochMs, "all thirty shots are one session")

        state.selectTable("table-a")
        assertEquals(rating, state.settled { it.tableFilter == "table-a" }.rating)
    }

    @Test
    fun underTwentyShotsTheRatingIsLockedWithTheCountOfShotsUsed() = runTest {
        val ui = stateOver(stored(thirtyRecords().take(12))).settled()
        val rating = assertNotNull(ui.rating)
        assertEquals(RatingState.LOCKED, rating.state)
        assertNull(rating.rating)
        assertEquals(12, rating.shotsUsed)
        assertEquals(RatingState.LOCKED, ui.unlock.ratingState)
    }

    @Test
    fun aPhysicsVersionDifferentFromTheOneLastShownMarksTheRatingRecalculated() = runTest {
        val ratingState = com.runout.app.storage.InMemoryRatingStateRepository()
        ratingState.setLastShownPhysicsVersion(0)
        val state = PlayerStatsState(
            history = InMemoryShotHistoryRepository(stored(thirtyRecords())),
            feedback = InMemoryTableFeedbackRepository(),
            scope = backgroundScope,
            drills = drills,
            workDispatcher = StandardTestDispatcher(testScheduler),
            ratingState = ratingState,
            physicsVersion = 1,
        ).also { it.start() }

        assertTrue(assertNotNull(state.settled().rating).recalculated)
    }

    @Test
    fun aShotTheQuestionWasSkippedForDoesNotCountTowardTheUnlock() = runTest {
        val answered = thirtyRecords()
        val skipped = answered.mapIndexed { index, record ->
            if (index < 15) record.copy(outcome = record.outcome.copy(made = null)) else record
        }
        val ui = stateOver(stored(skipped)).settled()
        assertEquals(15, ui.unlock.shots)
        assertFalse(ui.unlock.unlocked)
    }
}
