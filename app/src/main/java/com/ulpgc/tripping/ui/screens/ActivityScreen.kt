package com.ulpgc.tripping.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.DoneAll
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.ulpgc.tripping.R
import com.ulpgc.tripping.data.model.ActivityEntry
import com.ulpgc.tripping.data.model.ActivityGroup
import com.ulpgc.tripping.data.model.ActivitySummary
import com.ulpgc.tripping.data.model.ActivityType
import com.ulpgc.tripping.data.model.AgeUnit
import com.ulpgc.tripping.data.model.ShortAge
import com.ulpgc.tripping.data.model.groupActivity
import com.ulpgc.tripping.data.model.shortAge
import com.ulpgc.tripping.data.model.summary
import com.ulpgc.tripping.ui.components.Avatar
import com.ulpgc.tripping.ui.components.EmptyState
import com.ulpgc.tripping.ui.theme.PAMNTheme

/**
 * Activity list of the logged-in user (docs/plan.md 5.7), opened with the bell on
 * the own profile: likes, follow requests, new trips and new stops of the
 * last 30 days, newest first. Likes and stops of the same trip share a row.
 *
 * - A row opens the trip, or the profile of whoever asked to follow.
 * - The avatar opens the profile of the actor.
 * - Pending follow requests can be accepted or declined in the row.
 * - Unread rows are bold and marked with a dot (not by color alone). A row
 *   counts as read once it is used; the check mark marks all as read.
 */
@Composable
fun ActivityScreen(
    groups: List<ActivityGroup>,
    avatarOf: (userId: String) -> String?,
    pendingRequestIds: Set<String>,
    onBack: () -> Unit,
    onTripClick: (String) -> Unit,
    onUserClick: (String) -> Unit,
    onAcceptRequest: (String) -> Unit,
    onDeclineRequest: (String) -> Unit,
    onMarkRead: (ActivityGroup) -> Unit,
    onMarkAllRead: () -> Unit,
    modifier: Modifier = Modifier,
    now: Long = System.currentTimeMillis()
) {
    // TalkBack announces the pane title when this screen opens (WCAG 2.4.2).
    val screenTitle = stringResource(R.string.activity_title)
    Column(modifier = modifier.fillMaxSize().semantics { paneTitle = screenTitle }) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack) {
                Icon(imageVector = Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.action_back))
            }
            Text(
                text = stringResource(R.string.activity_title),
                modifier = Modifier.weight(1f).semantics { heading() },
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface
            )
            IconButton(onClick = onMarkAllRead, enabled = groups.any { it.unread }) {
                Icon(imageVector = Icons.Filled.DoneAll, contentDescription = stringResource(R.string.activity_mark_all_read))
            }
        }

        if (groups.isEmpty()) {
            EmptyState(message = stringResource(R.string.activity_empty))
            return@Column
        }
        LazyColumn(contentPadding = PaddingValues(bottom = 24.dp)) {
            items(groups, key = { it.latest.id }) { group ->
                val entry = group.latest
                ActivityRow(
                    group = group,
                    avatarUrl = avatarOf(entry.actorId),
                    age = shortAge(entry.createdAt, now).text(),
                    isPendingRequest = entry.type == ActivityType.FOLLOW_REQUEST && entry.actorId in pendingRequestIds,
                    onClick = {
                        onMarkRead(group)
                        val tripId = entry.tripId
                        if (tripId != null) onTripClick(tripId) else onUserClick(entry.actorId)
                    },
                    onActorClick = {
                        onMarkRead(group)
                        onUserClick(entry.actorId)
                    },
                    onAccept = {
                        onMarkRead(group)
                        onAcceptRequest(entry.actorId)
                    },
                    onDecline = {
                        onMarkRead(group)
                        onDeclineRequest(entry.actorId)
                    }
                )
            }
        }
    }
}

