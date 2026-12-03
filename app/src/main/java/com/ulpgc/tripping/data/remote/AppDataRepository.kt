package com.ulpgc.tripping.data.remote

import android.net.Uri
import com.google.firebase.FirebaseApp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.firestore.AggregateSource
import com.google.firebase.firestore.Blob
import com.google.firebase.firestore.FieldPath
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.QueryDocumentSnapshot
import com.google.firebase.firestore.QuerySnapshot
import com.google.firebase.firestore.SetOptions
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.Timestamp
import java.io.File
import java.util.Date
import java.util.zip.CRC32
import com.ulpgc.tripping.data.model.GeoBounds
import com.ulpgc.tripping.data.model.PlaceKind
import com.ulpgc.tripping.data.model.Trip
import com.ulpgc.tripping.data.model.TripPhoto
import com.ulpgc.tripping.data.model.TripPlace
import com.ulpgc.tripping.data.model.User
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext

/** Name of the users collection in Firestore. */
private const val USERS = "users"

/** Name of the trips collection in Firestore. */
private const val TRIPS = "trips"

/** Username claims (see AuthRepository) and the activity subcollection of a user. */
private const val USERNAMES = "usernames"
private const val NOTIFICATIONS = "notifications"

/** Firestore takes at most 500 writes per batch. */
private const val BATCH_LIMIT = 500

/**
 * Firestore allows at most 30 comparison values per `in` clause, so the
 * ids of a feed (me + everyone I follow) are queried in chunks of 30
 * and the pages are merged afterwards (docs/plan.md, feed query).
 */
private const val IN_QUERY_LIMIT = 30

/**
 * Upper bound of a prefix search (`whereGreaterThanOrEqualTo` â€¦
 * `whereLessThan`): `\uf8ff` sorts after every practical character, so
 * the range covers every value that starts with the typed prefix.
 */
private const val PREFIX_TOP = "\uf8ff"

/**
 * Cursor for the page after [documents]: its last document, or null when
 * the page came back shorter than [pageSize]. Firestore does not say when
 * a query is exhausted, and without this rule every short list (a profile
 * with a few trips) would offer "Load more" and need one extra, empty
 * read to find out there is nothing left.
 */
internal fun <T> nextPageCursor(documents: List<T>, pageSize: Int): T? =
    if (documents.size < pageSize) null else documents.lastOrNull()

/**
 * One page of a paginated query.
 *
 * @param cursor opaque handle of the last item of the page; pass it back
 * to fetch the next page, or null when the query has no more results.
 */
data class Page<T>(val items: List<T>, val cursor: Any?)

/**
 * Reads and writes the app data (users and trips) of the database.
 *
 * Firestore is the implementation used by the app; the unit tests use a
 * [FakeAppDataRepository] instead, so the ViewModel never depends on the
 * backend.
 *
 * Reads are **server-side queries**: nothing downloads a whole
 * collection anymore. Lists arrive in pages of a fixed size with a
 * [Page.cursor] to fetch the next one, searches are prefix
 * queries against Firestore, and the lookups by id fetch only the
 * document that is needed.
 */
interface AppDataRepository {

    /** Firebase uid of the signed-in user; null when nobody is signed in. */
    val currentUserId: String?

    /**
     * Profile document of the signed-in user. When it is missing (the app
     * died between the Auth account and the profile write of a
     * registration), it is rebuilt from the Auth session, so the next
     * start never shows an empty Profile.
     */
    suspend fun loadSessionUser(): User?

    /** One user document by id; null when it does not exist. */
    suspend fun loadUser(id: String): User?

    /** The user documents of [ids] that exist, in chunks of 30 (the `in` limit). */
    suspend fun loadUsers(ids: List<String>): List<User>

    /** One trip document by id; null when it does not exist. */
    suspend fun loadTrip(id: String): Trip?

    /**
     * Next page of the feed: trips of [networkIds] (me + the profiles I
     * follow), newest first, at most [pageSize] of them, starting after
     * [after] (null for the first page).
     */
    suspend fun loadFeedPage(networkIds: List<String>, pageSize: Int, after: Any?): Page<Trip>

