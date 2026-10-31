package com.example.pamn.ui.screens

import android.content.res.Resources
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.drawable.BitmapDrawable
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Place
import androidx.compose.material3.BottomSheetScaffold
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Text
import androidx.compose.material3.rememberBottomSheetScaffoldState
import androidx.compose.material3.rememberStandardBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.pamn.data.SampleData
import com.example.pamn.data.model.MapSelection
import com.example.pamn.data.model.Trip
import com.example.pamn.data.model.TripPlace
import com.example.pamn.data.model.allPhotos
import com.example.pamn.data.model.hasLocation
import com.example.pamn.data.model.startDate
import com.example.pamn.ui.components.PhotoThumb
import com.example.pamn.ui.theme.Navy
import com.example.pamn.ui.theme.Orange
import com.example.pamn.ui.theme.PAMNTheme
import kotlinx.coroutines.launch
import org.osmdroid.config.Configuration
import org.osmdroid.events.MapEventsReceiver
import org.osmdroid.tileprovider.tilesource.TileSourceFactory
import org.osmdroid.util.BoundingBox
import org.osmdroid.util.GeoPoint
import org.osmdroid.views.CustomZoomButtonsController
import org.osmdroid.views.MapView
import org.osmdroid.views.overlay.MapEventsOverlay
import org.osmdroid.views.overlay.Marker
import java.io.File
import kotlin.math.max

/** Shown by the placeholders of the creation flow (PLAN.md 5.4). */
private const val COMING_SOON = "Adding trips and locations is coming soon."

/** Sent to the OpenStreetMap tile servers to identify the app. */
private const val OSM_USER_AGENT = "tripping-android/1.0 (PAMN student project)"

/**
 * Main page of the app (PLAN.md 5.3): an OpenStreetMap world map with a
 * pin for every stop of the logged-in user's trips, colored like its trip.
 *
 * - First tap on a pin: all pins of that trip grow and get a halo, the
 *   rest fade, and the trip overview sheet slides up.
 * - Tap on a pin of the highlighted trip: the camera centers on it and
 *   the sheet shows only that stop.
 * - Tap on an empty spot of the map or swipe the sheet away: deselects.
 *
 * The sheet is a standard (non-modal) bottom sheet so the map stays
 * tappable while it is open. The "+" button and "Add location" are still
 * placeholders until the creation flow exists.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MapScreen(
    trips: List<Trip>,
    selection: MapSelection,
    onPinClick: (tripId: String, placeIndex: Int) -> Unit,
    onMapClick: () -> Unit,
    onBackToTrip: (tripId: String) -> Unit,
    onOpenTrip: (tripId: String) -> Unit,
    modifier: Modifier = Modifier
) {
    val sheetState = rememberStandardBottomSheetState(
        initialValue = SheetValue.Hidden,
        skipHiddenState = false
    )
    val scaffoldState = rememberBottomSheetScaffoldState(bottomSheetState = sheetState)
    val scope = rememberCoroutineScope()
    val showComingSoon: () -> Unit = {
        scope.launch { scaffoldState.snackbarHostState.showSnackbar(COMING_SOON) }
    }

    // Keeps the last selection so the sheet does not go blank while it
    // slides away after a deselect.
    var sheetSelection by remember { mutableStateOf(selection) }
    LaunchedEffect(selection) {
        if (selection is MapSelection.None) {
            sheetState.hide()
        } else {
            sheetSelection = selection
            sheetState.partialExpand()
        }
    }

    // Swiping the sheet down hides it, which also clears the selection.
    val currentOnMapClick by rememberUpdatedState(onMapClick)
    LaunchedEffect(sheetState) {
        snapshotFlow { sheetState.currentValue }.collect { value ->
            if (value == SheetValue.Hidden) currentOnMapClick()
        }
    }

    BottomSheetScaffold(
        modifier = modifier,
        scaffoldState = scaffoldState,
        sheetPeekHeight = 280.dp,
        sheetContainerColor = MaterialTheme.colorScheme.surfaceVariant,
        sheetContent = {
            val trip = trips.find { it.id == sheetSelection.tripId }
            // key: every selection starts scrolled to the top.
            key(sheetSelection) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState())
                        .padding(start = 20.dp, end = 20.dp, bottom = 24.dp)
                ) {
                    val current = sheetSelection
                    val place = (current as? MapSelection.EntrySelected)
                        ?.let { trip?.places?.getOrNull(it.placeIndex) }
                    when {
                        trip == null -> Spacer(modifier = Modifier.height(1.dp))
                        place != null -> EntryDetailSheet(
                            trip = trip,
                            place = place,
                            onBackToTrip = { onBackToTrip(trip.id) },
                            onOpenTrip = { onOpenTrip(trip.id) }
                        )
                        else -> TripOverviewSheet(
                            trip = trip,
                            onStopClick = { index -> onPinClick(trip.id, index) },
                            onAddLocationClick = showComingSoon,
                            onOpenTrip = { onOpenTrip(trip.id) }
                        )
                    }
                }
            }
        }
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            OsmMap(
                trips = trips,
                selection = selection,
                onPinClick = onPinClick,
                onMapClick = onMapClick,
                modifier = Modifier.fillMaxSize()
            )

            // The OpenStreetMap license requires visible attribution.
            Text(
                text = "© OpenStreetMap contributors",
                style = MaterialTheme.typography.labelSmall,
                color = Navy,
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(8.dp)
                    .background(Color.White.copy(alpha = 0.85f), RoundedCornerShape(4.dp))
                    .padding(horizontal = 6.dp, vertical = 2.dp)
            )

            // "+" button: placeholder until the Add Trip / Entry menu exists.
            if (selection is MapSelection.None) {
                FloatingActionButton(
                    onClick = showComingSoon,
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary,
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(16.dp)
                ) {
                    Icon(imageVector = Icons.Filled.Add, contentDescription = "Add trip or location")
                }
            }
        }
    }
}

/**
 * The osmdroid [MapView] wrapped for Compose. Pins are rebuilt whenever the
 * trips or the selection change; their bitmaps are cached by color and
 * style so they are not redrawn on every recomposition (PLAN.md 6.3).
 */
