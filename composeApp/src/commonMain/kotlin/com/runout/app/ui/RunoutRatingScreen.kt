package com.runout.app.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.runout.app.storage.RatingSnapshot
import com.runout.engine.profile.RatingResult
import com.runout.engine.profile.RatingState
import com.runout.engine.profile.RunoutRating
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** Test tags of the Runout Rating page. */
internal const val RATING_HERO_TAG: String = "rating-hero"
internal const val RATING_FIGURE_TAG: String = "rating-figure"
internal const val RATING_PLUS_MINUS_TAG: String = "rating-plus-minus"
internal const val RATING_PILL_TAG: String = "rating-pill"
internal const val RATING_STALE_PILL_TAG: String = "rating-stale-pill"
internal const val RATING_CHANGE_TAG: String = "rating-change"
internal const val RATING_SCALE_BAR_TAG: String = "rating-scale-bar"
internal const val RATING_STEPS_TAG: String = "rating-steps"
internal const val RATING_RANGE_TAG: String = "rating-range"
internal const val RATING_STATE_TEXT_TAG: String = "rating-state-text"
internal const val RATING_PROGRESS_TAG: String = "rating-progress"
internal const val RATING_CHART_TAG: String = "rating-chart"
internal const val RATING_HISTORY_LIST_TAG: String = "rating-history-list"
internal const val RATING_HISTORY_TOGGLE_TAG: String = "rating-history-toggle"
internal const val RATING_BANNER_TAG: String = "rating-recalculated-banner"
internal const val RATING_BANNER_CLOSE_TAG: String = "rating-recalculated-close"
internal const val RATING_LOCKED_TAG: String = "rating-locked"
internal const val RATING_TURN_ON_PLAYED_TAG: String = "rating-turn-on-played"
internal const val RATING_FOOTER_TAG: String = "rating-footer"
internal const val RATING_PAGE_TAG: String = "rating-page"
internal const val RATING_MEASURES_TAG: String = "rating-measures"

private const val RATING_ANNOUNCE_KEY = "rating"
private const val CHART_SESSIONS = 24

/** The widest the page's content gets on a wide screen. */
private val PageMaxWidth: Dp = 640.dp

private val CardShape = RoundedCornerShape(14.dp)

/**
 * Everything the Runout Rating page shows.
 *
 * @property loaded False until the first numbers are in.
 * @property rating The rating (locked, with its shot count, while fewer than 20 shots are usable).
 * @property history The rating at the end of each session, oldest first.
 * @property skippedShots How many times the player chose *Skip, don't record* (Pro).
 * @property placedMadeShots Made shots with the cue ball placed or taken from a photo, for *What it measures*.
 * @property playedOn Whether *Next* already records what was played.
 * @property nowEpochMs The time the ages are measured at.
 */
internal data class RatingPageState(
    val loaded: Boolean,
    val rating: RatingResult?,
    val history: List<RatingSnapshot>,
    val skippedShots: Int,
    val placedMadeShots: Int,
    val playedOn: Boolean,
    val nowEpochMs: Long,
)

/**
 * The Runout Rating page: the figure with its range and state, the scale, how sure the rating is, its history, what it
 * measures and how it is worked out. Under 20 shots the fit used it is the locked page. The page says whose measure the
 * rating is, names no other rating, and offers no way to share it.
 *
 * @param onShown Called once when a rating (not the locked one) has been put on the page: the app notes the physics
 * version it was shown under.
 * @param onTurnOnPlayed Switches *Next* to record what was played.
 */
