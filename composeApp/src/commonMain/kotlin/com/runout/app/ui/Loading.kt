package com.runout.app.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay

/*
 * One loader for every wait in the app (docs/design_guide.md § 11). A screen picks the variant (inline, card, screen),
 * gives the phrase, and says when the work is going on; this file takes care of the rest: the show delay, the minimum
 * show time, the fade, the "Still …" wording, the spinner (a static ring with reduced motion) and what a screen reader
 * hears.
 */

/** Test tag of the rotating spinner. */
internal const val LOADER_SPINNER_TAG: String = "loader-spinner"

/** Test tag of the static ring that stands in for the spinner when animations are off. */
internal const val LOADER_RING_TAG: String = "loader-ring"

/** What a screen reader says of a figure that is kept on screen while it is being worked out again. */
internal const val UPDATING_STATE_DESCRIPTION: String = "updating"

/** Smallest height of a card loader, in dp. */
internal val CardLoaderMinHeight: Dp = 96.dp

/**
 * Overrides the system's animation setting for the loaders below (tests, previews); `null` follows the system: Android's
 * animator duration scale at 0, or iOS Reduce Motion.
 */
internal val LocalReducedMotion = staticCompositionLocalOf<Boolean?> { null }

/** Decides which waits a screen reader is told about; one per app by default. */
internal val LocalLoadingAnnouncements = compositionLocalOf { DefaultAnnouncementGate }

private val DefaultAnnouncementGate = AnnouncementGate()

/** True when nothing should rotate or fade. */
@Composable
internal fun rememberReducedMotion(): Boolean = LocalReducedMotion.current ?: systemReducedMotion()

/**
 * Follows one wait. [waiting] is whether the work is going on; the result says what to show: see [LoaderState].
 *
 * @param startsAtOnce The player started this work with a button and knows it is long: no show delay.
 * @param canBeLong Whether the phrase becomes its "Still …" form after [LoadingTiming.LONG_WAIT_MS] (not for a count).
 */
@Composable
internal fun rememberLoaderState(
    waiting: Boolean,
    startsAtOnce: Boolean = false,
    canBeLong: Boolean = true,
): LoaderState {
    var state by remember { mutableStateOf(LoaderState()) }
    LaunchedEffect(waiting, startsAtOnce) {
        state = state.waitChanged(waiting, startsAtOnce)
        if (waiting && !state.shown) {
            delay(LoadingTiming.showDelayMs(startsAtOnce))
            state = state.showDelayElapsed()
        }
    }
    LaunchedEffect(state.shown) {
        if (state.shown) {
            delay(LoadingTiming.MINIMUM_SHOW_MS)
            state = state.minimumElapsed()
        }
    }
    LaunchedEffect(state.shown && canBeLong) {
        if (state.shown && canBeLong) {
            delay(LoadingTiming.longWaitAfterShownMs(startsAtOnce))
            state = state.longWaitElapsed()
        }
    }
    // The first composition after the work starts already knows that it is waiting (the screen must not show a result
    // that is only true when the work is done, not even for one frame), and one that starts at once already shows.
    return state.copy(waiting = waiting, shown = state.shown || (waiting && startsAtOnce))
}

/** Whether a screen reader is told about the loader that is entering the screen under [key]. */
@Composable
private fun rememberAnnounced(key: String?): Boolean {
    val gate = LocalLoadingAnnouncements.current
    return remember(gate, key) { key == null || gate.tryAnnounce(key) }
}

/** The spinner of every loader: rotating, or a static three-quarter ring with reduced motion. Hidden from screen readers. */
@Composable
internal fun LoaderSpinner(size: Dp, strokeWidth: Dp, modifier: Modifier = Modifier) {
    val reduced = rememberReducedMotion()
    val tag = if (reduced) LOADER_RING_TAG else LOADER_SPINNER_TAG
    val spinnerModifier = modifier.size(size).clearAndSetSemantics { testTag = tag }
    if (reduced) {
        CircularProgressIndicator(
            progress = { RING_FRACTION },
            modifier = spinnerModifier,
            color = RunoutColors.PrimaryCyan,
            strokeWidth = strokeWidth,
            trackColor = Color.Transparent,
        )
    } else {
        CircularProgressIndicator(
            modifier = spinnerModifier,
            color = RunoutColors.PrimaryCyan,
            strokeWidth = strokeWidth,
            trackColor = Color.Transparent,
        )
    }
}

private const val RING_FRACTION: Float = 0.75f

private fun enterFor(reduced: Boolean): EnterTransition =
    if (reduced) EnterTransition.None else fadeIn(tween(LoadingTiming.FADE_MS))

private fun exitFor(reduced: Boolean): ExitTransition =
    if (reduced) ExitTransition.None else fadeOut(tween(LoadingTiming.FADE_MS))

