package com.ulpgc.tripping.data.remote

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale

/** Sent to the OpenStreetMap servers (tiles and Nominatim) to identify the app. */
const val OSM_USER_AGENT = "tripping-android/1.0 (PAMN student project)"

/** Turns coordinates into a readable place name (reverse geocoding). */
fun interface PlaceGeocoder {
    /** Name of the place at the coordinates, or null if none was found. */
    suspend fun placeName(latitude: Double, longitude: Double): String?
}

/**
 * [PlaceGeocoder] backed by the free OpenStreetMap Nominatim API.
 *
 * Its usage policy allows at most one request per second and an
 * identifying user agent; reverse lookups only happen after a long press
 * or a pick on the map, so the app stays far below that limit.
 */
class NominatimGeocoder : PlaceGeocoder {

    override suspend fun placeName(latitude: Double, longitude: Double): String? =
        withContext(Dispatchers.IO) {
            runCatching {
                // zoom=10 asks for the city / village level, not the street.
                val url = URL(
                    String.format(
                        Locale.US,
                        "https://nominatim.openstreetmap.org/reverse?format=jsonv2&lat=%.6f&lon=%.6f&zoom=10&accept-language=en",
                        latitude,
                        longitude
                    )
                )
                val connection = url.openConnection() as HttpURLConnection
                try {
                    connection.setRequestProperty("User-Agent", OSM_USER_AGENT)
                    connection.connectTimeout = 8_000
                    connection.readTimeout = 8_000
                    if (connection.responseCode != HttpURLConnection.HTTP_OK) return@runCatching null
                    val json = JSONObject(connection.inputStream.bufferedReader().use { it.readText() })
                    json.optString("name").ifBlank {
                        json.optString("display_name").substringBefore(",")
                    }.ifBlank { null }
                } finally {
                    connection.disconnect()
                }
            }.getOrNull()
        }
}
