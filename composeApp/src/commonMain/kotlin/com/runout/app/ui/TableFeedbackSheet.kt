package com.runout.app.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.runout.app.planning.TableFeedbackBase
import com.runout.app.planning.TableFeedbackChoice
import com.runout.app.planning.TableFeedbackEffects
import com.runout.app.storage.HardShotFeel
import com.runout.app.storage.PocketFeel
import com.runout.app.storage.RailFeel
import com.runout.app.storage.TableSpeedFeel
import com.runout.engine.model.PlayerProfile
import com.runout.engine.model.PocketPreset
import kotlin.math.roundToInt

/** The title of the sheet. */
internal const val TABLE_FEEDBACK_TITLE: String = "How does this table play?"

/** The hint of the name field a table with no saved table starts with. */
internal const val TABLE_FEEDBACK_NAME_HINT: String = "Name this table, e.g. Club table 3"

/** The test tag of the speed slider shown for "Sometimes jump". */
internal const val TABLE_FEEDBACK_SPEED_SLIDER_TAG: String = "table-feedback-hard-shot-speed"

private const val SLIDER_STEPS: Int =
    ((PlayerProfile.MAX_SPEED_UNITS - TableFeedbackEffects.MIN_HARD_SHOT_UNITS) / PlayerProfile.SPEED_UNIT_STEP).toInt() - 1

/** The text of the jump-limit slider's bubble, e.g. `"Speed 8"`. */
internal fun formatJumpLimitBubble(units: Double): String =
    "Speed ${PlayerProfile.formatSpeedUnits(PlayerProfile.snapSpeedUnits(units))}"

