package com.ulpgc.tripping.ui.components

import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.window.DialogProperties
import com.ulpgc.tripping.R
import com.ulpgc.tripping.ui.theme.PAMNTheme

/**
 * Asks before the system back button closes the app.
 *
 * Pressing back again while the dialog is open also exits: the dialog's
 * dismiss request (which only the back button can trigger, because a tap
 * outside is disabled) is wired to [onExit]. "Cancel" keeps the app open.
 *
 * Stateless: whether it is shown and what exiting does are decided by
 * the caller.
 */
@Composable
fun ExitAppDialog(
    onExit: () -> Unit,
    onCancel: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onExit,
        properties = DialogProperties(dismissOnClickOutside = false),
        title = { Text(stringResource(R.string.exit_app_title)) },
        text = { Text(stringResource(R.string.exit_app_message)) },
        confirmButton = {
            TextButton(onClick = onExit) { Text(stringResource(R.string.exit_app_confirm)) }
        },
        dismissButton = {
            TextButton(onClick = onCancel) { Text(stringResource(R.string.action_cancel)) }
        }
    )
}

@Preview
@Composable
private fun ExitAppDialogPreview() {
    PAMNTheme {
        ExitAppDialog(onExit = {}, onCancel = {})
    }
}
