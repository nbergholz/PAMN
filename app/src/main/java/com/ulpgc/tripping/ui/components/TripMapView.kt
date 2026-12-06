package com.ulpgc.tripping.ui.components

import android.view.ViewGroup
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.MyLocation
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.ulpgc.tripping.R
import com.ulpgc.tripping.ui.theme.PAMNTheme
import com.ulpgc.tripping.ui.theme.Navy
import org.maplibre.android.MapLibre
import org.maplibre.android.geometry.LatLng
import org.maplibre.android.maps.MapLibreMap
import org.maplibre.android.maps.MapLibreMapOptions
import org.maplibre.android.maps.MapView
import org.maplibre.android.maps.Style
import org.maplibre.android.style.expressions.Expression
import org.maplibre.android.style.layers.CircleLayer
import org.maplibre.android.style.layers.Property
import org.maplibre.android.style.layers.PropertyFactory
import org.maplibre.android.style.layers.SymbolLayer
import org.maplibre.android.style.sources.GeoJsonSource
import org.maplibre.geojson.Feature
import org.maplibre.geojson.Point

/**
 * Map style of the app: OpenFreeMap "Liberty", a colorful vector style
 * built from OpenStreetMap data, close to the look of Google Maps. Free
 * and without API key. Its shop and restaurant icons are hidden (see
 * [hideCommercialPlaces]) so the map stays free of clutter (docs/plan.md 5.3).
 */
private const val MAP_STYLE_URL = "https://tiles.openfreemap.org/styles/liberty"

private const val USER_LOCATION_SOURCE = "user-location"
private const val USER_LOCATION_LAYER = "user-location-layer"

/**
 * Adds the blue dot that marks the user's position (empty until
 * [showUserLocation]) to a loaded style. Added after the other layers, it
 * is drawn above the trip pins. Being its own layer, a tap on it is never
 * taken for a trip pin.
 */
fun Style.addUserLocationLayer() {
    addSource(GeoJsonSource(USER_LOCATION_SOURCE))
    addLayer(
        CircleLayer(USER_LOCATION_LAYER, USER_LOCATION_SOURCE).withProperties(
            PropertyFactory.circleRadius(7f),
            PropertyFactory.circleColor("#4285F4"),
            PropertyFactory.circleStrokeColor("#FFFFFF"),
            PropertyFactory.circleStrokeWidth(2f)
        )
    )
}

/** Moves the blue dot of [addUserLocationLayer] to [location]. */
fun MapLibreMap.showUserLocation(location: LatLng) {
    style?.getSourceAs<GeoJsonSource>(USER_LOCATION_SOURCE)?.setGeoJson(
        Feature.fromGeometry(Point.fromLngLat(location.longitude, location.latitude))
    )
}

/** Attribution the map license requires to be visible on top of the map. */
const val MAP_ATTRIBUTION = "© OpenFreeMap © OpenMapTiles © OpenStreetMap"

/**
 * Creates a MapLibre [MapView] with the app's map style and ties it to the
 * lifecycle. [onMapReady] runs once, after the style has loaded; it may
 * only use state read through `rememberUpdatedState`, as it is captured
 * on the first composition.
 */
@Composable
fun rememberTripMapView(onMapReady: (MapLibreMap) -> Unit): MapView {
    val context = LocalContext.current
    val mapView = remember {
        MapLibre.getInstance(context)
        // TextureView instead of SurfaceView: the map then layers correctly
        // under the composables drawn on top of it (sheets, dialogs).
        val options = MapLibreMapOptions.createFromAttributes(context)
            .textureMode(true)
            .logoEnabled(false)
            .attributionEnabled(false)
            .rotateGesturesEnabled(false)
            .tiltGesturesEnabled(false)
        MapView(context, options).apply {
            onCreate(null)
            getMapAsync { map ->
                map.setStyle(Style.Builder().fromUri(MAP_STYLE_URL)) { style ->
                    style.useEnglishLabels()
                    style.hideCommercialPlaces()
                    onMapReady(map)
                }
            }
        }
    }

    // MapLibre needs the whole lifecycle (start, resume, pause, stop and
    // destroy) to load tiles and to free its native memory.
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(lifecycle, mapView) {
        var mapState = Lifecycle.State.CREATED
        fun moveTo(target: Lifecycle.State) {
            if (target >= Lifecycle.State.STARTED && mapState < Lifecycle.State.STARTED) {
                mapView.onStart()
                mapState = Lifecycle.State.STARTED
            }
            if (target >= Lifecycle.State.RESUMED && mapState < Lifecycle.State.RESUMED) {
                mapView.onResume()
                mapState = Lifecycle.State.RESUMED
            }
            if (target < Lifecycle.State.RESUMED && mapState >= Lifecycle.State.RESUMED) {
                mapView.onPause()
                mapState = Lifecycle.State.STARTED
            }
            if (target < Lifecycle.State.STARTED && mapState >= Lifecycle.State.STARTED) {
                mapView.onStop()
                mapState = Lifecycle.State.CREATED
            }
        }
        val observer = LifecycleEventObserver { _, event -> moveTo(event.targetState) }
        lifecycle.addObserver(observer)
        onDispose {
            lifecycle.removeObserver(observer)
            moveTo(Lifecycle.State.CREATED)
            mapView.onDestroy()
        }
    }
    return mapView
}

/**
 * A map that outlives the screen showing it: the Map tab keeps one instance
 * for as long as the user is logged in instead of creating a new one per
 * visit. MapLibre does not give back all the native memory of a destroyed
 * map (about 6 MB each, see the errors section of the course report, bug 13), so a new map per visit
 * made the app grow with every switch to the Map tab.
 *
 * Whatever the screen adds to the map's style (sources, layers, images)
 * stays; listeners belong to the screen and must be removed when it leaves.
 */
