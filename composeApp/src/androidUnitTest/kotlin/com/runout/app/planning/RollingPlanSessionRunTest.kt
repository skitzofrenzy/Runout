package com.runout.app.planning

import com.runout.app.ui.SampleLayouts
import com.runout.engine.math.Vec2
import com.runout.engine.model.Ball
import com.runout.engine.model.EightBallGroup
import com.runout.engine.model.GameRulesState
import com.runout.engine.model.GameType
import com.runout.engine.model.PlayerProfile
import com.runout.engine.model.PocketId
import com.runout.engine.model.TableLayout
import com.runout.engine.model.TableSpec
import com.runout.engine.planner.MultiShotPlanner
import com.runout.engine.planner.PlannedShotStep
import com.runout.engine.planner.RestTargetResult
import com.runout.engine.planner.RollingPlanState
import com.runout.engine.planner.RollingRunoutPlanner
import com.runout.engine.planner.RunoutEstimate
import com.runout.engine.planner.StepOverride
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import kotlin.coroutines.cancellation.CancellationException
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue
import kotlin.test.fail
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout

/**
 * Drives [RollingPlanSession] against the real planner. The test body is the session's "main thread" (it runs the
 * consumer loop and calls every member); planning happens on [Dispatchers.Default].
 */
class RollingPlanSessionRunTest {
    private val scenario = SampleLayouts.all.first()
    private val profile = PlayerProfile()

    private fun restart(
        layout: TableLayout = scenario.layout,
        rules: GameRulesState = scenario.rulesState,
        horizon: Int = 2,
        deep: Boolean = false,
    ) = PlanCommand.Restart(layout, rules, profile, horizon, deep)

    private suspend fun RollingPlanSession.awaitIdle() = withTimeout(TIMEOUT_MILLIS) {
        while (isBusy) delay(10)
    }

    private fun speedEdit(state: RollingPlanState): StepOverride {
        val natural = assertNotNull(state.focusStep).recommendedSpeedUnits
        return StepOverride(speedUnits = if (natural > 5.0) 3.0 else 7.0)
    }

    @Test
    fun advanceWhileAnEditIsPendingActsOnTheEditedShotNeverOnTheOldOne() = runBlocking {
        val session = RollingPlanSession()
        val consumer = launch { session.run() }
        session.submit(restart())
        session.awaitIdle()
        val override = speedEdit(assertNotNull(session.state))

        session.submit(PlanCommand.Edit(override))
        session.submit(PlanCommand.Advance)
        session.awaitIdle()

        val state = assertNotNull(session.state)
        if (state.acceptedSteps.isNotEmpty()) {
            assertEquals(override.speedUnits, state.acceptedSteps.single().recommendedSpeedUnits, "the edited shot was accepted")
        } else {
            assertNotNull(state.refusalReason, "refused with a reason")
            assertTrue(state.isFocusEdited, "the edit is still on the step")
        }
        assertFalse(session.isBusy)
        consumer.cancel()
    }

    @Test
    fun clearWhileAPlanIsBeingComputedStopsItAndLeavesTheCounterAtZero() = runBlocking {
        val started = CompletableDeferred<Unit>()
        val finished = CompletableDeferred<Unit>()
        val release = CountDownLatch(1)
        val tripped = AtomicBoolean(false)
        val session = RollingPlanSession(Dispatchers.Default) { state, command, stop ->
            started.complete(Unit)
            release.await()
            try {
                applyPlanCommand(state, command) { stop().also { if (it) tripped.set(true) } }
            } finally {
                finished.complete(Unit)
            }
        }
        val consumer = launch { session.run() }
        session.submit(restart())
        withTimeout(TIMEOUT_MILLIS) { started.await() }
        assertTrue(session.isBusy)

        session.clear()
        assertFalse(session.isBusy, "clear returns the counter to zero at once")
        release.countDown()
        withTimeout(TIMEOUT_MILLIS) { finished.await() }
        delay(100)

        assertTrue(tripped.get(), "the search in progress was told to stop")
        assertFalse(session.isBusy)
        assertNull(session.state, "the abandoned plan did not land")
        assertTrue(session.rankedShots.isEmpty())
        consumer.cancel()
    }

    @Test
    fun anExceptionInsideTheComputationKeepsThePlanClearsTheEditAndTheCounterAndShowsTheError() = runBlocking {
        val failing = AtomicBoolean(false)
        val session = RollingPlanSession(Dispatchers.Default) { state, command, stop ->
            if (failing.get() && command is PlanCommand.Edit) throw IllegalStateException("planner failed")
            applyPlanCommand(state, command, stop)
        }
        val consumer = launch { session.run() }
        session.submit(restart())
        session.awaitIdle()
        val before = assertNotNull(session.state)
        assertFalse(session.hasFailed)

        failing.set(true)
        session.edit { it.copy(speedUnits = 3.0) }
        assertNotNull(session.editedOverride, "the edit shows at once while it is planned")
        session.awaitIdle()

        assertSame(before, session.state, "the previous plan stays")
        assertTrue(session.hasFailed)
        assertFalse(session.isBusy)
        assertNull(session.editedOverride, "the failed edit is forgotten")
        assertTrue(RollingPlanSession.PLAN_FAILED_MESSAGE.startsWith("Couldn't plan this table."))

        failing.set(false)
        session.submit(restart())
        session.awaitIdle()
        assertFalse(session.hasFailed, "the next plan that succeeds clears the error")
        assertNotNull(session.state)
        consumer.cancel()
    }

    @Test
    fun aCancellationInsideTheComputationEndsTheLoopAndStillReturnsTheCounter() = runBlocking {
        val session = RollingPlanSession(Dispatchers.Default) { _, _, _ -> throw CancellationException("cancelled") }
        val consumer = launch { session.run() }
        session.submit(restart())
        withTimeout(TIMEOUT_MILLIS) { consumer.join() }
        assertTrue(consumer.isCancelled, "a cancellation is not swallowed")
        assertFalse(session.isBusy)
        assertFalse(session.hasFailed)
    }

