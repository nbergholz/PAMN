package com.ulpgc.tripping.data.remote

import com.google.firebase.auth.FirebaseAuth
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

/** Address of the notify Worker in `notify-worker/` (push_plan.md). */
private const val NOTIFY_URL = "https://tripping-notify.n1klasb.workers.dev/notify"

private const val TIMEOUT_MS = 10_000

/** An event other users are notified about. */
sealed interface PushEvent {
    data class Like(val tripId: String) : PushEvent
    data class FollowRequest(val targetUserId: String) : PushEvent
    data class NewTrip(val tripId: String) : PushEvent
    data class NewStop(val tripId: String, val placeIndex: Int) : PushEvent
}

/**
 * Reports an event to the notify Worker, which checks it in Firestore and
 * pushes it to the recipient's devices. Called only after the change itself
 * was saved.
 */
fun interface PushNotifier {
    suspend fun notify(event: PushEvent)
}

/** [PushNotifier] that posts the event with the Firebase ID token of the signed-in user. */
class WorkerPushNotifier : PushNotifier {

    override suspend fun notify(event: PushEvent) {
        val user = FirebaseAuth.getInstance().currentUser ?: return
        val idToken = user.getIdToken(false).await().token ?: return
        val body = when (event) {
            is PushEvent.Like -> JSONObject().put("type", "LIKE").put("tripId", event.tripId)
            is PushEvent.FollowRequest ->
                JSONObject().put("type", "FOLLOW_REQUEST").put("targetUserId", event.targetUserId)
            is PushEvent.NewTrip -> JSONObject().put("type", "NEW_TRIP").put("tripId", event.tripId)
            is PushEvent.NewStop ->
                JSONObject().put("type", "NEW_STOP").put("tripId", event.tripId).put("placeIndex", event.placeIndex)
        }
        withContext(Dispatchers.IO) {
            val connection = URL(NOTIFY_URL).openConnection() as HttpURLConnection
            try {
                connection.requestMethod = "POST"
                connection.connectTimeout = TIMEOUT_MS
                connection.readTimeout = TIMEOUT_MS
                connection.doOutput = true
                connection.setRequestProperty("Authorization", "Bearer $idToken")
                connection.setRequestProperty("Content-Type", "application/json")
                connection.outputStream.use { it.write(body.toString().toByteArray()) }
                // Reading the status sends the request; the answer itself is not needed.
                connection.responseCode
            } finally {
                connection.disconnect()
            }
        }
    }
}