@Composable
internal fun RunoutRatingScreen(
    state: RatingPageState,
    displayMode: AppDisplayMode,
    onShown: () -> Unit,
    onTurnOnPlayed: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val pro = displayMode == AppDisplayMode.PRO
    val firstLoad = rememberLoaderState(waiting = !state.loaded)
    if (!state.loaded || firstLoad.shown) {
        ScreenLoader(
            state = firstLoad,
            phrase = LoadingPhrases.WORKING_OUT_RATING,
            modifier = modifier,
            announceKey = RATING_ANNOUNCE_KEY,
        )
        return
    }
    val rating = state.rating
    // Whether the rating was worked out again under newer physics is what it was when the page opened: showing the page
    // notes the version, and the banner stays and the change line stays hidden for as long as the page is open.
    var recalculatedAtOpen by remember { mutableStateOf<Boolean?>(null) }
    var bannerOpen by remember { mutableStateOf(true) }
    val unlocked = rating?.rating != null
    LaunchedEffect(unlocked) {
        if (unlocked && recalculatedAtOpen == null) {
            recalculatedAtOpen = rating?.recalculated == true
            onShown()
        }
    }
    Box(modifier = modifier.fillMaxSize().testTag(RATING_PAGE_TAG), contentAlignment = Alignment.TopCenter) {
        Column(
            modifier = Modifier
                .widthIn(max = PageMaxWidth)
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = RunoutSpacing.Margin, vertical = RunoutSpacing.Card),
            verticalArrangement = Arrangement.spacedBy(RunoutSpacing.Section),
        ) {
            if (recalculatedAtOpen == true && bannerOpen) {
                RecalculatedBanner(onClose = { bannerOpen = false })
            }
            if (rating == null || rating.rating == null) {
                LockedHero(shots = rating?.shotsUsed ?: 0, playedOn = state.playedOn, onTurnOnPlayed = onTurnOnPlayed)
            } else {
                HeroCard(rating, state.nowEpochMs, changeHidden = recalculatedAtOpen == true)
                Column(verticalArrangement = Arrangement.spacedBy(RunoutSpacing.Section)) {
                    ScaleBar(rating, pro)
                    HowSureSection(rating)
                    HistorySection(state.history, pro)
                    WhatItMeasuresSection(state.placedMadeShots)
                }
            }
            HowWorkedOutSection(rating, pro, state.skippedShots)
            Text(
                text = RunoutRatingWording.FOOTER,
                modifier = Modifier.testTag(RATING_FOOTER_TAG),
                style = MaterialTheme.typography.bodySmall,
                color = RunoutColors.TextSecondary,
            )
        }
    }
}

@Composable
private fun RecalculatedBanner(onClose: () -> Unit) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .testTag(RATING_BANNER_TAG)
            .semantics { liveRegion = LiveRegionMode.Polite },
        shape = CardShape,
        colors = CardDefaults.cardColors(containerColor = RunoutColors.SurfaceMid),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(start = RunoutSpacing.Margin, top = RunoutSpacing.Element, bottom = RunoutSpacing.Element),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(RunoutSpacing.Card),
        ) {
            RunoutVectorIcon(RunoutIcon.INFO, RunoutColors.TextPrimary, Modifier.size(20.dp))
            Text(
                text = RunoutRatingWording.RECALCULATED_BANNER,
                modifier = Modifier.weight(1f),
                style = MaterialTheme.typography.bodySmall,
                color = RunoutColors.TextPrimary,
            )
            Box(
                modifier = Modifier
                    .defaultMinSize(minWidth = RunoutSpacing.MinTouchTarget, minHeight = RunoutSpacing.MinTouchTarget)
                    .clip(CircleShape)
                    .testTag(RATING_BANNER_CLOSE_TAG)
                    .semantics { contentDescription = "Close" }
                    .clickable(role = Role.Button, onClick = onClose),
                contentAlignment = Alignment.Center,
            ) {
                RunoutVectorIcon(RunoutIcon.CLOSE, RunoutColors.TextPrimary, Modifier.size(20.dp))
            }
        }
    }
}