    @Test
    fun editThenPrevThenNextThenResetStepRestoresThePlannersPick() = runBlocking {
        val session = RollingPlanSession()
        val consumer = launch { session.run() }
        // The sample layout with the 9 moved 4 cm toward the y = 0 rail. There the planner's second shot (the 2 into
        // the foot-left pocket) is the same whether it is planned with the first shot or again on its own, so a reset
        // has one pick to come back to.
        val layout = scenario.layout.copy(
            balls = scenario.layout.balls.map { if (it.number == 9) it.copy(position = it.position + Vec2(0.0, -0.04)) else it },
        )
        session.submit(restart(layout = layout, horizon = 2))
        session.awaitIdle()
        session.submit(PlanCommand.Advance)
        session.awaitIdle()
        val atSecond = assertNotNull(session.state)
        assertEquals(1, atSecond.focusIndex)
        val natural = assertNotNull(atSecond.focusStep)

        session.submit(PlanCommand.Edit(speedEdit(atSecond)))
        session.awaitIdle()
        assertTrue(assertNotNull(session.state).showsFocusEdit)
        assertNotNull(session.editedOverride)

        session.submit(PlanCommand.Back)
        session.awaitIdle()
        session.submit(PlanCommand.Advance)
        session.awaitIdle()
        val back = assertNotNull(session.state)
        assertEquals(1, back.focusIndex, "back at the second shot")
        assertTrue(back.isEditStateConsistent)
        assertEquals(back.showsFocusEdit, session.editedOverride != null, "the controls agree with the planner")

        session.resetFocusedStep()
        session.awaitIdle()
        val reset = assertNotNull(session.state)
        assertFalse(reset.isFocusEdited)
        assertNull(session.editedOverride)
        val pick = assertNotNull(reset.focusStep)
        assertEquals(natural.targetBall.number, pick.targetBall.number)
        assertEquals(natural.pocketId, pick.pocketId)
        assertEquals(natural.recommendedTip, pick.recommendedTip)
        assertEquals(natural.recommendedSpeedUnits, pick.recommendedSpeedUnits)
        assertSame(pick, reset.defaultFocusStep)
        consumer.cancel()
    }

    /** A table, its rules and a horizon where the plan shows a second shot that a fresh search of that focus would not pick. */
    private class TiedTable(val layout: TableLayout, val rules: GameRulesState, val horizon: Int)

    /**
     * A table at whose second shot what the plan shows differs from what a fresh search of that focus picks (the strokes
     * are near-tied), so a reset that planned again would show another shot.
     */
    private fun tableWhereAFreshPlanPicksAnother(): TiedTable {
        val tables = SampleLayouts.all.map { it.layout to it.rulesState } + (nineBallRackLayout() to nineBallRackRules)
        for ((layout, rules) in tables) for (horizon in listOf(2, 3, 4)) {
            val first = RollingRunoutPlanner.start(layout, rules, profile, horizon)
            val second = RollingRunoutPlanner.acceptAndAdvance(first)
            val shown = second.focusStep ?: continue
            if (second.refusalReason != null || second.window?.steps?.size != horizon) continue
            val fresh = MultiShotPlanner.planRunout(second.focusLayout, second.focusRules, profile, horizon).first().steps.first()
            val same = fresh.targetBall.number == shown.targetBall.number && fresh.pocketId == shown.pocketId &&
                fresh.recommendedTip == shown.recommendedTip && fresh.recommendedSpeedUnits == shown.recommendedSpeedUnits
            if (!same) return TiedTable(layout, rules, horizon)
        }
        fail("No table has a second shot that a fresh search would pick differently; refresh the fixture")
    }

    private fun assertShownAgain(shown: RollingPlanState, session: RollingPlanSession, shownEstimate: RunoutEstimate?, where: String) {
        val reset = assertNotNull(session.state, where)
        val before = assertNotNull(shown.focusStep)
        val after = assertNotNull(reset.focusStep, where)
        assertEquals(before.targetBall.number, after.targetBall.number, "$where: ball")
        assertEquals(before.pocketId, after.pocketId, "$where: pocket")
        assertEquals(before.recommendedTip, after.recommendedTip, "$where: tip")
        assertEquals(before.recommendedSpeedUnits, after.recommendedSpeedUnits, "$where: speed")
        assertEquals(shown.window, reset.window, "$where: window")
        assertFalse(reset.isFocusEdited, where)
        assertNull(session.editedOverride, where)
        assertTrue(reset.editOrigins.isEmpty(), where)
        assertEquals(shownEstimate, session.runoutEstimate, "$where: the estimate of the window on screen")
    }

    @Test
    fun resetStepBringsBackTheShownStepWindowAndEstimateWhereAFreshPlanWouldPickAnotherStroke() = runBlocking {
        val tied = tableWhereAFreshPlanPicksAnother()
        val session = RollingPlanSession()
        val consumer = launch { session.run() }
        try {
            session.submit(restart(layout = tied.layout, rules = tied.rules, horizon = tied.horizon))
            session.awaitIdle()
            session.submit(PlanCommand.Advance)
            session.awaitIdle()
            val shown = assertNotNull(session.state)
            val shownEstimate = assertNotNull(session.runoutEstimate)

            session.submit(PlanCommand.Edit(speedEdit(shown)))
            session.awaitIdle()
            assertTrue(assertNotNull(session.state).showsFocusEdit)
            assertNotEquals(shownEstimate, session.runoutEstimate, "The edit changes the estimate")

            session.resetFocusedStep()
            session.awaitIdle()

            assertShownAgain(shown, session, shownEstimate, "after Reset step")
        } finally {
            consumer.cancel()
        }
    }

    @Test
    fun editThenPrevThenNextThenResetStepBringsBackTheShownStepWhereAFreshPlanWouldPickAnotherStroke() = runBlocking {
        val tied = tableWhereAFreshPlanPicksAnother()
        val session = RollingPlanSession()
        val consumer = launch { session.run() }
        try {
            session.submit(restart(layout = tied.layout, rules = tied.rules, horizon = tied.horizon))
            session.awaitIdle()
            session.submit(PlanCommand.Advance)
            session.awaitIdle()
            val shown = assertNotNull(session.state)
            val shownEstimate = assertNotNull(session.runoutEstimate)

            session.submit(PlanCommand.Edit(speedEdit(shown)))
            session.awaitIdle()
            session.submit(PlanCommand.Back)
            session.awaitIdle()
            session.submit(PlanCommand.Advance)
            session.awaitIdle()
            assertTrue(assertNotNull(session.state).showsFocusEdit, "The edit survives Prev and Next")

            session.resetFocusedStep()
            session.awaitIdle()

            assertShownAgain(shown, session, shownEstimate, "after Prev, Next and Reset step")
        } finally {
            consumer.cancel()
        }
    }

    @Test
    fun editThenNextThenPrevThenResetStepBringsBackTheShownStepWhereAFreshPlanWouldPickAnotherStroke() = runBlocking {
        val tied = tableWhereAFreshPlanPicksAnother()
        val session = RollingPlanSession()
        val consumer = launch { session.run() }
        try {
            session.submit(restart(layout = tied.layout, rules = tied.rules, horizon = tied.horizon))
            session.awaitIdle()
            session.submit(PlanCommand.Advance)
            session.awaitIdle()
            val shown = assertNotNull(session.state)
            val shownEstimate = assertNotNull(session.runoutEstimate)

            // An edit that can be accepted, so that Next really moves on.
            val acceptable = listOf(7.0, 3.0, 5.0, 4.0, 6.0, 2.0).map { StepOverride(speedUnits = it) }
                .first { RollingRunoutPlanner.setOverride(shown, it).canAdvance }
            session.submit(PlanCommand.Edit(acceptable))
            session.awaitIdle()
            session.submit(PlanCommand.Advance)
            session.awaitIdle()
            assertEquals(shown.focusIndex + 1, assertNotNull(session.state).focusIndex, "The edited shot was accepted")
            session.submit(PlanCommand.Back)
            session.awaitIdle()
            val reopened = assertNotNull(session.state)
            assertEquals(shown.focusIndex, reopened.focusIndex, "Back at the edited shot")
            assertTrue(reopened.showsFocusEdit, "The edit comes back with Prev")

            session.resetFocusedStep()
            session.awaitIdle()

            assertShownAgain(shown, session, shownEstimate, "after Next, Prev and Reset step")
        } finally {
            consumer.cancel()
        }
    }

