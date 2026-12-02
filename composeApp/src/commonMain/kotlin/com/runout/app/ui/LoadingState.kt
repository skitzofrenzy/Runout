package com.runout.app.ui

import kotlin.time.TimeSource

/**
 * The numbers behind every wait indicator in the app: how long a wait may last before anything is shown, how long
 * something shown stays, and when the wording changes. See `docs/design_guide.md` § 11.
 */
internal object LoadingTiming {
    /** A wait the player did not start with a button must last this long before a loader appears. */
    const val SHOW_DELAY_MS: Long = 300L

    /** Once a card or screen loader is visible it stays at least this long, so its words can be read. */
    const val MINIMUM_SHOW_MS: Long = 400L

    /** Fade in and fade out of a loader, and of figures going stale. */
    const val FADE_MS: Int = 150

    /** From the start of a wait: the phrase turns into its "Still …" form. */
    const val LONG_WAIT_MS: Long = 8_000L

    /** A wait that follows another one of the same kind within this time is not announced again. */
    const val ANNOUNCE_GAP_MS: Long = 5_000L

    /** Opacity of a figure that is kept on screen while it is being worked out again. */
    const val STALE_ALPHA: Float = 0.6f

    /** The delay before a loader appears: none for work the player started with a button and knows to be long. */
    fun showDelayMs(startsAtOnce: Boolean): Long = if (startsAtOnce) 0L else SHOW_DELAY_MS

    /** How long after the loader appears the phrase turns into its long-wait form (the wait is counted from its start). */
    fun longWaitAfterShownMs(startsAtOnce: Boolean): Long = (LONG_WAIT_MS - showDelayMs(startsAtOnce)).coerceAtLeast(0L)
}

/**
 * The exact words of every wait (design guide § 11, *Phrases*): plain, present tense, one ellipsis character, no
 * "analyzing" or "calculating". Each wait uses one of these and nothing else.
 */
internal object LoadingPhrases {
    const val PLANNING: String = "Planning…"
    const val REPLANNING: String = "Re-planning…"
    const val PLANNING_REST_OF_RACK: String = "Planning the rest of the rack…"
    const val WORKING_IT_OUT: String = "Working it out…"

    /** The title of the simulation's count: "Playing racks: 38 of 100". */
    const val PLAYING_RACKS: String = "Playing racks"
    const val READING_PHOTO: String = "Reading the photo…"
    const val FINDING_TABLE_AND_BALLS: String = "Finding the table and balls…"
    const val UPDATING_BALLS: String = "Updating balls…"
    const val LOOKING_FOR_BALL: String = "Looking for a ball…"
    const val STARTING_CAMERA: String = "Starting the camera…"
    const val FINDING_TABLE: String = "Finding the table…"
    const val FREEZING_VIEW: String = "Freezing the view…"
    const val WORKING_OUT_NUMBERS: String = "Working out your numbers…"
    const val WORKING_OUT_ACCURACY: String = "Working out your accuracy…"
    const val WORKING_OUT_RATING: String = "Working out your rating…"
    const val LOADING_TABLES: String = "Loading tables…"
    const val WORKING_OUT_TABLE: String = "Working out the table…"

    /** The wait of the planner, which every screen that shows the plan announces as one. */
    const val PLAN_ANNOUNCE_KEY: String = "plan"
}

/**
 * Where one wait stands: waiting, on screen, held for its minimum time. The state holds no clock; whoever drives it
 * (see [rememberLoaderState]) reports the three moments that matter, which keeps the rules testable without time:
 *
 * - [waitChanged]: the work began or ended;
 * - [showDelayElapsed]: the show delay passed while the work was still going;
 * - [minimumElapsed]: the loader has been on screen for [LoadingTiming.MINIMUM_SHOW_MS];
 * - [longWaitElapsed]: the work has lasted [LoadingTiming.LONG_WAIT_MS].
 *
 * @property waiting The work is going on.
 * @property shown A loader is on screen: either because the work outlasted the show delay, or because it ended before the
 * loader had been there for its minimum time (a card or screen loader is held for that rest; an inline one leaves at once,
 * see [showing]).
 * @property minimumElapsed The loader that is on screen has been there for its minimum time.
 * @property longWait The work has lasted long enough for the phrase to say "Still …".
 */
internal data class LoaderState(
    val waiting: Boolean = false,
    val shown: Boolean = false,
    val minimumElapsed: Boolean = false,
    val longWait: Boolean = false,
) {
    /** What an inline loader shows: the work is going on and the show delay has passed. It never outlasts the work. */
    val showing: Boolean get() = waiting && shown

    /** The work is over but a card or screen loader is still being held for its minimum time. */
    val held: Boolean get() = shown && !waiting

    /** The slot of a card or screen loader keeps its size but shows nothing yet: waiting, show delay not over. */
    val reserved: Boolean get() = waiting && !shown

    /** The work started or ended. [startsAtOnce]: the loader appears with the work, without the show delay. */
    fun waitChanged(waiting: Boolean, startsAtOnce: Boolean): LoaderState = when {
        waiting == this.waiting -> this
        waiting -> copy(waiting = true, shown = shown || startsAtOnce, longWait = false)
        !shown -> LoaderState()
        // Ended after the minimum time: nothing left to hold.
        minimumElapsed -> LoaderState()
        else -> copy(waiting = false)
    }

    /** The show delay passed. Does nothing when the work has ended meanwhile. */
    fun showDelayElapsed(): LoaderState = if (waiting && !shown) copy(shown = true, minimumElapsed = false) else this

    /** The loader has been on screen for its minimum time: a held loader leaves now. */
    fun minimumElapsed(): LoaderState = when {
        !shown -> this
        waiting -> copy(minimumElapsed = true)
        else -> LoaderState()
    }

    /** The work has lasted [LoadingTiming.LONG_WAIT_MS]. */
    fun longWaitElapsed(): LoaderState = if (waiting) copy(longWait = true) else this
}

/**
 * The phrase of a wait that has lasted [LoadingTiming.LONG_WAIT_MS]: "Planning…" becomes "Still planning…". A phrase
 * without a lower-case form to put after "Still" is returned as it is.
 */
internal fun stillPhrase(phrase: String): String {
    val first = phrase.firstOrNull() ?: return phrase
    return "Still " + first.lowercaseChar() + phrase.substring(1)
}

/**
 * What a determinate loader tells a screen reader, which hears it at the start, at half way and at the end only: the
 * count moves all the time and would otherwise be read out every time it changes.
 */
internal fun progressAnnouncement(title: String, done: Int, total: Int): String = when {
    total <= 0 || done <= 0 -> title
    done >= total -> "$title, finished"
    done * 2 >= total -> "$title, halfway"
    else -> title
}

/**
 * Lets one wait be announced by a screen reader once, however many places on the screen show it, and a wait of the same
 * kind that follows within [minGapMs] not at all (moving several balls in turn would otherwise chatter).
 */
internal class AnnouncementGate(
    private val minGapMs: Long = LoadingTiming.ANNOUNCE_GAP_MS,
    private val now: () -> Long = ::monotonicNowMs,
) {
    private val lastAnnounced = mutableMapOf<String, Long>()

    /** True the first time it is asked for [key], and again only once [minGapMs] has passed since it last said yes. */
    fun tryAnnounce(key: String): Boolean {
        val time = now()
        val previous = lastAnnounced[key]
        if (previous != null && time - previous < minGapMs) return false
        lastAnnounced[key] = time
        return true
    }
}

private val clockOrigin = TimeSource.Monotonic.markNow()

private fun monotonicNowMs(): Long = clockOrigin.elapsedNow().inWholeMilliseconds
