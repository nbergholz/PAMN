package com.ulpgc.tripping.ui.screens

import android.Manifest
import android.content.Context
import android.content.res.Resources
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Place
import androidx.compose.material.icons.outlined.Map
import androidx.compose.material3.BottomSheetScaffold
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberBottomSheetScaffoldState
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.app.ActivityCompat
import androidx.core.graphics.createBitmap
import androidx.core.graphics.toColorInt
import androidx.core.view.ViewCompat
import com.ulpgc.tripping.R
import com.ulpgc.tripping.data.PreviewData
import com.ulpgc.tripping.data.model.GeoBounds
import com.ulpgc.tripping.data.model.MapSelection
import com.ulpgc.tripping.data.model.PlaceKind
import com.ulpgc.tripping.data.model.Trip
import com.ulpgc.tripping.data.model.TripPlace
import com.ulpgc.tripping.data.model.allPhotos
import com.ulpgc.tripping.data.model.hasLocation
import com.ulpgc.tripping.data.model.startDate
import com.ulpgc.tripping.data.remote.AndroidCurrentLocation
import com.ulpgc.tripping.data.remote.hasLocationPermission
import com.ulpgc.tripping.ui.components.ConfirmDialog
import com.ulpgc.tripping.ui.components.MapAttribution
import com.ulpgc.tripping.ui.components.MapZoomControls
import com.ulpgc.tripping.ui.components.MyLocationButton
import com.ulpgc.tripping.ui.components.addUserLocationLayer
import com.ulpgc.tripping.ui.components.showUserLocation
import com.ulpgc.tripping.ui.components.findActivity
import com.ulpgc.tripping.ui.components.openAppSettings
import com.ulpgc.tripping.ui.components.PhotoThumb
import com.ulpgc.tripping.ui.components.RetainedTripMap
import com.ulpgc.tripping.ui.theme.Navy
import com.ulpgc.tripping.ui.theme.Orange
import com.ulpgc.tripping.ui.theme.PAMNTheme
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch
import org.maplibre.android.camera.CameraUpdateFactory
import org.maplibre.android.geometry.LatLng
import org.maplibre.android.geometry.LatLngBounds
import org.maplibre.android.maps.MapLibreMap
import org.maplibre.android.style.expressions.Expression
import org.maplibre.android.style.layers.CircleLayer
import org.maplibre.android.style.layers.PropertyFactory
import org.maplibre.android.style.layers.SymbolLayer
import org.maplibre.android.style.sources.GeoJsonOptions
import org.maplibre.android.style.sources.GeoJsonSource
import org.maplibre.geojson.Feature
import org.maplibre.geojson.FeatureCollection
import org.maplibre.geojson.Point
import java.util.Locale
import kotlin.math.hypot
import kotlin.math.max

/** "28.12350, -15.43630" for spots without a name yet. */
internal fun formatCoordinates(latitude: Double, longitude: Double): String =
    String.format(Locale.US, "%.5f, %.5f", latitude, longitude)

/**
 * Zoom the map opens at when the user's position is known: close enough to
 * recognise the street, far enough to still see the pins of nearby trips.
 * Shared with the location picker of the Add menu.
 */
internal const val USER_LOCATION_ZOOM = 12.0

