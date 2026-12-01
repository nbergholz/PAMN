package com.ulpgc.tripping.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.PersonAdd
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.ulpgc.tripping.R
import com.ulpgc.tripping.data.PreviewData
import com.ulpgc.tripping.data.model.Trip
import com.ulpgc.tripping.data.model.User
import com.ulpgc.tripping.ui.components.Avatar
import com.ulpgc.tripping.ui.components.ConfirmDialog
import com.ulpgc.tripping.ui.components.EmptyState
import com.ulpgc.tripping.ui.components.LoadMoreFooter
import com.ulpgc.tripping.ui.components.ProfilePhotoDialog
import com.ulpgc.tripping.ui.components.TripRow
import com.ulpgc.tripping.ui.components.UserRow
import com.ulpgc.tripping.ui.theme.PAMNTheme

/**
 * Profile screen (mockup page 3), used both for the logged-in user and for
 * other people's profiles.
 *
 * - Header: avatar, username and e-mail, with the Settings gear on the
 *   top-right corner of your own profile (opens [SettingsScreen]). A tap
 *   on a profile photo shows it enlarged.
 * - Everything below the top bar lives in a single [LazyColumn], so the
 *   whole profile scrolls when there are many trips.
 * - Stats: posts / followers / following. The posts come from an exact
 *   server-side count ([postCount]), not from the length of the visible
 *   page of trips. Followers and following open a dialog listing the
 *   users; tapping one opens that user's profile.
 * - Follow requests ([pendingRequests]): a banner on your own profile to
 *   accept or decline who can see your posts.
 * - On other people's profiles the button shows Follow, Unfollow or
 *   Requested (private profiles answer with a request you can cancel).
 * - When the profile is private and the visitor does not follow it, the
 *   stats and the trips are replaced by a lock notice ([isContentLocked]).
 * - List of trips with a photo thumbnail on the right; tapping a trip
 *   opens its full detail. The list is paginated (point 14): it grows
 *   through the [LoadMoreFooter] button, which also retries a page that
 *   failed ([tripsLoading] / [tripsEnd] / [tripsError]).
 */
