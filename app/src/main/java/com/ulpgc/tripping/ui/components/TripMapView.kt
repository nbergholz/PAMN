package com.example.pamn.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.pamn.ui.theme.Navy
import org.maplibre.android.MapLibre
import org.maplibre.android.maps.MapLibreMap
import org.maplibre.android.maps.MapLibreMapOptions
import org.maplibre.android.maps.MapView
import org.maplibre.android.maps.Style
import org.maplibre.android.style.expressions.Expression
import org.maplibre.android.style.layers.Property
import org.maplibre.android.style.layers.PropertyFactory
import org.maplibre.android.style.layers.SymbolLayer

/**
 * Map style of the app: OpenFreeMap "Liberty", a colorful vector style
 * built from OpenStreetMap data, close to the look of Google Maps. Free
 * and without API key. Its shop and restaurant icons are hidden (see
 * [hideCommercialPlaces]) so the map stays free of clutter (PLAN.md 5.3).
 */
private const val MAP_STYLE_URL = "https://tiles.openfreemap.org/styles/liberty"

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
