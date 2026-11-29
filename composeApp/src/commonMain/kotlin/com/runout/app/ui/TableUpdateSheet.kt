package com.runout.app.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.runout.app.planning.CueRestComparison
import com.runout.app.planning.CueRestSide
import com.runout.engine.model.PocketId
import com.runout.engine.planner.PlannedShotStep
import com.runout.engine.profile.MissReason
import kotlin.math.roundToInt

/** The one-line tip under the step bar the first time Played is on offer. */
internal const val PLAYED_TIP_TEXT: String = "Played records what really happened so Runout can learn your game."

/** The text of the banner above the table while the balls are being moved. */
internal const val TABLE_UPDATE_BANNER_TEXT: String = "Move the balls to where they stopped"

/** The two ways out of moving the balls after a shot, which the table screens show as the banner above the table. */
data class TableUpdateUi(
    val onCancel: () -> Unit,
    val onDone: () -> Unit,
)

/** The reasons offered under Missed, in the order they are shown, with the word on the chip. */
internal val missReasonChoices: List<Pair<MissReason, String>> = listOf(
    MissReason.THIN to "Thin",
    MissReason.THICK to "Thick",
    MissReason.TOO_SOFT to "Soft",
    MissReason.TOO_HARD to "Hard",
    MissReason.RATTLED to "Rattled",
)

/** The sheet title for [step]: "Shot 3 · #3 into Foot Right". */
internal fun tableUpdateTitle(step: PlannedShotStep): String =
    "Shot ${step.stepNumber} · #${step.targetBall.number} into ${pocketPhrase(step.pocketId)}"

private fun pocketPhrase(pocket: PocketId): String = "${pocket.displayName} pocket"

/**
 * The fact Pro adds to the "Shot recorded" snackbar, e.g. "cue ball 24 cm past the plan", or `null` when there is nothing to
 * say (no cue ball on the table).
 */
internal fun cueRestFact(comparison: CueRestComparison?): String? {
    comparison ?: return null
    if (comparison.side == CueRestSide.ON_PLAN) return "cue ball on the plan"
    val cm = (comparison.distanceMeters * 100.0).roundToInt().coerceAtLeast(1)
    val where = when (comparison.side) {
        CueRestSide.PAST -> "past the plan"
        CueRestSide.SHORT -> "short of the plan"
        CueRestSide.SIDEWAYS, CueRestSide.ON_PLAN -> "off the plan"
    }
    return "cue ball $cm cm $where"
}

/** The snackbar text after a shot is recorded: Simple says it was recorded, Pro adds how far the cue ball was from the plan. */
internal fun shotRecordedMessage(displayMode: AppDisplayMode, comparison: CueRestComparison?): String {
    val fact = if (displayMode == AppDisplayMode.PRO) cueRestFact(comparison) else null
    return if (fact != null) "Shot recorded · $fact" else "Shot recorded"
}

