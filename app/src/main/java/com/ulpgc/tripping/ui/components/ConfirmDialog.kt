package com.ulpgc.tripping.ui.components

import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import com.ulpgc.tripping.R
import com.ulpgc.tripping.ui.theme.PAMNTheme

/**
 * Asks the user to confirm an action that cannot be easily undone
 * (delete, remove, log out, unfollow a private account...).
 *
 * Stateless: the caller decides when it is shown and hides it again in
 * both callbacks. Back, a tap outside and "Cancel" all call [onDismiss].
 *
 * @param isDestructive true colors the confirm button with the error
 * color, for actions that delete something.
 * @param dismissLabel text of the second button; null leaves it out, for a
 * plain notice with a single "OK" (Back and a tap outside still dismiss).
 */
@Composable
fun ConfirmDialog(
    title: String,
    message: String,
    confirmLabel: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    isDestructive: Boolean = true,
    dismissLabel: String? = stringResource(R.string.action_cancel)
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { Text(message) },
        confirmButton = {
            TextButton(onClick = onConfirm) {
                Text(
                    text = confirmLabel,
                    color = if (isDestructive) {
                        MaterialTheme.colorScheme.error
                    } else {
                        MaterialTheme.colorScheme.primary
                    }
                )
            }
        },
        dismissButton = dismissLabel?.let { label ->
            { TextButton(onClick = onDismiss) { Text(label) } }
        }
    )
}

@Preview
@Composable
private fun ConfirmDialogPreview() {
    PAMNTheme {
        ConfirmDialog(
            title = "Remove photo?",
            message = "The photo will be removed from 'Roque Nublo'.",
            confirmLabel = "Remove",
            onConfirm = {},
            onDismiss = {}
        )
    }
}

@Preview
@Composable
private fun ConfirmDialogNeutralPreview() {
    PAMNTheme {
        ConfirmDialog(
            title = "Log out?",
            message = "You will need your username and password to log in again.",
            confirmLabel = "Log out",
            onConfirm = {},
            onDismiss = {},
            isDestructive = false
        )
    }
}
