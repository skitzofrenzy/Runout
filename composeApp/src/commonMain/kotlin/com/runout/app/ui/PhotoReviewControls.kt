package com.runout.app.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.runout.engine.model.BallSetProfile

/** Test tags of the photo review's controls. */
internal const val PHOTO_FIT_BUTTON_TAG: String = "photoFit"
internal const val PHOTO_OUTLINES_TAG: String = "photoOutlines"
internal const val PHOTO_STATUS_TAG: String = "photoStatus"
internal const val PHOTO_UNDO_TAG: String = "photoUndo"
internal const val PHOTO_REDO_TAG: String = "photoRedo"
internal const val PHOTO_RESET_TO_DETECTED_TAG: String = "photoResetToDetected"
internal const val PHOTO_BALL_PANEL_TAG: String = "photoBallPanel"
internal const val PHOTO_CARD_TAG: String = "photoCard"
internal const val PHOTO_TABLE_CARD_TAG: String = "photoTableCard"

/** The label of the history bar's reset. */
internal const val RESET_TO_DETECTED_TEXT: String = "Reset to detected"

/** The content descriptions of the zoom buttons. */
internal const val ZOOM_OUT_DESCRIPTION: String = "Zoom out"
internal const val ZOOM_IN_DESCRIPTION: String = "Zoom in"
internal const val FIT_PHOTO_DESCRIPTION: String = "Fit whole photo"
internal const val OUTLINES_DESCRIPTION: String = "Show found balls as outlines"

/**
 * The photo strip under the photo: zoom out and in, **Fit**, and the **Outlines** chip. The chip drops its icon on a narrow
 * screen, and wraps onto its own line, right-aligned, when the strip still does not fit.
 *
 * @param zoom The photo's zoom, `1.0` to `6.0`.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun PhotoStrip(
    zoom: Double,
    outlinesOnly: Boolean,
    onZoomOut: () -> Unit,
    onZoomIn: () -> Unit,
    onFit: () -> Unit,
    onToggleOutlines: () -> Unit,
    modifier: Modifier = Modifier,
) {
    BoxWithConstraints(modifier = modifier.fillMaxWidth()) {
        val showIcon = maxWidth >= NARROW_STRIP_WIDTH
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(RunoutSpacing.Element),
            verticalArrangement = Arrangement.spacedBy(RunoutSpacing.Element),
        ) {
            RunoutStepper(
                onDecrease = onZoomOut,
                onIncrease = onZoomIn,
                canDecrease = zoom > PHOTO_MIN_ZOOM + 1e-6,
                canIncrease = zoom < PHOTO_MAX_ZOOM - 1e-6,
                decreaseLabel = ZOOM_OUT_DESCRIPTION,
                increaseLabel = ZOOM_IN_DESCRIPTION,
            )
            IconButton(
                onClick = onFit,
                enabled = zoom > PHOTO_MIN_ZOOM + 1e-6,
                modifier = Modifier
                    .size(RunoutSpacing.MinTouchTarget)
                    .semantics { testTag = PHOTO_FIT_BUTTON_TAG; contentDescription = FIT_PHOTO_DESCRIPTION },
                colors = IconButtonDefaults.iconButtonColors(
                    contentColor = RunoutColors.PrimaryCyan,
                    disabledContentColor = RunoutColors.TextPrimary.copy(alpha = 0.38f),
                ),
            ) {
                val tint = if (zoom > PHOTO_MIN_ZOOM + 1e-6) RunoutColors.PrimaryCyan else RunoutColors.TextPrimary.copy(alpha = 0.38f)
                Canvas(modifier = Modifier.size(20.dp).clearAndSetSemantics { }) { drawFitIcon(tint) }
            }
            Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.CenterEnd) {
                FilterChip(
                    selected = outlinesOnly,
                    onClick = onToggleOutlines,
                    modifier = Modifier
                        .defaultMinSize(minHeight = RunoutSpacing.MinTouchTarget)
                        .semantics {
                            testTag = PHOTO_OUTLINES_TAG
                            contentDescription = OUTLINES_DESCRIPTION
                            stateDescription = if (outlinesOnly) "On" else "Off"
                        },
                    label = { Text("Outlines") },
                    leadingIcon = if (showIcon) {
                        {
                            Canvas(modifier = Modifier.size(16.dp).clearAndSetSemantics { }) {
                                drawCircle(
                                    color = if (outlinesOnly) RunoutColors.PrimaryCyan else RunoutColors.TextSecondary,
                                    radius = size.minDimension / 2f - 1.5.dp.toPx(),
                                    style = Stroke(width = 1.5.dp.toPx()),
                                )
                            }
                        }
                    } else {
                        null
                    },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = RunoutColors.PrimaryCyan.copy(alpha = 0.22f),
                        selectedLabelColor = RunoutColors.PrimaryCyan,
                    ),
                )
            }
        }
    }
}

private val NARROW_STRIP_WIDTH = 284.dp

/** The corner brackets of "fit": four short L-shapes. */
private fun DrawScope.drawFitIcon(tint: Color) {
    val w = size.width
    val h = size.height
    val arm = w * 0.32f
    val stroke = Stroke(width = w * 0.11f, cap = StrokeCap.Round, join = StrokeJoin.Round)
    fun bracket(x: Float, y: Float, dx: Float, dy: Float) {
        val path = Path().apply {
            moveTo(x + dx * arm, y)
            lineTo(x, y)
            lineTo(x, y + dy * arm)
        }
        drawPath(path, tint, style = stroke)
    }
    val m = w * 0.12f
    bracket(m, m, 1f, 1f)
    bracket(w - m, m, -1f, 1f)
    bracket(m, h - m, 1f, -1f)
    bracket(w - m, h - m, -1f, -1f)
}

