package com.runout.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.runout.app.profile.StatsUnlock

/** Test tags of the unlock sheet. */
internal const val UNLOCK_SHEET_TAG: String = "unlock-stats-sheet"
internal const val UNLOCK_TURN_ON_PLAYED_TAG: String = "unlock-turn-on-played"
internal const val UNLOCK_DONE_TAG: String = "unlock-done"

/** The words of the unlock sheet. */
internal object UnlockStatsWording {
    const val TITLE: String = "Unlock your stats"
    val EXPLANATION: String =
        "To show your own figures beside your level's, Runout needs ${StatsUnlock.UNLOCK_SHOTS} of your shots recorded with Played."
    const val CUE_BALL_NOTE: String =
        "Updating the table after a shot (moving the balls, or a photo) also shows where your cue ball stopped, which " +
            "makes your figures more accurate."
    const val TURN_ON_PLAYED: String = "Turn on Played"
    const val PRIVACY: String = "Your shots stay on this phone."
    const val PLAYED_ON_MESSAGE: String = "Played is on"
    const val UNLOCKED_MESSAGE: String = "Your stats are unlocked: plans now show your figures too."

    /** The merged reading of the progress and its bar: "12 of 20 shots recorded". */
    fun progressDescription(unlock: StatsUnlock): String = "${unlock.progressText} recorded"
}

/**
 * The one way to unlock the player's own figures: record 20 shots with Played. The sheet says so, shows the progress and,
 * while Played is off ([playedOn] false), offers **Turn on Played**.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun UnlockStatsSheet(
    unlock: StatsUnlock,
    playedOn: Boolean,
    onTurnOnPlayed: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface,
        modifier = modifier.testTag(UNLOCK_SHEET_TAG),
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(horizontal = RunoutSpacing.Margin).padding(bottom = RunoutSpacing.Margin),
            verticalArrangement = Arrangement.spacedBy(RunoutSpacing.Card),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = UnlockStatsWording.TITLE,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.weight(1f),
                )
                TextButton(
                    onClick = onDismiss,
                    modifier = Modifier.defaultMinSize(minHeight = RunoutSpacing.MinTouchTarget).testTag(UNLOCK_DONE_TAG),
                ) {
                    Text("Done", fontWeight = FontWeight.SemiBold)
                }
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
            Text(text = UnlockStatsWording.EXPLANATION, style = MaterialTheme.typography.bodyMedium)
            Column(
                modifier = Modifier.semantics(mergeDescendants = true) { contentDescription = UnlockStatsWording.progressDescription(unlock) },
                verticalArrangement = Arrangement.spacedBy(RunoutSpacing.Element),
            ) {
                Text(
                    text = unlock.progressText,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                )
                LinearProgressIndicator(
                    progress = { unlock.shots.coerceAtMost(StatsUnlock.UNLOCK_SHOTS).toFloat() / StatsUnlock.UNLOCK_SHOTS },
                    modifier = Modifier.fillMaxWidth().height(4.dp),
                    color = RunoutColors.PrimaryCyan,
                    trackColor = RunoutColors.SurfaceHigh,
                )
            }
            Text(
                text = UnlockStatsWording.CUE_BALL_NOTE,
                style = MaterialTheme.typography.bodySmall,
                color = RunoutColors.TextSecondary,
            )
            if (!playedOn) {
                TextButton(
                    onClick = onTurnOnPlayed,
                    modifier = Modifier.defaultMinSize(minHeight = RunoutSpacing.MinTouchTarget).testTag(UNLOCK_TURN_ON_PLAYED_TAG),
                ) {
                    Text(UnlockStatsWording.TURN_ON_PLAYED, fontWeight = FontWeight.SemiBold)
                }
            }
            Text(
                text = UnlockStatsWording.PRIVACY,
                style = MaterialTheme.typography.bodySmall,
                color = RunoutColors.TextSecondary,
            )
        }
    }
}
