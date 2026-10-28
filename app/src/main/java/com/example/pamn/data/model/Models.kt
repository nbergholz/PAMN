package com.example.pamn.data.model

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
    val pendingFollowerRequestIds: List<String> = emptyList()
)

/** Photo attached to a trip. */
data class TripPhoto(
    val id: String,
    val url: String
)

/** Trip: the core element of the app. */
data class Trip(
    val id: String,
    val name: String,
    /** Places visited during the trip; a trip can cross several of them. */
    val places: List<String>,
    val authorId: String,
    val time: String,
    val date: String,
    val photos: List<TripPhoto> = emptyList(),
    val description: String = ""
)

/**
 * Compact label of the visited places for feed cards and list rows, e.g.
 * "Las Palmas GC · +2" when the trip crosses more than one place.
 */
val Trip.placesLabel: String
    get() = places.firstOrNull().orEmpty() +
        if (places.size > 1) " · +${places.size - 1}" else ""

/** Possible failures when saving the profile data from Settings. */
enum class ProfileEditError { EMPTY_USERNAME, USERNAME_TAKEN, INVALID_EMAIL }

/** Possible failures when changing the password from Settings. */
enum class PasswordChangeError { WRONG_CURRENT, TOO_SHORT, MISMATCH }

/**
 * Global UI state exposed by [com.example.pamn.ui.viewmodel.AppViewModel].
 *
 * @param query current text of the search bar in the Explore tab.
 */
data class AppUiState(
    val currentUserId: String,
    val users: List<User>,
    val trips: List<Trip>,
    val query: String = ""
)
