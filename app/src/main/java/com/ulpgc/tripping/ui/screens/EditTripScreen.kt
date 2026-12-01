package com.ulpgc.tripping.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Place
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.ulpgc.tripping.R
import com.ulpgc.tripping.data.PreviewData
import com.ulpgc.tripping.data.model.Trip
import com.ulpgc.tripping.data.model.TripPhoto
import com.ulpgc.tripping.data.model.TripPlace
import com.ulpgc.tripping.ui.components.ConfirmDialog
import com.ulpgc.tripping.ui.components.PhotoThumb
import com.ulpgc.tripping.ui.theme.PAMNTheme

/**
 * Editor of a trip, opened from the pencil icon next to each trip of your
 * own profile.
 *
 * Everything is edited against a local copy of the trip: nothing changes
 * until *Save changes* is tapped (going back discards the edits). The
 * description belongs to each photo, edited with a text field next to
 * its thumbnail. Every destructive action — delete trip, remove place,
 * remove photo — asks for confirmation with a dialog first.
 */
@Composable
fun EditTripScreen(
    trip: Trip,
    onBack: () -> Unit,
    onSave: (name: String, places: List<TripPlace>) -> Unit,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier
) {
    // The draft of the editor is saved in the Bundle of rememberSaveable,
    // so rotating the phone or a restart of the process keeps every edit
    // of the stops (point 25). TripPlace is Serializable for that reason.
    var name by rememberSaveable(trip.id) { mutableStateOf(trip.name) }
    var places by rememberSaveable(trip.id) { mutableStateOf(trip.places) }
    // The stop the open photo picker will write into: it has to survive
    // too, otherwise the picked photo is dropped when coming back.
    var pendingPlaceIndex by rememberSaveable { mutableIntStateOf(-1) }
    // A confirmation dialog itself is transient: rotating closes it (the
    // user just taps the action again), nothing is lost with it.
    var confirmAction by remember { mutableStateOf<ConfirmAction?>(null) }

    val photoPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        val placeIndex = pendingPlaceIndex
        if (uri != null && placeIndex >= 0) {
            val photo = TripPhoto(
                id = "ed_${System.currentTimeMillis()}",
                url = uri.toString()
            )
            places = places.mapIndexed { index, place ->
                if (index == placeIndex) place.copy(photos = place.photos + photo) else place
            }
        }
        pendingPlaceIndex = -1
    }

    // SCROLL + IME: the editor scrolls on its own and imePadding shrinks
    // it when the keyboard opens, so the focused field and the buttons
    // below it (Save, Delete) stay reachable (point 41).
    // TalkBack announces the pane title when this screen opens (WCAG 2.4.2).
    val screenTitle = stringResource(R.string.edit_trip_title)
    Column(modifier = modifier.fillMaxSize().imePadding().semantics { paneTitle = screenTitle }) {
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
                    contentDescription = stringResource(R.string.action_back)
                )
            }
            Text(
                text = stringResource(R.string.edit_trip_title),
                modifier = Modifier.semantics { heading() },
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface
            )
        }

        // SCROLL: the trip editor (name field, one card per place with
        // its date and photos, and the add-place button) is this Column
        // with verticalScroll, so the whole form scrolls when the keyboard
        // or a long trip pushes content off the screen.
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // Name of the trip.
            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                label = { Text(stringResource(R.string.field_trip_name)) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )

            // Stops of the trip, each one with its own photos. The
            // description of every photo is edited next to its thumbnail.
            Text(
                text = stringResource(R.string.edit_trip_places),
                modifier = Modifier.semantics { heading() },
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface
            )
            places.forEachIndexed { index, place ->
                EditPlaceCard(
                    place = place,
                    placeIndex = index,
                    onNameChange = { newName ->
                        places = places.mapIndexed { i, p ->
                            if (i == index) p.copy(name = newName) else p
                        }
                    },
                    onDateChange = { newDate ->
                        places = places.mapIndexed { i, p ->
                            if (i == index) p.copy(date = newDate) else p
                        }
                    },
                    onDescriptionChange = { newDescription ->
                        places = places.mapIndexed { i, p ->
                            if (i == index) p.copy(description = newDescription) else p
                        }
                    },
                    onRemoveClick = {
                        confirmAction = ConfirmAction.RemovePlace(index, place.name)
                    },
                    onAddPhotoClick = {
                        pendingPlaceIndex = index
                        photoPicker.launch(
                            PickVisualMediaRequest(
                                ActivityResultContracts.PickVisualMedia.ImageOnly
                            )
                        )
                    },
                    onPhotoDescriptionChange = { photoIndex, newDescription ->
                        places = places.mapIndexed { i, p ->
                            if (i != index) {
                                p
                            } else {
                                p.copy(
                                    photos = p.photos.mapIndexed { j, photo ->
                                        if (j == photoIndex) {
                                            photo.copy(description = newDescription)
                                        } else {
                                            photo
                                        }
                                    }
                                )
                            }
                        }
                    },
                    onRemovePhotoClick = { photoIndex ->
                        confirmAction = ConfirmAction.RemovePhoto(index, photoIndex, place.name)
                    }
                )
            }

            OutlinedButton(
                onClick = { places = places + TripPlace(name = "") },
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(
                    imageVector = Icons.Filled.Add,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(stringResource(R.string.edit_trip_add_place))
            }

            // Delete the whole trip (behind a confirmation dialog).
            Button(
                onClick = { confirmAction = ConfirmAction.DeleteTrip },
                modifier = Modifier.fillMaxWidth(),
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.error,
                    contentColor = MaterialTheme.colorScheme.onError
                )
            ) {
                Icon(
                    imageVector = Icons.Filled.Delete,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(stringResource(R.string.edit_trip_delete))
            }

            // Save the edits. Stops without a name are discarded, but
            // the user is told instead of losing them silently, and a
            // trip without any named stop cannot be saved (point 30).
            val namedStops = places.count { it.name.isNotBlank() }
            Button(
                onClick = {
                    onSave(
                        name.trim(),
                        places
                            .filter { it.name.isNotBlank() }
                            .map { it.copy(name = it.name.trim()) }
                    )
                },
                enabled = name.isNotBlank() && namedStops > 0,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(stringResource(R.string.action_save_changes))
            }
            if (namedStops == 0) {
                Text(
                    text = stringResource(R.string.edit_trip_needs_stop),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.padding(top = 8.dp)
                )
            } else if (places.size > namedStops) {
                Text(
                    text = stringResource(R.string.edit_trip_unnamed_removed),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 8.dp)
                )
            }

            Spacer(modifier = Modifier.size(16.dp))
        }
    }

    // Single dialog reused by every destructive action of this screen.
    confirmAction?.let { action ->
        val texts = action.texts()
        ConfirmDialog(
            title = texts.title,
            message = texts.message,
            confirmLabel = texts.confirmLabel,
            onConfirm = {
                when (action) {
                    is ConfirmAction.DeleteTrip -> onDelete()

                    is ConfirmAction.RemovePlace ->
                        places = places.filterIndexed { i, _ -> i != action.placeIndex }

                    is ConfirmAction.RemovePhoto ->
                        places = places.mapIndexed { i, place ->
                            if (i != action.placeIndex) {
                                place
                            } else {
                                place.copy(
                                    photos = place.photos.filterIndexed { j, _ ->
                                        j != action.photoIndex
                                    }
                                )
                            }
                        }
                }
                confirmAction = null
            },
            onDismiss = { confirmAction = null }
        )
    }
}