/** The hero card of a locked page: the label, a lock and the progress, then the own-measure line. */
@Composable
private fun LockedHero(shots: Int, playedOn: Boolean, onTurnOnPlayed: () -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth().testTag(RATING_LOCKED_TAG),
        shape = CardShape,
        colors = CardDefaults.cardColors(containerColor = RunoutColors.SurfaceLow),
        border = BorderStroke(1.dp, RunoutColors.SurfaceHigh),
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(RunoutSpacing.Margin),
            verticalArrangement = Arrangement.spacedBy(RunoutSpacing.Element),
        ) {
            Text(
                text = RunoutRatingWording.NAME,
                style = MaterialTheme.typography.titleSmall,
                color = RunoutColors.TextSecondary,
            )
            Row(verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(RunoutSpacing.Element)) {
                LockMark(tint = RunoutColors.TextPrimary, modifier = Modifier.size(24.dp))
                Text(
                    text = RunoutRatingWording.LOCKED_TITLE,
                    style = MaterialTheme.typography.titleMedium,
                    color = RunoutColors.TextPrimary,
                )
            }
            Column(
                modifier = Modifier.semantics(mergeDescendants = true) {
                    contentDescription = RunoutRatingWording.lockedProgress(shots)
                },
                verticalArrangement = Arrangement.spacedBy(RunoutSpacing.Element),
            ) {
                Text(
                    text = RunoutRatingWording.lockedProgress(shots),
                    style = MaterialTheme.typography.bodySmall,
                    color = RunoutColors.TextPrimary,
                )
                LinearProgressIndicator(
                    progress = { shots.coerceIn(0, RunoutRating.UNLOCK_SHOTS).toFloat() / RunoutRating.UNLOCK_SHOTS },
                    modifier = Modifier.fillMaxWidth().height(4.dp),
                    color = RunoutColors.PrimaryCyan,
                    trackColor = RunoutColors.SurfaceHigh,
                )
            }
            Text(
                text = RunoutRatingWording.LOCKED_HELP,
                style = MaterialTheme.typography.bodySmall,
                color = RunoutColors.TextSecondary,
            )
            if (!playedOn) {
                TextButton(
                    onClick = onTurnOnPlayed,
                    modifier = Modifier.defaultMinSize(minHeight = RunoutSpacing.MinTouchTarget).testTag(RATING_TURN_ON_PLAYED_TAG),
                ) {
                    Text(RunoutRatingWording.TURN_ON_PLAYED, fontWeight = FontWeight.SemiBold)
                }
            }
            Text(
                text = RunoutRatingWording.PAGE_OWN_MEASURE,
                modifier = Modifier.padding(top = RunoutSpacing.Card - RunoutSpacing.Element),
                style = MaterialTheme.typography.bodySmall,
                color = RunoutColors.TextSecondary,
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun HeroCard(result: RatingResult, nowEpochMs: Long, changeHidden: Boolean) {
    val figure = checkNotNull(result.rating) { "The hero card shows an unlocked rating." }
    val stale = if (result.stale) result.newestShotEpochMs?.let { RunoutRatingWording.fromMonth(it, nowEpochMs) } else null
    val change = if (changeHidden) null else result.changeSinceLastSession
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .testTag(RATING_HERO_TAG)
            .semantics(mergeDescendants = true) {
                contentDescription = RunoutRatingWording.heroDescription(result, stale, showChange = change != null)
            },
        shape = CardShape,
        colors = CardDefaults.cardColors(containerColor = RunoutColors.SurfaceLow),
        border = BorderStroke(1.dp, RunoutColors.SurfaceHigh),
    ) {
        Column(modifier = Modifier.fillMaxWidth().padding(RunoutSpacing.Margin)) {
            Text(
                text = RunoutRatingWording.NAME,
                style = MaterialTheme.typography.titleSmall,
                color = RunoutColors.TextSecondary,
            )
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(RunoutSpacing.Element),
                verticalArrangement = Arrangement.spacedBy(RunoutSpacing.Micro),
            ) {
                // The figure stays on one line; the plus-minus and the pills wrap under it when the row is too narrow.
                Text(
                    text = RunoutRatingWording.figure(figure),
                    modifier = Modifier.align(Alignment.CenterVertically).testTag(RATING_FIGURE_TAG),
                    style = MaterialTheme.typography.headlineLarge.copy(fontFeatureSettings = "tnum"),
                    fontWeight = FontWeight.SemiBold,
                    color = RunoutColors.TextPrimary,
                    maxLines = 1,
                    softWrap = false,
                )
                if (result.state != RatingState.SETTLED) {
                    result.plusMinus?.let {
                        Text(
                            text = RunoutRatingWording.plusMinus(it),
                            modifier = Modifier.align(Alignment.CenterVertically).testTag(RATING_PLUS_MINUS_TAG),
                            style = MaterialTheme.typography.titleMedium.copy(fontFeatureSettings = "tnum"),
                            color = RunoutColors.TextPrimary,
                        )
                    }
                }
                RatingStatePill(
                    RunoutRatingWording.stateWord(result.state),
                    Modifier.align(Alignment.CenterVertically).testTag(RATING_PILL_TAG),
                )
                if (stale != null) {
                    RatingStatePill(stale, Modifier.align(Alignment.CenterVertically).testTag(RATING_STALE_PILL_TAG))
                }
            }
            Text(
                text = RunoutRatingWording.countLine(result.shotsUsed),
                modifier = Modifier.padding(top = RunoutSpacing.Micro),
                style = MaterialTheme.typography.bodySmall,
                color = RunoutColors.TextSecondary,
            )
            if (stale != null && result.newestShotEpochMs != null) {
                Text(
                    text = RunoutRatingWording.staleLine(result.newestShotEpochMs!!, nowEpochMs),
                    style = MaterialTheme.typography.bodySmall,
                    color = RunoutColors.TextSecondary,
                )
            }
            RunoutRatingWording.changeLine(change)?.let { line ->
                Row(
                    modifier = Modifier.padding(top = RunoutSpacing.Micro).testTag(RATING_CHANGE_TAG),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(RunoutSpacing.Micro),
                ) {
                    val value = change ?: 0.0
                    if (kotlin.math.abs(value) >= 0.05) ChangeArrow(up = value > 0)
                    Text(text = line, style = MaterialTheme.typography.bodySmall, color = RunoutColors.TextPrimary)
                }
            }
            Text(
                text = RunoutRatingWording.PAGE_OWN_MEASURE,
                modifier = Modifier.padding(top = RunoutSpacing.Card),
                style = MaterialTheme.typography.bodySmall,
                color = RunoutColors.TextSecondary,
            )
        }
    }
}

