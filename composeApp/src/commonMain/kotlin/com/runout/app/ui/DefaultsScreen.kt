package com.runout.app.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.runout.app.storage.DefaultPlanLength
import com.runout.app.storage.NextButtonMode
import com.runout.engine.profile.AimErrorEstimator

/**
 * The Defaults screen: the starting values the app uses when it plans a table. It is a list of rows; each row is its
 * own composable so a new default is added by adding one row to [DefaultsScreen].
 *
 * @param planLength The plan length a new plan starts with.
 * @param onPlanLengthChange Called with the length the person picks.
 * @param nextButtonMode What the step bar's Next button does: preview the plan, or record what was played.
 * @param onNextButtonModeChange Called with the mode the person picks.
 * @param showRunoutChance Whether the plan shows its run-out chance.
 * @param onShowRunoutChanceChange Called with the new setting.
 * @param showSafetyChance Whether a suggested safety shows how often it works.
 * @param onShowSafetyChanceChange Called with the new setting.
 * @param useMyStats Whether plans use the player's own aim and speed accuracy from the recorded shots.
 * @param onUseMyStatsChange Called with the new setting.
 * @param myStatsShots The shots the player's own aim was fitted to, `null` when there is no fit yet.
 * @param myStatsWorking True while the fit is being worked out from enough recorded shots; the row says so and stays
 * disabled until [myStatsShots] arrives.
 * @param speedAdvice Whether the shot card says to play harder or softer to match the plan on the table in use.
 * @param onSpeedAdviceChange Called with the new setting.
 * @param unitSystem Whether lengths and speeds are shown in feet, inches and mph, or in metres, centimetres and km/h.
 * @param onUnitSystemChange Called with the system the person picks.
 * @param onDeleteShotHistory Called when the person confirms deleting every recorded shot and table note; `null` leaves
 * the row out.
 */
@Composable
internal fun DefaultsScreen(
    planLength: DefaultPlanLength,
    onPlanLengthChange: (DefaultPlanLength) -> Unit,
    modifier: Modifier = Modifier,
    nextButtonMode: NextButtonMode = NextButtonMode.PREVIEW,
    onNextButtonModeChange: (NextButtonMode) -> Unit = {},
    showRunoutChance: Boolean = true,
    onShowRunoutChanceChange: (Boolean) -> Unit = {},
    showSafetyChance: Boolean = true,
    onShowSafetyChanceChange: (Boolean) -> Unit = {},
    useMyStats: Boolean = false,
    onUseMyStatsChange: (Boolean) -> Unit = {},
    myStatsShots: Int? = null,
    myStatsWorking: Boolean = false,
    speedAdvice: Boolean = true,
    onSpeedAdviceChange: (Boolean) -> Unit = {},
    unitSystem: UnitSystem = UnitSystem.DEFAULT,
    onUnitSystemChange: (UnitSystem) -> Unit = {},
    onDeleteShotHistory: (() -> Unit)? = null,
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = RunoutSpacing.Margin, vertical = RunoutSpacing.Card),
        verticalArrangement = Arrangement.spacedBy(RunoutSpacing.Section),
    ) {
        PlanLengthRow(selected = planLength, onSelect = onPlanLengthChange)
        NextButtonRow(selected = nextButtonMode, onSelect = onNextButtonModeChange)
        ShowRunoutChanceRow(checked = showRunoutChance, onCheckedChange = onShowRunoutChanceChange)
        ShowSafetyChanceRow(checked = showSafetyChance, onCheckedChange = onShowSafetyChanceChange)
        UseMyStatsRow(checked = useMyStats, onCheckedChange = onUseMyStatsChange, fitShots = myStatsShots, working = myStatsWorking)
        SpeedAdviceRow(checked = speedAdvice, onCheckedChange = onSpeedAdviceChange)
        UnitsRow(selected = unitSystem, onSelect = onUnitSystemChange)
        if (onDeleteShotHistory != null) {
            DeleteShotHistoryRow(onConfirmDelete = onDeleteShotHistory)
        }
    }
}

/** One row of the Defaults list: a title, a line of explanation and the control for the value. */
@Composable
internal fun DefaultsRow(
    title: String,
    description: String,
    modifier: Modifier = Modifier,
    control: @Composable () -> Unit,
) {
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(RunoutSpacing.Element),
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onBackground,
        )
        Text(
            text = description,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        control()
    }
}

private val planLengthChoices: List<Pair<DefaultPlanLength, String>> = listOf(
    DefaultPlanLength.ONE to "1",
    DefaultPlanLength.TWO to "2",
    DefaultPlanLength.THREE to "3",
    DefaultPlanLength.FIVE to "5",
    DefaultPlanLength.FULL to "Full rack",
)

