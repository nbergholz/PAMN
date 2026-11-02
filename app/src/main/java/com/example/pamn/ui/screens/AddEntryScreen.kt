package com.example.pamn.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Map
import androidx.compose.material.icons.filled.Place
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.pamn.data.SampleData
import com.example.pamn.data.model.Trip
import com.example.pamn.data.model.TripPhoto
import com.example.pamn.data.model.TripPlace
import com.example.pamn.ui.components.MapAttribution
import com.example.pamn.ui.components.PhotoThumb
import com.example.pamn.ui.components.rememberOsmMapView
import com.example.pamn.ui.theme.Navy
import com.example.pamn.ui.theme.PAMNTheme
import com.example.pamn.ui.theme.PinPalette
import org.osmdroid.util.GeoPoint
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/** Names of the colors of [PinPalette], in the same order (for TalkBack). */
private val pinColorNames = listOf(
    "Orange", "Steel blue", "Maroon", "Green", "Purple", "Teal", "Indigo", "Navy"
)

/** Dates are stored as "dd/MM/yyyy", like the rest of the app. */
private fun dateFormat() = SimpleDateFormat("dd/MM/yyyy", Locale.US).apply {
    timeZone = TimeZone.getTimeZone("UTC")
}

private fun Color.toHex(): String = String.format("#%06X", toArgb() and 0xFFFFFF)

