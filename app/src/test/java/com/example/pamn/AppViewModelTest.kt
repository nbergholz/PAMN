package com.example.pamn

import com.example.pamn.ui.viewmodel.AppViewModel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * Unit tests for [AppViewModel], the ViewModel shared by the
 * Explore and Profile screens.
 */
class AppViewModelTest {

    private lateinit var viewModel: AppViewModel

    @Before
    fun setUp() {
        viewModel = AppViewModel()
    }

    @Test
    fun `searchUsers matches the beginning of the username ignoring case`() {
        assertEquals(
            listOf("nicolas"),
            viewModel.searchUsers("nic").map { it.username }
        )
        assertTrue(viewModel.searchUsers("  ").isEmpty())
        assertTrue(viewModel.searchUsers("zzz").isEmpty())
    }

    @Test
    fun `searchUsers only matches prefixes so one letter lists them all`() {
        // Every profile whose username starts with "d".
        assertEquals(
            listOf("daniela"),
            viewModel.searchUsers("d").map { it.username }
        )
        assertEquals(
            listOf("daniela"),
            viewModel.searchUsers("D").map { it.username }
        )
        // "ela" appears inside "daniela" but does not start it.
        assertTrue(viewModel.searchUsers("ela").isEmpty())
    }

    @Test
    fun `searchTrips matches name place and author`() {
        assertEquals(listOf("Greece"), viewModel.searchTrips("greece").map { it.name })
        assertEquals(
            listOf("Gran Canaria"),
            viewModel.searchTrips("las palmas").map { it.name }
        )
        assertEquals(
            viewModel.uiState.value.trips.size,
            viewModel.searchTrips("").size
        )
    }

    @Test
    fun `searchTrips also matches prefixes of name place or author`() {
        // "ath" starts the place "Athens".
        assertEquals(listOf("Greece"), viewModel.searchTrips("ath").map { it.name })
        // "d" starts the author "daniela".
        assertEquals(
            listOf("Gran Canaria", "Tenerife"),
            viewModel.searchTrips("d").map { it.name }
        )
        // Inside-only matches are rejected.
        assertTrue(viewModel.searchTrips("ecia").isEmpty())
    }

    @Test
    fun `tripById returns the trip with that id`() {
        assertEquals("Gran Canaria", viewModel.tripById("t_gran_canaria")?.name)
        assertEquals(null, viewModel.tripById("nope"))
    }

    @Test
    fun `setDarkTheme stores the explicit choice from Settings`() {
        // null means "follow the system setting" until the user chooses.
        assertEquals(null, viewModel.uiState.value.darkTheme)
        viewModel.setDarkTheme(true)
        assertEquals(true, viewModel.uiState.value.darkTheme)
        viewModel.setDarkTheme(false)
        assertEquals(false, viewModel.uiState.value.darkTheme)
    }

    @Test
    fun `toggleFollow updates both users and can be undone`() {
        val target = "u_lucia"
        assertFalse(viewModel.isFollowing(target))

        viewModel.toggleFollow(target)
        assertTrue(viewModel.isFollowing(target))
        assertTrue(viewModel.userById(target)!!.followerIds.contains("u_daniela"))
        assertTrue(viewModel.currentUser()!!.followingIds.contains(target))

        viewModel.toggleFollow(target)
        assertFalse(viewModel.isFollowing(target))
        assertFalse(viewModel.userById(target)!!.followerIds.contains("u_daniela"))
    }

    @Test
    fun `toggleFollow does nothing on the current user`() {
        val me = viewModel.currentUser()!!
        val before = viewModel.userById(me.id)
        viewModel.toggleFollow(me.id)
        assertEquals(before, viewModel.userById(me.id))
    }

    @Test
    fun `tripsOf returns only the trips of that user`() {
        val trips = viewModel.tripsOf("u_daniela")
        assertEquals(2, trips.size)
        assertTrue(trips.all { it.authorId == "u_daniela" })
    }
}
