package com.runout.app.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.runout.app.planning.PlanFigures
import com.runout.app.profile.StatsUnlock
import com.runout.engine.model.ExperienceLevel
import com.runout.engine.planner.ShotDifficultyTier
import kotlin.math.max

/** Test tag of the plan-at-a-glance card. */
internal const val PLAN_GLANCE_CARD_TAG: String = "plan-glance-card"

/** Test tags of the card's two rings. */
internal const val PLAN_RING_MAKE_TAG: String = "plan-ring-make"
internal const val PLAN_RING_POSITION_TAG: String = "plan-ring-position"

/** Test tag of the card's unlock line. */
internal const val PLAN_GLANCE_UNLOCK_TAG: String = "plan-glance-unlock"

/** Test tag of the card's run-out block. */
internal const val PLAN_GLANCE_RUNOUT_TAG: String = "plan-glance-runout"

/** The card is laid out side by side from this inner width and below this font scale; otherwise it stacks. */
private val SideBySideMinInnerWidth: Dp = 296.dp
private const val SideBySideMaxFontScale: Float = 1.3f

private val RingSize: Dp = 64.dp
private val RingGap: Dp = 12.dp

/**
 * What the plan-at-a-glance card shows.
 *
 * @property figures The figures of the plan on screen, `null` while the first plan of a table is worked out.
 * @property experience The skill level the player chose at setup (the level series' name).
 * @property simple Simple words ("about 60 %", no you figures) or Pro's numbers.
 * @property showRunoutChance The "Show run-out chance" default: off leaves the run-out block out.
 * @property unlock Whether the player's own figures are unlocked, and how far along they are.
 * @property loading The planner's wait: figures of a plan being redone stay, dimmed, with the loader beside them.
 * @property doesNotWorkAsSet The shot on the table is an edit that does not play as set: no figures, only the words.
 * @property stale The figures are those of an earlier plan, kept while the table is planned again.
 */
internal data class PlanGlanceState(
    val figures: PlanFigures?,
    val experience: ExperienceLevel,
    val simple: Boolean,
    val showRunoutChance: Boolean,
    val unlock: StatsUnlock,
    val loading: PlanLoading = PlanLoading.Idle,
    val doesNotWorkAsSet: Boolean = false,
    val stale: Boolean = false,
) {
    /** The figures on screen are not the plan's own right now (a plan is being redone): they are dimmed. */
    val dimmed: Boolean
        get() = stale || loading.dimsFigures
}

/**
 * The card above the table: two rings (the plan's average Make and average Position per shot, at the player's level, and
 * once the stats are unlocked the player's own as a dashed inner arc), the run-out chance, the skill level that is likely to
 * run the plan out and, until the stats are unlocked, how far the player is from unlocking them.
 *
 * The card is one button that opens the breakdown ([onOpenBreakdown]); the `ⓘ` and the unlock line are separate targets.
 */
@Composable
internal fun PlanGlanceCard(
    state: PlanGlanceState,
    onOpenBreakdown: () -> Unit,
    onOpenUnlock: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val glance = state.figures?.glance?.takeIf { !state.doesNotWorkAsSet }
    val settled = state.unlock.settled
    val description = when {
        state.doesNotWorkAsSet -> "Plan at a glance. ${PlanGlanceWording.NOT_WORKING_AS_SET}. Double-tap for the plan breakdown."
        glance != null -> PlanGlanceWording.cardDescription(glance, state.experience, state.simple, state.showRunoutChance, settled)
        else -> "Plan at a glance. ${PlanGlanceWording.PLANNING}"
    }
    Card(
        onClick = onOpenBreakdown,
        modifier = modifier
            .fillMaxWidth()
            .testTag(PLAN_GLANCE_CARD_TAG)
            .semantics(mergeDescendants = true) {
                contentDescription = description
                role = Role.Button
            },
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = RunoutColors.SurfaceLow),
        border = BorderStroke(1.dp, RunoutColors.SurfaceHigh),
    ) {
        BoxWithConstraints(modifier = Modifier.fillMaxWidth().padding(RunoutSpacing.Margin)) {
            val sideBySide = maxWidth >= SideBySideMinInnerWidth && LocalDensity.current.fontScale < SideBySideMaxFontScale
            Box(modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(RunoutSpacing.Element),
                ) {
                    if (sideBySide) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(RunoutSpacing.Card),
                        ) {
                            RingsBlock(state, glance, settled)
                            Column(modifier = Modifier.weight(1f).padding(end = 24.dp)) {
                                TextBlock(state, glance, settled)
                            }
                        }
                    } else {
                        RingsBlock(state, glance, settled, centered = true)
                        Column(modifier = Modifier.fillMaxWidth().padding(end = 24.dp)) {
                            TextBlock(state, glance, settled)
                        }
                    }
                    FooterLine(state, glance, settled, onOpenUnlock)
                }
                // Decorative: the card itself is the button.
                TrailingChevron(modifier = Modifier.align(Alignment.TopEnd))
            }
        }
    }
}

