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
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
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
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.runout.app.planning.CueRestComparison
import com.runout.app.planning.BallInHandState
import com.runout.app.planning.CueRestSide
import com.runout.app.planning.FoulEvidence
import com.runout.app.planning.FoulMark
import com.runout.engine.model.PocketId
import com.runout.engine.planner.PlannedShotStep
import com.runout.engine.profile.FoulKind
import com.runout.engine.profile.MissReason
import kotlin.math.roundToInt

/** The one-line tip under the step bar the first time Played is on offer. */
internal const val PLAYED_TIP_TEXT: String = "Played records what really happened so Runout can learn your game."

/** The text of the banner above the table while the balls are being moved. */
internal const val TABLE_UPDATE_BANNER_TEXT: String = "Move the balls to where they stopped"

/** The text of the banner above the table while the cue ball is placed with ball in hand. */
internal const val BALL_IN_HAND_BANNER_TEXT: String = "Drag the cue ball to where you want it"

/** The line under the table while the cue ball is placed with ball in hand. */
internal const val BALL_IN_HAND_HINT_TEXT: String = "Drag the cue ball • Done plans from here"

/** The line under the table while the balls are being moved after a shot. */
internal const val TABLE_UPDATE_HINT_TEXT: String = "Drag balls to where they stopped • Done records the shot"

/** The content description of the cue ball while it is placed with ball in hand. */
internal const val BALL_IN_HAND_CUE_BALL_DESCRIPTION: String =
    "Cue ball, ball in hand. Double-tap and hold, then drag to place it."

/**
 * The two ways out of a short job on the table that replaces the step bar (moving the balls after a shot, placing the cue
 * ball with ball in hand), which the table screens show as the banner above the table. [text] is the banner's instruction
 * and [hint] the line under the table.
 */
data class TableUpdateUi(
    val onCancel: () -> Unit,
    val onDone: () -> Unit,
    val text: String = TABLE_UPDATE_BANNER_TEXT,
    val hint: String = TABLE_UPDATE_HINT_TEXT,
)

/** The reasons offered under Missed, in the order they are shown, with the word on the chip. */
internal val missReasonChoices: List<Pair<MissReason, String>> = listOf(
    MissReason.THIN to "Thin",
    MissReason.THICK to "Thick",
    MissReason.TOO_SOFT to "Soft",
    MissReason.TOO_HARD to "Hard",
    MissReason.RATTLED to "Rattled",
)

/** One answer of the "Was it a foul?" row: the chip's [label], its spoken [description] and whether it can follow a made shot. */
internal data class FoulChoice(
    val kind: FoulKind,
    val label: String,
    val description: String,
    val offeredAfterMade: Boolean = true,
)

/** The answers of the "Was it a foul?" row, in the order they are shown. */
internal val foulChoices: List<FoulChoice> = listOf(
    FoulChoice(FoulKind.SCRATCH, "Scratch", "Scratch: the cue ball went in"),
    FoulChoice(FoulKind.NO_CUSHION, "No cushion", "No cushion: no ball reached a cushion", offeredAfterMade = false),
    FoulChoice(FoulKind.WRONG_BALL_FIRST, "Wrong ball first", "Wrong ball first"),
    FoulChoice(FoulKind.BALL_OFF_TABLE, "Ball off the table", "Ball off the table"),
    FoulChoice(FoulKind.OTHER, "Other", "Other foul, such as a touched ball or a double hit"),
)

/** The answers offered after a shot that was [made] or missed: No cushion follows a miss only. */
internal fun foulChoicesAfter(made: Boolean): List<FoulChoice> = foulChoices.filter { !made || it.offeredAfterMade }

/** The header of the foul row. */
internal const val FOUL_QUESTION: String = "Was it a foul?"

/** The line under the header of the foul row. */
internal const val FOUL_ROW_HINT: String = "Leave it empty if the shot was legal."

/** The foul in plain words, as the Pro snackbar and the Ball in Hand card name it. */
internal fun foulPlainName(foul: FoulKind): String = when (foul) {
    FoulKind.SCRATCH -> "scratch"
    FoulKind.NO_CUSHION -> "no cushion"
    FoulKind.WRONG_BALL_FIRST -> "wrong ball first"
    FoulKind.BALL_OFF_TABLE -> "ball off the table"
    FoulKind.OTHER -> "other"
}

/** The words that follow a chip's label while the table points to it: " · from the table" or " · suggested". */
private fun FoulMark.labelSuffix(): String = when (this) {
    FoulMark.FROM_TABLE -> " · from the table"
    FoulMark.SUGGESTED -> " · suggested"
}

/** The words that follow a marked chip's name in its spoken description: ", from the table" or ", suggested". */
private fun FoulMark.descriptionSuffix(): String = when (this) {
    FoulMark.FROM_TABLE -> ", from the table"
    FoulMark.SUGGESTED -> ", suggested"
}