/**
 * The sheet that opens when the player taps Played: did the shot drop, why not when it did not, and how to say where
 * the balls stopped. Nothing is recorded here; the choices go to the caller, which starts the update.
 *
 * @param title What was played, from [tableUpdateTitle].
 * @param made The answer to "Did it drop?", `null` until the player chooses.
 * @param missReason The optional reason chosen under Missed.
 * @param onMadeChange Called with `true` for Made and `false` for Missed.
 * @param onMissReasonChange Called with the reason tapped, or `null` when the chosen one is tapped again.
 * @param onMoveBalls Starts the update on the table.
 * @param onSkip Accepts the planned outcome and records nothing; `null` hides the link (the shot cannot be accepted).
 * @param onTakePhoto Starts the update from a photo; `null` hides the button.
 * @param onTableFeedback Opens the table feedback sheet; `null` hides the link.
 * @param onDismiss Back or a swipe down: nothing is recorded.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun TableUpdateSheet(
    title: String,
    made: Boolean?,
    missReason: MissReason?,
    onMadeChange: (Boolean) -> Unit,
    onMissReasonChange: (MissReason?) -> Unit,
    onMoveBalls: () -> Unit,
    onSkip: (() -> Unit)?,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    onTakePhoto: (() -> Unit)? = null,
    onTableFeedback: (() -> Unit)? = null,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface,
        modifier = modifier,
    ) {
        TableUpdateSheetContent(
            title = title,
            made = made,
            missReason = missReason,
            onMadeChange = onMadeChange,
            onMissReasonChange = onMissReasonChange,
            onMoveBalls = onMoveBalls,
            onSkip = onSkip,
            onTakePhoto = onTakePhoto,
            onTableFeedback = onTableFeedback,
        )
    }
}

/** The body of [TableUpdateSheet], apart from the sheet, so it can be shown and tested on its own. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun TableUpdateSheetContent(
    title: String,
    made: Boolean?,
    missReason: MissReason?,
    onMadeChange: (Boolean) -> Unit,
    onMissReasonChange: (MissReason?) -> Unit,
    onMoveBalls: () -> Unit,
    onSkip: (() -> Unit)?,
    modifier: Modifier = Modifier,
    onTakePhoto: (() -> Unit)? = null,
    onTableFeedback: (() -> Unit)? = null,
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = RunoutSpacing.Margin, vertical = RunoutSpacing.Element),
        verticalArrangement = Arrangement.spacedBy(RunoutSpacing.Card),
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurface,
        )

        Column(verticalArrangement = Arrangement.spacedBy(RunoutSpacing.Element)) {
            Text(
                text = "Did it drop?",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
            )
            MadeMissedChoice(made = made, onMadeChange = onMadeChange)
            if (made == false) {
                Text(
                    text = "How? (optional)",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(RunoutSpacing.Element),
                    verticalArrangement = Arrangement.spacedBy(RunoutSpacing.Element),
                ) {
                    missReasonChoices.forEach { (reason, label) ->
                        FilterChip(
                            selected = missReason == reason,
                            onClick = { onMissReasonChange(if (missReason == reason) null else reason) },
                            modifier = Modifier.defaultMinSize(minHeight = RunoutSpacing.MinTouchTarget),
                            label = { Text(label) },
                        )
                    }
                }
            }
        }

        Column(verticalArrangement = Arrangement.spacedBy(RunoutSpacing.Element)) {
            Text(
                text = "Where did the balls stop?",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Button(
                onClick = onMoveBalls,
                enabled = made != null,
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = RunoutSpacing.MinTouchTarget),
            ) {
                Text("Move balls on table", fontWeight = FontWeight.SemiBold)
            }
            if (onTakePhoto != null) {
                OutlinedButton(
                    onClick = onTakePhoto,
                    enabled = made != null,
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = RunoutSpacing.MinTouchTarget),
                ) {
                    Text("Take a photo")
                }
            }
            if (made == null) {
                Text(
                    text = "Choose Made or Missed first.",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        if (onSkip != null) {
            TextButton(
                onClick = onSkip,
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = RunoutSpacing.MinTouchTarget),
            ) {
                Text("Skip, don't record")
            }
        }
        if (onTableFeedback != null) {
            TextButton(
                onClick = onTableFeedback,
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = RunoutSpacing.MinTouchTarget),
            ) {
                Text(
                    text = "Table feels off? Tell Runout how it plays",
                    textAlign = TextAlign.Center,
                )
            }
        }
    }
}

/** Two connected choices, Made and Missed, each at least 48 dp high and half the width. */
@Composable
private fun MadeMissedChoice(
    made: Boolean?,
    onMadeChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .selectableGroup(),
        horizontalArrangement = Arrangement.spacedBy(RunoutSpacing.Element),
    ) {
        listOf(true to "Made", false to "Missed").forEach { (value, label) ->
            val selected = made == value
            Surface(
                modifier = Modifier
                    .weight(1f)
                    .defaultMinSize(minHeight = RunoutSpacing.MinTouchTarget)
                    .selectable(selected = selected, role = Role.RadioButton, onClick = { onMadeChange(value) }),
                shape = RoundedCornerShape(12.dp),
                color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant,
                border = BorderStroke(
                    1.dp,
                    if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
                ),
            ) {
                Box(
                    modifier = Modifier.defaultMinSize(minHeight = RunoutSpacing.MinTouchTarget),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = label,
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                        color = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
                        textAlign = TextAlign.Center,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

/**
 * The banner above the table while the balls are being moved: what to do, and Cancel and Done (each 48 dp). It takes the
 * place of the step bar, so Prev and Next cannot be used meanwhile.
 */
@Composable
internal fun TableUpdateBanner(
    ui: TableUpdateUi,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        color = RunoutColors.SurfaceMid,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.55f)),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = RunoutSpacing.Card, end = RunoutSpacing.Micro, top = RunoutSpacing.Micro, bottom = RunoutSpacing.Micro),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(RunoutSpacing.Micro),
        ) {
            Text(
                text = TABLE_UPDATE_BANNER_TEXT,
                modifier = Modifier.weight(1f),
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
            )
            TextButton(
                onClick = ui.onCancel,
                modifier = Modifier.defaultMinSize(minWidth = RunoutSpacing.MinTouchTarget, minHeight = RunoutSpacing.MinTouchTarget),
            ) {
                Text("Cancel", maxLines = 1, softWrap = false)
            }
            Button(
                onClick = ui.onDone,
                modifier = Modifier.defaultMinSize(minWidth = RunoutSpacing.MinTouchTarget, minHeight = RunoutSpacing.MinTouchTarget),
            ) {
                Text("Done", fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false)
            }
        }
    }
}