    @Test
    fun aRestartDropsTheKeptStepSoAResetNeverBringsBackTheOldTablesWindow() = runBlocking {
        val tied = tableWhereAFreshPlanPicksAnother()
        val session = RollingPlanSession()
        val consumer = launch { session.run() }
        try {
            session.submit(restart(layout = tied.layout, rules = tied.rules, horizon = tied.horizon))
            session.awaitIdle()
            session.submit(PlanCommand.Advance)
            session.awaitIdle()
            session.submit(PlanCommand.Edit(speedEdit(assertNotNull(session.state))))
            session.awaitIdle()
            assertTrue(assertNotNull(session.state).editOrigins.isNotEmpty())

            val moved = tied.layout.copy(
                balls = tied.layout.balls.map { if (it.number == 0) it.copy(position = it.position + Vec2(0.0, 0.05)) else it },
            )
            session.submit(restart(layout = moved, rules = tied.rules, horizon = tied.horizon))
            session.awaitIdle()

            val restarted = assertNotNull(session.state)
            assertEquals(moved, restarted.baseLayout)
            assertTrue(restarted.editOrigins.isEmpty())
            assertTrue(restarted.userEditedStepNumbers.isEmpty())

            session.submit(PlanCommand.Edit(speedEdit(restarted)))
            session.awaitIdle()
            session.resetFocusedStep()
            session.awaitIdle()
            assertEquals(restarted.window, assertNotNull(session.state).window, "The new table's own plan")
        } finally {
            consumer.cancel()
        }
    }

    @Test
    fun aRestartStopsTheSearchInProgressAndTheNewTableIsPlanned() = runBlocking {
        val heavy = openEightBallTable()
        val heavyRules = GameRulesState(GameType.EIGHT_BALL, EightBallGroup.OPEN)
        val started = CompletableDeferred<Unit>()
        val tripAt = AtomicLong(0L)
        val returnedAt = AtomicLong(0L)
        val session = RollingPlanSession(Dispatchers.Default) { state, command, stop ->
            if (command is PlanCommand.Restart && command.layout == heavy) {
                started.complete(Unit)
                Thread.sleep(100) // time for the newer restart below to be submitted
                val result = applyPlanCommand(state, command) {
                    stop().also { if (it) tripAt.compareAndSet(0L, System.nanoTime()) }
                }
                returnedAt.set(System.nanoTime())
                result
            } else {
                applyPlanCommand(state, command, stop)
            }
        }
        val consumer = launch { session.run() }
        session.submit(restart(layout = heavy, rules = heavyRules, horizon = 5, deep = true))
        withTimeout(TIMEOUT_MILLIS) { started.await() }

        session.submit(restart())
        session.awaitIdle()

        assertTrue(tripAt.get() != 0L, "the stop hook of the first search turned true")
        val millisToStop = (returnedAt.get() - tripAt.get()) / 1_000_000
        assertTrue(millisToStop < 1500, "the first search gave up $millisToStop ms after the newer restart")
        assertEquals(scenario.layout, assertNotNull(session.state).baseLayout)
        assertFalse(session.hasFailed)
        consumer.cancel()
    }

    private fun fullRackRestart(layout: TableLayout = nineBallRackLayout()) =
        PlanCommand.Restart(layout, nineBallRackRules, profile, horizon = 5, deepAnalysis = false, fullRack = true)

    private suspend fun RollingPlanSession.awaitExtensionDone() = withTimeout(TIMEOUT_MILLIS) {
        while (isBusy || isExtending) delay(10)
    }

    private fun sessionWith(extend: PlanExtender) =
        RollingPlanSession(Dispatchers.Default, extend) { state, command, stop -> applyPlanCommand(state, command, stop) }

    @Test
    fun aFullRackRestartPublishesFiveStepsThenGrowsOneShotAtATimeToTheEndOfTheRack() = runBlocking {
        val inputSizes = CopyOnWriteArrayList<Int>()
        val session = sessionWith { state, stop ->
            inputSizes += assertNotNull(state.window).steps.size
            extendPlanWindow(state, stop)
        }
        val consumer = launch { session.run() }
        try {
            session.submit(fullRackRestart())
            session.awaitExtensionDone()

            val state = assertNotNull(session.state)
            assertTrue(state.fullRack)
            assertTrue(state.windowComplete, "the window reached the end of the rack")
            val finalSize = assertNotNull(state.window).steps.size
            assertTrue(finalSize > 5, "the window grew past five shots: $finalSize")
            assertEquals(5, inputSizes.first(), "the first extension step starts from the five-shot window")
            assertEquals((5 until finalSize).toList(), inputSizes.toList(), "one shot added per step")
            assertFalse(session.isExtending)
            assertFalse(session.hasFailed)
        } finally {
            consumer.cancel()
        }
    }

    @Test
    fun aBallMovedDuringAnExtensionAbandonsItAndTheNewPlanStartsAtFiveStepsAgain() = runBlocking {
        val original = nineBallRackLayout()
        val ball = original.balls.first { it.number == 3 }
        val moved = original.withBallPosition(3, ball.position.copy(y = ball.position.y + 0.03))
        val entered = CompletableDeferred<Unit>()
        val firstWasStopped = AtomicBoolean(false)
        val inputs = CopyOnWriteArrayList<Pair<TableLayout, Int>>()
        val first = AtomicBoolean(true)
        val session = sessionWith { state, stop ->
            inputs += state.baseLayout to assertNotNull(state.window).steps.size
            if (first.getAndSet(false)) {
                entered.complete(Unit)
                // A slow search: it only ends when the session tells it to stop.
                while (!stop()) Thread.sleep(5)
                firstWasStopped.set(true)
                state
            } else {
                extendPlanWindow(state, stop)
            }
        }
        val consumer = launch { session.run() }
        try {
            session.submit(fullRackRestart(original))
            withTimeout(TIMEOUT_MILLIS) { entered.await() }
            assertEquals(5, assertNotNull(session.state).window?.steps?.size, "the five-shot window is on screen at once")
            assertTrue(session.isExtending)

            session.submit(fullRackRestart(moved))
            session.awaitExtensionDone()

            assertTrue(firstWasStopped.get(), "the extension in progress was told to stop")
            val afterMove = inputs.first { it.first == moved }
            assertEquals(5, afterMove.second, "the new plan starts again at five steps")
            val state = assertNotNull(session.state)
            assertEquals(moved, state.baseLayout)
            assertTrue(state.windowComplete)
            assertTrue(assertNotNull(state.window).steps.size > 5)
        } finally {
            consumer.cancel()
        }
    }