/**
 * Main page of the app (docs/plan.md 5.3): a world map (MapLibre with
 * OpenFreeMap vector tiles, labels in English) with a
 * pin for every stop of the logged-in user's trips, colored like its trip.
 *
 * - First tap on a pin: all pins of that trip grow and get a halo, the
 *   rest fade, and the trip overview sheet slides up.
 * - Tap on a pin of the highlighted trip: the camera centers on it and
 *   the sheet shows only that stop.
 * - Pins close to each other are grouped into a bubble with their number;
 *   a tap on it zooms in until the group splits. The pins of the
 *   highlighted trip are never grouped.
 * - Long press on the map: drops a preview pin, looks up the name of the
 *   place and asks whether to add a new entry there.
 * - Tap on an empty spot of the map, swipe the sheet away or press the
 *   system back button: deselects (back only leaves the screen once
 *   nothing is selected).
 * - "+" button: opens the Add Trip / Entry menu.
 * - "My location" button (above the zoom buttons): centers the map on the
 *   user, asking for the location permission first with a short reason.
 *
 * When [showNoTripsHint] is true (the own trips are loaded and there are
 * none) a card over the map explains how to add the first trip.
 *
 * The sheet is a standard (non-modal) bottom sheet so the map stays
 * tappable while it is open.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MapScreen(
    retainedMap: RetainedTripMap,
    trips: List<Trip>,
    selection: MapSelection,
    onPinClick: (tripId: String, placeIndex: Int) -> Unit,
    onMapClick: () -> Unit,
    onMapLongPress: (latitude: Double, longitude: Double) -> Unit,
    onBackToTrip: (tripId: String) -> Unit,
    onOpenTrip: (tripId: String) -> Unit,
    onAddEntry: (tripId: String?, latitude: Double?, longitude: Double?, placeName: String?) -> Unit,
    lookUpPlaceName: suspend (latitude: Double, longitude: Double) -> String?,
    modifier: Modifier = Modifier,
    showNoTripsHint: Boolean = false
) {
    // While a pin or the "New entry here?" sheet is open, the system back
    // button only closes the sheet instead of leaving the app.
    BackHandler(enabled = selection !is MapSelection.None) { onMapClick() }

    // Hidden until a pin is picked; can be swiped away (Hidden stays enabled).
    val sheetState = rememberBottomSheetState(
        initialValue = SheetValue.Hidden,
        enabledValues = setOf(SheetValue.Hidden, SheetValue.PartiallyExpanded, SheetValue.Expanded)
    )
    val scaffoldState = rememberBottomSheetScaffoldState(bottomSheetState = sheetState)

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
    // drop(1): the sheet always starts hidden, which is not a swipe and
    // must not clear a selection made elsewhere (e.g. a just saved entry).
    val currentOnMapClick by rememberUpdatedState(onMapClick)
    LaunchedEffect(sheetState) {
        snapshotFlow { sheetState.currentValue }.drop(1).collect { value ->
            if (value == SheetValue.Hidden) currentOnMapClick()
        }
    }

    // The sheet height is derived from the real window (Phase 3, point 45):
    // a fixed 280dp sheet covers the whole map in landscape.
    val windowHeight = with(LocalDensity.current) {
        LocalWindowInfo.current.containerSize.height.toDp()
    }
    val sheetPeekHeight = minOf(280.dp, windowHeight * 0.40f)

    BottomSheetScaffold(
        modifier = modifier,
        scaffoldState = scaffoldState,
        sheetPeekHeight = sheetPeekHeight,
        sheetContainerColor = MaterialTheme.colorScheme.surfaceVariant,
        sheetContent = {
            val trip = trips.find { it.id == sheetSelection.tripId }
            // key: every selection starts scrolled to the top.
            key(sheetSelection) {
                // SCROLL: the selected trip or place details can exceed the
                // sheet height, especially in landscape or with large text.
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
                        current is MapSelection.NewLocation -> NewLocationSheet(
                            location = current,
                            lookUpPlaceName = lookUpPlaceName,
                            onAddHere = { name ->
                                onAddEntry(null, current.latitude, current.longitude, name)
                            },
                            onCancel = onMapClick
                        )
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
                            onAddLocationClick = { onAddEntry(trip.id, null, null, null) },
                            onOpenTrip = { onOpenTrip(trip.id) }
                        )
                    }
                }
            }
        }
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            TripMap(
                retainedMap = retainedMap,
                trips = trips,
                selection = selection,
                onPinClick = onPinClick,
                onMapClick = onMapClick,
                onMapLongPress = onMapLongPress,
                // Hidden while a sheet is open: it would cover them.
                showZoomControls = selection is MapSelection.None,
                sheetPeekHeight = sheetPeekHeight,
                modifier = Modifier.fillMaxSize()
            )

            if (showNoTripsHint && selection is MapSelection.None) {
                NoTripsHint(
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .padding(16.dp)
                )
            }

            // "+" button: opens the Add Trip / Entry menu.
            if (selection is MapSelection.None) {
                FloatingActionButton(
                    onClick = { onAddEntry(null, null, null, null) },
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary,
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(16.dp)
                ) {
                    Icon(imageVector = Icons.Filled.Add, contentDescription = stringResource(R.string.cd_add_trip_or_location))
                }
            }
        }
    }
}

/**
 * Card shown over an empty map (the user has no trips yet), pointing to
 * the two ways of adding the first one.
 */
@Composable
private fun NoTripsHint(modifier: Modifier = Modifier) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface,
        shadowElevation = 4.dp
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 20.dp, vertical = 16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Icon(
                imageVector = Icons.Outlined.Map,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary
            )
            Text(
                text = stringResource(R.string.map_empty_title),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = stringResource(R.string.map_empty_message),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )
        }
    }
}

/**
 * Pins that are never grouped: the highlighted trip and the preview pin
 * of a long press, drawn above everything else.
 */
private const val PIN_SOURCE = "trip-pins"
private const val PIN_LAYER = "trip-pins-layer"

/**
 * Pins of every other trip, in a clustered source: close pins become one
 * bubble ([CLUSTER_LAYER]) with their number ([CLUSTER_COUNT_LAYER]);
 * [CLUSTER_PIN_LAYER] draws the pins that are not part of a bubble.
 */
private const val CLUSTER_SOURCE = "trip-pins-clustered"
private const val CLUSTER_PIN_LAYER = "trip-pins-clustered-layer"
private const val CLUSTER_LAYER = "trip-clusters-layer"
private const val CLUSTER_COUNT_LAYER = "trip-cluster-counts-layer"

/** Pins closer than this on screen (in pixels of the map) are grouped. */
private const val CLUSTER_RADIUS = 40

/** From this zoom on nothing is grouped any more (street level). */
private const val CLUSTER_MAX_ZOOM = 14

/** Opacity of the pins and bubbles of the other trips while one is selected. */
private const val FADED_OPACITY = 0.5f

/**
 * The MapLibre map wrapped for Compose. Every pin is a feature of one
 * GeoJSON source drawn by a symbol layer: its properties carry the trip,
 * the stop, the icon, the opacity and the drawing order. The pin bitmaps
 * are added to the style once per color and look, so they are not redrawn
 * on every recomposition (docs/plan.md 6.3).
 *
 * The zoom buttons and the attribution sit stacked in the bottom left
 * corner; [showZoomControls] hides the buttons while a sheet is open.
 */
