package com.runout.app.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderColors
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.invisibleToUser
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupPositionProvider
import androidx.compose.ui.window.PopupProperties
import kotlin.math.roundToInt
import kotlinx.coroutines.delay

/** The test tag of the value bubble that [RunoutSlider] shows while its thumb is pressed or dragged. */
internal const val RUNOUT_SLIDER_BUBBLE_TAG: String = "runout-slider-bubble"

/** Pause before a held stepper button starts repeating, and the pause between repeats. */
private const val REPEAT_START_DELAY_MS: Long = 400L
private const val REPEAT_INTERVAL_MS: Long = 250L

private val StepperContainerSize = 40.dp
private val SliderRowMinHeight = 48.dp

/** Half the width of the slider's thumb; the thumb's centre travels between this and the track width minus this. */
private val ThumbHalfWidth = 10.dp

private val BubbleHeight = 32.dp
private val BubbleMinWidth = 56.dp
private val BubbleSidePadding = 12.dp
private val BubbleCornerRadius = 16.dp
private val BubbleTailWidth = 8.dp
private val BubbleTailHeight = 6.dp
private val BubbleBorderWidth = 1.5.dp
private val BubbleFill = Color(0xE60F172A)

private val BubbleEdgeMargin = 8.dp
private val BubbleRise = 48.dp
private val BubbleSideGap = 40.dp
private val BubbleSideRise = 24.dp

/**
 * A pair of icon buttons that move a value one step down or up: `−` on the left, `+` on the right.
 *
 * Each button is a filled tonal button with a 40 dp container inside a 48 dp touch target; the two are 8 dp apart.
 * The glyphs are hidden from accessibility, so a screen reader announces only [decreaseLabel] or [increaseLabel] and
 * the button role. A button that cannot move stays in place, disabled.
 *
 * One tap is one step. Holding a button repeats the step (after 400 ms, four times a second) only when
 * [repeatOnHold] is set, which no screen does.
 *
 * @param onDecrease Called for each step down.
 * @param onIncrease Called for each step up.
 * @param canDecrease Whether the value can still go down; the `−` button is disabled when it cannot.
 * @param canIncrease Whether the value can still go up; the `+` button is disabled when it cannot.
 * @param decreaseLabel The content description of `−`, naming the effect ("Softer").
 * @param increaseLabel The content description of `+`, naming the effect ("Harder").
 * @param decreaseHint The line shown when `−` is held; the label itself unless the caller has a fuller line.
 * @param increaseHint The line shown when `+` is held; the label itself unless the caller has a fuller line.
 */
@Composable
fun RunoutStepper(
    onDecrease: () -> Unit,
    onIncrease: () -> Unit,
    canDecrease: Boolean,
    canIncrease: Boolean,
    decreaseLabel: String,
    increaseLabel: String,
    modifier: Modifier = Modifier,
    repeatOnHold: Boolean = false,
    decreaseHint: String = decreaseLabel,
    increaseHint: String = increaseLabel,
) {
    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(RunoutSpacing.Element),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        HoldHint(hint = decreaseHint, describe = false) {
            StepperButton(glyph = "−", label = decreaseLabel, enabled = canDecrease, repeatOnHold = repeatOnHold, onStep = onDecrease)
        }
        HoldHint(hint = increaseHint, describe = false) {
            StepperButton(glyph = "+", label = increaseLabel, enabled = canIncrease, repeatOnHold = repeatOnHold, onStep = onIncrease)
        }
    }
}

