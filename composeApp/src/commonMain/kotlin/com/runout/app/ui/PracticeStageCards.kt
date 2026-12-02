package com.runout.app.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.runout.app.profile.PracticeProgressUi
import com.runout.engine.profile.BadgeTier
import com.runout.engine.profile.RatingResult
import com.runout.engine.profile.RatingState

/** Test tags of the two cards on My Stats. */
internal const val PRACTICE_STAGE_CARD_TAG: String = "practice-stage-card"
internal const val PRACTICE_STAGE_BADGE_TAG: String = "practice-stage-badge"
internal const val PRACTICE_STAGE_BAR_TAG: String = "practice-stage-bar"
internal const val PRACTICE_STAGE_HOW_TO_EARN_TAG: String = "practice-stage-how-to-earn"
internal const val RUNOUT_RATING_CARD_TAG: String = "runout-rating-card"
internal const val RUNOUT_RATING_FIGURE_TAG: String = "runout-rating-figure"
internal const val RUNOUT_RATING_PM_TAG: String = "runout-rating-plus-minus"
internal const val RUNOUT_RATING_PILL_TAG: String = "runout-rating-pill"

private val CardShape = RoundedCornerShape(14.dp)

/** Narrowest inner width at which the stage card keeps the button and the chevron on one line. */
private val StageActionRowMinWidth: Dp = 300.dp
private const val StageActionRowMaxFontScale: Float = 1.3f

/** The ring of a stage badge: the standard ring is `PrimaryCyan`, silver and gold come with the later stages. */
internal fun badgeRingColor(tier: BadgeTier): Color = when (tier) {
    BadgeTier.STANDARD -> RunoutColors.PrimaryCyan
    BadgeTier.SILVER -> RunoutColors.BadgeSilver
    BadgeTier.GOLD -> RunoutColors.BadgeGold
}

/**
 * The practice stage badge: a circle of [size] with the stage number in it and a ring that turns silver and gold with the
 * later stages. Decoration: the card or row it sits in reads the stage aloud.
 */
@Composable
internal fun StageBadge(number: Int, tier: BadgeTier, size: Dp = 40.dp, modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .size(size)
            .clip(CircleShape)
            .background(RunoutColors.SurfaceMid)
            .border(2.dp, badgeRingColor(tier), CircleShape)
            .clearAndSetSemantics { },
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = number.toString(),
            style = (if (size >= 40.dp) MaterialTheme.typography.titleMedium else MaterialTheme.typography.titleSmall)
                .copy(fontFeatureSettings = "tnum"),
            fontWeight = FontWeight.SemiBold,
            color = RunoutColors.TextPrimary,
        )
    }
}

/**
 * The practice stage card: the badge, the stage's name, how far it is to the next stage, today's XP and **How to earn XP**.
 * A tap on the card opens the Practice stages sheet at the stage list ([onOpen]); the button opens it at *How you earn XP*
 * ([onHowToEarn]).
 */
