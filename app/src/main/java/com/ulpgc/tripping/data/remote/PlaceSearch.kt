package com.ulpgc.tripping.data.remote

import com.ulpgc.tripping.data.model.GeoBounds
import com.ulpgc.tripping.data.model.PlaceKind
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.Serializable
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.Locale

/** One hit of a text search for places. Serializable so the location
 *  picker can restore it after the screen rotates. */
data class PlaceResult(
    val name: String,
    /** Where the place is, e.g. "Las Palmas, Canary Islands, Spain". */
    val description: String,
    val latitude: Double,
    val longitude: Double,
    val kind: PlaceKind,
    /** Only for regions and countries. */
    val bounds: GeoBounds? = null
) : Serializable

/** Text search for places (towns, regions, countries…). */
fun interface PlaceSearch {
    /**
     * Places matching [query]. [biasLatitude] / [biasLongitude] (e.g. the
     * center of the visible map) rank nearby places first.
     */
    suspend fun search(query: String, biasLatitude: Double?, biasLongitude: Double?): List<PlaceResult>
}

/**
 * [PlaceSearch] backed by Photon (photon.komoot.io): free, no API key and,
 * unlike Nominatim, meant for search-as-you-type. The UI waits for a short
 * pause in typing before asking, so it sends few requests.
 */
class PhotonPlaceSearch : PlaceSearch {

    override suspend fun search(
        query: String,
        biasLatitude: Double?,
        biasLongitude: Double?
    ): List<PlaceResult> = withContext(Dispatchers.IO) {
        runCatching {
            val bias = if (biasLatitude != null && biasLongitude != null) {
                String.format(Locale.US, "&lat=%.4f&lon=%.4f", biasLatitude, biasLongitude)
            } else {
                ""
            }
            val url = URL(
                "https://photon.komoot.io/api/?q=" + URLEncoder.encode(query, "UTF-8") +
                    "&limit=8&lang=en" + bias
            )
            val connection = url.openConnection() as HttpURLConnection
            try {
                connection.setRequestProperty("User-Agent", OSM_USER_AGENT)
                connection.connectTimeout = 8_000
                connection.readTimeout = 8_000
                if (connection.responseCode != HttpURLConnection.HTTP_OK) return@runCatching emptyList()
                parsePhotonResponse(connection.inputStream.bufferedReader().use { it.readText() })
            } finally {
                connection.disconnect()
            }
        }.getOrDefault(emptyList())
    }
}

/** Values of "osm_value" that describe an area larger than a town. */
private val regionValues = setOf(
    "state", "region", "province", "county", "island", "archipelago", "district"
)

/**
 * Turns a Photon GeoJSON answer into [PlaceResult]s: countries and regions
 * (states, islands…) keep their bounding box, duplicates are dropped and
 * at most 5 results are returned.
 */
internal fun parsePhotonResponse(json: String): List<PlaceResult> {
    val features = JSONObject(json).optJSONArray("features") ?: return emptyList()
    val results = mutableListOf<PlaceResult>()
    for (i in 0 until features.length()) {
        val feature = features.getJSONObject(i)
        val props = feature.optJSONObject("properties") ?: continue
        val coordinates = feature.optJSONObject("geometry")?.optJSONArray("coordinates") ?: continue
        val name = props.optString("name")
        if (name.isBlank()) continue

        val type = props.optString("type")
        val osmValue = props.optString("osm_value")
        val kind = when {
            type == "country" -> PlaceKind.COUNTRY
            type == "state" || type == "county" || osmValue in regionValues -> PlaceKind.REGION
            else -> PlaceKind.LOCALITY
        }
        // "extent" is [west, north, east, south].
        val bounds = props.optJSONArray("extent")
            ?.takeIf { kind != PlaceKind.LOCALITY && it.length() == 4 }
            ?.let { GeoBounds(north = it.getDouble(1), south = it.getDouble(3), east = it.getDouble(2), west = it.getDouble(0)) }

        val description = listOf("city", "county", "state", "country")
            .map { props.optString(it) }
            .filter { it.isNotBlank() && it != name }
            .distinct()
            .joinToString(", ")

        val result = PlaceResult(
            name = name,
            description = description,
            latitude = coordinates.getDouble(1),
            longitude = coordinates.getDouble(0),
            kind = kind,
            bounds = bounds
        )
        if (results.none { it.name == result.name && it.description == result.description }) {
            results += result
        }
    }
    return results.take(5)
}