    @Test
    fun anExtensionNeverBlocksANewerCommand() = runBlocking {
        val entered = CompletableDeferred<Unit>()
        val first = AtomicBoolean(true)
        val session = sessionWith { state, stop ->
            // The first search never finishes by itself; later ones give up at once.
            if (first.getAndSet(false)) {
                entered.complete(Unit)
                while (!stop()) Thread.sleep(5)
            }
            state
        }
        val consumer = launch { session.run() }
        try {
            session.submit(fullRackRestart())
            withTimeout(TIMEOUT_MILLIS) { entered.await() }
            assertTrue(session.isExtending)

            session.submit(PlanCommand.Advance)
            session.awaitIdle()

            val state = assertNotNull(session.state)
            assertEquals(1, state.acceptedSteps.size, "Next was applied while the rest of the rack was still being planned")
        } finally {
            consumer.cancel()
        }
    }

    @Test
    fun clearStopsAnExtensionAndNothingFromItLands() = runBlocking {
        val entered = CompletableDeferred<Unit>()
        val stopped = AtomicBoolean(false)
        val session = sessionWith { state, stop ->
            entered.complete(Unit)
            while (!stop()) Thread.sleep(5)
            stopped.set(true)
            state
        }
        val consumer = launch { session.run() }
        try {
            session.submit(fullRackRestart())
            withTimeout(TIMEOUT_MILLIS) { entered.await() }
            session.clear()
            session.awaitExtensionDone()

            withTimeout(TIMEOUT_MILLIS) { while (!stopped.get()) delay(10) }
            assertNull(session.state)
            assertFalse(session.isExtending)
        } finally {
            consumer.cancel()
        }
    }

    @Test
    fun anExtensionThatFailsKeepsTheShorterPlanAndStopsSayingItIsPlanning() = runBlocking {
        val session = sessionWith { _, _ -> throw IllegalStateException("planner failed") }
        val consumer = launch { session.run() }
        try {
            session.submit(fullRackRestart())
            session.awaitExtensionDone()

            val state = assertNotNull(session.state)
            assertEquals(5, assertNotNull(state.window).steps.size)
            assertTrue(state.windowComplete, "marked complete so the screens stop showing the planning line")
            assertFalse(session.hasFailed, "the plan on screen is a good one")
        } finally {
            consumer.cancel()
        }
    }

    @Test
    fun aPlanThatIsNotFullRackIsNeverExtended() = runBlocking {
        val calls = AtomicLong(0L)
        val session = sessionWith { state, _ ->
            calls.incrementAndGet()
            state
        }
        val consumer = launch { session.run() }
        try {
            session.submit(restart(horizon = 3))
            session.awaitIdle()
            delay(100)

            assertEquals(0L, calls.get())
            assertFalse(session.isExtending)
        } finally {
            consumer.cancel()
        }
    }

    // ---- Run-out estimate beside each published window -----------------------------------------------------------

    /** An estimate that says how many shots its window had, so that a test can tell which window it belongs to. */
    private fun estimateFor(state: RollingPlanState, value: Double = 0.42) = RunoutEstimate(
        nominal = value,
        positionAware = value,
        perStep = List(assertNotNull(state.window).steps.size) { 1.0 },
        coversWholeRack = state.windowComplete,
    )

    private fun movedBall2(): TableLayout {
        val ball = scenario.layout.balls.first { it.number == 2 }
        return scenario.layout.withBallPosition(2, ball.position.copy(y = ball.position.y + 0.05))
    }

    @Test
    fun theSessionPublishesOneEstimateForTheWindowOnScreenAndItIsThatWindowsOwn(): Unit = runBlocking {
        val seen = CopyOnWriteArrayList<RollingPlanState>()
        val session = RollingPlanSession(estimateRunout = { state, _ -> seen += state; estimateFor(state) })
        val consumer = launch { session.run() }
        try {
            assertNull(session.runoutEstimate, "nothing before the first plan")
            session.submit(restart(horizon = 2))
            session.awaitIdle()

            assertEquals(1, seen.size, "one estimate for the one window that was published")
            assertSame(session.state, seen.single(), "the estimate was worked out for the window on screen")
            val estimate = assertNotNull(session.runoutEstimate)
            assertEquals(0.42, estimate.positionAware)
            assertEquals(2, estimate.shotsCovered)
        } finally {
            consumer.cancel()
        }
    }

    @Test
    fun everyWindowOfAGrowingFullRackPlanGetsItsOwnEstimateAndTheLastIsOnScreen(): Unit = runBlocking {
        val seen = CopyOnWriteArrayList<RollingPlanState>()
        val session = RollingPlanSession(estimateRunout = { state, _ -> seen += state; estimateFor(state) })
        val consumer = launch { session.run() }
        try {
            session.submit(fullRackRestart())
            session.awaitExtensionDone()

            val sizes = seen.map { assertNotNull(it.window).steps.size }
            assertEquals(5, sizes.first(), "the five-shot window is estimated first")
            assertTrue(sizes.size > 1, "the extensions were estimated too: $sizes")
            assertEquals((5 until 5 + sizes.size).toList(), sizes, "one estimate per window, each a shot longer")
            val state = assertNotNull(session.state)
            assertSame(state, seen.last(), "the estimate on screen belongs to the last window")
            assertEquals(sizes.last(), assertNotNull(session.runoutEstimate).shotsCovered)
        } finally {
            consumer.cancel()
        }
    }

    @Test
    fun aBallMoveDropsTheEstimateAtOnceAndTheNewPlanBringsItsOwn(): Unit = runBlocking {
        val seen = CopyOnWriteArrayList<RollingPlanState>()
        val session = RollingPlanSession(estimateRunout = { state, _ -> seen += state; estimateFor(state) })
        val consumer = launch { session.run() }
        try {
            session.submit(restart())
            session.awaitIdle()
            assertNotNull(session.runoutEstimate)

            // The same table again (a restart token) keeps what is on screen.
            session.submit(restart())
            assertNotNull(session.runoutEstimate, "the same table: the estimate is still the window's")
            session.awaitIdle()

            val moved = movedBall2()
            session.submit(restart(layout = moved))
            assertNotNull(session.state, "the old plan is still the state until the new one lands")
            assertNull(session.runoutEstimate, "but its estimate is stale: the table changed")
            session.awaitIdle()

            val landed = assertNotNull(session.state)
            assertEquals(moved, landed.baseLayout)
            assertSame(landed, seen.last(), "the estimate on screen was worked out for the new window")
            assertNotNull(session.runoutEstimate)
        } finally {
            consumer.cancel()
        }
    }