/** A 16 dp arrow, up or down, in the text colour: green and red are kept for the make tiers. Decorative. */
@Composable
private fun ChangeArrow(up: Boolean) {
    Canvas(modifier = Modifier.size(16.dp).clearAndSetSemantics { }) {
        val w = size.width
        val h = size.height
        val stroke = w * 0.11f
        val tip = if (up) h * 0.18f else h * 0.82f
        val tail = if (up) h * 0.82f else h * 0.18f
        val head = if (up) h * 0.42f else h * 0.58f
        drawLine(RunoutColors.TextPrimary, Offset(w * 0.5f, tail), Offset(w * 0.5f, tip), strokeWidth = stroke, cap = StrokeCap.Round)
        drawLine(RunoutColors.TextPrimary, Offset(w * 0.5f, tip), Offset(w * 0.24f, head), strokeWidth = stroke, cap = StrokeCap.Round)
        drawLine(RunoutColors.TextPrimary, Offset(w * 0.5f, tip), Offset(w * 0.76f, head), strokeWidth = stroke, cap = StrokeCap.Round)
    }
}

/**
 * The scale bar: a track from 0 to 999.9, the likely range as a band and the rating as a marker. Pro adds ticks at the
 * three starting profiles. The end labels move above the track when the band would reach them.
 */
