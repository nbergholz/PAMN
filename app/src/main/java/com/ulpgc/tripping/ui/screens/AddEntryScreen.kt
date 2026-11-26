package com.ulpgc.tripping.ui.screens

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
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Place
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Terrain
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.graphics.toColorInt
import com.ulpgc.tripping.R
import com.ulpgc.tripping.data.PreviewData
import com.ulpgc.tripping.data.model.GeoBounds
import com.ulpgc.tripping.data.model.PlaceKind
import com.ulpgc.tripping.data.model.Trip
import com.ulpgc.tripping.data.model.TripPhoto
import com.ulpgc.tripping.data.model.TripPlace
import com.ulpgc.tripping.data.remote.AndroidCurrentLocation
import com.ulpgc.tripping.data.remote.PlaceResult
import com.ulpgc.tripping.data.remote.hasLocationPermission
import com.ulpgc.tripping.ui.components.ConfirmDialog
import com.ulpgc.tripping.ui.components.MapAttribution
import com.ulpgc.tripping.ui.components.PhotoThumb
import com.ulpgc.tripping.ui.components.addUserLocationLayer
import com.ulpgc.tripping.ui.components.rememberTripMapView
import com.ulpgc.tripping.ui.components.showUserLocation
import com.ulpgc.tripping.ui.theme.Navy
import com.ulpgc.tripping.ui.theme.PAMNTheme
import com.ulpgc.tripping.ui.theme.PinPalette
import kotlinx.coroutines.delay
import org.maplibre.android.camera.CameraUpdateFactory
import org.maplibre.android.geometry.LatLng
import org.maplibre.android.maps.MapLibreMap
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/** Names of the colors of [PinPalette], in the same order (for TalkBack). */
private val pinColorNames = listOf(
    R.string.pin_color_orange, R.string.pin_color_steel_blue, R.string.pin_color_maroon,
    R.string.pin_color_green, R.string.pin_color_purple, R.string.pin_color_teal,
    R.string.pin_color_indigo, R.string.pin_color_navy
)

/**
 * Dates are stored as "dd/MM/yyyy", like the rest of the app.
 *
 * The UTC zone is only for talking with `DatePickerState`, which hands
 * its selection back as UTC midnight millis; use [todayLabel] to
 * format "now".
 */
private fun dateFormat() = SimpleDateFormat("dd/MM/yyyy", Locale.US).apply {
    timeZone = TimeZone.getTimeZone("UTC")
}

/**
 * Today's date in the **local** calendar of the user: the default of a
 * new stop (point 38). Formatting "now" with the UTC [dateFormat]
 * shows yesterday or tomorrow — between local midnight and 02:00
 * (UTC+1 / UTC+2) the UTC day is still the previous one, and in UTC-x
 * zones the afternoon of today is already tomorrow in UTC.
 */
internal fun todayLabel(at: Date = Date()): String =
    SimpleDateFormat("dd/MM/yyyy", Locale.US).format(at)

private fun Color.toHex(): String = String.format("#%06X", toArgb() and 0xFFFFFF)

/** Label shown for regions and countries ("Region"), null for towns and spots. */
internal val PlaceKind.label: String?
    @Composable get() = when (this) {
        PlaceKind.LOCALITY -> null
        PlaceKind.REGION -> stringResource(R.string.place_kind_region)
        PlaceKind.COUNTRY -> stringResource(R.string.place_kind_country)
    }

/** "Whole region" / "Whole country", null for towns and spots. */
internal val PlaceKind.wholeLabel: String?
    @Composable get() = when (this) {
        PlaceKind.LOCALITY -> null
        PlaceKind.REGION -> stringResource(R.string.place_whole_region)
        PlaceKind.COUNTRY -> stringResource(R.string.place_whole_country)
    }

internal val PlaceKind.icon: ImageVector
    get() = when (this) {
        PlaceKind.LOCALITY -> Icons.Filled.Place
        PlaceKind.REGION -> Icons.Filled.Terrain
        PlaceKind.COUNTRY -> Icons.Filled.Public
    }

/** What the location picker hands back to the form. */
private data class PickedLocation(
    val latitude: Double,
    val longitude: Double,
    /** Name of a search result, or null to look it up from the coordinates. */
    val name: String?,
    val kind: PlaceKind = PlaceKind.LOCALITY,
    val bounds: GeoBounds? = null
)