@Composable
private fun OsmMap(
    trips: List<Trip>,
    selection: MapSelection,
    onPinClick: (tripId: String, placeIndex: Int) -> Unit,
    onMapClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val currentOnPinClick by rememberUpdatedState(onPinClick)
    val currentOnMapClick by rememberUpdatedState(onMapClick)
    val currentTrips by rememberUpdatedState(trips)
    val pinCache = remember { mutableMapOf<Pair<Int, PinStyle>, PinIcon>() }

    val mapView = remember {
        // The OSM tile usage policy requires a user agent that identifies
        // the app; template ids like "com.example.*" get blocked (HTTP 403).
        // The tile cache lives in the app's own cache folder, so no storage
        // permission is needed.
        Configuration.getInstance().apply {
            userAgentValue = OSM_USER_AGENT
            osmdroidBasePath = File(context.cacheDir, "osmdroid")
            osmdroidTileCache = File(osmdroidBasePath, "tiles")
        }
        MapView(context).apply {
            setTileSource(TileSourceFactory.MAPNIK)
            setMultiTouchControls(true)
            zoomController.setVisibility(CustomZoomButtonsController.Visibility.NEVER)
            minZoomLevel = 2.0
            isVerticalMapRepetitionEnabled = false
            setScrollableAreaLimitLatitude(
                MapView.getTileSystem().maxLatitude,
                MapView.getTileSystem().minLatitude,
                0
            )
            // Taps on an empty spot of the map clear the selection. This
            // overlay sits below the pins, so taps on a pin never reach it.
            overlays.add(
                MapEventsOverlay(object : MapEventsReceiver {
                    override fun singleTapConfirmedHelper(p: GeoPoint?): Boolean {
                        currentOnMapClick()
                        return true
                    }

                    override fun longPressHelper(p: GeoPoint?): Boolean = false
                })
            )
            // Frame every pin once the view knows its size.
            addOnFirstLayoutListener { _, _, _, _, _ -> showAllPins(currentTrips) }
        }
    }

    // The MapView must follow the lifecycle to load tiles and free memory.
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(lifecycle) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> mapView.onResume()
                Lifecycle.Event.ON_PAUSE -> mapView.onPause()
                else -> Unit
            }
        }
        lifecycle.addObserver(observer)
        onDispose {
            lifecycle.removeObserver(observer)
            mapView.onDetach()
        }
    }

    // Selecting a single stop moves the camera onto its pin.
    LaunchedEffect(selection) {
        if (selection is MapSelection.EntrySelected) {
            val place = trips.find { it.id == selection.tripId }
                ?.places?.getOrNull(selection.placeIndex)
            if (place != null && place.hasLocation) {
                mapView.controller.animateTo(
                    GeoPoint(place.latitude!!, place.longitude!!),
                    max(mapView.zoomLevelDouble, 9.0),
                    600L
                )
            }
        }
    }

    val pinCount = trips.sumOf { trip -> trip.places.count { it.hasLocation } }
    AndroidView(
        factory = { mapView },
        modifier = modifier.semantics {
            contentDescription = "Map with $pinCount pins of your trips"
        },
        update = { map ->
            map.overlays.removeAll { it is Marker }
            // Pins of the selected trip are added last so they draw on top.
            val ordered = trips.sortedBy { it.id == selection.tripId }
            ordered.forEach { trip ->
                val color = parsePinColor(trip.pinColorHex)
                trip.places.forEachIndexed { index, place ->
                    if (!place.hasLocation) return@forEachIndexed
                    val style = when {
                        selection is MapSelection.EntrySelected &&
                            selection.tripId == trip.id &&
                            selection.placeIndex == index -> PinStyle.Focused
                        selection.tripId == trip.id -> PinStyle.Highlighted
                        else -> PinStyle.Normal
                    }
                    val icon = pinCache.getOrPut(color to style) {
                        createPinIcon(context.resources, color, style)
                    }
                    map.overlays.add(
                        Marker(map).apply {
                            position = GeoPoint(place.latitude!!, place.longitude!!)
                            this.icon = icon.drawable
                            setAnchor(Marker.ANCHOR_CENTER, icon.anchorY)
                            title = place.name
                            setInfoWindow(null)
                            // Pins of the other trips fade while one is selected.
                            alpha = if (selection.tripId != null && selection.tripId != trip.id) 0.5f else 1f
                            setOnMarkerClickListener { _, _ ->
                                currentOnPinClick(trip.id, index)
                                true
                            }
                        }
                    )
                }
            }
            map.invalidate()
        }
    )
}

