package com.runout.app.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * The shared loader under a clock that the test drives: the show delay, the minimum show time, the "Still …" phrase,
 * stale figures, what a screen reader is told and reduced motion.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xxhdpi")
class LoaderComposeUiTest {

    @get:Rule(order = 0)
    val settleBackgroundWork = SettleBackgroundWorkRule()

    @get:Rule(order = 1)
    val composeRule = createComposeRule()

    private var waiting by mutableStateOf(false)
    private var count by mutableIntStateOf(0)

    /** Writes state from the test body. The clock is stopped, so the write is applied by hand and not by the main looper. */
    private fun write(change: () -> Unit) {
        composeRule.runOnIdle {
            Snapshot.withMutableSnapshot(change)
            Snapshot.sendApplyNotifications()
        }
    }

    private fun waitingIs(value: Boolean) = write { waiting = value }

    private fun advance(ms: Long) = composeRule.mainClock.advanceTimeBy(ms)

    private fun phraseCount(phrase: String): Int = composeRule.onAllNodesWithText(phrase).fetchSemanticsNodes().size

    private fun hasLiveRegion() = SemanticsMatcher("has a live region") {
        it.config.getOrNull(SemanticsProperties.LiveRegion) != null
    }

    private fun content(body: @Composable () -> Unit) {
        composeRule.mainClock.autoAdvance = false
        composeRule.setContent { MaterialTheme(colorScheme = RunoutDarkColorScheme) { body() } }
        composeRule.mainClock.advanceTimeByFrame()
    }

    // ---- Inline ---------------------------------------------------------------------------------------------

    @Test
    fun aResultThatArrivesBeforeTheShowDelayShowsNoLoaderAtAll() {
        content { InlineLoader(state = rememberLoaderState(waiting), phrase = LoadingPhrases.PLANNING) }

        waitingIs(true)
        advance(200)
        assertEquals(0, phraseCount(LoadingPhrases.PLANNING))
        waitingIs(false)
        advance(1_000)
        assertEquals(0, phraseCount(LoadingPhrases.PLANNING))
    }

    @Test
    fun theLoaderAppearsAfterTheShowDelayAndNotBefore() {
        content { InlineLoader(state = rememberLoaderState(waiting), phrase = LoadingPhrases.PLANNING) }

        waitingIs(true)
        advance(299)
        assertEquals(0, phraseCount(LoadingPhrases.PLANNING))
        advance(100)
        assertEquals(1, phraseCount(LoadingPhrases.PLANNING))
    }

    @Test
    fun workStartedWithAButtonShowsTheLoaderOnTheSameFrame() {
        content {
            InlineLoader(state = rememberLoaderState(waiting, startsAtOnce = true), phrase = LoadingPhrases.FINDING_TABLE)
        }

        waitingIs(true)
        advance(16)
        assertEquals(1, phraseCount(LoadingPhrases.FINDING_TABLE))
    }

    @Test
    fun anInlineLoaderLeavesAtOnceWhenTheWorkEndsAfterAFadeOf150Ms() {
        content { InlineLoader(state = rememberLoaderState(waiting), phrase = LoadingPhrases.PLANNING) }

        waitingIs(true)
        advance(400)
        assertEquals(1, phraseCount(LoadingPhrases.PLANNING))
        // Shown for well under the 400 ms minimum, but the figure beside it is never held back: the loader goes.
        waitingIs(false)
        advance(250)
        assertEquals(0, phraseCount(LoadingPhrases.PLANNING))
    }

    @Test
    fun theLoaderSaysStillPlanningAfterEightSeconds() {
        content { InlineLoader(state = rememberLoaderState(waiting), phrase = LoadingPhrases.PLANNING) }

        waitingIs(true)
        advance(7_900)
        assertEquals(1, phraseCount("Planning…"))
        assertEquals(0, phraseCount("Still planning…"))
        advance(200)
        assertEquals(0, phraseCount("Planning…"))
        assertEquals(1, phraseCount("Still planning…"))
    }

    @Test
    fun aCountKeepsItsWordsEvenInALongWait() {
        content {
            InlineLoader(
                waiting = waiting,
                phrase = LoadingPhrases.PLANNING_REST_OF_RACK,
                count = "$count of 9",
            )
        }

        waitingIs(true)
        advance(8_500)
        composeRule.onNodeWithText("${LoadingPhrases.PLANNING_REST_OF_RACK} 0 of 9").assertExists()
        write { count = 6 }
        advance(16)
        composeRule.onNodeWithText("${LoadingPhrases.PLANNING_REST_OF_RACK} 6 of 9").assertExists()
    }

    // ---- Card -----------------------------------------------------------------------------------------------

    @Test
    fun aCardKeepsItsSizeAndSaysNothingUntilTheShowDelayHasPassed() {
        content {
            Column {
                LoaderOrContent(state = rememberLoaderState(waiting), phrase = LoadingPhrases.PLANNING) {
                    Text("Result")
                }
            }
        }

        composeRule.onNodeWithText("Result").assertExists()
        waitingIs(true)
        advance(100)
        // Neither the old content (a result that is only true when the work is done) nor the loader yet.
        assertEquals(0, phraseCount("Result"))
        assertEquals(0, phraseCount(LoadingPhrases.PLANNING))
        advance(250)
        assertEquals(1, phraseCount(LoadingPhrases.PLANNING))
        assertEquals(0, phraseCount("Result"))
    }

