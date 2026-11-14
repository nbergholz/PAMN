package com.ulpgc.tripping

import com.ulpgc.tripping.data.PreviewData
import com.ulpgc.tripping.data.model.Trip
import com.ulpgc.tripping.data.model.User
import com.ulpgc.tripping.data.remote.AppDataRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emptyFlow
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
 * @param emitSnapshots when false, [observeUsers] and [observeTrips] never
 * emit, like a device whose snapshot listener has not delivered anything
 * yet: the ViewModel keeps a **stale** copy while the store already moved
 * on, which is what the transactional writes must survive.
 */
class FakeAppDataRepository(
    var failLoads: Boolean = false,
    var failWrites: Boolean = false,
    var emitSnapshots: Boolean = true
) : AppDataRepository {

    override val currentUserId: String? = "u_daniela"

    private val users = MutableStateFlow(PreviewData.users)
    private val trips = MutableStateFlow(PreviewData.trips)

    private val changedUsers = mutableListOf<User>()
    private val changedTrips = mutableListOf<Trip>()
    private val deletedTrips = mutableListOf<String>()
    private val batches = mutableListOf<List<String>>()

    override fun observeUsers(): Flow<List<User>> =
        if (emitSnapshots) users else emptyFlow()

    override fun observeTrips(): Flow<List<Trip>> =
        if (emitSnapshots) trips else emptyFlow()

    override suspend fun loadUsers(): List<User> {
        if (failLoads) throw IOException("network unreachable")
        return users.value
    }

    override suspend fun loadTrips(): List<Trip> {
        if (failLoads) throw IOException("network unreachable")
        return trips.value
    }

    override suspend fun updateUser(id: String, transform: (User) -> User) {
        if (failWrites) throw IOException("network unreachable")
        // The transform runs against the **stored** copy, exactly like the
        // Firestore transaction: a user the fake received from "another
        // device" survives a write built from a stale local state.
        val stored = users.value.find { it.id == id }
            ?: throw IllegalStateException("User $id does not exist")
        val updated = transform(stored)
        changedUsers.add(updated)
        users.update { list -> list.map { if (it.id == id) updated else it } }
    }

    override suspend fun updateUserBatch(transforms: Map<String, (User) -> User>) {
        if (failWrites) throw IOException("network unreachable")
        // Every transform runs against the **stored** copy, like the
        // Firestore transaction, and nothing is written until all of
        // them have run: a failure in the middle would leave no
        // document half-changed (all or nothing, like a real batch).
        val latest = transforms.keys.associateWith { id ->
            users.value.find { it.id == id }
                ?: throw IllegalStateException("User $id does not exist")
        }
        val updated = transforms.mapValues { (id, transform) -> transform(latest.getValue(id)) }
        batches += updated.keys.toList()
        updated.forEach { (_, user) -> changedUsers += user }
        users.update { list -> list.map { updated[it.id] ?: it } }
    }

    override suspend fun updateTrip(id: String, transform: (Trip) -> Trip) {
        if (failWrites) throw IOException("network unreachable")
        val stored = trips.value.find { it.id == id }
            ?: throw IllegalStateException("Trip $id does not exist")
        val updated = transform(stored)
        changedTrips.add(updated)
        trips.update { list ->
            val rest = list.filterNot { it.id == id }
            // The real query orders by created_at descending: a write that
            // bumps the activity time moves the trip to the top, any other
            // write (a like...) keeps it where it was.
            if (updated.createdAt != stored.createdAt) listOf(updated) + rest
            else list.map { if (it.id == id) updated else it }
        }
    }

    override suspend fun saveTrip(trip: Trip) {
        if (failWrites) throw IOException("network unreachable")
        changedTrips.add(trip)
        trips.update { list ->
            if (list.any { it.id == trip.id }) {
                list.map { if (it.id == trip.id) trip else it }
            } else {
                // Newest trip first, like the created_at DESCENDING query.
                listOf(trip) + list
            }
        }
    }

    override suspend fun deleteTrip(tripId: String) {
        if (failWrites) throw IOException("network unreachable")
        deletedTrips.add(tripId)
        trips.update { list -> list.filterNot { it.id == tripId } }
    }

    // --- Helpers to simulate another device writing while this one works ---

    /** Stores a user as if a **second device** had written it. */
    fun remoteUser(user: User) {
        users.update { list -> list.map { if (it.id == user.id) user else it } }
    }

    /** Stores a trip as if a **second device** had written it. */
    fun remoteTrip(trip: Trip) {
        trips.update { list -> list.map { if (it.id == trip.id) trip else it } }
    }

    /** Users touched by the writes; handy to assert what was persisted. */
    fun changedUsers(): List<User> = changedUsers.toList()

    /** Ids written together by each atomic batch, in write order. */
    fun batchWrites(): List<List<String>> = batches.toList()

    fun changedTrips(): List<Trip> = changedTrips.toList()

    fun deletedTrips(): List<String> = deletedTrips.toList()

    /** The copy the "database" holds right now. */
    fun storedUser(id: String): User? = users.value.find { it.id == id }

    fun storedTrip(id: String): Trip? = trips.value.find { it.id == id }
}