@Composable
private fun RingsBlock(
    state: PlanGlanceState,
    glance: com.runout.engine.planner.PlanGlance?,
    settled: com.runout.app.profile.StatsSettled?,
    centered: Boolean = false,
) {
    val level = glance?.level
    val you = glance?.you
    val showYou = state.unlock.unlocked && you != null
    val lastBall = glance?.lastBallOnly == true
    Column(
        modifier = if (centered) Modifier.fillMaxWidth() else Modifier,
        horizontalAlignment = if (centered) Alignment.CenterHorizontally else Alignment.Start,
        verticalArrangement = Arrangement.spacedBy(RunoutSpacing.Micro),
    ) {
        Text(
            text = PlanGlanceWording.OVERLINE,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.SemiBold,
            color = RunoutColors.TextSecondary,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(RingGap), verticalAlignment = Alignment.Top) {
            RingWithCaption(
                name = "Make",
                level = level?.averageMake,
                you = if (showYou) you?.averageMake else null,
                lastBall = false,
                proYouCaption = if (!state.simple && showYou) you?.averageMake?.let { PlanGlanceWording.youCaption(it, settled) } else null,
                dimmed = state.dimmed,
                tag = PLAN_RING_MAKE_TAG,
            )
            RingWithCaption(
                name = "Position",
                level = level?.averagePosition,
                you = if (showYou && !lastBall) you?.averagePosition else null,
                lastBall = lastBall,
                proYouCaption = if (!state.simple && showYou && !lastBall) {
                    you?.averagePosition?.let { PlanGlanceWording.youCaption(it, settled) }
                } else {
                    null
                },
                dimmed = state.dimmed,
                tag = PLAN_RING_POSITION_TAG,
            )
        }
    }
}

@Composable
private fun RingWithCaption(
    name: String,
    level: Double?,
    you: Double?,
    lastBall: Boolean,
    proYouCaption: String?,
    dimmed: Boolean,
    tag: String,
) {
    val tier = level?.let(PlanGlanceWording::tier)
    Column(
        modifier = Modifier.dimmedWhileUpdating(dimmed),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(RunoutSpacing.Micro),
    ) {
        PlanRing(level = level, you = you, lastBall = lastBall, modifier = Modifier.testTag(tag))
        Text(
            text = buildAnnotatedString {
                withStyle(SpanStyle(color = RunoutColors.TextPrimary)) { append(name) }
                if (tier != null) {
                    withStyle(SpanStyle(color = RunoutColors.TextSecondary)) { append(" · ") }
                    withStyle(SpanStyle(color = shotDifficultyColor(tier), fontWeight = FontWeight.SemiBold)) { append(tier.label) }
                }
            },
            style = MaterialTheme.typography.labelMedium,
            textAlign = TextAlign.Center,
        )
        if (proYouCaption != null) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                SeriesSwatch(dashed = true, width = 12.dp, height = 2.dp)
                Text(
                    text = proYouCaption,
                    style = MaterialTheme.typography.labelSmall,
                    color = RunoutColors.TextPrimary,
                )
            }
        }
    }
}

