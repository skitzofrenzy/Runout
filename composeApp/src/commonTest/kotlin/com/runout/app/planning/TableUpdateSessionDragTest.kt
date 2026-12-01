package com.runout.app.planning

import com.runout.app.ui.SampleLayouts
import com.runout.engine.model.GameRulesState
import com.runout.engine.model.GameType
import com.runout.engine.model.PlayerProfile
import com.runout.engine.model.PocketId
import com.runout.engine.physics.PocketGeometry
import com.runout.engine.planner.RollingRunoutPlanner
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Dragging a ball while the table is updated after a shot: it can rest on a pocket's shelf but not in the pocket. */
class TableUpdateSessionDragTest {
    private fun startedUpdate(): TableUpdateSession {
        val layout = SampleLayouts.nineBallThreeBallRunoutStart().layout
        val state = RollingRunoutPlanner.start(layout, GameRulesState(GameType.NINE_BALL), PlayerProfile(), horizon = 2)
        return TableUpdateSession.start(
            step = assertNotNull(state.focusStep),
            layoutBefore = state.focusLayout,
            rulesBefore = state.focusRules,
            made = false,
        )
    }

    @Test
    fun aBallDraggedOntoAShelfStaysThere() {
        val update = startedUpdate()
        val pocket = update.layout.table.pocketById(PocketId.HEAD_LEFT)
        val onShelf = pocket.mouthCenter + pocket.axisIntoPocket * 0.044 // the shelf is 44.5 mm deep

        val moved = update.moveBall(0, onShelf)

        assertEquals(onShelf, moved.layout.cueBall()?.position)
    }

    @Test
    fun aBallDraggedIntoACornerIsPlacedAtTheFallEdgeAndIsNotPotted() {
        val update = startedUpdate()
        val table = update.layout.table
        val pocket = table.pocketById(PocketId.HEAD_LEFT)
        val corner = pocket.mouthCenter + pocket.axisIntoPocket * (pocket.mouthWidthMeters * 0.5)

        val placed = assertNotNull(update.moveBall(0, corner).layout.cueBall()).position

        assertTrue(placed.distanceTo(PocketGeometry.fallEdgePoint(pocket)) < 1e-5, "placed at $placed")
        assertNull(table.playingSurface.pocketAt(placed))
        assertTrue(table.pockets.none { PocketGeometry.containsRestingBall(placed, it, table.ballRadiusMeters) })
    }
}
