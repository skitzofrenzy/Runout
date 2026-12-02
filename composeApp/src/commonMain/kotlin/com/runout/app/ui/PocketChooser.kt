package com.runout.app.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.changedToUpIgnoreConsumed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.runout.app.navigation.PlatformBackHandler
import com.runout.app.planning.ChoiceDemand
import com.runout.app.planning.ChoiceFigures
import com.runout.app.planning.ChoiceRows
import com.runout.app.planning.ShotChoice
import com.runout.app.planning.ShotChoices
import com.runout.engine.model.BallSetProfile
import com.runout.engine.model.PocketId
import kotlin.math.roundToInt

/** Test tags of the pocket chooser. */
internal const val POCKET_CHOOSER_TAG: String = "pocket-chooser"

/** The tag of the chooser's row for the ball with id [ballId] (its number, unless two balls share one). */
internal fun pocketChooserRowTag(ballId: Int): String = "pocket-chooser-row-$ballId"

/** The most rows the pocket chooser shows: a pocket rarely has more makable balls, and the breakdown lists them all. */
internal const val POCKET_CHOOSER_MAX_ROWS: Int = ChoiceDemand.POCKET_ROWS

/** The pocket the chooser is open on, and where that pocket is on the canvas (pixels, zoom and pan applied). */
internal data class PocketChooserOpen(val pocket: PocketId, val anchor: Offset)

/**
 * What the table, the pocket chooser and the breakdown need to offer another shot: the shots on offer, the chooser that is
 * open and what the player's taps do. The handlers read the plan when they run (see the Plan screen).
 *
 * @property choosesBall True where a pocket can be chosen with a ball (8-ball): the hint line says so. In 9-ball and
 * 10-ball only the lowest ball is legal, so the choice is a pocket.
 * @property pro Pro adds the run-out chance of the plan pinned to each shot.
 * @property onTapPocket A tap on a pocket of the table, with where that pocket is on the canvas.
 * @property onDismiss Closes the chooser.
 * @property onChoose Plays [ShotChoice] instead of the shot on the table.
 * @property onOtherShotsShown Told when the breakdown's Other shots block comes into view and when it leaves.
 */
internal class ShotChoiceUi(
    val choices: ShotChoices,
    val open: PocketChooserOpen?,
    val pro: Boolean,
    val choosesBall: Boolean,
    val ballSet: BallSetProfile,
    val onTapPocket: (PocketId, Offset) -> Unit,
    val onDismiss: () -> Unit,
    val onChoose: (ShotChoice) -> Unit,
    val onOtherShotsShown: (Boolean) -> Unit = {},
) {
    /** The pockets a tap does something on. */
    val pockets: List<PocketId> get() = choices.pockets

    /** True when the table offers more than one shot, so the hint line about pockets is worth showing. */
    val offersChoice: Boolean
        get() = if (choosesBall) choices.all.size > 1 else choices.pockets.size > 1

    /** The chooser's rows for [pocket]. */
    fun chooserRows(pocket: PocketId): ChoiceRows = choices.rows(ChoiceDemand.Pocket(pocket), POCKET_CHOOSER_MAX_ROWS)
}

private const val CHOOSER_MAX_WIDTH_DP: Float = 320f
private const val CHOOSER_MIN_WIDTH_DP: Float = 176f
private const val CHOOSER_MIN_HEIGHT_DP: Float = 120f
private const val CHOOSER_GAP_DP: Float = 24f
private const val CHOOSER_CLEARANCE_DP: Float = 12f

/** Half the pocket mouth as drawn, which the card keeps clear of (the leader line ends on this ring). */
private const val CHOOSER_POCKET_RING_DP: Float = 20f

/** The height of a chooser row. */
private val ChoiceRowHeight = 56.dp

/**
 * Hosts the table [content] and, when [ui] has a chooser open, the chooser over it. The card is laid out in the host's own
 * coordinates, which are the canvas's, so the anchor a pocket tap reports is where the card points. It closes by a choice,
 * a tap anywhere else on the table (a tap on a pocket then opens that pocket's chooser), a drag or pinch on the table, and
 * Back; leaving the screen closes it too.
 */