@Composable
private fun TripMap(
    retainedMap: RetainedTripMap,
    trips: List<Trip>,
    selection: MapSelection,
    onPinClick: (tripId: String, placeIndex: Int) -> Unit,
    onMapClick: () -> Unit,
    onMapLongPress: (latitude: Double, longitude: Double) -> Unit,
    showZoomControls: Boolean,
    /** Height the bottom sheet will take, so the camera keeps clear of it. */
    sheetPeekHeight: Dp,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    // Unlike context.resources, this follows configuration changes.
    val resources = LocalResources.current
    val density = LocalDensity.current
    val currentOnPinClick by rememberUpdatedState(onPinClick)
    val currentOnMapClick by rememberUpdatedState(onMapClick)
    val currentOnMapLongPress by rememberUpdatedState(onMapLongPress)
    // The map outlives this screen (see RetainedTripMap): it is not created
    // again on every visit to the Map tab.
    val mapView = retainedMap.view
    val map = retainedMap.map
    var zoom by remember { mutableDoubleStateOf(0.0) }
    // Pins are drawn small, but a tap this close still hits them, so the
    // touch target stays 48dp wide (WCAG).
    val hitRadius = with(density) { PIN_HIT_RADIUS.toPx() }

    DisposableEffect(map) {
        val readyMap = map ?: return@DisposableEffect onDispose {}
        // Sources and layers stay in the style between visits: added once.
        readyMap.style?.takeIf { it.getSource(CLUSTER_SOURCE) == null }?.let { style ->
            style.addSource(
                GeoJsonSource(
                    CLUSTER_SOURCE,
                    GeoJsonOptions()
                        .withCluster(true)
                        .withClusterRadius(CLUSTER_RADIUS)
                        .withClusterMaxZoom(CLUSTER_MAX_ZOOM)
                )
            )
            style.addSource(GeoJsonSource(PIN_SOURCE))
            // Bottom to top: single pins of the other trips, bubbles with
            // their numbers, the highlighted trip, the device location.
            style.addLayer(
                pinLayer(CLUSTER_PIN_LAYER, CLUSTER_SOURCE)
                    .withFilter(Expression.not(Expression.has("point_count")))
            )
            style.addLayer(
                CircleLayer(CLUSTER_LAYER, CLUSTER_SOURCE)
                    .withFilter(Expression.has("point_count"))
                    .withProperties(
                        // Navy with white text and ring: readable on land
                        // and water, and apart from the trip colors.
                        PropertyFactory.circleColor(Navy.toArgb()),
                        PropertyFactory.circleStrokeColor(android.graphics.Color.WHITE),
                        PropertyFactory.circleStrokeWidth(2f),
                        // Bigger groups get a bigger bubble (radius in dp).
                        PropertyFactory.circleRadius(
                            Expression.step(
                                Expression.get("point_count"),
                                Expression.literal(16),
                                Expression.stop(10, 20),
                                Expression.stop(50, 24)
                            )
                        )
                    )
            )
            style.addLayer(
                SymbolLayer(CLUSTER_COUNT_LAYER, CLUSTER_SOURCE)
                    .withFilter(Expression.has("point_count"))
                    .withProperties(
                        PropertyFactory.textField(Expression.get("point_count_abbreviated")),
                        // A font the OpenFreeMap style serves glyphs for.
                        PropertyFactory.textFont(arrayOf("Noto Sans Bold")),
                        PropertyFactory.textSize(13f),
                        PropertyFactory.textColor(android.graphics.Color.WHITE),
                        PropertyFactory.textAllowOverlap(true),
                        PropertyFactory.textIgnorePlacement(true)
                    )
            )
            style.addLayer(pinLayer(PIN_LAYER, PIN_SOURCE))
            // The device location, above the trip pins.
            style.addUserLocationLayer()
        }
        // The listeners belong to this visit, so they call its callbacks;
        // they are removed when the screen leaves.
        // A tap on a pin selects it, a tap on a bubble zooms into it and a
        // tap anywhere else clears the selection.
        val onClick = MapLibreMap.OnMapClickListener { latLng ->
            val point = readyMap.projection.toScreenLocation(latLng)
            val area = RectF(
                point.x - hitRadius, point.y - hitRadius,
                point.x + hitRadius, point.y + hitRadius
            )
            // Topmost feature first; among equal ones the closest to the tap.
            fun nearestIn(layer: String): Feature? = readyMap.queryRenderedFeatures(area, layer)
                .minWithOrNull(
                    compareByDescending<Feature> {
                        if (it.hasProperty("sort")) it.getNumberProperty("sort").toDouble() else 0.0
                    }.thenBy { feature ->
                        val location = (feature.geometry() as? Point) ?: return@thenBy Float.MAX_VALUE
                        val onScreen = readyMap.projection.toScreenLocation(
                            LatLng(location.latitude(), location.longitude())
                        )
                        hypot(onScreen.x - point.x, onScreen.y - point.y)
                    }
                )
            // Same order as they are drawn: the highlighted trip above the
            // bubbles, the bubbles above the other single pins.
            val pin = nearestIn(PIN_LAYER)
            val cluster = if (pin == null) nearestIn(CLUSTER_LAYER) else null
            val target = pin ?: cluster ?: nearestIn(CLUSTER_PIN_LAYER)
            when {
                target == null -> currentOnMapClick()
                target === cluster -> readyMap.zoomIntoCluster(target)
                target.hasProperty("tripId") -> currentOnPinClick(
                    target.getStringProperty("tripId"),
                    target.getNumberProperty("placeIndex").toInt()
                )
                else -> Unit // the preview pin of a long press
            }
            true
        }
        val onLongClick = MapLibreMap.OnMapLongClickListener { latLng ->
            currentOnMapLongPress(latLng.latitude, latLng.longitude)
            true
        }
        // Tracks the zoom so the buttons can turn off at the limits.
        val onCameraIdle = MapLibreMap.OnCameraIdleListener { zoom = readyMap.cameraPosition.zoom }
        readyMap.addOnMapClickListener(onClick)
        readyMap.addOnMapLongClickListener(onLongClick)
        readyMap.addOnCameraIdleListener(onCameraIdle)
        zoom = readyMap.cameraPosition.zoom
        onDispose {
            readyMap.removeOnMapClickListener(onClick)
            readyMap.removeOnMapLongClickListener(onLongClick)
            readyMap.removeOnCameraIdleListener(onCameraIdle)
        }
    }

    // Redraws the pins whenever the trips or the selection change.
    LaunchedEffect(map, trips, selection) {
        val readyMap = map ?: return@LaunchedEffect
        val style = readyMap.style ?: return@LaunchedEffect
        val features = pinFeatures(trips, selection) { color, look, isArea ->
            val name = "pin_${Integer.toHexString(color)}_${look}_$isArea"
            if (style.getImage(name) == null) {
                style.addImage(name, createPinBitmap(resources, color, look, isArea))
            }
            name
        }
        // The highlighted trip and the preview pin are never grouped.
        val (grouped, single) = features.partition { feature ->
            feature.hasProperty("tripId") &&
                joinsClusters(feature.getStringProperty("tripId"), selection)
        }
        style.getSourceAs<GeoJsonSource>(CLUSTER_SOURCE)
            ?.setGeoJson(FeatureCollection.fromFeatures(grouped))
        style.getSourceAs<GeoJsonSource>(PIN_SOURCE)
            ?.setGeoJson(FeatureCollection.fromFeatures(single))
        // Bubbles fade with the other trips while one is selected.
        val opacity = if (selection.tripId != null) FADED_OPACITY else 1f
        style.getLayer(CLUSTER_LAYER)?.setProperties(
            PropertyFactory.circleOpacity(opacity),
            PropertyFactory.circleStrokeOpacity(opacity)
        )
        style.getLayer(CLUSTER_COUNT_LAYER)?.setProperties(PropertyFactory.textOpacity(opacity))
    }

    // Camera: once the map is ready it shows the selected stop (e.g. an
    // entry that was just saved), else the user's own position, else every
    // pin; afterwards selecting a stop moves onto it. The bottom padding
    // keeps it above the sheet.
    //
    // The user's position (Phase 3, point 1) needs the runtime location
    // permission. It is not asked for when the map opens any more: the
    // "My location" button asks for it, after saying why, so the user
    // decides when (Shneiderman: internal locus of control). With the
    // permission already granted the map still opens where the user is.
    // isLocationReady turns true once that first position was read (or
    // there is no permission), so the first framing never waits on a dialog.
    val scope = rememberCoroutineScope()
    var userLocation by remember { mutableStateOf<LatLng?>(null) }
    var isLocationReady by remember { mutableStateOf(false) }
    var isLocating by remember { mutableStateOf(false) }
    var locationDialog by rememberSaveable { mutableStateOf(LocationDialog.None) }
    // Denied for good: the system dialog will not show again, only the
    // app's system settings can grant the permission now.
    var isLocationBlocked by rememberSaveable { mutableStateOf(false) }

    val isInPreview = LocalInspectionMode.current
    LaunchedEffect(isInPreview) {
        if (!isInPreview && hasLocationPermission(context)) {
            userLocation = readUserLocation(context)
        }
        isLocationReady = true
    }

    // Reads the position and moves the camera onto it; the button shows a
    // spinner meanwhile and a dialog explains when there is no position.
    fun centerOnUser() {
        if (isLocating) return
        isLocating = true
        scope.launch {
            val at = readUserLocation(context)
            isLocating = false
            if (at == null) {
                locationDialog = LocationDialog.Unavailable
            } else {
                userLocation = at
                map?.animateCamera(
                    CameraUpdateFactory.newLatLngZoom(at, maxOf(zoom, USER_LOCATION_ZOOM))
                )
            }
        }
    }

    // Both permissions are asked together: on Android 12+ the dialog then
    // offers "Precise" and "Approximate", and either one is enough.
    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) {
        val activity = context.findActivity()
        when {
            hasLocationPermission(context) -> {
                isLocationBlocked = false
                centerOnUser()
            }
            // No rationale wanted after a refusal means Android will not
            // ask again ("Don't allow" twice, or "Don't ask again").
            activity != null && !ActivityCompat.shouldShowRequestPermissionRationale(
                activity, Manifest.permission.ACCESS_FINE_LOCATION
            ) -> {
                isLocationBlocked = true
                locationDialog = LocationDialog.Blocked
            }
            // Refused once: respected, the next tap explains again.
            else -> Unit
        }
    }

    fun onMyLocationClick() {
        when {
            hasLocationPermission(context) -> centerOnUser()
            isLocationBlocked -> locationDialog = LocationDialog.Blocked
            else -> locationDialog = LocationDialog.Rationale
        }
    }

    when (locationDialog) {
        LocationDialog.None -> Unit
        LocationDialog.Rationale -> ConfirmDialog(
            title = stringResource(R.string.location_rationale_title),
            message = stringResource(R.string.location_rationale_message),
            confirmLabel = stringResource(R.string.action_continue),
            dismissLabel = stringResource(R.string.action_not_now),
            isDestructive = false,
            onConfirm = {
                locationDialog = LocationDialog.None
                permissionLauncher.launch(
                    arrayOf(
                        Manifest.permission.ACCESS_FINE_LOCATION,
                        Manifest.permission.ACCESS_COARSE_LOCATION
                    )
                )
            },
            onDismiss = { locationDialog = LocationDialog.None }
        )
        LocationDialog.Blocked -> ConfirmDialog(
            title = stringResource(R.string.location_off_title),
            message = stringResource(R.string.location_off_message),
            confirmLabel = stringResource(R.string.action_open_settings),
            dismissLabel = stringResource(R.string.action_not_now),
            isDestructive = false,
            onConfirm = {
                locationDialog = LocationDialog.None
                openAppSettings(context)
            },
            onDismiss = { locationDialog = LocationDialog.None }
        )
        LocationDialog.Unavailable -> ConfirmDialog(
            title = stringResource(R.string.location_unavailable_title),
            message = stringResource(R.string.location_unavailable_message),
            confirmLabel = stringResource(R.string.action_ok),
            dismissLabel = null,
            isDestructive = false,
            onConfirm = { locationDialog = LocationDialog.None },
            onDismiss = { locationDialog = LocationDialog.None }
        )
    }

    // Draw the latest device fix as a dedicated marker so it is not treated
    // as a trip pin by the map's selection and hit-testing logic.
    LaunchedEffect(map, userLocation) {
        val location = userLocation ?: return@LaunchedEffect
        map?.showUserLocation(location)
    }

    val edge = with(density) { 48.dp.roundToPx() }
    // Derived from the real sheet height instead of a fixed 300dp, so the
    // framing matches it in landscape too (Phase 3, point 45).
    val aboveSheet = with(density) { (sheetPeekHeight + 20.dp).roundToPx() }
    LaunchedEffect(map, selection, isLocationReady) {
        val readyMap = map ?: return@LaunchedEffect
        val focused = selection.focusedPlace(trips)
        if (!retainedMap.isCameraPlaced) {
            // A selected stop wins over the position; otherwise the map waits
            // for it so it does not open on the middle of the ocean.
            if (focused == null && !isLocationReady) return@LaunchedEffect
            retainedMap.isCameraPlaced = true
            val at = userLocation
            when {
                focused != null ->
                    readyMap.focusOn(focused, animated = false, edge = edge, bottom = aboveSheet)
                at != null ->
                    readyMap.moveCamera(CameraUpdateFactory.newLatLngZoom(at, USER_LOCATION_ZOOM))
                else -> readyMap.showAllPins(trips, edge)
            }
        } else if (focused != null) {
            readyMap.focusOn(focused, animated = true, edge = edge, bottom = aboveSheet)
        }
    }

    val pinCount = trips.sumOf { trip -> trip.places.count { it.hasLocation } }
    // The pins are drawn on the map surface, where TalkBack cannot reach
    // them. So the map view describes itself and offers every trip as an
    // accessibility action (TalkBack's "Actions" menu), which does the same
    // as a tap on the trip's first pin. A Compose semantics modifier would
    // not work here: MapLibre's view replaces it with its own text.
    DisposableEffect(mapView, trips, resources) {
        val tripsOnMap = trips.filter { trip -> trip.places.any { it.hasLocation } }
        mapView.contentDescription = if (tripsOnMap.isEmpty()) {
            resources.getString(R.string.cd_map_empty)
        } else {
            resources.getString(
                R.string.cd_map_with_trips,
                resources.getQuantityString(R.plurals.map_pins, pinCount, pinCount),
                resources.getQuantityString(R.plurals.map_trips, tripsOnMap.size, tripsOnMap.size)
            )
        }
        val actionIds = tripsOnMap.map { trip ->
            val firstStop = trip.places.indexOfFirst { it.hasLocation }
            val label = resources.getString(R.string.a11y_action_show_trip, trip.name)
            ViewCompat.addAccessibilityAction(mapView, label) { _, _ ->
                currentOnPinClick(trip.id, firstStop)
                true
            }
        }
        onDispose { actionIds.forEach { ViewCompat.removeAccessibilityAction(mapView, it) } }
    }
    Box(modifier = modifier) {
        AndroidView(
            factory = { retainedMap.detachedView() },
            modifier = Modifier.fillMaxSize()
        )

        Column(modifier = Modifier.align(Alignment.BottomStart)) {
            val readyMap = map
            if (showZoomControls && readyMap != null) {
                MyLocationButton(
                    isLocating = isLocating,
                    onClick = { onMyLocationClick() },
                    modifier = Modifier.padding(start = 8.dp, bottom = 8.dp)
                )
                MapZoomControls(
                    onZoomIn = { readyMap.animateCamera(CameraUpdateFactory.zoomIn()) },
                    onZoomOut = { readyMap.animateCamera(CameraUpdateFactory.zoomOut()) },
                    canZoomIn = zoom < readyMap.maxZoomLevel - ZOOM_LIMIT_TOLERANCE,
                    canZoomOut = zoom > readyMap.minZoomLevel + ZOOM_LIMIT_TOLERANCE,
                    modifier = Modifier.padding(start = 8.dp)
                )
            }
            // The map license requires visible attribution.
            MapAttribution()
        }
    }
}

