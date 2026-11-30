package com.runout.app.planning

import com.runout.app.ui.SampleLayouts
import com.runout.engine.math.Vec2
import com.runout.engine.model.GameType
import com.runout.engine.model.PlayerProfile
import com.runout.engine.planner.RollingPlanState
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout

/**
 * A dragged ball moves on the table on screen and nowhere else: the plan session and the table session driven the way
 * the Plan screen drives them (every table change submits a restart; a drag asks the session for the plan of the
 * table it is on). The test body is the session's main thread; planning runs on the default dispatcher.
 */
class DragOnScreenTableTest {
    private val nineBall = SampleLayouts.all.first { it.rulesState.gameType == GameType.NINE_BALL }
    private val tenBall = SampleLayouts.all.first { it.rulesState.gameType == GameType.TEN_BALL }
    private val tenBallIndex = SampleLayouts.all.indexOf(tenBall)

    /** The Plan screen's half of the work: the table session, and the plan session it restarts on every change. */
    private class Screen(var table: TableSession, val plan: RollingPlanSession) {
        fun restart() = plan.submit(PlanCommand.Restart(table.layout, table.rules, PlayerProfile(), HORIZON, false))

        /** A table change from a sheet: the table changes, then the plan starts again from it. */
        fun change(next: (TableSession) -> TableSession) {
            table = next(table)
            restart()
        }

        /** One finger move of a drag: applied to the table on screen, with no restart until the finger lifts. */
        fun drag(ballNumber: Int, position: Vec2) {
            table = table.moveBallOnScreen(ballNumber, position, plan.planFor(table.layout, table.rules))
        }

        /** The plan the screen shows. */
        val shown: RollingPlanState?
            get() = plan.planFor(table.layout, table.rules)

        suspend fun awaitIdle() = withTimeout(TIMEOUT_MILLIS) {
            while (plan.isBusy) delay(10)
        }

        /** Accepts the focused shot, as Next does, and waits for the window after it. */
        suspend fun advance(): RollingPlanState {
            plan.submit(PlanCommand.Advance)
            awaitIdle()
            val state = assertNotNull(shown)
            assertTrue(state.acceptedSteps.isNotEmpty(), "the first shot was accepted: ${state.refusalReason}")
            return state
        }
    }

    private suspend fun CoroutineScope.screenOnShotTwo(block: suspend (Screen, RollingPlanState) -> Unit) {
        val plan = RollingPlanSession()
        val consumer: Job = launch { plan.run() }
        try {
            val screen = Screen(TableSession.initial(0, nineBall, nineBall.rulesState, spec = null), plan)
            screen.restart()
            screen.awaitIdle()
            val onShotTwo = screen.advance()
            block(screen, onShotTwo)
        } finally {
            consumer.cancel()
        }
    }

    private val cueTo = Vec2(0.60, 0.40)
    private val oneTo = Vec2(1.40, 0.30)

    @Test
    fun anotherLayoutDraggedBeforeItsPlanLandsKeepsThatLayoutWithBothMoves() = runBlocking {
        screenOnShotTwo { screen, _ ->
            screen.change { it.loadPreset(tenBallIndex, tenBall) }
            val loaded = screen.table

            screen.drag(0, cueTo)
            screen.drag(1, oneTo)

            assertEquals(loaded.moveBall(0, cueTo).moveBall(1, oneTo), screen.table)
            assertEquals(GameType.TEN_BALL, screen.table.rules.gameType)
        }
    }

    @Test
    fun anotherLayoutDraggedAfterItsPlanLandedKeepsThatLayoutWithBothMoves() = runBlocking {
        screenOnShotTwo { screen, _ ->
            screen.change { it.loadPreset(tenBallIndex, tenBall) }
            val loaded = screen.table
            screen.awaitIdle()
            assertNotNull(screen.shown, "the new layout's plan is on screen")

            screen.drag(0, cueTo)
            // The finger lifts: the plan starts again from the moved ball, and the next drag comes before it lands.
            screen.restart()
            screen.drag(1, oneTo)
            assertEquals(loaded.moveBall(0, cueTo).moveBall(1, oneTo), screen.table)

            screen.restart()
            screen.awaitIdle()
            assertEquals(screen.table.layout, assertNotNull(screen.shown).baseLayout, "the plan is of the dragged table")
        }
    }

    @Test
    fun startBlankTableThenTwoDragsKeepTheBlankTableWithBothMoves() = runBlocking {
        screenOnShotTwo { screen, _ ->
            screen.change { it.blankTable() }
            val blank = screen.table
            val nineTo = Vec2(1.90, 0.80)

            screen.drag(0, cueTo)
            screen.restart()
            screen.awaitIdle()
            screen.drag(9, nineTo)

            assertEquals(blank.moveBall(0, cueTo).moveBall(9, nineTo), screen.table)
            assertEquals(listOf(0, 9), screen.table.layout.balls.map { it.number }.sorted())
        }
    }

    @Test
    fun aDragAfterEditBallsKeepsTheEditedBalls() = runBlocking {
        screenOnShotTwo { screen, onShotTwo ->
            screen.change { session -> session.editBalls { SampleLayouts.toggleObjectBall(it, 5) } }
            val edited = screen.table
            assertNotNull(edited.layout.ballByNumber(5))

            screen.drag(0, cueTo)
            assertEquals(edited.moveBall(0, cueTo), screen.table)
            // The ball shot 1 potted is still on the table: the drag did not start from the accepted shot.
            val potted = onShotTwo.acceptedSteps.single().targetBall.number
            assertNotNull(screen.table.layout.ballByNumber(potted))
        }
    }

    @Test
    fun aDragOnALaterShotOfTheAcceptedPlanStartsFromTheTableThatShotLeaves() = runBlocking {
        screenOnShotTwo { screen, onShotTwo ->
            assertSame(onShotTwo, screen.shown)
            val start = screen.table

            screen.drag(0, cueTo)

            val expected = start.moveBall(0, cueTo, from = onShotTwo.focusLayout, rulesAtFrom = onShotTwo.focusRules)
            assertEquals(expected, screen.table)
            assertNull(screen.table.layout.ballByNumber(onShotTwo.acceptedSteps.single().targetBall.number))
        }
    }

    @Test
    fun theSameTablePlannedAgainIsDraggedFromItsStartNotFromTheAcceptedShot() = runBlocking {
        screenOnShotTwo { screen, _ ->
            val start = screen.table
            // The same table again (a layout loaded twice, a reset to the same balls): only the restart says that the
            // accepted shots are dropped.
            screen.change { it }
            assertNull(screen.shown, "the accepted shots are not shown while the restart that drops them waits")

            screen.drag(0, cueTo)
            assertEquals(start.moveBall(0, cueTo), screen.table)
        }
    }

    @Test
    fun aPlanWithNoAcceptedShotStaysOnScreenWhileItsTableIsPlannedAgain() = runBlocking {
        val plan = RollingPlanSession()
        val consumer = launch { plan.run() }
        val screen = Screen(TableSession.initial(0, nineBall, nineBall.rulesState, spec = null), plan)
        screen.restart()
        screen.awaitIdle()
        val planned = assertNotNull(screen.shown)

        screen.restart()
        assertSame(planned, screen.shown, "the lines stay while the same table is planned again")
        screen.awaitIdle()
        assertNotNull(screen.shown)
        consumer.cancel()
    }

    private companion object {
        const val HORIZON = 2
        const val TIMEOUT_MILLIS = 120_000L
    }
}
