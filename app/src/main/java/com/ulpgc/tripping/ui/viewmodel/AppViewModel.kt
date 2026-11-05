package com.ulpgc.tripping.ui.viewmodel

import androidx.lifecycle.ViewModel
import com.ulpgc.tripping.data.SampleData
import com.ulpgc.tripping.data.model.AppUiState
import com.ulpgc.tripping.data.model.MapSelection
import com.ulpgc.tripping.data.model.PasswordChangeError
import com.ulpgc.tripping.data.model.ProfileEditError
import com.ulpgc.tripping.data.model.Trip
import com.ulpgc.tripping.data.model.TripPhoto
import com.ulpgc.tripping.data.model.TripPlace
import com.ulpgc.tripping.data.model.User
import com.ulpgc.tripping.data.remote.MockProfilePhotoStore
import com.ulpgc.tripping.data.remote.NominatimGeocoder
import com.ulpgc.tripping.data.remote.PhotonPlaceSearch
import com.ulpgc.tripping.data.remote.PlaceGeocoder
import com.ulpgc.tripping.data.remote.PlaceResult
import com.ulpgc.tripping.data.remote.PlaceSearch
import com.ulpgc.tripping.data.remote.ProfilePhotoStore
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/**
 * ViewModel shared by the Explore, Map and Profile screens (MVVM).
 *
 * It holds the whole UI state in a single [StateFlow] and exposes
 * intent-style actions so the composables stay stateless and previewable.
 */
