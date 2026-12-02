package com.runout.app.ui

import com.runout.app.storage.SavedWorkingTable
import com.runout.app.storage.WorkingTablePayloads
import com.runout.app.storage.db.dto.ShotAttemptPayloads
import com.runout.engine.math.Vec2
import com.runout.engine.model.Ball
import com.runout.engine.model.EightBallGroup
import com.runout.engine.model.GameRulesState
import com.runout.engine.model.GameType
import com.runout.engine.model.PocketPreset
import com.runout.engine.model.TableLayout
import com.runout.engine.model.TableSpec
import com.runout.engine.profile.BallSpot
import com.runout.engine.profile.LayoutSnapshot
import com.runout.engine.profile.PlannedShotSnapshot
import com.runout.engine.profile.ShotAttemptRecord
import com.runout.engine.profile.ShotOutcome
import com.runout.engine.profile.UpdateSource
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Ids, duplicate groups and renumbering in the photo review, and tables with duplicates in storage and updates. */
class PhotoReviewDuplicatesTest {
    private val table = TableSpec.nineFootPool()

    private fun ball(number: Int, x: Double, y: Double, id: Int = number) = Ball(number, Vec2(x, y), id = id)

    @Test
    fun aTableWithoutDuplicatesGetsIdsEqualToNumbers() {
        val balls = listOf(ReviewedBall(1, 0), ReviewedBall(2, 3), ReviewedBall(3, 9))
        assertEquals(mapOf(1 to 0, 2 to 3, 3 to 9), assignReviewedBallIds(balls))
        assertTrue(duplicateGroups(balls, assignReviewedBallIds(balls)).isEmpty())
    }

    @Test
    fun theFirstBallOfANumberKeepsItAndTheOthersGetIdsFromAHundred() {
        // Ball 7 was the 5 and is now a second 3; ball 2 was found as a 3.
        val balls = listOf(ReviewedBall(7, 3, preferredId = 5), ReviewedBall(2, 3), ReviewedBall(4, 3), ReviewedBall(1, 0))
        val ids = assignReviewedBallIds(balls)
        assertEquals(3, ids[2])
        assertEquals(Ball.FIRST_DUPLICATE_ID, ids[4])
        assertEquals(Ball.FIRST_DUPLICATE_ID + 1, ids[7])
        assertEquals(balls.size, ids.values.toSet().size)

        val groups = duplicateGroups(balls, ids)
        assertEquals(listOf(DuplicateGroup(3, listOf(2, 4, 7))), groups)
        assertEquals(mapOf(2 to 1, 4 to 2, 7 to 3), duplicateOrdinals(groups))
        assertEquals("Ball #3 · 2", photoBallTitle(3, 2))
        assertEquals("Ball #3", photoBallTitle(3, null))
    }

    @Test
    fun anUpdateKeepsTheIdOfTheExpectedTwin() {
        // The photo shows the second 3 (id 103) where it was, and an extra ball the player numbered 3.
        val balls = listOf(ReviewedBall(1, 3, preferredId = 103), ReviewedBall(2, 3))
        val ids = assignReviewedBallIds(balls, expectedIdsByNumber = mapOf(3 to listOf(3, 103)))
        assertEquals(103, ids[1])
        assertEquals(3, ids[2])
    }

    @Test
    fun renumberingChangesOnlyThatBall() {
        val detected = mapOf(1 to 3, 2 to 5)
        val once = numberOverridesWith(detected, emptyMap(), candidateId = 2, number = 3)
        assertEquals(mapOf(2 to 3), once, "ball 1 keeps its 3: nothing swaps")
        // Swap instead: the other ball takes the number this one had.
        val swapped = numberOverridesWith(detected, once, candidateId = 1, number = 5)
        assertEquals(mapOf(2 to 3, 1 to 5), swapped)
        // Back to the detected number: the override goes.
        assertEquals(emptyMap(), numberOverridesWith(detected, once, candidateId = 2, number = 5))
    }