/**
 * The line under the photo strip that says what just happened, or what is being looked for. A search shows the shared
 * loader's phrase in its place once it has outlasted the show delay; until then, and after, the message stays. **Hide**
 * removes the message. It is a polite live region.
 *
 * @param message The message, or null for none.
 * @param lookingForBall A search around a tap is running.
 * @param updatingBalls The balls are being found again after the box changed.
 */
@Composable
internal fun PhotoStatusLine(
    message: String?,
    lookingForBall: Boolean,
    updatingBalls: Boolean,
    onHide: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val waiting = lookingForBall || updatingBalls
    val phrase = if (lookingForBall) LoadingPhrases.LOOKING_FOR_BALL else LoadingPhrases.UPDATING_BALLS
    val loader = rememberLoaderState(waiting = waiting)
    if (message == null && !waiting) return
    Row(
        modifier = modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = RunoutSpacing.MinTouchTarget),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(RunoutSpacing.Element),
    ) {
        Box(modifier = Modifier.weight(1f)) {
            if (loader.showing) {
                InlineLoader(
                    state = loader,
                    phrase = phrase,
                    announceKey = if (lookingForBall) "photo-tap" else "photo-update",
                )
            } else if (message != null) {
                Text(
                    text = message,
                    modifier = Modifier.semantics { testTag = PHOTO_STATUS_TAG; liveRegion = LiveRegionMode.Polite },
                    style = MaterialTheme.typography.labelMedium,
                    color = RunoutColors.TextPrimary,
                )
            }
        }
        if (message != null && !loader.showing) {
            TextButton(
                onClick = onHide,
                modifier = Modifier.defaultMinSize(
                    minWidth = RunoutSpacing.MinTouchTarget,
                    minHeight = RunoutSpacing.MinTouchTarget,
                ),
            ) {
                Text("Hide")
            }
        }
    }
}