class AppViewModel(
    private val geocoder: PlaceGeocoder = NominatimGeocoder(),
    private val placeSearch: PlaceSearch = PhotonPlaceSearch(),
    private val photoStore: ProfilePhotoStore = MockProfilePhotoStore()
) : ViewModel() {

    private val _uiState = MutableStateFlow(SampleData.initialState())
    val uiState: StateFlow<AppUiState> = _uiState.asStateFlow()

    // --- Lookups ---

    fun userById(id: String): User? = _uiState.value.users.find { it.id == id }

    fun usernameOf(userId: String): String = userById(userId)?.username ?: ""

    fun tripsOf(userId: String): List<Trip> =
        _uiState.value.trips.filter { it.authorId == userId }

    fun usersByIds(ids: List<String>): List<User> =
        ids.mapNotNull { id -> userById(id) }

    fun currentUser(): User? = userById(_uiState.value.currentUserId)

    fun tripById(id: String): Trip? = _uiState.value.trips.find { it.id == id }

    // --- Search (Explore tab) ---

    fun onSearchQuery(query: String) = _uiState.update { it.copy(query = query) }

    /**
     * Attaches a photo picked with the system photo picker to one place of
     * a trip. Each stop of an itinerary keeps its own gallery.
     */
    fun addTripPhoto(tripId: String, placeIndex: Int, photoUrl: String) {
        val photo = TripPhoto(id = "up_${System.currentTimeMillis()}", url = photoUrl)
        _uiState.update { state ->
            state.copy(
                trips = state.trips.map { trip ->
                    if (trip.id != tripId) {
                        trip
                    } else {
                        trip.copy(
                            places = trip.places.mapIndexed { index, place ->
                                if (index == placeIndex) {
                                    place.copy(photos = place.photos + photo)
                                } else {
                                    place
                                }
                            }
                        )
                    }
                }
            )
        }
    }

    /**
     * Saves the edited content of a trip from the edit screen: name and
     * the whole list of stops (places with their photos and captions).
     */
    fun updateTrip(tripId: String, name: String, places: List<TripPlace>) {
        _uiState.update { state ->
            val selection = state.mapSelection
            state.copy(
                trips = state.trips.map { trip ->
                    if (trip.id == tripId) {
                        trip.copy(name = name, places = places)
                    } else {
                        trip
                    }
                },
                // A selected stop that no longer exists falls back to its trip.
                mapSelection = if (
                    selection is MapSelection.EntrySelected &&
                    selection.tripId == tripId &&
                    selection.placeIndex >= places.size
                ) {
                    MapSelection.TripSelected(tripId)
                } else {
                    selection
                }
            )
        }
    }

    /** Removes a trip from the feed and from the profile of its author. */
    fun deleteTrip(tripId: String) {
        _uiState.update { state ->
            state.copy(
                trips = state.trips.filterNot { it.id == tripId },
                mapSelection = if (state.mapSelection.tripId == tripId) {
                    MapSelection.None
                } else {
                    state.mapSelection
                }
            )
        }
    }

    // --- Map screen ---

    /**
     * Tap on a pin of the map (PLAN.md 5.3). The first tap highlights the
     * whole trip; once that trip is highlighted, tapping one of its pins
     * opens the detail of that stop. Pins of another trip start over.
     */
    fun onPinClick(tripId: String, placeIndex: Int) {
        _uiState.update { state ->
            state.copy(
                mapSelection = if (state.mapSelection.tripId == tripId) {
                    MapSelection.EntrySelected(tripId, placeIndex)
                } else {
                    MapSelection.TripSelected(tripId)
                }
            )
        }
    }

    /** Goes back from the detail of a stop to the overview of its trip. */
    fun selectTripOnMap(tripId: String) =
        _uiState.update { it.copy(mapSelection = MapSelection.TripSelected(tripId)) }

    /** Tap on an empty spot of the map or the sheet swiped away. */
    fun clearMapSelection() =
        _uiState.update { it.copy(mapSelection = MapSelection.None) }

    /** Long press on the map: drops a preview pin at that spot. */
    fun onMapLongPress(latitude: Double, longitude: Double) =
        _uiState.update { it.copy(mapSelection = MapSelection.NewLocation(latitude, longitude)) }

    /** Suggested name for a spot of the map (reverse geocoding). */
    suspend fun lookUpPlaceName(latitude: Double, longitude: Double): String? =
        geocoder.placeName(latitude, longitude)

    /** Text search for places; places near the bias point come first. */
    suspend fun searchPlaces(query: String, biasLatitude: Double?, biasLongitude: Double?): List<PlaceResult> =
        placeSearch.search(query.trim(), biasLatitude, biasLongitude)

    // --- Creating trips and entries (Add Trip / Entry menu) ---

    /**
     * Creates a trip of the logged-in user with its first stop. The trip
     * goes to the top of the feed and its new pin is selected on the map.
     *
     * @return the id of the new trip.
     */
    fun createTrip(name: String, pinColorHex: String, firstPlace: TripPlace): String {
        val tripId = "t_${System.currentTimeMillis()}"
        _uiState.update { state ->
            val trip = Trip(
                id = tripId,
                name = name.trim(),
                places = listOf(firstPlace),
                authorId = state.currentUserId,
                time = currentTime(),
                pinColorHex = pinColorHex
            )
            state.copy(
                trips = listOf(trip) + state.trips,
                mapSelection = MapSelection.EntrySelected(tripId, 0)
            )
        }
        return tripId
    }

    /**
     * Adds a new stop to an existing trip. The trip moves to the top of the
     * feed (newest activity first) and the new pin is selected on the map.
     */
    fun addPlaceToTrip(tripId: String, place: TripPlace) {
        _uiState.update { state ->
            val trip = state.trips.find { it.id == tripId } ?: return@update state
            val updated = trip.copy(places = trip.places + place, time = currentTime())
            state.copy(
                trips = listOf(updated) + state.trips.filterNot { it.id == tripId },
                mapSelection = MapSelection.EntrySelected(tripId, updated.places.lastIndex)
            )
        }
    }

    private fun currentTime(): String =
        SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date())

    /** True when the logged-in user liked the trip. */
    fun hasLiked(trip: Trip): Boolean =
        trip.likedBy.contains(uiState.value.currentUserId)

    /** Adds or removes the like of the logged-in user on a trip. */
    fun toggleLike(tripId: String) {
        _uiState.update { s ->
            s.copy(
                trips = s.trips.map { trip ->
                    if (trip.id == tripId) {
                        val me = s.currentUserId
                        trip.copy(
                            likedBy = if (trip.likedBy.contains(me)) {
                                trip.likedBy - me
                            } else {
                                trip.likedBy + me
                            }
                        )
                    } else {
                        trip
                    }
                }
            )
        }
    }

    /**
     * Users whose username *starts with* [query], ignoring case.
     * Runs on every keystroke, so the results update reactively while typing.
     */
    fun searchUsers(query: String): List<User> {
        val q = query.trim()
        if (q.isEmpty()) return emptyList()
        return _uiState.value.users.filter { it.username.startsWith(q, ignoreCase = true) }
    }

    /** Trips the current user is allowed to see, optionally prefix-filtered. */
    fun searchTrips(query: String): List<Trip> {
        val state = _uiState.value
        val visible = state.trips.filter { trip -> canSeeProfileContent(trip.authorId) }
        val q = query.trim()
        if (q.isEmpty()) return visible
        return visible.filter { trip ->
            trip.name.startsWith(q, ignoreCase = true) ||
                trip.places.any { it.name.startsWith(q, ignoreCase = true) } ||
                usernameOf(trip.authorId).startsWith(q, ignoreCase = true)
        }
    }

    // --- Settings screen ---

    /**
     * Mock password of the account. It only lives in memory: with the real
     * backend it will be handled by Firebase Auth and never stored here.
     */
    private var accountPassword: String = "123456"

    /** Saves username / e-mail of the logged-in user, or explains the failure. */
    fun updateProfile(username: String, email: String): ProfileEditError? {
        val state = _uiState.value
        val name = username.trim()
        val mail = email.trim()
        if (name.isEmpty()) return ProfileEditError.EMPTY_USERNAME
        if (!mail.contains("@") || !mail.contains(".")) return ProfileEditError.INVALID_EMAIL
        if (state.users.any { it.id != state.currentUserId && it.username.equals(name, true) }) {
            return ProfileEditError.USERNAME_TAKEN
        }
        _uiState.update { s ->
            s.copy(
                users = s.users.map { user ->
                    if (user.id == s.currentUserId) user.copy(username = name, email = mail)
                    else user
                }
            )
        }
        return null
    }

    /** Validates and replaces the mock password of the account. */
    fun changePassword(current: String, newPassword: String, confirm: String): PasswordChangeError? {
        if (current != accountPassword) return PasswordChangeError.WRONG_CURRENT
        if (newPassword.length < 6) return PasswordChangeError.TOO_SHORT
        if (newPassword != confirm) return PasswordChangeError.MISMATCH
        accountPassword = newPassword
        return null
    }

    /**
     * Makes the photo picked at [localUri] the profile photo of the
     * logged-in user. The [photoStore] saves it first and returns the URL
     * every other user loads it from.
     */
    suspend fun setProfilePhoto(localUri: String) {
        val meId = _uiState.value.currentUserId
        val url = photoStore.upload(meId, localUri)
        updateUser(meId) { it.copy(avatarUrl = url) }
    }

    /** Removes the profile photo; the avatar shows the initial again. */
    fun removeProfilePhoto() {
        updateUser(_uiState.value.currentUserId) { it.copy(avatarUrl = null) }
    }

    /**
     * Turns the private/public switch of Settings on or off.
     *
     * Going public opens the profile and **accepts every pending follow
     * request automatically**, so the requests banner disappears and the
     * requesters start following the logged-in user.
     */
    fun setProfilePrivate(isPrivate: Boolean) {
        _uiState.update { s ->
            val me = s.users.find { it.id == s.currentUserId } ?: return@update s
            if (me.isPrivate == isPrivate) return@update s
            if (isPrivate) {
                s.copy(
                    users = s.users.map { user ->
                        if (user.id == me.id) user.copy(isPrivate = true) else user
                    }
                )
            } else {
                val requesters = me.pendingFollowerRequestIds
                s.copy(
                    users = s.users.map { user ->
                        when {
                            user.id == me.id -> user.copy(
                                isPrivate = false,
                                pendingFollowerRequestIds = emptyList(),
                                followerIds = (user.followerIds + requesters).distinct()
                            )
                            requesters.contains(user.id) -> user.copy(
                                followingIds = (user.followingIds + me.id).distinct()
                            )
                            else -> user
                        }
                    }
                )
            }
        }
    }

    /**
     * Visibility rule: your own profile and public profiles are always
     * visible; a private profile is only visible to its followers.
     */
    fun canSeeProfileContent(ownerId: String): Boolean {
        val state = _uiState.value
        val owner = state.users.find { it.id == ownerId } ?: return true
        if (!owner.isPrivate) return true
        if (owner.id == state.currentUserId) return true
        return state.users.find { it.id == state.currentUserId }
            ?.followingIds
            ?.contains(ownerId) == true
    }

    // --- Follow / unfollow / follow requests ---

    private fun updateUser(id: String, transform: (User) -> User) {
        _uiState.update { s ->
            s.copy(users = s.users.map { if (it.id == id) transform(it) else it })
        }
    }

    fun isFollowing(targetId: String): Boolean {
        val me = currentUser() ?: return false
        return me.followingIds.contains(targetId)
    }

    /**
     * Follow button action:
     * - if you already follow [targetId], unfollows immediately;
     * - public profiles are followed immediately;
     * - private profiles receive a follow *request* that their owner must
     *   accept before you become a follower.
     */
    fun toggleFollow(targetId: String) {
        val state = _uiState.value
        val meId = state.currentUserId
        if (targetId == meId) return
        val me = state.users.find { it.id == meId } ?: return
        val target = state.users.find { it.id == targetId } ?: return

        if (me.followingIds.contains(targetId)) {
            updateUser(meId) { it.copy(followingIds = it.followingIds - targetId) }
            updateUser(targetId) { it.copy(followerIds = it.followerIds - meId) }
            return
        }
        if (target.isPrivate) {
            if (!target.pendingFollowerRequestIds.contains(meId)) {
                updateUser(targetId) {
                    it.copy(pendingFollowerRequestIds = it.pendingFollowerRequestIds + meId)
                }
            }
            return
        }
        updateUser(meId) { it.copy(followingIds = me.followingIds + targetId) }
        updateUser(targetId) { it.copy(followerIds = target.followerIds + meId) }
    }

    /** True while the logged-in user's request on [targetId] waits for an answer. */
    fun hasPendingRequest(targetId: String): Boolean =
        userById(targetId)
            ?.pendingFollowerRequestIds
            ?.contains(_uiState.value.currentUserId) == true

    /** Withdraws a follow request that has not been answered yet. */
    fun cancelFollowRequest(targetId: String) {
        val meId = _uiState.value.currentUserId
        updateUser(targetId) {
            it.copy(pendingFollowerRequestIds = it.pendingFollowerRequestIds - meId)
        }
    }

    /**
     * Users that asked to follow the logged-in user, in order.
     * Public profiles do not use follow requests, so nothing can pend.
     */
    fun pendingRequestsForMe(): List<User> {
        val me = currentUser() ?: return emptyList()
        if (!me.isPrivate) return emptyList()
        return usersByIds(me.pendingFollowerRequestIds)
    }

    /** Accepts a request: the requester starts following the logged-in user. */
    fun acceptFollowRequest(requesterId: String) {
        val meId = _uiState.value.currentUserId
        updateUser(meId) {
            it.copy(
                pendingFollowerRequestIds = it.pendingFollowerRequestIds - requesterId,
                followerIds = it.followerIds + requesterId
            )
        }
        updateUser(requesterId) { it.copy(followingIds = it.followingIds + meId) }
    }

    /** Rejects a request without connecting the two users. */
    fun declineFollowRequest(requesterId: String) {
        val meId = _uiState.value.currentUserId
        updateUser(meId) {
            it.copy(pendingFollowerRequestIds = it.pendingFollowerRequestIds - requesterId)
        }
    }
}