    /**
     * Next page of the trips of one author (the list of a profile),
     * newest first, at most [pageSize] of them, starting after [after].
     */
    suspend fun loadTripsOf(authorId: String, pageSize: Int, after: Any?): Page<Trip>

    /** Total number of trips of an author, without downloading them (the "posts" stat). */
    suspend fun countTripsOf(authorId: String): Int

    /** Users whose username starts with [prefix], ordered, at most [limit] of them. */
    suspend fun searchUsers(prefix: String, limit: Int): List<User>

    /** Trips whose name starts with [prefix], ordered, at most [limit] of them. */
    suspend fun searchTrips(prefix: String, limit: Int): List<Trip>

    /**
     * True when another account already holds the claim of [username]
     * (the quick check of Settings before anything is changed; the
     * transaction of [updateAccount] has the final word).
     */
    suspend fun usernameTaken(username: String, exceptUserId: String): Boolean

    /**
     * Saves the username and e-mail of [id] from the Settings form in one
     * transaction: a new name is claimed in `usernames` and the old claim
     * released, and the claim carries [email] so login and password reset
     * by username find the address. The e-mail is not stored in the
     * public profile document. Throws [UsernameTakenException] when
     * another account holds the new name.
     */
    suspend fun updateAccount(id: String, username: String, email: String)

    /** Emits the document of one user (null while it does not exist), live. */
    fun observeUser(id: String): Flow<User?>

    /**
     * Emits the first page of the feed of [networkIds] (newest first),
     * live: a like, a new trip or a follow reaches the screens without
     * restarting the app.
     */
    fun observeFeed(networkIds: List<String>): Flow<List<Trip>>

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
     * Saves the photo picked at [localUri] as the profile photo of [id]:
     * the JPEG bytes are stored as a **blob inside the user document**
     * (the project does not use Cloud Storage) and a local copy
     * is written for Coil to load. Returns the URL to display on this
     * device; every other device builds its own copy from the blob.
     */
    suspend fun setAvatarPhoto(id: String, localUri: String): String

    /** Removes the profile photo of [id]: the avatar shows the initial again. */
    suspend fun removeAvatarPhoto(id: String)

    /**
     * Saves the photo picked at [localUri] as the photo [photoId] of the
     * trip [tripId]: the JPEG bytes are stored as a **blob inside the
     * trip document** (the project does not use Cloud Storage)
     * and a local copy is written for Coil to load. Returns the URL to
     * display on this device; every other device builds its own copy
     * from the blob when it reads the trip.
     */
    suspend fun setTripPhoto(tripId: String, photoId: String, localUri: String): String

    /**
     * Same for one trip document: likes, edits of the name or stops...
     * Only the fields the change touches are recomputed against the
     * latest copy, so a concurrent like survives an edit from another
     * device (and vice versa).
     */
    suspend fun updateTrip(id: String, transform: (Trip) -> Trip)

    /** Deletes one trip document. */
    suspend fun deleteTrip(tripId: String)

    /**
     * Removes everything of user [userId] from Firestore, for "Delete
     * account": the user's trips (with their photos), the user's likes,
     * follows and follow requests in other people's documents, the activity
     * list, the private data, the username claim and finally the profile.
     * Safe to call again after a failure: what is already gone is skipped.
     * The Firebase Auth account is deleted separately, afterwards.
     */
    suspend fun deleteUserData(userId: String)
}

/**
 * Username used to rebuild the profile of an interrupted registration: the
 * name kept as the Auth display name at sign-up, which is the username the
 * user chose. The e-mail is deliberately **not** a fallback: its local part
 * is not necessarily the username, and healing with it used to leave a
 * second claim next to the real one, which also logged in (issue #40).
 * Null when the display name is missing (the Profile screen then keeps
 * showing its not-found state with a retry).
 */
internal fun recoverableUsername(displayName: String?): String? =
    displayName?.takeIf { it.isNotBlank() }

/** Another account already holds the username (see [AppDataRepository.updateAccount]). */
class UsernameTakenException : Exception("Username already taken")