/**
 * Add Trip / Entry menu (docs/plan.md 5.4), opened from the "+" button, from
 * "Add location to this trip" and after a long press on the map.
 *
 * - Mode: "New trip" (name and pin color) or "Existing trip".
 * - Location: searched by text (towns, regions or whole countries) or
 *   picked on a map; the name is suggested and can be edited.
 * - The stop itself: date, a description (the main text of a place) and
 *   photos, each with an optional caption of its own.
 *
 * Saving hands the stop to the ViewModel, which stores its photos as
 * blobs and writes the trip to Firestore.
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
    searchPlaces: suspend (query: String, biasLatitude: Double?, biasLongitude: Double?) -> List<PlaceResult>,
    onBack: () -> Unit,
    onCreateTrip: (name: String, pinColorHex: String, place: TripPlace) -> Unit,
    onAddToTrip: (tripId: String, place: TripPlace) -> Unit,
    modifier: Modifier = Modifier
) {
    // The mode comes from the intent (initialTripId) and never from the
    // trip list: right after a restart that list is still empty, and
    // deriving the mode from it would turn "add a stop to this trip" into
    // "new trip" (point 25). A trip that no longer exists is caught by
    // the `missing` check below, which simply asks the user to choose one.
    var isNewTrip by rememberSaveable {
        mutableStateOf(initialTripId == null)
    }
    var selectedTripId by rememberSaveable {
        mutableStateOf(initialTripId ?: trips.firstOrNull()?.id)
    }
    var tripName by rememberSaveable { mutableStateOf("") }
    var pinColorIndex by rememberSaveable { mutableIntStateOf(0) }

    var latitude by rememberSaveable { mutableStateOf(initialLatitude) }
    var longitude by rememberSaveable { mutableStateOf(initialLongitude) }
    var placeName by rememberSaveable { mutableStateOf(initialPlaceName.orEmpty()) }
    var placeKind by rememberSaveable { mutableStateOf(PlaceKind.LOCALITY) }
    // Saved like the rest of the draft: losing it on a rotation would
    // strip the area of the region / country picked for the stop.
    var placeBounds by rememberSaveable { mutableStateOf<GeoBounds?>(null) }
    // Once the user types a name, picking another spot keeps it.
    var isPlaceNameEdited by rememberSaveable { mutableStateOf(false) }
    // True when the name of the current spot still has to be looked up
    // (a long press usually brings the name along already).
    var isLookupPending by rememberSaveable {
        mutableStateOf(initialLatitude != null && initialPlaceName == null)
    }
    var isLookingUp by remember { mutableStateOf(false) }

    // The default is the local day of the user, never the UTC day
    // (point 38): around midnight or in UTC-x zones the UTC date of
    // "now" can be yesterday or tomorrow.
    var date by rememberSaveable { mutableStateOf(todayLabel()) }
    var description by rememberSaveable { mutableStateOf("") }
    // The chosen photos are part of the draft: without this, rotating the
    // phone (or the system killing the app behind the photo picker) would
    // wipe every photo already selected (point 25).
    var photos by rememberSaveable { mutableStateOf(emptyList<TripPhoto>()) }

    // Saveable: rotating the device must not close the picker (Phase 3).
    var showLocationPicker by rememberSaveable { mutableStateOf(false) }
    var showDatePicker by remember { mutableStateOf(false) }

    // A double tap on Save must not create the trip or the stop twice.
    // Saving navigates away at once, so the flag only has to outlive the
    // first tap.
    var saving by remember { mutableStateOf(false) }

    // Destructive actions behind a confirmation (point 32): discarding
    // the whole form and removing a chosen photo, same as EditTrip.
    var confirmDiscard by remember { mutableStateOf(false) }
    var confirmRemovePhotoIndex by remember { mutableIntStateOf(-1) }

    // True when the form holds something the user would lose. An empty
    // form discards straight away, so Back never gets in the way.
    val formHasContent = tripName.isNotBlank() ||
        description.isNotBlank() ||
        photos.isNotEmpty() ||
        placeName != initialPlaceName.orEmpty() ||
        latitude != initialLatitude ||
        longitude != initialLongitude ||
        date != todayLabel()

    // Suggests a name for a spot picked on the map (reverse geocoding).
    LaunchedEffect(isLookupPending, latitude, longitude) {
        val lat = latitude
        val lon = longitude
        if (!isLookupPending || lat == null || lon == null) return@LaunchedEffect
        if (isPlaceNameEdited) {
            isLookupPending = false
            return@LaunchedEffect
        }
        isLookingUp = true
        try {
            lookUpPlaceName(lat, lon)?.let { placeName = it }
            // Cleared only now: isLookupPending is a key of this effect, so
            // changing it before the lookup would cancel the request.
            isLookupPending = false
        } finally {
            // Also runs when a new spot cancels the lookup.
            isLookingUp = false
        }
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
        if (isNewTrip && tripName.isBlank()) add(R.string.missing_trip_name)
        // The trip has to exist *right now*: right after a restart the
        // list may still be empty (loading), and the id may point to a
        // trip deleted from another device.
        if (!isNewTrip && trips.none { it.id == selectedTripId }) add(R.string.missing_trip)
        if (latitude == null) add(R.string.missing_location)
        if (placeName.isBlank()) add(R.string.missing_place_name)
    }
    val canSave = missing.isEmpty()

    fun save() {
        if (saving) return
        saving = true
        val place = TripPlace(
            name = placeName.trim(),
            date = date,
            description = description.trim(),
            photos = photos.map { it.copy(description = it.description.trim()) },
            latitude = latitude,
            longitude = longitude,
            kind = placeKind,
            bounds = placeBounds
        )
        val tripId = selectedTripId
        if (isNewTrip) {
            onCreateTrip(tripName, PinPalette[pinColorIndex].toHex(), place)
        } else if (tripId != null) {
            onAddToTrip(tripId, place)
        }
    }

    // SCROLL + IME: the form scrolls below the top bar and imePadding
    // shrinks it when the keyboard opens, so the focused field and the
    // Save button stay reachable (point 41). The Save button of the top
    // bar is always visible above the keyboard.
    // TalkBack announces the pane title when this screen opens (WCAG 2.4.2).
    val screenTitle = stringResource(if (isNewTrip) R.string.add_entry_title_new else R.string.add_entry_title_stop)
    Column(modifier = modifier.fillMaxSize().imePadding().semantics { paneTitle = screenTitle }) {
        // Top bar: discard on the left, save on the right.
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = {
                // Asks before dropping a filled form (point 32); an
                // empty one goes back right away.
                if (formHasContent) confirmDiscard = true else onBack()
            }) {
                Icon(imageVector = Icons.Filled.Close, contentDescription = stringResource(R.string.cd_discard))
            }
            Text(
                text = stringResource(if (isNewTrip) R.string.add_entry_title_new else R.string.add_entry_title_stop),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.weight(1f).semantics { heading() }
            )
            TextButton(onClick = ::save, enabled = canSave) {
                Text(stringResource(R.string.action_save))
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
            // Step 1: new or existing trip. The switch is shown whenever
            // there is something to switch to: with no trips at all the
            // only mode is "New trip", but "Existing trip" must stay
            // reachable even while the list is loading or when the trip
            // was deleted on another device.
            if (trips.isNotEmpty() || !isNewTrip) {
                SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                    SegmentedButton(
                        selected = isNewTrip,
                        onClick = { isNewTrip = true },
                        shape = SegmentedButtonDefaults.itemShape(index = 0, count = 2)
                    ) { Text(stringResource(R.string.add_entry_new_trip)) }
                    SegmentedButton(
                        selected = !isNewTrip,
                        onClick = { isNewTrip = false },
                        shape = SegmentedButtonDefaults.itemShape(index = 1, count = 2)
                    ) { Text(stringResource(R.string.add_entry_existing_trip)) }
                }
            }

            if (isNewTrip) {
                OutlinedTextField(
                    value = tripName,
                    onValueChange = { tripName = it },
                    label = { Text(stringResource(R.string.field_trip_name)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                SectionTitle(stringResource(R.string.add_entry_pin_color))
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
            SectionTitle(stringResource(R.string.add_entry_location))
            val lat = latitude
            val lon = longitude
            if (lat == null || lon == null) {
                OutlinedButton(
                    onClick = { showLocationPicker = true },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(imageVector = Icons.Filled.Search, contentDescription = null)
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(stringResource(R.string.add_entry_search_or_pick))
                }
            } else {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = placeKind.icon,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        // Whole regions / countries show their kind instead
                        // of the coordinates of their middle.
                        text = placeKind.wholeLabel ?: formatCoordinates(lat, lon),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.weight(1f)
                    )
                    TextButton(onClick = { showLocationPicker = true }) {
                        Text(stringResource(R.string.action_change))
                    }
                }
            }
            OutlinedTextField(
                value = placeName,
                onValueChange = {
                    placeName = it
                    isPlaceNameEdited = true
                },
                label = { Text(stringResource(R.string.field_place_name)) },
                placeholder = { Text(stringResource(R.string.field_place_name_placeholder)) },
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
                label = { Text(stringResource(R.string.field_date)) },
                trailingIcon = {
                    IconButton(onClick = { showDatePicker = true }) {
                        Icon(
                            imageVector = Icons.Filled.CalendarMonth,
                            contentDescription = stringResource(R.string.cd_choose_date)
                        )
                    }
                },
                modifier = Modifier.fillMaxWidth()
            )

            // The description of the place is the main text of a stop.
            OutlinedTextField(
                value = description,
                onValueChange = { description = it },
                label = { Text(stringResource(R.string.field_description)) },
                placeholder = { Text(stringResource(R.string.field_description_placeholder)) },
                minLines = 3,
                modifier = Modifier.fillMaxWidth()
            )

            SectionTitle(stringResource(R.string.add_entry_photos))
            photos.forEachIndexed { index, photo ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    PhotoThumb(
                        photo = photo,
                        modifier = Modifier.size(64.dp),
                        contentDescription = stringResource(
                            R.string.cd_photo_for_place,
                            index + 1,
                            placeName.ifBlank { stringResource(R.string.add_entry_this_stop) }
                        )
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    // Optional caption of this single photo.
                    OutlinedTextField(
                        value = photo.description,
                        onValueChange = { text ->
                            photos = photos.mapIndexed { i, p ->
                                if (i == index) p.copy(description = text) else p
                            }
                        },
                        label = { Text(stringResource(R.string.field_caption)) },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    IconButton(onClick = { confirmRemovePhotoIndex = index }) {
                        Icon(
                            imageVector = Icons.Filled.Close,
                            contentDescription = stringResource(R.string.cd_remove_photo, index + 1),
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
                Text(stringResource(R.string.add_entry_add_photos))
            }

            if (!canSave) {
                Text(
                    text = stringResource(
                        R.string.add_entry_missing,
                        missing.map { stringResource(it) }.joinToString(stringResource(R.string.missing_separator))
                    ),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Button(onClick = ::save, enabled = canSave, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.action_save))
            }
        }
    }

    if (showLocationPicker) {
        LocationPickerDialog(
            initialLatitude = latitude,
            initialLongitude = longitude,
            trips = trips,
            searchPlaces = searchPlaces,
            onConfirm = { picked ->
                latitude = picked.latitude
                longitude = picked.longitude
                placeKind = picked.kind
                placeBounds = picked.bounds
                if (picked.name != null) {
                    // A chosen search result names the place explicitly.
                    placeName = picked.name
                    isPlaceNameEdited = false
                } else {
                    isLookupPending = true
                }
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
                }) { Text(stringResource(R.string.action_ok)) }
            },
            dismissButton = {
                TextButton(onClick = { showDatePicker = false }) { Text(stringResource(R.string.action_cancel)) }
            }
        ) {
            DatePicker(state = pickerState)
        }
    }

    // Confirmations for the two destructive actions of this form
    // (point 32): dropping everything and removing a chosen photo.
    if (confirmDiscard) {
        ConfirmDialog(
            title = stringResource(R.string.confirm_discard_stop_title),
            message = stringResource(R.string.confirm_discard_stop_message),
            confirmLabel = stringResource(R.string.action_discard),
            onConfirm = {
                confirmDiscard = false
                onBack()
            },
            onDismiss = { confirmDiscard = false }
        )
    }

    if (confirmRemovePhotoIndex >= 0) {
        ConfirmDialog(
            title = stringResource(R.string.confirm_remove_photo_title),
            message = stringResource(R.string.confirm_remove_photo_entry_message),
            confirmLabel = stringResource(R.string.action_remove),
            onConfirm = {
                val index = confirmRemovePhotoIndex
                photos = photos.filterIndexed { i, _ -> i != index }
                confirmRemovePhotoIndex = -1
            },
            onDismiss = { confirmRemovePhotoIndex = -1 }
        )
    }
}

@Composable
private fun SectionTitle(text: String) {
    Text(
        text = text,
        modifier = Modifier.semantics { heading() },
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
            val colorDescription = stringResource(R.string.cd_pin_color, stringResource(pinColorNames[index]))
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .clickable { onSelect(index) }
                    .semantics {
                        role = Role.RadioButton
                        selected = isSelected
                        contentDescription = colorDescription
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
                text = selected?.name ?: stringResource(R.string.add_entry_choose_trip),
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
    val color = runCatching { Color(trip.pinColorHex.toColorInt()) }
        .getOrDefault(PinPalette.first())
    Box(
        modifier = Modifier
            .size(12.dp)
            .background(color, CircleShape)
    )
}

/**
 * Full-screen dialog to choose the location of an entry ("Search or pick
 * on map"):
 * - Search: type a town, region or country (Photon, after a short pause
 *   in typing). A town moves the map there so the spot can be refined; a
 *   region or country is chosen as a whole and the map frames its area.
 * - Map: move the map under the fixed pin in the middle and confirm.
 *
 * It opens on the entry's spot if it has one, else on the user's position
 * (permission already granted), else on all trip pins. The user's position
 * is marked with the same blue dot as on the main map.
 */