/**
 * Add Trip / Entry menu (PLAN.md 5.4), opened from the "+" button, from
 * "Add location to this trip" and after a long press on the map.
 *
 * - Mode: "New trip" (name and pin color) or "Existing trip".
 * - Location: picked on a map; its name is suggested by reverse
 *   geocoding and can be edited.
 * - The stop itself: date, a description (the main text of a place) and
 *   photos, each with an optional caption of its own.
 *
 * Saving only updates the in-memory state for now; uploading the photos
 * and storing the entry in Firebase come with the backend.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AddEntryScreen(
    trips: List<Trip>,
    initialTripId: String?,
    initialLatitude: Double?,
    initialLongitude: Double?,
    initialPlaceName: String?,
    lookUpPlaceName: suspend (latitude: Double, longitude: Double) -> String?,
    onBack: () -> Unit,
    onCreateTrip: (name: String, pinColorHex: String, place: TripPlace) -> Unit,
    onAddToTrip: (tripId: String, place: TripPlace) -> Unit,
    modifier: Modifier = Modifier
) {
    var isNewTrip by rememberSaveable {
        mutableStateOf(initialTripId == null || trips.none { it.id == initialTripId })
    }
    var selectedTripId by rememberSaveable {
        mutableStateOf(initialTripId?.takeIf { id -> trips.any { it.id == id } } ?: trips.firstOrNull()?.id)
    }
    var tripName by rememberSaveable { mutableStateOf("") }
    var pinColorIndex by rememberSaveable { mutableIntStateOf(0) }

    var latitude by rememberSaveable { mutableStateOf(initialLatitude) }
    var longitude by rememberSaveable { mutableStateOf(initialLongitude) }
    var placeName by rememberSaveable { mutableStateOf(initialPlaceName.orEmpty()) }
    // Once the user types a name, picking another spot keeps it.
    var isPlaceNameEdited by rememberSaveable { mutableStateOf(false) }
    // The long press already looked the name up; no need to ask again.
    var skipNextLookup by rememberSaveable { mutableStateOf(initialPlaceName != null) }
    var isLookingUp by remember { mutableStateOf(false) }

    var date by rememberSaveable { mutableStateOf(dateFormat().format(Date())) }
    var description by rememberSaveable { mutableStateOf("") }
    var photos by remember { mutableStateOf(emptyList<TripPhoto>()) }

    var showLocationPicker by remember { mutableStateOf(false) }
    var showDatePicker by remember { mutableStateOf(false) }

    // Suggests a name for every newly picked spot (reverse geocoding).
    LaunchedEffect(latitude, longitude) {
        val lat = latitude
        val lon = longitude
        if (lat == null || lon == null) return@LaunchedEffect
        if (skipNextLookup) {
            skipNextLookup = false
            return@LaunchedEffect
        }
        if (isPlaceNameEdited) return@LaunchedEffect
        isLookingUp = true
        lookUpPlaceName(lat, lon)?.let { placeName = it }
        isLookingUp = false
    }

    val photoPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickMultipleVisualMedia(maxItems = 10)
    ) { uris ->
        val stamp = System.currentTimeMillis()
        photos = photos + uris.mapIndexed { i, uri ->
            TripPhoto(id = "new_${stamp}_$i", url = uri.toString())
        }
    }

    val missing = buildList {
        if (isNewTrip && tripName.isBlank()) add("name the trip")
        if (!isNewTrip && selectedTripId == null) add("choose a trip")
        if (latitude == null) add("pick a location")
        if (placeName.isBlank()) add("name the place")
    }
    val canSave = missing.isEmpty()

    fun save() {
        val place = TripPlace(
            name = placeName.trim(),
            date = date,
            description = description.trim(),
            photos = photos.map { it.copy(description = it.description.trim()) },
            latitude = latitude,
            longitude = longitude
        )
        val tripId = selectedTripId
        if (isNewTrip) {
            onCreateTrip(tripName, PinPalette[pinColorIndex].toHex(), place)
        } else if (tripId != null) {
            onAddToTrip(tripId, place)
        }
    }

    Column(modifier = modifier.fillMaxSize()) {
        // Top bar: discard on the left, save on the right.
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack) {
                Icon(imageVector = Icons.Filled.Close, contentDescription = "Discard")
            }
            Text(
                text = "New entry",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.weight(1f)
            )
            TextButton(onClick = ::save, enabled = canSave) {
                Text("Save")
            }
        }

        // SCROLL: the whole form scrolls below the top bar.
        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // Step 1: new or existing trip.
            if (trips.isNotEmpty()) {
                SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                    SegmentedButton(
                        selected = isNewTrip,
                        onClick = { isNewTrip = true },
                        shape = SegmentedButtonDefaults.itemShape(index = 0, count = 2)
                    ) { Text("New trip") }
                    SegmentedButton(
                        selected = !isNewTrip,
                        onClick = { isNewTrip = false },
                        shape = SegmentedButtonDefaults.itemShape(index = 1, count = 2)
                    ) { Text("Existing trip") }
                }
            }

            if (isNewTrip) {
                OutlinedTextField(
                    value = tripName,
                    onValueChange = { tripName = it },
                    label = { Text("Trip name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                SectionTitle("Pin color")
                PinColorPicker(
                    selectedIndex = pinColorIndex,
                    onSelect = { pinColorIndex = it }
                )
            } else {
                TripSelector(
                    trips = trips,
                    selectedTripId = selectedTripId,
                    onSelect = { selectedTripId = it }
                )
            }

            // Step 2: the stop.
            SectionTitle("Location")
            val lat = latitude
            val lon = longitude
            if (lat == null || lon == null) {
                OutlinedButton(
                    onClick = { showLocationPicker = true },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(imageVector = Icons.Filled.Map, contentDescription = null)
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Pick on map")
                }
            } else {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Filled.Place,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = formatCoordinates(lat, lon),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.weight(1f)
                    )
                    TextButton(onClick = { showLocationPicker = true }) {
                        Text("Change on map")
                    }
                }
            }
            OutlinedTextField(
                value = placeName,
                onValueChange = {
                    placeName = it
                    isPlaceNameEdited = true
                },
                label = { Text("Place name") },
                placeholder = { Text("e.g. Las Palmas GC") },
                singleLine = true,
                trailingIcon = {
                    if (isLookingUp) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(20.dp),
                            strokeWidth = 2.dp
                        )
                    }
                },
                modifier = Modifier.fillMaxWidth()
            )

            OutlinedTextField(
                value = date,
                onValueChange = {},
                readOnly = true,
                label = { Text("Date") },
                trailingIcon = {
                    IconButton(onClick = { showDatePicker = true }) {
                        Icon(
                            imageVector = Icons.Filled.CalendarMonth,
                            contentDescription = "Choose date"
                        )
                    }
                },
                modifier = Modifier.fillMaxWidth()
            )

            // The description of the place is the main text of a stop.
            OutlinedTextField(
                value = description,
                onValueChange = { description = it },
                label = { Text("Description") },
                placeholder = { Text("What happened here?") },
                minLines = 3,
                modifier = Modifier.fillMaxWidth()
            )

            SectionTitle("Photos")
            photos.forEachIndexed { index, photo ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    PhotoThumb(photo = photo, modifier = Modifier.size(64.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    // Optional caption of this single photo.
                    OutlinedTextField(
                        value = photo.description,
                        onValueChange = { text ->
                            photos = photos.mapIndexed { i, p ->
                                if (i == index) p.copy(description = text) else p
                            }
                        },
                        label = { Text("Caption (optional)") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    IconButton(onClick = { photos = photos.filterIndexed { i, _ -> i != index } }) {
                        Icon(
                            imageVector = Icons.Filled.Close,
                            contentDescription = "Remove photo ${index + 1}",
                            tint = MaterialTheme.colorScheme.error
                        )
                    }
                }
            }
            OutlinedButton(
                onClick = {
                    photoPicker.launch(
                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                    )
                },
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(imageVector = Icons.Filled.Add, contentDescription = null)
                Spacer(modifier = Modifier.width(6.dp))
                Text("Add photos")
            }

            if (!canSave) {
                Text(
                    text = "To save, " + missing.joinToString(", ") + ".",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Button(onClick = ::save, enabled = canSave, modifier = Modifier.fillMaxWidth()) {
                Text("Save")
            }
        }
    }

    if (showLocationPicker) {
        LocationPickerDialog(
            initialLatitude = latitude,
            initialLongitude = longitude,
            trips = trips,
            onConfirm = { newLat, newLon ->
                latitude = newLat
                longitude = newLon
                showLocationPicker = false
            },
            onDismiss = { showLocationPicker = false }
        )
    }

    if (showDatePicker) {
        val format = dateFormat()
        val pickerState = rememberDatePickerState(
            initialSelectedDateMillis = runCatching { format.parse(date)?.time }.getOrNull()
        )
        DatePickerDialog(
            onDismissRequest = { showDatePicker = false },
            confirmButton = {
                TextButton(onClick = {
                    pickerState.selectedDateMillis?.let { date = format.format(Date(it)) }
                    showDatePicker = false
                }) { Text("OK") }
            },
            dismissButton = {
                TextButton(onClick = { showDatePicker = false }) { Text("Cancel") }
            }
        ) {
            DatePicker(state = pickerState)
        }
    }
}

@Composable
private fun SectionTitle(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.titleSmall,
        fontWeight = FontWeight.Bold,
        color = MaterialTheme.colorScheme.onSurface
    )
}

/**
 * Row of the pin colors of [PinPalette]. The selected one shows a check
 * and a ring, so it does not rely on color alone.
 */
