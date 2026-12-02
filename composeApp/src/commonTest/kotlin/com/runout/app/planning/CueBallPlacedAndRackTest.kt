package com.runout.app.planning

import com.runout.app.calibration.SampleCalibrationSessions
import com.runout.app.storage.db.dto.ShotAttemptPayloads
import com.runout.app.ui.SampleLayouts
import com.runout.engine.math.Vec2
import com.runout.engine.model.Ball
import com.runout.engine.model.GameRulesState
import com.runout.engine.model.GameType
import com.runout.engine.model.PlayerProfile
import com.runout.engine.model.TableLayout
import com.runout.engine.model.TableSpec
import com.runout.engine.planner.RollingRunoutPlanner
import com.runout.engine.profile.FoulKind
import com.runout.engine.profile.ShotAttemptRecord
import com.runout.engine.profile.UpdateSource
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Each new shot says whether the player placed the cue ball (moved it more than 5 mm from where the update started it, or
 * took the table from a photo) and which rack it belongs to; the rack lasts from one start on a table until the balls are
 * set up again or a foul ends it.
 */
class CueBallPlacedAndRackTest {
    private val profile = PlayerProfile()
    private val scenarios = SampleLayouts.all

    private fun startedUpdate(made: Boolean = true): TableUpdateSession {
        val layout = SampleLayouts.nineBallThreeBallRunoutStart().layout
        val state = RollingRunoutPlanner.start(layout, GameRulesState(GameType.NINE_BALL), profile, horizon = 2)
        return TableUpdateSession.start(
            step = assertNotNull(state.focusStep),
            layoutBefore = state.focusLayout,
            rulesBefore = state.focusRules,
            made = made,
        )
    }

    private fun TableUpdateSession.cueAt(): Vec2 = assertNotNull(layout.cueBall()).position

    /** The update with the cue ball dragged [meters] to the side of where it started, which is open cloth on this table. */
    private fun TableUpdateSession.cueMovedSideways(meters: Double): TableUpdateSession {
        val start = cueAt()
        val moved = moveBall(0, Vec2(start.x, start.y + meters))
        // The drag may be held back by the cloth edge or another ball; the test is only about the distance it ended up at.
        assertEquals(meters, moved.cueAt().distanceTo(start), 1e-9, "the cue ball moved by the distance asked for")
        return moved
    }

    private fun TableUpdateSession.record(rackId: String? = null): ShotAttemptRecord =
        finish(profile, tableProfileId = null, id = "shot", nowEpochMs = 1L, rackId = rackId).record

    @Test
    fun pressingDoneWithTheCueBallWhereThePlanLeftItIsNotPlaced() {
        val record = startedUpdate().record()
        assertEquals(false, record.cueBallPlaced)
    }

    @Test
    fun aCueBallMoved4Point9MillimetresIsNotPlaced() {
        val update = startedUpdate().cueMovedSideways(0.0049)
        assertFalse(update.cueBallPlaced())
        assertEquals(false, update.record().cueBallPlaced)
    }

    @Test
    fun aCueBallMoved5Point1MillimetresIsPlaced() {
        val update = startedUpdate().cueMovedSideways(0.0051)
        assertTrue(update.cueBallPlaced())
        assertEquals(true, update.record().cueBallPlaced)
    }

    @Test
    fun theMoveIsMeasuredFromWhereTheUpdateStartedTheCueBallNotFromWhereItWasPushedFromTheRest() {
        // A rest that sits on another ball is pushed clear when the update starts; that push is not the player's doing.
        val state = RollingRunoutPlanner.start(
            SampleLayouts.nineBallThreeBallRunoutStart().layout,
            GameRulesState(GameType.NINE_BALL),
            profile,
            horizon = 2,
        )
        val step = assertNotNull(state.focusStep)
        val other = state.focusLayout.objectBalls().first { it.number != step.targetBall.number }
        val crowded = step.copy(resultingLayout = step.resultingLayout?.withBallPosition(0, other.position))
        val update = TableUpdateSession.start(crowded, state.focusLayout, state.focusRules, made = false)

        assertTrue(update.cueAt().distanceTo(update.plannedCueRest) > ShotAttemptRecord.CUE_BALL_PLACED_MIN_METERS)
        assertFalse(update.cueBallPlaced(), "the player has not touched the cue ball")
        assertEquals(false, update.record().cueBallPlaced)
    }

    @Test
    fun movingTheCueBallAwayAndBackWithinTheToleranceIsNotPlaced() {
        val update = startedUpdate()
        val start = update.cueAt()
        val back = update.cueMovedSideways(0.05).moveBall(0, start)
        assertFalse(back.cueBallPlaced())
    }

    @Test
    fun aTableTakenFromAPhotoIsPlacedEvenWhenTheCueBallIsWhereThePlanLeftIt() {
        val update = startedUpdate()
        val photographed = TableLayout(TableSpec.sevenFootPool(), update.layout.balls)
        val fromPhoto = update.withPhotoLayout(photographed)

        assertEquals(UpdateSource.PHOTO, fromPhoto.source)
        assertTrue(fromPhoto.cueBallPlaced())
        assertEquals(true, fromPhoto.record().cueBallPlaced)
    }