/**
 * One ring: the level figure as a solid outer arc on a track, the player's own as a dashed arc just inside it (only when
 * [you] is given). Both start at 12 o'clock and run clockwise. The centre reads the level figure ("85 %"), "–" while there
 * is none, or "Last ball". The ring grows past 64 dp when large text needs the room, so nothing is clipped.
 */
@Composable
internal fun PlanRing(
    level: Double?,
    you: Double?,
    lastBall: Boolean,
    modifier: Modifier = Modifier,
) {
    val reduced = rememberReducedMotion()
    val spec = if (reduced) snap<Float>() else tween<Float>(durationMillis = 300)
    val levelSweep by animateFloatAsState(
        targetValue = if (lastBall) 0f else (level?.coerceIn(0.0, 1.0) ?: 0.0).toFloat(),
        animationSpec = spec,
        label = "ring-level",
    )
    val youSweep by animateFloatAsState(
        targetValue = (you?.coerceIn(0.0, 1.0) ?: 0.0).toFloat(),
        animationSpec = spec,
        label = "ring-you",
    )
    val density = LocalDensity.current
    val minSide = with(density) { RingSize.roundToPx() }
    val pad = with(density) { 10.dp.roundToPx() }
    val centreText = when {
        lastBall -> PlanGlanceWording.LAST_BALL
        level != null -> PlanGlanceWording.percent(level)
        else -> PlanGlanceWording.EMPTY_FIGURE
    }
    val centreStyle = if (lastBall) MaterialTheme.typography.labelSmall else MaterialTheme.typography.titleSmall
    val trackStroke = with(density) { 6.dp.toPx() }
    val youStroke = with(density) { 3.dp.toPx() }
    val hasYou = you != null
    Text(
        text = centreText,
        modifier = modifier
            // Drawn on the square the layout below makes; placed after it, the ring would shrink to the text's size.
            .drawBehind {
                drawRing(
                    levelSweep = levelSweep,
                    youSweep = youSweep,
                    hasYou = hasYou,
                    trackStroke = trackStroke,
                    youStroke = youStroke,
                    dash = 5.dp.toPx(),
                    gap = 3.dp.toPx(),
                )
            }
            // Square, 64 dp or as large as the figure needs.
            .layout { measurable, _ ->
                val placeable = measurable.measure(Constraints())
                val side = max(minSide, max(placeable.width, placeable.height) + 2 * pad)
                layout(side, side) {
                    placeable.placeRelative((side - placeable.width) / 2, (side - placeable.height) / 2)
                }
            },
        style = centreStyle.copy(fontFeatureSettings = "tnum"),
        fontWeight = FontWeight.Bold,
        color = if (lastBall) RunoutColors.PrimaryCyan else RunoutColors.TextPrimary,
        maxLines = 1,
        softWrap = false,
    )
}

private fun DrawScope.drawRing(
    levelSweep: Float,
    youSweep: Float,
    hasYou: Boolean,
    trackStroke: Float,
    youStroke: Float,
    dash: Float,
    gap: Float,
) {
    val outerInset = trackStroke / 2f
    val outerSize = Size(size.width - trackStroke, size.height - trackStroke)
    drawArc(
        color = RunoutColors.SurfaceHigh,
        startAngle = -90f,
        sweepAngle = 360f,
        useCenter = false,
        topLeft = Offset(outerInset, outerInset),
        size = outerSize,
        style = Stroke(width = trackStroke),
    )
    if (levelSweep > 0f) {
        drawArc(
            color = RunoutColors.LevelSeries,
            startAngle = -90f,
            sweepAngle = 360f * levelSweep,
            useCenter = false,
            topLeft = Offset(outerInset, outerInset),
            size = outerSize,
            style = Stroke(width = trackStroke, cap = StrokeCap.Round),
        )
    }
    if (hasYou && youSweep > 0f) {
        // Three dp inside the outer track.
        val inset = trackStroke + 3.dp.toPx() + youStroke / 2f
        drawArc(
            color = RunoutColors.YouSeries,
            startAngle = -90f,
            sweepAngle = 360f * youSweep,
            useCenter = false,
            topLeft = Offset(inset, inset),
            size = Size(size.width - 2 * inset, size.height - 2 * inset),
            style = Stroke(
                width = youStroke,
                cap = StrokeCap.Butt,
                pathEffect = PathEffect.dashPathEffect(floatArrayOf(dash, gap)),
            ),
        )
    }
}