    @Test
    fun anEstimateThatIsInterruptedByANewerTableIsNeverPublished(): Unit = runBlocking {
        val entered = CompletableDeferred<Unit>()
        val sawStop = AtomicBoolean(false)
        val first = AtomicBoolean(true)
        val estimated = CopyOnWriteArrayList<TableLayout>()
        val session = RollingPlanSession(
            estimateRunout = { state, stop ->
                if (first.getAndSet(false)) {
                    entered.complete(Unit)
                    // A slow estimate: it only ends when the session tells it to stop, and then returns nothing.
                    while (!stop()) Thread.sleep(5)
                    sawStop.set(true)
                    null
                } else {
                    estimated += state.baseLayout
                    estimateFor(state)
                }
            },
        )
        val consumer = launch { session.run() }
        try {
            session.submit(restart())
            withTimeout(TIMEOUT_MILLIS) { entered.await() }
            assertNull(session.state, "the plan waits for its estimate: nothing is published yet")

            val moved = movedBall2()
            session.submit(restart(layout = moved))
            session.awaitIdle()

            assertTrue(sawStop.get(), "the estimate in progress was told to stop")
            assertEquals(listOf(moved), estimated, "only the new table was estimated")
            assertEquals(moved, assertNotNull(session.state).baseLayout)
            assertNotNull(session.runoutEstimate)
            assertFalse(session.hasFailed)
        } finally {
            consumer.cancel()
        }
    }

    @Test
    fun clearDropsTheEstimateWithThePlan(): Unit = runBlocking {
        val session = RollingPlanSession(estimateRunout = { state, _ -> estimateFor(state) })
        val consumer = launch { session.run() }
        try {
            session.submit(restart())
            session.awaitIdle()
            assertNotNull(session.runoutEstimate)

            session.clear()
            assertNull(session.runoutEstimate)
            assertNull(session.state)
        } finally {
            consumer.cancel()
        }
    }

    @Test
    fun anEstimatorThatFailsLeavesThePlanOnScreenWithoutAnEstimate(): Unit = runBlocking {
        val session = RollingPlanSession(estimateRunout = { _, _ -> throw IllegalStateException("estimate failed") })
        val consumer = launch { session.run() }
        try {
            session.submit(restart())
            session.awaitIdle()

            assertNotNull(session.state, "the plan is a good one")
            assertNull(session.runoutEstimate)
            assertFalse(session.hasFailed, "the estimate is an extra: its failure is not a failed plan")
        } finally {
            consumer.cancel()
        }
    }

    @Test
    fun theRealEstimateCoversTheWindowOnScreenAndIsAProbability(): Unit = runBlocking {
        val session = RollingPlanSession()
        val consumer = launch { session.run() }
        try {
            session.submit(restart(horizon = 3))
            session.awaitIdle()

            val estimate = assertNotNull(session.runoutEstimate)
            assertTrue(estimate.positionAware in 0.0..1.0, "${estimate.positionAware}")
            assertEquals(assertNotNull(session.state).window?.steps?.size, estimate.shotsCovered)
            assertEquals(estimate.shotsCovered, estimate.perStep.size)
        } finally {
            consumer.cancel()
        }
    }

    // ---- Choosing where the cue ball stops --------------------------------------------------------------------------

    private fun restOf(step: PlannedShotStep): Vec2 = assertNotNull(step.resultingLayout?.cueBall()).position

    /** A spot 2 cm from where the planner's own stroke stops: some stroke reaches it. */
    private fun reachableSpot(state: RollingPlanState): Vec2 = restOf(assertNotNull(state.focusStep)) + Vec2(0.02, 0.0)

    private val unreachableSpot = Vec2(12.0, 9.0)

    private fun sessionWithSolver(solve: StopSolver) = RollingPlanSession(Dispatchers.Default, solveStop = solve)

    /** A solver whose first search only ends when the session tells it to stop; later searches are the real one. */
    private class FirstSearchHangs {
        val entered = CompletableDeferred<Unit>()
        val wasStopped = AtomicBoolean(false)
        val targets = CopyOnWriteArrayList<Vec2>()
        private val first = AtomicBoolean(true)

        val solver: StopSolver = { layout, rules, player, step, target, stop ->
            targets += target
            if (first.getAndSet(false)) {
                entered.complete(Unit)
                while (!stop()) Thread.sleep(5)
                wasStopped.set(true)
                RestTargetResult(emptyList(), reachable = false, stopped = true)
            } else {
                solveChosenStop(layout, rules, player, step, target, stop)
            }
        }
    }

    /** The real best stroke for the focus, a second way that reaches the spot and a third that does not. */
    private val threeWays: StopSolver = { layout, rules, player, step, target, stop ->
        val best = solveChosenStop(layout, rules, player, step, target, stop).candidates.first()
        RestTargetResult(
            listOf(
                best.copy(missMeters = 0.01),
                best.copy(speedUnits = best.speedUnits + 0.5, missMeters = 0.05),
                best.copy(speedUnits = best.speedUnits + 1.0, missMeters = 0.25),
            ),
            reachable = true,
        )
    }

    @Test
    fun aSpotAStrokeReachesIsAppliedAndResetStepBringsBackThePlannersOwnStep() = runBlocking {
        val session = RollingPlanSession()
        val consumer = launch { session.run() }
        try {
            session.submit(restart(horizon = 3))
            session.awaitIdle()
            val natural = assertNotNull(session.state)
            val naturalEstimate = assertNotNull(session.runoutEstimate)
            assertNull(session.chosenStop)

            session.chooseStop(reachableSpot(natural))
            assertTrue(session.isChoosingStop)
            session.awaitIdle()

            assertFalse(session.isChoosingStop)
            val result = assertNotNull(session.chosenStop)
            assertEquals(ChosenStopOutcome.APPLIED, result.outcome)
            val state = assertNotNull(session.state)
            assertTrue(state.showsFocusEdit)
            assertEquals(state.focusOverride, session.editedOverride)
            assertEquals(assertNotNull(result.applied).speedUnits, assertNotNull(state.focusStep).recommendedSpeedUnits)
            assertNotNull(session.runoutEstimate, "the window on screen has its own estimate")

            session.resetFocusedStep()
            assertNull(session.chosenStop, "the result goes at once when Reset is asked for")
            session.awaitIdle()

            val reset = assertNotNull(session.state)
            assertFalse(reset.isFocusEdited)
            assertNull(session.chosenStop)
            assertEquals(natural.focusStep, reset.focusStep, "the planner's own step")
            assertEquals(natural.window, reset.window)
            assertEquals(naturalEstimate, session.runoutEstimate)
        } finally {
            consumer.cancel()
        }
    }

