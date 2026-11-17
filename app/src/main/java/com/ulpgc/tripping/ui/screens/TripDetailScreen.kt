package com.ulpgc.tripping.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ChevronLeft
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.ulpgc.tripping.data.PreviewData
import com.ulpgc.tripping.data.model.Trip
import com.ulpgc.tripping.data.model.TripPhoto
import com.ulpgc.tripping.data.model.TripPlace
import com.ulpgc.tripping.data.model.User
import com.ulpgc.tripping.ui.components.Avatar
import com.ulpgc.tripping.ui.components.LikeButton
import com.ulpgc.tripping.ui.components.PhotoThumb
import com.ulpgc.tripping.ui.theme.PAMNTheme
import kotlinx.coroutines.launch

/**
 * Full detail of a trip: author row, title and then one section per
 * visited place. The name of the place comes first and its own gallery of
 * photos sits right below it, so every stop of the itinerary shows the
 * pictures taken there.
 *
 * On your own trips each place also has an "add photo" button that opens
 * the system photo picker and attaches the image to that place.
 *
 * Opened from any trip card (Explore) or trip row (Profile).
 */
@Composable
fun TripDetailScreen(
    trip: Trip,
    author: User?,
    currentUserId: String,
    isLiked: Boolean,
    onLikeClick: () -> Unit,
    onAddPhoto: (placeIndex: Int, localUri: String) -> Unit,
    onBack: () -> Unit,
    onAuthorClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    // Index of the place that is waiting for a photo from the picker.
    var pendingPlaceIndex by remember { mutableIntStateOf(-1) }
    val photoPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        val placeIndex = pendingPlaceIndex
        if (uri != null && placeIndex >= 0) {
            onAddPhoto(placeIndex, uri.toString())
        }
        pendingPlaceIndex = -1
    }

    Column(modifier = modifier.fillMaxSize()) {
        // Top bar with the back arrow.
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = "Back"
                )
            }
            Text(
                text = "Trip",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface
            )
        }

        // SCROLL: the author row, the trip title and one section per
        // visited place live in this LazyColumn. The weight(1f) is what
        // makes it scrollable: inside this Column, a LazyColumn with
        // fillMaxSize() gets unbounded height and gets cut off instead.
        LazyColumn(
            modifier = Modifier.weight(1f),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item(key = "author") {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(onClick = onAuthorClick)
                        .padding(vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Avatar(username = author?.username ?: "T", size = 40.dp, photoUrl = author?.avatarUrl)
                    Spacer(modifier = Modifier.width(10.dp))
                    // Weighted so a long username shrinks (ellipsis)
                    // instead of pushing the hour and the like button
                    // out of the row at a large font scale (point 46).
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(1.dp)
                    ) {
                        Text(
                            text = author?.username ?: "Traveler",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "View profile",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                    Spacer(modifier = Modifier.weight(1f))
                    // Blank when the trip has no creation date (point 38).
                    if (trip.timeLabel.isNotEmpty()) {
                        Text(
                            text = trip.timeLabel,
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                    }
                    // Like the trip from the detail as well.
                    LikeButton(
                        isLiked = isLiked,
                        count = trip.likedBy.size,
                        onClick = onLikeClick
                    )
                }
            }

            item(key = "title") {
                Text(
                    text = trip.name,
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }

            // One section per visited place: the name of the place (with
            // its own date) and, right below it, the gallery with the
            // photos taken there.
            trip.places.forEachIndexed { index, place ->
                item(key = "place_$index") {
                    PlaceSection(
                        place = place,
                        tripName = trip.name,
                        date = place.date,
                        isOwner = trip.authorId == currentUserId,
                        onAddPhotoClick = {
                            pendingPlaceIndex = index
                            photoPicker.launch(
                                PickVisualMediaRequest(
                                    ActivityResultContracts.PickVisualMedia.ImageOnly
                                )
                            )
                        }
                    )
                }
            }
        }
    }
}

/**
 * One stop of the trip: the name of the place, its own date and an
 * "add photo" button for the owner; below the name, the description of
 * the place and the gallery with the photos taken there.
 */
@Composable
private fun PlaceSection(
    place: TripPlace,
    tripName: String,
    date: String,
    isOwner: Boolean,
    onAddPhotoClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                imageVector = place.kind.icon,
                contentDescription = place.kind.label,
                modifier = Modifier.size(18.dp),
                tint = MaterialTheme.colorScheme.primary
            )
            Spacer(modifier = Modifier.width(4.dp))
            // Weighted with an ellipsis: the name yields the space so
            // the date on the right never disappears (point 46).
            Text(
                text = place.name,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            if (date.isNotBlank()) {
                Text(
                    text = date,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(modifier = Modifier.width(4.dp))
            }
            if (isOwner) {
                IconButton(
                    onClick = onAddPhotoClick,
                    modifier = Modifier.size(32.dp)
                ) {
                    Icon(
                        imageVector = Icons.Filled.Add,
                        contentDescription = "Add photo to ${place.name}",
                        modifier = Modifier.size(20.dp),
                        tint = MaterialTheme.colorScheme.primary
                    )
                }
            }
        }

        if (place.description.isNotBlank()) {
            Text(
                text = place.description,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface
            )
        }

        if (place.photos.isNotEmpty()) {
            PhotoGallery(photos = place.photos, placeName = place.name, tripName = tripName)
        } else if (isOwner) {
            Text(
                text = "No photos here yet. Tap + to add the first one.",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

/**
 * Gallery with the photos of one place: swipeable pager, "2 / 3" counter
 * and side arrows so the photos can also be changed with a single tap
 * (handy when the app runs on the emulator with a mouse). Every photo
 * shows its own description right below it.
 */
@Composable
private fun PhotoGallery(photos: List<TripPhoto>, placeName: String, tripName: String) {
    val pagerState = rememberPagerState(pageCount = { photos.size })
    val scope = rememberCoroutineScope()

    Column {
        Box {
            // SCROLL: swipe this pager to browse a stop's photos; the trip
            // content around it stays in the vertical list above.
            HorizontalPager(
                state = pagerState,
                pageSpacing = 8.dp
            ) { page ->
                PhotoThumb(
                    photo = photos[page],
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(230.dp),
                    cornerRadius = 16.dp,
                    contentDescription = buildString {
                        append("Photo ${page + 1} of ${photos.size} at $placeName on $tripName")
                        photos[page].description.takeIf { it.isNotBlank() }?.let { append(": $it") }
                    }
                )
            }

            if (photos.size > 1) {
                GalleryArrow(
                    isNext = false,
                    onClick = {
                        if (pagerState.currentPage > 0) {
                            scope.launch {
                                pagerState.animateScrollToPage(pagerState.currentPage - 1)
                            }
                        }
                    },
                    modifier = Modifier.align(Alignment.CenterStart)
                )
                GalleryArrow(
                    isNext = true,
                    onClick = {
                        if (pagerState.currentPage < photos.size - 1) {
                            scope.launch {
                                pagerState.animateScrollToPage(pagerState.currentPage + 1)
                            }
                        }
                    },
                    modifier = Modifier.align(Alignment.CenterEnd)
                )

                Box(
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(12.dp)
                        .background(
                            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f),
                            shape = RoundedCornerShape(12.dp)
                        )
                        .padding(horizontal = 10.dp, vertical = 4.dp)
                ) {
                    Text(
                        text = "${pagerState.currentPage + 1} / ${photos.size}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.surface
                    )
                }
            }
        }

        // Each photo carries its own description, right below the image.
        val caption = photos[pagerState.currentPage].description
        if (caption.isNotBlank()) {
            Text(
                text = caption,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 6.dp)
            )
        }
    }
}

/** Round side arrow of a gallery. */
@Composable
private fun GalleryArrow(
    isNext: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    IconButton(
        onClick = onClick,
        modifier = modifier
            .padding(8.dp)
            .background(
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.45f),
                shape = CircleShape
            )
    ) {
        Icon(
            imageVector = if (isNext) Icons.Filled.ChevronRight else Icons.Filled.ChevronLeft,
            contentDescription = if (isNext) "Next photo" else "Previous photo",
            tint = MaterialTheme.colorScheme.surface
        )
    }
}

@Preview(showBackground = true, backgroundColor = 0xFFF5EFDF)
@Composable
private fun TripDetailScreenPreview() {
    PAMNTheme {
        val trip = PreviewData.trips.first()
        TripDetailScreen(
            trip = trip,
            author = PreviewData.users.find { it.id == trip.authorId },
            currentUserId = trip.authorId,
            isLiked = true,
            onLikeClick = {},
            onAddPhoto = { _, _ -> },
            onBack = {},
            onAuthorClick = {}
        )
    }
}
