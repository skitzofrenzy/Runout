package com.runout.app.ui

import android.os.Looper
import androidx.compose.ui.platform.AndroidUiDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import org.junit.rules.TestRule
import org.junit.runner.Description
import org.junit.runners.model.Statement
import org.robolectric.Shadows.shadowOf

/**
 * Keeps the background work of one Compose UI test from breaking the tests that run after it in the same JVM.
 *
 * Under the Compose test rule, code that resumes after `withContext(Dispatchers.Default)` goes on running on the worker
 * thread, so the app's state holders (the planner session, the stats) write their snapshot state from there. Each such
 * write makes Compose's global snapshot manager hand a "send apply notifications" task to the shared
 * [AndroidUiDispatcher.Main], which posts it to the main looper and marks itself as scheduled. Robolectric empties the
 * main looper between tests. If a write lands after the test's last looper turn and before that reset, the post is
 * thrown away while the dispatcher stays marked: it never posts again in this JVM. From then on state written outside a
 * composition is never applied, so a later test that changes state from its body never becomes idle (it hangs in
 * `waitForIdle` or times out in `waitUntil`), while the test that caused it passes. A test without a compose rule does
 * the same when it writes app state on the main thread (an activity created with `Robolectric.buildActivity`) and ends
 * before the main looper turns again.
 *
 * Give it to every Robolectric test class that composes or writes Compose state. With a compose rule, declare it as the
 * outer rule, around the compose rule (`@get:Rule(order = 0)`, compose rule `order = 1`):
 * - before the test, it fails at once if an earlier test already left the dispatcher stopped;
 * - after the compose rule has disposed the composition, it waits until no coroutine worker thread is busy, turning the
 *   main looper meanwhile, so late results are applied inside this test;
 * - then it checks that the dispatcher still runs work, and fails this test if not, rather than a later one.
 */
class SettleBackgroundWorkRule : TestRule {

    override fun apply(base: Statement, description: Description): Statement = object : Statement() {
        override fun evaluate() {
            check(uiDispatcherRuns()) {
                "Compose's UI dispatcher had stopped before ${description.displayName} began: an earlier test left " +
                    "background work that wrote snapshot state after it ended. Give that test class this rule."
            }
            base.evaluate()
            settle(description)
            check(uiDispatcherRuns()) {
                "Compose's UI dispatcher stopped during ${description.displayName}: background work wrote snapshot " +
                    "state after the test's last turn of the main looper."
            }
        }
    }

    /** Turns the main looper until the coroutine workers have been idle for a few checks in a row. */
    private fun settle(description: Description) {
        var quiet = 0
        var rounds = 0
        while (quiet < QUIET_CHECKS) {
            shadowOf(Looper.getMainLooper()).idle()
            if (busyWorkers().isEmpty()) {
                quiet += 1
            } else {
                quiet = 0
            }
            rounds += 1
            check(rounds <= MAX_ROUNDS) {
                "Background work was still running ${MAX_ROUNDS * PAUSE_MS} ms after ${description.displayName}: " +
                    busyWorkers().joinToString { worker ->
                        "${worker.name} at ${worker.stackTrace.firstOrNull { it.className.startsWith("com.runout") }}"
                    }
            }
            Thread.sleep(PAUSE_MS)
        }
        shadowOf(Looper.getMainLooper()).idle()
    }

    /** The coroutine worker threads (shared by `Dispatchers.Default` and `Dispatchers.IO`) that are running a task. */
    private fun busyWorkers(): List<Thread> = Thread.getAllStackTraces().keys.filter {
        it.name.startsWith(WORKER_PREFIX) && it.state == Thread.State.RUNNABLE
    }

    /** True when a task handed to [AndroidUiDispatcher.Main] runs on the next turn of the main looper. */
    private fun uiDispatcherRuns(): Boolean {
        var ran = false
        CoroutineScope(AndroidUiDispatcher.Main).launch { ran = true }
        shadowOf(Looper.getMainLooper()).idle()
        return ran
    }

    private companion object {
        const val WORKER_PREFIX = "DefaultDispatcher-worker"
        const val QUIET_CHECKS = 3
        const val PAUSE_MS = 10L
        const val MAX_ROUNDS = 3_000
    }
}