    @Test
    fun aSpotNoStrokeReachesLeavesThePlanTheEstimateAndNextAsTheyWere() = runBlocking {
        val session = RollingPlanSession()
        val consumer = launch { session.run() }
        try {
            session.submit(restart(horizon = 2))
            session.awaitIdle()
            val before = assertNotNull(session.state)
            val estimate = assertNotNull(session.runoutEstimate)
            val ranked = session.rankedShots

            session.chooseStop(unreachableSpot)
            session.awaitIdle()

            assertSame(before, session.state, "the plan is the one that was on screen")
            assertSame(estimate, session.runoutEstimate)
            assertSame(ranked, session.rankedShots)
            assertNull(session.editedOverride, "no edit")
            assertFalse(assertNotNull(session.state).isFocusEdited)
            val result = assertNotNull(session.chosenStop)
            assertEquals(ChosenStopOutcome.NOT_REACHED, result.outcome)
            assertNotNull(result.closest)

            session.submit(PlanCommand.Advance)
            session.awaitIdle()
            val advanced = assertNotNull(session.state)
            assertEquals(listOf(assertNotNull(before.focusStep)), advanced.acceptedSteps, "Next plays the unchanged plan")
            assertNull(session.chosenStop, "the hint goes with the step")
            assertFalse(session.hasFailed)
        } finally {
            consumer.cancel()
        }
    }

    @Test
    fun aSearchThatFailsLeavesThePlanAndSaysSoWithoutFailingThePlan() = runBlocking {
        val session = sessionWithSolver { _, _, _, _, _, _ -> throw IllegalStateException("search failed") }
        val consumer = launch { session.run() }
        try {
            session.submit(restart())
            session.awaitIdle()
            val before = assertNotNull(session.state)

            session.chooseStop(reachableSpot(before))
            session.awaitIdle()

            assertSame(before, session.state)
            assertEquals(ChosenStopOutcome.FAILED, assertNotNull(session.chosenStop).outcome)
            assertFalse(session.hasFailed, "the plan on screen is a good one")
            assertFalse(session.isBusy)
        } finally {
            consumer.cancel()
        }
    }

    @Test
    fun twoQuickSpotsSearchOnlyTheLastOne() = runBlocking {
        val targets = CopyOnWriteArrayList<Vec2>()
        val session = sessionWithSolver { layout, rules, player, step, target, stop ->
            targets += target
            solveChosenStop(layout, rules, player, step, target, stop)
        }
        val consumer = launch { session.run() }
        try {
            session.submit(restart())
            session.awaitIdle()
            val before = assertNotNull(session.state)
            val first = reachableSpot(before) + Vec2(0.0, 0.03)
            val last = reachableSpot(before)

            session.chooseStop(first)
            session.chooseStop(last)
            session.awaitIdle()

            assertEquals(listOf(last), targets.toList(), "only the last spot was searched")
            assertEquals(last, assertNotNull(session.chosenStop).target)
            assertFalse(session.isChoosingStop)
        } finally {
            consumer.cancel()
        }
    }

    @Test
    fun aNewerSpotStopsTheSearchInProgressAndOnlyTheNewerOneLands() = runBlocking {
        val hangs = FirstSearchHangs()
        val session = sessionWithSolver(hangs.solver)
        val consumer = launch { session.run() }
        try {
            session.submit(restart())
            session.awaitIdle()
            val before = assertNotNull(session.state)
            val first = reachableSpot(before) + Vec2(0.0, 0.03)
            val second = reachableSpot(before)

            session.chooseStop(first)
            withTimeout(TIMEOUT_MILLIS) { hangs.entered.await() }
            assertTrue(session.isChoosingStop)
            assertNull(session.chosenStop, "nothing has landed yet")
            session.chooseStop(second)
            session.awaitIdle()

            assertTrue(hangs.wasStopped.get(), "the first search was told to stop")
            assertEquals(listOf(first, second), hangs.targets.toList())
            assertEquals(second, assertNotNull(session.chosenStop).target, "only the newer spot's result landed")
            assertFalse(session.isChoosingStop)
            assertFalse(session.hasFailed)
        } finally {
            consumer.cancel()
        }
    }

    @Test
    fun anEditAskedForWhileASpotIsSearchedStopsItAndTheEditWins() = runBlocking {
        val hangs = FirstSearchHangs()
        val session = sessionWithSolver(hangs.solver)
        val consumer = launch { session.run() }
        try {
            session.submit(restart())
            session.awaitIdle()
            val before = assertNotNull(session.state)

            session.chooseStop(reachableSpot(before))
            withTimeout(TIMEOUT_MILLIS) { hangs.entered.await() }
            val edit = speedEdit(before)
            session.submit(PlanCommand.Edit(edit))
            session.awaitIdle()

            assertTrue(hangs.wasStopped.get(), "the search was told to stop")
            assertNull(session.chosenStop, "the spot's stroke never applied")
            val state = assertNotNull(session.state)
            assertEquals(edit.speedUnits, assertNotNull(state.focusStep).recommendedSpeedUnits)
            assertTrue(state.isFocusEdited)
        } finally {
            consumer.cancel()
        }
    }

    @Test
    fun aSpotChosenWhileARestartIsPendingIsNeverApplied() = runBlocking {
        val searched = CopyOnWriteArrayList<Vec2>()
        val session = sessionWithSolver { layout, rules, player, step, target, stop ->
            searched += target
            solveChosenStop(layout, rules, player, step, target, stop)
        }
        val consumer = launch { session.run() }
        try {
            session.submit(restart())
            session.awaitIdle()
            val old = assertNotNull(session.state)
            session.chooseStop(reachableSpot(old))
            session.awaitIdle()
            assertNotNull(session.chosenStop)
            searched.clear()

            val moved = movedBall2()
            session.submit(restart(layout = moved))
            assertNull(session.chosenStop, "a restart drops the result at once")
            session.chooseStop(reachableSpot(old))
            session.pickCandidate(1)
            assertFalse(session.isChoosingStop, "the spot was not queued")
            session.awaitIdle()

            assertTrue(searched.isEmpty(), "no search ran for the old table")
            val landed = assertNotNull(session.state)
            assertEquals(moved, landed.baseLayout)
            assertFalse(landed.isFocusEdited, "the new table's plan is the planner's own")
            assertNull(session.chosenStop)
        } finally {
            consumer.cancel()
        }
    }

    @Test
    fun aRestartSubmittedWhileASpotIsSearchedStopsItAndNothingOfItLands() = runBlocking {
        val hangs = FirstSearchHangs()
        val session = sessionWithSolver(hangs.solver)
        val consumer = launch { session.run() }
        try {
            session.submit(restart())
            session.awaitIdle()
            val before = assertNotNull(session.state)

            session.chooseStop(reachableSpot(before))
            withTimeout(TIMEOUT_MILLIS) { hangs.entered.await() }
            val moved = movedBall2()
            session.submit(restart(layout = moved))
            session.awaitIdle()

            assertTrue(hangs.wasStopped.get(), "the search for the old table was told to stop")
            assertEquals(1, hangs.targets.size, "and nothing was searched for the new one")
            val landed = assertNotNull(session.state)
            assertEquals(moved, landed.baseLayout)
            assertFalse(landed.isFocusEdited)
            assertNull(session.chosenStop)
            assertFalse(session.isChoosingStop)
        } finally {
            consumer.cancel()
        }
    }