    @Test
    fun whatAGameCannotPlanIsTheGameBallOrInRotationAnyNumber() {
        val threes = DuplicateGroup(3, listOf(1, 2))
        val eights = DuplicateGroup(8, listOf(3, 4))
        val cues = DuplicateGroup(0, listOf(5, 6))
        assertNull(gameBlockingDuplicate(listOf(threes, cues), GameType.EIGHT_BALL), "8-ball plans two 3s; cues block elsewhere")
        assertEquals(eights, gameBlockingDuplicate(listOf(threes, eights), GameType.EIGHT_BALL))
        assertEquals(threes, gameBlockingDuplicate(listOf(threes), GameType.NINE_BALL))
        assertEquals(threes, gameBlockingDuplicate(listOf(threes), GameType.TEN_BALL))
        assertEquals(DuplicateGroup(9, listOf(7, 8)), gameBlockingDuplicate(listOf(threes, DuplicateGroup(9, listOf(7, 8))), GameType.NINE_BALL))
    }

    // ---- photo update with expected twins ---------------------------------------------------------------------------

    @Test
    fun aMissingTwinIsReportedAndSettledByItsId() {
        val expected = TableLayout(table, listOf(ball(0, 1.0, 0.5), ball(3, 0.6, 0.4), ball(3, 1.9, 0.9, id = 103)))
        val photo = TableLayout(table, listOf(ball(0, 1.1, 0.5), ball(3, 1.9, 0.9, id = 103)))

        val missing = missingExpectedBalls(photo, expected)
        assertEquals(listOf(3), missing.map { it.id }, "one of the two 3s is missing")
        assertNull(layoutWithMissingBallsSettled(photo, expected, emptyMap()))

        val kept = assertNotNull(layoutWithMissingBallsSettled(photo, expected, mapOf(3 to MissingBallChoice.KEEP)))
        assertEquals(setOf(0, 3, 103), kept.balls.map { it.id }.toSet())
        assertEquals(setOf(3), ballsAnsweredOffTable(photo, expected, mapOf(3 to MissingBallChoice.OFF_TABLE)))
    }

    // ---- the table view and the tray --------------------------------------------------------------------------------

    @Test
    fun aDragMovesOneTwinAndTheTrayTakesTheSecondOneOff() {
        val layout = TableLayout(table, listOf(ball(0, 1.0, 0.5), ball(3, 0.6, 0.4), ball(3, 1.9, 0.9, id = 103)))
        val moved = SampleLayouts.moveBallSafely(layout, 103, Vec2(1.5, 1.0))
        assertEquals(Vec2(0.6, 0.4), moved.ballById(3)?.position)
        assertEquals(Vec2(1.5, 1.0), moved.ballById(103)?.position)

        val oneLess = SampleLayouts.toggleObjectBall(layout, 3)
        assertEquals(listOf(0, 3), oneLess.balls.map { it.id })
    }

    // ---- storage ------------------------------------------------------------------------------------------------------

    // A ball's id key follows its radius (working table) or its y (shot record); other "id" keys are not balls'.
    private val ballIds = Regex("\"radiusMeters\":[-0-9.eE]+,\"id\":")
    private val spotIds = Regex("\"y\":[-0-9.eE]+,\"id\":")

    private fun saved(layout: TableLayout) = SavedWorkingTable(layout, GameRulesState(GameType.EIGHT_BALL, EightBallGroup.SOLIDS))

