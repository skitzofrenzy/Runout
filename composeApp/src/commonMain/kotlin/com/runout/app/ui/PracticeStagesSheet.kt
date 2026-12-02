package com.runout.app.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.runout.app.profile.PracticeProgressUi
import com.runout.engine.profile.PracticeStages
import com.runout.engine.profile.Stage

/** Test tags of the Practice stages sheet. */
internal const val PRACTICE_STAGES_SHEET_TAG: String = "practice-stages-sheet"
internal const val PRACTICE_STAGES_DONE_TAG: String = "practice-stages-done"
internal const val PRACTICE_STAGES_LIST_TAG: String = "practice-stages-list"
internal const val PRACTICE_CALENDAR_TAG: String = "practice-calendar"
internal const val PRACTICE_YEAR_TAG: String = "practice-year"
internal const val PRACTICE_RECAP_TAG: String = "practice-recap"
internal const val PRACTICE_MONTH_TAG: String = "practice-month"

/** Where the Practice stages sheet opens: at the stage list (a tap on the card) or at how XP is earned. */
internal enum class StagesSheetTarget { STAGES, HOW_TO_EARN }

private const val CALENDAR_DAYS: Int = 84
private const val YEAR_DAYS: Int = 364
private val CalendarCell = 12.dp
private val CalendarGap = 2.dp