/** Dialog of the "My location" button that is currently open. */
private enum class LocationDialog {
    None,
    /** Explains why the location is wanted, before the system dialog. */
    Rationale,
    /** The permission was denied for good: points to the system settings. */
    Blocked,
    /** Permission granted, but the device could not produce a position. */
    Unavailable
}

/** The device position as a map coordinate, or null when unavailable. */
private suspend fun readUserLocation(context: Context): LatLng? =
    AndroidCurrentLocation(context).current()?.let { LatLng(it.latitude, it.longitude) }

/** Half the side of the square around a tap that still selects a pin. */
private val PIN_HIT_RADIUS = 24.dp

/** Zoom distance from the min / max level at which a button turns off. */
private const val ZOOM_LIMIT_TOLERANCE = 0.01

/**
 * One feature per pin. [iconFor] returns the name of the style image for
 * a color, look and shape (adding the image to the style when needed).
 */
private fun pinFeatures(
    trips: List<Trip>,
    selection: MapSelection,
    iconFor: (color: Int, look: PinStyle, isArea: Boolean) -> String
): List<Feature> {
    val features = mutableListOf<Feature>()
    trips.forEach { trip ->
        val color = parsePinColor(trip.pinColorHex)
        trip.places.forEachIndexed { index, place ->
            if (!place.hasLocation) return@forEachIndexed
            val look = when {
                selection is MapSelection.EntrySelected &&
                    selection.tripId == trip.id &&
                    selection.placeIndex == index -> PinStyle.Focused
                selection.tripId == trip.id -> PinStyle.Highlighted
                else -> PinStyle.Normal
            }
            // Regions and countries get a round pin centered on the area.
            val isArea = place.kind != PlaceKind.LOCALITY
            features += Feature.fromGeometry(Point.fromLngLat(place.longitude!!, place.latitude!!)).apply {
                addStringProperty("tripId", trip.id)
                addNumberProperty("placeIndex", index)
                addStringProperty("icon", iconFor(color, look, isArea))
                addStringProperty("anchor", if (isArea) "center" else "bottom")
                // Pins of the other trips fade while one is selected.
                addNumberProperty(
                    "opacity",
                    if (selection.tripId != null && selection.tripId != trip.id) FADED_OPACITY else 1f
                )
                addNumberProperty("sort", look.ordinal)
            }
        }
    }
    // Preview pin of a long press, in navy so it stands apart from the
    // trips (and larger, so it does not rely on color alone).
    if (selection is MapSelection.NewLocation) {
        features += Feature.fromGeometry(Point.fromLngLat(selection.longitude, selection.latitude)).apply {
            addStringProperty("icon", iconFor(Navy.toArgb(), PinStyle.Highlighted, false))
            addStringProperty("anchor", "bottom")
            addNumberProperty("opacity", 1.0)
            addNumberProperty("sort", PinStyle.entries.size)
        }
    }
    return features
}