@Composable
private fun PinColorPicker(selectedIndex: Int, onSelect: (Int) -> Unit) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        PinPalette.forEachIndexed { index, color ->
            val isSelected = index == selectedIndex
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .clickable { onSelect(index) }
                    .semantics {
                        role = Role.RadioButton
                        selected = isSelected
                        contentDescription = "Pin color ${pinColorNames[index]}"
                    },
                contentAlignment = Alignment.Center
            ) {
                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .then(
                            if (isSelected) {
                                Modifier.border(3.dp, MaterialTheme.colorScheme.onSurface, CircleShape)
                            } else {
                                Modifier
                            }
                        )
                        .padding(4.dp)
                        .background(color, CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    if (isSelected) {
                        Icon(
                            imageVector = Icons.Filled.Check,
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
            }
        }
    }
}

/** Dropdown with the user's existing trips. */
@Composable
private fun TripSelector(
    trips: List<Trip>,
    selectedTripId: String?,
    onSelect: (String) -> Unit
) {
    var expanded by remember { mutableStateOf(false) }
    val selected = trips.find { it.id == selectedTripId }
    Box {
        OutlinedButton(onClick = { expanded = true }, modifier = Modifier.fillMaxWidth()) {
            selected?.let { TripColorDot(it) }
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = selected?.name ?: "Choose a trip",
                modifier = Modifier.weight(1f)
            )
            Icon(imageVector = Icons.Filled.ArrowDropDown, contentDescription = null)
        }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            trips.forEach { trip ->
                DropdownMenuItem(
                    text = { Text(trip.name) },
                    leadingIcon = { TripColorDot(trip) },
                    onClick = {
                        onSelect(trip.id)
                        expanded = false
                    }
                )
            }
        }
    }
}

