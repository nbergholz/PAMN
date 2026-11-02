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
import com.example.pamn.data.remote.OSM_USER_AGENT
import com.example.pamn.ui.theme.Navy
import org.osmdroid.config.Configuration
import org.osmdroid.tileprovider.tilesource.TileSourceFactory
import org.osmdroid.views.CustomZoomButtonsController
import org.osmdroid.views.MapView
import java.io.File

/** Attribution the map license requires to be visible on top of the map. */
const val MAP_ATTRIBUTION = "© OpenStreetMap contributors"

/**
 * Creates an osmdroid [MapView] with OpenStreetMap tiles and ties it to
 * the lifecycle (tiles load on resume, memory is freed when it leaves the
 * composition). [configure] runs once, right after the view is created.
 */
@Composable
fun rememberOsmMapView(configure: MapView.() -> Unit = {}): MapView {
    val context = LocalContext.current
    val mapView = remember {
        // The tile servers require a user agent that identifies the app;
        // template ids like "com.example.*" get blocked. The tile cache
        // lives in the app's own cache folder, so no storage permission
        // is needed.
        Configuration.getInstance().apply {
            userAgentValue = OSM_USER_AGENT
            osmdroidBasePath = File(context.cacheDir, "osmdroid")
            osmdroidTileCache = File(osmdroidBasePath, "tiles")
        }
        MapView(context).apply {
            // Standard OpenStreetMap style: free and without an API key.
            // Calmer styles without shops (e.g. CARTO) require a key in apps.
            setTileSource(TileSourceFactory.MAPNIK)
            // Draws the tiles at the screen density so labels stay readable.
            isTilesScaledToDpi = true
            setMultiTouchControls(true)
            zoomController.setVisibility(CustomZoomButtonsController.Visibility.NEVER)
            minZoomLevel = 2.0
            isVerticalMapRepetitionEnabled = false
            setScrollableAreaLimitLatitude(
                MapView.getTileSystem().maxLatitude,
                MapView.getTileSystem().minLatitude,
                0
            )
            configure()
        }
    }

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
        // Already resumed when the map enters the composition later on.
        if (lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) mapView.onResume()
        onDispose {
            lifecycle.removeObserver(observer)
            mapView.onDetach()
        }
    }
    return mapView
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
