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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.runout.app.storage.DefaultPlanLength

/**
 * The Defaults screen: the starting values the app uses when it plans a table. It is a list of rows; each row is its
 * own composable so a new default is added by adding one row to [DefaultsScreen].
 *
 * @param planLength The plan length a new plan starts with.
 * @param onPlanLengthChange Called with the length the person picks.
 */
@Composable
internal fun DefaultsScreen(
    planLength: DefaultPlanLength,
    onPlanLengthChange: (DefaultPlanLength) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = RunoutSpacing.Margin, vertical = RunoutSpacing.Card),
        verticalArrangement = Arrangement.spacedBy(RunoutSpacing.Section),
    ) {
        PlanLengthRow(selected = planLength, onSelect = onPlanLengthChange)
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
