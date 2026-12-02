package com.runout.app.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.runout.app.navigation.DrillGuideSource
import com.runout.app.profile.AimFitState
import com.runout.app.profile.PlayerStatsText
import com.runout.app.profile.PlayerStatsUiState
import com.runout.app.profile.PracticeProgressUi
import com.runout.app.profile.practiseSourceFor
import com.runout.app.storage.currentEpochMillis
import com.runout.engine.model.PlayerProfile
import com.runout.engine.profile.AimErrorEstimator
import com.runout.engine.profile.PlayerStatsAggregator
import com.runout.engine.profile.PositionStats
import com.runout.engine.profile.ShotAttemptRecord
import com.runout.engine.profile.ShotGroup
import com.runout.engine.profile.ShotClassifier
import com.runout.engine.profile.SpeedBand
import com.runout.engine.profile.SpeedTendency
import com.runout.engine.profile.StatFlag
import com.runout.engine.profile.StatRow
import com.runout.engine.profile.TrainingAdvisor
import kotlin.math.roundToInt

/** Test tag of each of the three main numbers at the top of the screen. */
internal const val PLAYER_STATS_PRIMARY_NUMBER_TAG = "player-stats-primary-number"

/** Test tag of the fouls line under the numbers. */
internal const val PLAYER_STATS_FOULS_LINE_TAG = "player-stats-fouls-line"

/** What the screen says when no recorded shot has a known outcome. */
internal const val PLAYER_STATS_EMPTY_TEXT = "Record shots with Played on the Plan screen to see your stats."

/** What the screen says when the chosen table has no recorded shot yet but others do. */
internal const val PLAYER_STATS_EMPTY_TABLE_TEXT = "No shots recorded on this table yet."

/** Test tag of the line that says whether plans use the player's own stats. */
internal const val PLANS_STATS_LINE_TAG = "player-stats-plans-line"

private const val STATS_ANNOUNCE_KEY = "stats"
private const val AIM_ANNOUNCE_KEY = "accuracy"

/** The line when plans use the player's own aim. */
internal const val PLANS_USE_STATS_TEXT = "Your plans use your own aim and speed from these shots."

/** The line when plans use the answers given at setup. */
internal const val PLANS_USE_ANSWERS_TEXT =
    "Your plans use your setup answers. Defaults has “Use my stats in plans”."

/**
 * My Stats & Training: the player's practice stage and Runout Rating cards, the numbers made from the shots the player
 * recorded with Played, what the last miss was, and a training plan of drills.
 *
 * Simple shows three numbers (how often shots are made, how often the cue ball stops where planned, and how the player's
 * speed compares with the plan), the last miss and the plan; Pro adds the table of shot types, the speed bands, the
 * personal aim error and the speed on each table.
 *
 * @param state The numbers; see [PlayerStatsUiState].
 * @param displayMode Simple or Pro.
 * @param onSelectTable Called with a saved table's id, or `null` for all tables.
 * @param onPractiseShot Called with the setup of the last missed shot for the drill guide.
 * @param onStartDrill Called with the id of a drill of the training plan.
 * @param plansUseStats Whether plans are made with the player's own aim from these shots; the screen says which.
 * @param progress The practice stage and XP; the stage card shows it.
 * @param onOpenStages Called to open the Practice stages sheet at the stage list or at how XP is earned.
 * @param onOpenRating Called to open the Runout Rating page (from its card, locked or not).
 */