/** A short line sample of a series: solid for the level, dashed for the player's own. */
@Composable
internal fun SeriesSwatch(dashed: Boolean, width: Dp, height: Dp, modifier: Modifier = Modifier) {
    val color = if (dashed) RunoutColors.YouSeries else RunoutColors.LevelSeries
    Canvas(modifier = modifier.size(width = width, height = height).clearAndSetSemantics { }) {
        val y = size.height / 2f
        drawLine(
            color = color,
            start = Offset(0f, y),
            end = Offset(size.width, y),
            strokeWidth = size.height,
            pathEffect = if (dashed) PathEffect.dashPathEffect(floatArrayOf(3.dp.toPx(), 2.dp.toPx())) else null,
        )
    }
}

@Composable
private fun TextBlock(
    state: PlanGlanceState,
    glance: com.runout.engine.planner.PlanGlance?,
    settled: com.runout.app.profile.StatsSettled?,
) {
    Column(verticalArrangement = Arrangement.spacedBy(RunoutSpacing.Element)) {
        when {
            state.doesNotWorkAsSet -> Text(
                text = PlanGlanceWording.NOT_WORKING_AS_SET,
                style = MaterialTheme.typography.bodySmall,
                fontWeight = FontWeight.SemiBold,
                color = RunoutColors.WarningAmber,
            )
            glance == null -> {
                // The first plan of a table (or the level series of this plan is still being played).
                if (state.figures == null) {
                    Text(
                        text = PlanGlanceWording.PLANNING,
                        style = MaterialTheme.typography.bodySmall,
                        color = RunoutColors.TextSecondary,
                    )
                } else {
                    Text(
                        text = PlanGlanceWording.WORKING_IT_OUT,
                        style = MaterialTheme.typography.bodySmall,
                        color = RunoutColors.TextSecondary,
                    )
                }
            }
            else -> {
                if (state.showRunoutChance) RunoutBlock(state, glance, settled)
                LevelBlock(state, glance)
            }
        }
    }
}

@Composable
private fun RunoutBlock(
    state: PlanGlanceState,
    glance: com.runout.engine.planner.PlanGlance,
    settled: com.runout.app.profile.StatsSettled?,
) {
    val chance = glance.level.runoutChance
    val label = PlanGlanceWording.runoutLabel(glance.shotsCounted, glance.coversWholeRack)
    Column(modifier = Modifier.testTag(PLAN_GLANCE_RUNOUT_TAG)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(text = label, style = MaterialTheme.typography.labelSmall, color = RunoutColors.TextSecondary)
            GlossaryInfoButton(
                term = AVERAGE_OR_RUNOUT_TERM,
                explanation = AVERAGE_OR_RUNOUT_EXPLANATION,
                contentDescription = "More information: $AVERAGE_OR_RUNOUT_TERM",
                compact = true,
            )
        }
        if (chance == null) {
            Text(
                text = PlanGlanceWording.WORKING_IT_OUT,
                style = MaterialTheme.typography.bodySmall,
                color = RunoutColors.TextSecondary,
            )
        } else {
            Text(
                text = buildAnnotatedString {
                    append(PlanGlanceWording.runoutFigure(chance, state.simple))
                    val you = glance.you?.runoutChance
                    if (!state.simple && state.unlock.unlocked && you != null) {
                        withStyle(SpanStyle(fontSize = MaterialTheme.typography.bodySmall.fontSize, fontWeight = FontWeight.Normal)) {
                            append(" · you ${PlanGlanceWording.percent(you)}")
                        }
                    }
                },
                modifier = Modifier.dimmedWhileUpdating(state.dimmed),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                color = RunoutColors.TextPrimary,
            )
        }
        InlineLoader(
            state = state.loading.inline,
            phrase = state.loading.phrase,
            announceKey = LoadingPhrases.PLAN_ANNOUNCE_KEY,
            style = MaterialTheme.typography.bodySmall,
        )
    }
}