@Composable
private fun LocationPickerDialog(
    initialLatitude: Double?,
    initialLongitude: Double?,
    trips: List<Trip>,
    searchPlaces: suspend (query: String, biasLatitude: Double?, biasLongitude: Double?) -> List<PlaceResult>,
    onConfirm: (PickedLocation) -> Unit,
    onDismiss: () -> Unit
) {
    // Saveable so the search and the selection survive a rotation.
    var query by rememberSaveable { mutableStateOf("") }
    var results by remember { mutableStateOf(emptyList<PlaceResult>()) }
    var isSearching by remember { mutableStateOf(false) }
    // Last chosen result: names a town, or stands for a whole area.
    var chosen by rememberSaveable { mutableStateOf<PlaceResult?>(null) }
    val chosenArea = chosen?.takeIf { it.kind != PlaceKind.LOCALITY }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            // Read inside the Dialog: it has its own window and focus.
            val focusManager = LocalFocusManager.current
            val keyboard = LocalSoftwareKeyboardController.current
            val density = LocalDensity.current
            // Real window height: the fixed sizes below used to overflow it
            // in landscape (Phase 3, point 45).
            val windowHeight = with(density) {
                LocalWindowInfo.current.containerSize.height.toDp()
            }
            // Measured pixel size of the map itself: inside a dialog the
            // configuration can report a stale orientation, and padding
            // larger than the viewport makes MapLibre zoom out to the whole
            // world. This is the size the camera actually works with.
            var mapSize by remember { mutableStateOf(IntSize.Zero) }
            // Layout height: the measured map when it is available, else
            // the window height (fallback before the first measurement).
            val dialogHeight = mapSize.height.takeIf { it > 0 }
                ?.let { with(density) { it.toDp() } }
                ?: windowHeight
            var map by remember { mutableStateOf<MapLibreMap?>(null) }
            // True once the user moved the map with a finger: a position
            // that arrives late must not pull the camera away from there.
            var isMovedByUser by remember { mutableStateOf(false) }
            val mapView = rememberTripMapView { readyMap ->
                if (initialLatitude != null && initialLongitude != null) {
                    readyMap.moveCamera(
                        CameraUpdateFactory.newLatLngZoom(LatLng(initialLatitude, initialLongitude), 11.0)
                    )
                } else {
                    readyMap.showAllPins(trips, edge = with(density) { 48.dp.roundToPx() })
                }
                // Blue dot of the user's position, like on the main map.
                readyMap.style?.addUserLocationLayer()
                readyMap.addOnCameraMoveStartedListener { reason ->
                    if (reason == MapLibreMap.OnCameraMoveStartedListener.REASON_API_GESTURE) {
                        isMovedByUser = true
                    }
                }
                map = readyMap
            }

            // The user's position, read only with the location permission
            // already granted (it is never asked for here) and location
            // turned on. It always gets the blue dot. Without a spot yet, the
            // picker also moves there instead of the pins / world view. The
            // last known position is instant, a first fix can take a few
            // seconds: if the user moved the map or chose a search result
            // meanwhile, the camera stays where it is.
            val context = LocalContext.current
            LaunchedEffect(map) {
                val readyMap = map ?: return@LaunchedEffect
                if (!hasLocationPermission(context)) return@LaunchedEffect
                val position = AndroidCurrentLocation(context).current() ?: return@LaunchedEffect
                val at = LatLng(position.latitude, position.longitude)
                readyMap.showUserLocation(at)
                val hasSpot = initialLatitude != null && initialLongitude != null
                if (hasSpot || isMovedByUser || chosen != null) return@LaunchedEffect
                readyMap.animateCamera(CameraUpdateFactory.newLatLngZoom(at, USER_LOCATION_ZOOM))
            }

            // Search as you type, but only after a pause of 350 ms: every
            // new letter cancels the previous wait, so few requests are sent.
            LaunchedEffect(query) {
                val text = query.trim()
                if (text.length < 3 || text == chosen?.name) {
                    results = emptyList()
                    return@LaunchedEffect
                }
                delay(350)
                isSearching = true
                val center = map?.cameraPosition?.target
                results = searchPlaces(text, center?.latitude, center?.longitude)
                isSearching = false
            }

            fun choose(result: PlaceResult) {
                // Hides the keyboard so the map and the confirm button show.
                keyboard?.hide()
                focusManager.clearFocus()
                chosen = result
                query = result.name
                results = emptyList()
            }

            // Moves the map to a chosen result. The short wait lets the
            // keyboard close first. A whole country is framed between the
            // search bar on top and the buttons at the bottom. Keyed on the
            // map too, so a country picked before the style finished
            // loading is framed as soon as it is ready.
            LaunchedEffect(chosen, map) {
                val result = chosen ?: return@LaunchedEffect
                val readyMap = map ?: return@LaunchedEffect
                delay(300)
                val areaBounds = result.bounds?.toLatLngBounds()
                val update = if (areaBounds != null) {
                    // Insets measured on the real map (Phase 3, point 45):
                    // together they may never cover more than 60% of it, or
                    // MapLibre clamps the zoom out and shows the whole world.
                    val topInset = with(density) { 120.dp.roundToPx() }
                    val bottomInset = with(density) { 200.dp.roundToPx() }
                    val sideInset = with(density) { 24.dp.roundToPx() }
                    // Read here, after the keyboard has closed and the
                    // window settled, so it is not a stale measurement.
                    val heightPx = mapSize.height.takeIf { it > 0 }
                        ?: with(density) { windowHeight.roundToPx() }
                    val roomPx = (heightPx * 0.6f).toInt()
                    val overlaysPx = topInset + bottomInset
                    val scale =
                        if (overlaysPx > roomPx) roomPx.toFloat() / overlaysPx else 1f
                    CameraUpdateFactory.newLatLngBounds(
                        areaBounds,
                        (sideInset * scale).toInt(),
                        (topInset * scale).toInt(),
                        (sideInset * scale).toInt(),
                        (bottomInset * scale).toInt()
                    )
                } else {
                    CameraUpdateFactory.newLatLngZoom(LatLng(result.latitude, result.longitude), 13.0)
                }
                readyMap.animateCamera(update, 800)
            }

            Box(modifier = Modifier.fillMaxSize()) {
                val mapDescription = stringResource(R.string.cd_location_map)
                AndroidView(
                    factory = { mapView },
                    modifier = Modifier
                        .fillMaxSize()
                        .onSizeChanged { mapSize = it }
                        .semantics { contentDescription = mapDescription }
                )

                // Fixed pin in the middle: its tip marks the chosen spot. A
                // whole region or country needs no exact spot, so it hides.
                if (chosenArea == null) {
                    Icon(
                        imageVector = Icons.Filled.Place,
                        contentDescription = null,
                        tint = Navy,
                        modifier = Modifier
                            .align(Alignment.Center)
                            .size(48.dp)
                            .offset(y = (-20).dp)
                    )
                }

                // Top: search field and its results.
                Surface(
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    shadowElevation = 4.dp,
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(horizontal = 8.dp, vertical = 8.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            IconButton(onClick = onDismiss) {
                                Icon(imageVector = Icons.Filled.Close, contentDescription = stringResource(R.string.action_cancel))
                            }
                            OutlinedTextField(
                                value = query,
                                onValueChange = {
                                    query = it
                                    chosen = null
                                },
                                placeholder = { Text(stringResource(R.string.location_search_placeholder)) },
                                leadingIcon = {
                                    Icon(imageVector = Icons.Filled.Search, contentDescription = null)
                                },
                                trailingIcon = {
                                    when {
                                        isSearching -> CircularProgressIndicator(
                                            modifier = Modifier.size(20.dp),
                                            strokeWidth = 2.dp
                                        )
                                        query.isNotEmpty() -> IconButton(onClick = {
                                            query = ""
                                            chosen = null
                                        }) {
                                            Icon(
                                                imageVector = Icons.Filled.Close,
                                                contentDescription = stringResource(R.string.cd_clear_search)
                                            )
                                        }
                                    }
                                },
                                singleLine = true,
                                colors = OutlinedTextFieldDefaults.colors(
                                    focusedContainerColor = MaterialTheme.colorScheme.background,
                                    unfocusedContainerColor = MaterialTheme.colorScheme.background
                                ),
                                modifier = Modifier.weight(1f)
                            )
                        }
                        if (results.isNotEmpty()) {
                            LazyColumn(modifier = Modifier.heightIn(max = minOf(320.dp, dialogHeight * 0.35f))) {
                                items(results) { result ->
                                    SearchResultRow(result = result, onClick = { choose(result) })
                                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                                }
                            }
                        } else if (!isSearching && query.trim().length >= 3 && chosen == null) {
                            Text(
                                text = stringResource(R.string.location_no_results),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(start = 56.dp, top = 8.dp, bottom = 4.dp)
                            )
                        }
                    }
                }

                // Bottom: what will be chosen, and the confirm button.
                Column(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .padding(16.dp)
                ) {
                    MapAttribution()
                    if (chosenArea != null) {
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceVariant,
                            shape = MaterialTheme.shapes.medium,
                            shadowElevation = 2.dp,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(bottom = 8.dp)
                        ) {
                            Row(
                                modifier = Modifier.padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = chosenArea.kind.icon,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = stringResource(R.string.place_whole_named, chosenArea.kind.wholeLabel.orEmpty(), chosenArea.name),
                                    style = MaterialTheme.typography.bodyLarge,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }
                        }
                    }
                    Button(
                        onClick = {
                            val area = chosenArea
                            if (area != null) {
                                onConfirm(
                                    PickedLocation(area.latitude, area.longitude, area.name, area.kind, area.bounds)
                                )
                            } else {
                                // A town keeps its name even if the spot was refined.
                                val center = map?.cameraPosition?.target ?: return@Button
                                onConfirm(PickedLocation(center.latitude, center.longitude, chosen?.name))
                            }
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            if (chosenArea != null) stringResource(R.string.location_use_named, chosenArea.name)
                            else stringResource(R.string.location_use_this)
                        )
                    }
                }
            }
        }
    }
}

/** One search hit: icon of its kind, name, and where it is. */
@Composable
private fun SearchResultRow(result: PlaceResult, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = result.kind.icon,
            contentDescription = result.kind.label,
            tint = MaterialTheme.colorScheme.primary
        )
        Spacer(modifier = Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = result.name,
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurface
            )
            val details = listOfNotNull(result.kind.label, result.description.ifBlank { null })
            if (details.isNotEmpty()) {
                Text(
                    text = details.joinToString(" · "),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Preview(showBackground = true, backgroundColor = 0xFFF5EFDF)
@Composable
private fun AddEntryScreenPreview() {
    PAMNTheme {
        AddEntryScreen(
            trips = PreviewData.trips.take(2),
            initialTripId = null,
            initialLatitude = 28.1235,
            initialLongitude = -15.4363,
            initialPlaceName = "Las Palmas GC",
            lookUpPlaceName = { _, _ -> null },
            searchPlaces = { _, _, _ -> emptyList() },
            onBack = {},
            onCreateTrip = { _, _, _ -> },
            onAddToTrip = { _, _ -> }
        )
    }
}
