package com.runout.app.profile

import com.runout.app.storage.ActivityEntry
import com.runout.app.storage.ActivityKind
import com.runout.app.storage.TableFeedback
import com.runout.app.storage.dayNumberOfIsoDate
import com.runout.app.storage.isoDateOfDayNumber
import com.runout.app.tools.PracticeLogEntry
import com.runout.engine.model.GameType
import com.runout.engine.profile.BallSpot
import com.runout.engine.profile.FoulKind
import com.runout.engine.profile.LayoutSnapshot
import com.runout.engine.profile.MissReason
import com.runout.engine.profile.UpdateSource
import com.runout.engine.profile.XpEvent
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class XpEventsTest {
    private fun facts(
        id: String,
        at: Long,
        made: Boolean? = true,
        source: UpdateSource = UpdateSource.DRAG,
        placed: Boolean? = null,
        reason: MissReason? = null,
        rack: String? = null,
        ended: Boolean = false,
    ) = ShotFacts(id, at, made, source, placed, reason, rack, ended)

    private fun build(
        shots: List<ShotFacts> = emptyList(),
        tables: Map<String, Long> = emptyMap(),
        notes: List<TableFeedback> = emptyList(),
        log: List<PracticeLogEntry> = emptyList(),
        samples: Set<String> = emptySet(),
        activity: List<ActivityEntry> = emptyList(),
    ) = XpEvents.build(shots, tables, notes, log, samples, activity)

    @Test
    fun everyStoredShotIsOneShotEventWithTheFactsThatEarnBonuses() {
        val events = build(
            shots = listOf(
                facts("a", 10, made = false, source = UpdateSource.PHOTO, reason = MissReason.THIN),
                facts("b", 20, made = true, source = UpdateSource.DRAG, placed = true),
            ),
        )

        assertEquals(
            listOf(
                XpEvent.ShotRecorded(10, false, UpdateSource.PHOTO, null, MissReason.THIN),
                XpEvent.ShotRecorded(20, true, UpdateSource.DRAG, true, null),
            ),
            events,
        )
    }

    @Test
    fun aRackIsTheShotsThatShareARackIdAndIsFinishedOnlyWhenEveryShotWasRecordedAndUpdatedAndTheLastEndedIt() {
        val finished = (0 until 5).map { facts("f$it", 100L + it, rack = "r1", ended = it == 4) }
        val skippedUpdate = (0 until 5).map {
            facts("s$it", 200L + it, source = if (it == 2) UpdateSource.OUTCOME_ONLY else UpdateSource.DRAG, rack = "r2", ended = it == 4)
        }
        val left = (0 until 5).map { facts("l$it", 300L + it, rack = "r3") }
        val noRack = (0 until 5).map { facts("n$it", 400L + it, rack = null, ended = it == 4) }

        val racks = build(shots = finished + skippedUpdate + left + noRack).filterIsInstance<XpEvent.RackPlayed>().sortedBy { it.atEpochMs }

        assertEquals(
            listOf(
                XpEvent.RackPlayed(104, 5, finished = true),
                XpEvent.RackPlayed(204, 5, finished = false),
                XpEvent.RackPlayed(304, 5, finished = false),
            ),
            racks,
            "a rack with no id is not a rack, and a skipped update or a rack left earns nothing",
        )
    }

    @Test
    fun aShotThatEndsItsRackIsAFoulOrTheGameBallPottedThatWasOnTheTable() {
        val record = SyntheticShotRecords.record(0, made = true, tableId = null)
        assertFalse(ShotFacts.of(record).endedRack, "a made shot with the game ball still on the table")

        val ninePotted = record.copy(
            layoutBefore = LayoutSnapshot(listOf(BallSpot(0, 0.9, 0.5), BallSpot(9, 2.2, 0.4))),
            outcome = record.outcome.copy(layoutAfter = LayoutSnapshot(listOf(BallSpot(0, 1.5, 0.5)))),
        )
        assertEquals(GameType.NINE_BALL, ninePotted.gameType)
        assertTrue(ShotFacts.of(ninePotted).endedRack)

        val missedNine = ninePotted.copy(outcome = ninePotted.outcome.copy(made = false))
        assertFalse(ShotFacts.of(missedNine).endedRack, "a miss does not end the rack")

        val noNineToStartWith = ninePotted.copy(layoutBefore = LayoutSnapshot(listOf(BallSpot(0, 0.9, 0.5), BallSpot(1, 2.2, 0.4))))
        assertFalse(ShotFacts.of(noNineToStartWith).endedRack, "no game ball on the table, so none was potted")

        val foul = record.copy(outcome = record.outcome.copy(made = false, foul = FoulKind.SCRATCH))
        assertTrue(ShotFacts.of(foul).endedRack)
    }

    @Test
    fun aMadeShotWithTheCueBallPlacedOrFromAPhotoCountsForTheCueBallMilestone() {
        assertTrue(facts("a", 1, placed = true).madeWithCueBallPlaced)
        assertTrue(facts("b", 1, source = UpdateSource.PHOTO).madeWithCueBallPlaced)
        assertFalse(facts("c", 1, placed = false).madeWithCueBallPlaced)
        assertFalse(facts("d", 1, placed = null).madeWithCueBallPlaced, "an older shot is never counted as placed")
        assertFalse(facts("e", 1, made = false, placed = true).madeWithCueBallPlaced)
    }

    @Test
    fun aPracticeLogEntryIsADrillSetAtTheTimeInItsIdOrTheNoonOfItsDateAndASampleNeverCounts() {
        val real = PracticeLogEntry("log-1790000000000-1", "drill-a", "A", "2026-11-12", 3, 10)
        val old = PracticeLogEntry("log-7", "drill-b", "B", "2026-11-14", 3, 10)
        val sample = PracticeLogEntry("log-1", "drill-c", "C", "2026-11-10", 7, 10)
        val unreadable = PracticeLogEntry("log-8", "drill-d", "D", "Today", 1, 10)

        val events = build(log = listOf(real, old, sample, unreadable), samples = setOf("log-1")).filterIsInstance<XpEvent.DrillSetLogged>()

        assertEquals(1_790_000_000_000L, events[0].atEpochMs)
        assertFalse(events[0].builtInSample)
        val oldDay = dayNumberOfIsoDate("2026-11-14")!!
        assertEquals(oldDay, events[1].atEpochMs.floorDiv(86_400_000L).let { it }, "noon of the date is on that UTC day or within a day of it")
        assertTrue(events[2].builtInSample)
        assertEquals(0L, events[3].atEpochMs, "a date that cannot be read lands outside every window")
    }

    @Test
    fun tablesNotesAndTheActivityLogBecomeTheirEvents() {
        val note = TableFeedback("n1", "table-a", 5_000, null, null, null, null, null, null)
        val events = build(
            tables = mapOf("table-a" to 1_000L),
            notes = listOf(note),
            activity = listOf(
                ActivityEntry(ActivityKind.PHOTO_SCAN, 2_000),
                ActivityEntry(ActivityKind.SCOREKEEPER_RACK, 3_000),
                ActivityEntry(ActivityKind.SCOREKEEPER_TAKE_BACK, 3_500),
                ActivityEntry(ActivityKind.LESSON_FINISHED, 4_000, subject = "lesson-1"),
                ActivityEntry(ActivityKind.CALIBRATION, 6_000, subject = "table-a"),
            ),
        )

        assertEquals(
            listOf(
                XpEvent.TableSaved(1_000, "table-a"),
                XpEvent.TableDescribed(5_000, "table-a"),
                XpEvent.PhotoScanned(2_000),
                XpEvent.ScorekeeperRack(3_000),
                XpEvent.ScorekeeperRack(3_500, takeBack = true),
                XpEvent.LessonFinished(4_000, "lesson-1"),
                XpEvent.TableCalibrated(6_000, "table-a"),
            ),
            events,
        )
    }

    @Test
    fun theIsoDateOfADayNumberAndBackAgree() {
        listOf(0L, 1L, 59L, 365L, 10_957L, 19_000L, 20_800L, -1L).forEach { day ->
            assertEquals(day, dayNumberOfIsoDate(isoDateOfDayNumber(day)), "day $day")
        }
        assertEquals(0L, dayNumberOfIsoDate("1970-01-01"))
        assertEquals(10_957L, dayNumberOfIsoDate("2000-01-01"))
        assertNull(dayNumberOfIsoDate("2026-02-30"))
        assertNull(dayNumberOfIsoDate("Today"))
        assertNull(dayNumberOfIsoDate("2026-13-01"))
    }
}