/** The words of [state]'s wait: [phrase], or its "Still …" form once the wait has lasted long. */
private fun LoaderState.phraseFor(phrase: String): String = if (longWait) stillPhrase(phrase) else phrase

/**
 * The inline loader: a 16 dp spinner and [phrase] on one line, for a part of a screen that is being updated while the
 * rest stays valid (a figure, a line, a row). It is shown from [LoaderState.showing] and leaves with the work.
 *
 * @param announceKey The wait it belongs to, for the screen reader: of the loaders on screen with the same key only the
 * first is announced, and one that follows another within five seconds is not. `null`: always announced.
 * @param style The text style: `labelMedium`, or `bodySmall` in a step-bar line.
 * @param announcedPhrase What a screen reader hears when the loader appears, when it differs from [phrase] (a wait with
 * stages that read differently, of which only the first is announced).
 */
@Composable
internal fun InlineLoader(
    state: LoaderState,
    phrase: String,
    modifier: Modifier = Modifier,
    announceKey: String? = null,
    style: TextStyle = MaterialTheme.typography.labelMedium,
    announcedPhrase: String? = null,
    count: String? = null,
) {
    val reduced = rememberReducedMotion()
    AnimatedVisibility(
        visible = state.showing,
        modifier = modifier,
        enter = enterFor(reduced),
        exit = exitFor(reduced),
    ) {
        val announce = rememberAnnounced(announceKey)
        Row(
            // A count moves all the time: a screen reader hears the words once and the count only when explored.
            modifier = Modifier.liveRegionIf(announce, announcedPhrase ?: if (count != null) phrase else null),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(RunoutSpacing.Micro),
        ) {
            LoaderSpinner(size = 16.dp, strokeWidth = 2.dp)
            Text(
                text = if (count != null) "$phrase $count" else state.phraseFor(phrase),
                style = style,
                color = RunoutColors.TextSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/**
 * An inline loader for a line that is composed only while the work goes on (a stop being worked out, a figure being
 * fitted): it follows the wait itself, keeps the height of its line while the show delay runs, and is gone with the work.
 */
@Composable
internal fun InlineLoader(
    waiting: Boolean,
    phrase: String,
    modifier: Modifier = Modifier,
    announceKey: String? = null,
    style: TextStyle = MaterialTheme.typography.labelMedium,
    startsAtOnce: Boolean = false,
    reservedHeight: Dp = 16.dp,
    count: String? = null,
) {
    // A wait that counts its work keeps its phrase; only a wait without a count turns into "Still …".
    val state = rememberLoaderState(waiting = waiting, startsAtOnce = startsAtOnce, canBeLong = count == null)
    Box(modifier.defaultMinSize(minHeight = reservedHeight), contentAlignment = Alignment.CenterStart) {
        InlineLoader(state = state, phrase = phrase, announceKey = announceKey, style = style, count = count)
    }
}

/**
 * The card loader: a 24 dp spinner and [phrase] (up to two lines) filling the content area of a card, a strip or a block
 * that has nothing to show yet, at least [minHeight] high. While the work waits for its show delay the slot keeps its
 * size and shows nothing; once the work is over and the minimum show time has passed, [content] (the result) fades in
 * where the loader was. Use [CardLoader] for the loader alone.
 *
 * @param content What the card shows when nothing is being worked out. It is not composed while the loader is up, so it
 * never shows a message that is only true when the work is done.
 */
@Composable
internal fun LoaderOrContent(
    state: LoaderState,
    phrase: String,
    modifier: Modifier = Modifier,
    minHeight: Dp = CardLoaderMinHeight,
    announceKey: String? = null,
    announcedPhrase: String? = null,
    content: @Composable () -> Unit,
) {
    val reduced = rememberReducedMotion()
    if (state.reserved) {
        Spacer(modifier.fillMaxWidth().height(minHeight))
        return
    }
    Crossfade(
        targetState = state.shown,
        modifier = modifier,
        animationSpec = if (reduced) snap() else tween(LoadingTiming.FADE_MS),
        label = "loader-or-content",
    ) { loaderUp ->
        if (loaderUp) {
            CardLoaderBody(state, phrase, minHeight, announceKey, announcedPhrase)
        } else {
            content()
        }
    }
}

/** The card loader on its own (a strip under the top bar, a block over a preview); it is there while [LoaderState.shown]. */
@Composable
internal fun CardLoader(
    state: LoaderState,
    phrase: String,
    modifier: Modifier = Modifier,
    minHeight: Dp = CardLoaderMinHeight,
    announceKey: String? = null,
    announcedPhrase: String? = null,
    trailing: (@Composable () -> Unit)? = null,
) {
    val reduced = rememberReducedMotion()
    Box(modifier.fillMaxWidth().defaultMinSize(minHeight = minHeight)) {
        AnimatedVisibility(visible = state.shown, enter = enterFor(reduced), exit = exitFor(reduced)) {
            CardLoaderBody(state, phrase, minHeight, announceKey, announcedPhrase, trailing)
        }
    }
}

@Composable
private fun CardLoaderBody(
    state: LoaderState,
    phrase: String,
    minHeight: Dp,
    announceKey: String?,
    announcedPhrase: String?,
    trailing: (@Composable () -> Unit)? = null,
) {
    val announce = rememberAnnounced(announceKey)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = minHeight),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(RunoutSpacing.Card),
    ) {
        // The spinner and the words are one merged node; a button beside them is not part of what is announced.
        Row(
            modifier = Modifier.weight(1f).liveRegionIf(announce, announcedPhrase),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(RunoutSpacing.Card),
        ) {
            LoaderSpinner(size = 24.dp, strokeWidth = 2.5.dp)
            Text(
                text = state.phraseFor(phrase),
                style = MaterialTheme.typography.bodyMedium,
                color = RunoutColors.TextPrimary,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
        }
        trailing?.invoke()
    }
}

/**
 * The screen loader: a 40 dp spinner with [phrase] below it, centred in the content area of a route that has nothing to
 * show until the work ends. The top bar and Back stay; nothing covers them.
 */
@Composable
internal fun ScreenLoader(
    state: LoaderState,
    phrase: String,
    modifier: Modifier = Modifier,
    announceKey: String? = null,
) {
    val reduced = rememberReducedMotion()
    Box(modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        AnimatedVisibility(visible = state.shown, enter = enterFor(reduced), exit = exitFor(reduced)) {
            val announce = rememberAnnounced(announceKey)
            Column(
                modifier = Modifier.liveRegionIf(announce, null),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(RunoutSpacing.Card),
            ) {
                LoaderSpinner(size = 40.dp, strokeWidth = 3.dp)
                Text(
                    text = state.phraseFor(phrase),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = RunoutColors.TextPrimary,
                )
            }
        }
    }
}

/**
 * The determinate loader of a wait that can count its work ("Playing racks: 38 of 100"): the line and a bar under it.
 * Shown at once (the player started the work with a button). A screen reader is told at the start, at half way and at
 * the end; exploring the bar reads "[title], 38 of 100".
 *
 * @param title The wording before the count, as a screen reader says it ("Playing racks").
 */
@Composable
internal fun DeterminateLoader(
    title: String,
    done: Int,
    total: Int,
    modifier: Modifier = Modifier,
    announceKey: String? = null,
) {
    val reduced = rememberReducedMotion()
    val announce = rememberAnnounced(announceKey)
    val target = if (total > 0) (done.toFloat() / total).coerceIn(0f, 1f) else 0f
    val fraction by animateFloatAsState(
        targetValue = target,
        animationSpec = if (reduced) snap() else tween(LoadingTiming.FADE_MS),
        label = "loader-progress",
    )
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(RunoutSpacing.Element)) {
        Text(
            text = "$title: $done of $total",
            modifier = Modifier.liveRegionIf(announce, progressAnnouncement(title, done, total)),
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.SemiBold,
            color = RunoutColors.TextPrimary,
        )
        LinearProgressIndicator(
            progress = { fraction },
            modifier = Modifier
                .fillMaxWidth()
                .height(4.dp)
                .semantics {
                    progressBarRangeInfo = ProgressBarRangeInfo(done.toFloat(), 0f..total.toFloat().coerceAtLeast(1f))
                    stateDescription = "$done of $total"
                },
            color = RunoutColors.PrimaryCyan,
            trackColor = RunoutColors.SurfaceHigh,
        )
    }
}

/**
 * Makes the element a polite live region on one merged node, so a screen reader says its words when it appears; the
 * spinner inside it is hidden. [announce] false: the words are still read when the node is explored, but nothing is said
 * on its own. [announcedPhrase], when given, is what is said instead of the visible text.
 */
private fun Modifier.liveRegionIf(announce: Boolean, announcedPhrase: String?): Modifier =
    semantics(mergeDescendants = true) {
        if (announce) liveRegion = LiveRegionMode.Polite
        if (announcedPhrase != null) contentDescription = announcedPhrase
    }

/**
 * Dims a figure that is kept on screen while it is worked out again to [LoadingTiming.STALE_ALPHA] (a fade of
 * [LoadingTiming.FADE_MS], instant with reduced motion), and tells a screen reader that it is updating.
 */
@Composable
internal fun Modifier.dimmedWhileUpdating(stale: Boolean): Modifier {
    val reduced = rememberReducedMotion()
    val alpha by animateFloatAsState(
        targetValue = if (stale) LoadingTiming.STALE_ALPHA else 1f,
        animationSpec = if (reduced) snap() else tween(LoadingTiming.FADE_MS),
        label = "stale-figure",
    )
    return this
        .graphicsLayer { this.alpha = alpha }
        .semantics { if (stale) stateDescription = UPDATING_STATE_DESCRIPTION }
}