/**
 * The bottom sheet that records how a table plays: its speed, pockets, rails and hard shots, and an optional note. The
 * choices go to [onSave]; nothing is stored here.
 *
 * @param initial What the sheet starts with, from the last feedback for this table.
 * @param tableName The saved table the feedback is about, or `null` when there is none yet and the sheet asks for a name.
 * @param base The table before any feedback, for the numbers Pro shows under each row.
 * @param displayMode Pro shows the resulting numbers under each row.
 * @param onSave Called with the choices and the name typed for a table that had none (blank otherwise).
 * @param onDismiss Back or a swipe down: nothing is saved.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun TableFeedbackSheet(
    initial: TableFeedbackChoice,
    tableName: String?,
    base: TableFeedbackBase,
    displayMode: AppDisplayMode,
    onSave: (TableFeedbackChoice, String) -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface,
        modifier = modifier,
    ) {
        TableFeedbackSheetContent(
            initial = initial,
            tableName = tableName,
            base = base,
            displayMode = displayMode,
            onSave = onSave,
        )
    }
}

/** The body of [TableFeedbackSheet], apart from the sheet, so it can be shown and tested on its own. */
@Composable
internal fun TableFeedbackSheetContent(
    initial: TableFeedbackChoice,
    tableName: String?,
    base: TableFeedbackBase,
    displayMode: AppDisplayMode,
    onSave: (TableFeedbackChoice, String) -> Unit,
    modifier: Modifier = Modifier,
) {
    var choice by remember(initial) { mutableStateOf(initial) }
    var name by remember(tableName) { mutableStateOf("") }
    val result = TableFeedbackEffects.apply(base, choice)
    val isPro = displayMode == AppDisplayMode.PRO
    val units = LocalUnitSystem.current
    val canSave = tableName != null || name.isNotBlank()

    Column(
        modifier = modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .imePadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = RunoutSpacing.Margin, vertical = RunoutSpacing.Element),
        verticalArrangement = Arrangement.spacedBy(RunoutSpacing.Card),
    ) {
        Text(
            text = TABLE_FEEDBACK_TITLE,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurface,
        )

        if (tableName == null) {
            OutlinedTextField(
                value = name,
                onValueChange = { name = it.take(TableFeedbackEffects.NAME_MAX_LENGTH) },
                modifier = Modifier.fillMaxWidth().defaultMinSize(minHeight = RunoutSpacing.MinTouchTarget),
                label = { Text(TABLE_FEEDBACK_NAME_HINT) },
                singleLine = true,
            )
        } else {
            Text(
                text = tableName,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }

        if (base.measured) {
            Text(
                text = "This table was measured with the calibration drills, so its speed and rails stay as measured. " +
                    "Pockets and hard shots still apply.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        FeedbackRow(
            title = "Speed",
            options = listOf(
                TableSpeedFeel.SLOW to "Slow",
                TableSpeedFeel.NORMAL to "Normal",
                TableSpeedFeel.FAST to "Fast",
            ),
            selected = choice.speed,
            onSelect = { choice = choice.copy(speed = it) },
            detail = if (isPro) "μr ${formatTrimmed(result.cloth.rollingResistanceMuR, 4)}${measuredSuffix(base.measured)}" else null,
        )
        FeedbackRow(
            title = "Pockets",
            options = listOf(
                PocketFeel.GENEROUS to "Generous",
                PocketFeel.NORMAL to "Normal",
                PocketFeel.TIGHT to "Tight",
            ),
            selected = choice.pockets,
            onSelect = { choice = choice.copy(pockets = it) },
            detail = if (isPro) pocketDetail(result.pocketPreset ?: base.pocketPreset, units) else null,
        )
        FeedbackRow(
            title = "Rails",
            options = listOf(
                RailFeel.DEAD to "Dead",
                RailFeel.NORMAL to "Normal",
                RailFeel.LIVELY to "Lively",
            ),
            selected = choice.rails,
            onSelect = { choice = choice.copy(rails = it) },
            detail = if (isPro) "ec ${formatTrimmed(result.cloth.cushionRestitutionEc, 3)}${measuredSuffix(base.measured)}" else null,
        )
        FeedbackRow(
            title = "Hard shots",
            options = listOf(
                HardShotFeel.STAY_ON to "Stay on",
                HardShotFeel.SOMETIMES_JUMP to "Sometimes jump",
            ),
            selected = choice.hardShots,
            onSelect = { choice = choice.copy(hardShots = it) },
            detail = if (isPro) hardShotDetail(choice, result.hardShotLimitMps, units) else null,
        )
        if (choice.hardShots == HardShotFeel.SOMETIMES_JUMP) {
            Column(verticalArrangement = Arrangement.spacedBy(RunoutSpacing.Micro)) {
                Text(
                    text = "From about speed ${PlayerProfile.formatSpeedUnits(choice.hardShotUnits)}",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                RunoutSlider(
                    value = choice.hardShotUnits.toFloat(),
                    onValueChange = { choice = choice.copy(hardShotUnits = PlayerProfile.snapSpeedUnits(it.toDouble())) },
                    valueRange = TableFeedbackEffects.MIN_HARD_SHOT_UNITS.toFloat()..PlayerProfile.MAX_SPEED_UNITS.toFloat(),
                    steps = SLIDER_STEPS,
                    valueText = { formatJumpLimitBubble(it.toDouble()) },
                    label = "Jumps from speed",
                    modifier = Modifier.testTag(TABLE_FEEDBACK_SPEED_SLIDER_TAG),
                )
            }
        }

        OutlinedTextField(
            value = choice.note,
            onValueChange = { choice = choice.copy(note = it.take(TableFeedbackEffects.NOTE_MAX_LENGTH)) },
            modifier = Modifier.fillMaxWidth().defaultMinSize(minHeight = RunoutSpacing.MinTouchTarget),
            label = { Text("Note (optional)") },
            supportingText = {
                Text(
                    text = "${choice.note.length}/${TableFeedbackEffects.NOTE_MAX_LENGTH}",
                    modifier = Modifier.fillMaxWidth(),
                    textAlign = TextAlign.End,
                )
            },
            maxLines = 3,
        )

        Button(
            onClick = { onSave(choice, name) },
            enabled = canSave,
            modifier = Modifier
                .fillMaxWidth()
                .defaultMinSize(minHeight = 52.dp),
        ) {
            Text("Save", fontWeight = FontWeight.SemiBold)
        }
    }
}

/**
 * One question with its answers side by side, each at least 48 dp high; one answer is chosen at a time. Pro adds the
 * number the answer leads to under the row as [detail].
 */
@Composable
private fun <T> FeedbackRow(
    title: String,
    options: List<Pair<T, String>>,
    selected: T?,
    onSelect: (T) -> Unit,
    detail: String?,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(RunoutSpacing.Element)) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurface,
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .selectableGroup(),
            horizontalArrangement = Arrangement.spacedBy(RunoutSpacing.Element),
        ) {
            options.forEach { (value, label) ->
                val isSelected = value == selected
                Surface(
                    modifier = Modifier
                        .weight(1f)
                        .defaultMinSize(minHeight = RunoutSpacing.MinTouchTarget)
                        .selectable(selected = isSelected, role = Role.RadioButton, onClick = { onSelect(value) }),
                    shape = RoundedCornerShape(12.dp),
                    color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant,
                    border = BorderStroke(
                        1.dp,
                        if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
                    ),
                ) {
                    Box(
                        modifier = Modifier.defaultMinSize(minHeight = RunoutSpacing.MinTouchTarget).padding(horizontal = RunoutSpacing.Micro),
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
                        )
                    }
                }
            }
        }
        if (detail != null) {
            Text(
                text = detail,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

private fun measuredSuffix(measured: Boolean): String = if (measured) " (measured, kept)" else ""

internal fun pocketDetail(preset: PocketPreset?, units: UnitSystem): String {
    if (preset == null) return "Custom pockets"
    val mouth = units.pocketSize(preset.cornerMouthMeters)
    if (preset == PocketPreset.SNOOKER) return "${pocketCutName(preset)} pockets, corner mouth $mouth"
    val throat = units.pocketSize(TableFeedbackEffects.cornerThroatMeters(preset))
    return "${pocketCutName(preset)} pockets, corner mouth $mouth, throat $throat"
}

private fun pocketCutName(preset: PocketPreset): String = when (preset) {
    PocketPreset.TOURNAMENT -> "Tournament"
    PocketPreset.PRO_CUT -> "Pro-cut"
    PocketPreset.BAR_BOX -> "Bar box"
    PocketPreset.SNOOKER -> "Snooker"
}

internal fun hardShotDetail(choice: TableFeedbackChoice, limitMps: Double?, units: UnitSystem): String = when {
    choice.hardShots == HardShotFeel.SOMETIMES_JUMP && limitMps != null ->
        "Jump limit speed ${PlayerProfile.formatSpeedUnits(choice.hardShotUnits)} (${units.speed(limitMps, metricDecimals = 1)})"
    choice.hardShots == HardShotFeel.STAY_ON -> "No jump limit"
    limitMps != null -> "Jump limit unchanged (${units.speed(limitMps, metricDecimals = 1)})"
    else -> "No jump limit set"
}

/** [value] rounded to [decimals] places with trailing zeros dropped, e.g. `0.0080` as `0.008`. */
internal fun formatTrimmed(value: Double, decimals: Int): String {
    var scale = 1.0
    repeat(decimals) { scale *= 10.0 }
    val scaled = (value * scale).roundToInt()
    val whole = scaled / scale.toInt()
    val fraction = (scaled % scale.toInt()).toString().padStart(decimals, '0').trimEnd('0')
    return if (fraction.isEmpty()) "$whole" else "$whole.$fraction"
}