@Composable
private fun TripColorDot(trip: Trip) {
    val color = runCatching { Color(android.graphics.Color.parseColor(trip.pinColorHex)) }
        .getOrDefault(PinPalette.first())
    Box(
        modifier = Modifier
            .size(12.dp)
            .background(color, CircleShape)
    )
}

/**
 * Full-screen map to choose the spot of an entry ("Pick on map"): the
 * user moves the map under the fixed pin in the middle and confirms.
 */
@Composable
private fun LocationPickerDialog(
    initialLatitude: Double?,
    initialLongitude: Double?,
    trips: List<Trip>,
    onConfirm: (latitude: Double, longitude: Double) -> Unit,
    onDismiss: () -> Unit
) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            val mapView = rememberOsmMapView {
                addOnFirstLayoutListener { _, _, _, _, _ ->
                    if (initialLatitude != null && initialLongitude != null) {
                        controller.setZoom(12.0)
                        controller.setCenter(GeoPoint(initialLatitude, initialLongitude))
                    } else {
                        showAllPins(trips)
                    }
                }
            }
            Box(modifier = Modifier.fillMaxSize()) {
                AndroidView(
                    factory = { mapView },
                    modifier = Modifier
                        .fillMaxSize()
                        .semantics { contentDescription = "Map to choose the location" }
                )

                // Fixed pin in the middle: its tip marks the chosen spot.
                Icon(
                    imageVector = Icons.Filled.Place,
                    contentDescription = null,
                    tint = Navy,
                    modifier = Modifier
                        .align(Alignment.Center)
                        .size(48.dp)
                        .offset(y = (-20).dp)
                )

                Surface(
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    shadowElevation = 4.dp,
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        IconButton(onClick = onDismiss) {
                            Icon(imageVector = Icons.Filled.Close, contentDescription = "Cancel")
                        }
                        Text(
                            text = "Move the map to place the pin",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }

                Column(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .padding(16.dp)
                ) {
                    MapAttribution()
                    Button(
                        onClick = {
                            val center = mapView.mapCenter
                            onConfirm(center.latitude, center.longitude)
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Use this location")
                    }
                }
            }
        }
    }
}

@Preview(showBackground = true, backgroundColor = 0xFFF5EFDF)
@Composable
private fun AddEntryScreenPreview() {
    PAMNTheme {
        AddEntryScreen(
            trips = SampleData.trips.take(2),
            initialTripId = null,
            initialLatitude = 28.1235,
            initialLongitude = -15.4363,
            initialPlaceName = "Las Palmas GC",
            lookUpPlaceName = { _, _ -> null },
            onBack = {},
            onCreateTrip = { _, _, _ -> },
            onAddToTrip = { _, _ -> }
        )
    }
}
