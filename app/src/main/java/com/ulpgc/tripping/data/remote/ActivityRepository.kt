package com.ulpgc.tripping.data.remote

import com.google.firebase.Timestamp
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.SetOptions
import com.ulpgc.tripping.data.model.ActivityEntry
import com.ulpgc.tripping.data.model.ActivityType
import com.ulpgc.tripping.data.model.NotificationPrefs
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.tasks.await
import java.util.Date
import java.util.concurrent.TimeUnit

/** Entries older than this are not loaded (docs/data-model.md). */
private val ACTIVITY_MAX_AGE_MS = TimeUnit.DAYS.toMillis(30)

private const val ACTIVITY_LIMIT = 100L

/** The activity list and the notification preferences of a user (notify-worker/README.md). */
interface ActivityRepository {
    /** Entries of the last 30 days, newest first, updated live. */
    fun observeEntries(userId: String): Flow<List<ActivityEntry>>

    fun observePrefs(userId: String): Flow<NotificationPrefs>

    suspend fun markRead(userId: String, entryIds: List<String>)

    suspend fun savePrefs(userId: String, prefs: NotificationPrefs)
}

class FirebaseActivityRepository : ActivityRepository {

    private val db get() = FirebaseFirestore.getInstance()

    private fun entries(userId: String) = db.collection("users").document(userId).collection("notifications")

    private fun privateDoc(userId: String) = db.collection(USER_PRIVATE).document(userId)

    override fun observeEntries(userId: String): Flow<List<ActivityEntry>> = callbackFlow {
        val since = Timestamp(Date(System.currentTimeMillis() - ACTIVITY_MAX_AGE_MS))
        val listener = entries(userId)
            .whereGreaterThan("created_at", since)
            .orderBy("created_at", Query.Direction.DESCENDING)
            .limit(ACTIVITY_LIMIT)
            .addSnapshotListener { snapshot, error ->
                if (error != null) return@addSnapshotListener
                trySend(snapshot?.documents.orEmpty().mapNotNull { doc -> doc.data?.let { entryOf(doc.id, it) } })
            }
        awaitClose { listener.remove() }
    }

    override fun observePrefs(userId: String): Flow<NotificationPrefs> = callbackFlow {
        val listener = privateDoc(userId).addSnapshotListener { snapshot, error ->
            if (error != null) return@addSnapshotListener
            val prefs = snapshot?.get("notification_prefs") as? Map<*, *>
            trySend(
                NotificationPrefs(
                    newTrips = prefs?.get("new_trips") != false,
                    followRequests = prefs?.get("follow_requests") != false,
                    likes = prefs?.get("likes") != false
                )
            )
        }
        awaitClose { listener.remove() }
    }

    override suspend fun markRead(userId: String, entryIds: List<String>) {
        if (entryIds.isEmpty()) return
        val batch = db.batch()
        entryIds.forEach { batch.update(entries(userId).document(it), "read", true) }
        batch.commit().await()
    }

    override suspend fun savePrefs(userId: String, prefs: NotificationPrefs) {
        val values = mapOf(
            "new_trips" to prefs.newTrips,
            "follow_requests" to prefs.followRequests,
            "likes" to prefs.likes
        )
        privateDoc(userId).set(mapOf("notification_prefs" to values), SetOptions.merge()).await()
    }

    private fun entryOf(id: String, data: Map<String, Any?>): ActivityEntry? {
        val type = (data["type"] as? String)?.let { runCatching { ActivityType.valueOf(it) }.getOrNull() } ?: return null
        return ActivityEntry(
            id = id,
            type = type,
            actorId = data["actor_id"] as? String ?: return null,
            actorName = data["actor_name"] as? String ?: "",
            tripId = data["trip_id"] as? String,
            tripName = data["trip_name"] as? String ?: "",
            placeName = data["place_name"] as? String ?: "",
            createdAt = (data["created_at"] as? Timestamp)?.toDate()?.time ?: 0L,
            read = data["read"] as? Boolean ?: false
        )
    }
}
