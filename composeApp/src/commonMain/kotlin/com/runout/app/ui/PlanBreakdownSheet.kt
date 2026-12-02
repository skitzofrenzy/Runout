package com.runout.app.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import com.runout.app.planning.ChoiceDemand
import com.runout.app.planning.PlanFigures
import com.runout.app.profile.StatsUnlock
import com.runout.engine.model.BallSetProfile
import com.runout.engine.model.ExperienceLevel
import com.runout.engine.model.PlayerProfile
import com.runout.engine.planner.PlannedShotStep
import com.runout.engine.planner.RollingPlanState
import com.runout.engine.planner.RollingRunoutPlanner
import com.runout.engine.planner.RunoutOdds
import com.runout.engine.planner.SeriesStep

/** Test tags of the plan breakdown. */
internal const val PLAN_BREAKDOWN_SHEET_TAG: String = "plan-breakdown-sheet"
internal const val PLAN_BREAKDOWN_LEVEL_TAG: String = "plan-breakdown-level"
internal const val PLAN_BREAKDOWN_DONE_TAG: String = "plan-breakdown-done"

/** The tag of the row of the shot with the ball whose id is [ballId] (its number, unless two balls share one). */
internal fun planBreakdownRowTag(ballId: Int): String = "plan-breakdown-row-$ballId"

/** The tag of the *Other shots* row of the ball with id [ballId] into the pocket named [pocketName]. */
internal fun otherShotRowTag(ballId: Int, pocketName: String): String = "other-shot-row-$ballId-$pocketName"

/**
 * What the breakdown shows: the plan on screen and its figures. [figures] holds the window's steps, which are the rows.
 * [shotChoice] is what the *Other shots* block at the end of the shot on the table needs; without it the block is left out.
 */
internal data class PlanBreakdownState(
    val plan: RollingPlanState,
    val figures: PlanFigures,
    val experience: ExperienceLevel,
    val simple: Boolean,
    val unlock: StatsUnlock,
    val levelProfile: PlayerProfile,
    val youProfile: PlayerProfile?,
    val ballSet: BallSetProfile,
    val shotChoice: ShotChoiceUi? = null,
)

/**
 * The breakdown of the plan on screen as a bottom sheet: what the card sums up, then one row per shot that opens into the
 * Shot and Position lines. It opens partly (the table and the card stay in view above it) and can be dragged to full height;
 * on a wide screen it is at most 640 dp wide and centred.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun PlanBreakdownSheet(
    state: PlanBreakdownState,
    onDismiss: () -> Unit,
    onOpenUnlock: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = false)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface,
        modifier = modifier.testTag(PLAN_BREAKDOWN_SHEET_TAG),
    ) {
        PlanBreakdownContent(state = state, onDone = onDismiss, onOpenUnlock = onOpenUnlock)
    }
}

/** The body of [PlanBreakdownSheet], apart from the sheet. */
@Composable
internal fun PlanBreakdownContent(
    state: PlanBreakdownState,
    onDone: () -> Unit,
    onOpenUnlock: () -> Unit,
) {
    val steps = state.figures.steps
    // The rows that are open, by ball id (two balls can share a printed number): they stay open while their ball is
    // still in the plan.
    var expanded by remember { mutableStateOf<Set<Int>>(emptySet()) }
    val stillThere = steps.map { it.targetBall.id }.toSet()
    val open = expanded.filter { it in stillThere }.toSet()
    val toEndOfRack = state.figures.glance?.coversWholeRack != false
    Column(modifier = Modifier.fillMaxWidth().fillMaxHeight(0.6f)) {
        Column(
            modifier = Modifier.padding(horizontal = RunoutSpacing.Margin),
            verticalArrangement = Arrangement.spacedBy(RunoutSpacing.Element),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = PlanBreakdownWording.TITLE,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.weight(1f),
                )
                TextButton(
                    onClick = onDone,
                    modifier = Modifier.defaultMinSize(minHeight = RunoutSpacing.MinTouchTarget).testTag(PLAN_BREAKDOWN_DONE_TAG),
                ) {
                    Text("Done", fontWeight = FontWeight.SemiBold)
                }
            }
            if (steps.isNotEmpty()) {
                Text(
                    text = PlanBreakdownWording.subtitle(steps.first().stepNumber, steps.last().stepNumber, toEndOfRack),
                    style = MaterialTheme.typography.bodySmall,
                    color = RunoutColors.TextSecondary,
                )
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
        }
        LazyColumn(modifier = Modifier.weight(1f).fillMaxWidth()) {
            item {
                Column(
                    modifier = Modifier.padding(horizontal = RunoutSpacing.Margin).padding(bottom = RunoutSpacing.Element),
                    verticalArrangement = Arrangement.spacedBy(RunoutSpacing.Element),
                ) {
                    Text(
                        text = PlanBreakdownWording.FIRST_LINE,
                        style = MaterialTheme.typography.bodySmall,
                        color = RunoutColors.TextSecondary,
                    )
                    LevelBlock(state)
                    if (!state.unlock.unlocked) {
                        UnlockLineRow(progress = state.unlock.progressText, onOpenUnlock = onOpenUnlock)
                    }
                }
            }
            items(steps, key = { it.targetBall.id }) { step ->
                val ballId = step.targetBall.id
                val isOpen = ballId in open
                HorizontalDivider(
                    modifier = Modifier.padding(horizontal = RunoutSpacing.Margin),
                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f),
                )
                ShotRow(
                    state = state,
                    step = step,
                    onTable = step === steps.first(),
                    isOpen = isOpen,
                    onToggle = { expanded = if (isOpen) open - ballId else open + ballId },
                )
            }
            if (toEndOfRack.not()) {
                item {
                    Text(
                        text = PlanBreakdownWording.FOOTER,
                        modifier = Modifier.padding(RunoutSpacing.Margin),
                        style = MaterialTheme.typography.bodySmall,
                        color = RunoutColors.TextSecondary,
                    )
                }
            }
        }
    }
}