/**
 * The fields of [after] whose value differs from [before]. Updates only
 * write these, never the whole document: the security rules check which
 * fields a write changes, and a like or a follow on somebody else's
 * document may only touch one array. Both maps come from the same model
 * mapper, so a field the stored document lacks (e.g. `avatar_url`) is
 * never added by accident.
 */
internal fun changedFields(before: Map<String, Any?>, after: Map<String, Any?>): Map<String, Any?> =
    after.filter { (key, value) -> !before.containsKey(key) || before[key] != value }

/**
 * [AppDataRepository] backed by Firebase Cloud Firestore.
 *
 * Users are stored as one document per Firebase Auth uid; trips as one
 * document per trip with the stops embedded in an ordered array (the map
 * selects stops by index, see docs/plan.md).
 *
 * Every read is a filtered query (`where` + `orderBy` + `limit` with a
 * `startAfter` cursor), never a download of a whole collection (point
 * 17). The composite index the feed needs is listed in docs/data-model.md.
 */
class FirebaseAppDataRepository(
    private val auth: FirebaseAuth = FirebaseAuth.getInstance(),
    private val db: FirebaseFirestore = FirebaseFirestore.getInstance(),
    private val photoCompressor: PhotoCompressor = JpegPhotoCompressor(),
    // Several trip photos share one 1 MiB document, so they are
    // compressed smaller than the profile photo.
    private val tripPhotoCompressor: PhotoCompressor =
        JpegPhotoCompressor(maxDimension = 900, jpegQuality = 75)
) : AppDataRepository {

    override val currentUserId: String?
        get() = auth.currentUser?.uid

    private val users get() = db.collection(USERS)

    private val trips get() = db.collection(TRIPS)

    // --- Server-side queries ---

    override suspend fun loadSessionUser(): User? {
        val account = auth.currentUser ?: return null
        val stored = users.document(account.uid).get().await().data
        stored?.let { return userOf(account.uid, it) }
        // Registration creates the Firebase Auth account first and writes
        // the profile document right after; if the app dies in between,
        // the session survives but `users/{uid}` is missing. Rebuild a
        // minimal profile from the Auth session so the account is usable
        // again instead of half registered.
        return healMissingProfile(account)
    }

    private suspend fun healMissingProfile(account: FirebaseUser): User? {
        // Only the display name: it is the username chosen at sign-up.
        // The e-mail local part must never be used here — it wrote a second
        // claim ("lucia" for "lucia.travels") that also logged in and
        // blocked the name for others (issue #40).
        val username = recoverableUsername(account.displayName) ?: return null
        val data: Map<String, Any?> = mapOf(
            "realname" to username,
            "username" to username,
            "is_private" to false,
            "follower_ids" to emptyList<String>(),
            "following_ids" to emptyList<String>(),
            "pending_requests" to emptyList<String>(),
            "created_at" to FieldValue.serverTimestamp()
        )
        return try {
            // Like the registration: the profile and its username claim
            // are written together, or not at all when somebody else
            // holds the name by now.
            val claimed = db.runTransaction<Boolean> { txn ->
                val claim = db.collection(USERNAMES).document(username)
                val owner = txn.get(claim).getString("uid")
                if (owner != null && owner != account.uid) return@runTransaction false
                txn.set(claim, mapOf("uid" to account.uid, "email" to (account.email ?: "")))
                txn.set(users.document(account.uid), data)
                true
            }.await()
            if (claimed) userOf(account.uid, data) else null
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // Could not heal right now (offline): the Profile screen shows
            // its not-found state with a retry instead of crashing.
            null
        }
    }

    override suspend fun loadUser(id: String): User? =
        users.document(id).get().await().data?.let { userOf(id, it) }

    override suspend fun loadUsers(ids: List<String>): List<User> {
        if (ids.isEmpty()) return emptyList()
        return ids.distinct().chunked(IN_QUERY_LIMIT).flatMap { chunk ->
            users.whereIn(FieldPath.documentId(), chunk)
                .get()
                .await()
                .documents
                .mapNotNull { doc -> doc.data?.let { userOf(doc.id, it) } }
        }
    }

    override suspend fun loadTrip(id: String): Trip? =
        trips.document(id).get().await().data?.let { tripOf(id, it) }

    override suspend fun loadFeedPage(
        networkIds: List<String>,
        pageSize: Int,
        after: Any?
    ): Page<Trip> {
        val ids = networkIds.distinct()
        if (ids.isEmpty()) return Page(emptyList(), null)
        val cursor = after as? DocumentSnapshot
        // The network is queried in chunks of 30 (the `in` limit); every
        // chunk runs the same ordered, limited query, so the newest
        // [pageSize] trips of the whole network are always inside the
        // union of the chunk pages and merging them is lossless.
        val pages = ids.chunked(IN_QUERY_LIMIT).map { chunk ->
            var query: Query = trips
                .whereIn("author_id", chunk)
                .orderBy("created_at", Query.Direction.DESCENDING)
                .limit(pageSize.toLong())
            if (cursor != null) query = query.startAfter(cursor)
            query.get().await()
        }
        return pageOf(pages, pageSize)
    }

    /**
     * Merges the pages of the chunked feed query into the newest
     * [pageSize] trips: sorted by creation date (newest first) and
     * without duplicates, because one trip can only belong to one chunk.
     * The cursor of the page is its last document, ready to be fed back
     * to `startAfter` (see [nextPageCursor]).
     */
    private fun pageOf(pages: List<QuerySnapshot>, pageSize: Int): Page<Trip> {
        val documents = pages.flatten()
            .distinctBy { it.id }
            .sortedWith(
                compareByDescending<QueryDocumentSnapshot> {
                    (it.get("created_at") as? Timestamp)?.toDate()?.time ?: 0L
                }.thenByDescending { it.id }
            )
            .take(pageSize)
        return Page(
            items = documents.mapNotNull { doc -> doc.data?.let { tripOf(doc.id, it) } },
            cursor = nextPageCursor(documents, pageSize)
        )
    }

    override suspend fun loadTripsOf(
        authorId: String,
        pageSize: Int,
        after: Any?
    ): Page<Trip> {
        var query: Query = trips
            .whereEqualTo("author_id", authorId)
            .orderBy("created_at", Query.Direction.DESCENDING)
            .limit(pageSize.toLong())
        val cursor = after as? DocumentSnapshot
        if (cursor != null) query = query.startAfter(cursor)
        val snapshot = query.get().await()
        return Page(
            items = snapshot.documents.mapNotNull { doc -> doc.data?.let { tripOf(doc.id, it) } },
            cursor = nextPageCursor(snapshot.documents, pageSize)
        )
    }

    override suspend fun countTripsOf(authorId: String): Int =
        trips.whereEqualTo("author_id", authorId)
            .count()
            .get(AggregateSource.SERVER)
            .await()
            .count
            .toInt()

    override suspend fun searchUsers(prefix: String, limit: Int): List<User> =
        users
            .whereGreaterThanOrEqualTo("username", prefix)
            .whereLessThan("username", prefix + PREFIX_TOP)
            .orderBy("username")
            .limit(limit.toLong())
            .get()
            .await()
            .documents
            .mapNotNull { doc -> doc.data?.let { userOf(doc.id, it) } }

    override suspend fun searchTrips(prefix: String, limit: Int): List<Trip> =
        trips
            .whereGreaterThanOrEqualTo("name", prefix)
            .whereLessThan("name", prefix + PREFIX_TOP)
            .orderBy("name")
            .limit(limit.toLong())
            .get()
            .await()
            .documents
            .mapNotNull { doc -> doc.data?.let { tripOf(doc.id, it) } }

    override suspend fun usernameTaken(username: String, exceptUserId: String): Boolean {
        val owner = db.collection(USERNAMES).document(username).get().await().getString("uid")
        return owner != null && owner != exceptUserId
    }

    override suspend fun updateAccount(id: String, username: String, email: String) {
        val names = db.collection(USERNAMES)
        db.runTransaction<Unit> { txn ->
            // Every read before the first write, as Firestore requires.
            val userRef = users.document(id)
            val oldName = txn.get(userRef).getString("username")
                ?: throw IllegalStateException("User $id does not exist")
            val newClaim = names.document(username)
            val newOwner = txn.get(newClaim).getString("uid")
            if (newOwner != null && newOwner != id) throw UsernameTakenException()
            val oldClaim = names.document(oldName)
            val oldOwner = if (oldName != username) txn.get(oldClaim).getString("uid") else null

            txn.set(newClaim, mapOf("uid" to id, "email" to email))
            if (oldName != username) {
                // Releases the old name, so no stale claim blocks it later.
                if (oldOwner == id) txn.delete(oldClaim)
                txn.update(userRef, "username", username)
            }
            Unit
        }.await()
    }

    // --- Live queries ---

    override fun observeUser(id: String): Flow<User?> = callbackFlow {
        val listener = users.document(id).addSnapshotListener { snapshot, error ->
            if (error != null) return@addSnapshotListener
            trySend(snapshot?.data?.let { userOf(id, it) })
        }
        awaitClose { listener.remove() }
    }

    override fun observeFeed(networkIds: List<String>): Flow<List<Trip>> {
        val ids = networkIds.distinct()
        if (ids.isEmpty()) return flowOf(emptyList())
        val chunks = ids.chunked(IN_QUERY_LIMIT)
        val firstPage = chunks.map { chunk ->
            trips
                .whereIn("author_id", chunk)
                .orderBy("created_at", Query.Direction.DESCENDING)
                .limit(FEED_LISTEN_SIZE.toLong())
                .asTripFlow()
        }
        // One listener per 30 followed profiles; the newest trips of the
        // whole network are always inside the union of the chunk pages,
        // so merging them keeps the live page correct.
        return if (firstPage.size == 1) {
            firstPage.first()
        } else {
            combine(firstPage) { pages -> pages.toList().mergeTrips(FEED_LISTEN_SIZE) }
        }
    }

    /** A snapshot listener over one query, mapped to its trips. */
    private fun Query.asTripFlow(): Flow<List<Trip>> = callbackFlow {
        val listener = addSnapshotListener { snapshot, error ->
            if (error != null) return@addSnapshotListener
            val trips = snapshot?.documents
                ?.mapNotNull { doc -> doc.data?.let { tripOf(doc.id, it) } }
                ?: emptyList()
            trySend(trips)
        }
        awaitClose { listener.remove() }
    }

    // --- Writes: transactions over the latest stored copy ---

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
            val changes = changedFields(userToMap(current), userToMap(updated))
            if (changes.isNotEmpty()) txn.update(users.document(id), changes)
            updated
        }.await()
    }

    // --- Profile photo (blob in Firestore, no Cloud Storage) ---

    override suspend fun setAvatarPhoto(id: String, localUri: String): String {
        val bytes = photoCompressor.compress(localUri)
        users.document(id).update(
            // The blob is the source of truth; avatar_url is cleared so a
            // legacy photo can never shadow the new one.
            mapOf("avatar_photo" to Blob.fromBytes(bytes), "avatar_url" to null)
        ).await()
        return materializeAvatar(id, bytes)
    }

    override suspend fun removeAvatarPhoto(id: String) {
        users.document(id).update(
            mapOf("avatar_photo" to FieldValue.delete(), "avatar_url" to null)
        ).await()
        withContext(Dispatchers.IO) { localAvatars(id).forEach { it.delete() } }
    }

    /**
     * Writes the local copy of the avatar that Coil loads and returns its
     * `file://` URL. Firestore keeps only the bytes; this file is this
     * device's materialisation of them, named with the CRC of the bytes
     * so a new photo never reuses the file of the previous one.
     */
    private suspend fun materializeAvatar(id: String, bytes: ByteArray): String =
        withContext(Dispatchers.IO) {
            val file = avatarFile(id, bytes)
            if (!file.exists()) {
                file.parentFile?.mkdirs()
                file.writeBytes(bytes)
                // One copy per user: drop the files of a previous photo.
                localAvatars(id).forEach { if (it != file) it.delete() }
            }
            Uri.fromFile(file).toString()
        }

    /**
     * Photo to display for one user document: the local copy of the
     * `avatar_photo` blob when there is one, or the plain `avatar_url`
     * otherwise (legacy and preview photos). The write only happens the
     * first time this device sees a photo, so every later read is just a
     * stat against the file system.
     */
    private fun avatarUrlOf(id: String, data: Map<String, Any?>): String? {
        val bytes = (data["avatar_photo"] as? Blob)?.toBytes()
            ?: return data["avatar_url"] as? String
        val file = avatarFile(id, bytes)
        if (!file.exists()) {
            runCatching {
                file.parentFile?.mkdirs()
                file.writeBytes(bytes)
                localAvatars(id).forEach { if (it != file) it.delete() }
            }
        }
        // A lost or unwritten file degrades to the initial letter, never
        // to a crash: Coil just cannot load the URL.
        return Uri.fromFile(file).toString()
    }

    /** Every local copy of the avatar of [id] on this device. */
    private fun localAvatars(id: String): List<File> =
        avatarDir().listFiles()?.filter { it.name.startsWith("$id-") } ?: emptyList()

    private fun avatarDir(): File =
        File(FirebaseApp.getInstance().applicationContext.cacheDir, "avatars")

    private fun avatarFile(id: String, bytes: ByteArray): File {
        val crc = CRC32().apply { update(bytes) }.value.toString(16)
        return File(avatarDir(), "$id-$crc.jpg")
    }

    // --- Trip photos (blobs in the trip document, no Cloud Storage) ---

    override suspend fun setTripPhoto(tripId: String, photoId: String, localUri: String): String {
        val bytes = tripPhotoCompressor.compress(localUri)
        val ref = trips.document(tripId)
        // Only the author adds photos to a trip, so the signed-in user is it.
        val authorId = auth.currentUser?.uid ?: throw IllegalStateException("Not signed in")
        db.runTransaction<Unit> { txn ->
            // Read-modify-write of photo_blobs: the new photo joins the
            // ones already stored and the merge keeps every other field.
            // It also works for a trip document that does not exist
            // yet, whose creation is saved right after its photos; the
            // author_id makes that first write owned by its author, which
            // the security rules require.
            val blobs = photoBlobsOf(txn.get(ref).data ?: emptyMap())
            txn.set(
                ref,
                mapOf(
                    "author_id" to authorId,
                    "photo_blobs" to blobs + (photoId to Blob.fromBytes(bytes))
                ),
                SetOptions.merge()
            )
            Unit
        }.await()
        // The copy this device displays; every other device builds its
        // own from the blob when it reads the trip.
        return withContext(Dispatchers.IO) { materializeTripPhoto(tripId, photoId, bytes) }
    }

    /**
     * Writes the local copy of one trip photo that Coil loads and
     * returns its `file://` URL. Firestore keeps only the bytes; this
     * file is this device's materialisation of them. A photo id is
     * never reused for other bytes, so the name needs no content hash.
     */
    private fun materializeTripPhoto(tripId: String, photoId: String, bytes: ByteArray): String {
        val file = tripPhotoFile(tripId, photoId)
        runCatching {
            if (!file.exists()) {
                file.parentFile?.mkdirs()
                file.writeBytes(bytes)
            }
        }
        // A lost or unwritten file degrades to an empty URL (the photo
        // does not load), never to a crash.
        return Uri.fromFile(file).toString()
    }

    /**
     * URL under which photo [photoId] of [tripId] is displayed on this
     * device: the local copy of its blob, written the first time this
     * device reads it (every later read is just a stat). Null when the
     * document has no blob for that photo, so the caller falls back to
     * the stored `url` (legacy and preview photos).
     */
    private fun tripPhotoUrlOf(tripId: String, photoId: String, blobs: Map<String, Any?>): String? {
        val blob = blobs[photoId] as? Blob ?: return null
        val file = tripPhotoFile(tripId, photoId)
        if (!file.exists()) {
            runCatching {
                file.parentFile?.mkdirs()
                file.writeBytes(blob.toBytes())
            }
        }
        return Uri.fromFile(file).toString()
    }

    /** Raw `photo_blobs` map of a trip document (photo id -> Blob). */
    @Suppress("UNCHECKED_CAST")
    private fun photoBlobsOf(data: Map<String, Any?>): Map<String, Any?> =
        data["photo_blobs"] as? Map<String, Any?> ?: emptyMap()

    private fun tripPhotoFile(tripId: String, photoId: String): File =
        File(
            File(FirebaseApp.getInstance().applicationContext.cacheDir, "trip-photos"),
            "$tripId-$photoId.jpg"
        )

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
                val changes = changedFields(userToMap(latest.getValue(id)), userToMap(user))
                if (changes.isNotEmpty()) txn.update(users.document(id), changes)
            }
            updated
        }.await()
    }

    override suspend fun updateTrip(id: String, transform: (Trip) -> Trip) {
        db.runTransaction<Trip> { txn ->
            val ref = trips.document(id)
            val doc = txn.get(ref)
            val current = doc.data?.let { tripOf(id, it) }
                ?: throw IllegalStateException("Trip $id does not exist")
            val updated = transform(current)
            val changes = changedFields(tripToMap(current), tripToMap(updated))
            if (changes.isNotEmpty()) txn.update(ref, changes)
            // The bytes of a photo deleted from every stop would stay in
            // the document forever: drop the blobs no photo points at.
            val kept = updated.places.flatMap { it.photos }.map { it.id }.toSet()
            val blobs = photoBlobsOf(doc.data ?: emptyMap())
            if (blobs.keys.any { it !in kept }) {
                // update replaces the whole map; a merge would keep the
                // dropped keys, because it merges nested maps key by key.
                txn.update(ref, "photo_blobs", blobs.filterKeys { it in kept })
            }
            updated
        }.await()
    }

    override suspend fun saveTrip(trip: Trip) {
        // merge: the photo blobs of a new trip are stored before its
        // document, and a plain set would wipe them out.
        trips.document(trip.id).set(tripToMap(trip), SetOptions.merge()).await()
    }

    override suspend fun deleteTrip(tripId: String) {
        trips.document(tripId).delete().await()
    }

    override suspend fun deleteUserData(userId: String) {
        val profile = users.document(userId).get().await()
        // Own trips; their photos are blobs inside them.
        deleteAll(trips.whereEqualTo("author_id", userId))
        // Traces in other people's documents. Found by query rather than
        // from the user's own lists, so stray leftovers go too.
        removeFromArrays(trips.whereArrayContains("liked_by", userId), "liked_by", userId)
        removeFromArrays(users.whereArrayContains("follower_ids", userId), "follower_ids", userId)
        removeFromArrays(users.whereArrayContains("following_ids", userId), "following_ids", userId)
        removeFromArrays(users.whereArrayContains("pending_requests", userId), "pending_requests", userId)
        // Activity list and private data (FCM tokens, notification switches).
        deleteAll(users.document(userId).collection(NOTIFICATIONS))
        db.collection(USER_PRIVATE).document(userId).delete().await()
        // The username claim, unless somebody else already holds the name.
        profile.getString("username")?.let { username ->
            val claim = db.collection(USERNAMES).document(username)
            if (claim.get().await().getString("uid") == userId) claim.delete().await()
        }
        // Last, so a failed run can be repeated from the start.
        users.document(userId).delete().await()
    }

    /** Deletes every document [query] returns, in batches. */
    private suspend fun deleteAll(query: Query) {
        query.get().await().documents.chunked(BATCH_LIMIT).forEach { chunk ->
            db.batch().apply { chunk.forEach { delete(it.reference) } }.commit().await()
        }
    }

    /** Removes [value] from the array [field] of every document [query] returns. */
    private suspend fun removeFromArrays(query: Query, field: String, value: String) {
        query.get().await().documents.chunked(BATCH_LIMIT).forEach { chunk ->
            db.batch().apply {
                chunk.forEach { update(it.reference, field, FieldValue.arrayRemove(value)) }
            }.commit().await()
        }
    }

    // --- Mappers: Firestore document maps <-> Kotlin models ---

    private fun userOf(id: String, data: Map<String, Any?>): User? {
        val username = data["username"] as? String ?: return null
        return User(
            id = id,
            username = username,
            // The e-mail is not in the public profile document: only the
            // signed-in user's own address is known, from Firebase Auth.
            email = auth.currentUser?.takeIf { it.uid == id }?.email ?: "",
            realName = data["realname"] as? String ?: "",
            avatarUrl = avatarUrlOf(id, data),
            isPrivate = data["is_private"] as? Boolean ?: false,
            followerIds = (data["follower_ids"] as? List<*>)?.mapNotNull { it as? String } ?: emptyList(),
            followingIds = (data["following_ids"] as? List<*>)?.mapNotNull { it as? String } ?: emptyList(),
            pendingFollowerRequestIds =
                (data["pending_requests"] as? List<*>)?.mapNotNull { it as? String } ?: emptyList()
        )
    }

    private fun placeOf(value: Any?, tripId: String, blobs: Map<String, Any?>): TripPlace? {
        val place = value as? Map<String, Any?> ?: return null
        val name = place["name"] as? String ?: return null
        return TripPlace(
            name = name,
            date = place["date"] as? String ?: "",
            description = place["description"] as? String ?: "",
            photos = (place["photos"] as? List<*>)?.mapNotNull { photoOf(it, tripId, blobs) }
                ?: emptyList(),
            latitude = (place["latitude"] as? Number)?.toDouble(),
            longitude = (place["longitude"] as? Number)?.toDouble(),
            kind = (place["kind"] as? String)
                ?.let { runCatching { PlaceKind.valueOf(it) }.getOrNull() }
                ?: PlaceKind.LOCALITY,
            bounds = (place["bounds"] as? Map<String, Any?>)?.let { boundsOf(it) }
        )
    }

    private fun photoOf(value: Any?, tripId: String, blobs: Map<String, Any?>): TripPhoto? {
        val photo = value as? Map<String, Any?> ?: return null
        val id = photo["id"] as? String ?: return null
        return TripPhoto(
            id = id,
            // The blob is the photo itself: its local copy wins over the
            // stored url, which only holds what is shared over http
            // (legacy and preview photos).
            url = tripPhotoUrlOf(tripId, id, blobs) ?: photo["url"] as? String ?: "",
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
        val blobs = photoBlobsOf(data)
        return Trip(
            id = id,
            name = name,
            places = (data["places"] as? List<*>)?.mapNotNull { placeOf(it, id, blobs) }
                ?: emptyList(),
            authorId = authorId,
            createdAt = (data["created_at"] as? Timestamp)?.toDate()?.time ?: 0L,
            pinColorHex = data["pin_color"] as? String ?: "#DB6637",
            likedBy = (data["liked_by"] as? List<*>)?.mapNotNull { it as? String } ?: emptyList()
        )
    }

    private fun userToMap(user: User): Map<String, Any?> = mapOf(
        "username" to user.username,
        "realname" to user.realName,
        // A file:// avatar is this device's local copy of the avatar_photo
        // blob, never stored back: only setAvatarPhoto writes the photo.
        "avatar_url" to user.avatarUrl?.takeIf { !it.startsWith("file:") },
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
        // A file:// URL is this device's local copy of the photo_blobs
        // entry and a content:// URI is a dead picker pointer: only
        // real http(s) URLs (legacy and preview photos) are stored.
        "url" to photo.url.takeIf { it.startsWith("http") },
        "description" to photo.description
    )
}

/** Size of the live first page of the feed (the one the listener keeps fresh). */
private const val FEED_LISTEN_SIZE = 20

/**
 * Merges the pages of the chunked feed query into the newest [pageSize]
 * trips: sorted by creation date (newest first) and without duplicates,
 * because one trip can only belong to one chunk.
 */
private fun List<List<Trip>>.mergeTrips(pageSize: Int): List<Trip> =
    flatten()
        .distinctBy { it.id }
        .sortedWith(compareByDescending<Trip> { it.createdAt }.thenByDescending { it.id })
        .take(pageSize)