/**
 * The Practice stages sheet: how XP is earned (with today's count against each limit), the one-time rewards, what each
 * stage brings and the player's own calendar, recap and month. It opens partly expanded and can be dragged to full height.
 * A wide screen keeps it at most 640 dp wide and centred (the sheet's own maximum width).
 *
 * @param ui What the stage card shows, plus the sources and calendar.
 * @param pro Pro adds the all-time line of each source.
 * @param target Where it opens.
 * @param onDismiss Called by Done, a tap outside, a drag down and Back.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun PracticeStagesSheet(
    ui: PracticeProgressUi,
    pro: Boolean,
    target: StagesSheetTarget,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = false)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface,
        modifier = modifier.testTag(PRACTICE_STAGES_SHEET_TAG),
    ) {
        PracticeStagesContent(ui = ui, pro = pro, target = target, onDone = onDismiss)
    }
}

/** The body of [PracticeStagesSheet], apart from the sheet. */
@Composable
internal fun PracticeStagesContent(
    ui: PracticeProgressUi,
    pro: Boolean,
    target: StagesSheetTarget,
    onDone: () -> Unit,
) {
    val current = ui.progress.stage
    val openStages = PracticeStages.STAGES.filter { it.open }
    val showCalendar = current.number >= 2
    val showYear = current.number >= 11
    val showRecap = current.number >= 4 && ui.lastSession != null
    val showMonth = current.number >= 8 && ui.thisMonth != null
    // Item positions in the list, so the sheet can open at the part the player asked for.
    val sourcesAt = 1
    val stagesAt = sourcesAt + 1 + ui.sources.size + 1 + 1 + ui.milestones.size + (if (pro && ui.sources.isNotEmpty()) 1 else 0) +
        (if (showCalendar) 1 else 0) + (if (showRecap) 1 else 0) + (if (showMonth) 1 else 0)
    val listState = rememberLazyListState()
    LaunchedEffect(target) {
        val index = when (target) {
            StagesSheetTarget.HOW_TO_EARN -> sourcesAt
            StagesSheetTarget.STAGES -> stagesAt + 1 + (current.number - 1)
        }
        listState.scrollToItem(index)
    }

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
                    text = PracticeStagesWording.SHEET_TITLE,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.weight(1f),
                )
                TextButton(
                    onClick = onDone,
                    modifier = Modifier.defaultMinSize(minHeight = RunoutSpacing.MinTouchTarget).testTag(PRACTICE_STAGES_DONE_TAG),
                ) {
                    Text("Done", fontWeight = FontWeight.SemiBold)
                }
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
        }
        LazyColumn(
            state = listState,
            modifier = Modifier.weight(1f).fillMaxWidth().testTag(PRACTICE_STAGES_LIST_TAG),
        ) {
            item(key = "intro") {
                Text(
                    text = PracticeStagesWording.SHEET_INTRO,
                    modifier = Modifier.padding(horizontal = RunoutSpacing.Margin, vertical = RunoutSpacing.Element),
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
            item(key = "how-title") {
                SectionTitle(PracticeStagesWording.HOW_YOU_EARN)
            }
            items(ui.sources.size, key = { "source-${ui.sources[it].source.name}" }) { index ->
                SourceRowView(ui.sources[index], pro)
            }
            item(key = "limits") {
                Text(
                    text = PracticeStagesWording.LIMITS_NOTE,
                    modifier = Modifier.padding(horizontal = RunoutSpacing.Margin, vertical = RunoutSpacing.Element),
                    style = MaterialTheme.typography.bodySmall,
                    color = RunoutColors.TextSecondary,
                )
            }
            item(key = "milestones-title") {
                Text(
                    text = PracticeStagesWording.MILESTONES_TITLE,
                    modifier = Modifier.padding(horizontal = RunoutSpacing.Margin, vertical = RunoutSpacing.Micro),
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = RunoutColors.TextPrimary,
                )
            }
            items(ui.milestones.size, key = { "milestone-${ui.milestones[it].milestone.name}" }) { index ->
                val row = ui.milestones[index]
                val title = PracticeStagesWording.milestoneTitle(row.milestone)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = RunoutSpacing.MinTouchTarget)
                        .padding(horizontal = RunoutSpacing.Margin)
                        .semantics(mergeDescendants = true) {
                            contentDescription = "$title, ${row.milestone.xp} XP, " + if (row.reached) "reached" else "not reached"
                        },
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(RunoutSpacing.Card),
                ) {
                    Text(
                        text = title,
                        modifier = Modifier.weight(1f),
                        style = MaterialTheme.typography.bodyMedium,
                        color = if (row.reached) RunoutColors.TextPrimary else RunoutColors.TextSecondary,
                    )
                    Text(
                        text = PracticeStagesWording.milestoneXp(row.milestone),
                        style = MaterialTheme.typography.bodySmall,
                        color = RunoutColors.TextSecondary,
                    )
                    Box(modifier = Modifier.size(24.dp)) {
                        if (row.reached) RunoutVectorIcon(RunoutIcon.CHECK, RunoutColors.PrimaryCyan, Modifier.size(24.dp))
                    }
                }
            }
            if (pro && ui.sources.isNotEmpty()) {
                item(key = "all-time") {
                    Column(
                        modifier = Modifier.padding(horizontal = RunoutSpacing.Margin, vertical = RunoutSpacing.Element),
                        verticalArrangement = Arrangement.spacedBy(RunoutSpacing.Micro),
                    ) {
                        ui.sources.forEach { row ->
                            Text(
                                text = "${PracticeStagesWording.sourceTitle(row.source)} · ${PracticeStagesWording.allTime(row)}",
                                style = MaterialTheme.typography.bodySmall,
                                color = RunoutColors.TextSecondary,
                            )
                        }
                    }
                }
            }
            if (showCalendar) {
                item(key = "calendar") {
                    CalendarBlock(
                        title = if (showYear) PracticeStagesWording.YEAR_TITLE else PracticeStagesWording.CALENDAR_TITLE,
                        days = if (showYear) YEAR_DAYS else CALENDAR_DAYS,
                        ui = ui,
                        tag = if (showYear) PRACTICE_YEAR_TAG else PRACTICE_CALENDAR_TAG,
                    )
                }
            }
            if (showRecap) {
                item(key = "recap") {
                    val recap = checkNotNull(ui.lastSession)
                    Text(
                        text = PracticeStagesWording.recapLine(
                            recap.shots, recap.racks, recap.drillSets, PracticeStagesWording.shortDate(recap.dayNumber),
                        ),
                        modifier = Modifier
                            .padding(horizontal = RunoutSpacing.Margin, vertical = RunoutSpacing.Element)
                            .testTag(PRACTICE_RECAP_TAG),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
            }
            if (showMonth) {
                item(key = "month") {
                    val month = checkNotNull(ui.thisMonth)
                    Column(
                        modifier = Modifier
                            .padding(horizontal = RunoutSpacing.Margin, vertical = RunoutSpacing.Element)
                            .testTag(PRACTICE_MONTH_TAG),
                        verticalArrangement = Arrangement.spacedBy(RunoutSpacing.Micro),
                    ) {
                        Text(
                            text = PracticeStagesWording.monthLine("This month", month.activeDays, month.shots, month.racks, month.drillSets),
                            style = MaterialTheme.typography.bodyMedium,
                        )
                        ui.lastMonth?.takeIf { !it.isEmpty }?.let { last ->
                            Text(
                                text = PracticeStagesWording.monthLine(
                                    "Last month", last.activeDays, last.shots, last.racks, last.drillSets, short = true,
                                ),
                                style = MaterialTheme.typography.bodySmall,
                                color = RunoutColors.TextSecondary,
                            )
                        }
                    }
                }
            }
            item(key = "stages-title") {
                SectionTitle(PracticeStagesWording.STAGES_TITLE)
            }
            items(openStages.size, key = { "stage-${openStages[it].number}" }) { index ->
                val stage = openStages[index]
                if (index > 0) {
                    HorizontalDivider(
                        modifier = Modifier.padding(horizontal = RunoutSpacing.Margin),
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f),
                    )
                }
                StageRowView(stage = stage, current = stage.number == current.number, reachedDay = ui.stageReachedDay[stage.number], reached = stage.number <= current.number)
            }
            item(key = "more") {
                Text(
                    text = PracticeStagesWording.MORE_STAGES,
                    modifier = Modifier.padding(RunoutSpacing.Margin),
                    style = MaterialTheme.typography.bodySmall,
                    color = RunoutColors.TextSecondary,
                )
            }
        }
    }
}

