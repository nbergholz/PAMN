package com.ulpgc.tripping

import com.ulpgc.tripping.data.PreviewData
import com.ulpgc.tripping.data.model.Trip
import com.ulpgc.tripping.data.model.User
import com.ulpgc.tripping.data.remote.AppDataRepository
import com.ulpgc.tripping.data.remote.Page
import com.ulpgc.tripping.data.remote.UsernameTakenException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import java.io.IOException

/** Page size of the live feed query, like the `limit(20)` of Firestore. */
private const val LIVE_PAGE_SIZE = 20

/**
 * Fake of [AppDataRepository] for the unit tests: it serves the
 * [PreviewData] fixtures and records the writes.
 *
 * The reads emulate the **server-side queries** the app now uses (point
 * 17): ordered pages whose integer cursor stands for the `startAfter`
 * document, prefix searches that only match the beginning of a value
 * (case-sensitive, like Firestore), exact-match uniqueness checks and a
 * count aggregation. [extraUsers] / [extraTrips] grow the collections
 * beyond one page to test the pagination (point 14).
 *
 * @param failLoads when true, every read throws like Firestore does when
 * the database cannot be reached (used to test the error handling of
 * `load()`). Flip it back to false to simulate a retry once the
 * connection is back.
 * @param failWrites when true, the writes throw like Firestore does
 * offline, so the tests can check that a failed save is reported instead
 * of ignored.
 * @param emitSnapshots when false, [observeUser] and [observeFeed] never
 * emit, like a device whose snapshot listener has not delivered anything
 * yet: the ViewModel keeps a **stale** copy while the store already moved
 * on, which is what the transactional writes must survive.
 */
