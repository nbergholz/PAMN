package com.ulpgc.tripping.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.ulpgc.tripping.R
import com.ulpgc.tripping.ui.theme.PAMNTheme

/**
 * Footer of a paginated list (audit point 14): a spinner while the next
 * page is fetched, a retry when loading it failed and an explicit
 * "Load more trips" button while there are pages left — never a silent
 * dead end and never an automatic fetch the user cannot control.
 *
 * Stateless: the paging flags and the retry/load-more event come from
 * the ViewModel.
 */
@Composable
fun LoadMoreFooter(
    loading: Boolean,
    error: Boolean,
    onLoadMore: () -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = 8.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically
    ) {
        when {
            loading -> {
                CircularProgressIndicator(
                    modifier = Modifier.size(20.dp),
                    strokeWidth = 2.dp
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = stringResource(R.string.load_more_loading),
                    style = MaterialTheme.typography.bodyMedium
                )
            }
            error -> {
                Text(
                    text = stringResource(R.string.load_more_failed),
                    style = MaterialTheme.typography.bodyMedium
                )
                Spacer(modifier = Modifier.width(8.dp))
                TextButton(onClick = onLoadMore) { Text(stringResource(R.string.action_retry)) }
            }
            else -> TextButton(onClick = onLoadMore) { Text(stringResource(R.string.load_more_trips)) }
        }
    }
}

@Preview(showBackground = true, backgroundColor = 0xFFF5EFDF)
@Composable
private fun LoadMoreFooterPreview() {
    PAMNTheme {
        LoadMoreFooter(loading = false, error = false, onLoadMore = {})
    }
}
