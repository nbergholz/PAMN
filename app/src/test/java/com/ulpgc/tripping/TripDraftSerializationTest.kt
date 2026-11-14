package com.ulpgc.tripping

import com.ulpgc.tripping.data.model.GeoBounds
import com.ulpgc.tripping.data.model.PlaceKind
import com.ulpgc.tripping.data.model.TripPhoto
import com.ulpgc.tripping.data.model.TripPlace
import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.ObjectInputStream
import java.io.ObjectOutputStream

/**
 * TripPlace, TripPhoto and GeoBounds are `Serializable` so the drafts of
 * the trip forms (EditTrip, AddEntry) can be written into the Bundle of
 * `rememberSaveable` and survive rotation and process death (point 25).
 *
 * This test is the guard: the value that reaches the Bundle is the whole
 * list of stops / photos, so if any of these classes (or a field added
 * later) stops being serializable, the draft would crash or vanish on the
 * next rotation and nothing else in the suite would notice.
 */
class TripDraftSerializationTest {

    private fun roundTrip(value: Any): Any {
        val bytes = ByteArrayOutputStream().use { out ->
            ObjectOutputStream(out).use { it.writeObject(value) }
            out.toByteArray()
        }
        return ObjectInputStream(ByteArrayInputStream(bytes)).use { it.readObject() }
    }

    @Test
    fun `a draft stop survives a serialization round trip`() {
        val place = TripPlace(
            name = "Tejeda",
            date = "12/03/2026",
            description = "Hiking day.",
            photos = listOf(
                TripPhoto(id = "p1", url = "content://picked/1", description = "The roque"),
                TripPhoto(id = "p2", url = "https://photos.test/u1/2.jpg")
            ),
            latitude = 27.9912,
            longitude = -15.5467,
            kind = PlaceKind.REGION,
            bounds = GeoBounds(north = 28.5, south = 27.5, east = -15.3, west = -16.0)
        )

        assertEquals(place, roundTrip(place))
    }

    @Test
    fun `an empty stop of the editor survives too`() {
        // "Add place" creates a stop with nothing filled in yet: it is
        // part of the draft as well and must not break the restore.
        assertEquals(TripPlace(name = ""), roundTrip(TripPlace(name = "")))
    }

    @Test
    fun `the photo list of a draft survives the round trip`() {
        val photos = listOf(
            TripPhoto(id = "a", url = "content://picked/a"),
            TripPhoto(id = "b", url = "content://picked/b")
        )

        // The Bundle stores the list itself, in every shape the form can
        // build it: empty, with one photo and with several.
        assertEquals(emptyList<TripPhoto>(), roundTrip(emptyList<TripPhoto>()))
        assertEquals(listOf(photos.first()), roundTrip(listOf(photos.first())))
        assertEquals(photos, roundTrip(photos))
    }
}