@Stable
class RetainedTripMap internal constructor(
    val view: MapView,
    private val ready: State<MapLibreMap?>
) {
    /** The map once its style has loaded; null until then. */
    val map: MapLibreMap? get() = ready.value

    /** Whether the camera was placed once; later visits keep the user's view. */
    var isCameraPlaced = false

    /**
     * The view to hand to an `AndroidView` factory. It is first taken out of
     * the screen that showed it before, which may not have let go of it yet.
     */
    fun detachedView(): MapView {
        (view.parent as? ViewGroup)?.removeView(view)
        return view
    }
}

/**
 * Creates a [RetainedTripMap] tied to the lifecycle of the caller. Call it
 * above the navigation host, so leaving the Map tab does not destroy it.
 */
@Composable
fun rememberRetainedTripMap(): RetainedTripMap {
    val ready = remember { mutableStateOf<MapLibreMap?>(null) }
    val view = rememberTripMapView { ready.value = it }
    return remember(view) { RetainedTripMap(view, ready) }
}

/**
 * Shows every label in English: the English name where the map data has
 * one, else the name in Latin script, else the local name. The original
 * style stacks the Latin and the local script ("Libya / ليبيا").
 */
private fun Style.useEnglishLabels() {
    val englishName = Expression.coalesce(
        Expression.get("name:en"),
        Expression.get("name:latin"),
        Expression.get("name")
    )
    layers.filterIsInstance<SymbolLayer>()
        .filter { it.textField.expression?.toString()?.contains("name") == true }
        .forEach { it.setProperties(PropertyFactory.textField(englishName)) }
}

/**
 * Hides the icons of shops, restaurants and other commercial points of
 * interest (the "poi_r…" layers of the style); stations and airports stay.
 */
private fun Style.hideCommercialPlaces() {
    layers.filter { it.id.startsWith("poi_r") }
        .forEach { it.setProperties(PropertyFactory.visibility(Property.NONE)) }
}

/**
 * "+" and "−" buttons that zoom the map, the one-finger alternative to the
 * pinch gesture (WCAG 2.5.1). Each button is a 48dp touch target and
 * turns off when the map cannot zoom any further in that direction.
 */
@Composable
fun MapZoomControls(
    onZoomIn: () -> Unit,
    onZoomOut: () -> Unit,
    canZoomIn: Boolean,
    canZoomOut: Boolean,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(12.dp),
        // White like the attribution, so the buttons stand out on any map.
        color = Color.White,
        contentColor = Navy,
        shadowElevation = 4.dp
    ) {
        Column {
            IconButton(onClick = onZoomIn, enabled = canZoomIn, modifier = Modifier.size(48.dp)) {
                Icon(imageVector = Icons.Filled.Add, contentDescription = stringResource(R.string.cd_zoom_in))
            }
            HorizontalDivider(modifier = Modifier.width(48.dp), color = Navy.copy(alpha = 0.15f))
            IconButton(onClick = onZoomOut, enabled = canZoomOut, modifier = Modifier.size(48.dp)) {
                Icon(imageVector = Icons.Filled.Remove, contentDescription = stringResource(R.string.cd_zoom_out))
            }
        }
    }
}

/**
 * Button that centers the map on the user's position, styled like
 * [MapZoomControls]. While the position is being read ([isLocating]) it
 * shows a spinner and ignores taps, so the wait gives visible feedback.
 */
@Composable
fun MyLocationButton(
    isLocating: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(12.dp),
        color = Color.White,
        contentColor = Navy,
        shadowElevation = 4.dp
    ) {
        val description = stringResource(
            if (isLocating) R.string.cd_finding_location else R.string.cd_show_my_location
        )
        IconButton(
            onClick = onClick,
            enabled = !isLocating,
            modifier = Modifier
                .size(48.dp)
                .semantics { contentDescription = description }
        ) {
            if (isLocating) {
                CircularProgressIndicator(
                    modifier = Modifier.size(20.dp),
                    color = Navy,
                    strokeWidth = 2.dp
                )
            } else {
                // Described by the button above, so the icon stays silent.
                Icon(imageVector = Icons.Filled.MyLocation, contentDescription = null)
            }
        }
    }
}

/** Small label with [MAP_ATTRIBUTION], placed in a corner of every map. */
@Composable
fun MapAttribution(modifier: Modifier = Modifier) {
    Text(
        text = MAP_ATTRIBUTION,
        style = MaterialTheme.typography.labelSmall,
        color = Navy,
        modifier = modifier
            .padding(8.dp)
            .background(Color.White.copy(alpha = 0.85f), RoundedCornerShape(4.dp))
            .padding(horizontal = 6.dp, vertical = 2.dp)
    )
}

@Preview(showBackground = true, backgroundColor = 0xFFFFFCF4)
@Composable
private fun MapControlsPreview() {
    PAMNTheme {
        Column {
            MyLocationButton(isLocating = false, onClick = {}, modifier = Modifier.padding(8.dp))
            MapZoomControls(onZoomIn = {}, onZoomOut = {}, canZoomIn = true, canZoomOut = false)
            MapAttribution()
        }
    }
}

@Preview(showBackground = true, backgroundColor = 0xFFFFFCF4)
@Composable
private fun MyLocationButtonLocatingPreview() {
    PAMNTheme {
        MyLocationButton(isLocating = true, onClick = {}, modifier = Modifier.padding(8.dp))
    }
}