/** The line of the foul check that says what the table shows. */
internal fun foulEvidenceLine(evidence: FoulEvidence): String = when (evidence.kind) {
    FoulKind.SCRATCH -> "From the table: the cue ball was potted."
    FoulKind.BALL_OFF_TABLE ->
        if (evidence.ballNumber == null || evidence.ballNumber == 0) {
            "From the table: the cue ball went off the table."
        } else {
            "From the table: ball #${evidence.ballNumber} went off the table."
        }
    FoulKind.NO_CUSHION -> "Suggested: no ball seems to have reached a cushion. Check before you record."
    FoulKind.WRONG_BALL_FIRST, FoulKind.OTHER -> error("The table never points to ${evidence.kind}.")
}

/** The sheet title for [step]: "Shot 3 · #3 into Foot Right". */
internal fun tableUpdateTitle(step: PlannedShotStep): String =
    "Shot ${step.stepNumber} · #${step.targetBall.number} into ${pocketPhrase(step.pocketId)}"

private fun pocketPhrase(pocket: PocketId): String = "${pocket.displayName} pocket"

/** A cue ball that is off the plan is said to be at least this far (1 cm) off it. */
private const val MIN_CUE_REST_MISS_METERS: Double = 0.01

/**
 * The fact Pro adds to the "Shot recorded" snackbar, e.g. "cue ball 24 cm past the plan", or `null` when there is nothing to
 * say (no cue ball on the table).
 */
internal fun cueRestFact(comparison: CueRestComparison?, units: UnitSystem): String? {
    comparison ?: return null
    if (comparison.side == CueRestSide.ON_PLAN) return "cue ball on the plan"
    val distance = units.distance(comparison.distanceMeters.coerceAtLeast(MIN_CUE_REST_MISS_METERS))
    val where = when (comparison.side) {
        CueRestSide.PAST -> "past the plan"
        CueRestSide.SHORT -> "short of the plan"
        CueRestSide.SIDEWAYS, CueRestSide.ON_PLAN -> "off the plan"
    }
    return "cue ball $distance $where"
}

/**
 * The snackbar text after a shot is recorded: Simple says it was recorded, Pro adds how far the cue ball was from the plan.
 * After a [foul] it says the opponent has ball in hand, Pro naming the foul; the run is over, so the cue ball's distance
 * from the plan is left out.
 */
internal fun shotRecordedMessage(
    displayMode: AppDisplayMode,
    comparison: CueRestComparison?,
    units: UnitSystem,
    foul: FoulKind? = null,
): String {
    if (foul != null) {
        val named = if (displayMode == AppDisplayMode.PRO) "foul (${foulPlainName(foul)})" else "foul"
        return "Shot recorded · $named, ball in hand to your opponent"
    }
    val fact = if (displayMode == AppDisplayMode.PRO) cueRestFact(comparison, units) else null
    return if (fact != null) "Shot recorded · $fact" else "Shot recorded"
}

