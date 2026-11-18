package com.ulpgc.tripping.data.model

enum class ActivityType { LIKE, FOLLOW_REQUEST, NEW_TRIP, NEW_STOP }

/**
 * One entry of the activity list (`users/{uid}/notifications`), written by
 * the notify Worker. The names are stored with the entry when it is created.
 */
data class ActivityEntry(
    val id: String,
    val type: ActivityType,
    val actorId: String,
    val actorName: String,
    val tripId: String? = null,
    val tripName: String = "",
    val placeName: String = "",
    val createdAt: Long,
    val read: Boolean
)

/** Which kinds of push notifications the user wants (`user_private/{uid}.notification_prefs`). */
data class NotificationPrefs(
    val newTrips: Boolean = true,
    val followRequests: Boolean = true,
    val likes: Boolean = true
)

/**
 * Entries shown as one row of the activity list: likes on the same trip,
 * and stops added to the same trip, are grouped (PLAN.md 5.7).
 */
data class ActivityGroup(
    /** The newest entry; type, trip and time of the row come from it. */
    val latest: ActivityEntry,
    val entries: List<ActivityEntry>
) {
    val unread: Boolean get() = entries.any { !it.read }

    /** Distinct actors, newest first. */
    val actorNames: List<String> get() = entries.map { it.actorName }.distinct()
}

/** Groups [entries] (newest first) into the rows of the activity list, keeping that order. */
fun groupActivity(entries: List<ActivityEntry>): List<ActivityGroup> =
    entries
        .groupBy { entry ->
            when (entry.type) {
                ActivityType.LIKE, ActivityType.NEW_STOP -> "${entry.type}_${entry.tripId}"
                else -> entry.id
            }
        }
        .values
        .map { group -> ActivityGroup(latest = group.first(), entries = group) }

/** The text of an activity row, e.g. `anna and 2 others liked "Iceland"`. */
fun ActivityGroup.summary(): String {
    val actors = actorNames.map { it.ifEmpty { "Someone" } }
    val who = when (actors.size) {
        1 -> actors.first()
        2 -> "${actors[0]} and 1 other"
        else -> "${actors[0]} and ${actors.size - 1} others"
    }
    val trip = "\"${latest.tripName.ifEmpty { "a trip" }}\""
    return when (latest.type) {
        ActivityType.LIKE -> "$who liked $trip"
        ActivityType.FOLLOW_REQUEST -> "$who wants to follow you"
        ActivityType.NEW_TRIP -> "$who posted a new trip $trip"
        ActivityType.NEW_STOP ->
            if (entries.size == 1) "$who added \"${latest.placeName.ifEmpty { "a stop" }}\" to $trip"
            else "$who added ${entries.size} stops to $trip"
    }
}

/** Short age of a timestamp for the activity list: "now", "5 min", "3 h", "2 d". */
fun shortAge(timestamp: Long, now: Long): String {
    val minutes = (now - timestamp).coerceAtLeast(0) / 60_000
    return when {
        minutes < 1 -> "now"
        minutes < 60 -> "$minutes min"
        minutes < 24 * 60 -> "${minutes / 60} h"
        else -> "${minutes / (24 * 60)} d"
    }
}
