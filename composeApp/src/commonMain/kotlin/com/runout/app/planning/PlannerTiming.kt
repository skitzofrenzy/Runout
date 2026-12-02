package com.runout.app.planning

import kotlin.time.TimeSource

/**
 * Measures wall-clock duration of planner operations in debug builds and prints one `RunoutTiming`
 * line per completed call to standard output (visible in Android logcat under tag `System.out`).
 * Release builds stay silent because [isDebugBuild] returns `false`.
 */
internal object PlannerTiming {
    /** The `op` of the search for the strokes that stop the cue ball at a chosen spot (the planner's calls use the command's name). */
    const val OP_STOP_SOLVE: String = "stopSolve"

    /** The `op` of the re-plan that follows it, when a stroke reaches the spot and becomes the step's edit. */
    const val OP_STOP_REPLAN: String = "stopReplan"

    /**
     * Runs [block], returning its result unchanged and rethrowing any exception without swallowing it.
     * Prints `RunoutTiming op=<op> ms=<n> balls=<n> horizon=<n|full|deep> stopped=<bool>` only when
     * [enabled] returns `true` (default: [isDebugBuild]).
     */
    inline fun <T> measure(
        op: String,
        balls: Int,
        horizon: Int,
        deepAnalysis: Boolean = false,
        fullRack: Boolean = false,
        stopped: () -> Boolean = { false },
        enabled: () -> Boolean = { isDebugBuild() },
        sink: (String) -> Unit = { println(it) },
        block: () -> T,
    ): T {
        if (!enabled()) return block()
        val mark = TimeSource.Monotonic.markNow()
        val result = block()
        val ms = mark.elapsedNow().inWholeMilliseconds
        sink(
            formatLine(
                op = op,
                ms = ms,
                balls = balls,
                horizonLabel = horizonLabel(horizon = horizon, deepAnalysis = deepAnalysis, fullRack = fullRack),
                stopped = stopped(),
            ),
        )
        return result
    }

    internal fun horizonLabel(
        horizon: Int,
        deepAnalysis: Boolean = false,
        fullRack: Boolean = false,
    ): String = when {
        fullRack -> "full"
        deepAnalysis -> "deep"
        else -> horizon.toString()
    }

    internal fun formatLine(
        op: String,
        ms: Long,
        balls: Int,
        horizonLabel: String,
        stopped: Boolean,
    ): String = "RunoutTiming op=$op ms=$ms balls=$balls horizon=$horizonLabel stopped=$stopped"
}