    @Test
    fun aSpotChosenWhileAFullRackWindowGrowsStopsTheGrowthAndAppliesToTheWindowOnScreen() = runBlocking {
        val entered = CompletableDeferred<Unit>()
        val extensionStopped = AtomicBoolean(false)
        val first = AtomicBoolean(true)
        val session = sessionWith { state, stop ->
            // The first extension never finishes by itself; later ones give up at once.
            if (first.getAndSet(false)) {
                entered.complete(Unit)
                while (!stop()) Thread.sleep(5)
                extensionStopped.set(true)
            }
            state
        }
        val consumer = launch { session.run() }
        try {
            session.submit(fullRackRestart())
            withTimeout(TIMEOUT_MILLIS) { entered.await() }
            assertTrue(session.isExtending)
            val growing = assertNotNull(session.state)
            assertEquals(5, assertNotNull(growing.window).steps.size, "the five-shot window is on screen")

            session.chooseStop(reachableSpot(growing))
            session.awaitExtensionDone()

            assertTrue(extensionStopped.get(), "the extension in progress was told to stop")
            val result = assertNotNull(session.chosenStop)
            assertEquals(ChosenStopOutcome.APPLIED, result.outcome)
            val state = assertNotNull(session.state)
            assertTrue(state.fullRack)
            assertTrue(state.isFocusEdited)
            assertEquals(assertNotNull(result.applied).speedUnits, assertNotNull(state.focusStep).recommendedSpeedUnits)
            assertEquals(growing.baseLayout, state.baseLayout)
            assertFalse(session.isExtending)
        } finally {
            consumer.cancel()
        }
    }

    @Test
    fun pickingAnotherWayAppliesItAndAPickThatCannotApplyChangesNothing() = runBlocking {
        val session = sessionWithSolver(threeWays)
        val consumer = launch { session.run() }
        try {
            session.submit(restart(horizon = 3))
            session.awaitIdle()
            session.chooseStop(reachableSpot(assertNotNull(session.state)))
            session.awaitIdle()
            val first = assertNotNull(session.chosenStop)
            assertEquals(0, first.appliedIndex)
            assertEquals(listOf(0, 1), first.reachableIndices)
            val before = assertNotNull(session.state)

            for (index in listOf(-1, 0, 2, 3, 99)) {
                session.pickCandidate(index)
                assertFalse(session.isBusy, "pick $index queued nothing")
            }
            // A pick that gets to the queue anyway is refused when it runs: that way does not reach the spot.
            session.submit(PlanCommand.PickStop(2, first.target))
            session.awaitIdle()
            assertSame(before, session.state)
            assertEquals(first, session.chosenStop)

            session.pickCandidate(1)
            session.awaitIdle()

            val second = assertNotNull(session.chosenStop)
            assertEquals(1, second.appliedIndex)
            assertEquals(first.candidates, second.candidates)
            val state = assertNotNull(session.state)
            assertEquals(first.candidates[1].speedUnits, assertNotNull(state.focusStep).recommendedSpeedUnits)
            assertTrue(state.isFocusEdited)
        } finally {
            consumer.cancel()
        }
    }

    @Test
    fun aPickMadeFromAnOlderSpotsResultIsIgnoredOnceANewerSpotHasLanded() = runBlocking {
        val session = sessionWithSolver(threeWays)
        val consumer = launch { session.run() }
        try {
            session.submit(restart(horizon = 2))
            session.awaitIdle()
            val spot = reachableSpot(assertNotNull(session.state))
            session.chooseStop(spot)
            session.awaitIdle()
            val older = assertNotNull(session.chosenStop)

            val newer = spot + Vec2(0.0, 0.04)
            session.chooseStop(newer)
            session.submit(PlanCommand.PickStop(1, older.target))
            session.awaitIdle()

            val result = assertNotNull(session.chosenStop)
            assertEquals(newer, result.target)
            assertEquals(0, result.appliedIndex, "the pick from the older spot was not applied")
        } finally {
            consumer.cancel()
        }
    }

    @Test
    fun theResultSurvivesPrevThenNextWhileTheEditIsKeptAndResetStepClearsIt() = runBlocking {
        val tied = tableWhereAFreshPlanPicksAnother()
        val session = RollingPlanSession()
        val consumer = launch { session.run() }
        try {
            session.submit(restart(layout = tied.layout, rules = tied.rules, horizon = tied.horizon))
            session.awaitIdle()
            session.submit(PlanCommand.Advance)
            session.awaitIdle()
            val shown = assertNotNull(session.state)
            val shownEstimate = assertNotNull(session.runoutEstimate)

            session.chooseStop(reachableSpot(shown))
            session.awaitIdle()
            val chosen = assertNotNull(session.chosenStop)
            assertEquals(ChosenStopOutcome.APPLIED, chosen.outcome)
            assertEquals(shown.focusIndex + 1, chosen.stepNumber)

            session.submit(PlanCommand.Back)
            session.awaitIdle()
            assertNull(session.chosenStop, "the step before has no result of its own")
            session.submit(PlanCommand.Advance)
            session.awaitIdle()
            assertEquals(chosen, session.chosenStop, "back on the edited step, its result is back")
            assertTrue(assertNotNull(session.state).showsFocusEdit)

            session.resetFocusedStep()
            session.awaitIdle()
            assertNull(session.chosenStop)
            assertShownAgain(shown, session, shownEstimate, "after Prev, Next and Reset step")
        } finally {
            consumer.cancel()
        }
    }

    @Test
    fun nextStartsTheFollowingWindowFromTheChosenStop() = runBlocking {
        val session = RollingPlanSession()
        val consumer = launch { session.run() }
        try {
            session.submit(restart(horizon = 3))
            session.awaitIdle()
            session.chooseStop(reachableSpot(assertNotNull(session.state)))
            session.awaitIdle()
            val applied = assertNotNull(assertNotNull(session.chosenStop).applied)
            assertTrue(assertNotNull(session.state).canAdvance)

            session.submit(PlanCommand.Advance)
            session.awaitIdle()

            val state = assertNotNull(session.state)
            assertEquals(1, state.acceptedSteps.size)
            assertEquals(applied.speedUnits, state.acceptedSteps.single().recommendedSpeedUnits)
            val cue = assertNotNull(state.focusLayout.cueBall()).position
            assertTrue(applied.achievedRest.distanceTo(cue) < 1e-6, "the next table has the cue ball where the stroke stops")
        } finally {
            consumer.cancel()
        }
    }