@Composable
private fun LevelBlock(state: PlanBreakdownState) {
    val glance = state.figures.glance
    val chances = state.figures.levelChances
    val you = glance?.you?.runoutChance
    Column(
        modifier = Modifier.fillMaxWidth().testTag(PLAN_BREAKDOWN_LEVEL_TAG),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        val shots = state.figures.steps.size
        val covers = glance?.coversWholeRack
        Text(
            text = PlanGlanceWording.levelLabel(shots, covers),
            style = MaterialTheme.typography.labelSmall,
            color = RunoutColors.TextSecondary,
        )
        Text(
            text = if (chances == null) PlanGlanceWording.WORKING_IT_OUT else PlanGlanceWording.levelValue(glance?.likelyLevel),
            style = MaterialTheme.typography.bodySmall,
            fontWeight = FontWeight.SemiBold,
            color = if (chances == null) RunoutColors.TextSecondary else RunoutColors.TextPrimary,
        )
        if (state.unlock.unlocked && you != null) {
            Text(
                text = PlanGlanceWording.youLine(you, state.simple),
                style = MaterialTheme.typography.bodySmall,
                color = RunoutColors.TextPrimary,
            )
        }
        Text(
            text = PlanBreakdownWording.LEVEL_GUIDE,
            style = MaterialTheme.typography.bodySmall,
            color = RunoutColors.TextSecondary,
        )
        if (!state.simple && chances != null) {
            val likely = RunoutOdds.likelyLevel(chances)
            val pieces = PlanBreakdownWording.levelChancesPieces(chances)
            Text(
                text = buildAnnotatedString {
                    pieces.forEachIndexed { index, (level, text) ->
                        if (index > 0) append(" · ")
                        if (level == likely) {
                            withStyle(SpanStyle(fontWeight = FontWeight.SemiBold)) { append(text) }
                        } else {
                            append(text)
                        }
                        if (level == state.experience) append(" ${PlanBreakdownWording.YOUR_LEVEL}")
                    }
                    if (state.unlock.unlocked && you != null) append(" · You ${PlanGlanceWording.percent(you)}")
                },
                style = MaterialTheme.typography.bodySmall,
                color = RunoutColors.TextPrimary,
            )
        }
    }
}