@Composable
private fun StepperButton(
    glyph: String,
    label: String,
    enabled: Boolean,
    repeatOnHold: Boolean,
    onStep: () -> Unit,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val currentOnStep by rememberUpdatedState(onStep)
    // The release that ends a repeating hold must not add one more step.
    var repeated by remember { mutableStateOf(false) }
    if (repeatOnHold) {
        val pressed by interactionSource.collectIsPressedAsState()
        LaunchedEffect(pressed, enabled) {
            if (pressed && enabled) {
                repeated = false
                delay(REPEAT_START_DELAY_MS)
                while (true) {
                    repeated = true
                    currentOnStep()
                    delay(REPEAT_INTERVAL_MS)
                }
            }
        }
    }
    FilledTonalIconButton(
        onClick = {
            if (repeated) repeated = false else onStep()
        },
        modifier = Modifier
            .minimumInteractiveComponentSize()
            .size(StepperContainerSize)
            .semantics { contentDescription = label },
        enabled = enabled,
        colors = IconButtonDefaults.filledTonalIconButtonColors(
            containerColor = RunoutColors.PrimaryCyan.copy(alpha = 0.16f),
            contentColor = RunoutColors.PrimaryCyan,
            disabledContainerColor = RunoutColors.TextPrimary.copy(alpha = 0.12f),
            disabledContentColor = RunoutColors.TextPrimary.copy(alpha = 0.38f),
        ),
        interactionSource = interactionSource,
    ) {
        Text(
            text = glyph,
            style = MaterialTheme.typography.titleLarge,
            modifier = Modifier.clearAndSetSemantics { },
        )
    }
}

/**
 * A Material 3 [Slider] in a row at least 48 dp high that shows a magnifier bubble with the value while the thumb is
 * pressed or dragged. The bubble sits above the thumb, clear of the finger, and stays inside the safe area of the
 * window; it fades out after release.
 *
 * Screen readers get [label] and a state description in words from [stateDescription], not a bare number.
 *
 * @param value The current value.
 * @param onValueChange Called with the raw value as the thumb moves.
 * @param valueRange The range of values.
 * @param steps The number of stops between the two ends, as for [Slider].
 * @param valueText The bubble's text for a value.
 * @param label What the slider sets ("Speed"), read by screen readers.
 * @param stateDescription The value in words for screen readers; defaults to the bubble's text.
 * @param colors The slider's colours; the track keeps whatever the screen sets.
 * @param accent The bubble's border colour; the colour of the slider's thumb.
 */