/**
 * True when the pins of [tripId] may be grouped into bubbles: the pins of
 * the highlighted trip always stay single, so they keep their halo and can
 * be tapped one by one.
 */
internal fun joinsClusters(tripId: String, selection: MapSelection): Boolean =
    tripId != selection.tripId

/**
 * Symbol layer that draws trip pins from [source]: icon, anchor, opacity
 * and drawing order come from the properties of each feature.
 */
private fun pinLayer(id: String, source: String): SymbolLayer =
    SymbolLayer(id, source).withProperties(
        PropertyFactory.iconImage(Expression.get("icon")),
        PropertyFactory.iconAnchor(Expression.get("anchor")),
        PropertyFactory.iconOpacity(Expression.get("opacity")),
        // Pins shrink with the map when it is zoomed out, so a few pins do
        // not hide whole islands; close up they reach their full size. They
        // cannot scale fully with the map (it halves with every zoom
        // level), so they stop at a quarter, still visible as small dots.
        PropertyFactory.iconSize(
            Expression.interpolate(
                Expression.linear(),
                Expression.zoom(),
                Expression.stop(2, 0.25),
                Expression.stop(5, 0.4),
                Expression.stop(8, 0.7),
                Expression.stop(11, 1.0)
            )
        ),
        PropertyFactory.iconAllowOverlap(true),
        PropertyFactory.iconIgnorePlacement(true),
        // Higher keys are drawn later, so selected pins stay on top.
        PropertyFactory.symbolSortKey(Expression.get("sort"))
    )

