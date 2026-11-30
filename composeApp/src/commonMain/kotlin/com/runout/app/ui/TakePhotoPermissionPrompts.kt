package com.runout.app.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.runout.app.camera.CameraDenial
import com.runout.app.camera.TAKE_PHOTO_ALLOW_LABEL
import com.runout.app.camera.TAKE_PHOTO_DENIED_MESSAGE
import com.runout.app.camera.TAKE_PHOTO_IMPORT_LABEL
import com.runout.app.camera.TAKE_PHOTO_NOT_NOW_LABEL
import com.runout.app.camera.TAKE_PHOTO_OPEN_SETTINGS_LABEL
import com.runout.app.camera.TAKE_PHOTO_RATIONALE_TEXT
import com.runout.app.camera.TAKE_PHOTO_RATIONALE_TITLE
import com.runout.app.camera.TakePhotoFlow

/**
 * The dialog that says why the camera is needed before it is asked for, while [TakePhotoFlow.showRationale] is set.
 */
@Composable
fun TakePhotoRationaleDialog(flow: TakePhotoFlow) {
    if (!flow.showRationale) return
    AlertDialog(
        onDismissRequest = flow::dismissRationale,
        title = { Text(TAKE_PHOTO_RATIONALE_TITLE) },
        text = {
            Text(
                text = TAKE_PHOTO_RATIONALE_TEXT,
                style = MaterialTheme.typography.bodyMedium,
            )
        },
        confirmButton = {
            TextButton(
                onClick = flow::confirmRationale,
                modifier = Modifier.defaultMinSize(minHeight = RunoutSpacing.MinTouchTarget),
            ) {
                Text(TAKE_PHOTO_ALLOW_LABEL)
            }
        },
        dismissButton = {
            TextButton(
                onClick = flow::dismissRationale,
                modifier = Modifier.defaultMinSize(minHeight = RunoutSpacing.MinTouchTarget),
            ) {
                Text(TAKE_PHOTO_NOT_NOW_LABEL)
            }
        },
    )
}

/**
 * What the player sees after the camera was not allowed: the message, **Import from gallery**, and **Open settings**
 * when the system will not ask again. Nothing is drawn while there is no denial.
 *
 * @param onImport Opens the gallery; the message is cleared first.
 */
@Composable
fun TakePhotoDeniedCard(flow: TakePhotoFlow, onImport: () -> Unit, modifier: Modifier = Modifier) {
    val denial = flow.denial ?: return
    TakePhotoDeniedContent(
        denial = denial,
        onImport = {
            flow.clearDenial()
            onImport()
        },
        onOpenSettings = flow::openSettings,
        modifier = modifier,
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TakePhotoDeniedContent(
    denial: CameraDenial,
    onImport: () -> Unit,
    onOpenSettings: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        color = ErrorRedColor.copy(alpha = 0.14f),
        border = BorderStroke(1.dp, ErrorRedColor.copy(alpha = 0.50f)),
    ) {
        Column(
            modifier = Modifier.padding(RunoutSpacing.Margin),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = TAKE_PHOTO_DENIED_MESSAGE,
                style = MaterialTheme.typography.bodySmall,
                color = ErrorRedColor,
            )
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedButton(
                    onClick = onImport,
                    modifier = Modifier.defaultMinSize(minHeight = RunoutSpacing.MinTouchTarget),
                ) {
                    Text(TAKE_PHOTO_IMPORT_LABEL)
                }
                if (denial.offersOpenSettings) {
                    OutlinedButton(
                        onClick = onOpenSettings,
                        modifier = Modifier.defaultMinSize(minHeight = RunoutSpacing.MinTouchTarget),
                    ) {
                        Text(TAKE_PHOTO_OPEN_SETTINGS_LABEL)
                    }
                }
            }
        }
    }
}