@Composable
private fun ScaleBar(result: RatingResult, pro: Boolean) {
    val figure = result.rating ?: return
    val scaleMax = RunoutRating.MAX_RATING
    val markerFraction = (figure / scaleMax).toFloat().coerceIn(0f, 1f)
    val low = ((result.range?.low ?: figure) / scaleMax).toFloat().coerceIn(0f, 1f)
    val high = ((result.range?.high ?: figure) / scaleMax).toFloat().coerceIn(0f, 1f)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .testTag(RATING_SCALE_BAR_TAG)
            .semantics(mergeDescendants = true) { contentDescription = RunoutRatingWording.scaleDescription(result, pro) },
    ) {
        BoxWithConstraints(modifier = Modifier.fillMaxWidth().height(48.dp)) {
            val width = maxWidth
            val density = LocalDensity.current
            val minGap = 44.dp
            // An end label that the band (or the marker) would reach moves above the track.
            val leftAbove = low * width.value < minGap.value * 0.7f
            val rightAbove = (1f - high) * width.value < minGap.value
            val markerPx = with(density) { 6.dp.toPx() }
            Canvas(modifier = Modifier.fillMaxSize().clearAndSetSemantics { }) {
                val w = size.width
                val y = size.height / 2f
                val trackHeight = 4.dp.toPx()
                drawRoundRect(
                    color = RunoutColors.SurfaceHigh,
                    topLeft = Offset(0f, y - trackHeight / 2f),
                    size = androidx.compose.ui.geometry.Size(w, trackHeight),
                    cornerRadius = androidx.compose.ui.geometry.CornerRadius(trackHeight / 2f),
                )
                val bandHeight = 12.dp.toPx()
                drawRoundRect(
                    color = RunoutColors.PrimaryCyan.copy(alpha = 0.32f),
                    topLeft = Offset(low * w, y - bandHeight / 2f),
                    size = androidx.compose.ui.geometry.Size(max((high - low) * w, 2.dp.toPx()), bandHeight),
                    cornerRadius = androidx.compose.ui.geometry.CornerRadius(bandHeight / 2f),
                )
                if (pro) {
                    RatingStartingProfileTicks.forEach { (_, at) ->
                        val x = (at / scaleMax).toFloat() * w
                        drawLine(RunoutColors.TextSecondary, Offset(x, y + 8.dp.toPx()), Offset(x, y + 16.dp.toPx()), strokeWidth = 1.dp.toPx())
                    }
                }
                val x = markerFraction * w
                drawCircle(RunoutColors.Background, radius = markerPx + 2.dp.toPx(), center = Offset(x, y))
                drawCircle(RunoutColors.PrimaryCyan, radius = markerPx, center = Offset(x, y))
            }
            Text(
                text = RunoutRatingWording.SCALE_MIN,
                modifier = Modifier.align(if (leftAbove) Alignment.TopStart else Alignment.BottomStart),
                style = MaterialTheme.typography.labelSmall,
                color = RunoutColors.TextSecondary,
            )
            Text(
                text = RunoutRatingWording.SCALE_MAX,
                modifier = Modifier.align(if (rightAbove) Alignment.TopEnd else Alignment.BottomEnd),
                style = MaterialTheme.typography.labelSmall,
                color = RunoutColors.TextSecondary,
            )
        }
        if (pro) {
            TickLabels(
                fractions = RatingStartingProfileTicks.map { (it.second / scaleMax).toFloat() },
                modifier = Modifier.fillMaxWidth(),
            ) {
                RatingStartingProfileTicks.forEach { (level, _) ->
                    Text(
                        text = RunoutRatingWording.startLabel(level),
                        style = MaterialTheme.typography.labelSmall,
                        color = RunoutColors.TextSecondary,
                    )
                }
            }
        }
    }
}

private val RatingStartingProfileTicks: List<Pair<com.runout.engine.model.ExperienceLevel, Double>> =
    RunoutRatingWording.STARTING_PROFILES.map { (level, at) -> level to at.toDouble() }

/**
 * Lays the labels of the starting-profile ticks under the track, each centred on its tick and kept inside the row. A
 * label that would touch an earlier one on its line goes on a second line.
 */
@Composable
private fun TickLabels(fractions: List<Float>, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    val gap = with(LocalDensity.current) { 8.dp.roundToPx() }
    Layout(content = content, modifier = modifier) { measurables, constraints ->
        val width = constraints.maxWidth
        val placeables = measurables.map { it.measure(Constraints(maxWidth = (width * 0.36f).toInt())) }
        val xs = placeables.mapIndexed { i, p ->
            (fractions[i] * width - p.width / 2f).toInt().coerceIn(0, max(0, width - p.width))
        }
        val rows = IntArray(placeables.size)
        for (i in placeables.indices) {
            val touchesFirstLine = (0 until i).any { j ->
                rows[j] == 0 && xs[i] < xs[j] + placeables[j].width + gap && xs[j] < xs[i] + placeables[i].width + gap
            }
            rows[i] = if (touchesFirstLine) 1 else 0
        }
        val rowHeight = placeables.maxOfOrNull { it.height } ?: 0
        val rowCount = (rows.maxOrNull() ?: 0) + 1
        layout(width, rowHeight * rowCount) {
            placeables.forEachIndexed { i, p -> p.placeRelative(xs[i], rows[i] * rowHeight) }
        }
    }
}

@Composable
private fun SectionHeader(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.titleMedium,
        fontWeight = FontWeight.SemiBold,
        color = RunoutColors.TextPrimary,
    )
}