@Composable
internal fun PocketChooserHost(
    ui: ShotChoiceUi,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    val open = ui.open
    val latestUi by rememberUpdatedState(ui)
    // Where the card sits, written while it is laid out and read by the outside-tap check below.
    val cardRect = remember { arrayOfNulls<Rect>(1) }
    DisposableEffect(Unit) { onDispose { latestUi.onDismiss() } }
    PlatformBackHandler(enabled = open != null) { latestUi.onDismiss() }
    Box(
        modifier = modifier
            .clipToBounds()
            .then(
                if (open != null) {
                    Modifier.dismissOnOutsideGesture(cardRect = { cardRect[0] }, onDismiss = { latestUi.onDismiss() })
                } else {
                    Modifier
                },
            ),
    ) {
        content()
        if (open != null) {
            val rows = ui.chooserRows(open.pocket)
            PocketChooserCard(
                open = open,
                rows = rows,
                ui = ui,
                onCardPlaced = { cardRect[0] = it },
                modifier = Modifier.matchParentSize(),
            )
        }
    }
}

/**
 * Sees every press on the host before the table under it does, without taking it: a tap, a drag or a second finger that
 * does not start on the card calls [onDismiss]. The table still gets the same events, so a tap on a pocket opens that
 * pocket's chooser after this one has closed.
 */
private fun Modifier.dismissOnOutsideGesture(cardRect: () -> Rect?, onDismiss: () -> Unit): Modifier =
    pointerInput(Unit) {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            if (isPointOnCallout(cardRect(), down.position)) return@awaitEachGesture
            val slop = viewConfiguration.touchSlop
            while (true) {
                val event = awaitPointerEvent(PointerEventPass.Initial)
                val change = event.changes.firstOrNull { it.id == down.id }
                val moved = change != null && (change.position - down.position).getDistance() > slop
                if (event.changes.size > 1 || change == null || change.changedToUpIgnoreConsumed() || moved) {
                    onDismiss()
                    break
                }
            }
        }
    }

/**
 * The pocket chooser card: a title and one row per ball, placed beside the pocket by [placeCallout] (the path inspector's
 * rule: never over the pocket, inside the canvas, a leader line from the card's edge to the pocket's ring). A card that does
 * not fit the canvas scrolls its rows.
 */