    @Test
    fun aWorkingTableWithTwinsRoundTripsAndOneWithoutIsWrittenAsBefore() {
        val twins = TableLayout(table, listOf(ball(0, 1.0, 0.5), ball(3, 0.6, 0.4), ball(3, 1.9, 0.9, id = 103)))
        val json = WorkingTablePayloads.encode(saved(twins))
        assertTrue(json.contains("\"id\":103"))
        assertEquals(1, ballIds.findAll(json).count(), "only the twin's id is written")
        assertEquals(saved(twins), WorkingTablePayloads.decodeOrNull(json))

        val plain = TableLayout(table, listOf(ball(0, 1.0, 0.5), ball(3, 0.6, 0.4)))
        val plainJson = WorkingTablePayloads.encode(saved(plain))
        assertFalse(ballIds.containsMatchIn(plainJson), "a table without duplicates carries no ids: $plainJson")
        assertEquals(saved(plain), WorkingTablePayloads.decodeOrNull(plainJson))

        // Two balls with one id, or two cue balls, cannot describe a table.
        assertNull(WorkingTablePayloads.decodeOrNull(json.replace("\"id\":103", "\"id\":3")))
        val twoCues = TableLayout(table, listOf(ball(0, 1.0, 0.5), ball(0, 0.4, 0.4, id = 100)))
        assertNull(WorkingTablePayloads.decodeOrNull(WorkingTablePayloads.encode(saved(twoCues))))
    }

    private fun record(layout: TableLayout, targetBall: Int, targetBallId: Int) = ShotAttemptRecord(
        id = "r1",
        recordedAtEpochMs = 1L,
        tableProfileId = null,
        gameType = GameType.EIGHT_BALL,
        tableLengthMeters = table.lengthMeters,
        tableWidthMeters = table.widthMeters,
        pocketPreset = PocketPreset.entries.first(),
        layoutBefore = LayoutSnapshot.from(layout),
        planned = PlannedShotSnapshot(
            targetBall = targetBall,
            pocketIndex = 0,
            cueSpeedMps = 2.0,
            tipSide = 0.0,
            tipVertical = 0.0,
            cutAngleRad = 0.1,
            cueToObjectMeters = 0.5,
            objectToPocketMeters = 0.4,
            plannedMakeProbability = 0.8,
            plannedPositionProbability = null,
            plannedCueRest = BallSpot(0, 1.2, 0.6),
            targetBallId = targetBallId,
        ),
        outcome = ShotOutcome(made = true, missReason = null, actualCueRest = null, layoutAfter = null),
        source = UpdateSource.DRAG,
        aimErrorStdRadAtTime = 0.01,
        speedAccuracySlopeAtTime = 0.0,
    )

    @Test
    fun aShotRecordAtATwinRoundTripsAndOneWithoutIdsReadsAsBefore() {
        val twins = TableLayout(table, listOf(ball(0, 1.0, 0.5), ball(3, 0.6, 0.4), ball(3, 1.9, 0.9, id = 103)))
        val atTwin = record(twins, targetBall = 3, targetBallId = 103)
        val json = ShotAttemptPayloads.encode(atTwin)
        assertTrue(json.contains("\"targetBallId\":103"))
        val read = ShotAttemptPayloads.decode(json)
        assertEquals(atTwin, read)
        assertEquals(Vec2(1.9, 0.9), read.layoutBefore.spotById(read.planned.targetBallId)?.position)

        val plain = TableLayout(table, listOf(ball(0, 1.0, 0.5), ball(3, 0.6, 0.4)))
        val plainJson = ShotAttemptPayloads.encode(record(plain, 3, 3))
        assertFalse(spotIds.containsMatchIn(plainJson) || plainJson.contains("targetBallId"), "no ids without duplicates: $plainJson")
        assertEquals(3, ShotAttemptPayloads.decode(plainJson).planned.targetBallId)

        // A payload written before ids with one number twice reads with distinct ids; the first keeps the number.
        val legacy = json.replace("\"targetBallId\":103", "").replace(",\"id\":103", "").replace(",,", ",").replace(",}", "}")
        val legacyRead = ShotAttemptPayloads.decode(legacy)
        assertEquals(listOf(0, 3, Ball.FIRST_DUPLICATE_ID), legacyRead.layoutBefore.balls.map { it.id })
        assertEquals(3, legacyRead.planned.targetBallId)
    }
}
