package com.ulpgc.tripping.notifications

import android.Manifest
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.compose.ui.graphics.toArgb
import androidx.core.app.NotificationChannelCompat
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.ulpgc.tripping.MainActivity
import com.ulpgc.tripping.R
import com.ulpgc.tripping.ui.theme.Orange

private const val CHANNEL_NEW_TRIPS = "new_trips"
private const val CHANNEL_LIKES = "likes"
private const val CHANNEL_FOLLOW_REQUESTS = "follow_requests"
private const val EXTRA_TYPE = "push_type"
private const val EXTRA_TRIP_ID = "push_trip_id"

/** Screen a tapped notification opens (docs/plan.md 5.7). */
sealed interface PushTarget {
    data class Trip(val tripId: String) : PushTarget
    data object FollowRequests : PushTarget
}

/** The target of a notification tap that started or reached [MainActivity], if any. */
fun pushTargetOf(intent: Intent): PushTarget? = when (intent.getStringExtra(EXTRA_TYPE)) {
    "LIKE", "NEW_TRIP", "NEW_STOP" -> intent.getStringExtra(EXTRA_TRIP_ID)?.let(PushTarget::Trip)
    "FOLLOW_REQUEST" -> PushTarget.FollowRequests
    else -> null
}

/**
 * Shows a data message of the notify Worker. The tag groups repeats: a new
 * like on the same trip, or a new stop of the same trip, replaces the
 * previous notification.
 */
fun showPush(context: Context, data: Map<String, String>) {
    val type = data["type"]
    val actor = data["actor_name"].orEmpty()
    val tripId = data["trip_id"].orEmpty()
    val tripName = data["trip_name"].orEmpty()
    val (channel, tag, title, text) = when (type) {
        "NEW_TRIP" -> PushContent(
            CHANNEL_NEW_TRIPS, "trip_$tripId",
            context.getString(R.string.push_title_new_trip),
            context.getString(R.string.activity_new_trip, actor, tripName)
        )
        "NEW_STOP" -> PushContent(
            CHANNEL_NEW_TRIPS, "trip_$tripId",
            context.getString(R.string.push_title_new_stop),
            context.getString(R.string.activity_new_stop, actor, data["place_name"].orEmpty(), tripName)
        )
        "LIKE" -> PushContent(
            CHANNEL_LIKES, "like_$tripId",
            context.getString(R.string.push_title_like),
            context.getString(R.string.push_like, actor, tripName)
        )
        "FOLLOW_REQUEST" -> PushContent(
            CHANNEL_FOLLOW_REQUESTS, "followRequest_${data["actor_id"]}",
            context.getString(R.string.push_title_follow_request),
            context.getString(R.string.activity_follow_request, actor)
        )
        else -> return
    }
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
        ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
    ) return

    val manager = NotificationManagerCompat.from(context)
    manager.createNotificationChannelsCompat(
        listOf(
            NotificationChannelCompat.Builder(CHANNEL_NEW_TRIPS, NotificationManagerCompat.IMPORTANCE_HIGH)
                .setName(context.getString(R.string.channel_new_trips)).build(),
            NotificationChannelCompat.Builder(CHANNEL_LIKES, NotificationManagerCompat.IMPORTANCE_HIGH)
                .setName(context.getString(R.string.channel_likes)).build(),
            NotificationChannelCompat.Builder(CHANNEL_FOLLOW_REQUESTS, NotificationManagerCompat.IMPORTANCE_HIGH)
                .setName(context.getString(R.string.channel_follow_requests)).build()
        )
    )

    val open = Intent(context, MainActivity::class.java)
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        .putExtra(EXTRA_TYPE, type)
        .putExtra(EXTRA_TRIP_ID, tripId)
    val pendingIntent = PendingIntent.getActivity(
        context, tag.hashCode(), open, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
    )
    // Shown instead of the details on a locked phone that hides private content.
    val publicVersion = baseBuilder(context, channel).setContentTitle(context.getString(R.string.push_public_title)).build()

    manager.notify(
        tag,
        0,
        baseBuilder(context, channel)
            .setContentTitle(title)
            .setContentText(text)
            .setContentIntent(pendingIntent)
            .setAutoCancel(true)
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .setPublicVersion(publicVersion)
            .build()
    )
}

private data class PushContent(val channel: String, val tag: String, val title: String, val text: String)

private fun baseBuilder(context: Context, channel: String) = NotificationCompat.Builder(context, channel)
    .setSmallIcon(R.drawable.ic_notification)
    .setColor(Orange.toArgb())
    .setPriority(NotificationCompat.PRIORITY_HIGH)