@Composable
private fun HowSureSection(result: RatingResult) {
    Column(verticalArrangement = Arrangement.spacedBy(RunoutSpacing.Element)) {
        SectionHeader(RunoutRatingWording.HOW_SURE)
        Column(
            modifier = Modifier.semantics(mergeDescendants = true) {
                contentDescription = RunoutRatingWording.stepsDescription(result) + " " + RunoutRatingWording.stateText(result).orEmpty()
            },
            verticalArrangement = Arrangement.spacedBy(RunoutSpacing.Element),
        ) {
            StepsRow(result.state)
            RunoutRatingWording.rangeLine(result)?.let {
                Text(
                    text = it,
                    modifier = Modifier.testTag(RATING_RANGE_TAG),
                    style = MaterialTheme.typography.bodyMedium,
                    color = RunoutColors.TextPrimary,
                )
            }
            RunoutRatingWording.stateText(result)?.let {
                Text(
                    text = it,
                    modifier = Modifier.testTag(RATING_STATE_TEXT_TAG),
                    style = MaterialTheme.typography.bodySmall,
                    color = RunoutColors.TextPrimary,
                )
            }
        }
        RunoutRatingWording.progressLine(result)?.let { line ->
            Column(verticalArrangement = Arrangement.spacedBy(RunoutSpacing.Element)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = line,
                        modifier = Modifier.weight(1f, fill = false).testTag(RATING_PROGRESS_TAG),
                        style = MaterialTheme.typography.bodySmall,
                        color = RunoutColors.TextPrimary,
                    )
                    if (result.progress?.cutsTarget?.let { it > 0 } == true) {
                        GlossaryInfoButton(
                            term = RunoutRatingWording.CUTS_TERM,
                            explanation = RunoutRatingWording.CUTS_EXPLANATION,
                            contentDescription = "More information: ${RunoutRatingWording.CUTS_TERM}",
                        )
                    }
                }
                LinearProgressIndicator(
                    progress = { RunoutRatingWording.progressFraction(result) },
                    modifier = Modifier.fillMaxWidth().height(4.dp).clearAndSetSemantics { },
                    color = RunoutColors.PrimaryCyan,
                    trackColor = RunoutColors.SurfaceHigh,
                )
            }
        }
    }
}

/** The three steps: a reached one is a filled circle with a check, the current one a filled circle in bold, a later one an outline. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun StepsRow(current: RatingState) {
    val index = RunoutRatingWording.STEPS.indexOf(current)
    FlowRow(
        modifier = Modifier.fillMaxWidth().testTag(RATING_STEPS_TAG),
        horizontalArrangement = Arrangement.spacedBy(RunoutSpacing.Margin),
        verticalArrangement = Arrangement.spacedBy(RunoutSpacing.Element),
    ) {
        RunoutRatingWording.STEPS.forEachIndexed { i, step ->
            Row(
                modifier = Modifier.align(Alignment.CenterVertically),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(RunoutSpacing.Element),
            ) {
                Box(
                    modifier = Modifier
                        .size(16.dp)
                        .clip(CircleShape)
                        .then(
                            if (i <= index) {
                                Modifier.background(RunoutColors.PrimaryCyan)
                            } else {
                                Modifier.border(2.dp, RunoutColors.SurfaceHigh, CircleShape)
                            },
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    if (i < index) RunoutVectorIcon(RunoutIcon.CHECK, RunoutColors.OnPrimary, Modifier.size(12.dp))
                }
                Text(
                    text = RunoutRatingWording.stepWord(step),
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = if (i == index) FontWeight.SemiBold else FontWeight.Normal,
                    color = if (i <= index) RunoutColors.TextPrimary else RunoutColors.TextSecondary,
                )
            }
        }
    }
}

@Composable
private fun HistorySection(history: List<RatingSnapshot>, pro: Boolean) {
    var asList by remember { mutableStateOf(false) }
    Column(verticalArrangement = Arrangement.spacedBy(RunoutSpacing.Element)) {
        SectionHeader(RunoutRatingWording.OVER_TIME)
        if (history.size < 2) {
            Text(
                text = RunoutRatingWording.HISTORY_STARTS_LATER,
                style = MaterialTheme.typography.bodyMedium,
                color = RunoutColors.TextPrimary,
            )
        } else {
            if (asList) {
                Column(modifier = Modifier.testTag(RATING_HISTORY_LIST_TAG), verticalArrangement = Arrangement.spacedBy(RunoutSpacing.Micro)) {
                    history.asReversed().forEach {
                        Text(
                            text = RunoutRatingWording.historyRow(it, pro),
                            style = MaterialTheme.typography.bodyMedium.copy(fontFeatureSettings = "tnum"),
                            color = RunoutColors.TextPrimary,
                        )
                    }
                }
            } else {
                RatingChart(history.takeLast(CHART_SESSIONS), summary = RunoutRatingWording.chartSummary(history))
            }
            TextButton(
                onClick = { asList = !asList },
                modifier = Modifier.defaultMinSize(minHeight = RunoutSpacing.MinTouchTarget).testTag(RATING_HISTORY_TOGGLE_TAG),
            ) {
                Text(
                    text = if (asList) RunoutRatingWording.SHOW_AS_CHART else RunoutRatingWording.SHOW_AS_LIST,
                    fontWeight = FontWeight.SemiBold,
                )
            }
        }
    }
}

/**
 * The line chart of the rating at the end of each session: the line, a dot a session (the latest larger and labelled), the
 * likely range as a band behind the line, three grid lines with their values, dates under the first and last points and a
 * dashed line where the rating was worked out again under newer physics. It is one node for a screen reader, and not
 * interactive.
 */