/** Plan length: how many shots Plan looks ahead, from 1 to the whole rack. */
@Composable
internal fun PlanLengthRow(
    selected: DefaultPlanLength,
    onSelect: (DefaultPlanLength) -> Unit,
    modifier: Modifier = Modifier,
) {
    DefaultsRow(
        title = "Plan length",
        description = "How many shots Plan looks ahead when it starts. Shot Options can change it for one " +
            "session. Full rack plans every shot to the end of the rack, one at a time, and can take longer.",
        modifier = modifier,
    ) {
        SegmentedChoice(
            choices = planLengthChoices,
            selected = selected,
            onSelect = onSelect,
        )
    }
}

private val nextButtonChoices: List<Pair<NextButtonMode, String>> = listOf(
    NextButtonMode.PREVIEW to "Preview the plan",
    NextButtonMode.RECORD to "Record what I played",
)

/**
 * Next button: whether Next on the step bar only previews the planned outcome, or becomes Played, which asks what
 * really happened and keeps the shot on this device.
 */
@Composable
internal fun NextButtonRow(
    selected: NextButtonMode,
    onSelect: (NextButtonMode) -> Unit,
    modifier: Modifier = Modifier,
) {
    DefaultsRow(
        title = "Next button",
        description = "Preview the plan moves on to the planned outcome. Record what I played asks what happened " +
            "after each shot and keeps it on this device, so Runout can learn your game.",
        modifier = modifier,
    ) {
        Column(modifier = Modifier.fillMaxWidth().selectableGroup()) {
            nextButtonChoices.forEach { (mode, label) ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = RunoutSpacing.MinTouchTarget)
                        .selectable(selected = mode == selected, role = Role.RadioButton, onClick = { onSelect(mode) }),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    RadioButton(selected = mode == selected, onClick = null)
                    Spacer(modifier = Modifier.width(RunoutSpacing.Element))
                    Text(
                        text = label,
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onBackground,
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
    }
}

/**
 * One on/off row of the Defaults list: the title and a switch on one line (the whole line is the 48 dp target), then a
 * line of explanation. A row that is not [enabled] cannot be changed and is drawn dimmed.
 */
@Composable
internal fun DefaultsSwitchRow(
    title: String,
    description: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    workingPhrase: String? = null,
) {
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(RunoutSpacing.Element),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .defaultMinSize(minHeight = RunoutSpacing.MinTouchTarget)
                .toggleable(value = checked, enabled = enabled, role = Role.Switch, onValueChange = onCheckedChange),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onBackground,
                modifier = Modifier.weight(1f),
            )
            Spacer(modifier = Modifier.width(RunoutSpacing.Element))
            Switch(checked = checked, onCheckedChange = null, enabled = enabled)
        }
        // Work that is going on for this row is said under its title, before the line that explains it.
        if (workingPhrase != null) {
            InlineLoader(
                waiting = true,
                phrase = workingPhrase,
                announceKey = "accuracy",
                style = MaterialTheme.typography.bodySmall,
                reservedHeight = 20.dp,
            )
        }
        if (description.isNotEmpty()) {
            Text(
                text = description,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/** Show run-out chance: the line under the step bar and the figure on the Pro plan card. */
@Composable
internal fun ShowRunoutChanceRow(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    DefaultsSwitchRow(
        title = "Show run-out chance",
        description = "Shows how likely you are to clear the balls in the plan, allowing for where the cue ball " +
            "really stops. It assumes you play every ball.",
        checked = checked,
        onCheckedChange = onCheckedChange,
        modifier = modifier,
    )
}

/** Show safety success: how often a suggested safety works. */
@Composable
internal fun ShowSafetyChanceRow(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    DefaultsSwitchRow(
        title = "Show safety success",
        description = "When Runout suggests a safety, shows how often it works: a legal hit that leaves your " +
            "opponent no good pot.",
        checked = checked,
        onCheckedChange = onCheckedChange,
        modifier = modifier,
    )
}

/** What the "Use my stats in plans" row says under its title. */
internal fun useMyStatsDescription(checked: Boolean, fitShots: Int?, working: Boolean = false): String = when {
    fitShots != null && checked -> "Using your aim from $fitShots shots"
    fitShots != null -> "Plan with how accurately you really play, worked out from $fitShots recorded shots, " +
        "instead of the answers you gave at setup."
    working && checked -> "Until then plans use your answers."
    working -> ""
    checked -> "$NEEDS_SHOTS_FOR_STATS_TEXT. Until then plans use your answers."
    else -> NEEDS_SHOTS_FOR_STATS_TEXT
}

/** What the "Use my stats in plans" row says while there are too few recorded shots. */
internal const val NEEDS_SHOTS_FOR_STATS_TEXT: String = "Record ${AimErrorEstimator.MIN_RECORDS} shots to use this"

/** What the "Use my stats in plans" row says while the fit is being worked out from enough recorded shots. */
internal const val WORKING_OUT_ACCURACY_TEXT: String = LoadingPhrases.WORKING_OUT_ACCURACY

/**
 * Use my stats in plans: plan with the aim error and speed accuracy fitted to the shots the player recorded. It cannot
 * be turned on before a fit exists, but it can always be turned off.
 */
@Composable
internal fun UseMyStatsRow(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    fitShots: Int?,
    modifier: Modifier = Modifier,
    working: Boolean = false,
) {
    DefaultsSwitchRow(
        title = "Use my stats in plans",
        description = useMyStatsDescription(checked, fitShots, working),
        checked = checked,
        onCheckedChange = onCheckedChange,
        modifier = modifier,
        enabled = checked || fitShots != null,
        workingPhrase = if (working && fitShots == null) WORKING_OUT_ACCURACY_TEXT else null,
    )
}

/** Speed advice: a line on the shot card saying how hard to play to match the plan on the table in use. */
@Composable
internal fun SpeedAdviceRow(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    DefaultsSwitchRow(
        title = "Speed advice",
        description = "When your shots run long or short of the plan on a saved table, the shot card says how much " +
            "harder or softer to play to match it. It needs shots recorded on that table.",
        checked = checked,
        onCheckedChange = onCheckedChange,
        modifier = modifier,
    )
}

private val unitSystemChoices: List<Pair<UnitSystem, String>> = listOf(
    UnitSystem.IMPERIAL to UnitSystem.IMPERIAL.label,
    UnitSystem.METRIC to UnitSystem.METRIC.label,
)

/**
 * Units: whether lengths and speeds are shown in feet, inches, ft/s and mph (a break), or in metres, centimetres, m/s
 * and km/h. Table sizes keep their names either way.
 */
@Composable
internal fun UnitsRow(
    selected: UnitSystem,
    onSelect: (UnitSystem) -> Unit,
    modifier: Modifier = Modifier,
) {
    DefaultsRow(
        title = "Units",
        description = "Imperial shows feet and inches, ft/s, and mph for a break. Metric shows metres and " +
            "centimetres, m/s, and km/h for a break. Table sizes keep their names.",
        modifier = modifier,
    ) {
        SegmentedChoice(
            choices = unitSystemChoices,
            selected = selected,
            onSelect = onSelect,
        )
    }
}

/** What the confirmation says: what goes, that the practice stage stays, and that it cannot be undone. */
internal const val DELETE_SHOT_HISTORY_MESSAGE: String =
    "This removes the shots you recorded with Played and your notes about how tables play. " +
        "Your practice stage stays; your stats and rating start again. It cannot be undone."

/**
 * Delete my shot history: removes every recorded shot and table note from this device after a confirmation, with the
 * activity log and the rating history. The practice stage and its XP stay. Nothing was ever sent anywhere.
 */
@Composable
internal fun DeleteShotHistoryRow(
    onConfirmDelete: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var confirming by remember { mutableStateOf(false) }
    DefaultsRow(
        title = "Your shot history",
        description = "Recorded shots and table notes stay on this device. Deleting them cannot be undone.",
        modifier = modifier,
    ) {
        OutlinedButton(
            onClick = { confirming = true },
            modifier = Modifier
                .fillMaxWidth()
                .defaultMinSize(minHeight = RunoutSpacing.MinTouchTarget),
        ) {
            Text("Delete my shot history …")
        }
    }
    if (confirming) {
        AlertDialog(
            onDismissRequest = { confirming = false },
            title = { Text("Delete all recorded shots and table notes?") },
            text = { Text(DELETE_SHOT_HISTORY_MESSAGE) },
            confirmButton = {
                TextButton(
                    onClick = {
                        confirming = false
                        onConfirmDelete()
                    },
                    modifier = Modifier.defaultMinSize(minHeight = RunoutSpacing.MinTouchTarget),
                ) {
                    Text("Delete", color = RunoutColors.DangerCoral, fontWeight = FontWeight.SemiBold)
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { confirming = false },
                    modifier = Modifier.defaultMinSize(minHeight = RunoutSpacing.MinTouchTarget),
                ) {
                    Text("Keep")
                }
            },
        )
    }
}

/**
 * A row of connected choices, one of which is selected. Each segment is at least 48 dp high; the last, longest label
 * gets the wider segment so nothing clips on a 360 dp phone.
 */
@Composable
private fun <T> SegmentedChoice(
    choices: List<Pair<T, String>>,
    selected: T,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier,
) {
    val shape = RoundedCornerShape(12.dp)
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = shape,
        color = MaterialTheme.colorScheme.surfaceVariant,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Row(
            modifier = Modifier
                .height(IntrinsicSize.Min)
                .defaultMinSize(minHeight = RunoutSpacing.MinTouchTarget)
                .selectableGroup(),
        ) {
            choices.forEach { (value, label) ->
                val isSelected = value == selected
                Box(
                    modifier = Modifier
                        .weight(if (label.length > 3) 1.8f else 1f)
                        .fillMaxHeight()
                        .defaultMinSize(minHeight = RunoutSpacing.MinTouchTarget)
                        .selectable(selected = isSelected, role = Role.RadioButton, onClick = { onSelect(value) })
                        .let {
                            if (isSelected) it.background(MaterialTheme.colorScheme.primary) else it
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = label,
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                        color = if (isSelected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
                        textAlign = TextAlign.Center,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(horizontal = RunoutSpacing.Element),
                    )
                }
            }
        }
    }
}