    @Test
    fun aCardLoaderStaysForTheMinimumShowTimeThenTheResultReplacesIt() {
        content {
            LoaderOrContent(state = rememberLoaderState(waiting), phrase = LoadingPhrases.PLANNING) { Text("Result") }
        }

        waitingIs(true)
        advance(400)
        assertEquals(1, phraseCount(LoadingPhrases.PLANNING))
        // The work ends soon after the loader appeared (at about 330 ms): it stays until it has been there for 400 ms.
        waitingIs(false)
        advance(300)
        assertEquals(1, phraseCount(LoadingPhrases.PLANNING), "held")
        assertEquals(0, phraseCount("Result"))
        advance(120)
        // Past the minimum (at about 730 ms): the result fades in over 150 ms and the loader goes with it.
        advance(200)
        assertEquals(0, phraseCount(LoadingPhrases.PLANNING))
        assertEquals(1, phraseCount("Result"))
    }

    @Test
    fun aCardLoaderThatNeverShowedLeavesTheContentAsItWas() {
        content {
            LoaderOrContent(state = rememberLoaderState(waiting), phrase = LoadingPhrases.PLANNING) { Text("Result") }
        }

        waitingIs(true)
        advance(100)
        waitingIs(false)
        advance(50)
        assertEquals(1, phraseCount("Result"))
        assertEquals(0, phraseCount(LoadingPhrases.PLANNING))
    }

    // ---- Screen reader ---------------------------------------------------------------------------------------

    @Test
    fun theLoaderIsOnePoliteLiveRegionOnOneNodeWithItsWords() {
        content { InlineLoader(state = rememberLoaderState(waiting), phrase = LoadingPhrases.PLANNING) }

        waitingIs(true)
        advance(400)
        val live = composeRule.onAllNodes(hasLiveRegion()).fetchSemanticsNodes()
        assertEquals(1, live.size)
        assertEquals(LiveRegionMode.Polite, live.single().config[SemanticsProperties.LiveRegion])
        assertEquals(listOf(LoadingPhrases.PLANNING), live.single().config[SemanticsProperties.Text].map { it.text })
    }

    @Test
    fun thePlacesThatShowOneWaitAreAnnouncedOnceNotOnceEach() {
        var now = 0L
        val gate = AnnouncementGate(now = { now })
        content {
            CompositionLocalProvider(LocalLoadingAnnouncements provides gate) {
                val state = rememberLoaderState(waiting)
                Column {
                    InlineLoader(state, LoadingPhrases.PLANNING, announceKey = LoadingPhrases.PLAN_ANNOUNCE_KEY)
                    InlineLoader(state, LoadingPhrases.PLANNING, announceKey = LoadingPhrases.PLAN_ANNOUNCE_KEY)
                    InlineLoader(state, LoadingPhrases.PLANNING, announceKey = LoadingPhrases.PLAN_ANNOUNCE_KEY)
                }
            }
        }

        waitingIs(true)
        advance(400)
        assertEquals(3, phraseCount(LoadingPhrases.PLANNING), "three places show the wait")
        composeRule.onAllNodes(hasLiveRegion()).assertCountEquals(1)
    }

    @Test
    fun aSecondWaitWithinFiveSecondsIsNotAnnouncedAgainButOneAfterwardsIs() {
        var now = 0L
        val gate = AnnouncementGate(now = { now })
        content {
            CompositionLocalProvider(LocalLoadingAnnouncements provides gate) {
                InlineLoader(rememberLoaderState(waiting), LoadingPhrases.REPLANNING, announceKey = LoadingPhrases.PLAN_ANNOUNCE_KEY)
            }
        }

        waitingIs(true)
        advance(400)
        composeRule.onAllNodes(hasLiveRegion()).assertCountEquals(1)
        waitingIs(false)
        advance(200)
        assertEquals(0, phraseCount(LoadingPhrases.REPLANNING))

        // Another ball is moved two seconds later: the loader is there (a screen reader can still find it) but quiet.
        now = 2_000L
        waitingIs(true)
        advance(400)
        assertEquals(1, phraseCount(LoadingPhrases.REPLANNING))
        composeRule.onAllNodes(hasLiveRegion()).assertCountEquals(0)

        waitingIs(false)
        advance(200)
        now = 9_000L
        waitingIs(true)
        advance(400)
        composeRule.onAllNodes(hasLiveRegion()).assertCountEquals(1)
    }

