package com.example.pamn.ui.screens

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
import androidx.compose.material.icons.filled.ChevronLeft
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Place
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.example.pamn.data.SampleData
import com.example.pamn.data.model.Trip
import com.example.pamn.data.model.TripPhoto
import com.example.pamn.data.model.User
import com.example.pamn.ui.components.Avatar
import com.example.pamn.ui.components.PhotoThumb
import com.example.pamn.ui.theme.PAMNTheme
import kotlinx.coroutines.launch

/**
 * Full detail of a trip: swipeable gallery with every photo, author row,
 * title, place, date and the complete description.
 *
 * Opened from any trip card (Explore) or trip row (Profile).
 */
@Composable
fun TripDetailScreen(
    trip: Trip,
    author: User?,
    onBack: () -> Unit,
    onAuthorClick: () -> Unit,
    modifier: Modifier = Modifier
) {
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

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (trip.photos.isNotEmpty()) {
                item(key = "gallery") { PhotoGallery(photos = trip.photos) }
            }

            item(key = "author") {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(onClick = onAuthorClick)
                        .padding(vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Avatar(username = author?.username ?: "?", size = 40.dp)
                    Spacer(modifier = Modifier.width(10.dp))
                    Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
                        Text(
                            text = author?.username ?: "unknown",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = "View profile",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                    Spacer(modifier = Modifier.weight(1f))
                    Text(
                        text = trip.time,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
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

            item(key = "meta") {
                // One row per visited place: a trip can cross several of
                // them. The first row also carries the date of the trip.
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    trip.places.forEachIndexed { index, place ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Filled.Place,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                                tint = MaterialTheme.colorScheme.primary
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = place,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Spacer(modifier = Modifier.weight(1f))
                            if (index == 0) {
                                Text(
                                    text = trip.date,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }

            item(key = "divider") {
                HorizontalDivider(color = MaterialTheme.colorScheme.outline)
            }

            item(key = "description") {
                Text(
                    text = trip.description.ifBlank { "No description yet." },
                    style = MaterialTheme.typography.bodyLarge,
                    color = if (trip.description.isBlank()) {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    } else {
                        MaterialTheme.colorScheme.onSurface
                    }
                )
            }
        }
    }
}

/**
 * Gallery with every photo of the trip: swipeable pager, "2 / 3" counter
 * and side arrows so the photos can also be changed with a single tap
 * (handy when the app runs on the emulator with a mouse).
 */
@Composable
private fun PhotoGallery(photos: List<TripPhoto>) {
    val pagerState = rememberPagerState(pageCount = { photos.size })
    val scope = rememberCoroutineScope()

    Box {
        HorizontalPager(
            state = pagerState,
            pageSpacing = 8.dp
        ) { page ->
            PhotoThumb(
                photo = photos[page],
                modifier = Modifier
                    .fillMaxWidth()
                    .height(230.dp),
                cornerRadius = 16.dp
            )
        }

        if (photos.size > 1) {
            GalleryArrow(
                isNext = false,
                onClick = {
                    if (pagerState.currentPage > 0) {
                        scope.launch { pagerState.animateScrollToPage(pagerState.currentPage - 1) }
                    }
                },
                modifier = Modifier.align(Alignment.CenterStart)
            )
            GalleryArrow(
                isNext = true,
                onClick = {
                    if (pagerState.currentPage < photos.size - 1) {
                        scope.launch { pagerState.animateScrollToPage(pagerState.currentPage + 1) }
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
}

/** Round side arrow of the trip gallery. */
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
        val trip = SampleData.trips.first()
        TripDetailScreen(
            trip = trip,
            author = SampleData.users.find { it.id == trip.authorId },
            onBack = {},
            onAuthorClick = {}
        )
    }
}