@Composable
internal fun PlayerStatsScreen(
    state: PlayerStatsUiState,
    displayMode: AppDisplayMode,
    onSelectTable: (String?) -> Unit,
    onPractiseShot: (DrillGuideSource.Layout) -> Unit,
    onStartDrill: (String) -> Unit,
    modifier: Modifier = Modifier,
    plansUseStats: Boolean = false,
    progress: PracticeProgressUi = PracticeProgressUi(loaded = true),
    onOpenStages: (StagesSheetTarget) -> Unit = {},
    onOpenRating: () -> Unit = {},
) {
    val isPro = displayMode == AppDisplayMode.PRO
    // The first read: nothing to show until it ends, so the whole route is the loader (the top bar and Back stay).
    val firstLoad = rememberLoaderState(waiting = !state.loaded || !progress.loaded)
    if (!state.loaded || !progress.loaded || firstLoad.shown) {
        ScreenLoader(
            state = firstLoad,
            phrase = LoadingPhrases.WORKING_OUT_NUMBERS,
            modifier = modifier,
            announceKey = STATS_ANNOUNCE_KEY,
        )
        return
    }
    // A table filter was chosen: the numbers on screen stay, dimmed, until the new ones replace them.
    val refreshing = rememberLoaderState(waiting = state.working)
    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = RunoutSpacing.Margin, vertical = RunoutSpacing.Card),
        verticalArrangement = Arrangement.spacedBy(RunoutSpacing.Section),
    ) {
        // The stage and the rating cover every table, so they come first and the table chips below them filter only what follows.
        Column(verticalArrangement = Arrangement.spacedBy(RunoutSpacing.Card)) {
            PracticeStageCard(
                ui = progress,
                pro = isPro,
                onOpen = { onOpenStages(StagesSheetTarget.STAGES) },
                onHowToEarn = { onOpenStages(StagesSheetTarget.HOW_TO_EARN) },
            )
            RunoutRatingCard(
                rating = state.rating,
                shots = state.unlock.shots,
                pro = isPro,
                nowEpochMs = remember { currentEpochMillis() },
                onOpen = onOpenRating,
            )
        }
        if (state.tables.isNotEmpty()) {
            TableFilterRow(state = state, onSelectTable = onSelectTable)
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(RunoutSpacing.Element),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = if (plansUseStats) PLANS_USE_STATS_TEXT else PLANS_USE_ANSWERS_TEXT,
                modifier = Modifier.weight(1f, fill = false).testTag(PLANS_STATS_LINE_TAG),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            InlineLoader(
                state = refreshing,
                phrase = LoadingPhrases.WORKING_OUT_NUMBERS,
                announceKey = STATS_ANNOUNCE_KEY,
                style = MaterialTheme.typography.bodySmall,
            )
        }

        Column(
            modifier = Modifier.fillMaxWidth().dimmedWhileUpdating(refreshing.showing),
            verticalArrangement = Arrangement.spacedBy(RunoutSpacing.Section),
        ) {
            if (state.isEmpty) {
                EmptyStats(forTable = state.tableFilter != null && state.recordCount > 0)
            } else {
                val stats = checkNotNull(state.stats) { "A selection with counted shots has statistics." }
                NumbersCard(state = state, isPro = isPro)
                state.lastMiss?.let { miss ->
                    LastMissCard(record = miss, onPractise = { onPractiseShot(practiseSourceFor(miss)) })
                }
                TrainingPlanCard(state = state, onStartDrill = onStartDrill)
                AdviceCard(lines = state.advice.adviceLines, isPro = isPro)
                if (isPro) {
                    ShotTypesCard(stats.groups)
                    SpeedBandsCard(bands = stats.bySpeed, upTo = stats.mostAccurateUpToSpeedUnits)
                    AimErrorCard(state.aim)
                    SpeedByTableCard(state)
                }
            }
        }

        if (state.unreadable > 0) {
            Text(
                text = if (state.unreadable == 1) {
                    "1 saved shot could not be read and was left out."
                } else {
                    "${state.unreadable} saved shots could not be read and were left out."
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun TableFilterRow(state: PlayerStatsUiState, onSelectTable: (String?) -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(RunoutSpacing.Element),
    ) {
        FilterChip(
            selected = state.tableFilter == null,
            onClick = { onSelectTable(null) },
            modifier = Modifier.defaultMinSize(minHeight = RunoutSpacing.MinTouchTarget),
            label = { Text("All tables") },
        )
        state.tables.forEach { table ->
            FilterChip(
                selected = state.tableFilter == table.id,
                onClick = { onSelectTable(table.id) },
                modifier = Modifier.defaultMinSize(minHeight = RunoutSpacing.MinTouchTarget),
                label = { Text(table.name, maxLines = 1) },
            )
        }
    }
}

@Composable
private fun EmptyStats(forTable: Boolean) {
    StatsCard {
        Text(
            text = if (forTable) PLAYER_STATS_EMPTY_TABLE_TEXT else PLAYER_STATS_EMPTY_TEXT,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface,
        )
        if (!forTable) {
            Text(
                text = "In Defaults, choose “Record what I played”. Then tap Played after each shot and say whether it went in.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun NumbersCard(state: PlayerStatsUiState, isPro: Boolean) {
    val stats = checkNotNull(state.stats) { "A selection with counted shots has statistics." }
    val speedWords = PlayerStatsText.speedWords(state.speed, onThisTable = state.tableFilter != null)
    val positionRate = stats.position.rate
    StatsCard {
        Text(
            text = "Your numbers",
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurface,
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(RunoutSpacing.Element),
        ) {
            StatTile(
                value = PlayerStatsText.percent(stats.overall.makeRate),
                label = "Shots made",
                modifier = Modifier.weight(1f),
            )
            StatTile(
                value = positionRate?.let { PlayerStatsText.percent(it) } ?: "–",
                label = "Cue ball where planned",
                modifier = Modifier.weight(1f),
            )
            StatTile(value = speedWords.tile, label = "Your speed", modifier = Modifier.weight(1f))
        }
        PlayerStatsText.foulsLine(stats.fouls)?.let {
            Text(
                text = it,
                modifier = Modifier.testTag(PLAYER_STATS_FOULS_LINE_TAG),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Text(
            text = speedWords.sentence,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        PlayerStatsText.basedOn(state.counted)?.let {
            Text(text = it, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.tertiary)
        }
        if (positionRate == null) {
            Text(
                text = "To see where the cue ball stops, update the table after a shot.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (isPro) {
            Text(
                text = madeVersusExpected(stats.overall),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            positionLine(stats.position)?.let {
                Text(text = it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

@Composable
private fun StatTile(value: String, label: String, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier.testTag(PLAYER_STATS_PRIMARY_NUMBER_TAG),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(RunoutSpacing.Micro),
    ) {
        Text(
            text = value,
            style = MaterialTheme.typography.titleLarge.copy(fontSize = 20.sp),
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.primary,
            textAlign = TextAlign.Center,
            maxLines = 2,
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
private fun LastMissCard(record: ShotAttemptRecord, onPractise: () -> Unit) {
    StatsCard {
        Text(
            text = "Last miss",
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurface,
        )
        Text(
            text = PlayerStatsText.lastMissName(record),
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurface,
        )
        PlayerStatsText.missReasonSentence(record.outcome.missReason)?.let {
            Text(text = it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Button(
            onClick = onPractise,
            modifier = Modifier.fillMaxWidth().height(RunoutSpacing.MinTouchTarget),
        ) {
            Text("Practise this shot", fontWeight = FontWeight.SemiBold)
        }
    }
}

@Composable
private fun TrainingPlanCard(state: PlayerStatsUiState, onStartDrill: (String) -> Unit) {
    StatsCard {
        Text(
            text = "Training plan",
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurface,
        )
        if (state.plan.isEmpty()) {
            val needed = TrainingAdvisor.MIN_RECORDS_FOR_ADVICE - state.counted
            Text(
                text = if (needed > 0) {
                    "Record $needed more ${if (needed == 1) "shot" else "shots"} to get a training plan."
                } else {
                    "Nothing stands out yet. Keep recording shots and your plan will follow what they show."
                },
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        } else {
            state.plan.forEach { row ->
                Column(verticalArrangement = Arrangement.spacedBy(RunoutSpacing.Element)) {
                    Text(
                        text = row.drillTitle,
                        style = MaterialTheme.typography.bodyLarge,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        text = row.reason,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    OutlinedButton(
                        onClick = { onStartDrill(row.drillId) },
                        modifier = Modifier.fillMaxWidth().height(RunoutSpacing.MinTouchTarget),
                    ) {
                        Text("Start", fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }
    }
}

@Composable
private fun AdviceCard(lines: List<String>, isPro: Boolean) {
    if (lines.isEmpty()) return
    if (isPro) {
        StatsCard {
            Text(
                text = "What your shots say",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
            )
            lines.forEach { AdviceLine(it) }
        }
    } else {
        CollapsibleSectionCard(
            title = "More advice",
            summary = if (lines.size == 1) "1 tip" else "${lines.size} tips",
            initiallyExpanded = false,
        ) {
            lines.forEach { AdviceLine(it) }
        }
    }
}

@Composable
private fun AdviceLine(text: String) {
    Text(text = text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurface)
}

@Composable
private fun ShotTypesCard(groups: List<StatRow<ShotGroup>>) {
    StatsCard {
        Text(
            text = "Shot types",
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurface,
        )
        TableRow(
            cells = listOf("Shot", "Tried", "Made", "Expected", ""),
            header = true,
        )
        groups.forEach { row ->
            TableRow(
                cells = listOf(
                    ShotClassifier.plainGroupName(row.key).replaceFirstChar { it.uppercase() },
                    row.attempts.toString(),
                    PlayerStatsText.percent(row.makeRate),
                    PlayerStatsText.percent(row.expectedRate),
                    when (row.flag) {
                        StatFlag.WEAK -> "Weak"
                        StatFlag.STRONG -> "Strong"
                        StatFlag.NONE -> ""
                    },
                ),
                header = false,
                flag = row.flag,
            )
        }
        Text(
            text = "Weak and strong are marked once a shot type has 8 shots.",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

private val GroupColumnWidths: List<Dp> = listOf(0.dp, 40.dp, 44.dp, 62.dp, 52.dp)

@Composable
private fun TableRow(cells: List<String>, header: Boolean, flag: StatFlag = StatFlag.NONE) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(RunoutSpacing.Micro),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        cells.forEachIndexed { index, cell ->
            val markColour = when {
                header || index != cells.lastIndex -> MaterialTheme.colorScheme.onSurface
                flag == StatFlag.WEAK -> RunoutColors.DangerCoral
                flag == StatFlag.STRONG -> RunoutColors.SuccessGreen
                else -> MaterialTheme.colorScheme.onSurface
            }
            Text(
                text = cell,
                modifier = if (index == 0) Modifier.weight(1f) else Modifier.width(GroupColumnWidths[index]),
                style = if (header) MaterialTheme.typography.labelSmall else MaterialTheme.typography.bodySmall,
                fontWeight = if (header || index == cells.lastIndex) FontWeight.SemiBold else FontWeight.Normal,
                color = if (header) MaterialTheme.colorScheme.onSurfaceVariant else markColour,
                textAlign = if (index == 0) TextAlign.Start else TextAlign.End,
            )
        }
    }
}

@Composable
private fun SpeedBandsCard(bands: List<StatRow<SpeedBand>>, upTo: Double?) {
    StatsCard {
        Text(
            text = "Speed bands",
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurface,
        )
        Text(
            text = if (upTo != null) {
                "Most accurate up to speed ${PlayerProfile.formatSpeedUnits(upTo)}."
            } else {
                "Needs ${PlayerStatsAggregator.SPEED_BAND_MIN_ATTEMPTS} shots in a speed band to say where you are most accurate."
            },
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface,
        )
        bands.forEach { row ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = speedBandLabel(row.key),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = "${row.attempts} ${if (row.attempts == 1) "shot" else "shots"}, made ${PlayerStatsText.percent(row.makeRate)}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun AimErrorCard(aim: AimFitState) {
    StatsCard {
        Text(
            text = "Your aim error",
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurface,
        )
        when (aim) {
            is AimFitState.Ready -> {
                Text(
                    text = PlayerStatsText.aimError(aim.fit),
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = "Worked out from ${aim.fit.recordCount} shots. The range is where it most likely lies (90 %).",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            is AimFitState.NeedsMore -> Text(
                text = "Needs ${AimErrorEstimator.MIN_RECORDS} shots (you have ${aim.have}).",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            AimFitState.Computing, AimFitState.NotRequested -> InlineLoader(
                waiting = true,
                phrase = LoadingPhrases.WORKING_OUT_ACCURACY,
                announceKey = AIM_ANNOUNCE_KEY,
                style = MaterialTheme.typography.bodyMedium,
                reservedHeight = 24.dp,
            )
        }
    }
}

@Composable
private fun SpeedByTableCard(state: PlayerStatsUiState) {
    if (state.speedByTable.isEmpty()) return
    val names = state.tables.associate { it.id to it.name }
    StatsCard {
        Text(
            text = "Speed on each table",
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurface,
        )
        state.speedByTable.entries.sortedBy { names[it.key] ?: it.key }.forEach { (id, estimate) ->
            val words = PlayerStatsText.speedWords(estimate, onThisTable = true)
            val result = if (estimate.count < SpeedTendency.MIN_COUNT_FOR_ADVICE) {
                "needs ${SpeedTendency.MIN_COUNT_FOR_ADVICE} shots (has ${estimate.count})"
            } else {
                "${words.tile} (${estimate.count} shots)"
            }
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(
                    text = names[id] ?: "Table not saved",
                    modifier = Modifier.weight(1f),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = result,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun StatsCard(content: @Composable ColumnScope.() -> Unit) {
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
            content = content,
        )
    }
}

private fun madeVersusExpected(overall: StatRow<String>): String =
    "You made ${overall.made} of ${overall.attempts}. The plan expected about ${overall.expectedMade.roundToInt()}."

private fun positionLine(position: PositionStats): String? {
    if (position.evaluated == 0) return null
    val expected = position.expectedRate?.let { " About ${PlayerStatsText.percent(it)} was expected." }.orEmpty()
    return "Cue ball stopped where planned on ${position.held} of ${position.evaluated} shots.$expected"
}

/** The band's word and its range on the speed scale, such as "Medium (4.75 to 7)". */
private fun speedBandLabel(band: SpeedBand): String {
    val range = when (val below = SpeedBand.entries.getOrNull(band.ordinal - 1)) {
        null -> "up to ${PlayerProfile.formatSpeedUnits(band.upToUnits)}"
        else -> {
            val from = PlayerProfile.formatSpeedUnits(below.upToUnits + PlayerProfile.SPEED_UNIT_STEP)
            if (band == SpeedBand.entries.last()) "$from and up" else "$from to ${PlayerProfile.formatSpeedUnits(band.upToUnits)}"
        }
    }
    return "${band.word} ($range)"
}
