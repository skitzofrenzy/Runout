package com.runout.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.runout.app.planning.ChosenStopOutcome
import com.runout.app.planning.ChosenStopResult
import com.runout.engine.math.Vec2
import com.runout.engine.model.PlayerProfile
import com.runout.engine.planner.RollingPlanState

private const val STOP_ANNOUNCE_KEY: String = "stop"

/** Test tag of the "Your stop" block in the shot card and in the sheet. */
internal const val YOUR_STOP_BLOCK_TAG: String = "yourStopBlock"

/** Test tag of the step bar's line about the result. */
internal const val STOP_BAR_LINE_TAG: String = "stopBarLine"

/** Test tag of the sheet that holds the result in full. */
internal const val YOUR_STOP_SHEET_TAG: String = "yourStopSheet"

/** Test tag prefix of a way to get there; the index into the result's candidates follows. */
internal const val STOP_WAY_TAG_PREFIX: String = "stopWay"

/**
 * What the Plan screens show about the cue ball stop the player chose: the result of the last request, whether one is
 * still being worked out, and what a tap on a way to get there or on **Details** does.
 *
 * @property result The result for the focused step, or `null` when there is none to show.
 * @property isWorking True from a release until the planner has caught up with it.
 * @property displayMode Simple words the result in plain English; Pro adds the figures and the other ways.
 * @property units The measurement system the distances and speeds are worded in.
 */
internal data class ChosenStopUi(
    val result: ChosenStopResult?,
    val isWorking: Boolean,
    val displayMode: AppDisplayMode,
    val units: UnitSystem = UnitSystem.DEFAULT,
    val onPickWay: (Int) -> Unit = {},
    val onShowDetails: () -> Unit = {},
) {
    val isSimple: Boolean
        get() = displayMode == AppDisplayMode.SIMPLE

    /** True when there is something to say: a request is being worked out or has a result. */
    val hasContent: Boolean
        get() = isWorking || result != null

    /** The step bar's line, or `null` while nothing has been asked. */
    fun barLine(): StopBarLine? {
        if (isWorking) return StopBarLine(ChosenStopWording.WORKING, ChosenStopWording.WORKING, onDetails = null, isWorking = true)
        val shown = result ?: return null
        return StopBarLine(
            text = ChosenStopWording.stepBarLine(shown, isSimple, units),
            announcement = ChosenStopWording.announcement(shown, isSimple, units),
            onDetails = if (shown.outcome == ChosenStopOutcome.APPLIED) onShowDetails else null,
            // A spot no stroke reaches may take two lines; every other line is one, with an ellipsis.
            maxLines = if (shown.outcome == ChosenStopOutcome.APPLIED) 1 else 2,
        )
    }
}

/**
 * One line under the step bar: [text] on screen, [announcement] for a screen reader, and **Details** when there is an
 * [onDetails]. While [isWorking] it takes the place of the run-out line. It runs to [maxLines] lines at most.
 */
data class StopBarLine(
    val text: String,
    val announcement: String,
    val onDetails: (() -> Unit)?,
    val isWorking: Boolean = false,
    val maxLines: Int = 1,
)

