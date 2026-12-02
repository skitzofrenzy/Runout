package com.runout.app.planning

import com.runout.app.ui.SampleLayouts
import com.runout.engine.math.Vec2
import com.runout.engine.model.Ball
import com.runout.engine.model.GameRulesState
import com.runout.engine.model.GameType
import com.runout.engine.model.PlayerProfile
import com.runout.engine.model.TableLayout
import com.runout.engine.model.TableSpec
import com.runout.engine.planner.RollingRunoutPlanner
import com.runout.engine.profile.UpdateSource
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

/** The update that takes the table from a photo instead of from dragging. */
class TableUpdateSessionPhotoTest {
    private fun startedUpdate(made: Boolean): TableUpdateSession {
        val layout = SampleLayouts.nineBallThreeBallRunoutStart().layout
        val state = RollingRunoutPlanner.start(layout, GameRulesState(GameType.NINE_BALL), PlayerProfile(), horizon = 2)
        return TableUpdateSession.start(
            step = assertNotNull(state.focusStep),
            layoutBefore = state.focusLayout,
            rulesBefore = state.focusRules,
            made = made,
        )
    }

    /** A table a photo could have given: the balls of [update] with the cue ball somewhere else, on another table spec. */
    private fun photographed(update: TableUpdateSession, cueAt: Vec2): TableLayout = TableLayout(
        table = TableSpec.sevenFootPool(),
        balls = update.layout.balls.map { if (it.isCueBall) Ball(0, cueAt, it.radiusMeters) else it },
    )

    @Test
    fun aNewUpdateComesFromDragging() {
        assertEquals(UpdateSource.DRAG, startedUpdate(made = true).source)
    }

    @Test
    fun aPhotoLayoutBecomesTheWorkingTableAndTheSourceIsPhoto() {
        val update = startedUpdate(made = true)
        val cueAt = Vec2(1.2, 0.6)
        val photographedLayout = photographed(update, cueAt)

        val fromPhoto = update.withPhotoLayout(photographedLayout)

        assertEquals(UpdateSource.PHOTO, fromPhoto.source)
        assertEquals(photographedLayout.balls, fromPhoto.layout.balls)
        assertEquals(update.layoutBefore.table, fromPhoto.layout.table, "the table of the shot is kept, not the photo's")
        assertEquals(update.layoutBefore, fromPhoto.layoutBefore)
        assertEquals(update.step, fromPhoto.step)
    }

    @Test
    fun finishingAPhotoUpdateRecordsThePhotoAndTheBallsAsTheyWereSeen() {
        val update = startedUpdate(made = false)
        val cueAt = Vec2(1.4, 0.5)
        val fromPhoto = update.withPhotoLayout(photographed(update, cueAt))

        val result = fromPhoto.finish(PlayerProfile(), tableProfileId = null, id = "photo-update", nowEpochMs = 1_000L)

        assertEquals(UpdateSource.PHOTO, result.record.source)
        assertEquals(false, result.record.outcome.made)
        val rest = assertNotNull(result.record.outcome.actualCueRest)
        assertEquals(cueAt.x, rest.x, 1e-9)
        assertEquals(cueAt.y, rest.y, 1e-9)
        assertEquals(fromPhoto.layout, result.layoutAfter)
        assertEquals(update.layoutBefore.table, result.layoutAfter.table)
    }

    @Test
    fun aDraggedUpdateStillRecordsDrag() {
        val update = startedUpdate(made = true)
        val result = update.finish(PlayerProfile(), tableProfileId = null, id = "drag-update", nowEpochMs = 1_000L)
        assertEquals(UpdateSource.DRAG, result.record.source)
        assertNull(result.record.tableProfileId)
    }
}