@Composable
private fun ShotRow(
    state: PlanBreakdownState,
    step: PlannedShotStep,
    onTable: Boolean,
    isOpen: Boolean,
    onToggle: () -> Unit,
) {
    val figures = state.figures
    val levelStep = figures.level?.forStep(step.stepNumber)
    val youStep = if (state.unlock.unlocked) figures.you?.forStep(step.stepNumber) else null
    val settled = state.unlock.settled
    val edited = step.stepNumber in state.plan.userEditedStepNumbers
    val notWorking = !step.legalAsPlanned
    val title = PlanBreakdownWording.rowTitle(step, onTable = onTable, edited = edited)
    val reading = buildString {
        append("Shot ${step.stepNumber}, ball ${step.targetBall.number} into ${step.pocketId.displayName} pocket")
        if (onTable) append(", on the table")
        if (edited) append(", edited")
        append(". ")
        if (notWorking) {
            append("Doesn't work as set. ")
        } else if (levelStep != null) {
            append("Make ${wholePercent(levelStep.makeProbability)} percent, ${PlanGlanceWording.tier(levelStep.makeProbability).label.lowercase()}. ")
            val position = levelStep.positionChance
            if (position == null) {
                append("Last ball. ")
            } else {
                append("Position ${wholePercent(position)} percent, ${PlanGlanceWording.tier(position).label.lowercase()}. ")
            }
            if (youStep != null) {
                append("With your stats: make ${wholePercent(youStep.makeProbability)} percent")
                youStep.positionChance?.let { append(", position ${wholePercent(it)} percent") }
                append(". ")
            }
        }
        append(if (isOpen) "Expanded." else "Collapsed.")
    }
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .testTag(planBreakdownRowTag(step.targetBall.id))
                .clickable(
                    onClickLabel = if (isOpen) "Hide details" else "Show details",
                    role = Role.Button,
                    onClick = onToggle,
                )
                .semantics {
                    contentDescription = reading
                    stateDescription = if (isOpen) "Expanded" else "Collapsed"
                }
                .defaultMinSize(minHeight = if (youStep != null) 80.dp else 64.dp)
                .padding(horizontal = RunoutSpacing.Margin, vertical = RunoutSpacing.Element),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(RunoutSpacing.Card),
        ) {
            if (onTable) {
                Box(modifier = Modifier.size(width = 3.dp, height = 40.dp).background(RunoutColors.PrimaryCyan))
            }
            BallNumberBadge(ballNumber = step.targetBall.number, ballSet = state.ballSet, sizeDp = 24.dp)
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    color = RunoutColors.TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                when {
                    notWorking -> Text(
                        text = PlanBreakdownWording.NOT_WORKING,
                        style = MaterialTheme.typography.labelMedium,
                        color = RunoutColors.WarningAmber,
                    )
                    levelStep == null -> Text(
                        text = PlanGlanceWording.WORKING_IT_OUT,
                        style = MaterialTheme.typography.labelMedium,
                        color = RunoutColors.TextSecondary,
                    )
                    else -> FiguresLine(levelStep.makeProbability, levelStep.positionChance)
                }
                if (youStep != null && levelStep != null && !notWorking) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        SeriesSwatch(dashed = true, width = 12.dp, height = 2.dp)
                        Text(
                            text = if (state.simple) {
                                PlanBreakdownWording.youSimpleLine(levelStep, youStep, settled)
                            } else {
                                PlanBreakdownWording.youProLine(youStep, settled)
                            },
                            style = MaterialTheme.typography.labelMedium,
                            color = RunoutColors.TextPrimary,
                        )
                    }
                }
            }
            RowChevron(up = isOpen)
        }
        if (isOpen) {
            ExpandedRow(state, step, levelStep, youStep, notWorking, onTable)
        }
    }
}

@Composable
private fun FiguresLine(make: Double, position: Double?) {
    Text(
        text = buildAnnotatedString {
            withStyle(SpanStyle(color = shotDifficultyColor(PlanGlanceWording.tier(make)), fontWeight = FontWeight.SemiBold)) {
                append(PlanBreakdownWording.makeText(make))
            }
            withStyle(SpanStyle(color = RunoutColors.TextSecondary)) { append(" · ") }
            if (position == null) {
                withStyle(SpanStyle(color = RunoutColors.PrimaryCyan, fontWeight = FontWeight.SemiBold)) {
                    append(PlanGlanceWording.LAST_BALL)
                }
            } else {
                withStyle(SpanStyle(color = shotDifficultyColor(PlanGlanceWording.tier(position)), fontWeight = FontWeight.SemiBold)) {
                    append(PlanBreakdownWording.positionText(position))
                }
            }
        },
        style = MaterialTheme.typography.labelMedium,
    )
}