/**
 * Zooms in on a bubble until it splits: to the zoom where its pins stop
 * being grouped, and always at least one level closer.
 */
private fun MapLibreMap.zoomIntoCluster(cluster: Feature) {
    val center = cluster.geometry() as? Point ?: return
    val source = style?.getSourceAs<GeoJsonSource>(CLUSTER_SOURCE) ?: return
    val splitZoom = runCatching { source.getClusterExpansionZoom(cluster).toDouble() }
        .getOrDefault(cameraPosition.zoom + 2)
    val update = CameraUpdateFactory.newLatLngZoom(
        LatLng(center.latitude(), center.longitude()),
        max(splitZoom, cameraPosition.zoom + 1)
    )
    animateCamera(update, 500)
}

/** The stop of an [MapSelection.EntrySelected] if it has a pin, else null. */
private fun MapSelection.focusedPlace(trips: List<Trip>): TripPlace? {
    if (this !is MapSelection.EntrySelected) return null
    return trips.find { it.id == tripId }?.places?.getOrNull(placeIndex)?.takeIf { it.hasLocation }
}

/** [GeoBounds] as MapLibre bounds, or null if they cannot be used. */
internal fun GeoBounds.toLatLngBounds(): LatLngBounds? =
    runCatching { LatLngBounds.from(north, east, south, west) }.getOrNull()