@Composable
private fun PocketChooserCard(
    open: PocketChooserOpen,
    rows: ChoiceRows,
    ui: ShotChoiceUi,
    onCardPlaced: (Rect?) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    var placement by remember { mutableStateOf<CalloutPlacement?>(null) }
    val lastPlacement = remember { arrayOfNulls<CalloutPlacement>(1) }
    val latestOnCardPlaced by rememberUpdatedState(onCardPlaced)
    DisposableEffect(Unit) { onDispose { latestOnCardPlaced(null) } }
    val halo = RunoutColors.Background.copy(alpha = 0.9f)
    val accent = RunoutColors.PrimaryCyan
    val anchor = open.anchor
    Layout(
        content = {
            Surface(
                modifier = Modifier
                    .testTag(POCKET_CHOOSER_TAG)
                    // Takes every press that starts on the card, so nothing underneath reacts to it.
                    .pointerInput(Unit) { awaitEachGesture { awaitFirstDown(requireUnconsumed = false) } },
                shape = RoundedCornerShape(RunoutSpacing.Card),
                color = colors.surface.copy(alpha = 0.96f),
                border = BorderStroke(1.dp, accent.copy(alpha = 0.85f)),
                shadowElevation = 6.dp,
            ) {
                Column {
                    Text(
                        text = ShotChoiceWording.chooserTitle(open.pocket),
                        modifier = Modifier.padding(start = RunoutSpacing.Margin, end = RunoutSpacing.Margin, top = RunoutSpacing.Card),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = colors.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Column(
                        modifier = Modifier
                            .weight(1f, fill = false)
                            .verticalScroll(rememberScrollState())
                            .padding(bottom = RunoutSpacing.Micro),
                    ) {
                        if (rows.rows.isEmpty()) {
                            Text(
                                text = ShotChoiceWording.PENDING,
                                modifier = Modifier.padding(RunoutSpacing.Margin),
                                style = MaterialTheme.typography.bodySmall,
                                color = RunoutColors.TextSecondary,
                            )
                        }
                        for (row in rows.rows) {
                            key(row.key) {
                                ShotChoiceRow(
                                    choice = row,
                                    selected = row.isOnTable,
                                    showPocket = false,
                                    pro = ui.pro,
                                    ballSet = ui.ballSet,
                                    tag = pocketChooserRowTag(row.ballId),
                                    onClick = { ui.onChoose(row) },
                                )
                            }
                        }
                    }
                }
            }
        },
        // Drawn behind the card and above the table, which is a sibling underneath.
        modifier = modifier.drawBehind {
            val p = placement ?: return@drawBehind
            drawLine(halo, p.leaderStart, p.leaderEnd, strokeWidth = 4.dp.toPx(), cap = StrokeCap.Round)
            drawLine(accent, p.leaderStart, p.leaderEnd, strokeWidth = 2.dp.toPx(), cap = StrokeCap.Round)
            drawCircle(halo, radius = 4.5.dp.toPx(), center = p.leaderStart)
            drawCircle(accent, radius = 3.dp.toPx(), center = p.leaderStart)
            drawCircle(accent, radius = CHOOSER_POCKET_RING_DP.dp.toPx(), center = anchor, style = Stroke(width = 1.5.dp.toPx()))
        },
    ) { measurables, constraints ->
        val fullW = constraints.maxWidth
        val fullH = constraints.maxHeight
        val canvasSize = Size(fullW.toFloat(), fullH.toFloat())
        val ringRadiusPx = CHOOSER_POCKET_RING_DP.dp.toPx()
        val measurable = measurables.first()
        val planned = placeCallout(
            canvas = canvasSize,
            anchor = anchor,
            others = emptyList(),
            ringRadius = ringRadiusPx,
            clearance = ringRadiusPx + CHOOSER_CLEARANCE_DP.dp.toPx(),
            gap = CHOOSER_GAP_DP.dp.toPx(),
            margin = RunoutSpacing.Element.toPx(),
            maxWidth = CHOOSER_MAX_WIDTH_DP.dp.toPx(),
            minWidth = CHOOSER_MIN_WIDTH_DP.dp.toPx(),
            minHeight = CHOOSER_MIN_HEIGHT_DP.dp.toPx(),
        ) { width, maxHeight ->
            val w = width.toInt().coerceAtLeast(1)
            val maxH = maxHeight.toInt().coerceAtLeast(1)
            Size(w.toFloat(), measurable.maxIntrinsicHeight(w).coerceIn(1, maxH).toFloat())
        }
        val chosenW = planned.card.width.toInt().coerceAtLeast(1)
        val chosenMaxH = planned.card.height.toInt().coerceAtLeast(1)
        val placeable = measurable.measure(Constraints(minWidth = chosenW, maxWidth = chosenW, minHeight = 0, maxHeight = chosenMaxH))
        val actualW = placeable.width.toFloat()
        val actualH = placeable.height.toFloat()
        val actualLeft = planned.card.left.coerceIn(0f, (canvasSize.width - actualW).coerceAtLeast(0f))
        val rawTop = if (planned.card.bottom <= anchor.y) planned.card.bottom - actualH else planned.card.top
        val actualTop = rawTop.coerceIn(0f, (canvasSize.height - actualH).coerceAtLeast(0f))
        val actualCard = Rect(actualLeft, actualTop, actualLeft + actualW, actualTop + actualH)
        val result = buildCalloutPlacement(actualCard, anchor, canvasSize, ringRadiusPx)
        if (lastPlacement[0] != result) {
            lastPlacement[0] = result
            latestOnCardPlaced(result.card)
            placement = result
        }
        layout(fullW, fullH) { placeable.place(actualCard.left.roundToInt(), actualCard.top.roundToInt()) }
    }
}

/**
 * One shot as a radio row of [ChoiceRowHeight]: the ball badge, the ball ("#3", with its pocket in [showPocket] lists) and
 * *Plan's choice* where it is the planner's own pick, then *Make 82 % Easy · Position 70 % Easy* in tier colours, and in Pro
 * the run-out chance of the plan pinned to the shot once it is worked out. [selected] marks the shot on the table. The row
 * is one node for a screen reader, a radio button.
 */
@Composable
internal fun ShotChoiceRow(
    choice: ShotChoice,
    selected: Boolean,
    showPocket: Boolean,
    pro: Boolean,
    ballSet: BallSetProfile,
    tag: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    horizontalPadding: Dp = RunoutSpacing.Margin,
) {
    val reading = ShotChoiceWording.reading(choice, selected, showPocket, pro)
    Row(
        modifier = modifier
            .fillMaxWidth()
            .testTag(tag)
            .selectable(selected = selected, role = Role.RadioButton, onClick = onClick)
            .semantics { contentDescription = reading }
            .defaultMinSize(minHeight = ChoiceRowHeight)
            .padding(horizontal = horizontalPadding, vertical = RunoutSpacing.Micro),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(RunoutSpacing.Card),
    ) {
        RadioDot(selected = selected)
        BallNumberBadge(ballNumber = choice.ballNumber, ballSet = ballSet, sizeDp = 24.dp)
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(RunoutSpacing.Element)) {
                Text(
                    text = ShotChoiceWording.shotLabel(choice, showPocket),
                    style = MaterialTheme.typography.titleSmall,
                    color = RunoutColors.TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (choice.isPlanChoice) {
                    Text(
                        text = ShotChoiceWording.PLAN_CHOICE,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = RunoutColors.PrimaryCyan,
                        maxLines = 1,
                    )
                }
                val runout = choice.runout
                if (pro && runout != null) {
                    Spacer(Modifier.weight(1f))
                    Text(
                        text = ShotChoiceWording.runoutText(runout),
                        style = MaterialTheme.typography.labelMedium,
                        color = RunoutColors.TextSecondary,
                        maxLines = 1,
                    )
                }
            }
            ShotChoiceFigures(choice)
        }
    }
}