@Composable
internal fun RatingChart(snapshots: List<RatingSnapshot>, summary: String, modifier: Modifier = Modifier) {
    val measurer = rememberTextMeasurer()
    val labelStyle = MaterialTheme.typography.labelSmall.copy(color = RunoutColors.TextSecondary)
    val valueStyle = MaterialTheme.typography.labelMedium.copy(color = RunoutColors.TextPrimary)
    // The vertical span covers the line and its band, and is at least 200 so a small move does not look like a leap.
    val bandLow = snapshots.minOf { it.rating - it.plusMinus }
    val bandHigh = snapshots.maxOf { it.rating + it.plusMinus }
    val lineLow = snapshots.minOf { it.rating }
    val lineHigh = snapshots.maxOf { it.rating }
    var low = min(lineLow, max(bandLow, lineLow - 100.0))
    var high = max(lineHigh, min(bandHigh, lineHigh + 100.0))
    if (high - low < MIN_CHART_SPAN) {
        val middle = (high + low) / 2.0
        low = middle - MIN_CHART_SPAN / 2.0
        high = middle + MIN_CHART_SPAN / 2.0
    }
    if (low < RunoutRating.MIN_RATING) {
        high += RunoutRating.MIN_RATING - low
        low = RunoutRating.MIN_RATING
    }
    if (high > RunoutRating.MAX_RATING) {
        low -= high - RunoutRating.MAX_RATING
        high = RunoutRating.MAX_RATING
    }
    low = max(low, RunoutRating.MIN_RATING)
    val span = high - low
    val recalculatedAt = snapshots.indices.firstOrNull { it > 0 && snapshots[it].physicsVersion != snapshots[it - 1].physicsVersion }
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(160.dp)
            .testTag(RATING_CHART_TAG)
            .semantics { contentDescription = summary },
    ) {
        Canvas(modifier = Modifier.fillMaxSize().clearAndSetSemantics { }) {
            val leftMargin = 36.dp.toPx()
            val rightMargin = 28.dp.toPx()
            val topMargin = 16.dp.toPx()
            val bottomMargin = 18.dp.toPx()
            val plotWidth = size.width - leftMargin - rightMargin
            val plotHeight = size.height - topMargin - bottomMargin
            fun x(i: Int): Float = leftMargin + if (snapshots.size == 1) plotWidth / 2f else plotWidth * i / (snapshots.size - 1)
            fun y(value: Double): Float = topMargin + plotHeight * (1f - ((value - low) / span).toFloat().coerceIn(0f, 1f))

            // Three grid lines with their values on the left.
            for (g in 0..2) {
                val value = low + span * g / 2.0
                val gy = y(value)
                drawLine(RunoutColors.SurfaceHigh, Offset(leftMargin, gy), Offset(size.width - rightMargin, gy), strokeWidth = 1.dp.toPx())
                val text = measurer.measure(value.roundToInt().toString(), labelStyle)
                drawText(text, topLeft = Offset(0f, gy - text.size.height / 2f))
            }
            // The likely range behind the line.
            val band = Path()
            snapshots.forEachIndexed { i, s ->
                val by = y(s.rating + s.plusMinus)
                if (i == 0) band.moveTo(x(i), by) else band.lineTo(x(i), by)
            }
            for (i in snapshots.indices.reversed()) band.lineTo(x(i), y(snapshots[i].rating - snapshots[i].plusMinus))
            band.close()
            drawPath(band, RunoutColors.PrimaryCyan.copy(alpha = 0.16f))
            // Where the rating was worked out again.
            if (recalculatedAt != null) {
                val rx = (x(recalculatedAt) + x(recalculatedAt - 1)) / 2f
                drawLine(
                    RunoutColors.TextSecondary,
                    Offset(rx, topMargin),
                    Offset(rx, topMargin + plotHeight),
                    strokeWidth = 1.dp.toPx(),
                    pathEffect = PathEffect.dashPathEffect(floatArrayOf(6.dp.toPx(), 4.dp.toPx())),
                )
                val label = measurer.measure(RunoutRatingWording.RECALCULATED_LABEL, labelStyle)
                val lx = (rx + 4.dp.toPx()).coerceAtMost(size.width - label.size.width)
                drawText(label, topLeft = Offset(lx, 0f))
            }
            // The line and its dots.
            val line = Path()
            snapshots.forEachIndexed { i, s -> if (i == 0) line.moveTo(x(i), y(s.rating)) else line.lineTo(x(i), y(s.rating)) }
            drawPath(line, RunoutColors.PrimaryCyan, style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
            snapshots.forEachIndexed { i, s ->
                val latest = i == snapshots.lastIndex
                drawCircle(RunoutColors.PrimaryCyan, radius = (if (latest) 4.dp else 3.dp).toPx(), center = Offset(x(i), y(s.rating)))
            }
            // The latest value, labelled above its dot.
            val latestSnapshot = snapshots.last()
            val valueText = measurer.measure(RunoutRatingWording.figure(latestSnapshot.rating), valueStyle)
            val vx = (x(snapshots.lastIndex) - valueText.size.width / 2f).coerceIn(0f, size.width - valueText.size.width)
            val vy = (y(latestSnapshot.rating) - 6.dp.toPx() - valueText.size.height).coerceAtLeast(0f)
            drawText(valueText, topLeft = Offset(vx, vy))
            // Dates under the first and last points.
            val first = measurer.measure(RunoutRatingWording.chartDate(snapshots.first().sessionEndEpochMs), labelStyle)
            val last = measurer.measure(RunoutRatingWording.chartDate(latestSnapshot.sessionEndEpochMs), labelStyle)
            val dateY = size.height - first.size.height.toFloat()
            drawText(first, topLeft = Offset((x(0) - first.size.width / 2f).coerceAtLeast(0f), dateY))
            drawText(last, topLeft = Offset((x(snapshots.lastIndex) - last.size.width / 2f).coerceAtMost(size.width - last.size.width), dateY))
        }
    }
}

