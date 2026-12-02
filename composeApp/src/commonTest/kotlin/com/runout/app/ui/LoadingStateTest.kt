package com.runout.app.ui

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** The timing rules of every loader (design guide § 11), checked without a clock: the state moves on events. */
class LoadingStateTest {

    @Test
    fun theNumbersAreTheOnesOfTheDesignGuide() {
        assertEquals(300L, LoadingTiming.SHOW_DELAY_MS)
        assertEquals(400L, LoadingTiming.MINIMUM_SHOW_MS)
        assertEquals(150, LoadingTiming.FADE_MS)
        assertEquals(8_000L, LoadingTiming.LONG_WAIT_MS)
        assertEquals(5_000L, LoadingTiming.ANNOUNCE_GAP_MS)
        assertEquals(0.6f, LoadingTiming.STALE_ALPHA)
    }

    @Test
    fun workTheUserStartedWithAButtonShowsAtOnce() {
        assertEquals(0L, LoadingTiming.showDelayMs(startsAtOnce = true))
        assertEquals(300L, LoadingTiming.showDelayMs(startsAtOnce = false))
        // The long-wait phrase is counted from the start of the wait, not from the moment the loader appeared.
        assertEquals(7_700L, LoadingTiming.longWaitAfterShownMs(startsAtOnce = false))
        assertEquals(8_000L, LoadingTiming.longWaitAfterShownMs(startsAtOnce = true))
    }

    @Test
    fun aWaitThatEndsBeforeTheShowDelayNeverShowsAnything() {
        var state = LoaderState().waitChanged(waiting = true, startsAtOnce = false)
        assertTrue(state.waiting)
        assertTrue(state.reserved)
        assertFalse(state.shown)
        assertFalse(state.showing)

        state = state.waitChanged(waiting = false, startsAtOnce = false)
        assertEquals(LoaderState(), state)
        // The delay that was already under way finds nothing to show.
        assertEquals(LoaderState(), state.showDelayElapsed())
    }

    @Test
    fun aWaitThatOutlastsTheShowDelayShowsTheLoader() {
        val state = LoaderState().waitChanged(true, startsAtOnce = false).showDelayElapsed()
        assertTrue(state.showing)
        assertTrue(state.shown)
        assertFalse(state.reserved)
        assertFalse(state.held)
    }

    @Test
    fun anInlineLoaderLeavesWithTheWorkEvenBeforeTheMinimumShowTime() {
        val shown = LoaderState().waitChanged(true, startsAtOnce = false).showDelayElapsed()
        val over = shown.waitChanged(false, startsAtOnce = false)
        // `showing` is what an inline loader reads: gone at once. `held` is what a card or screen loader reads.
        assertFalse(over.showing)
        assertTrue(over.held)
    }

    @Test
    fun aCardLoaderIsHeldUntilItHasBeenThereForTheMinimumShowTime() {
        val shown = LoaderState().waitChanged(true, startsAtOnce = false).showDelayElapsed()
        val over = shown.waitChanged(false, startsAtOnce = false)
        assertTrue(over.shown)
        assertTrue(over.held)

        val released = over.minimumElapsed()
        assertEquals(LoaderState(), released)
    }

    @Test
    fun aCardLoaderThatHasBeenThereLongEnoughLeavesWhenTheWorkEnds() {
        val shown = LoaderState().waitChanged(true, startsAtOnce = false).showDelayElapsed().minimumElapsed()
        assertTrue(shown.showing)
        assertTrue(shown.minimumElapsed)
        assertEquals(LoaderState(), shown.waitChanged(false, startsAtOnce = false))
    }

    @Test
    fun aNewWaitWhileALoaderIsHeldKeepsTheLoaderUp() {
        val held = LoaderState().waitChanged(true, startsAtOnce = false).showDelayElapsed()
            .waitChanged(false, startsAtOnce = false)
        val again = held.waitChanged(true, startsAtOnce = false)
        assertTrue(again.showing)
        assertFalse(again.minimumElapsed)
        // The minimum time of the first showing runs out while the second wait goes on: nothing leaves.
        val later = again.minimumElapsed()
        assertTrue(later.showing)
        assertTrue(later.minimumElapsed)
    }

    @Test
    fun workStartedWithAButtonShowsOnTheFirstFrame() {
        val state = LoaderState().waitChanged(true, startsAtOnce = true)
        assertTrue(state.showing)
        assertFalse(state.reserved)
    }

    @Test
    fun theLongWaitPhraseOnlyComesWhileTheWorkGoesOn() {
        val state = LoaderState().waitChanged(true, startsAtOnce = false).showDelayElapsed()
        assertFalse(state.longWait)
        assertTrue(state.longWaitElapsed().longWait)
        // A long wait that has already ended is not announced as "still".
        assertFalse(state.waitChanged(false, startsAtOnce = false).longWaitElapsed().longWait)
        // A new wait starts counting again.
        val restarted = state.longWaitElapsed().waitChanged(false, false).waitChanged(true, false)
        assertFalse(restarted.longWait)
    }