class FakeAppDataRepository(
    var failLoads: Boolean = false,
    var failWrites: Boolean = false,
    var emitSnapshots: Boolean = true,
    var failTripPhotoUploads: Boolean = false,
    extraUsers: List<User> = emptyList(),
    extraTrips: List<Trip> = emptyList()
) : AppDataRepository {

    override val currentUserId: String? = "u_daniela"

    private val users = MutableStateFlow(PreviewData.users + extraUsers)
    private val trips = MutableStateFlow(PreviewData.trips + extraTrips)

    private val changedUsers = mutableListOf<User>()
    private val changedTrips = mutableListOf<Trip>()
    private val deletedTrips = mutableListOf<String>()
    private val batches = mutableListOf<List<String>>()

    /**
     * Names of the read queries issued, in order. The tests use it to
     * prove that no whole collection is ever downloaded (point 17): the
     * session load must only run the session query and the first feed
     * page, never `loadTripsOf`, `loadTrip` or `countTripsOf`.
     */
    val reads = mutableListOf<String>()

    // --- Server-side reads (points 7, 14 and 17) ---

    /** Feed query: only my network, newest first, like `whereIn + orderBy`. */
    private fun networkTrips(networkIds: List<String>): List<Trip> =
        trips.value
            .filter { it.authorId in networkIds }
            .sortedByDescending { it.createdAt }

    /** Profile query: the trips of one author, newest first. */
    private fun tripsOfAuthor(authorId: String): List<Trip> =
        trips.value
            .filter { it.authorId == authorId }
            .sortedByDescending { it.createdAt }

    /** Slices [sorted] at the integer cursor that stands for `startAfter`. */
    private fun pageOf(sorted: List<Trip>, pageSize: Int, after: Any?): Page<Trip> {
        val start = (after as? Int) ?: 0
        val items = sorted.drop(start).take(pageSize)
        val next = start + items.size
        return Page(items, if (next < sorted.size) next else null)
    }

    override suspend fun loadSessionUser(): User? {
        reads += "loadSessionUser"
        if (failLoads) throw IOException("network unreachable")
        return users.value.find { it.id == currentUserId }
    }

    override suspend fun loadUser(id: String): User? {
        reads += "loadUser"
        if (failLoads) throw IOException("network unreachable")
        return users.value.find { it.id == id }
    }

    override suspend fun loadUsers(ids: List<String>): List<User> {
        // Like the real `in` query: nothing to ask for, nothing recorded.
        if (ids.isEmpty()) return emptyList()
        reads += "loadUsers"
        if (failLoads) throw IOException("network unreachable")
        return ids.mapNotNull { id -> users.value.find { it.id == id } }
    }

    override suspend fun loadTrip(id: String): Trip? {
        reads += "loadTrip"
        if (failLoads) throw IOException("network unreachable")
        return trips.value.find { it.id == id }
    }

    override suspend fun loadFeedPage(networkIds: List<String>, pageSize: Int, after: Any?): Page<Trip> {
        reads += "loadFeedPage"
        if (failLoads) throw IOException("network unreachable")
        return pageOf(networkTrips(networkIds), pageSize, after)
    }

    override suspend fun loadTripsOf(authorId: String, pageSize: Int, after: Any?): Page<Trip> {
        reads += "loadTripsOf"
        if (failLoads) throw IOException("network unreachable")
        return pageOf(tripsOfAuthor(authorId), pageSize, after)
    }

    override suspend fun countTripsOf(authorId: String): Int {
        reads += "countTripsOf"
        if (failLoads) throw IOException("network unreachable")
        return trips.value.count { it.authorId == authorId }
    }

    override suspend fun searchUsers(prefix: String, limit: Int): List<User> {
        reads += "searchUsers"
        if (failLoads) throw IOException("network unreachable")
        // Case-sensitive prefix, exactly what the range query of Firestore
        // does over the stored value.
        return users.value
            .filter { it.username.startsWith(prefix) }
            .sortedBy { it.username }
            .take(limit)
    }

    override suspend fun searchTrips(prefix: String, limit: Int): List<Trip> {
        reads += "searchTrips"
        if (failLoads) throw IOException("network unreachable")
        return trips.value
            .filter { it.name.startsWith(prefix) }
            .sortedBy { it.name }
            .take(limit)
    }

    override suspend fun usernameTaken(username: String, exceptUserId: String): Boolean {
        if (failLoads) throw IOException("network unreachable")
        return users.value.any { it.username == username && it.id != exceptUserId }
    }

    /**
     * When true, [updateAccount] finds the name claimed by somebody else,
     * like a rival rename that landed between the check and the save.
     */
    var claimRaceLost = false

    override suspend fun updateAccount(id: String, username: String, email: String) {
        if (failWrites) throw IOException("network unreachable")
        val stored = users.value.find { it.id == id }
            ?: throw IllegalStateException("User $id does not exist")
        // Like the claim transaction: a name held by another account fails.
        if (claimRaceLost || users.value.any { it.username == username && it.id != id }) {
            throw UsernameTakenException()
        }
        val updated = stored.copy(username = username, email = email)
        changedUsers.add(updated)
        users.update { list -> list.map { if (it.id == id) updated else it } }
    }

    // --- Live queries (point 27) ---

    override fun observeUser(id: String): Flow<User?> =
        if (emitSnapshots) users.map { list -> list.find { it.id == id } } else emptyFlow()

    override fun observeFeed(networkIds: List<String>): Flow<List<Trip>> =
        if (emitSnapshots) {
            trips.map { list ->
                list.filter { it.authorId in networkIds }
                    .sortedByDescending { it.createdAt }
                    .take(LIVE_PAGE_SIZE)
            }
        } else {
            emptyFlow()
        }

    // --- Writes ---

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

    /** Local URIs whose photo was saved as the profile photo, in order. */
    val avatarPhotos = mutableListOf<String>()

    /**
     * When set, [saveTrip] waits on it before storing anything, so a test
     * can hold a write in flight (e.g. to simulate a double tap).
     */
    var holdSaveTrip: CompletableDeferred<Unit>? = null

    override suspend fun setAvatarPhoto(id: String, localUri: String): String {
        if (failWrites) throw IOException("network unreachable")
        avatarPhotos += localUri
        val stored = users.value.find { it.id == id }
            ?: throw IllegalStateException("User $id does not exist")
        // Like the real repository: the stored document gets the photo
        // and the returned URL is what this device displays.
        val updated = stored.copy(avatarUrl = "file:///fake/avatars/$id.jpg")
        changedUsers.add(updated)
        users.update { list -> list.map { if (it.id == id) updated else it } }
        return updated.avatarUrl!!
    }

    override suspend fun removeAvatarPhoto(id: String) {
        if (failWrites) throw IOException("network unreachable")
        val stored = users.value.find { it.id == id }
            ?: throw IllegalStateException("User $id does not exist")
        val updated = stored.copy(avatarUrl = null)
        changedUsers.add(updated)
        users.update { list -> list.map { if (it.id == id) updated else it } }
    }

    /** Photos stored as blobs: `tripId/photoId` -> picked URI, in order. */
    val tripPhotos = linkedMapOf<String, String>()

    override suspend fun setTripPhoto(tripId: String, photoId: String, localUri: String): String {
        // A blob write can fail while the document writes still work, so
        // the tests can check that a draft photo is dropped instead of a
        // local picker URI reaching Firestore.
        if (failWrites || failTripPhotoUploads) throw IOException("network unreachable")
        tripPhotos["$tripId/$photoId"] = localUri
        // Like the real repository: the blob lives in the trip document
        // and the returned URL is this device's local copy of it.
        return "file:///fake/trips/$tripId/$photoId.jpg"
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
            // bumps the creation time moves the trip to the top, any other
            // write (a like...) keeps it where it was.
            if (updated.createdAt != stored.createdAt) listOf(updated) + rest
            else list.map { if (it.id == id) updated else it }
        }
    }

    override suspend fun saveTrip(trip: Trip) {
        if (failWrites) throw IOException("network unreachable")
        holdSaveTrip?.await()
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

    /** Users whose data [deleteUserData] removed, in order. */
    val deletedUsers = mutableListOf<String>()

    override suspend fun deleteUserData(userId: String) {
        if (failWrites) throw IOException("network unreachable")
        deletedUsers.add(userId)
        trips.update { list ->
            list.filterNot { it.authorId == userId }.map { it.copy(likedBy = it.likedBy - userId) }
        }
        users.update { list ->
            list.filterNot { it.id == userId }.map {
                it.copy(
                    followerIds = it.followerIds - userId,
                    followingIds = it.followingIds - userId,
                    pendingFollowerRequestIds = it.pendingFollowerRequestIds - userId
                )
            }
        }
    }

    /** What is stored right now, for checking a deletion. */
    fun storedUsers(): List<User> = users.value
    fun storedTrips(): List<Trip> = trips.value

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
