package com.runout.app.planning

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.runout.engine.model.GameRulesState
import com.runout.engine.model.PlayerProfile
import com.runout.engine.model.TableLayout
import com.runout.engine.planner.RunoutOdds
import com.runout.engine.planner.SimulatedRunout
import kotlin.concurrent.Volatile
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Where the simulated run-out rate stands (Pro mode, on demand). */
sealed interface RunoutSimulationState {
    /** Nothing has been run for the table on screen. */
    data object Idle : RunoutSimulationState

    /** [done] of [total] racks have been played. */
    data class Running(val done: Int, val total: Int) : RunoutSimulationState {
        val fraction: Float
            get() = if (total <= 0) 0f else (done.toFloat() / total).coerceIn(0f, 1f)
    }

    /** All racks were played. */
    data class Finished(val result: SimulatedRunout) : RunoutSimulationState
}

/** Plays racks [fromTrial] until [toTrial]; see [RunoutOdds.simulateRange]. */
internal typealias RangeSimulator = (
    fromTrial: Int,
    toTrial: Int,
    shouldStop: () -> Boolean,
    onProgress: (done: Int) -> Unit,
) -> SimulatedRunout

/**
 * Runs the simulated run-out rate on demand: the racks are split into [ranges] parts that play in parallel on
 * [computeDispatcher], [state] reports the racks played so far, and [cancel] (or a newer [start]) stops every part at its
 * next check and throws the result away. Nothing partial is ever shown as a result.
 *
 * All members must be used from the main thread.
 */
internal class RunoutSimulationSession(
    private val computeDispatcher: CoroutineDispatcher = Dispatchers.Default,
    private val trials: Int = RunoutOdds.DEFAULT_TRIALS,
    private val ranges: Int = DEFAULT_RANGES,
) {
    /** The current state; reset to [RunoutSimulationState.Idle] by [cancel]. */
    var state: RunoutSimulationState by mutableStateOf(RunoutSimulationState.Idle)
        private set

    // Read by the stop hooks on the compute threads, written on the main thread only.
    @Volatile
    private var epoch = 0

    private var job: Job? = null

    /** Plays the rack of [layout] under [rules] with [profile] from the fixed seed; see [start]. */
    fun start(scope: CoroutineScope, layout: TableLayout, rules: GameRulesState, profile: PlayerProfile) {
        start(scope) { from, to, shouldStop, onProgress ->
            RunoutOdds.simulateRange(layout, rules, profile, from, to, SEED, shouldStop = shouldStop, onProgress = onProgress)
        }
    }

    /** Starts [simulate] over every range from [scope], replacing a run in progress. */
    fun start(scope: CoroutineScope, simulate: RangeSimulator) {
        cancel()
        val mine = epoch
        state = RunoutSimulationState.Running(0, trials)
        job = scope.launch {
            val progress = Channel<Pair<Int, Int>>(Channel.UNLIMITED)
            val perRange = IntArray(ranges)
            val collector = launch {
                for ((index, done) in progress) {
                    perRange[index] = done
                    if (mine == epoch) state = RunoutSimulationState.Running(perRange.sum(), trials)
                }
            }
            try {
                val parts = withContext(computeDispatcher) {
                    (0 until ranges).map { index ->
                        async {
                            val self = coroutineContext[Job]
                            simulate(
                                index * trials / ranges,
                                (index + 1) * trials / ranges,
                                { epoch != mine || self?.isActive == false },
                            ) { done -> progress.trySend(index to done) }
                        }
                    }.awaitAll()
                }
                progress.close()
                collector.join()
                val total = parts.reduce { a, b -> a + b }
                if (mine == epoch) {
                    state = if (total.stopped || total.trialsRun != trials) {
                        RunoutSimulationState.Idle
                    } else {
                        RunoutSimulationState.Finished(total)
                    }
                }
            } catch (cancelled: CancellationException) {
                progress.close()
                throw cancelled
            } catch (failure: Exception) {
                // The simulation is an extra: a failure leaves the button to try again.
                progress.close()
                if (mine == epoch) state = RunoutSimulationState.Idle
            }
        }
    }

    /** Stops a run in progress and forgets the result; every part gives up at its next check. */
    fun cancel() {
        epoch += 1
        job?.cancel()
        job = null
        state = RunoutSimulationState.Idle
    }

    companion object {
        /** Parallel parts of one simulation (the cores a phone has to spare). */
        const val DEFAULT_RANGES: Int = 4

        /** Fixed so that the same table gives the same number every time. */
        const val SEED: Long = 20_261_126L
    }
}
