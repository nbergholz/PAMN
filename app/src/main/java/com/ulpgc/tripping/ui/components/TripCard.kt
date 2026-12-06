package com.ulpgc.tripping.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.Place
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.ulpgc.tripping.R
import com.ulpgc.tripping.data.model.Trip
import com.ulpgc.tripping.data.model.TripPhoto
import com.ulpgc.tripping.data.model.User
import com.ulpgc.tripping.data.model.allPhotos
import com.ulpgc.tripping.data.model.placesLabel
import com.ulpgc.tripping.data.model.startDate
import com.ulpgc.tripping.data.PreviewData
import com.ulpgc.tripping.ui.theme.PAMNTheme

/**
 * Rounded photo thumbnail. Shows a warm placeholder background while the
 * image is loading or if it fails (offline device).
 */
@Composable
fun PhotoThumb(
    photo: TripPhoto,
    modifier: Modifier = Modifier,
    cornerRadius: Dp = 10.dp,
    contentDescription: String = photo.description.takeIf { it.isNotBlank() }
        ?: stringResource(R.string.cd_trip_photo)
) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(cornerRadius))
            .background(MaterialTheme.colorScheme.surfaceVariant)
    ) {
        AsyncImage(
            model = photo.url,
            contentDescription = contentDescription,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize()
        )
    }
}

/**
 * Trip card for the Explore feed, drawn as a **speech bubble** so the
 * feed reads like a conversation of trips: the avatar of the author sits
 * next to the bubble and your own trips float to the right side, like
 * your own messages in a chat. Your own bubbles are also **tinted** so
 * they are told apart from the rest at a glance. The corner
 * next to the avatar is pointy, the "tail" of the bubble.
 *
 * The whole bubble opens the trip detail; only the avatar opens the
 * author's profile.
 *
 * @param isOwnTrip true when the logged-in user wrote this trip, which
 * puts the bubble on the right side of the conversation.
 * @param onClick opens the full detail of the trip.
 * @param onAuthorClick navigates to the author's profile.
 */