@Composable
private fun ExpandedRow(
    state: PlanBreakdownState,
    step: PlannedShotStep,
    levelStep: SeriesStep?,
    youStep: SeriesStep?,
    notWorking: Boolean,
    onTable: Boolean,
) {
    val ctx = PlanBreakdownWording.Context(
        units = LocalUnitSystem.current,
        simple = state.simple,
        tableLengthMeters = state.plan.focusLayout.table.lengthMeters,
        levelProfile = state.levelProfile,
        youProfile = state.youProfile,
        levelStep = levelStep,
        youStep = youStep,
        nextStepMake = state.figures.steps
            .firstOrNull { it.stepNumber == step.stepNumber + 1 }
            ?.takeIf { it.targetBall.number == step.nextBallNumber }
            ?.let { next -> state.figures.level?.forStep(next.stepNumber)?.makeProbability ?: next.uncertainty.makeProbability },
    )
    Column(
        modifier = Modifier.fillMaxWidth().padding(start = RunoutSpacing.Margin, end = RunoutSpacing.Margin, bottom = RunoutSpacing.Card),
        verticalArrangement = Arrangement.spacedBy(RunoutSpacing.Element),
    ) {
        if (notWorking) {
            val wording = notPlayableAsSetWording(RollingRunoutPlanner.advanceRefusalReason(state.plan))
            Text(
                text = wording.title,
                style = MaterialTheme.typography.titleSmall,
                color = RunoutColors.WarningAmber,
            )
            Text(text = wording.body, style = MaterialTheme.typography.bodySmall, color = RunoutColors.TextSecondary)
            // A shot that does not work as set is the one to move away from.
            if (onTable) OtherShots(state)
            return@Column
        }
        Text(text = "Shot", style = MaterialTheme.typography.titleSmall, color = RunoutColors.TextPrimary)
        PlanBreakdownWording.shotLines(step, ctx).forEach { LineRow(it) }
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
        Text(text = "Position", style = MaterialTheme.typography.titleSmall, color = RunoutColors.TextPrimary)
        if (step.positionChance == null) {
            Text(
                text = PlanBreakdownWording.LAST_BALL_POSITION,
                style = MaterialTheme.typography.bodySmall,
                color = RunoutColors.TextPrimary,
            )
        } else {
            PlanBreakdownWording.positionLines(step, ctx).forEach { LineRow(it) }
        }
        // Later shots depend on the one on the table, so only its row offers another choice.
        if (onTable) OtherShots(state)
    }
}

/** The most shots the *Other shots* block lists. */
private const val OTHER_SHOTS_MAX_ROWS: Int = ChoiceDemand.ALL_ROWS

/**
 * *Other shots*: the makable legal shots into any pocket, sorted by the planner's score, with the planner's own choice marked
 * and the shot on the table selected. Choosing one plays it instead of the shot on the table (the breakdown stays open).
 * The planner works the figures out while the block is showing.
 */
@Composable
private fun OtherShots(state: PlanBreakdownState) {
    val ui = state.shotChoice ?: return
    val latestUi by rememberUpdatedState(ui)
    DisposableEffect(Unit) {
        latestUi.onOtherShotsShown(true)
        onDispose { latestUi.onOtherShotsShown(false) }
    }
    val shots = ui.choices.rows(ChoiceDemand.All, OTHER_SHOTS_MAX_ROWS)
    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
    Text(text = ShotChoiceWording.OTHER_SHOTS, style = MaterialTheme.typography.titleSmall, color = RunoutColors.TextPrimary)
    if (shots.rows.isEmpty() && !shots.workingOut) {
        Text(
            text = ShotChoiceWording.NO_OTHER_SHOTS,
            style = MaterialTheme.typography.bodySmall,
            color = RunoutColors.TextSecondary,
        )
    }
    for (shot in shots.rows) {
        key(shot.key) {
            ShotChoiceRow(
                choice = shot,
                selected = shot.isOnTable,
                showPocket = true,
                pro = !state.simple,
                ballSet = state.ballSet,
                tag = otherShotRowTag(shot.ballId, shot.pocketId.name),
                onClick = { ui.onChoose(shot) },
                horizontalPadding = 0.dp,
            )
        }
    }
    if (shots.workingOut) {
        Text(
            text = PlanGlanceWording.WORKING_IT_OUT,
            style = MaterialTheme.typography.bodySmall,
            color = RunoutColors.TextSecondary,
        )
    }
}

/** A name and its value, read together; the value is end-aligned and wraps. */
@Composable
private fun LineRow(line: BreakdownLine) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .semantics(mergeDescendants = true) { contentDescription = "${line.name}: ${line.value}" },
        horizontalArrangement = Arrangement.spacedBy(RunoutSpacing.Element),
    ) {
        Text(text = line.name, style = MaterialTheme.typography.bodySmall, color = RunoutColors.TextSecondary)
        Text(
            text = line.value,
            modifier = Modifier.weight(1f),
            style = MaterialTheme.typography.bodySmall,
            color = RunoutColors.TextPrimary,
            textAlign = TextAlign.End,
        )
    }
}

/** A 24 dp chevron, down when the row is collapsed and up when it is open; decorative. */
@Composable
private fun RowChevron(up: Boolean) {
    Canvas(modifier = Modifier.size(24.dp).clearAndSetSemantics { }) {
        val w = size.width
        val h = size.height
        val stroke = w * 0.095f
        val tip = if (up) h * 0.38f else h * 0.62f
        val ends = if (up) h * 0.62f else h * 0.38f
        drawLine(RunoutColors.TextSecondary, Offset(w * 0.30f, ends), Offset(w * 0.50f, tip), strokeWidth = stroke, cap = StrokeCap.Round)
        drawLine(RunoutColors.TextSecondary, Offset(w * 0.50f, tip), Offset(w * 0.70f, ends), strokeWidth = stroke, cap = StrokeCap.Round)
    }
}