@Composable
fun RunoutSlider(
    value: Float,
    onValueChange: (Float) -> Unit,
    valueRange: ClosedFloatingPointRange<Float>,
    steps: Int,
    valueText: (Float) -> String,
    label: String,
    modifier: Modifier = Modifier,
    stateDescription: (Float) -> String = valueText,
    colors: SliderColors = SliderDefaults.colors(),
    accent: Color = RunoutColors.PrimaryCyan,
) {
    // Material 3's slider reports a drag but not a plain press, so the touch is watched here (without consuming it).
    var touching by remember { mutableStateOf(false) }
    var widthPx by remember { mutableIntStateOf(0) }
    val spoken = stateDescription(value)
    val density = LocalDensity.current

    Box(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = SliderRowMinHeight)
            // A drag that starts near a screen edge belongs to the slider, not to the system Back gesture.
            .excludeFromSystemGestures()
            .onSizeChanged { widthPx = it.width }
            .pointerInput(Unit) {
                awaitPointerEventScope {
                    while (true) {
                        val event = awaitPointerEvent(PointerEventPass.Initial)
                        touching = event.changes.any { it.pressed }
                    }
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        Slider(
            value = value,
            onValueChange = onValueChange,
            modifier = Modifier
                .fillMaxWidth()
                .semantics {
                    contentDescription = label
                    this.stateDescription = spoken
                },
            valueRange = valueRange,
            steps = steps,
            colors = colors,
        )
        SliderValueBubble(
            visible = touching,
            text = valueText(value),
            thumbX = thumbCenterX(
                trackWidthPx = widthPx.toFloat(),
                fraction = fractionOf(value, valueRange),
                thumbHalfWidthPx = with(density) { ThumbHalfWidth.toPx() },
            ).roundToInt(),
            accent = accent,
        )
    }
}

/** The position of [value] in [range] from 0 to 1. */
internal fun fractionOf(value: Float, range: ClosedFloatingPointRange<Float>): Float {
    val span = range.endInclusive - range.start
    return if (span <= 0f) 0f else ((value - range.start) / span).coerceIn(0f, 1f)
}

/** The x of a Material 3 slider's thumb centre, in pixels from the left of a track [trackWidthPx] wide. */
internal fun thumbCenterX(trackWidthPx: Float, fraction: Float, thumbHalfWidthPx: Float): Float =
    thumbHalfWidthPx + fraction.coerceIn(0f, 1f) * (trackWidthPx - 2f * thumbHalfWidthPx).coerceAtLeast(0f)

/**
 * Where the value bubble goes, in window pixels, and where its tail points.
 *
 * @property left The bubble's left edge.
 * @property top The bubble's top edge.
 * @property tailCenterX The x of the tail's centre from the bubble's left edge, or `null` when the bubble sits beside
 *   the thumb and has no tail.
 */
internal data class BubblePlacement(val left: Int, val top: Int, val tailCenterX: Int?)

/**
 * Places a bubble of [bubbleWidth] by [bubbleHeight] (tail included) for a thumb centred at [thumbX], [thumbY].
 *
 * The bubble is centred over the thumb with its lower edge [rise] above the thumb's centre, and kept [edgeMargin]
 * inside [safeArea] sideways, the tail sliding along it to stay over the thumb but at least [tailInset] from either
 * end. When there is no room above, it moves beside the thumb, on the side with more room: its near edge [sideGap]
 * from the thumb's centre and the middle of its body [sideRise] above it (the body is [bubbleHeight] less
 * [tailHeight] high).
 */
internal fun placeBubble(
    thumbX: Int,
    thumbY: Int,
    bubbleWidth: Int,
    bubbleHeight: Int,
    safeArea: IntRect,
    edgeMargin: Int,
    rise: Int,
    sideGap: Int,
    sideRise: Int,
    tailHeight: Int,
    tailInset: Int,
): BubblePlacement {
    val minLeft = safeArea.left + edgeMargin
    val maxLeft = (safeArea.right - edgeMargin - bubbleWidth).coerceAtLeast(minLeft)
    val aboveTop = thumbY - rise - bubbleHeight
    if (aboveTop >= safeArea.top + edgeMargin) {
        val left = (thumbX - bubbleWidth / 2).coerceIn(minLeft, maxLeft)
        val tailMax = (bubbleWidth - tailInset).coerceAtLeast(tailInset)
        return BubblePlacement(left, aboveTop, (thumbX - left).coerceIn(tailInset, tailMax))
    }
    val roomRight = safeArea.right - thumbX
    val roomLeft = thumbX - safeArea.left
    val wantedLeft = if (roomRight >= roomLeft) thumbX + sideGap else thumbX - sideGap - bubbleWidth
    val bodyHeight = bubbleHeight - tailHeight
    val top = (thumbY - sideRise - bodyHeight / 2).coerceAtLeast(safeArea.top + edgeMargin)
    return BubblePlacement(wantedLeft.coerceIn(minLeft, maxLeft), top, null)
}

private data class BubblePositionProvider(
    val thumbX: Int,
    val insets: IntRect,
    val edgeMargin: Int,
    val rise: Int,
    val sideGap: Int,
    val sideRise: Int,
    val tailHeight: Int,
    val tailInset: Int,
    val onPlaced: (Int?) -> Unit,
) : PopupPositionProvider {
    override fun calculatePosition(
        anchorBounds: IntRect,
        windowSize: IntSize,
        layoutDirection: LayoutDirection,
        popupContentSize: IntSize,
    ): IntOffset {
        val safeArea = IntRect(
            left = insets.left,
            top = insets.top,
            right = windowSize.width - insets.right,
            bottom = windowSize.height - insets.bottom,
        )
        val placement = placeBubble(
            thumbX = anchorBounds.left + thumbX,
            thumbY = anchorBounds.center.y,
            bubbleWidth = popupContentSize.width,
            bubbleHeight = popupContentSize.height,
            safeArea = safeArea,
            edgeMargin = edgeMargin,
            rise = rise,
            sideGap = sideGap,
            sideRise = sideRise,
            tailHeight = tailHeight,
            tailInset = tailInset,
        )
        onPlaced(placement.tailCenterX)
        return IntOffset(placement.left, placement.top)
    }
}

@OptIn(ExperimentalComposeUiApi::class)
@Composable
private fun SliderValueBubble(
    visible: Boolean,
    text: String,
    thumbX: Int,
    accent: Color,
) {
    // Fade and scale in from 80 % over 100 ms, fade out over 150 ms; the device's animation scale applies.
    val progress by animateFloatAsState(
        targetValue = if (visible) 1f else 0f,
        animationSpec = tween(durationMillis = if (visible) 100 else 150),
        label = "sliderBubble",
    )
    if (!visible && progress <= 0f) return

    val density = LocalDensity.current
    val layoutDirection = LocalLayoutDirection.current
    val safeDrawing = WindowInsets.safeDrawing
    val insets = IntRect(
        left = safeDrawing.getLeft(density, layoutDirection),
        top = safeDrawing.getTop(density),
        right = safeDrawing.getRight(density, layoutDirection),
        bottom = safeDrawing.getBottom(density),
    )
    // The tail's x, written while the popup is laid out and read only when it is drawn.
    var tailCenterX by remember { mutableStateOf<Int?>(null) }
    // The widest the bubble got during this touch, so a changing value does not make it jitter.
    var widestPx by remember { mutableIntStateOf(0) }
    val provider = remember(thumbX, insets, density) {
        with(density) {
            BubblePositionProvider(
                thumbX = thumbX,
                insets = insets,
                edgeMargin = BubbleEdgeMargin.roundToPx(),
                rise = BubbleRise.roundToPx(),
                sideGap = BubbleSideGap.roundToPx(),
                sideRise = BubbleSideRise.roundToPx(),
                tailHeight = BubbleTailHeight.roundToPx(),
                tailInset = (BubbleCornerRadius + BubbleTailWidth / 2).roundToPx(),
                onPlaced = { tailCenterX = it },
            )
        }
    }

    Popup(
        popupPositionProvider = provider,
        properties = PopupProperties(focusable = false, clippingEnabled = false),
    ) {
        val tailHeightPx = with(density) { BubbleTailHeight.toPx() }
        val tailHalfPx = with(density) { BubbleTailWidth.toPx() / 2f }
        val borderPx = with(density) { BubbleBorderWidth.toPx() }
        Column(
            modifier = Modifier
                .testTag(RUNOUT_SLIDER_BUBBLE_TAG)
                // Not in the accessibility tree: the slider already announces its value.
                .semantics(mergeDescendants = true) { invisibleToUser() }
                .graphicsLayer {
                    alpha = progress
                    val scale = 0.8f + 0.2f * progress
                    scaleX = scale
                    scaleY = scale
                }
                .drawBehind {
                    val tailX = tailCenterX?.toFloat() ?: return@drawBehind
                    val tail = Path().apply {
                        moveTo(tailX - tailHalfPx, size.height - tailHeightPx)
                        lineTo(tailX, size.height)
                        lineTo(tailX + tailHalfPx, size.height - tailHeightPx)
                        close()
                    }
                    drawPath(tail, BubbleFill)
                    drawPath(tail, accent, style = Stroke(width = borderPx))
                }
                .padding(bottom = BubbleTailHeight),
        ) {
            val shape = RoundedCornerShape(BubbleCornerRadius)
            Box(
                modifier = Modifier
                    .shadow(6.dp, shape)
                    .background(BubbleFill, shape)
                    .border(BorderStroke(BubbleBorderWidth, accent), shape)
                    .onSizeChanged { widestPx = maxOf(widestPx, it.width) }
                    .defaultMinSize(
                        minWidth = maxOf(BubbleMinWidth, with(density) { widestPx.toDp() }),
                        minHeight = BubbleHeight,
                    )
                    .padding(horizontal = BubbleSidePadding),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = text,
                    style = TextStyle(
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                        fontFeatureSettings = "tnum",
                    ),
                    color = Color.White,
                    maxLines = 1,
                )
            }
        }
    }
}
