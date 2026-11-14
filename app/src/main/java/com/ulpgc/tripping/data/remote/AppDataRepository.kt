package com.ulpgc.tripping.data.remote

import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.SetOptions
import com.google.firebase.Timestamp
import java.util.Date
import com.ulpgc.tripping.data.model.GeoBounds
import com.ulpgc.tripping.data.model.PlaceKind
import com.ulpgc.tripping.data.model.Trip
import com.ulpgc.tripping.data.model.TripPhoto
import com.ulpgc.tripping.data.model.TripPlace
import com.ulpgc.tripping.data.model.User
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.tasks.await

/** Name of the users collection in Firestore. */
private const val USERS = "users"

/** Name of the trips collection in Firestore. */
private const val TRIPS = "trips"

/**
 * Reads and writes the app data (users and trips) of the database.
 *
 * Firestore is the implementation used by the app; the unit tests use a
 * [FakeAppDataRepository] instead, so the ViewModel never depends on the
 * backend.
 */
interface AppDataRepository {

    /** Firebase uid of the signed-in user; null when nobody is signed in. */
    val currentUserId: String?

    /** Emits the users of the database, e.g. for the Explore and Profile. */
    fun observeUsers(): Flow<List<User>>

    /** Emits the trips of the database, newest trip first (by created_at). */
    fun observeTrips(): Flow<List<Trip>>

    /** One-shot read of all users; used once when a session is loaded. */
    suspend fun loadUsers(): List<User>

    /** One-shot read of all trips, newest trip first (by created_at). */
    suspend fun loadTrips(): List<Trip>

    /** Stores a brand-new trip document (creation of a trip). */
    suspend fun saveTrip(trip: Trip)

    /**
     * Applies [transform] to the **latest stored copy** of a user document
     * inside a Firestore transaction, so a change made by another device
     * that arrived in the meantime is never overwritten by a stale local
     * copy (lost updates). Fails when the document no longer exists.
     */
    suspend fun updateUser(id: String, transform: (User) -> User)

    /**
     * Applies every transform in [transforms] (keyed by user id) to the
     * **latest stored copy** of its document and commits all of them in
     * one atomic batch. A follow changes the two sides of the same
     * relationship, so writing them one by one could leave half of it
     * stored when a write fails in between.
     */
    suspend fun updateUserBatch(transforms: Map<String, (User) -> User>)

    /**
     * Same for one trip document: likes, edits of the name or stops...
     * Only the fields the change touches are recomputed against the
     * latest copy, so a concurrent like survives an edit from another
     * device (and vice versa).
     */
    suspend fun updateTrip(id: String, transform: (Trip) -> Trip)

    /** Deletes one trip document. */
    suspend fun deleteTrip(tripId: String)
}

/**
 * Username used to rebuild the profile of an interrupted registration: the
 * name kept as the Auth display name at sign-up, or the part before the '@'
 * of the e-mail as a last resort. Null when neither gives a usable name (the
 * Profile screen then keeps showing its not-found state with a retry).
 */
internal fun recoverableUsername(displayName: String?, email: String?): String? =
    displayName?.takeIf { it.isNotBlank() }
        ?: email?.substringBefore('@')?.takeIf { it.isNotBlank() }

/**
 * [AppDataRepository] backed by Firebase Cloud Firestore.
 *
 * Users are stored as one document per Firebase Auth uid; trips as one
 * document per trip with the stops embedded in an ordered array (the map
 * selects stops by index, see PLAN.md).
 */