/** The step bar's line about the chosen stop, with **Details** at its end when the result has more to show. */
@Composable
internal fun StopBarLineRow(line: StopBarLine, modifier: Modifier = Modifier) {
    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (line.isWorking) {
            // The line keeps its height while the show delay runs.
            InlineLoader(
                waiting = true,
                phrase = line.text,
                modifier = Modifier.weight(1f).padding(horizontal = 4.dp).testTag(STOP_BAR_LINE_TAG),
                announceKey = STOP_ANNOUNCE_KEY,
                style = MaterialTheme.typography.bodySmall,
                reservedHeight = 20.dp,
            )
            return@Row
        }
        Text(
            text = line.text,
            modifier = Modifier
                .weight(1f)
                .padding(horizontal = 4.dp)
                .testTag(STOP_BAR_LINE_TAG)
                .semantics {
                    liveRegion = LiveRegionMode.Polite
                    contentDescription = line.announcement
                },
            style = MaterialTheme.typography.bodySmall,
            fontWeight = FontWeight.Medium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = line.maxLines,
            overflow = TextOverflow.Ellipsis,
        )
        if (line.onDetails != null) {
            TextButton(
                onClick = line.onDetails,
                modifier = Modifier.defaultMinSize(minWidth = RunoutSpacing.MinTouchTarget, minHeight = RunoutSpacing.MinTouchTarget),
            ) {
                Text(ChosenStopWording.DETAILS, fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

/**
 * The "Your stop" block of the shot card and the sheet: the stroke that stops the cue ball where the player asked, its
 * route, what it leaves on the next ball and, in Pro, the other ways to get there. A divider inset by 16 dp opens it, so
 * it reads as a sub-row of the card it sits in. Shows nothing while there is nothing to show.
 */
@Composable
internal fun YourStopBlock(ui: ChosenStopUi, modifier: Modifier = Modifier, withDivider: Boolean = true) {
    if (!ui.hasContent) return
    Column(modifier = modifier.fillMaxWidth()) {
        if (withDivider) {
            HorizontalDivider(
                modifier = Modifier.padding(horizontal = 16.dp),
                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f),
            )
        }
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = if (withDivider) RunoutSpacing.Element else 0.dp)
                .testTag(YOUR_STOP_BLOCK_TAG),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(
                text = ChosenStopWording.HEADER,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
            )
            val result = ui.result
            if (ui.isWorking || result == null) {
                InlineLoader(
                    waiting = true,
                    phrase = ChosenStopWording.WORKING,
                    announceKey = STOP_ANNOUNCE_KEY,
                    style = MaterialTheme.typography.bodySmall,
                    reservedHeight = 20.dp,
                )
            } else {
                when (result.outcome) {
                    ChosenStopOutcome.FAILED -> BlockLine(ChosenStopWording.FAILED)
                    ChosenStopOutcome.NOT_REACHED ->
                        ChosenStopWording.notReachedLines(result, ui.isSimple, ui.units).forEach { BlockLine(it) }
                    ChosenStopOutcome.APPLIED -> if (ui.isSimple) SimpleReached(result, ui.units) else ProReached(result, ui.units, ui.onPickWay)
                }
            }
        }
    }
}

@Composable
private fun BlockLine(text: String, emphasised: Boolean = false) {
    Text(
        text = text,
        style = MaterialTheme.typography.bodySmall,
        fontWeight = if (emphasised) FontWeight.SemiBold else FontWeight.Normal,
        color = if (emphasised) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

@Composable
private fun SimpleReached(result: ChosenStopResult, units: UnitSystem) {
    BlockLine(ChosenStopWording.strokeSentence(result, units))
    ChosenStopWording.nextBallLine(result, simple = true, units = units)?.let { BlockLine(it) }
}

@Composable
private fun ProReached(result: ChosenStopResult, units: UnitSystem, onPickWay: (Int) -> Unit) {
    val applied = result.applied ?: return
    BlockLine(ChosenStopWording.proTitle(applied.missMeters, units), emphasised = true)
    BlockLine(
        ChosenStopWording.proStrokeLine(
            applied,
            result.appliedSpeedMps ?: PlayerProfile.speedForUnits(applied.speedUnits),
            units,
        ),
    )
    BlockLine(ChosenStopWording.routeLine(applied.cushions))
    result.plannerStroke?.let { BlockLine(ChosenStopWording.proChangeLine(it, applied)) }
    ChosenStopWording.nextBallLine(result, simple = false, units = units)?.let { BlockLine(it) }
    WaysToGetThere(result, units, onPickWay)
}

/** Pro: one `56 dp` row per stroke that reaches the spot, the applied one selected; a tap on another applies it. */
@Composable
private fun WaysToGetThere(result: ChosenStopResult, units: UnitSystem, onPickWay: (Int) -> Unit) {
    val ways = result.reachableIndices
    val header = ChosenStopWording.waysHeader(ways.size) ?: return
    Text(
        text = header,
        modifier = Modifier.padding(top = RunoutSpacing.Element),
        style = MaterialTheme.typography.titleSmall,
        fontWeight = FontWeight.SemiBold,
        color = MaterialTheme.colorScheme.onSurface,
    )
    for (index in ways) {
        val way = result.candidates[index]
        val selected = index == result.appliedIndex
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 56.dp)
                .testTag("$STOP_WAY_TAG_PREFIX$index")
                .selectable(selected = selected, role = Role.RadioButton, onClick = { onPickWay(index) }),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(RunoutSpacing.Element),
        ) {
            RadioButton(selected = selected, onClick = null)
            Column {
                Text(
                    text = ChosenStopWording.wayStroke(way),
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = ChosenStopWording.wayOutcome(way, units),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

/**
 * The "Your stop" bottom sheet, opened from **Details** on the step bar: the same block as the shot card in the current
 * mode. It is at most 640 dp wide and centred on a wide screen, so the table stays in view beside it, and the caller
 * drops it when the result goes.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun YourStopSheet(ui: ChosenStopUi, onDismiss: () -> Unit) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface,
        modifier = Modifier.testTag(YOUR_STOP_SHEET_TAG),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = RunoutSpacing.Margin, vertical = RunoutSpacing.Element),
            verticalArrangement = Arrangement.spacedBy(RunoutSpacing.Element),
        ) {
            YourStopBlock(ui = ui, withDivider = false)
        }
    }
}

/**
 * Everything a Plan screen needs to offer the choice of a cue ball stop: where the handle sits ([handle], `null` while it
 * is hidden), what is drawn around it ([overlay]), what the cards and the step bar say ([ui]), and what the drag does.
 * [isDragging] is true from the first move of a drag to its end, so the step bar can ignore taps meanwhile.
 */
internal class ChooseStopControls(
    val handle: Vec2?,
    val overlay: ChooseStopOverlay,
    val ui: ChosenStopUi,
    val isDragging: Boolean,
    val onDrag: (Vec2) -> Unit,
    val onReleased: (Vec2) -> Unit,
    val onCancelled: () -> Unit,
)

/**
 * Where the focused shot's cue ball stop handle sits on [plan], or `null` while it is hidden: before the first plan and
 * while the table is planned again ([plan] is `null`), in All mode, while the balls are being moved after a shot, while a
 * ball is dragged, while the plan is being worked out for another reason, after a planner failure, on the rack's last
 * ball and when the shot is not a pot as set (a combination, a kick or a safety has no fixed pocket to keep).
 */
internal fun cueStopHandleSpot(
    plan: RollingPlanState?,
    showAllSteps: Boolean,
    updatingTable: Boolean,
    draggingBall: Boolean,
    replanning: Boolean,
    planFailed: Boolean,
): Vec2? {
    if (plan == null || showAllSteps || updatingTable || draggingBall || replanning || planFailed || plan.isRackComplete) return null
    val step = plan.focusStep ?: return null
    // No position figure means the last ball of the rack: there is no leave to choose.
    if (!step.legalAsPlanned || step.positionSuccessProbability == null) return null
    return step.resultingLayout?.cueBall()?.position ?: step.uncertainty.nominalLandingPosition
}

/** What the table draws around the handle for [result] on [plan]: the cross, the planner's ring, the hint ring and the next ball. */
internal fun chooseStopOverlayFor(plan: RollingPlanState?, result: ChosenStopResult?, units: UnitSystem): ChooseStopOverlay {
    val next = plan?.window?.steps?.getOrNull(1)
    return ChooseStopOverlay(
        spot = result?.target,
        plannerStop = result?.takeIf { it.outcome == ChosenStopOutcome.APPLIED }?.plannerStroke?.rest,
        closestStop = result?.closest?.achievedRest,
        nextBallNumber = next?.targetBall?.number,
        nextBallPosition = next?.targetBall?.position,
        stateDescription = ChosenStopWording.handleStateDescription(result, units),
    )
}