private const val MIN_CHART_SPAN: Double = 200.0

@Composable
private fun WhatItMeasuresSection(placedMadeShots: Int) {
    Column(verticalArrangement = Arrangement.spacedBy(RunoutSpacing.Element), modifier = Modifier.testTag(RATING_MEASURES_TAG)) {
        SectionHeader(RunoutRatingWording.WHAT_IT_MEASURES)
        RunoutRatingWording.whatItMeasures(placedMadeShots, controlJoined = false).forEach {
            Text(text = it, style = MaterialTheme.typography.bodyMedium, color = RunoutColors.TextPrimary)
        }
    }
}

@Composable
private fun HowWorkedOutSection(result: RatingResult?, pro: Boolean, skippedShots: Int) {
    val units = LocalUnitSystem.current
    CollapsibleSectionCard(title = RunoutRatingWording.HOW_WORKED_OUT, modifier = Modifier.testTag(RATING_HOW_TAG), initiallyExpanded = false) {
        RunoutRatingWording.HOW_LINES.forEach {
            Text(text = it, style = MaterialTheme.typography.bodySmall, color = RunoutColors.TextPrimary)
        }
        if (pro && result != null) {
            RunoutRatingWording.proLines(result, units, skippedShots).forEach {
                Text(text = it, style = MaterialTheme.typography.bodySmall, color = RunoutColors.TextSecondary)
            }
        }
    }
}

internal const val RATING_HOW_TAG: String = "rating-how"

