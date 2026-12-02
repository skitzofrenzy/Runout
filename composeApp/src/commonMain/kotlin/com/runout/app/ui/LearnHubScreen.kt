package com.runout.app.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.runout.app.storage.LocalRunoutStorage
import com.runout.app.storage.currentEpochMillis
import com.runout.app.storage.localIsoDate
import com.runout.app.tools.EightBallWalkthrough
import com.runout.app.tools.InteractiveTutorial
import com.runout.app.tools.PracticeDrillSpec
import com.runout.app.tools.PracticeLogEntry
import com.runout.app.tools.TutorialsAndDrillsCatalog
import com.runout.engine.model.BallSetProfile
import com.runout.engine.model.GameRulesState
import com.runout.engine.model.TableLayout
import kotlin.math.round
import kotlinx.coroutines.launch

enum class LearnSubTab(val label: String) {
    WALKTHROUGHS("Walkthroughs"),
    TUTORIALS("Tutorials"),
    DRILLS("Drills"),
}

/**
 * Clean structured learning hub organizing 8-Ball walkthroughs, 2D/3D interactive tutorials,
 * and scored practice drills without crowding a single endless scroll view.
 */
@Composable
fun LearnHubScreen(
    ballSet: BallSetProfile,
    selectedSubTab: LearnSubTab,
    onSelectSubTab: (LearnSubTab) -> Unit,
    onOpenWalkthrough: (EightBallWalkthrough) -> Unit,
    onOpenTutorial: (InteractiveTutorial) -> Unit,
    onLoadDrillIntoPlanner: (TableLayout, GameRulesState) -> Unit,
    modifier: Modifier = Modifier,
    onSetUpWithCamera: (PracticeDrillSpec) -> Unit = {},
    focusedDrillId: String? = null,
    onFocusedDrillShown: () -> Unit = {},
) {
    // A drill the training plan sent the player to: it is marked and brought into view, and stays marked while this tab is open.
    var highlightedDrillId by remember { mutableStateOf(focusedDrillId) }
    LaunchedEffect(focusedDrillId) {
        if (focusedDrillId != null) {
            highlightedDrillId = focusedDrillId
            onFocusedDrillShown()
        }
    }
    val walkthroughs = remember { TutorialsAndDrillsCatalog.eightBallWalkthroughs() }
    val tutorials = remember { TutorialsAndDrillsCatalog.allTutorials() }
    val drills = remember { TutorialsAndDrillsCatalog.allDrills() }
    val storage = LocalRunoutStorage.current
    val scope = rememberCoroutineScope()
    val samplePracticeLogs = remember { TutorialsAndDrillsCatalog.defaultPracticeLogs() }
    val sampleLogIds = remember(samplePracticeLogs) { samplePracticeLogs.map { it.id }.toSet() }
    val persistedLogs by storage.practiceLog.observeAll().collectAsState(initial = emptyList())
    val practiceLogs = remember(persistedLogs, samplePracticeLogs) {
        persistedLogs + samplePracticeLogs
    }

    Column(modifier = modifier.fillMaxSize()) {
        TabRow(
            selectedTabIndex = selectedSubTab.ordinal,
            containerColor = MaterialTheme.colorScheme.surface,
            contentColor = MaterialTheme.colorScheme.primary,
        ) {
            LearnSubTab.entries.forEach { tab ->
                val selected = selectedSubTab == tab
                Tab(
                    selected = selected,
                    onClick = { onSelectSubTab(tab) },
                    text = {
                        Text(
                            text = tab.label,
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    },
                )
            }
        }

        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = RunoutSpacing.Margin, vertical = RunoutSpacing.Card),
            verticalArrangement = Arrangement.spacedBy(RunoutSpacing.Section),
        ) {
            when (selectedSubTab) {
                LearnSubTab.WALKTHROUGHS -> {
                    Column(verticalArrangement = Arrangement.spacedBy(RunoutSpacing.Element)) {
                        RunoutSectionHeader(
                            title = "8-Ball Walkthroughs (${walkthroughs.size})",
                            subtitle = "Tap any scenario for step-by-step text diagrams and a 3D table slider.",
                        )
                        Column(verticalArrangement = Arrangement.spacedBy(RunoutSpacing.Card)) {
                            walkthroughs.forEach { wt ->
                                Card(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(14.dp))
                                        .clickable(role = Role.Button) { onOpenWalkthrough(wt) },
                                    shape = RoundedCornerShape(14.dp),
                                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.surfaceVariant),
                                ) {
                                    Column(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(RunoutSpacing.Margin),
                                        verticalArrangement = Arrangement.spacedBy(RunoutSpacing.Element),
                                    ) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically,
                                        ) {
                                            Surface(
                                                shape = RoundedCornerShape(6.dp),
                                                color = MaterialTheme.colorScheme.primary.copy(alpha = 0.16f),
                                            ) {
                                                Text(
                                                    text = wt.rulesState.eightBallGroup.displayNameFor(ballSet),
                                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                                                    style = MaterialTheme.typography.labelSmall,
                                                    fontWeight = FontWeight.SemiBold,
                                                    color = MaterialTheme.colorScheme.primary,
                                                )
                                            }
                                            Text(
                                                text = "2D & 3D Interactive",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.secondary,
                                            )
                                        }
                                        Text(
                                            text = wt.title,
                                            style = MaterialTheme.typography.titleSmall,
                                            fontWeight = FontWeight.SemiBold,
                                            color = MaterialTheme.colorScheme.onSurface,
                                        )
                                        Text(
                                            text = wt.situationSummary,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                        OutlinedButton(
                                            onClick = { onOpenWalkthrough(wt) },
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .height(48.dp),
                                        ) {
                                            Text("Open Guide", fontWeight = FontWeight.SemiBold)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                LearnSubTab.TUTORIALS -> {
                    Column(verticalArrangement = Arrangement.spacedBy(RunoutSpacing.Element)) {
                        RunoutSectionHeader(
                            title = "Interactive Tutorials (${tutorials.size})",
                            subtitle = "Core pool skills paired with 2D stage diagrams and a 3D frame scrubber.",
                        )
                        Column(verticalArrangement = Arrangement.spacedBy(RunoutSpacing.Card)) {
                            tutorials.forEach { tutorial ->
                                Card(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(14.dp))
                                        .clickable(role = Role.Button) { onOpenTutorial(tutorial) },
                                    shape = RoundedCornerShape(14.dp),
                                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.surfaceVariant),
                                ) {
                                    Column(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(RunoutSpacing.Margin),
                                        verticalArrangement = Arrangement.spacedBy(RunoutSpacing.Element),
                                    ) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically,
                                        ) {
                                            Surface(
                                                shape = RoundedCornerShape(6.dp),
                                                color = MaterialTheme.colorScheme.primary.copy(alpha = 0.16f),
                                            ) {
                                                Text(
                                                    text = tutorial.category,
                                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                                                    style = MaterialTheme.typography.labelSmall,
                                                    fontWeight = FontWeight.SemiBold,
                                                    color = MaterialTheme.colorScheme.primary,
                                                )
                                            }
                                            Text(
                                                text = tutorial.practiceRulesState.gameType.displayName,
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            )
                                        }
                                        Text(
                                            text = tutorial.title,
                                            style = MaterialTheme.typography.titleSmall,
                                            fontWeight = FontWeight.SemiBold,
                                            color = MaterialTheme.colorScheme.onSurface,
                                        )
                                        Text(
                                            text = tutorial.summary,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                        OutlinedButton(
                                            onClick = { onOpenTutorial(tutorial) },
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .height(48.dp),
                                        ) {
                                            Text("Open 2D / 3D Lesson", fontWeight = FontWeight.SemiBold)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                LearnSubTab.DRILLS -> {
                    LearnDrillsSection(
                        drills = drills,
                        practiceLogs = practiceLogs,
                        sampleLogIds = sampleLogIds,
                        onAddLog = { entry ->
                            scope.launch {
                                storage.practiceLog.add(entry)
                            }
                        },
                        onLoadDrillIntoPlanner = onLoadDrillIntoPlanner,
                        onSetUpWithCamera = onSetUpWithCamera,
                        highlightedDrillId = highlightedDrillId,
                    )
                }
            }
        }
    }
}

/**
 * Full-screen dedicated player (Bottom Nav hidden) for a single [EightBallWalkthrough].
 */
@Composable
fun WalkthroughDetailPlayerScreen(
    walkthrough: EightBallWalkthrough,
    ballSet: BallSetProfile,
    onTryOnTablePlanner: (TableLayout, GameRulesState) -> Unit,
    modifier: Modifier = Modifier,
    onFinished: (lessonId: String) -> Unit = {},
) {
    // Reaching the last stage is reported once for each time the screen is opened.
    var finishedReported by remember(walkthrough.id) { mutableStateOf(false) }
    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = RunoutSpacing.Margin, vertical = RunoutSpacing.Card),
        verticalArrangement = Arrangement.spacedBy(RunoutSpacing.Section),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(RunoutSpacing.Element)) {
            Text(
                text = walkthrough.title,
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onBackground,
            )
            Text(
                text = walkthrough.situationSummary,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        PhasedInteractiveTutorialViewer(
            layout = walkthrough.layout,
            stages = walkthrough.visualStages,
            targetBallNumber = walkthrough.primaryTargetBallNumber,
            pocketId = walkthrough.primaryPocketId,
            recommendedTipOffset = walkthrough.recommendedTipOffset,
            recommendedSpeedScale = walkthrough.recommendedSpeedScale,
            ballSet = ballSet,
            onLastStageReached = {
                if (!finishedReported) {
                    finishedReported = true
                    onFinished(walkthrough.id)
                }
            },
        )

        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(14.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.surfaceVariant),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(RunoutSpacing.Margin),
                verticalArrangement = Arrangement.spacedBy(RunoutSpacing.Card),
            ) {
                Text(
                    text = "Rule Applied",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.primary,
                )
                Text(
                    text = walkthrough.ruleApplied,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                Text(
                    text = "Step-by-Step Guide",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.secondary,
                )
                walkthrough.stepByStepGuide.forEachIndexed { idx, step ->
                    Text(
                        text = "${idx + 1}. $step",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                Text(
                    text = "Common Mistake to Avoid",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.tertiary,
                )
                Text(
                    text = walkthrough.commonMistakeToAvoid,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurface,
                )
            }
        }

        Button(
            onClick = { onTryOnTablePlanner(walkthrough.layout, walkthrough.rulesState) },
            modifier = Modifier
                .fillMaxWidth()
                .height(52.dp),
        ) {
            Text("Try on Table Planner", fontWeight = FontWeight.Bold)
        }
    }
}

/**
 * Full-screen dedicated player (Bottom Nav hidden) for a single [InteractiveTutorial].
 */
@Composable
fun TutorialDetailPlayerScreen(
    tutorial: InteractiveTutorial,
    ballSet: BallSetProfile,
    onTryOnTablePlanner: (TableLayout, GameRulesState) -> Unit,
    modifier: Modifier = Modifier,
    onFinished: (lessonId: String) -> Unit = {},
) {
    // Reaching the last stage is reported once for each time the screen is opened.
    var finishedReported by remember(tutorial.id) { mutableStateOf(false) }
    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = RunoutSpacing.Margin, vertical = RunoutSpacing.Card),
        verticalArrangement = Arrangement.spacedBy(RunoutSpacing.Section),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(RunoutSpacing.Element)) {
            Text(
                text = tutorial.title,
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onBackground,
            )
            Text(
                text = tutorial.summary,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        PhasedInteractiveTutorialViewer(
            layout = tutorial.practiceLayout,
            stages = tutorial.visualStages,
            targetBallNumber = tutorial.primaryTargetBallNumber,
            pocketId = tutorial.primaryPocketId,
            recommendedTipOffset = tutorial.recommendedTipOffset,
            recommendedSpeedScale = tutorial.recommendedSpeedScale,
            ballSet = ballSet,
            onLastStageReached = {
                if (!finishedReported) {
                    finishedReported = true
                    onFinished(tutorial.id)
                }
            },
        )

        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(14.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.surfaceVariant),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(RunoutSpacing.Margin),
                verticalArrangement = Arrangement.spacedBy(RunoutSpacing.Element),
            ) {
                Text(
                    text = "Key Takeaways",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.primary,
                )
                tutorial.keyTakeaways.forEach { takeaway ->
                    Text(
                        text = "• $takeaway",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                }
            }
        }

        Button(
            onClick = { onTryOnTablePlanner(tutorial.practiceLayout, tutorial.practiceRulesState) },
            modifier = Modifier
                .fillMaxWidth()
                .height(52.dp),
        ) {
            Text("Try on Table Planner", fontWeight = FontWeight.Bold)
        }
    }
}

/**
 * The practice log entry for a set of [drill] saved at [nowEpochMs]: dated with the player's own calendar day
 * (`yyyy-mm-dd`), not a word such as "Today" that means nothing the next day. [successes] is held to `0..attempts` and
 * [notes] is trimmed.
 */
internal fun practiceLogEntryOf(
    nowEpochMs: Long,
    sequence: Int,
    drill: PracticeDrillSpec,
    successes: Int,
    attempts: Int,
    notes: String,
): PracticeLogEntry = PracticeLogEntry(
    id = "log-$nowEpochMs-$sequence",
    drillId = drill.id,
    drillTitle = drill.title,
    dateIso = localIsoDate(nowEpochMs),
    successes = successes.coerceIn(0, attempts.coerceAtLeast(0)),
    attempts = attempts,
    notes = notes.trim(),
)

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun LearnDrillsSection(
    drills: List<PracticeDrillSpec>,
    practiceLogs: List<PracticeLogEntry>,
    sampleLogIds: Set<String>,
    onAddLog: (PracticeLogEntry) -> Unit,
    onLoadDrillIntoPlanner: (TableLayout, GameRulesState) -> Unit,
    onSetUpWithCamera: (PracticeDrillSpec) -> Unit,
    highlightedDrillId: String? = null,
) {
    var selectedDrillIndex by remember(highlightedDrillId) {
        mutableIntStateOf(drills.indexOfFirst { it.id == highlightedDrillId }.coerceAtLeast(0))
    }
    val safeIndex = selectedDrillIndex.coerceIn(0, (drills.size - 1).coerceAtLeast(0))
    val activeDrill = drills.getOrNull(safeIndex)
    var logAttempts by remember(activeDrill?.id) {
        mutableIntStateOf(activeDrill?.attemptsPerSet ?: 10)
    }
    // The count starts at 0, so saving without touching it records no makes rather than the drill's pass mark.
    var logSuccesses by remember(activeDrill?.id) { mutableIntStateOf(0) }
    var logNotes by remember { mutableStateOf("") }

    val totalSuccesses = practiceLogs.sumOf { it.successes }
    val totalAttempts = practiceLogs.sumOf { it.attempts }
    val completionPct = if (totalAttempts > 0) {
        (totalSuccesses.toDouble() / totalAttempts.toDouble()) * 100.0
    } else {
        0.0
    }

    Column(verticalArrangement = Arrangement.spacedBy(RunoutSpacing.Section)) {
        Column(verticalArrangement = Arrangement.spacedBy(RunoutSpacing.Element)) {
            RunoutSectionHeader(
                title = "Scored Drills (${drills.size})",
                subtitle = "Load any setup onto the table planner and track your score.",
            )
            Column(verticalArrangement = Arrangement.spacedBy(RunoutSpacing.Card)) {
                drills.forEach { drill ->
                    val isHighlighted = drill.id == highlightedDrillId
                    val bringIntoView = remember { BringIntoViewRequester() }
                    LaunchedEffect(isHighlighted) {
                        if (isHighlighted) bringIntoView.bringIntoView()
                    }
                    Card(
                        modifier = Modifier.fillMaxWidth().bringIntoViewRequester(bringIntoView),
                        shape = RoundedCornerShape(14.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        border = if (isHighlighted) {
                            BorderStroke(2.dp, MaterialTheme.colorScheme.primary)
                        } else {
                            BorderStroke(1.dp, MaterialTheme.colorScheme.surfaceVariant)
                        },
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(RunoutSpacing.Margin),
                            verticalArrangement = Arrangement.spacedBy(RunoutSpacing.Element),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Surface(
                                    shape = RoundedCornerShape(6.dp),
                                    color = RunoutColors.SuccessGreen.copy(alpha = 0.16f),
                                ) {
                                    Text(
                                        text = drill.targetSkill,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.SemiBold,
                                        color = RunoutColors.SuccessGreen,
                                    )
                                }
                                Text(
                                    text = "Target: ${drill.targetSuccessCount}/${drill.attemptsPerSet}",
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.tertiary,
                                )
                            }
                            if (isHighlighted) {
                                Text(
                                    text = "Suggested for you",
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.primary,
                                )
                            }
                            Text(
                                text = drill.title,
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            Text(
                                text = drill.instructions,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            OutlinedButton(
                                onClick = {
                                    onLoadDrillIntoPlanner(drill.drillLayout, drill.drillRulesState)
                                },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(48.dp),
                            ) {
                                Text("Load Drill on Table", fontWeight = FontWeight.SemiBold)
                            }
                            OutlinedButton(
                                onClick = { onSetUpWithCamera(drill) },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(48.dp),
                            ) {
                                Text("Set up with camera", fontWeight = FontWeight.SemiBold)
                            }
                        }
                    }
                }
            }
        }

        CollapsibleSectionCard(
            title = "Practice Log (${practiceLogs.size} sessions)",
            summary = "Overall: ${round(completionPct).toInt()}% ($totalSuccesses/$totalAttempts)",
            initiallyExpanded = false,
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(8.dp)
                    .clip(RoundedCornerShape(4.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant),
            ) {
                val fraction = (completionPct / 100.0).toFloat().coerceIn(0f, 1f)
                Box(
                    modifier = Modifier
                        .fillMaxHeight()
                        .fillMaxWidth(fraction)
                        .background(RunoutColors.SuccessGreen),
                )
            }

            if (activeDrill != null) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(RunoutSpacing.Element),
                ) {
                    drills.forEachIndexed { idx, drill ->
                        FilterChip(
                            selected = idx == safeIndex,
                            onClick = { selectedDrillIndex = idx },
                            modifier = Modifier.defaultMinSize(minHeight = RunoutSpacing.MinTouchTarget),
                            label = { Text(drill.title, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                        )
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(RunoutSpacing.Card),
                ) {
                    OutlinedButton(
                        onClick = { logSuccesses = (logSuccesses - 1).coerceAtLeast(0) },
                        modifier = Modifier.weight(1f).height(48.dp),
                    ) { Text("- Made ($logSuccesses)") }
                    OutlinedButton(
                        onClick = { logSuccesses = (logSuccesses + 1).coerceAtMost(logAttempts) },
                        modifier = Modifier.weight(1f).height(48.dp),
                    ) { Text("+ Made") }
                }
                OutlinedTextField(
                    value = logNotes,
                    onValueChange = { logNotes = it },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    label = { Text("Notes (optional)") },
                )
                Button(
                    onClick = {
                        val savedAt = currentEpochMillis()
                        onAddLog(
                            practiceLogEntryOf(
                                nowEpochMs = savedAt,
                                sequence = practiceLogs.size + 1,
                                drill = activeDrill,
                                successes = logSuccesses,
                                attempts = logAttempts,
                                notes = logNotes,
                            ),
                        )
                        logNotes = ""
                        logSuccesses = 0
                    },
                    modifier = Modifier.fillMaxWidth().height(48.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = RunoutColors.SuccessGreen,
                        contentColor = RunoutColors.OnSuccess,
                    ),
                ) {
                    Text("Save Drill Result", fontWeight = FontWeight.SemiBold)
                }
            }

            practiceLogs.forEach { entry ->
                val isSample = entry.id in sampleLogIds
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Row(
                        modifier = Modifier.weight(1f),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = entry.drillTitle,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false),
                        )
                        if (isSample) {
                            Surface(
                                shape = RoundedCornerShape(4.dp),
                                color = MaterialTheme.colorScheme.surfaceVariant,
                            ) {
                                Text(
                                    text = "Sample",
                                    modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                    Text(
                        text = "${entry.successes}/${entry.attempts}",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = RunoutColors.SuccessGreen,
                    )
                }
            }
        }
    }
}