/** Moves the camera so every pin of [trips] is on screen. */
private fun MapView.showAllPins(trips: List<Trip>) {
    val points = trips.flatMap { trip ->
        trip.places.filter { it.hasLocation }.map { GeoPoint(it.latitude!!, it.longitude!!) }
    }
    when (points.size) {
        0 -> {
            controller.setZoom(3.0)
            controller.setCenter(GeoPoint(30.0, 0.0))
        }
        1 -> {
            controller.setZoom(10.0)
            controller.setCenter(points.first())
        }
        else -> {
            val padding = (48 * resources.displayMetrics.density).toInt()
            zoomToBoundingBox(BoundingBox.fromGeoPointsSafe(points), false, padding)
        }
    }
}

// --- Pins ---

/**
 * Look of a pin. Selection never relies on color alone (WCAG): highlighted
 * pins are larger with a halo, the focused one also gets a navy ring.
 */
private enum class PinStyle { Normal, Highlighted, Focused }

/** Pin bitmap plus the vertical anchor of its tip (0 = top, 1 = bottom). */
private class PinIcon(val drawable: BitmapDrawable, val anchorY: Float)

private fun parsePinColor(hex: String): Int =
    runCatching { android.graphics.Color.parseColor(hex) }.getOrDefault(Orange.toArgb())

/** Draws a teardrop pin: 36dp normally, 48dp with a halo when selected. */
private fun createPinIcon(resources: Resources, color: Int, style: PinStyle): PinIcon {
    val density = resources.displayMetrics.density
    val pinWidth = (if (style == PinStyle.Normal) 36f else 48f) * density
    val halo = if (style == PinStyle.Normal) 0f else 6f * density
    val ringWidth = (if (style == PinStyle.Focused) 4f else 2.5f) * density
    val pad = halo + ringWidth
    val width = (pinWidth + 2 * pad).toInt()
    val height = (pinWidth * 1.3f + 2 * pad).toInt()

    val radius = pinWidth / 2f
    val cx = width / 2f
    val cy = pad + radius
    val tipY = height - pad
    val shape = Path().apply {
        val head = Path().apply { addCircle(cx, cy, radius, Path.Direction.CW) }
        val tail = Path().apply {
            moveTo(cx - radius * 0.62f, cy + radius * 0.78f)
            lineTo(cx, tipY)
            lineTo(cx + radius * 0.62f, cy + radius * 0.78f)
            close()
        }
        op(head, tail, Path.Op.UNION)
    }

    val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bitmap)
    val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { strokeJoin = Paint.Join.ROUND }

    if (halo > 0f) {
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = 2 * pad
        paint.color = color
        paint.alpha = 90
        canvas.drawPath(shape, paint)
    }

    paint.style = Paint.Style.FILL
    paint.color = color
    canvas.drawPath(shape, paint)

    paint.style = Paint.Style.STROKE
    paint.strokeWidth = ringWidth
    paint.color = if (style == PinStyle.Focused) Navy.toArgb() else android.graphics.Color.WHITE
    canvas.drawPath(shape, paint)

    paint.style = Paint.Style.FILL
    paint.color = android.graphics.Color.WHITE
    canvas.drawCircle(cx, cy, radius * 0.36f, paint)

    return PinIcon(BitmapDrawable(resources, bitmap), tipY / height)
}