    @Test
    fun cancellingTheCoroutineThatRunsTheSessionStopsASearchInProgressAndNothingLands() = runBlocking {
        val started = CompletableDeferred<Unit>()
        val finished = CompletableDeferred<Unit>()
        val stoppedByPoll = AtomicBoolean(false)
        val session = RollingPlanSession(Dispatchers.Default) { state, command, stop ->
            started.complete(Unit)
            val deadline = System.nanoTime() + SEARCH_GIVE_UP_NANOS
            try {
                while (!stop() && System.nanoTime() < deadline) Thread.sleep(5)
                stoppedByPoll.set(stop())
                // A complete plan on the way out: it must still not be published.
                applyPlanCommand(state, command) { false }
            } finally {
                finished.complete(Unit)
            }
        }
        val consumer = launch { session.run() }
        session.submit(restart())
        withTimeout(TIMEOUT_MILLIS) { started.await() }

        consumer.cancel()
        withTimeout(PROMPT_STOP_MILLIS) { finished.await() }
        delay(100)

        assertTrue(stoppedByPoll.get(), "the search saw the stop request instead of running to its end")
        assertNull(session.state, "the abandoned plan did not land")
        assertTrue(session.rankedShots.isEmpty())
        assertNull(session.runoutEstimate)
    }

    @Test
    fun cancellingTheCoroutineThatRunsTheSessionStopsAnExtensionInProgressAndKeepsThePublishedWindow() = runBlocking {
        val entered = CompletableDeferred<Unit>()
        val finished = CompletableDeferred<Unit>()
        val stoppedByPoll = AtomicBoolean(false)
        val session = sessionWith { state, stop ->
            entered.complete(Unit)
            val deadline = System.nanoTime() + SEARCH_GIVE_UP_NANOS
            while (!stop() && System.nanoTime() < deadline) Thread.sleep(5)
            stoppedByPoll.set(stop())
            finished.complete(Unit)
            state.copy(windowComplete = true)
        }
        val consumer = launch { session.run() }
        session.submit(fullRackRestart())
        withTimeout(TIMEOUT_MILLIS) { entered.await() }
        val published = assertNotNull(session.state)

        consumer.cancel()
        withTimeout(PROMPT_STOP_MILLIS) { finished.await() }
        delay(100)

        assertTrue(stoppedByPoll.get(), "the extension saw the stop request instead of running to its end")
        assertSame(published, session.state, "nothing from the cancelled extension was published")
        assertFalse(session.isExtending)
    }

    @Test
    fun aNewSessionPlansNormallyAfterAnotherOneWasCancelledMidSearch() = runBlocking {
        val started = CompletableDeferred<Unit>()
        val cancelledSession = RollingPlanSession(Dispatchers.Default) { state, command, stop ->
            started.complete(Unit)
            val deadline = System.nanoTime() + SEARCH_GIVE_UP_NANOS
            while (!stop() && System.nanoTime() < deadline) Thread.sleep(5)
            applyPlanCommand(state, command, stop)
        }
        val firstConsumer = launch { cancelledSession.run() }
        cancelledSession.submit(restart())
        withTimeout(TIMEOUT_MILLIS) { started.await() }
        firstConsumer.cancel()

        val session = RollingPlanSession()
        val consumer = launch { session.run() }
        try {
            session.submit(restart())
            session.awaitIdle()

            assertNotNull(session.state, "the new session planned")
            assertTrue(session.rankedShots.isNotEmpty())
            assertFalse(session.hasFailed)
        } finally {
            consumer.cancel()
        }
    }

    /** A spot [inset] metres from the mouth of [pocket], toward the middle of the table. */
    private fun nearPocket(table: TableSpec, pocket: PocketId, inset: Double = 0.18): Vec2 {
        val mouth = table.pocketById(pocket).mouthCenter
        val centre = Vec2(table.lengthMeters / 2.0, table.widthMeters / 2.0)
        return mouth + (centre - mouth).normalized() * inset
    }

    @Test
    fun anEditPinnedToTheSecondOfTwoBallsWithOneNumberKeepsThatBallThroughStrokeEditsAndANewHorizon() = runBlocking {
        val table = TableSpec.nineFootPool()
        val r = table.ballRadiusMeters
        val twins = TableLayout(
            table,
            listOf(
                Ball(0, Vec2(1.27, 0.635), r),
                Ball(3, nearPocket(table, PocketId.FOOT_LEFT), r),
                Ball(3, nearPocket(table, PocketId.HEAD_RIGHT), r, id = 103),
                Ball(8, nearPocket(table, PocketId.SIDE_LEFT, 0.25), r),
            ),
        )
        val session = RollingPlanSession()
        val consumer = launch { session.run() }
        try {
            session.submit(restart(layout = twins, rules = GameRulesState(GameType.EIGHT_BALL, EightBallGroup.SOLIDS)))
            session.awaitIdle()
            val pin = StepOverride(targetBallNumber = 3, targetBallId = 103)

            session.submit(PlanCommand.Edit(pin))
            session.awaitIdle()
            assertEquals(103, assertNotNull(assertNotNull(session.state).focusStep).targetBall.id)

            // A stroke edit starts from the pinned ball, not from the planner's pick.
            session.edit { it.copy(speedUnits = 3.0) }
            session.awaitIdle()
            val slowed = assertNotNull(session.state)
            assertEquals(103, assertNotNull(slowed.focusStep).targetBall.id)
            assertEquals(103, slowed.focusOverride?.targetBallId)
            assertEquals(3.0, slowed.focusOverride?.speedUnits)

            // Showing more shots plans again from the same pin.
            session.submit(PlanCommand.Horizon(horizon = 3, deepAnalysis = false))
            session.awaitIdle()
            val longer = assertNotNull(session.state)
            assertEquals(103, assertNotNull(longer.focusStep).targetBall.id)
            assertEquals(103, longer.focusOverride?.targetBallId)
        } finally {
            consumer.cancel()
        }
    }

    /** Fifteen balls and the cue ball spread over a 9 ft table, nothing touching: plenty of pots to search. */
    private fun openEightBallTable(): TableLayout {
        val table = TableSpec.nineFootPool()
        val xs = listOf(0.8, 1.2, 1.6, 2.0, 2.3)
        val ys = listOf(0.30, 0.635, 0.97)
        val balls = mutableListOf(Ball(0, Vec2(0.35, 0.635), table.ballRadiusMeters))
        var number = 1
        for (y in ys) for (x in xs) {
            balls += Ball(number++, Vec2(x, y), table.ballRadiusMeters)
        }
        return TableLayout(table, balls)
    }

    private companion object {
        const val TIMEOUT_MILLIS = 120_000L
        const val PROMPT_STOP_MILLIS = 5_000L
        const val SEARCH_GIVE_UP_NANOS = 30_000_000_000L
    }
}