/**
 * The history bar between the two views: **Undo** and **Redo** on the left, **Reset to detected** on the right. The
 * buttons say what they would do ("Undo removed ball #3"); **Reset to detected** is enabled only while the balls differ
 * from what the scan found. The row wraps, so a narrow screen puts **Reset to detected** on a line of its own.
 *
 * @param undoLabel What Undo would take back, or null when there is nothing to undo (or Undo is held back).
 * @param redoLabel What Redo would put back, or null.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun PhotoHistoryBar(
    undoLabel: String?,
    redoLabel: String?,
    canReset: Boolean,
    onUndo: () -> Unit,
    onRedo: () -> Unit,
    onReset: () -> Unit,
    modifier: Modifier = Modifier,
) {
    FlowRow(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(RunoutSpacing.Element),
        verticalArrangement = Arrangement.spacedBy(RunoutSpacing.Element),
    ) {
        HistoryButton(
            enabled = undoLabel != null,
            description = if (undoLabel != null) "Undo $undoLabel" else "Undo, nothing to undo",
            tag = PHOTO_UNDO_TAG,
            onClick = onUndo,
            redo = false,
        )
        HistoryButton(
            enabled = redoLabel != null,
            description = if (redoLabel != null) "Redo $redoLabel" else "Redo, nothing to redo",
            tag = PHOTO_REDO_TAG,
            onClick = onRedo,
            redo = true,
        )
        Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.CenterEnd) {
            TextButton(
                onClick = onReset,
                enabled = canReset,
                modifier = Modifier
                    .defaultMinSize(minHeight = RunoutSpacing.MinTouchTarget)
                    .semantics { testTag = PHOTO_RESET_TO_DETECTED_TAG },
            ) {
                Text(RESET_TO_DETECTED_TEXT, maxLines = 1, fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

@Composable
private fun HistoryButton(
    enabled: Boolean,
    description: String,
    tag: String,
    onClick: () -> Unit,
    redo: Boolean,
) {
    IconButton(
        onClick = onClick,
        enabled = enabled,
        modifier = Modifier
            .size(RunoutSpacing.MinTouchTarget)
            .semantics { testTag = tag; contentDescription = description },
    ) {
        val tint = if (enabled) RunoutColors.PrimaryCyan else RunoutColors.TextPrimary.copy(alpha = 0.38f)
        Canvas(modifier = Modifier.size(22.dp).clearAndSetSemantics { }) { drawUndoRedoIcon(tint, redo) }
    }
}

/** A curved arrow: back for undo, forward for redo. */
private fun DrawScope.drawUndoRedoIcon(tint: Color, redo: Boolean) {
    val w = size.width
    val h = size.height
    val flip = if (redo) -1f else 1f
    fun x(fraction: Float): Float = if (redo) w * (1f - fraction) else w * fraction
    val stroke = Stroke(width = w * 0.10f, cap = StrokeCap.Round, join = StrokeJoin.Round)
    val path = Path().apply {
        moveTo(x(0.36f), h * 0.22f)
        lineTo(x(0.18f), h * 0.40f)
        lineTo(x(0.36f), h * 0.58f)
    }
    drawPath(path, tint, style = stroke)
    val curve = Path().apply {
        moveTo(x(0.20f), h * 0.40f)
        lineTo(x(0.62f), h * 0.40f)
        cubicTo(x(0.88f), h * 0.40f, x(0.88f), h * 0.82f, x(0.62f), h * 0.82f)
        lineTo(x(0.40f), h * 0.82f)
    }
    drawPath(curve, tint, style = stroke)
    if (flip < 0f) return
}

/**
 * The panel under the photo strip while a ball is selected: its title, **Remove** and **Done**, one line on where it is
 * moved, and the number grid, with **Swap instead** under it after a number another ball has was chosen.
 *
 * @param number The ball's number.
 * @param ordinal The ball's ordinal when another ball has its number (the title reads "Ball #3 · 2"), or null.
 * @param colourSeen The colour the scan saw ("red"), or null.
 * @param takenNumbers The numbers other balls carry, marked with a dot in the grid.
 * @param swapOffer The pending **Swap instead** for this ball, or null.
 */
@Composable
internal fun PhotoBallPanel(
    number: Int,
    colourSeen: String?,
    ballSet: BallSetProfile,
    onRemove: () -> Unit,
    onDone: () -> Unit,
    onSelectNumber: (Int) -> Unit,
    modifier: Modifier = Modifier,
    ordinal: Int? = null,
    takenNumbers: Set<Int> = emptySet(),
    swapOffer: SwapOffer? = null,
    onSwapInstead: () -> Unit = {},
) {
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .semantics { testTag = PHOTO_BALL_PANEL_TAG },
        shape = RoundedCornerShape(10.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
        border = BorderStroke(1.dp, RunoutColors.PrimaryCyan.copy(alpha = 0.55f)),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(RunoutSpacing.Element),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(RunoutSpacing.Element),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                MiniBallSwatch(ballNumber = number, ballSet = ballSet)
                Text(
                    text = photoBallTitle(number, ordinal),
                    modifier = Modifier.weight(1f),
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                TextButton(
                    onClick = onRemove,
                    modifier = Modifier.defaultMinSize(minHeight = RunoutSpacing.MinTouchTarget),
                ) {
                    Text("Remove", color = RunoutColors.DangerCoral)
                }
                TextButton(
                    onClick = onDone,
                    modifier = Modifier.defaultMinSize(minHeight = RunoutSpacing.MinTouchTarget),
                ) {
                    Text("Done")
                }
            }
            Text(
                text = (if (colourSeen != null) "Colour seen: $colourSeen. " else "") +
                    "To move it, drag it on the table view.",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                text = PhotoDuplicateWords.GRID_HINT,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            BallNumberSelectionGrid(
                selectedNumber = number,
                ballSet = ballSet,
                onSelectNumber = onSelectNumber,
                takenNumbers = takenNumbers,
            )
            swapOffer?.let { offer -> SwapInsteadLine(offer = offer, onSwap = onSwapInstead) }
        }
    }
}

/** A rectangle's centre, for tests that tap or drag at a ball's mark. */
internal fun Rect.centreOffset(): Offset = Offset((left + right) / 2f, (top + bottom) / 2f)
