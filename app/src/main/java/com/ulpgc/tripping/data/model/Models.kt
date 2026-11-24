package com.ulpgc.tripping.data.model

import java.io.Serializable
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/** User of the social network. */
data class User(
    val id: String,
    val username: String,
    val email: String,
    val avatarUrl: String? = null,
    val followerIds: List<String> = emptyList(),
    val followingIds: List<String> = emptyList(),
    /** Private profiles are only visible to their followers. */
    val isPrivate: Boolean = false,
    /** Users that asked to follow this profile and wait for an answer. */
    val pendingFollowerRequestIds: List<String> = emptyList(),
    /** Full name entered at registration, separate from the public username. */
    val realName: String = ""
)

/**
 * Photo attached to a trip. The main text of a stop is the description
 * of its [TripPlace]; a photo can optionally carry its own caption.
 *
 * [Serializable] so the draft of a trip form can be saved in the Bundle
 * of `rememberSaveable` (rotation / process death, point 25).
 */
data class TripPhoto(
    val id: String,
    val url: String,
    val description: String = ""
) : Serializable

/** Trip: the core element of the app. */
data class Trip(
    val id: String,
    val name: String,
    /** Stops of the trip; each place carries its own date and photos. */
    val places: List<TripPlace>,
    val authorId: String,
    /**
     * Moment (epoch millis) the trip was created. It drives the order of
     * the feed (newest trip first) and formats the label shown next to
     * the bubble. It is written once and never rewritten: adding a stop
     * to an old trip must not jump it to the top of the feed (point 38).
     */
    val createdAt: Long = System.currentTimeMillis(),
    /** Users that liked the trip; the last one is the like count. */
    val likedBy: List<String> = emptyList(),
    /** Color of the pins of this trip on the map, e.g. "#DB6637". */
    val pinColorHex: String = "#DB6637"
) {
    /**
     * Wall-clock time of the trip, e.g. "14:00" (HH:mm), or an empty
     * string when the creation instant is missing.
     *
     * Rendered in **UTC** so every device shows the same hour for the
     * same trip (point 38): formatting it in the timezone of the phone
     * that opens the feed made one trip show different times on
     * different phones. A document without `created_at` arrives as 0
     * (the epoch) and must not paint a bogus "00:00" / "01:00", so it
     * shows nothing at all.
     */
    val timeLabel: String
        get() = if (createdAt <= 0L) {
            ""
        } else {
            SimpleDateFormat("HH:mm", Locale.getDefault()).apply {
                timeZone = TimeZone.getTimeZone("UTC")
            }.format(Date(createdAt))
        }
}

/** A stop of the trip: name, its own date and the photos taken there. */
data class TripPlace(
    val name: String,
    /** Date of this stop, e.g. "12/03/2026"; trips can span several days. */
    val date: String = "",
    /** What happened at this stop: the default text of a place. */
    val description: String = "",
    val photos: List<TripPhoto> = emptyList(),
    /** Coordinates of the pin; places without them are not drawn on the map. */
    val latitude: Double? = null,
    val longitude: Double? = null,
    /** A town or spot, or a whole region / country. */
    val kind: PlaceKind = PlaceKind.LOCALITY,
    /** Area covered by a region or country; the map zooms to fit it. */
    val bounds: GeoBounds? = null
) : Serializable

/**
 * Size of a place. Regions and countries are full places too: their pin
 * sits in the middle of the area and the map frames the whole [GeoBounds].
 */
enum class PlaceKind { LOCALITY, REGION, COUNTRY }

/** Bounding box of an area, in degrees. Serializable: part of trip drafts. */
data class GeoBounds(
    val north: Double,
    val south: Double,
    val east: Double,
    val west: Double
) : Serializable

/** A point of the planet, in degrees (e.g. the device's own position). */
data class GeoPoint(
    val latitude: Double,
    val longitude: Double
)

/** True when the place can be drawn as a pin on the map. */
val TripPlace.hasLocation: Boolean
    get() = latitude != null && longitude != null

/**
 * What is selected on the map (docs/plan.md 5.3):
 * - [None]: no pin selected, every pin at its normal size.
 * - [TripSelected]: the first tap on a pin highlights all pins of its trip
 *   and opens the trip overview sheet.
 * - [EntrySelected]: tapping a pin of the highlighted trip again opens
 *   the detail of that single stop.
 * - [NewLocation]: a long press drops a preview pin and asks whether to
 *   add a new entry at that spot.
 */
sealed interface MapSelection {
    val tripId: String?

    data object None : MapSelection {
        override val tripId: String? = null
    }

    data class TripSelected(override val tripId: String) : MapSelection

    data class EntrySelected(override val tripId: String, val placeIndex: Int) : MapSelection

    data class NewLocation(val latitude: Double, val longitude: Double) : MapSelection {
        override val tripId: String? = null
    }
}

/**
 * Date of the first stop: the day the trip began. Feed cards and list
 * rows show it, while the trip detail shows the date of every place.
 */
val Trip.startDate: String
    get() = places.firstOrNull()?.date.orEmpty()

/**
 * Every photo of the trip, place after place (used by the feed cards of
 * Explore and the trip rows of a profile).
 */
val Trip.allPhotos: List<TripPhoto>
    get() = places.flatMap { it.photos }

/**
 * Compact label of the visited places for feed cards and list rows, e.g.
 * "Las Palmas GC · +2" when the trip crosses more than one place.
 */
val Trip.placesLabel: String
    get() = places.firstOrNull()?.name.orEmpty() +
        if (places.size > 1) " · +${places.size - 1}" else ""

/**
 * Possible failures when saving the profile data from Settings.
 * WRONG_PASSWORD and EMAIL_TAKEN belong to the e-mail change, which is
 * applied to Firebase Auth first (see `AuthRepository.updateEmail`).
 */