    @Test
    fun theLongWaitPhraseTurnsPlanningIntoStillPlanning() {
        assertEquals("Still planning…", stillPhrase(LoadingPhrases.PLANNING))
        assertEquals("Still re-planning…", stillPhrase(LoadingPhrases.REPLANNING))
        assertEquals("Still finding the table and balls…", stillPhrase(LoadingPhrases.FINDING_TABLE_AND_BALLS))
        assertEquals("Still reading the photo…", stillPhrase(LoadingPhrases.READING_PHOTO))
        assertEquals("", stillPhrase(""))
    }

    @Test
    fun everyPhraseIsOneEllipsisCharacterAndUsesNoWordFromTheAvoidList() {
        val phrases = listOf(
            LoadingPhrases.PLANNING,
            LoadingPhrases.REPLANNING,
            LoadingPhrases.PLANNING_REST_OF_RACK,
            LoadingPhrases.WORKING_IT_OUT,
            LoadingPhrases.READING_PHOTO,
            LoadingPhrases.FINDING_TABLE_AND_BALLS,
            LoadingPhrases.UPDATING_BALLS,
            LoadingPhrases.LOOKING_FOR_BALL,
            LoadingPhrases.STARTING_CAMERA,
            LoadingPhrases.FINDING_TABLE,
            LoadingPhrases.FREEZING_VIEW,
            LoadingPhrases.WORKING_OUT_NUMBERS,
            LoadingPhrases.WORKING_OUT_ACCURACY,
            LoadingPhrases.LOADING_TABLES,
            LoadingPhrases.WORKING_OUT_TABLE,
        )
        val avoid = listOf("analyz", "processing", "calculat", "computing", "optimiz")
        for (phrase in phrases) {
            assertTrue(phrase.endsWith("…"), phrase)
            assertEquals(1, phrase.count { it == '…' }, phrase)
            assertFalse("..." in phrase, phrase)
            for (word in avoid) assertFalse(word in phrase.lowercase(), "$phrase uses \"$word\"")
        }
    }

    @Test
    fun aScreenReaderHearsACountAtTheStartHalfwayAndTheEndOnly() {
        val title = LoadingPhrases.PLAYING_RACKS
        assertEquals(title, progressAnnouncement(title, 0, 100))
        assertEquals(title, progressAnnouncement(title, 1, 100))
        assertEquals(title, progressAnnouncement(title, 49, 100))
        assertEquals("$title, halfway", progressAnnouncement(title, 50, 100))
        assertEquals("$title, halfway", progressAnnouncement(title, 99, 100))
        assertEquals("$title, finished", progressAnnouncement(title, 100, 100))
        assertEquals(title, progressAnnouncement(title, 5, 0))
    }

    @Test
    fun aWaitIsAnnouncedOnceAndAnotherOfTheSameKindWithinFiveSecondsNot() {
        var now = 0L
        val gate = AnnouncementGate(minGapMs = 5_000L, now = { now })
        assertTrue(gate.tryAnnounce("plan"))
        // The other places that show the same wait ask at the same moment.
        assertFalse(gate.tryAnnounce("plan"))
        now = 4_999L
        assertFalse(gate.tryAnnounce("plan"))
        // Another kind of wait is its own.
        assertTrue(gate.tryAnnounce("stats"))
        now = 5_000L
        assertTrue(gate.tryAnnounce("plan"))
    }

    @Test
    fun theWaitOfThePlannerIsOneOfThreePhrasesOrNone() {
        assertEquals(null, PlanWait.of(busy = false, planOnScreen = true, stepping = false))
        assertEquals(PlanWait.Planning, PlanWait.of(busy = true, planOnScreen = false, stepping = false))
        // The table changed: Next and Prev cannot be waiting on a plan that is not there.
        assertEquals(PlanWait.Planning, PlanWait.of(busy = true, planOnScreen = false, stepping = true))
        assertEquals(PlanWait.Stepping, PlanWait.of(busy = true, planOnScreen = true, stepping = true))
        assertEquals(PlanWait.Replanning, PlanWait.of(busy = true, planOnScreen = true, stepping = false))
        assertEquals(LoadingPhrases.PLANNING, PlanWait.Stepping.phrase)
        assertEquals(LoadingPhrases.REPLANNING, PlanWait.Replanning.phrase)
        assertTrue(PlanWait.Replanning.keepsPlan)
        assertFalse(PlanWait.Planning.keepsPlan)
    }
}
