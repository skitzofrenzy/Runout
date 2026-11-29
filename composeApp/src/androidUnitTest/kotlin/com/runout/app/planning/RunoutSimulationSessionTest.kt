package com.runout.app.planning

import com.runout.engine.math.Vec2
import com.runout.engine.model.Ball
import com.runout.engine.model.GameRulesState
import com.runout.engine.model.GameType
import com.runout.engine.model.PlayerProfile
import com.runout.engine.model.TableLayout
import com.runout.engine.model.TableSpec
import com.runout.engine.planner.RunoutOdds
import com.runout.engine.planner.SimulatedRunout
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.atomic.AtomicInteger
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout

/**
 * The simulated run-out rate: four ranges in parallel, progress that adds up, a result that equals the serial one, and
 * a cancel that stops every range. The test body is the "main thread"; the ranges play on [Dispatchers.Default].
 */
class RunoutSimulationSessionTest {
    private suspend fun RunoutSimulationSession.awaitState(what: String, done: (RunoutSimulationState) -> Boolean) =
        withTimeout(TIMEOUT_MILLIS) {
            while (!done(state)) delay(5)
        }.also { assertTrue(done(state), what) }

    /** A rack of two object balls and the cue ball: a trial is a shot or two, so 8 racks play in about a second. */
    private fun tinyRack(): Triple<TableLayout, GameRulesState, PlayerProfile> {
        val table = TableSpec.nineFootPool()
        val balls = listOf(
            Ball(0, Vec2(0.60, 0.63), table.ballRadiusMeters),
            Ball(1, Vec2(1.40, 0.90), table.ballRadiusMeters),
            Ball(9, Vec2(2.00, 0.50), table.ballRadiusMeters),
        )
        return Triple(TableLayout(table, balls), GameRulesState(GameType.NINE_BALL), PlayerProfile())
    }

    @Test
    fun theRangesPlayInParallelProgressAddsUpAndTheResultIsTheSumOfTheRanges(): Unit = runBlocking {
        val session = RunoutSimulationSession(Dispatchers.IO, trials = 8, ranges = 4)
        val release = CountDownLatch(1)
        val rangesSeen = CopyOnWriteArrayList<Pair<Int, Int>>()
        session.start(this) { from, to, _, onProgress ->
            rangesSeen += from to to
            // One rack finished, then wait: all four ranges are running at the same time or this never gets past 4.
            onProgress(1)
            release.await()
            onProgress(to - from)
            SimulatedRunout(
                successes = to - from - 1,
                trialsRun = to - from,
                failureShotHistogram = listOf(0, 0, 1),
                stopped = false,
            )
        }
        assertIs<RunoutSimulationState.Running>(session.state)

        session.awaitState("one rack of every range is done") { (it as? RunoutSimulationState.Running)?.done == 4 }
        assertEquals(RunoutSimulationState.Running(done = 4, total = 8), session.state)
        assertEquals(0.5f, (session.state as RunoutSimulationState.Running).fraction)

        release.countDown()
        session.awaitState("the simulation finished") { it is RunoutSimulationState.Finished }
        val result = (session.state as RunoutSimulationState.Finished).result
        assertEquals(8, result.trialsRun)
        assertEquals(4, result.successes, "one failure in each of the four ranges")
        assertEquals(listOf(0, 0, 4), result.failureShotHistogram)
        assertEquals(listOf(0 to 2, 2 to 4, 4 to 6, 6 to 8), rangesSeen.sortedBy { it.first }, "four ranges that tile the trials")
    }

    @Test
    fun cancelStopsEveryRangeAndNothingIsPublishedAfterIt(): Unit = runBlocking {
        val session = RunoutSimulationSession(Dispatchers.IO, trials = 8, ranges = 4)
        val running = AtomicInteger(0)
        val stopped = AtomicInteger(0)
        session.start(this) { _, _, shouldStop, _ ->
            running.incrementAndGet()
            // A slow range: it only ends when it is told to stop.
            while (!shouldStop()) Thread.sleep(5)
            stopped.incrementAndGet()
            SimulatedRunout(0, 0, emptyList(), stopped = true)
        }
        withTimeout(TIMEOUT_MILLIS) { while (running.get() < 4) delay(5) }
        assertIs<RunoutSimulationState.Running>(session.state)

        session.cancel()
        assertEquals(RunoutSimulationState.Idle, session.state, "Cancel returns to the start at once")
        withTimeout(TIMEOUT_MILLIS) { while (stopped.get() < 4) delay(5) }
        delay(100)

        assertEquals(4, stopped.get(), "every range was told to stop")
        assertEquals(RunoutSimulationState.Idle, session.state, "a stopped run publishes no result")
    }

    @Test
    fun aNewStartReplacesARunInProgress(): Unit = runBlocking {
        val session = RunoutSimulationSession(Dispatchers.IO, trials = 4, ranges = 2)
        val firstStopped = AtomicInteger(0)
        session.start(this) { _, _, shouldStop, _ ->
            while (!shouldStop()) Thread.sleep(5)
            firstStopped.incrementAndGet()
            SimulatedRunout(0, 0, emptyList(), stopped = true)
        }
        delay(50)
        session.start(this) { from, to, _, _ -> SimulatedRunout(to - from, to - from, listOf(0), stopped = false) }

        session.awaitState("the second run finished") { it is RunoutSimulationState.Finished }
        assertEquals(4, (session.state as RunoutSimulationState.Finished).result.successes)
        withTimeout(TIMEOUT_MILLIS) { while (firstStopped.get() < 2) delay(5) }
        assertTrue(session.state is RunoutSimulationState.Finished, "the replaced run did not overwrite the result")
    }

    @Test
    fun aFailingRangeLeavesTheButtonToTryAgain(): Unit = runBlocking {
        val session = RunoutSimulationSession(Dispatchers.IO, trials = 4, ranges = 2)
        session.start(this) { _, _, _, _ -> throw IllegalStateException("simulation failed") }
        session.awaitState("back to the start") { it == RunoutSimulationState.Idle }
        delay(50)
        assertEquals(RunoutSimulationState.Idle, session.state)
    }

    @Test
    fun theRealSimulationInFourRangesEqualsTheSerialOneAndIsReproducible(): Unit = runBlocking {
        val (layout, rules, profile) = tinyRack()
        val trials = 8
        val serial = RunoutOdds.simulate(layout, rules, profile, trials = trials, seed = RunoutSimulationSession.SEED)

        val session = RunoutSimulationSession(trials = trials, ranges = RunoutSimulationSession.DEFAULT_RANGES)
        session.start(this, layout, rules, profile)
        session.awaitState("the simulation finished") { it is RunoutSimulationState.Finished }
        val result = (session.state as RunoutSimulationState.Finished).result

        assertEquals(trials, result.trialsRun)
        assertEquals(serial, result, "four ranges add up to the one range with the same seed")

        session.start(this, layout, rules, profile)
        session.awaitState("the second run finished") { it is RunoutSimulationState.Finished }
        assertEquals(result, (session.state as RunoutSimulationState.Finished).result, "the fixed seed gives the same number")
    }

    private companion object {
        const val TIMEOUT_MILLIS = 120_000L
    }
}
