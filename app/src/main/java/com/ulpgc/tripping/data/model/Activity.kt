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
 * and stops added to the same trip, are grouped (docs/plan.md 5.7).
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

/**
 * What an activity row says, e.g. `anna and 2 others liked "Iceland"`. The
 * screen puts it into words from the string resources; here only the parts
 * are worked out, so the grouping rules can be tested on the JVM.
 *
 * @param firstActor the newest actor, empty when the entry has no name.
 * @param otherActors how many other people did the same.
 * @param tripName empty when the entry has no trip name.
 * @param placeName the stop's name (new stops only), may be empty.
 * @param stopCount how many stops were added (new stops only).
 */
data class ActivitySummary(
    val type: ActivityType,
    val firstActor: String,
    val otherActors: Int,
    val tripName: String,
    val placeName: String,
    val stopCount: Int
)

fun ActivityGroup.summary(): ActivitySummary {
    val actors = actorNames
    return ActivitySummary(
        type = latest.type,
        firstActor = actors.first(),
        otherActors = actors.size - 1,
        tripName = latest.tripName,
        placeName = latest.placeName,
        stopCount = entries.size
    )
}

/** Unit of [ShortAge]. */
enum class AgeUnit { NOW, MINUTES, HOURS, DAYS }

/** Short age of an activity entry: [value] is unused for [AgeUnit.NOW]. */
data class ShortAge(val value: Long, val unit: AgeUnit)

/** Age of a timestamp for the activity list: now, minutes, hours or days. */
fun shortAge(timestamp: Long, now: Long): ShortAge {
    val minutes = (now - timestamp).coerceAtLeast(0) / 60_000
    return when {
        minutes < 1 -> ShortAge(0, AgeUnit.NOW)
        minutes < 60 -> ShortAge(minutes, AgeUnit.MINUTES)
        minutes < 24 * 60 -> ShortAge(minutes / 60, AgeUnit.HOURS)
        else -> ShortAge(minutes / (24 * 60), AgeUnit.DAYS)
    }
}
