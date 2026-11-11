package com.ulpgc.tripping

import com.ulpgc.tripping.data.PreviewData
import com.ulpgc.tripping.data.model.Trip
import com.ulpgc.tripping.data.model.User
import com.ulpgc.tripping.data.remote.AppDataRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import java.io.IOException

/**
 * Fake of [AppDataRepository] for the unit tests: it serves the
 * [PreviewData] fixtures and records the writes.
 *
 * @param failLoads when true, the reads throw like Firestore does when the
 * database cannot be reached (used to test the error handling of `load()`).
 * Flip it back to false to simulate a retry once the connection is back.
 * @param failWrites when true, the writes throw like Firestore does offline,
 * so the tests can check that a failed save is reported instead of ignored.
 */
class FakeAppDataRepository(
    var failLoads: Boolean = false,
    var failWrites: Boolean = false
) : AppDataRepository {

    override val currentUserId: String? = "u_daniela"

    private val users = MutableStateFlow(PreviewData.users)
    private val trips = MutableStateFlow(PreviewData.trips)

    private val changedUsers = mutableListOf<User>()
    private val changedTrips = mutableListOf<Trip>()
    private val deletedTrips = mutableListOf<String>()

    override fun observeUsers(): Flow<List<User>> = users

    override fun observeTrips(): Flow<List<Trip>> = trips

    override suspend fun loadUsers(): List<User> {
        if (failLoads) throw IOException("network unreachable")
        return users.value
    }

    override suspend fun loadTrips(): List<Trip> {
        if (failLoads) throw IOException("network unreachable")
        return trips.value
    }

    override suspend fun saveUser(user: User) {
        if (failWrites) throw IOException("network unreachable")
        changedUsers.add(user)
        users.update { list -> list.map { if (it.id == user.id) user else it } }
    }

    override suspend fun saveTrip(trip: Trip) {
        if (failWrites) throw IOException("network unreachable")
        changedTrips.add(trip)
        trips.update { list -> list.map { if (it.id == trip.id) trip else it } }
    }

    override suspend fun deleteTrip(tripId: String) {
        if (failWrites) throw IOException("network unreachable")
        deletedTrips.add(tripId)
        trips.update { list -> list.filterNot { it.id == tripId } }
    }

    /** Users touched by the writes; handy to assert what was persisted. */
    fun changedUsers(): List<User> = changedUsers.toList()

    fun changedTrips(): List<Trip> = changedTrips.toList()

    fun deletedTrips(): List<String> = deletedTrips.toList()
}