@Composable
private fun LevelBlock(state: PlanGlanceState, glance: com.runout.engine.planner.PlanGlance) {
    Column(modifier = Modifier.dimmedWhileUpdating(state.dimmed)) {
        Text(
            text = PlanGlanceWording.levelLabel(glance.shotsCounted, glance.coversWholeRack),
            style = MaterialTheme.typography.labelSmall,
            color = RunoutColors.TextSecondary,
        )
        Text(
            text = if (glance.levelChances == null) PlanGlanceWording.WORKING_IT_OUT else PlanGlanceWording.levelValue(glance.likelyLevel),
            style = MaterialTheme.typography.bodySmall,
            fontWeight = FontWeight.SemiBold,
            color = if (glance.levelChances == null) RunoutColors.TextSecondary else RunoutColors.TextPrimary,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        if (state.unlock.unlocked) {
            val yours = glance.you?.runoutChance
            Text(
                text = if (yours != null) PlanGlanceWording.youLine(yours, state.simple) else PlanGlanceWording.WORKING_IT_OUT,
                style = MaterialTheme.typography.bodySmall,
                color = if (yours != null) RunoutColors.TextPrimary else RunoutColors.TextSecondary,
            )
        }
    }
}

/** The row under the card's content: the legend once the stats are unlocked, otherwise the unlock line. */
@Composable
private fun FooterLine(
    state: PlanGlanceState,
    glance: com.runout.engine.planner.PlanGlance?,
    settled: com.runout.app.profile.StatsSettled?,
    onOpenUnlock: () -> Unit,
) {
    if (state.unlock.unlocked) {
        if (glance == null) return
        Row(
            modifier = Modifier.fillMaxWidth().clearAndSetSemantics { },
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(RunoutSpacing.Margin),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                SeriesSwatch(dashed = false, width = 16.dp, height = 4.dp)
                Text(
                    text = PlanGlanceWording.levelName(state.experience),
                    style = MaterialTheme.typography.labelSmall,
                    color = RunoutColors.TextSecondary,
                )
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                SeriesSwatch(dashed = true, width = 16.dp, height = 3.dp)
                Text(
                    text = PlanGlanceWording.legendYou(settled),
                    style = MaterialTheme.typography.labelSmall,
                    color = RunoutColors.TextSecondary,
                )
            }
        }
    } else {
        UnlockLineRow(progress = state.unlock.progressText, onOpenUnlock = onOpenUnlock)
    }
}

/** The line that shows how far the player is from unlocking their stats and opens the sheet that says how. */
@Composable
internal fun UnlockLineRow(progress: String, onOpenUnlock: () -> Unit, modifier: Modifier = Modifier) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = RunoutSpacing.MinTouchTarget)
            .testTag(PLAN_GLANCE_UNLOCK_TAG)
            .clickable(role = Role.Button, onClick = onOpenUnlock)
            .semantics { contentDescription = PlanGlanceWording.unlockDescription(progress) },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(RunoutSpacing.Element),
    ) {
        LockMark(tint = RunoutColors.TextSecondary, modifier = Modifier.size(16.dp))
        Text(
            text = PlanGlanceWording.unlockLine(progress),
            modifier = Modifier.weight(1f),
            style = MaterialTheme.typography.labelMedium,
            color = RunoutColors.TextPrimary,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        TrailingChevron()
    }
}

/** A 24 dp chevron pointing right, in `TextSecondary`; decorative. */
@Composable
internal fun TrailingChevron(modifier: Modifier = Modifier, tint: Color = RunoutColors.TextSecondary) {
    Canvas(modifier = modifier.size(24.dp).clearAndSetSemantics { }) {
        val w = size.width
        val h = size.height
        val stroke = w * 0.095f
        drawLine(tint, Offset(w * 0.40f, h * 0.30f), Offset(w * 0.62f, h * 0.50f), strokeWidth = stroke, cap = StrokeCap.Round)
        drawLine(tint, Offset(w * 0.62f, h * 0.50f), Offset(w * 0.40f, h * 0.70f), strokeWidth = stroke, cap = StrokeCap.Round)
    }
}