// --- Sheet content ---

/** Small dot in the color of the trip's pins. */
@Composable
private fun PinDot(trip: Trip, modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .size(12.dp)
            .background(Color(parsePinColor(trip.pinColorHex)), CircleShape)
    )
}

/** "12/03/2026 – 14/03/2026" for trips over several days. */
private val Trip.dateRange: String
    get() {
        val last = places.lastOrNull()?.date.orEmpty()
        return if (last.isBlank() || last == startDate) startDate else "$startDate – $last"
    }

/**
 * Trip overview after the first tap on a pin: name, dates, every photo of
 * the trip and the list of stops (tapping one opens its detail).
 */
@Composable
private fun TripOverviewSheet(
    trip: Trip,
    onStopClick: (placeIndex: Int) -> Unit,
    onAddLocationClick: () -> Unit,
    onOpenTrip: () -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            PinDot(trip)
            Spacer(modifier = Modifier.width(10.dp))
            Text(
                text = trip.name,
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface
            )
        }
        val stops = if (trip.places.size == 1) "1 stop" else "${trip.places.size} stops"
        Text(
            text = "${trip.dateRange} · $stops",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        val photos = trip.allPhotos
        if (photos.isNotEmpty()) {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(photos, key = { it.id }) { photo ->
                    PhotoThumb(photo = photo, modifier = Modifier.size(96.dp))
                }
            }
        }

        Text(
            text = "Stops",
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.primary
        )
        Column {
            trip.places.forEachIndexed { index, place ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .clickable { onStopClick(index) },
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Filled.Place,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = place.name,
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.weight(1f)
                    )
                    Text(
                        text = place.date,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Icon(
                        imageVector = Icons.Filled.ChevronRight,
                        contentDescription = "Show ${place.name}",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        OutlinedButton(onClick = onAddLocationClick, modifier = Modifier.fillMaxWidth()) {
            Icon(imageVector = Icons.Filled.Add, contentDescription = null)
            Spacer(modifier = Modifier.width(6.dp))
            Text("Add location to this trip")
        }
        Button(onClick = onOpenTrip, modifier = Modifier.fillMaxWidth()) {
            Text("Open trip")
        }
    }
}

/**
 * Detail of one stop after tapping a pin of the highlighted trip: its
 * name, date and only the photos (with their captions) taken there.
 */
@Composable
private fun EntryDetailSheet(
    trip: Trip,
    place: TripPlace,
    onBackToTrip: () -> Unit,
    onOpenTrip: () -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBackToTrip) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = "Back to ${trip.name}"
                )
            }
            PinDot(trip)
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = trip.name,
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = place.name,
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface
            )
            if (place.date.isNotBlank()) {
                Text(
                    text = place.date,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        if (place.photos.isEmpty()) {
            Text(
                text = "No photos at this stop yet.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        place.photos.forEach { photo ->
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                PhotoThumb(
                    photo = photo,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(180.dp)
                )
                if (photo.description.isNotBlank()) {
                    Text(
                        text = photo.description,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
            }
        }

        Button(onClick = onOpenTrip, modifier = Modifier.fillMaxWidth()) {
            Text("Open trip")
        }
    }
}

@Preview(showBackground = true, backgroundColor = 0xFFFFFCF4)
@Composable
private fun TripOverviewSheetPreview() {
    PAMNTheme {
        Box(modifier = Modifier.padding(20.dp)) {
            TripOverviewSheet(
                trip = SampleData.trips.first(),
                onStopClick = {},
                onAddLocationClick = {},
                onOpenTrip = {}
            )
        }
    }
}

@Preview(showBackground = true, backgroundColor = 0xFFFFFCF4)
@Composable
private fun EntryDetailSheetPreview() {
    val trip = SampleData.trips.first()
    PAMNTheme {
        Box(modifier = Modifier.padding(20.dp)) {
            EntryDetailSheet(
                trip = trip,
                place = trip.places.first(),
                onBackToTrip = {},
                onOpenTrip = {}
            )
        }
    }
}