enum class ProfileEditError {
    EMPTY_USERNAME,
    USERNAME_TAKEN,
    INVALID_EMAIL,
    EMAIL_TAKEN,
    WRONG_PASSWORD,
    SAVE_FAILED
}

/**
 * Possible failures when changing the password from Settings. The first
 * three are detected before or during the Firebase Auth request; FAILED
 * covers everything else (no network, session expired...).
 */
enum class PasswordChangeError { WRONG_CURRENT, TOO_SHORT, MISMATCH, FAILED }

/** Why "Delete account" in Settings did not finish. */
enum class AccountDeletionError { WRONG_PASSWORD, FAILED }

/** Progress of "Delete account" in Settings. */
sealed interface AccountDeletion {
    data object Idle : AccountDeletion
    data object InProgress : AccountDeletion
    data class Failed(val error: AccountDeletionError) : AccountDeletion

    /** Everything is gone; the session ends and the app shows Login. */
    data object Done : AccountDeletion
}

/**
 * Global UI state exposed by [com.ulpgc.tripping.ui.viewmodel.AppViewModel].
 *
 * The users and trips in it are a **cache of loaded documents**, never a
 * copy of the database (point 17): lists arrive as server-side pages and
 * lookups fetch the document they need.
 *
 * @param query current text of the search bar in the Explore tab.
 * @param feed trips of the feed (me + followed profiles), newest first,
 * already paginated: it grows with `loadMoreFeed`.
 * @param feedLoading true while the next page of the feed is fetched.
 * @param feedEnd true when the feed has no more pages.
 * @param feedPageError true when fetching a feed page failed, so the
 * footer can offer a retry instead of failing silently.
 * @param peopleResults people found by the current search (server-side
 * prefix query, without the logged-in user, point 5).
 * @param tripResults trips found by the current search (server-side
 * prefix query over trip names).
 * @param searchLoading true while a search is in flight.
 * @param profileTripsLoading / profileTripsEnd / profileTripsError
 * pagination of the trip list of the profile being opened.
 * @param postCounts exact number of trips of a profile (the "posts"
 * stat), counted on the server without downloading the trips.
 * @param loadingIds ids of the users/trips a screen is still fetching.
 * @param failedIds ids whose fetch failed: the screen shows an error
 * with retry instead of "not found".
 * @param mapSelection pin selection of the Map tab.
 * @param isLoading true while the session data is being read; the screens
 * show a spinner instead of a blank page until it turns false.
 * @param loadError true when the data load failed (Firestore unreachable:
 * no network or permissions), so the screens can render an error instead
 * of a blank page.
 * @param myTripsLoaded true once the own trips for the map have been
 * fetched, so the map can tell "no trips yet" apart from "still loading".
 * @param writeError true when a background save failed (like, follow,
 * delete, privacy switch...); the app warns the user once and resets it
 * with `clearWriteError`.
 * @param undoNotice snackbar offering to undo the last removal, or null.
 * @param savedNotice snackbar confirming the last saved trip or stop, or null.
 */
data class AppUiState(
    val currentUserId: String,
    val users: List<User>,
    val trips: List<Trip>,
    val query: String = "",
    val feed: List<Trip> = emptyList(),
    val feedLoading: Boolean = false,
    val feedEnd: Boolean = false,
    val feedPageError: Boolean = false,
    val peopleResults: List<User> = emptyList(),
    val tripResults: List<Trip> = emptyList(),
    val searchLoading: Boolean = false,
    val profileTripsLoading: Boolean = false,
    val profileTripsEnd: Boolean = false,
    val profileTripsError: Boolean = false,
    val postCounts: Map<String, Int> = emptyMap(),
    val loadingIds: Set<String> = emptySet(),
    val failedIds: Set<String> = emptySet(),
    val mapSelection: MapSelection = MapSelection.None,
    val myTripsLoaded: Boolean = false,
    val isLoading: Boolean = true,
    val loadError: Boolean = false,
    val writeError: Boolean = false,
    /** Activity list of the logged-in user, newest first (live). */
    val activity: List<ActivityEntry> = emptyList(),
    val notificationPrefs: NotificationPrefs = NotificationPrefs(),
    val undoNotice: UndoNotice? = null,
    val savedNotice: SavedNotice? = null,
    val accountDeletion: AccountDeletion = AccountDeletion.Idle
)

/**
 * Snackbar after saving a new trip or stop: it confirms the save and offers
 * "Add another stop", which opens the Add menu for the same trip, so a trip
 * with several stops is logged without going through the menu every time.
 *
 * @param id tells two notices with the same text apart.
 * @param tripId the trip the next stop is added to.
 */
data class SavedNotice(val id: Long, val tripId: String, val message: NoticeText)

/**
 * Snackbar with "Undo" after a removal (a deleted trip, the removed profile
 * photo, a declined follow request). The screens show the removal at once,
 * but it only reaches Firestore once the snackbar is gone, so "Undo" simply
 * puts the item back.
 *
 * @param id tells two notices with the same text apart, so each one gets
 * its own snackbar and a late answer to an old one is ignored.
 */
data class UndoNotice(val id: Long, val message: NoticeText)

/**
 * What a snackbar notice says. The screen puts it into words from the
 * string resources, so the ViewModel stays free of UI texts.
 */
sealed interface NoticeText {
    data class TripSaved(val tripName: String) : NoticeText
    data class StopAdded(val tripName: String) : NoticeText
    data class TripDeleted(val tripName: String) : NoticeText
    data object AvatarRemoved : NoticeText

    /** [username] is null when the requester's profile is not loaded. */
    data class RequestDeclined(val username: String?) : NoticeText
}