/**
 * The sheet that opens when the player taps Played: did the shot drop, why not when it did not, and how to say where
 * the balls stopped. Nothing is recorded here; the choices go to the caller, which starts the update.
 *
 * @param title What was played, from [tableUpdateTitle].
 * @param made The answer to "Did it drop?", `null` until the player chooses.
 * @param missReason The optional reason chosen under Missed.
 * @param foul The foul chosen in the "Was it a foul?" row, `null` for a legal shot.
 * @param onMadeChange Called with `true` for Made and `false` for Missed.
 * @param onMissReasonChange Called with the reason tapped, or `null` when the chosen one is tapped again.
 * @param onFoulChange Called with the foul tapped, or `null` when the chosen one is tapped again; `null` hides the row.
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
    foul: FoulKind? = null,
    onFoulChange: ((FoulKind?) -> Unit)? = null,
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
            foul = foul,
            onFoulChange = onFoulChange,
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
    foul: FoulKind? = null,
    onFoulChange: ((FoulKind?) -> Unit)? = null,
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

        if (made != null && onFoulChange != null) {
            FoulChoiceRow(made = made, foul = foul, onFoulChange = onFoulChange)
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

/**
 * The "Was it a foul?" row: one wrapping row of single-choice chips, each at least 48 dp high. [made] decides which are
 * offered (No cushion follows a miss only), [foul] is the chosen one and tapping it again clears it. While the table
 * points to a foul ([evidence]) its chip says so in its label and its spoken description.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun FoulChoiceRow(
    made: Boolean,
    foul: FoulKind?,
    onFoulChange: (FoulKind?) -> Unit,
    modifier: Modifier = Modifier,
    evidence: FoulEvidence? = null,
) {
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(RunoutSpacing.Element)) {
        Text(
            text = FOUL_QUESTION,
            modifier = Modifier.semantics { heading() },
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurface,
        )
        Text(
            text = FOUL_ROW_HINT,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        FlowRow(
            modifier = Modifier.selectableGroup(),
            horizontalArrangement = Arrangement.spacedBy(RunoutSpacing.Element),
            verticalArrangement = Arrangement.spacedBy(RunoutSpacing.Element),
        ) {
            foulChoicesAfter(made).forEach { choice ->
                val mark = evidence?.takeIf { it.kind == choice.kind }?.mark
                FilterChip(
                    selected = foul == choice.kind,
                    onClick = { onFoulChange(if (foul == choice.kind) null else choice.kind) },
                    modifier = Modifier
                        .defaultMinSize(minHeight = RunoutSpacing.MinTouchTarget)
                        .semantics {
                            contentDescription = if (mark != null) choice.label + mark.descriptionSuffix() else choice.description
                        },
                    label = { Text(if (mark != null) choice.label + mark.labelSuffix() else choice.label) },
                )
            }
        }
    }
}

/**
 * The sheet that opens again before a shot is recorded when the update shows a foul the player has not chosen. It shows
 * the foul row with the chip the table points to marked, one line of evidence, **Record shot** and **Back to the table**.
 * [foul] is the player's choice, or the one the table points to when they chose none.
 *
 * @param title The same title as the Played sheet.
 * @param made Whether the shot was made, which decides the chips offered.
 * @param evidence What the table shows.
 * @param onRecord Records the shot with [foul].
 * @param onBack Back to moving the balls or to the photo check, with nothing recorded; also Back and a swipe down.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun FoulCheckSheet(
    title: String,
    made: Boolean,
    evidence: FoulEvidence,
    foul: FoulKind?,
    onFoulChange: (FoulKind?) -> Unit,
    onRecord: () -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onBack,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface,
        modifier = modifier,
    ) {
        FoulCheckContent(
            title = title,
            made = made,
            evidence = evidence,
            foul = foul,
            onFoulChange = onFoulChange,
            onRecord = onRecord,
            onBack = onBack,
        )
    }
}

/** The body of [FoulCheckSheet], apart from the sheet, so it can be shown and tested on its own. */
@Composable
internal fun FoulCheckContent(
    title: String,
    made: Boolean,
    evidence: FoulEvidence,
    foul: FoulKind?,
    onFoulChange: (FoulKind?) -> Unit,
    onRecord: () -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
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
            modifier = Modifier.semantics { heading() },
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurface,
        )
        FoulChoiceRow(made = made, foul = foul, onFoulChange = onFoulChange, evidence = evidence)
        Text(
            text = foulEvidenceLine(evidence),
            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Button(
            onClick = onRecord,
            modifier = Modifier
                .fillMaxWidth()
                .defaultMinSize(minHeight = 52.dp),
        ) {
            Text("Record shot", fontWeight = FontWeight.Bold)
        }
        TextButton(
            onClick = onBack,
            modifier = Modifier
                .fillMaxWidth()
                .defaultMinSize(minHeight = RunoutSpacing.MinTouchTarget),
        ) {
            Text("Back to the table")
        }
    }
}

/** What the Ball in Hand card says: its [title] and [body], and its one [action], which [resetsTable] when the rack is lost. */
internal data class BallInHandText(
    val title: String,
    val body: String,
    val action: String,
    val resetsTable: Boolean,
)

/** What the plan screens show after a recorded foul: the card's [text] and what its action does ([onAction]). */
internal data class BallInHandUi(val text: BallInHandText, val onAction: () -> Unit)

/** The text of the Ball in Hand card for [state]; Pro names the foul in the title. */
internal fun ballInHandText(state: BallInHandState, displayMode: AppDisplayMode): BallInHandText {
    if (state.aftermath.rackLost) {
        return BallInHandText(
            title = "Foul with the 8-ball: you lose the rack",
            body = "Under the rules this rack is over. Reset the table to start a new one.",
            action = "Reset table",
            resetsTable = true,
        )
    }
    val named = if (displayMode == AppDisplayMode.PRO) "Foul (${foulPlainName(state.foul)})" else "Foul"
    val respot = if (state.aftermath.gameBallRespotted) {
        "The ${state.aftermath.gameBallNumber} comes back up: Runout puts it on the foot spot. "
    } else {
        ""
    }
    return BallInHandText(
        title = "$named: your opponent has ball in hand",
        body = respot + "Your run ends here. To keep practising, take the ball in hand yourself: " +
            "place the cue ball and Runout plans from there.",
        action = "Place the cue ball",
        resetsTable = false,
    )
}

/**
 * The card that takes the shot card's place after a recorded foul: it says the opponent has ball in hand and offers the one
 * way on, [BallInHandText.action]. Its title is a polite live region, so it is announced once when the card appears. The
 * [compact] card (the fullscreen table) leaves out the body.
 */
@Composable
internal fun BallInHandCard(
    ui: BallInHandUi,
    modifier: Modifier = Modifier,
    compact: Boolean = false,
) {
    val text = ui.text
    Card(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, RunoutColors.WarningAmber),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(RunoutSpacing.Card),
            verticalArrangement = Arrangement.spacedBy(RunoutSpacing.Element),
        ) {
            Text(
                text = text.title,
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface,
            )
            if (!compact) {
                Text(
                    text = text.body,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Button(
                onClick = ui.onAction,
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = RunoutSpacing.MinTouchTarget),
            ) {
                Text(text.action, fontWeight = FontWeight.SemiBold)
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
                text = ui.text,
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