/**
 * Editor of one stop: name, date (trips can span several days) and the
 * description of the place and, below them, one row per photo with its
 * thumbnail, its optional caption and the remove button.
 */
@Composable
private fun EditPlaceCard(
    place: TripPlace,
    placeIndex: Int,
    onNameChange: (String) -> Unit,
    onDateChange: (String) -> Unit,
    onDescriptionChange: (String) -> Unit,
    onRemoveClick: () -> Unit,
    onAddPhotoClick: () -> Unit,
    onPhotoDescriptionChange: (Int, String) -> Unit,
    onRemovePhotoClick: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    Card(
        modifier = modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant
        )
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Filled.Place,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                    tint = MaterialTheme.colorScheme.primary
                )
                Spacer(modifier = Modifier.width(6.dp))
                OutlinedTextField(
                    value = place.name,
                    onValueChange = onNameChange,
                    label = { Text(stringResource(R.string.field_place)) },
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
                IconButton(onClick = onRemoveClick) {
                    Icon(
                        imageVector = Icons.Filled.Delete,
                        contentDescription = stringResource(R.string.cd_remove_place, placeIndex + 1),
                        tint = MaterialTheme.colorScheme.error
                    )
                }
            }

            // Every stop has its own date.
            OutlinedTextField(
                value = place.date,
                onValueChange = onDateChange,
                label = { Text(stringResource(R.string.field_date)) },
                placeholder = { Text(stringResource(R.string.field_date_placeholder)) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )

            // The description of the place is the main text of a stop.
            OutlinedTextField(
                value = place.description,
                onValueChange = onDescriptionChange,
                label = { Text(stringResource(R.string.field_description)) },
                placeholder = { Text(stringResource(R.string.field_description_placeholder)) },
                minLines = 2,
                modifier = Modifier.fillMaxWidth()
            )

            place.photos.forEachIndexed { photoIndex, photo ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    PhotoThumb(
                        photo = photo,
                        modifier = Modifier.size(64.dp),
                        cornerRadius = 10.dp,
                        contentDescription = stringResource(R.string.cd_photo_for_place, photoIndex + 1, place.name)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    // Optional caption of this single photo.
                    OutlinedTextField(
                        value = photo.description,
                        onValueChange = { onPhotoDescriptionChange(photoIndex, it) },
                        label = { Text(stringResource(R.string.field_caption)) },
                        placeholder = { Text(stringResource(R.string.field_caption_placeholder)) },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    IconButton(onClick = { onRemovePhotoClick(photoIndex) }) {
                        Icon(
                            imageVector = Icons.Filled.Close,
                            contentDescription = stringResource(R.string.cd_remove_photo_of_place, photoIndex + 1, placeIndex + 1),
                            tint = MaterialTheme.colorScheme.error
                        )
                    }
                }
            }

            OutlinedButton(onClick = onAddPhotoClick) {
                Icon(
                    imageVector = Icons.Filled.Add,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(stringResource(R.string.action_add_photo))
            }
        }
    }
}