@Composable
fun TripCard(
    trip: Trip,
    author: User?,
    isLiked: Boolean,
    onLikeClick: () -> Unit,
    isOwnTrip: Boolean,
    onClick: () -> Unit,
    onAuthorClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val bubbleShape = RoundedCornerShape(
        topStart = 18.dp,
        topEnd = 18.dp,
        // Pointy corner next to the avatar: the tail of the bubble.
        bottomStart = if (isOwnTrip) 18.dp else 4.dp,
        bottomEnd = if (isOwnTrip) 4.dp else 18.dp
    )

    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = if (isOwnTrip) Arrangement.End else Arrangement.Start,
        verticalAlignment = Alignment.Top
    ) {
        if (!isOwnTrip) {
            AuthorAvatarButton(author = author, onClick = onAuthorClick)
        }

        Column(
            // Capped so the bubble (and the photo strip inside it) does
            // not stretch edge to edge on tablets, while still growing
            // from the original 480dp so it reads well on large screens
            // (about 80 characters per line at 640dp).
            // The cap sits outside the fraction, so on phones — where
            // the screen is narrower than 640dp — nothing changes.
            modifier = Modifier
                .widthIn(max = 640.dp)
                .fillMaxWidth(0.82f),
            horizontalAlignment = if (isOwnTrip) Alignment.End else Alignment.Start
        ) {
            // Sender line above the bubble, like in a chat. The name
            // yields the leftover width (fill = false keeps its normal
            // size) so the hour is never pushed out by a long username
            // or a large system font.
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = author?.username ?: stringResource(R.string.traveler_fallback),
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false)
                )
                // The hour is blank for documents without a creation
                // date: nothing is shown instead of a
                // placeholder time.
                if (trip.timeLabel.isNotEmpty()) {
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = trip.timeLabel,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            Spacer(modifier = Modifier.height(4.dp))

            Card(
                onClick = onClick,
                modifier = Modifier.fillMaxWidth(),
                shape = bubbleShape,
                colors = CardDefaults.cardColors(
                    // Your trips get a tinted bubble so they are told
                    // apart from the rest at a glance; everyone else's
                    // keep the neutral surface.
                    containerColor = if (isOwnTrip) {
                        MaterialTheme.colorScheme.tertiaryContainer
                    } else {
                        MaterialTheme.colorScheme.surfaceVariant
                    }
                ),
                elevation = CardDefaults.cardElevation(defaultElevation = 1.dp)
            ) {
                Column(modifier = Modifier.padding(12.dp)) {
                    // Trip title with the like heart at the top-right corner.
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = trip.name,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.weight(1f)
                        )
                        LikeButton(
                            isLiked = isLiked,
                            count = trip.likedBy.size,
                            onClick = onLikeClick
                        )
                    }

                    Spacer(modifier = Modifier.height(8.dp))

                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        trip.allPhotos.take(3).forEachIndexed { index, photo ->
                            PhotoThumb(
                                photo = photo,
                                modifier = Modifier
                                    .weight(1f)
                                    .height(84.dp),
                                contentDescription = stringResource(
                                    R.string.cd_trip_photo_n_of, index + 1, trip.allPhotos.size, trip.name
                                )
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(8.dp))

                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Filled.Place,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                            tint = MaterialTheme.colorScheme.primary
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        // Weighted so the start date on the right never
                        // gets pushed out of the bubble.
                        Text(
                            text = trip.placesLabel,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        Text(
                            text = trip.startDate,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }

        if (isOwnTrip) {
            AuthorAvatarButton(author = author, onClick = onAuthorClick)
        }
    }
}

/**
 * The small avatar next to a feed bubble, which opens the author's
 * profile. The circle stays 34 dp, but the touch target around it is
 * 48 dp (WCAG target size), and TalkBack reads "Profile of anna" instead
 * of the bare initial.
 */
@Composable
private fun AuthorAvatarButton(author: User?, onClick: () -> Unit) {
    val name = author?.username ?: stringResource(R.string.traveler_fallback)
    val description = stringResource(R.string.cd_profile_of, name)
    Box(
        modifier = Modifier
            .size(48.dp)
            .clip(CircleShape)
            .clickable(onClickLabel = stringResource(R.string.action_open_profile), role = Role.Button, onClick = onClick)
            .clearAndSetSemantics { contentDescription = description },
        // Top-aligned so the circle lines up with the sender line,
        // as before; the extra target area hangs below it.
        contentAlignment = Alignment.TopCenter
    ) {
        Avatar(username = author?.username ?: "T", size = 34.dp, photoUrl = author?.avatarUrl)
    }
}

/**
 * Heart button with the like count, shared by the feed bubbles and the
 * trip detail. Filled and red once the logged-in user liked the trip.
 */
@Composable
fun LikeButton(
    isLiked: Boolean,
    count: Int,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val likes = pluralStringResource(R.plurals.likes_count, count, count)
    Row(modifier = modifier, verticalAlignment = Alignment.CenterVertically) {
        // The count belongs to the button ("Like trip, 3 likes"), so
        // TalkBack does not read a lone number after it.
        IconButton(
            onClick = onClick,
            modifier = Modifier
                .size(32.dp)
                .semantics { stateDescription = likes }
        ) {
            Icon(
                imageVector = if (isLiked) {
                    Icons.Filled.Favorite
                } else {
                    Icons.Filled.FavoriteBorder
                },
                contentDescription = stringResource(if (isLiked) R.string.cd_unlike_trip else R.string.cd_like_trip),
                modifier = Modifier.size(20.dp),
                tint = if (isLiked) {
                    MaterialTheme.colorScheme.error
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                }
            )
        }
        if (count > 0) {
            Text(
                text = count.toString(),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.clearAndSetSemantics {}
            )
        }
    }
}

/** Empty-state message shared by the Explore and Profile screens. */
@Composable
fun EmptyState(message: String, modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .padding(32.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = message,
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Preview(showBackground = true, backgroundColor = 0xFFF5EFDF)
@Composable
private fun TripCardComponentsPreview() {
    PAMNTheme {
        Column {
            TripCard(
                trip = PreviewData.trips.first(),
                author = PreviewData.users.first(),
                isLiked = true,
                onLikeClick = {},
                isOwnTrip = false,
                onClick = {},
                onAuthorClick = {}
            )
            LikeButton(isLiked = false, count = 3, onClick = {})
            PhotoThumb(
                photo = PreviewData.trips.first().allPhotos.first(),
                modifier = Modifier.size(96.dp),
                contentDescription = "Preview trip photo"
            )
            EmptyState(message = "No trips yet")
        }
    }
}