/**
 * Moves the camera onto a stop: a region or country is framed as a whole,
 * a town or spot is centered (zooming in if the map is far out). [bottom]
 * keeps the area clear of the bottom sheet.
 */
private fun MapLibreMap.focusOn(place: TripPlace, animated: Boolean, edge: Int, bottom: Int) {
    val point = LatLng(place.latitude!!, place.longitude!!)
    val update = place.bounds?.toLatLngBounds()
        ?.let { CameraUpdateFactory.newLatLngBounds(it, edge, edge, edge, bottom) }
        ?: CameraUpdateFactory.newLatLngZoom(point, max(cameraPosition.zoom, 8.0))
    if (animated) animateCamera(update, 600) else moveCamera(update)
}

/** Moves the camera so every pin of [trips] is on screen. */
internal fun MapLibreMap.showAllPins(trips: List<Trip>, edge: Int) {
    val points = trips.flatMap { trip ->
        trip.places.filter { it.hasLocation }.map { LatLng(it.latitude!!, it.longitude!!) }
    }
    val update = when (points.size) {
        0 -> CameraUpdateFactory.newLatLngZoom(LatLng(30.0, 0.0), 1.0)
        1 -> CameraUpdateFactory.newLatLngZoom(points.first(), 9.0)
        else -> CameraUpdateFactory.newLatLngBounds(LatLngBounds.Builder().includes(points).build(), edge)
    }
    moveCamera(update)
}

// --- Pins ---

/**
 * Look of a pin. Selection never relies on color alone (WCAG): highlighted
 * pins are larger with a halo, the focused one also gets a navy ring.
 * Regions and countries use a round pin with a ring inside instead of the
 * teardrop, so they read as "an area" and not as an exact spot.
 */
private enum class PinStyle { Normal, Highlighted, Focused }

private fun parsePinColor(hex: String): Int =
    runCatching { hex.toColorInt() }.getOrDefault(Orange.toArgb())

/**
 * Draws a pin: 26dp normally, 34dp with a halo when selected (the layer
 * shrinks both when the map is zoomed far out). A teardrop whose tip is
 * the bottom edge of the bitmap (the layer anchors it at the bottom) for
 * towns and spots, a circle anchored at its center for areas.
 */
