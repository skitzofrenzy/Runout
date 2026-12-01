package com.runout.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp

/** What a screen reader and the screen say after a wait was cancelled. */
internal const val STOPPED_TEXT: String = "Stopped"

private const val PHOTO_ANNOUNCE_KEY: String = "photo"

/**
 * The strip that says a photo is being read: "Reading the photo…" while it is decoded, then "Finding the table and
 * balls…" while it is analysed. The two are one wait, so the strip stays and only its words change, and a screen reader
 * is told the first only. It appears at once (the player has just chosen the photo), stays at least 400 ms, and is a
 * full-width `SurfaceMid` strip of at least 56 dp. Give it [onCancel] when the read can be given up (a photo shared from
 * another app, which can take a long time); [stopped] replaces it for a moment with "Stopped" after a cancel.
 *
 * @param reading The photo is being decoded.
 * @param finding The photo is decoded and the table and balls are being found in it.
 */
@Composable
internal fun PhotoReadStrip(
    reading: Boolean,
    finding: Boolean,
    modifier: Modifier = Modifier,
    onCancel: (() -> Unit)? = null,
    stopped: Boolean = false,
) {
    val state = rememberLoaderState(waiting = reading || finding, startsAtOnce = true)
    if (stopped) {
        StripCard(modifier) {
            Text(
                text = STOPPED_TEXT,
                modifier = Modifier.weight(1f).semantics { liveRegion = LiveRegionMode.Polite },
                style = MaterialTheme.typography.bodyMedium,
                color = RunoutColors.TextPrimary,
            )
        }
        return
    }
    if (!state.shown) return
    StripCard(modifier) {
        CardLoader(
            state = state,
            phrase = if (reading) LoadingPhrases.READING_PHOTO else LoadingPhrases.FINDING_TABLE_AND_BALLS,
            modifier = Modifier.weight(1f),
            minHeight = 24.dp,
            announceKey = PHOTO_ANNOUNCE_KEY,
            // Reading, then finding: the stages read differently but are announced as the first.
            announcedPhrase = LoadingPhrases.READING_PHOTO,
            trailing = onCancel?.let { cancel ->
                {
                    TextButton(
                        onClick = cancel,
                        modifier = Modifier.defaultMinSize(
                            minWidth = RunoutSpacing.MinTouchTarget,
                            minHeight = RunoutSpacing.MinTouchTarget,
                        ),
                    ) {
                        Text("Cancel")
                    }
                }
            },
        )
    }
}

@Composable
private fun StripCard(modifier: Modifier, content: @Composable RowScope.() -> Unit) {
    Card(
        modifier = modifier.fillMaxWidth().defaultMinSize(minHeight = 56.dp),
        shape = RoundedCornerShape(12.dp),
        colors = CardDefaults.cardColors(containerColor = RunoutColors.SurfaceMid),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(RunoutSpacing.Margin),
            horizontalArrangement = Arrangement.spacedBy(RunoutSpacing.Card),
            verticalAlignment = Alignment.CenterVertically,
            content = content,
        )
    }
}