class FirebaseAppDataRepository(
    private val auth: FirebaseAuth = FirebaseAuth.getInstance(),
    private val db: FirebaseFirestore = FirebaseFirestore.getInstance()
) : AppDataRepository {

    override val currentUserId: String?
        get() = auth.currentUser?.uid

    /** Users of the database; updated by the snapshot listener below. */
    private val usersFlow = MutableStateFlow<List<User>>(emptyList())

    /** Trips of the database, newest trip first; updated by the listener. */
    private val tripsFlow = MutableStateFlow<List<Trip>>(emptyList())

    private val users get() = db.collection(USERS)

    private val trips get() = db.collection(TRIPS)

    init {
        users.addSnapshotListener { snapshot, error ->
            if (error != null) return@addSnapshotListener
            usersFlow.value = snapshot?.documents?.mapNotNull { doc ->
                doc.data?.let { userOf(doc.id, it) }
            } ?: emptyList()
        }
        trips
            .orderBy("created_at", Query.Direction.DESCENDING)
            .addSnapshotListener { snapshot, error ->
                if (error != null) return@addSnapshotListener
                tripsFlow.value = snapshot?.documents?.mapNotNull { doc ->
                    doc.data?.let { tripOf(doc.id, it) }
                } ?: emptyList()
            }
    }

    override fun observeUsers(): Flow<List<User>> = usersFlow

    override fun observeTrips(): Flow<List<Trip>> = tripsFlow

    /**
     * The transaction reads the document from the server and applies
     * [transform] to that fresh copy; Firestore retries it when another
     * device wrote in between, so no concurrent change is ever lost.
     * A document that does not exist anymore fails the request, which
     * makes the ViewModel revert its optimistic change and warn.
     */
    override suspend fun updateUser(id: String, transform: (User) -> User) {
        db.runTransaction<User> { txn ->
            val doc = txn.get(users.document(id))
            val current = doc.data?.let { userOf(id, it) }
                ?: throw IllegalStateException("User $id does not exist")
            val updated = transform(current)
            // merge keeps the fields this app does not model (realname...).
            txn.set(users.document(id), userToMap(updated), SetOptions.merge())
            updated
        }.await()
    }

    /**
     * The transaction reads **all** the documents first (Firestore
     * requires every read to happen before the first write), applies
     * each transform to that fresh copy and then commits the transformed
     * documents together: either all of them change or none does, and a
     * concurrent write from another device makes the whole transaction
     * retry with fresh values.
     */
    override suspend fun updateUserBatch(transforms: Map<String, (User) -> User>) {
        if (transforms.isEmpty()) return
        db.runTransaction<Map<String, User>> { txn ->
            val latest = transforms.keys.associateWith { id ->
                val doc = txn.get(users.document(id))
                doc.data?.let { userOf(id, it) }
                    ?: throw IllegalStateException("User $id does not exist")
            }
            val updated = transforms.mapValues { (id, transform) -> transform(latest.getValue(id)) }
            updated.forEach { (id, user) ->
                // merge keeps the fields this app does not model (realname...).
                txn.set(users.document(id), userToMap(user), SetOptions.merge())
            }
            updated
        }.await()
    }

    override suspend fun updateTrip(id: String, transform: (Trip) -> Trip) {
        db.runTransaction<Trip> { txn ->
            val doc = txn.get(trips.document(id))
            val current = doc.data?.let { tripOf(id, it) }
                ?: throw IllegalStateException("Trip $id does not exist")
            val updated = transform(current)
            txn.set(trips.document(id), tripToMap(updated), SetOptions.merge())
            updated
        }.await()
    }

    override suspend fun saveTrip(trip: Trip) {
        db.collection(TRIPS).document(trip.id).set(tripToMap(trip)).await()
    }

    override suspend fun deleteTrip(tripId: String) {
        db.collection(TRIPS).document(tripId).delete().await()
    }

    override suspend fun loadUsers(): List<User> {
        val snapshot = db.collection(USERS).get().await()
        val loaded = snapshot.documents.mapNotNull { doc -> doc.data?.let { userOf(doc.id, it) } }
        return recoverProfile(loaded)
    }

    /**
     * Registration creates the Firebase Auth account first and writes the
     * profile document right after; if the app dies in between, the session
     * survives but `users/{uid}` is missing and Profile would stay empty
     * forever. When the signed-in user has no document, rebuild a minimal
     * one from the Auth session (the username was kept in the display name)
     * so the account is usable again instead of half registered.
     */
    private suspend fun recoverProfile(loaded: List<User>): List<User> {
        val account = auth.currentUser ?: return loaded
        if (loaded.any { it.id == account.uid }) return loaded
        val username = recoverableUsername(account.displayName, account.email) ?: return loaded
        val data: Map<String, Any?> = mapOf(
            "realname" to username,
            "username" to username,
            "email" to (account.email ?: ""),
            "is_private" to false,
            "follower_ids" to emptyList<String>(),
            "following_ids" to emptyList<String>(),
            "pending_requests" to emptyList<String>(),
            "created_at" to FieldValue.serverTimestamp()
        )
        return try {
            db.collection(USERS).document(account.uid).set(data).await()
            // The snapshot listener emits the same document right after;
            // returning it here keeps this session's load consistent.
            val healed = userOf(account.uid, data)
            if (healed != null) loaded + healed else loaded
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // Could not heal right now (offline): the Profile screen shows
            // its not-found state with a retry instead of crashing.
            loaded
        }
    }

    override suspend fun loadTrips(): List<Trip> {
        val snapshot = db.collection(TRIPS)
            .orderBy("created_at", Query.Direction.DESCENDING)
            .get().await()
        return snapshot.documents.mapNotNull { doc -> doc.data?.let { tripOf(doc.id, it) } }
    }

    // --- Mappers: Firestore document maps <-> Kotlin models ---

    private fun userOf(id: String, data: Map<String, Any?>): User? {
        val username = data["username"] as? String ?: return null
        return User(
            id = id,
            username = username,
            email = data["email"] as? String ?: "",
            avatarUrl = data["avatar_url"] as? String,
            isPrivate = data["is_private"] as? Boolean ?: false,
            followerIds = (data["follower_ids"] as? List<*>)?.mapNotNull { it as? String } ?: emptyList(),
            followingIds = (data["following_ids"] as? List<*>)?.mapNotNull { it as? String } ?: emptyList(),
            pendingFollowerRequestIds =
                (data["pending_requests"] as? List<*>)?.mapNotNull { it as? String } ?: emptyList()
        )
    }

    private fun placeOf(value: Any?): TripPlace? {
        val place = value as? Map<String, Any?> ?: return null
        val name = place["name"] as? String ?: return null
        return TripPlace(
            name = name,
            date = place["date"] as? String ?: "",
            description = place["description"] as? String ?: "",
            photos = (place["photos"] as? List<*>)?.mapNotNull { photoOf(it) } ?: emptyList(),
            latitude = (place["latitude"] as? Number)?.toDouble(),
            longitude = (place["longitude"] as? Number)?.toDouble(),
            kind = (place["kind"] as? String)
                ?.let { runCatching { PlaceKind.valueOf(it) }.getOrNull() }
                ?: PlaceKind.LOCALITY,
            bounds = (place["bounds"] as? Map<String, Any?>)?.let { boundsOf(it) }
        )
    }

    private fun photoOf(value: Any?): TripPhoto? {
        val photo = value as? Map<String, Any?> ?: return null
        val id = photo["id"] as? String ?: return null
        return TripPhoto(
            id = id,
            url = photo["url"] as? String ?: "",
            description = photo["description"] as? String ?: ""
        )
    }

    private fun boundsOf(value: Map<String, Any?>): GeoBounds? {
        val north = (value["north"] as? Number)?.toDouble() ?: return null
        val south = (value["south"] as? Number)?.toDouble() ?: return null
        val east = (value["east"] as? Number)?.toDouble() ?: return null
        val west = (value["west"] as? Number)?.toDouble() ?: return null
        return GeoBounds(north = north, south = south, east = east, west = west)
    }

    private fun tripOf(id: String, data: Map<String, Any?>): Trip? {
        val name = data["name"] as? String ?: return null
        val authorId = data["author_id"] as? String ?: return null
        return Trip(
            id = id,
            name = name,
            places = (data["places"] as? List<*>)?.mapNotNull { placeOf(it) } ?: emptyList(),
            authorId = authorId,
            createdAt = (data["created_at"] as? Timestamp)?.toDate()?.time ?: 0L,
            pinColorHex = data["pin_color"] as? String ?: "#DB6637",
            likedBy = (data["liked_by"] as? List<*>)?.mapNotNull { it as? String } ?: emptyList()
        )
    }

    private fun userToMap(user: User): Map<String, Any?> = mapOf(
        "username" to user.username,
        "email" to user.email,
        "avatar_url" to user.avatarUrl,
        "is_private" to user.isPrivate,
        "follower_ids" to user.followerIds,
        "following_ids" to user.followingIds,
        "pending_requests" to user.pendingFollowerRequestIds
    )

    private fun tripToMap(trip: Trip): Map<String, Any?> = mapOf(
        "name" to trip.name,
        "author_id" to trip.authorId,
        "pin_color" to trip.pinColorHex,
        "created_at" to Timestamp(Date(trip.createdAt)),
        "liked_by" to trip.likedBy,
        "places" to trip.places.map { placeToMap(it) }
    )

    private fun placeToMap(place: TripPlace): Map<String, Any?> = mapOf(
        "name" to place.name,
        "date" to place.date,
        "description" to place.description,
        "latitude" to place.latitude,
        "longitude" to place.longitude,
        "kind" to place.kind.name,
        "bounds" to place.bounds?.let {
            mapOf(
                "north" to it.north,
                "south" to it.south,
                "east" to it.east,
                "west" to it.west
            )
        },
        "photos" to place.photos.map { photoToMap(it) }
    )

    private fun photoToMap(photo: TripPhoto): Map<String, Any?> = mapOf(
        "id" to photo.id,
        "url" to photo.url,
        "description" to photo.description
    )
}
