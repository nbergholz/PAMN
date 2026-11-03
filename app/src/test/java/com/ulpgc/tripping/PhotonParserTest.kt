package com.ulpgc.tripping

import com.ulpgc.tripping.data.model.GeoBounds
import com.ulpgc.tripping.data.model.PlaceKind
import com.ulpgc.tripping.data.remote.parsePhotonResponse
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Unit tests for the mapping of Photon search answers to places. */
class PhotonParserTest {

    // Trimmed real answers of photon.komoot.io.
    private val answer = """
        {"features": [
          {"geometry": {"coordinates": [14.5208584, 59.6749712]},
           "properties": {"name": "Sweden", "type": "country", "osm_key": "place", "osm_value": "country",
                          "country": "Sweden", "extent": [10.5935025, 69.0599735, 24.177685, 55.1370957]}},
          {"geometry": {"coordinates": [-15.6062305, 27.9580004]},
           "properties": {"name": "Gran Canaria", "type": "other", "osm_value": "island",
                          "state": "Canary Islands", "country": "Spain",
                          "extent": [-15.8346547, 28.181426, -15.358281, 27.7345839]}},
          {"geometry": {"coordinates": [-15.6062305, 27.9580004]},
           "properties": {"name": "Gran Canaria", "type": "other", "osm_value": "island",
                          "state": "Canary Islands", "country": "Spain"}},
          {"geometry": {"coordinates": [-4.5811614, 37.3399964]},
           "properties": {"name": "Andalusia", "type": "state", "osm_value": "state", "country": "Spain",
                          "extent": [-7.5226854, 38.7290874, -1.6298, 35.9376398]}},
          {"geometry": {"coordinates": [-15.69, 28.09]},
           "properties": {"name": "Agaete", "type": "city", "osm_value": "town", "county": "Las Palmas",
                          "state": "Canary Islands", "country": "Spain", "extent": [-15.72, 28.11, -15.67, 28.07]}},
          {"geometry": {"coordinates": [0.0, 0.0]}, "properties": {"name": ""}}
        ]}
    """.trimIndent()

    @Test
    fun `countries and regions are areas with their bounding box`() {
        val results = parsePhotonResponse(answer)

        val sweden = results.first { it.name == "Sweden" }
        assertEquals(PlaceKind.COUNTRY, sweden.kind)
        assertEquals(GeoBounds(north = 69.0599735, south = 55.1370957, east = 24.177685, west = 10.5935025), sweden.bounds)
        assertEquals(59.6749712, sweden.latitude, 1e-9)
        assertEquals(14.5208584, sweden.longitude, 1e-9)

        assertEquals(PlaceKind.REGION, results.first { it.name == "Gran Canaria" }.kind)
        assertEquals(PlaceKind.REGION, results.first { it.name == "Andalusia" }.kind)
    }

    @Test
    fun `towns stay localities without bounds`() {
        val agaete = parsePhotonResponse(answer).first { it.name == "Agaete" }
        assertEquals(PlaceKind.LOCALITY, agaete.kind)
        assertNull(agaete.bounds)
        assertEquals("Las Palmas, Canary Islands, Spain", agaete.description)
    }

    @Test
    fun `duplicates and nameless features are dropped`() {
        val names = parsePhotonResponse(answer).map { it.name }
        assertEquals(listOf("Sweden", "Gran Canaria", "Andalusia", "Agaete"), names)
    }

    @Test
    fun `an empty or broken answer gives no results`() {
        assertTrue(parsePhotonResponse("""{"features": []}""").isEmpty())
        assertTrue(parsePhotonResponse("{}").isEmpty())
    }
}