private fun createPinBitmap(resources: Resources, color: Int, style: PinStyle, isArea: Boolean): Bitmap {
    val density = resources.displayMetrics.density
    val pinWidth = (if (style == PinStyle.Normal) 26f else 34f) * density
    val halo = if (style == PinStyle.Normal) 0f else 4f * density
    val ringWidth = (if (style == PinStyle.Focused) 3f else 2f) * density
    val pad = halo + ringWidth
    val width = (pinWidth + 2 * pad).toInt()
    val height = (if (isArea) pinWidth + 2 * pad else pinWidth * 1.3f + pad).toInt()

    val radius = pinWidth / 2f
    val cx = width / 2f
    val cy = pad + radius
    val tipY = height.toFloat()
    val shape = if (isArea) {
        Path().apply { addCircle(cx, cy, radius, Path.Direction.CW) }
    } else Path().apply {
        val head = Path().apply { addCircle(cx, cy, radius, Path.Direction.CW) }
        val tail = Path().apply {
            moveTo(cx - radius * 0.62f, cy + radius * 0.78f)
            lineTo(cx, tipY - ringWidth)
            lineTo(cx + radius * 0.62f, cy + radius * 0.78f)
            close()
        }
        op(head, tail, Path.Op.UNION)
    }

    val bitmap = createBitmap(width, height)
    // MapLibre sizes style images by the bitmap density.
    bitmap.density = resources.displayMetrics.densityDpi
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

    paint.color = android.graphics.Color.WHITE
    if (isArea) {
        // Ring inside the circle: the mark of a whole area.
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = radius * 0.16f
        canvas.drawCircle(cx, cy, radius * 0.5f, paint)
    } else {
        paint.style = Paint.Style.FILL
        canvas.drawCircle(cx, cy, radius * 0.36f, paint)
    }
    return bitmap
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
                modifier = Modifier.semantics { heading() },
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface
            )
        }
        val stops = pluralStringResource(R.plurals.stops_count, trip.places.size, trip.places.size)
        Text(
            text = "${trip.dateRange} · $stops",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        val photos = trip.allPhotos
        if (photos.isNotEmpty()) {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                itemsIndexed(photos, key = { _, photo -> photo.id }) { index, photo ->
                    PhotoThumb(
                        photo = photo,
                        modifier = Modifier.size(96.dp),
                        contentDescription = stringResource(R.string.cd_trip_photo_n_of, index + 1, photos.size, trip.name)
                    )
                }
            }
        }

        Text(
            text = stringResource(R.string.map_stops),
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
                        imageVector = place.kind.icon,
                        contentDescription = place.kind.label,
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
                        contentDescription = stringResource(R.string.cd_show_place, place.name),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        OutlinedButton(onClick = onAddLocationClick, modifier = Modifier.fillMaxWidth()) {
            Icon(imageVector = Icons.Filled.Add, contentDescription = null)
            Spacer(modifier = Modifier.width(6.dp))
            Text(stringResource(R.string.map_add_location_to_trip))
        }
        Button(onClick = onOpenTrip, modifier = Modifier.fillMaxWidth()) {
            Text(stringResource(R.string.map_open_trip))
        }
    }
}

/**
 * Detail of one stop after tapping a pin of the highlighted trip: its
 * name, date, description and only the photos (with their optional
 * captions) taken there.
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
                    contentDescription = stringResource(R.string.cd_back_to_trip, trip.name)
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
                modifier = Modifier.semantics { heading() },
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface
            )
            val details = listOfNotNull(
                place.kind.wholeLabel,
                place.date.ifBlank { null }
            )
            if (details.isNotEmpty()) {
                Text(
                    text = details.joinToString(" · "),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        if (place.description.isNotBlank()) {
            Text(
                text = place.description,
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurface
            )
        }

        if (place.photos.isEmpty()) {
            Text(
                text = stringResource(R.string.map_no_photos),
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
                        .height(180.dp),
                    contentDescription = stringResource(R.string.cd_photo_at, place.name).let { base ->
                        if (photo.description.isBlank()) base
                        else stringResource(R.string.cd_photo_with_caption, base, photo.description)
                    }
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
            Text(stringResource(R.string.map_open_trip))
        }
    }
}

/**
 * Prompt after a long press: shows the suggested name of the spot (looked
 * up with reverse geocoding) and lets the user add a new entry there.
 */
@Composable
private fun NewLocationSheet(
    location: MapSelection.NewLocation,
    lookUpPlaceName: suspend (latitude: Double, longitude: Double) -> String?,
    onAddHere: (placeName: String?) -> Unit,
    onCancel: () -> Unit
) {
    // null while the lookup runs; "" when no name was found.
    val placeName by produceState<String?>(initialValue = null, location) {
        value = lookUpPlaceName(location.latitude, location.longitude).orEmpty()
    }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(
            text = stringResource(R.string.map_new_entry_title),
            modifier = Modifier.semantics { heading() },
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurface
        )
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                imageVector = Icons.Filled.Place,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary
            )
            Spacer(modifier = Modifier.width(8.dp))
            val name = placeName
            if (name == null) {
                CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = stringResource(R.string.map_looking_up_place),
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                Text(
                    text = name.ifBlank { stringResource(R.string.map_unnamed_place) },
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
        }
        Text(
            text = formatCoordinates(location.latitude, location.longitude),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(
            text = stringResource(R.string.map_new_entry_hint),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Button(
            onClick = { onAddHere(placeName?.ifBlank { null }) },
            modifier = Modifier.fillMaxWidth()
        ) {
            Icon(imageVector = Icons.Filled.Add, contentDescription = null)
            Spacer(modifier = Modifier.width(6.dp))
            Text(stringResource(R.string.map_add_entry_here))
        }
        OutlinedButton(onClick = onCancel, modifier = Modifier.fillMaxWidth()) {
            Text(stringResource(R.string.action_cancel))
        }
    }
}

@Preview(showBackground = true, backgroundColor = 0xFFFFFCF4)
@Composable
private fun TripOverviewSheetPreview() {
    PAMNTheme {
        Box(modifier = Modifier.padding(20.dp)) {
            TripOverviewSheet(
                trip = PreviewData.trips.first(),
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
    val trip = PreviewData.trips.first()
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

@Preview(showBackground = true, backgroundColor = 0xFFF5EFDF)
@Composable
private fun NoTripsHintPreview() {
    PAMNTheme {
        Box(modifier = Modifier.padding(16.dp)) {
            NoTripsHint()
        }
    }
}