    @Test
    fun aTableWithNoCueBallPlacedNothing() {
        val update = startedUpdate().editBalls { it.copy(balls = it.balls.filter { ball -> ball.number != 0 }) }
        assertFalse(update.cueBallPlaced())
        assertEquals(false, update.record().cueBallPlaced)
    }

    @Test
    fun theRackIdGivenToDoneIsStoredWithTheShotAndSurvivesTheStoredPayload() {
        val record = startedUpdate().record(rackId = "rack-1")
        assertEquals("rack-1", record.rackId)

        val decoded = ShotAttemptPayloads.decode(ShotAttemptPayloads.encode(record))
        assertEquals("rack-1", decoded.rackId)
        assertEquals(false, decoded.cueBallPlaced)
        assertNull(startedUpdate().record().rackId, "a caller that keeps no rack stores none")
    }

    // The rack id on the table session.

    private fun session(): TableSession =
        TableSession.initial(0, scenarios[0], scenarios[0].rulesState, TableSpec.nineFootPool())

    @Test
    fun aSessionStartsWithNoRackAndTheFirstShotNamesIt() {
        val session = session()
        assertNull(session.rackId)
        val named = session.withRack("rack-a")
        assertEquals("rack-a", named.rackId)
        assertEquals("rack-a", named.withRack("rack-b").rackId, "a rack under way keeps its own id")
    }

    @Test
    fun theRackIsKeptAcrossDoneAndTheOtherEditsOfTheSameTable() {
        val update = startedUpdate()
        val result = update.finish(profile, null, "shot", 1L, rackId = "rack-a")
        val running = session().withRack("rack-a")

        val afterDone = running.afterPlayedShot(result.layoutAfter, result.rulesAfter)
        assertEquals("rack-a", afterDone.rackId)

        val ball = afterDone.layout.objectBalls().first()
        assertEquals("rack-a", afterDone.moveBall(ball.id, Vec2(ball.position.x, ball.position.y + 0.05)).rackId)
        assertEquals("rack-a", afterDone.editBalls { it }.rackId)
        assertEquals("rack-a", afterDone.withRules(afterDone.rules).rackId)
        assertEquals("rack-a", afterDone.applyProfile(SampleCalibrationSessions.defaultSavedProfiles().first()).rackId)
    }

    @Test
    fun aNewStartOnATableIsANewRack() {
        val running = session().withRack("rack-a")
        val scanned = TableLayout(TableSpec.nineFootPool(), listOf(Ball(0, Vec2(0.7, 0.6)), Ball(1, Vec2(1.7, 0.6))))

        assertNull(running.loadPreset(1, scenarios[1]).rackId, "a sample layout")
        assertNull(running.reset(scenarios[0]).rackId, "reset")
        assertNull(running.loadLayout(scanned, running.rules).rackId, "a drill, tutorial or break layout")
        assertNull(running.confirmScan(scanned, running.rules).rackId, "a photo scan")
        assertNull(running.blankTable().rackId, "a blank table")
        assertNull(running.resizeTable(TableSpec.sevenFootPool()).rackId, "a new table size")
        assertNull(running.startSetup(2, scenarios[2], TableSpec.sevenFootPool(), running.rules).rackId, "the welcome setup")
        assertNull(running.endRack().rackId, "a foul ends the rack")
    }

    @Test
    fun theRackIdIsKeptWhenTheWorkingTableIsStoredAndRestored() {
        val running = session().withRack("rack-a")
        val restored = TableSession.restore(running.toSavedWorkingTable())
        assertEquals("rack-a", restored.rackId)
        assertNull(TableSession.restore(session().toSavedWorkingTable()).rackId)
    }

    @Test
    fun twoRacksOnTheSameTableGetDifferentIds() {
        val first = session().withRack("rack-a")
        val second = first.reset(scenarios[0]).withRack("rack-b")
        assertEquals("rack-a", first.rackId)
        assertEquals("rack-b", second.rackId)
        assertNotEquals(first.rackId, second.rackId)
    }

    @Test
    fun aFoulEndsTheRackSoTheShotsAfterTheCuePlacementStartTheNext() {
        // The record of the fouling shot keeps the rack it was played in; the session then has none.
        val foul = startedUpdate(made = false).withFoul(FoulKind.SCRATCH)
        val result = foul.finish(profile, null, "shot", 1L, rackId = "rack-a")
        assertEquals("rack-a", result.record.rackId)
        assertEquals(FoulKind.SCRATCH, result.record.outcome.foul)

        val left = session().withRack("rack-a").afterPlayedShot(result.layoutAfter, result.rulesAfter).endRack()
        assertNull(left.rackId)
        assertEquals(result.layoutAfter.balls, left.layout.balls)
    }
}