@Composable
fun ProfileScreen(
    user: User,
    trips: List<Trip>,
    followers: List<User>,
    following: List<User>,
    isOwnProfile: Boolean,
    isFollowing: Boolean,
    isContentLocked: Boolean,
    onBack: () -> Unit,
    onUserClick: (String) -> Unit,
    onTripClick: (String) -> Unit,
    onSettingsClick: () -> Unit,
    modifier: Modifier = Modifier,
    onToggleFollow: (() -> Unit)? = null,
    postCount: Int = trips.size,
    tripsLoading: Boolean = false,
    tripsEnd: Boolean = true,
    tripsError: Boolean = false,
    onLoadMoreTrips: () -> Unit = {},
    onEditTripClick: ((String) -> Unit)? = null,
    pendingRequests: List<User> = emptyList(),
    isRequestPending: Boolean = false,
    onAcceptRequest: (String) -> Unit = {},
    onDeclineRequest: (String) -> Unit = {},
    onCancelRequest: () -> Unit = {},
    showRequestsOnOpen: Boolean = false,
    onRequestsShown: () -> Unit = {},
    unreadActivity: Int = 0,
    onActivityClick: () -> Unit = {}
) {
    var listToShow by rememberSaveable { mutableStateOf("") }
    var showRequests by rememberSaveable { mutableStateOf(false) }
    var showPhoto by rememberSaveable { mutableStateOf(false) }
    var confirmUnfollow by rememberSaveable { mutableStateOf(false) }

    // Height budget for the lists of the two dialogs below: they laid
    // every user out in a fixed Column, so a long list was cut off with
    // no way to scroll it (Phase 4, point 40). Half the window (capped)
    // keeps the title and the Close button on screen even in landscape.
    // Read here, outside the dialog, so it is the activity's own
    // window and not the dialog's.
    val windowHeight = with(LocalDensity.current) {
        LocalWindowInfo.current.containerSize.height.toDp()
    }
    val dialogListMax = minOf(windowHeight * 0.48f, 400.dp)

    // The dialog hides itself when the last request is handled, but
    // showRequests would stay true behind it: a request arriving later
    // would then pop the dialog open on its own (point 29). Clearing the
    // flag when the list empties leaves the banner as the only way in.
    LaunchedEffect(pendingRequests.isEmpty()) {
        if (pendingRequests.isEmpty()) showRequests = false
    }
    // Opened from a follow request notification.
    LaunchedEffect(showRequestsOnOpen) {
        if (showRequestsOnOpen) {
            showRequests = true
            onRequestsShown()
        }
    }

    // TalkBack announces the pane title when someone else's profile opens
    // (WCAG 2.4.2). Your own profile is a tab, whose selection TalkBack
    // already announces.
    val screenTitle = stringResource(R.string.cd_profile_of, user.username)
    Column(
        modifier = modifier
            .fillMaxSize()
            .then(if (isOwnProfile) Modifier else Modifier.semantics { paneTitle = screenTitle })
    ) {
        // Top bar: back arrow when browsing someone else's profile, activity
        // bell and settings gear on your own profile (top-right, like the mockup).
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
                        contentDescription = stringResource(R.string.action_back)
                    )
                }
            }
            Spacer(modifier = Modifier.weight(1f))
            if (isOwnProfile) {
                IconButton(onClick = onActivityClick) {
                    BadgedBox(
                        badge = {
                            if (unreadActivity > 0) {
                                Badge {
                                    // The badge has a fixed height and the icon button
                                    // clips it, so the digit keeps its normal size at
                                    // large font scales instead of being cut off. The
                                    // count is part of the bell's description, so the
                                    // badge itself is hidden from TalkBack.
                                    val fontScale = LocalDensity.current.fontScale.coerceAtLeast(1f)
                                    Text(
                                        text = if (unreadActivity > 99) "99+" else "$unreadActivity",
                                        fontSize = MaterialTheme.typography.labelSmall.fontSize / fontScale,
                                        modifier = Modifier.clearAndSetSemantics {}
                                    )
                                }
                            }
                        }
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Notifications,
                            contentDescription = if (unreadActivity > 0) {
                                pluralStringResource(R.plurals.cd_activity_unread, unreadActivity, unreadActivity)
                            } else {
                                stringResource(R.string.cd_activity)
                            },
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                IconButton(onClick = onSettingsClick) {
                    Icon(
                        imageVector = Icons.Filled.Settings,
                        contentDescription = stringResource(R.string.cd_settings),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        // SCROLL: everything below the top bar (header, stats, requests
        // banner and the trip lists) lives in this LazyColumn. The
        // weight(1f) is what makes it scrollable: inside this Column, a
        // LazyColumn with fillMaxSize() gets unbounded height and simply
        // gets cut off instead of scrolling.
        LazyColumn(
            modifier = Modifier.weight(1f),
            contentPadding = PaddingValues(bottom = 24.dp)
        ) {
            // Header
            item(key = "header") {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    // Tapping the photo enlarges it, also for visitors of a
                    // private profile. Without a photo there is nothing to
                    // enlarge, so the avatar is not clickable then.
                    val photoUrl = user.avatarUrl
                    val photoDescription = stringResource(R.string.cd_profile_photo_of, user.username)
                    Avatar(
                        username = user.username,
                        size = 64.dp,
                        photoUrl = photoUrl,
                        modifier = if (photoUrl != null) {
                            Modifier
                                .clickable(
                                    onClickLabel = stringResource(R.string.action_enlarge),
                                    role = Role.Button
                                ) { showPhoto = true }
                                .semantics { contentDescription = photoDescription }
                        } else Modifier
                    )
                    if (showPhoto && photoUrl != null) {
                        ProfilePhotoDialog(
                            photoUrl = photoUrl,
                            username = user.username,
                            onDismiss = { showPhoto = false }
                        )
                    }
                    Spacer(modifier = Modifier.width(16.dp))
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = user.username,
                            modifier = Modifier.semantics { heading() },
                            style = MaterialTheme.typography.headlineSmall,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        if (user.realName.isNotBlank() && !user.realName.equals(user.username, ignoreCase = true)) {
                            Text(
                                text = user.realName,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                        // Only the own e-mail is known (from Firebase Auth);
                        // other profiles do not publish theirs.
                        if (user.email.isNotBlank()) {
                            Text(
                                text = user.email,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }

            // Follow requests banner (only on your own profile)
            if (isOwnProfile && pendingRequests.isNotEmpty()) {
                item(key = "requests") {
                    FollowRequestsBanner(
                        count = pendingRequests.size,
                        onClick = { showRequests = true }
                    )
                }
            }

            // Stats: posts / followers / following.
            // A locked (private, not followed) profile only shows the notice.
            // The posts stat is the exact count of the server, so it does
            // not lie while only the first page of trips is loaded.
            item(key = "stats") {
                if (isContentLocked) {
                    PrivateProfileNotice()
                } else {
                    // The stats sit in a centered block with a maximum
                    // width: on a tablet they used to spread across the
                    // whole screen (Phase 3, point 47). On phones the
                    // block is the full width, exactly as before.
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.Center
                    ) {
                        Row(
                            modifier = Modifier
                                .widthIn(max = 480.dp)
                                .fillMaxWidth()
                                .padding(horizontal = 8.dp, vertical = 8.dp),
                            horizontalArrangement = Arrangement.SpaceEvenly
                        ) {
                            StatItem(count = postCount, label = pluralStringResource(R.plurals.stat_posts, postCount))
                            StatItem(
                                count = followers.size,
                                label = pluralStringResource(R.plurals.stat_followers, followers.size),
                                onClick = { listToShow = "followers" }
                            )
                            StatItem(
                                count = following.size,
                                label = pluralStringResource(R.plurals.stat_following, following.size),
                                onClick = { listToShow = "following" }
                            )
                        }
                    }
                }
            }

            // Follow / unfollow / requested (only on other people's profiles)
            if (!isOwnProfile && onToggleFollow != null) {
                item(key = "follow") {
                    Spacer(modifier = Modifier.size(4.dp))
                    when {
                        // Unfollowing a private account hides its trips
                        // until a new request is accepted, so it asks first.
                        isFollowing -> OutlinedButton(
                            onClick = {
                                if (user.isPrivate) confirmUnfollow = true else onToggleFollow?.invoke()
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp)
                        ) {
                            Text(stringResource(R.string.profile_unfollow))
                        }

                        isRequestPending -> OutlinedButton(
                            onClick = onCancelRequest,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp)
                        ) {
                            Text(stringResource(R.string.profile_requested))
                        }

                        else -> Button(
                            onClick = { onToggleFollow?.invoke() },
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp)
                        ) {
                            Text(stringResource(R.string.profile_follow))
                        }
                    }
                }
            }

            // Trips (hidden on locked profiles), page by page (point 14)
            if (!isContentLocked) {
                item(key = "divider") {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                }
                if (trips.isEmpty()) {
                    // While the first page is still being fetched the
                    // footer spinner speaks; "No trips yet" only after.
                    if (!tripsLoading) {
                        item(key = "empty") {
                            EmptyState(message = stringResource(R.string.profile_no_trips))
                        }
                    }
                } else {
                    items(trips, key = { it.id }) { trip ->
                        TripRow(
                            trip = trip,
                            onClick = { onTripClick(trip.id) },
                            // The pencil to edit or delete a trip only
                            // shows on the trips of your own profile.
                            onEditClick = if (isOwnProfile && onEditTripClick != null) {
                                { onEditTripClick(trip.id) }
                            } else {
                                null
                            }
                        )
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    }
                }
                if (tripsLoading || tripsError || !tripsEnd) {
                    item(key = "trips-footer") {
                        LoadMoreFooter(
                            loading = tripsLoading,
                            error = tripsError,
                            onLoadMore = onLoadMoreTrips
                        )
                    }
                }
            }
        }
    }

    if (confirmUnfollow) {
        ConfirmDialog(
            title = stringResource(R.string.profile_unfollow_title, user.username),
            message = stringResource(R.string.profile_unfollow_message),
            confirmLabel = stringResource(R.string.profile_unfollow),
            onConfirm = {
                confirmUnfollow = false
                onToggleFollow?.invoke()
            },
            onDismiss = { confirmUnfollow = false }
        )
    }

    // Follow requests dialog (accept / decline who can see your posts)
    if (showRequests && pendingRequests.isNotEmpty()) {
        AlertDialog(
            onDismissRequest = { showRequests = false },
            title = { Text(stringResource(R.string.profile_follow_requests_title)) },
            text = {
                // Scrollable: with many requests the fixed Column ran
                // past the bottom of the dialog (Phase 4, point 40).
                LazyColumn(
                    modifier = Modifier.heightIn(max = dialogListMax),
                    verticalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    items(pendingRequests, key = { it.id }) { requester ->
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Avatar(username = requester.username, size = 36.dp, photoUrl = requester.avatarUrl)
                                Spacer(modifier = Modifier.width(10.dp))
                                Text(
                                    text = requester.username,
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    modifier = Modifier.weight(1f)
                                )
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedButton(
                                    onClick = { onDeclineRequest(requester.id) }
                                ) {
                                    Text(stringResource(R.string.activity_decline))
                                }
                                Button(onClick = { onAcceptRequest(requester.id) }) {
                                    Text(stringResource(R.string.activity_accept))
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showRequests = false }) { Text(stringResource(R.string.action_close)) }
            }
        )
    }

    // Followers / following dialog
    if (listToShow.isNotEmpty()) {
        val isFollowers = listToShow == "followers"
        val title = stringResource(if (isFollowers) R.string.profile_followers_title else R.string.profile_following_title)
        val list = if (isFollowers) followers else following

        AlertDialog(
            onDismissRequest = { listToShow = "" },
            title = { Text(title) },
            text = {
                if (list.isEmpty()) {
                    Text(
                        text = stringResource(
                            if (isFollowers) R.string.profile_no_followers else R.string.profile_no_following
                        ),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    // Scrollable: a long list of followers or following
                    // used to be cut off at the dialog edge (point 40).
                    LazyColumn(modifier = Modifier.heightIn(max = dialogListMax)) {
                        items(list, key = { it.id }) { person ->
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
                TextButton(onClick = { listToShow = "" }) { Text(stringResource(R.string.action_close)) }
            }
        )
    }
}

/**
 * Banner shown on your own profile when people are waiting for your
 * answer to follow you. Opens the accept / decline dialog.
 */
@Composable
private fun FollowRequestsBanner(count: Int, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        color = MaterialTheme.colorScheme.secondaryContainer,
        shape = MaterialTheme.shapes.medium,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 4.dp)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = Icons.Filled.PersonAdd,
                contentDescription = null,
                modifier = Modifier.size(24.dp),
                tint = MaterialTheme.colorScheme.onSecondaryContainer
            )
            Spacer(modifier = Modifier.width(12.dp))
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Text(
                    text = pluralStringResource(R.plurals.profile_follow_requests_count, count, count),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = stringResource(R.string.profile_requests_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Icon(
                imageVector = Icons.Filled.ChevronRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSecondaryContainer
            )
        }
    }
}

/** Lock notice shown instead of the stats and trips of a private profile. */
@Composable
private fun PrivateProfileNotice() {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 24.dp, vertical = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Icon(
            imageVector = Icons.Filled.Lock,
            contentDescription = null,
            modifier = Modifier.size(36.dp),
            tint = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(
            text = stringResource(R.string.profile_private_title),
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurface
        )
        Text(
            text = stringResource(R.string.profile_private_message),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center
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
            // Read as one button ("12 Followers, button, double tap to
            // show list") and at least 48 dp tall at any font scale.
            .then(
                if (onClick != null) {
                    Modifier.clickable(
                        onClickLabel = stringResource(R.string.action_show_list),
                        role = Role.Button,
                        onClick = onClick
                    )
                } else {
                    Modifier.semantics(mergeDescendants = true) {}
                }
            )
            .heightIn(min = 48.dp)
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
        val user = PreviewData.users.first()
        ProfileScreen(
            user = user,
            trips = PreviewData.trips.filter { it.authorId == user.id },
            followers = PreviewData.usersByIds(user.followerIds),
            following = PreviewData.usersByIds(user.followingIds),
            isOwnProfile = true,
            isFollowing = false,
            isContentLocked = false,
            onBack = {},
            onUserClick = {},
            onTripClick = {},
            onToggleFollow = {},
            onSettingsClick = {},
            pendingRequests = PreviewData.usersByIds(user.pendingFollowerRequestIds)
        )
    }
}

@Preview(showBackground = true, backgroundColor = 0xFFF5EFDF)
@Composable
private fun OtherProfilePreview() {
    PAMNTheme {
        val user = PreviewData.users[1]
        ProfileScreen(
            user = user,
            trips = PreviewData.trips.filter { it.authorId == user.id },
            followers = PreviewData.usersByIds(user.followerIds),
            following = PreviewData.usersByIds(user.followingIds),
            isOwnProfile = false,
            isFollowing = true,
            isContentLocked = false,
            onBack = {},
            onUserClick = {},
            onTripClick = {},
            onToggleFollow = {},
            onSettingsClick = {}
        )
    }
}

@Preview(showBackground = true, backgroundColor = 0xFFF5EFDF)
@Composable
private fun LockedProfilePreview() {
    PAMNTheme {
        val user = PreviewData.users.first { it.isPrivate }
        ProfileScreen(
            user = user,
            trips = PreviewData.trips.filter { it.authorId == user.id },
            followers = PreviewData.usersByIds(user.followerIds),
            following = PreviewData.usersByIds(user.followingIds),
            isOwnProfile = false,
            isFollowing = false,
            isContentLocked = true,
            onBack = {},
            onUserClick = {},
            onTripClick = {},
            onToggleFollow = {},
            onSettingsClick = {},
            isRequestPending = true
        )
    }
}