    @Test
    fun aDeterminateLoaderExposesItsRangeAndIsAnnouncedAtTheStartHalfwayAndTheEnd() {
        content {
            DeterminateLoader(title = LoadingPhrases.PLAYING_RACKS, done = count, total = 100)
        }

        composeRule.onNodeWithText("Playing racks: 0 of 100").assertExists()
        fun live() = composeRule.onAllNodes(hasLiveRegion()).fetchSemanticsNodes().single().config
            .getOrNull(SemanticsProperties.ContentDescription)?.single()
        assertEquals("Playing racks", live())

        write { count = 38 }
        advance(500)
        composeRule.onNodeWithText("Playing racks: 38 of 100").assertExists()
        // The count moved; what is announced did not.
        assertEquals("Playing racks", live())
        val bar = composeRule.onAllNodes(
            SemanticsMatcher("a progress bar") { it.config.getOrNull(SemanticsProperties.ProgressBarRangeInfo) != null },
        ).fetchSemanticsNodes().single().config
        val range = bar[SemanticsProperties.ProgressBarRangeInfo]
        assertEquals(38f, range.current)
        assertEquals(0f..100f, range.range)
        assertEquals("38 of 100", bar[SemanticsProperties.StateDescription])

        write { count = 50 }
        advance(500)
        assertEquals("Playing racks, halfway", live())
        write { count = 100 }
        advance(500)
        assertEquals("Playing racks, finished", live())
    }

    // ---- Stale figures -----------------------------------------------------------------------------------------

    @Test
    fun aFigureThatIsKeptWhileItIsRedoneIsMarkedAsUpdating() {
        content {
            Text("Make 82 %", modifier = Modifier.dimmedWhileUpdating(waiting))
        }

        val node = composeRule.onNodeWithText("Make 82 %")
        assertNull(node.fetchSemanticsNode().config.getOrNull(SemanticsProperties.StateDescription))
        waitingIs(true)
        advance(200)
        assertEquals(UPDATING_STATE_DESCRIPTION, node.fetchSemanticsNode().config[SemanticsProperties.StateDescription])
        // Its text is still there, only dimmed.
        node.assertExists()
        waitingIs(false)
        advance(200)
        assertNull(node.fetchSemanticsNode().config.getOrNull(SemanticsProperties.StateDescription))
    }

    // ---- Reduced motion ---------------------------------------------------------------------------------------

    @Test
    fun withAnimationsOnTheSpinnerRotatesAndWithThemOffItIsAStaticRing() {
        content {
            CompositionLocalProvider(LocalReducedMotion provides false) {
                InlineLoader(state = rememberLoaderState(waiting), phrase = LoadingPhrases.PLANNING)
            }
        }
        waitingIs(true)
        advance(400)
        composeRule.onAllNodes(hasTestTag(LOADER_SPINNER_TAG), useUnmergedTree = true).assertCountEquals(1)
        composeRule.onAllNodes(hasTestTag(LOADER_RING_TAG), useUnmergedTree = true).assertCountEquals(0)
    }

    @Test
    fun withReducedMotionTheLoaderIsAStaticRingAndSwapsWithoutFading() {
        content {
            CompositionLocalProvider(LocalReducedMotion provides true) {
                Column {
                    InlineLoader(state = rememberLoaderState(waiting), phrase = LoadingPhrases.PLANNING)
                }
            }
        }
        waitingIs(true)
        advance(400)
        composeRule.onAllNodes(hasTestTag(LOADER_RING_TAG), useUnmergedTree = true).assertCountEquals(1)
        composeRule.onAllNodes(hasTestTag(LOADER_SPINNER_TAG), useUnmergedTree = true).assertCountEquals(0)
        assertEquals(1, phraseCount(LoadingPhrases.PLANNING))

        // No fade: gone within a frame or two, not 150 ms later.
        waitingIs(false)
        advance(32)
        assertEquals(0, phraseCount(LoadingPhrases.PLANNING))
        composeRule.onAllNodes(hasTestTag(LOADER_RING_TAG), useUnmergedTree = true).assertCountEquals(0)
    }

    @Test
    fun withReducedMotionTheMinimumShowTimeStillApplies() {
        content {
            CompositionLocalProvider(LocalReducedMotion provides true) {
                LoaderOrContent(state = rememberLoaderState(waiting), phrase = LoadingPhrases.PLANNING) { Text("Result") }
            }
        }
        waitingIs(true)
        advance(400)
        waitingIs(false)
        advance(100)
        assertEquals(1, phraseCount(LoadingPhrases.PLANNING))
        assertEquals(0, phraseCount("Result"))
        advance(300)
        // The swap is instant: the result and no loader on the next frame after the minimum.
        assertEquals(0, phraseCount(LoadingPhrases.PLANNING))
        assertEquals(1, phraseCount("Result"))
    }

    @Test
    fun theSpinnerIsHiddenFromTheScreenReaderTree() {
        content { InlineLoader(state = rememberLoaderState(waiting), phrase = LoadingPhrases.PLANNING) }
        waitingIs(true)
        advance(400)
        // The merged node of the loader has the phrase and no progress-bar role of its own.
        val merged = composeRule.onAllNodes(hasText(LoadingPhrases.PLANNING)).fetchSemanticsNodes().single()
        assertNotNull(merged)
        assertNull(merged.config.getOrNull(SemanticsProperties.ProgressBarRangeInfo))
        composeRule.onAllNodesWithTag(LOADER_SPINNER_TAG).assertCountEquals(0)
    }
}
