package com.ulpgc.tripping.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CloudOff
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.ulpgc.tripping.R
import com.ulpgc.tripping.ui.theme.PAMNTheme

/**
 * Full-screen spinner shown while the data of the session is being read
 * from the repository, so a slow load never looks like a broken screen.
 */
@Composable
fun LoadingState(modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .fillMaxSize()
            .padding(24.dp),
        contentAlignment = Alignment.Center
    ) {
        CircularProgressIndicator()
    }
}

/**
 * Full-screen fallback for a screen whose data cannot be rendered: the
 * load failed (no network, missing permissions) or the requested
 * trip/user no longer exists (deleted somewhere else).
 *
 * It always offers a way out: [onRetry] reloads the session data and
 * [onBack] leaves the screen, so the user is never stuck.
 *
 * @param icon decorative icon; the default reads as "content not found"
 * and [Icons.Outlined.CloudOff] fits connection problems.
 */
@Composable
fun ErrorState(
    title: String,
    message: String,
    modifier: Modifier = Modifier,
    icon: ImageVector = Icons.Outlined.ErrorOutline,
    onRetry: (() -> Unit)? = null,
    onBack: (() -> Unit)? = null
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Icon(
            imageVector = icon,
            // Decorative: the title below says the same thing.
            contentDescription = null,
            modifier = Modifier.size(48.dp),
            tint = MaterialTheme.colorScheme.error
        )
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(top = 16.dp)
        )
        Text(
            text = message,
            style = MaterialTheme.typography.bodyMedium,
            textAlign = TextAlign.Center,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 8.dp)
        )
        if (onRetry != null) {
            Button(
                onClick = onRetry,
                modifier = Modifier.padding(top = 24.dp)
            ) {
                Text(stringResource(R.string.action_try_again))
            }
        }
        if (onBack != null) {
            OutlinedButton(
                onClick = onBack,
                modifier = Modifier.padding(top = 8.dp)
            ) {
                Text(stringResource(R.string.action_go_back))
            }
        }
    }
}

@Preview(showBackground = true, backgroundColor = 0xFFF5EFDF)
@Composable
private fun LoadingStatePreview() {
    PAMNTheme {
        LoadingState()
    }
}

@Preview(showBackground = true, backgroundColor = 0xFFF5EFDF)
@Composable
private fun ErrorStatePreview() {
    PAMNTheme {
        ErrorState(
            title = "Trip not found",
            message = "This trip doesn't exist anymore. It may have been deleted.",
            onRetry = {},
            onBack = {}
        )
    }
}
