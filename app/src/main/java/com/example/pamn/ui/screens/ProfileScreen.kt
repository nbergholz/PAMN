package com.example.pamn.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.example.pamn.data.SampleData
import com.example.pamn.data.model.Trip
import com.example.pamn.data.model.User
import com.example.pamn.ui.components.Avatar
import com.example.pamn.ui.components.EmptyState
import com.example.pamn.ui.components.TripRow
import com.example.pamn.ui.components.UserRow
import com.example.pamn.ui.theme.PAMNTheme

/**
 * Profile screen (mockup page 3), used both for the logged-in user and for
 * other people's profiles.
 *
 * - Header: avatar, username and e-mail, with the Settings gear on the
 *   top-right corner of your own profile.
 * - Stats: posts / followers / following. Followers and following open a
 *   dialog listing the users; tapping one opens that user's profile.
 * - On other people's profiles a Follow / Unfollow button is shown.
 * - List of trips with a photo thumbnail on the right; tapping a trip
 *   opens its full detail.
 */
@Composable
fun ProfileScreen(
    user: User,
    trips: List<Trip>,
    followers: List<User>,
    following: List<User>,
    isOwnProfile: Boolean,
    isFollowing: Boolean,
    darkTheme: Boolean?,
    onDarkThemeChange: (Boolean) -> Unit,
    onBack: () -> Unit,
    onUserClick: (String) -> Unit,
    onTripClick: (String) -> Unit,
    onToggleFollow: () -> Unit,
    modifier: Modifier = Modifier
) {
    var listToShow by rememberSaveable { mutableStateOf("") }
    var showSettings by rememberSaveable { mutableStateOf(false) }

    Column(modifier = modifier.fillMaxSize()) {
        // Top bar: back arrow when browsing someone else's profile,
        // settings gear on your own profile (top-right, like the mockup).
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (!isOwnProfile) {
                IconButton(onClick = onBack) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = "Back"
                    )
                }
            }
            Spacer(modifier = Modifier.weight(1f))
            if (isOwnProfile) {
                IconButton(onClick = { showSettings = true }) {
                    Icon(
                        imageVector = Icons.Filled.Settings,
                        contentDescription = "Settings",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        // Header
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Avatar(username = user.username, size = 64.dp)
            Spacer(modifier = Modifier.width(16.dp))
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = user.username,
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = user.email,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        // Stats: posts / followers / following
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.SpaceEvenly
        ) {
            StatItem(count = trips.size, label = "posts")
            StatItem(
                count = followers.size,
                label = "followers",
                onClick = { listToShow = "followers" }
            )
            StatItem(
                count = following.size,
                label = "following",
                onClick = { listToShow = "following" }
            )
        }

        // Follow / unfollow (only on other people's profiles)
        if (!isOwnProfile) {
            Spacer(modifier = Modifier.height(4.dp))
            if (isFollowing) {
                OutlinedButton(
                    onClick = onToggleFollow,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp)
                ) {
                    Text("Unfollow")
                }
            } else {
                Button(
                    onClick = onToggleFollow,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp)
                ) {
                    Text("Follow")
                }
            }
            Spacer(modifier = Modifier.height(8.dp))
        }

        HorizontalDivider(color = MaterialTheme.colorScheme.outline)

        // Trips
        if (trips.isEmpty()) {
            EmptyState(message = "No trips yet")
        } else {
            LazyColumn(modifier = Modifier.fillMaxSize()) {
                items(trips, key = { it.id }) { trip ->
                    TripRow(trip = trip, onClick = { onTripClick(trip.id) })
                    HorizontalDivider(color = MaterialTheme.colorScheme.outline)
                }
            }
        }
    }

    // Followers / following dialog
    if (listToShow.isNotEmpty()) {
        val isFollowers = listToShow == "followers"
        val title = if (isFollowers) "Followers" else "Following"
        val list = if (isFollowers) followers else following

        AlertDialog(
            onDismissRequest = { listToShow = "" },
            title = { Text(title) },
            text = {
                Column {
                    if (list.isEmpty()) {
                        Text(
                            text = if (isFollowers) "No followers yet"
                            else "Not following anyone yet",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    } else {
                        list.forEach { person ->
                            UserRow(
                                user = person,
                                onClick = {
                                    listToShow = ""
                                    onUserClick(person.id)
                                }
                            )
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { listToShow = "" }) { Text("Close") }
            }
        )
    }

    // Settings dialog (gear icon on your own profile).
    if (showSettings) {
        AlertDialog(
            onDismissRequest = { showSettings = false },
            title = { Text("Settings") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Dark mode",
                            style = MaterialTheme.typography.bodyLarge,
                            modifier = Modifier.weight(1f)
                        )
                        Switch(
                            checked = darkTheme ?: isSystemInDarkTheme(),
                            onCheckedChange = onDarkThemeChange
                        )
                    }
                    Text(
                        text = "tripping · version 1.0.0",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = { showSettings = false }) { Text("Close") }
            }
        )
    }
}

@Composable
private fun StatItem(
    count: Int,
    label: String,
    onClick: (() -> Unit)? = null
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(horizontal = 16.dp, vertical = 6.dp)
    ) {
        Text(
            text = count.toString(),
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurface
        )
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Preview(showBackground = true, backgroundColor = 0xFFF5EFDF)
@Composable
private fun OwnProfilePreview() {
    PAMNTheme {
        val user = SampleData.users.first()
        ProfileScreen(
            user = user,
            trips = SampleData.trips.filter { it.authorId == user.id },
            followers = SampleData.usersByIds(user.followerIds),
            following = SampleData.usersByIds(user.followingIds),
            isOwnProfile = true,
            isFollowing = false,
            darkTheme = false,
            onDarkThemeChange = {},
            onBack = {},
            onUserClick = {},
            onTripClick = {},
            onToggleFollow = {}
        )
    }
}

@Preview(showBackground = true, backgroundColor = 0xFFF5EFDF)
@Composable
private fun OtherProfilePreview() {
    PAMNTheme {
        val user = SampleData.users[1]
        ProfileScreen(
            user = user,
            trips = SampleData.trips.filter { it.authorId == user.id },
            followers = SampleData.usersByIds(user.followerIds),
            following = SampleData.usersByIds(user.followingIds),
            isOwnProfile = false,
            isFollowing = true,
            darkTheme = false,
            onDarkThemeChange = {},
            onBack = {},
            onUserClick = {},
            onTripClick = {},
            onToggleFollow = {}
        )
    }
}
