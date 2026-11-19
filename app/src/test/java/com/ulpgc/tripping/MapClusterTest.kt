package com.ulpgc.tripping

import com.ulpgc.tripping.data.model.MapSelection
import com.ulpgc.tripping.ui.screens.joinsClusters
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Guards which pins of the map may be grouped into bubbles: every trip
 * while nothing is selected, but never the highlighted trip, whose pins
 * have to stay single to show their halo and be tapped one by one.
 */
class MapClusterTest {

    @Test
    fun `with nothing selected every trip is grouped`() {
        assertTrue(joinsClusters("t1", MapSelection.None))
    }

    @Test
    fun `the selected trip is never grouped`() {
        assertFalse(joinsClusters("t1", MapSelection.TripSelected("t1")))
        assertFalse(joinsClusters("t1", MapSelection.EntrySelected("t1", placeIndex = 0)))
    }

    @Test
    fun `the other trips stay grouped while one is selected`() {
        assertTrue(joinsClusters("t2", MapSelection.TripSelected("t1")))
        assertTrue(joinsClusters("t2", MapSelection.EntrySelected("t1", placeIndex = 0)))
    }

    @Test
    fun `a long press preview keeps every trip grouped`() {
        assertTrue(joinsClusters("t1", MapSelection.NewLocation(latitude = 28.1, longitude = -15.4)))
    }
}