@Composable
internal fun PracticeStageCard(
    ui: PracticeProgressUi,
    pro: Boolean,
    onOpen: () -> Unit,
    onHowToEarn: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val progress = ui.progress
    val stage = progress.stage
    val reduced = rememberReducedMotion()
    val fraction by animateFloatAsState(
        targetValue = progress.fraction.toFloat().coerceIn(0f, 1f),
        animationSpec = if (reduced) snap() else tween(durationMillis = 300),
        label = "stage-progress",
    )
    val description = PracticeStagesWording.cardDescription(ui, pro)
    Card(
        onClick = onOpen,
        modifier = modifier
            .fillMaxWidth()
            .testTag(PRACTICE_STAGE_CARD_TAG)
            .semantics(mergeDescendants = true) {
                contentDescription = description
                role = Role.Button
            },
        shape = CardShape,
        colors = CardDefaults.cardColors(containerColor = RunoutColors.SurfaceLow),
        border = BorderStroke(1.dp, RunoutColors.SurfaceHigh),
    ) {
        BoxWithConstraints(modifier = Modifier.fillMaxWidth().padding(RunoutSpacing.Margin)) {
            val wrapAction = maxWidth < StageActionRowMinWidth || LocalDensity.current.fontScale > StageActionRowMaxFontScale
            val largeText = LocalDensity.current.fontScale > StageActionRowMaxFontScale
            Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(RunoutSpacing.Micro)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(RunoutSpacing.Card),
                ) {
                    StageBadge(stage.number, stage.badge, modifier = Modifier.testTag(PRACTICE_STAGE_BADGE_TAG))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = PracticeStagesWording.stageOfOpen(stage.number),
                            style = MaterialTheme.typography.labelMedium,
                            color = RunoutColors.TextSecondary,
                        )
                        Text(
                            text = stage.name,
                            style = MaterialTheme.typography.titleMedium,
                            color = RunoutColors.TextPrimary,
                            maxLines = if (largeText) 2 else 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    // Too narrow for the button and the chevron on one line: the chevron moves up to the title row.
                    if (wrapAction) TrailingChevron()
                }
                LinearProgressIndicator(
                    progress = { fraction },
                    modifier = Modifier
                        .padding(top = RunoutSpacing.Card - RunoutSpacing.Micro)
                        .fillMaxWidth()
                        .height(8.dp)
                        .clip(RoundedCornerShape(4.dp))
                        .testTag(PRACTICE_STAGE_BAR_TAG)
                        .clearAndSetSemantics { },
                    color = RunoutColors.PrimaryCyan,
                    trackColor = RunoutColors.SurfaceHigh,
                )
                Text(
                    text = PracticeStagesWording.xpLine(progress),
                    modifier = Modifier.padding(top = RunoutSpacing.Micro),
                    style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
                    color = RunoutColors.TextPrimary,
                )
                if (progress.isTopForNow) {
                    Text(
                        text = PracticeStagesWording.TOP_NOTE,
                        style = MaterialTheme.typography.bodySmall,
                        color = RunoutColors.TextSecondary,
                    )
                }
                val news = PracticeStagesWording.newLine(stage).takeIf { ui.newAtStage == stage.number }
                Text(
                    text = news ?: PracticeStagesWording.todayLine(ui),
                    style = MaterialTheme.typography.bodySmall,
                    color = if (news != null) RunoutColors.TextPrimary else RunoutColors.TextSecondary,
                )
                if (pro) {
                    Text(
                        text = PracticeStagesWording.weekLine(ui),
                        style = MaterialTheme.typography.bodySmall,
                        color = RunoutColors.TextSecondary,
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    TextButton(
                        onClick = onHowToEarn,
                        modifier = Modifier
                            .then(if (wrapAction) Modifier.weight(1f) else Modifier)
                            .defaultMinSize(minHeight = RunoutSpacing.MinTouchTarget)
                            .testTag(PRACTICE_STAGE_HOW_TO_EARN_TAG),
                    ) {
                        Text(PracticeStagesWording.HOW_TO_EARN, fontWeight = FontWeight.SemiBold)
                    }
                    if (!wrapAction) TrailingChevron()
                }
            }
        }
    }
}

/** The state of a rating as a small pill: the word on `SurfaceHigh`, 24 dp high. The state is never a colour alone. */
@Composable
internal fun RatingStatePill(text: String, modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .height(24.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(RunoutColors.SurfaceHigh)
            .padding(horizontal = RunoutSpacing.Element),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelMedium,
            color = RunoutColors.TextPrimary,
            maxLines = 1,
        )
    }
}

