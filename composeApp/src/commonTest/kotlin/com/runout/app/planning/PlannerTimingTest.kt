package com.runout.app.planning

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class PlannerTimingTest {

    @Test
    fun measureReturnsBlockValueWhenEnabledAndDisabled() {
        val logged = ArrayList<String>()
        val enabledResult = PlannerTiming.measure(
            op = "start",
            balls = 10,
            horizon = 5,
            enabled = { true },
            sink = { logged += it },
        ) {
            42
        }
        assertEquals(42, enabledResult)
        assertEquals(1, logged.size)
        assertTrue(
            Regex("""^RunoutTiming op=start ms=\d+ balls=10 horizon=5 stopped=false$""").matches(logged.single()),
            "Unexpected timing line: ${logged.single()}",
        )

        val disabledLogs = ArrayList<String>()
        val disabledResult = PlannerTiming.measure(
            op = "start",
            balls = 10,
            horizon = 5,
            enabled = { false },
            sink = { disabledLogs += it },
        ) {
            "ok"
        }
        assertEquals("ok", disabledResult)
        assertTrue(disabledLogs.isEmpty(), "Release/disabled build must not emit timing lines")
    }

    @Test
    fun measureRethrowsBlockException() {
        val enabledLogs = ArrayList<String>()
        val enabledFailure = assertFailsWith<IllegalStateException> {
            PlannerTiming.measure(
                op = "edit",
                balls = 9,
                horizon = 3,
                enabled = { true },
                sink = { enabledLogs += it },
            ) {
                throw IllegalStateException("boom")
            }
        }
        assertEquals("boom", enabledFailure.message)
        assertTrue(enabledLogs.isEmpty(), "Failed block must not emit a completed timing line")

        val disabledFailure = assertFailsWith<IllegalArgumentException> {
            PlannerTiming.measure(
                op = "advance",
                balls = 8,
                horizon = 3,
                enabled = { false },
                sink = { enabledLogs += it },
            ) {
                throw IllegalArgumentException("bad input")
            }
        }
        assertEquals("bad input", disabledFailure.message)
    }

    @Test
    fun measureFormatsDeepFullAndStoppedFlags() {
        val lines = ArrayList<String>()
        PlannerTiming.measure(
            op = "horizon",
            balls = 10,
            horizon = 5,
            deepAnalysis = true,
            stopped = { true },
            enabled = { true },
            sink = { lines += it },
        ) { Unit }
        PlannerTiming.measure(
            op = "restart",
            balls = 10,
            horizon = 5,
            fullRack = true,
            stopped = { false },
            enabled = { true },
            sink = { lines += it },
        ) { Unit }

        assertEquals(2, lines.size)
        assertTrue(
            Regex("""^RunoutTiming op=horizon ms=\d+ balls=10 horizon=deep stopped=true$""").matches(lines[0]),
            "Unexpected deep line: ${lines[0]}",
        )
        assertTrue(
            Regex("""^RunoutTiming op=restart ms=\d+ balls=10 horizon=full stopped=false$""").matches(lines[1]),
            "Unexpected full line: ${lines[1]}",
        )
    }

    @Test
    fun theChosenStopSearchAndItsReplanAreTimedUnderTheirOwnLabels() {
        val lines = ArrayList<String>()
        for (op in listOf(PlannerTiming.OP_STOP_SOLVE, PlannerTiming.OP_STOP_REPLAN)) {
            PlannerTiming.measure(op = op, balls = 9, horizon = 3, enabled = { true }, sink = { lines += it }) { Unit }
        }
        assertEquals(2, lines.size)
        assertTrue(Regex("""^RunoutTiming op=stopSolve ms=\d+ balls=9 horizon=3 stopped=false$""").matches(lines[0]), lines[0])
        assertTrue(Regex("""^RunoutTiming op=stopReplan ms=\d+ balls=9 horizon=3 stopped=false$""").matches(lines[1]), lines[1])
    }

    @Test
    fun defaultMeasureCallWorksWithMinimalArguments() {
        val value = PlannerTiming.measure(op = "back", balls = 7, horizon = 3) {
            "returned"
        }
        assertEquals("returned", value)
    }
}