/** "Make 82 % Easy · Position 70 % Easy", each figure and its word in the tier colour; "Position …" while it is worked out. */
@Composable
private fun ShotChoiceFigures(choice: ShotChoice) {
    Text(
        text = buildAnnotatedString {
            withStyle(SpanStyle(color = shotDifficultyColor(PlanGlanceWording.tier(choice.make)), fontWeight = FontWeight.SemiBold)) {
                append(ShotChoiceWording.makeText(choice))
            }
            withStyle(SpanStyle(color = RunoutColors.TextSecondary)) { append(" · ") }
            val position = choice.position
            when {
                choice.figures == ChoiceFigures.PENDING ->
                    withStyle(SpanStyle(color = RunoutColors.TextSecondary)) { append(ShotChoiceWording.positionText(choice)) }
                position == null ->
                    withStyle(SpanStyle(color = RunoutColors.PrimaryCyan, fontWeight = FontWeight.SemiBold)) {
                        append(PlanGlanceWording.LAST_BALL)
                    }
                else ->
                    withStyle(SpanStyle(color = shotDifficultyColor(PlanGlanceWording.tier(position)), fontWeight = FontWeight.SemiBold)) {
                        append(ShotChoiceWording.positionText(choice))
                    }
            }
        },
        style = MaterialTheme.typography.labelMedium,
    )
}

/** A 20 dp radio mark: a ring, with a dot in it when [selected]. Decorative: the row carries the state. */
@Composable
private fun RadioDot(selected: Boolean) {
    Canvas(modifier = Modifier.size(20.dp)) {
        val ring = if (selected) RunoutColors.PrimaryCyan else RunoutColors.TextSecondary
        drawCircle(ring, radius = size.minDimension / 2f - 1.dp.toPx(), style = Stroke(width = 2.dp.toPx()))
        if (selected) drawCircle(RunoutColors.PrimaryCyan, radius = size.minDimension / 4f)
    }
}
