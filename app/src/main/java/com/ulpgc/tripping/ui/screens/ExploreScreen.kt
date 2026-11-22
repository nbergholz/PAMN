package com.ulpgc.tripping.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.ulpgc.tripping.R
import com.ulpgc.tripping.data.PreviewData
import com.ulpgc.tripping.data.model.Trip
import com.ulpgc.tripping.data.model.User
import com.ulpgc.tripping.ui.components.EmptyState
import com.ulpgc.tripping.ui.components.LoadMoreFooter
import com.ulpgc.tripping.ui.components.TripCard
import com.ulpgc.tripping.ui.components.UserRow
import com.ulpgc.tripping.ui.theme.PAMNTheme

/**
 * Explore / Friends tab (mockups pages 1 and 4): a search bar
 * "Search user or location" on top of the feed with the latest trips.
 *
 * Everything lives in a single [LazyColumn] so the whole screen scrolls
 * smoothly; the search bar is a sticky header that stays pinned while the
 * feed moves underneath it.
 *
 * The screen is stateless: the query, the result lists and the paging
 * flags come from the ViewModel. The search itself is a server-side
 * prefix query ([AppViewModel.onSearchQuery] keeps [searchLoading] up
 * while it runs), and the feed grows page by page through the footer
 * button (point 14), whose failure state offers a retry.
 */
@Composable
fun ExploreScreen(
    query: String,
    onQueryChange: (String) -> Unit,
    people: List<User>,
    trips: List<Trip>,
    users: List<User>,
    currentUserId: String,
    onUserClick: (String) -> Unit,
    onTripClick: (String) -> Unit,
    onTripLikeClick: (String) -> Unit,
    searchLoading: Boolean,
    feedLoading: Boolean,
    feedEnd: Boolean,
    feedPageError: Boolean,
    onLoadMoreFeed: () -> Unit,
    modifier: Modifier = Modifier
) {
    val searching = query.isNotBlank()

    // SCROLL: the feed is this LazyColumn (it is the root of the screen,
    // so it always scrolls); the search bar is a stickyHeader pinned on
    // top while the trip bubbles scroll below it.
    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Search bar pinned at the top while the feed scrolls below it.
        stickyHeader(key = "search") {
            OutlinedTextField(
                value = query,
                onValueChange = onQueryChange,
                modifier = Modifier
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.background)
                    .padding(bottom = 8.dp),
                placeholder = { Text(stringResource(R.string.search_placeholder)) },
                leadingIcon = {
                    Icon(imageVector = Icons.Filled.Search, contentDescription = stringResource(R.string.cd_search))
                },
                // "X" on the right to erase what has been typed.
                trailingIcon = {
                    if (query.isNotEmpty()) {
                        IconButton(onClick = { onQueryChange("") }) {
                            Icon(
                                imageVector = Icons.Filled.Close,
                                contentDescription = stringResource(R.string.cd_clear_search),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                },
                singleLine = true,
                shape = RoundedCornerShape(24.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedContainerColor = MaterialTheme.colorScheme.surfaceVariant,
                    unfocusedContainerColor = MaterialTheme.colorScheme.surfaceVariant,
                    focusedBorderColor = MaterialTheme.colorScheme.primary,
                    unfocusedBorderColor = MaterialTheme.colorScheme.outline
                )
            )
        }

        // The search answers in the background: a row instead of an
        // empty state that would flash before the first results arrive.
        if (searching && searchLoading) {
            item(key = "search-loading") {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 8.dp),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(20.dp),
                        strokeWidth = 2.dp
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = stringResource(R.string.search_searching),
                        style = MaterialTheme.typography.bodyMedium
                    )
                }
            }
        }

        if (searching && people.isNotEmpty()) {
            item(key = "header-people") { SectionHeader(stringResource(R.string.search_header_people)) }
            items(people, key = { "person-${it.id}" }) { user ->
                UserRow(user = user, onClick = { onUserClick(user.id) })
            }
        }

        if (searching && trips.isNotEmpty()) {
            item(key = "header-trips") { SectionHeader(stringResource(R.string.search_header_trips)) }
        }

        if (!searching) {
            item(key = "header-latest") { SectionHeader(stringResource(R.string.feed_header_latest)) }
        }

        items(trips, key = { "trip-${it.id}" }) { trip ->
            TripCard(
                trip = trip,
                author = users.find { it.id == trip.authorId },
                isLiked = trip.likedBy.contains(currentUserId),
                onLikeClick = { onTripLikeClick(trip.id) },
                // Your own trips float to the right side of the chat.
                isOwnTrip = trip.authorId == currentUserId,
                onClick = { onTripClick(trip.id) },
                onAuthorClick = { onUserClick(trip.authorId) }
            )
        }

        // Pagination of the feed (point 14): explicit "Load more" while
        // there are pages left, a spinner while one is fetched and a
        // retry when it failed — never a silent dead end. The footer of
        // a search makes no sense: results arrive complete (capped).
        if (!searching && (feedLoading || feedPageError || !feedEnd)) {
            item(key = "feed-footer") {
                LoadMoreFooter(
                    loading = feedLoading,
                    error = feedPageError,
                    onLoadMore = onLoadMoreFeed
                )
            }
        }

        // No empty state while something is still on its way: it would
        // contradict the spinner of the same list.
        val pending = if (searching) searchLoading else feedLoading
        if (trips.isEmpty() && (!searching || people.isEmpty()) && !pending) {
            item(key = "empty") {
                EmptyState(
                    if (searching) stringResource(R.string.search_no_results, query)
                    else stringResource(R.string.feed_empty)
                )
            }
        }
    }
}

@Composable
private fun SectionHeader(title: String, modifier: Modifier = Modifier) {
    Row(modifier = modifier.fillMaxWidth()) {
        Text(
            text = title,
            modifier = Modifier.semantics { heading() },
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.primary
        )
        Spacer(modifier = Modifier.height(2.dp))
    }
}

@Preview(showBackground = true, backgroundColor = 0xFFF5EFDF)
@Composable
private fun ExploreScreenPreview() {
    PAMNTheme {
        ExploreScreen(
            query = "",
            onQueryChange = {},
            people = emptyList(),
            trips = PreviewData.trips,
            users = PreviewData.users,
            currentUserId = "u_daniela",
            onUserClick = {},
            onTripClick = {},
            onTripLikeClick = {},
            searchLoading = false,
            feedLoading = false,
            feedEnd = false,
            feedPageError = false,
            onLoadMoreFeed = {}
        )
    }
}

@Preview(showBackground = true, backgroundColor = 0xFFF5EFDF)
@Composable
private fun ExploreScreenSearchingPreview() {
    PAMNTheme {
        ExploreScreen(
            query = "d",
            onQueryChange = {},
            people = PreviewData.users.filter { it.username.startsWith("d") },
            trips = PreviewData.trips.filter { it.authorId == "u_daniela" },
            users = PreviewData.users,
            currentUserId = "u_daniela",
            onUserClick = {},
            onTripClick = {},
            onTripLikeClick = {},
            searchLoading = false,
            feedLoading = false,
            feedEnd = true,
            feedPageError = false,
            onLoadMoreFeed = {}
        )
    }
}