/**
 * The Runout Rating card on My Stats: the locked progress, or the figure with its plus-minus and state, then the line that
 * says whose measure it is. A tap opens the rating page in every state, locked included.
 *
 * @param rating The rating, `null` until the first numbers are in.
 * @param shots The shots the fit used so far (for the locked card).
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun RunoutRatingCard(
    rating: RatingResult?,
    shots: Int,
    pro: Boolean,
    nowEpochMs: Long,
    onOpen: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val figure = rating?.rating
    Card(
        onClick = onOpen,
        modifier = modifier
            .fillMaxWidth()
            .testTag(RUNOUT_RATING_CARD_TAG)
            .semantics(mergeDescendants = true) {
                contentDescription = RunoutRatingWording.cardDescription(rating, shots)
                role = Role.Button
            },
        shape = CardShape,
        colors = CardDefaults.cardColors(containerColor = RunoutColors.SurfaceLow),
        border = BorderStroke(1.dp, RunoutColors.SurfaceHigh),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(RunoutSpacing.Margin),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(RunoutSpacing.Element),
        ) {
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(RunoutSpacing.Micro)) {
                if (rating == null || figure == null) {
                    Text(
                        text = RunoutRatingWording.NAME,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = RunoutColors.TextPrimary,
                    )
                    Text(
                        text = RunoutRatingWording.lockedCardLine(shots),
                        style = MaterialTheme.typography.bodySmall,
                        color = RunoutColors.TextPrimary,
                    )
                    LinearProgressIndicator(
                        progress = { shots.coerceIn(0, com.runout.engine.profile.RunoutRating.UNLOCK_SHOTS).toFloat() / com.runout.engine.profile.RunoutRating.UNLOCK_SHOTS },
                        modifier = Modifier.fillMaxWidth().height(4.dp).clearAndSetSemantics { },
                        color = RunoutColors.PrimaryCyan,
                        trackColor = RunoutColors.SurfaceHigh,
                    )
                } else {
                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(RunoutSpacing.Element),
                        verticalArrangement = Arrangement.spacedBy(RunoutSpacing.Micro),
                    ) {
                        // The figure never wraps; the plus-minus and the pill wrap under it when the row is too narrow.
                        Text(
                            text = RunoutRatingWording.figure(figure),
                            modifier = Modifier.align(Alignment.CenterVertically).testTag(RUNOUT_RATING_FIGURE_TAG),
                            style = MaterialTheme.typography.titleLarge.copy(fontFeatureSettings = "tnum"),
                            fontWeight = FontWeight.SemiBold,
                            color = RunoutColors.TextPrimary,
                            maxLines = 1,
                            softWrap = false,
                        )
                        if (rating.state != RatingState.SETTLED) {
                            rating.plusMinus?.let {
                                Text(
                                    text = RunoutRatingWording.plusMinus(it),
                                    modifier = Modifier.align(Alignment.CenterVertically).testTag(RUNOUT_RATING_PM_TAG),
                                    style = MaterialTheme.typography.titleSmall.copy(fontFeatureSettings = "tnum"),
                                    color = RunoutColors.TextPrimary,
                                )
                            }
                        }
                        RatingStatePill(
                            RunoutRatingWording.stateWord(rating.state),
                            Modifier.align(Alignment.CenterVertically).testTag(RUNOUT_RATING_PILL_TAG),
                        )
                        if (rating.stale && rating.newestShotEpochMs != null) {
                            Text(
                                text = RunoutRatingWording.fromMonth(rating.newestShotEpochMs!!, nowEpochMs).replaceFirstChar { it.lowercase() },
                                modifier = Modifier.align(Alignment.CenterVertically),
                                style = MaterialTheme.typography.labelMedium,
                                color = RunoutColors.TextSecondary,
                            )
                        }
                    }
                    Text(
                        text = RunoutRatingWording.CARD_OWN_MEASURE,
                        style = MaterialTheme.typography.bodySmall,
                        color = RunoutColors.TextSecondary,
                    )
                    if (pro) {
                        Text(
                            text = RunoutRatingWording.proCardLine(rating.shotsUsed, rating.cutsUsed),
                            style = MaterialTheme.typography.bodySmall,
                            color = RunoutColors.TextSecondary,
                        )
                    }
                }
            }
            TrailingChevron()
        }
    }
}