@Composable
private fun ActivityRow(
    group: ActivityGroup,
    avatarUrl: String?,
    age: String,
    isPendingRequest: Boolean,
    onClick: () -> Unit,
    onActorClick: () -> Unit,
    onAccept: () -> Unit,
    onDecline: () -> Unit
) {
    val actorName = group.latest.actorName.ifEmpty { "?" }
    val actorDescription = stringResource(R.string.cd_profile_of, actorName)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.Top,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Box(
            modifier = Modifier
                .size(48.dp)
                .clickable(
                    onClickLabel = stringResource(R.string.action_open_profile),
                    role = Role.Button,
                    onClick = onActorClick
                )
                .semantics { contentDescription = actorDescription },
            contentAlignment = Alignment.Center
        ) {
            Avatar(username = actorName, size = 40.dp, photoUrl = avatarUrl)
        }
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = group.summary().text(),
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = if (group.unread) FontWeight.Bold else FontWeight.Normal,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = if (group.unread) stringResource(R.string.activity_age_new, age) else age,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            if (isPendingRequest) {
                Row(
                    modifier = Modifier.padding(top = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Button(onClick = onAccept) { Text(stringResource(R.string.activity_accept)) }
                    OutlinedButton(onClick = onDecline) { Text(stringResource(R.string.activity_decline)) }
                }
            }
        }
        if (group.unread) {
            Box(
                modifier = Modifier
                    .padding(top = 8.dp)
                    .size(10.dp)
                    .background(MaterialTheme.colorScheme.primary, CircleShape)
            )
        }
    }
}

/** The sentence of an activity row, e.g. `anna and 2 others liked "Iceland"`. */
@Composable
private fun ActivitySummary.text(): String {
    val first = firstActor.ifEmpty { stringResource(R.string.activity_someone) }
    val who = if (otherActors == 0) {
        first
    } else {
        pluralStringResource(R.plurals.activity_actor_and_others, otherActors, first, otherActors)
    }
    val trip = tripName.ifEmpty { stringResource(R.string.activity_a_trip) }
    return when (type) {
        ActivityType.LIKE -> pluralStringResource(R.plurals.activity_liked, otherActors + 1, who, trip)
        ActivityType.FOLLOW_REQUEST -> stringResource(R.string.activity_follow_request, who)
        ActivityType.NEW_TRIP -> stringResource(R.string.activity_new_trip, who, trip)
        ActivityType.NEW_STOP -> if (stopCount == 1) {
            val stop = placeName.ifEmpty { stringResource(R.string.activity_a_stop) }
            stringResource(R.string.activity_new_stop, who, stop, trip)
        } else {
            pluralStringResource(R.plurals.activity_new_stops, stopCount, who, stopCount, trip)
        }
    }
}

/** "now", "5 min", "3 h", "2 d". */
@Composable
private fun ShortAge.text(): String = when (unit) {
    AgeUnit.NOW -> stringResource(R.string.age_now)
    AgeUnit.MINUTES -> stringResource(R.string.age_minutes, value)
    AgeUnit.HOURS -> stringResource(R.string.age_hours, value)
    AgeUnit.DAYS -> stringResource(R.string.age_days, value)
}

@Preview(showBackground = true, backgroundColor = 0xFFF5EFDF)
@Composable
private fun ActivityScreenPreview() {
    val minute = 60_000L
    val now = 10 * 24 * 60 * minute
    PAMNTheme {
        ActivityScreen(
            groups = groupActivity(
                listOf(
                    ActivityEntry("l1", ActivityType.LIKE, "u2", "lucia", "t1", "Iceland", createdAt = now - 5 * minute, read = false),
                    ActivityEntry("r1", ActivityType.FOLLOW_REQUEST, "u3", "mark", createdAt = now - 60 * minute, read = false),
                    ActivityEntry("l2", ActivityType.LIKE, "u4", "nicolas", "t1", "Iceland", createdAt = now - 90 * minute, read = true),
                    ActivityEntry(
                        "s1", ActivityType.NEW_STOP, "u2", "lucia", "t2", "Rome", "Colosseum",
                        createdAt = now - 3 * 24 * 60 * minute, read = true
                    )
                )
            ),
            avatarOf = { null },
            pendingRequestIds = setOf("u3"),
            onBack = {},
            onTripClick = {},
            onUserClick = {},
            onAcceptRequest = {},
            onDeclineRequest = {},
            onMarkRead = {},
            onMarkAllRead = {},
            now = now
        )
    }
}
