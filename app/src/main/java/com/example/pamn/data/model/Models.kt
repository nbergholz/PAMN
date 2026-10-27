package com.example.pamn.data.model

/** User of the social network. */
data class User(
    val id: String,
    val username: String,
    val email: String,
    val avatarUrl: String? = null,
    val followerIds: List<String> = emptyList(),
    val followingIds: List<String> = emptyList()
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
    val place: String,
    val authorId: String,
    val time: String,
    val date: String,
    val photos: List<TripPhoto> = emptyList(),
    val description: String = ""
)

/**
 * Global UI state exposed by [com.example.pamn.ui.viewmodel.AppViewModel].
 *
 * @param query current text of the search bar in the Explore tab.
 * @param darkTheme dark-mode choice from Settings; `null` means "follow the
 *   system setting" until the user picks one explicitly.
 */
data class AppUiState(
    val currentUserId: String,
    val users: List<User>,
    val trips: List<Trip>,
    val query: String = "",
    val darkTheme: Boolean? = null
)