/** Destructive actions of the editor, each one behind a confirmation. */
private sealed interface ConfirmAction {
    data object DeleteTrip : ConfirmAction
    data class RemovePlace(val placeIndex: Int, val placeName: String) : ConfirmAction
    data class RemovePhoto(
        val placeIndex: Int,
        val photoIndex: Int,
        val placeName: String
    ) : ConfirmAction
}

private data class ConfirmationTexts(
    val title: String,
    val message: String,
    val confirmLabel: String
)

@Composable
private fun ConfirmAction.texts(): ConfirmationTexts = when (this) {
    ConfirmAction.DeleteTrip -> ConfirmationTexts(
        title = stringResource(R.string.confirm_delete_trip_title),
        message = stringResource(R.string.confirm_delete_trip_message),
        confirmLabel = stringResource(R.string.action_delete)
    )

    is ConfirmAction.RemovePlace -> ConfirmationTexts(
        title = stringResource(R.string.confirm_remove_place_title),
        message = stringResource(R.string.confirm_remove_place_message, placeName),
        confirmLabel = stringResource(R.string.action_remove)
    )

    is ConfirmAction.RemovePhoto -> ConfirmationTexts(
        title = stringResource(R.string.confirm_remove_photo_title),
        message = stringResource(R.string.confirm_remove_photo_message, placeName),
        confirmLabel = stringResource(R.string.action_remove)
    )
}

@Preview(showBackground = true, backgroundColor = 0xFFF5EFDF)
@Composable
private fun EditTripScreenPreview() {
    PAMNTheme {
        EditTripScreen(
            trip = PreviewData.trips.first(),
            onBack = {},
            onSave = { _, _ -> },
            onDelete = {}
        )
    }
}