@Composable
private fun SectionTitle(text: String) {
    Text(
        text = text,
        modifier = Modifier.padding(horizontal = RunoutSpacing.Margin, vertical = RunoutSpacing.Element),
        style = MaterialTheme.typography.titleSmall,
        fontWeight = FontWeight.SemiBold,
        color = RunoutColors.TextPrimary,
    )
}

@Composable
private fun SourceRowView(row: com.runout.app.profile.SourceRow, pro: Boolean) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 56.dp)
            .padding(horizontal = RunoutSpacing.Margin, vertical = RunoutSpacing.Micro)
            .semantics(mergeDescendants = true) { contentDescription = PracticeStagesWording.sourceDescription(row, pro) },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(RunoutSpacing.Card),
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = PracticeStagesWording.sourceHeadline(row.source),
                style = MaterialTheme.typography.bodyMedium,
                color = RunoutColors.TextPrimary,
            )
            Text(
                text = PracticeStagesWording.sourceSecondLine(row),
                style = MaterialTheme.typography.bodySmall,
                color = RunoutColors.TextSecondary,
            )
        }
        if (row.full) RunoutVectorIcon(RunoutIcon.CHECK, RunoutColors.PrimaryCyan, Modifier.size(24.dp))
    }
}

@Composable
private fun StageRowView(stage: Stage, current: Boolean, reachedDay: Long?, reached: Boolean) {
    val date = reachedDay?.let { PracticeStagesWording.longDate(it) }
    val shortDate = reachedDay?.let { PracticeStagesWording.shortDate(it) }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 56.dp)
            .background(if (current) RunoutColors.SurfaceMid else androidx.compose.ui.graphics.Color.Transparent)
            .padding(horizontal = RunoutSpacing.Margin, vertical = RunoutSpacing.Micro)
            .semantics(mergeDescendants = true) {
                contentDescription = PracticeStagesWording.stageRowDescription(stage, current, reached, date)
            },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(RunoutSpacing.Card),
    ) {
        StageBadge(stage.number, stage.badge, size = 32.dp)
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = PracticeStagesWording.stageRow(stage),
                style = MaterialTheme.typography.bodyMedium,
                color = RunoutColors.TextPrimary,
            )
            Text(
                text = PracticeStagesWording.stageDetail(stage),
                style = MaterialTheme.typography.bodySmall,
                color = RunoutColors.TextSecondary,
            )
        }
        when {
            current -> Text(
                text = PracticeStagesWording.YOU_ARE_HERE,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
                color = RunoutColors.TextPrimary,
            )
            reached -> Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(RunoutSpacing.Micro)) {
                RunoutVectorIcon(RunoutIcon.CHECK, RunoutColors.PrimaryCyan, Modifier.size(24.dp))
                if (shortDate != null) {
                    Text(
                        text = "Reached $shortDate",
                        style = MaterialTheme.typography.labelMedium,
                        color = RunoutColors.TextSecondary,
                    )
                }
            }
        }
    }
}

/** The weekday of [dayNumber], 0 for Monday to 6 for Sunday (1970-01-01 was a Thursday). */
internal fun weekdayOf(dayNumber: Long): Int = ((dayNumber + 3).mod(7L)).toInt()

/** The practice calendar: one square per day over the last [days] days, weeks as columns, Monday at the top. */
@Composable
private fun CalendarBlock(title: String, days: Int, ui: PracticeProgressUi, tag: String) {
    val today = ui.todayDay
    val first = today - (days - 1)
    val firstWeekStart = first - weekdayOf(first)
    val columns = ((today - firstWeekStart) / 7 + 1).toInt()
    val active = ui.activeDays.count { it in first..today }
    val sentence = PracticeStagesWording.calendarSentence(active, days)
    val scroll = rememberScrollState()
    LaunchedEffect(columns) { scroll.scrollTo(scroll.maxValue) }
    Column(
        modifier = Modifier.padding(horizontal = RunoutSpacing.Margin, vertical = RunoutSpacing.Element),
        verticalArrangement = Arrangement.spacedBy(RunoutSpacing.Element),
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.SemiBold,
            color = RunoutColors.TextPrimary,
        )
        Text(text = sentence, style = MaterialTheme.typography.bodySmall, color = RunoutColors.TextPrimary)
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(scroll)
                .semantics { contentDescription = sentence }
                .testTag(tag),
        ) {
            val width = (CalendarCell + CalendarGap) * columns
            val height = (CalendarCell + CalendarGap) * 7
            Canvas(modifier = Modifier.width(width).height(height).clearAndSetSemantics { }) {
                val cell = CalendarCell.toPx()
                val step = (CalendarCell + CalendarGap).toPx()
                for (column in 0 until columns) {
                    for (row in 0 until 7) {
                        val day = firstWeekStart + column * 7L + row
                        if (day < first || day > today) continue
                        drawRoundRect(
                            color = if (day in ui.activeDays) RunoutColors.PrimaryCyan else RunoutColors.SurfaceHigh,
                            topLeft = Offset(column * step, row * step),
                            size = Size(cell, cell),
                            cornerRadius = CornerRadius(2.dp.toPx(), 2.dp.toPx()),
                        )
                    }
                }
            }
        }
    }
}
