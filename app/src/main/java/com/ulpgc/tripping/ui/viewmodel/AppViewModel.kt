package com.ulpgc.tripping.ui.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ulpgc.tripping.data.model.AppUiState
import com.ulpgc.tripping.data.model.MapSelection
import com.ulpgc.tripping.data.model.ProfileEditError
import com.ulpgc.tripping.data.model.Trip
import com.ulpgc.tripping.data.model.TripPhoto
import com.ulpgc.tripping.data.model.TripPlace
import com.ulpgc.tripping.data.model.User
import com.ulpgc.tripping.data.remote.AppDataRepository
import com.ulpgc.tripping.data.remote.AuthRepository
import com.ulpgc.tripping.data.remote.FirebaseAppDataRepository
import com.ulpgc.tripping.data.remote.FirebaseAuthRepository
import com.ulpgc.tripping.data.remote.FirebasePhotoStore
import com.ulpgc.tripping.data.remote.NominatimGeocoder
import com.ulpgc.tripping.data.remote.PlaceGeocoder
import com.ulpgc.tripping.data.remote.PlaceResult
import com.ulpgc.tripping.data.remote.PlaceSearch
import com.ulpgc.tripping.data.remote.PhotonPlaceSearch
import com.ulpgc.tripping.data.remote.PhotoStore
import kotlinx.coroutines.CancellationException
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * ViewModel shared by the Explore, Map and Profile screens (MVVM).
 *
 * It holds the whole UI state in a single [StateFlow] and exposes
 * intent-style actions so the composables stay stateless and previewable.
 * The users and trips behind that state come from the [AppDataRepository]
 * (Firestore in the app, a fake in the unit tests) and are loaded with
 * [load].
 */
class AppViewModel(
    private val repository: AppDataRepository = FirebaseAppDataRepository(),
    private val geocoder: PlaceGeocoder = NominatimGeocoder(),
    private val placeSearch: PlaceSearch = PhotonPlaceSearch(),
    private val photoStore: PhotoStore = FirebasePhotoStore(),
    private val authRepository: AuthRepository = FirebaseAuthRepository()
) : ViewModel() {

    private val _uiState = MutableStateFlow(
        AppUiState(currentUserId = repository.currentUserId ?: "", users = emptyList(), trips = emptyList())
    )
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
     * URL under which a photo can be loaded from any device: http(s)
     * URLs are already in the cloud, local picker URIs (content://...)
     * are compressed and uploaded to the photo store first.
     */
    private suspend fun uploadPhoto(url: String): String =
        if (url.startsWith("http")) url
        else photoStore.upload(_uiState.value.currentUserId, url)

    /**
     * Uploads the photos of [places] that are still local picker URIs and
     * returns the places with their cloud URLs. A photo that cannot be
     * uploaded is dropped instead of being stored with a local URI (those
     * die when the phone restarts) and the failure is reported through
     * the global warning.
     */
    private suspend fun uploadPlaces(places: List<TripPlace>): List<TripPlace> {
        var failed = false
        val uploaded = places.map { place ->
            place.copy(
                photos = place.photos.mapNotNull { photo ->
                    val url = try {
                        uploadPhoto(photo.url)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        failed = true
                        null
                    }
                    url?.let { photo.copy(url = it) }
                }
            )
        }
        if (failed) reportWriteError()
        return uploaded
    }

    /**
     * Attaches a photo picked with the system photo picker to one place of
     * a trip. Each stop of an itinerary keeps its own gallery. The photo
     * is uploaded first, so only the cloud URL lands in the state and in
     * Firestore: the local content:// URI dies when the phone restarts.
     */
    fun addTripPhoto(tripId: String, placeIndex: Int, localUri: String) {
        viewModelScope.launch {
            val url = try {
                uploadPhoto(localUri)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // Nothing was saved; the global warning explains why.
                reportWriteError()
                return@launch
            }
            val photo = TripPhoto(id = "up_${System.currentTimeMillis()}", url = url)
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
            persistTrip(tripId)
        }
    }

    /**
     * Saves the edited content of a trip from the edit screen: name and
     * the whole list of stops (places with their photos and captions).
     * Draft photos are uploaded before anything is stored, so a local
     * picker URI never reaches Firestore.
     */
    fun updateTrip(tripId: String, name: String, places: List<TripPlace>) {
        viewModelScope.launch {
            val uploaded = uploadPlaces(places)
            _uiState.update { state ->
                val selection = state.mapSelection
                state.copy(
                    trips = state.trips.map { trip ->
                        if (trip.id == tripId) {
                            trip.copy(name = name, places = uploaded)
                        } else {
                            trip
                        }
                    },
                    // A selected stop that no longer exists falls back to its trip.
                    mapSelection = if (
                        selection is MapSelection.EntrySelected &&
                        selection.tripId == tripId &&
                        selection.placeIndex >= uploaded.size
                    ) {
                        MapSelection.TripSelected(tripId)
                    } else {
                        selection
                    }
                )
            }
            persistTrip(tripId)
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
        viewModelScope.launch {
            try {
                repository.deleteTrip(tripId)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // The trip is gone locally but still in the database: warn
                // the user instead of pretending the delete worked.
                reportWriteError()
            }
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
        viewModelScope.launch {
            // The draft's photos are uploaded before the trip is stored,
            // so a local picker URI never reaches Firestore.
            val places = uploadPlaces(listOf(firstPlace))
            val trip = Trip(
                id = tripId,
                name = name.trim(),
                places = places,
                authorId = _uiState.value.currentUserId,
                createdAt = System.currentTimeMillis(),
                pinColorHex = pinColorHex
            )
            _uiState.update { state ->
                state.copy(
                    trips = listOf(trip) + state.trips,
                    mapSelection = MapSelection.EntrySelected(tripId, 0)
                )
            }
            persistTrip(tripId)
        }
        return tripId
    }

    /**
     * Adds a new stop to an existing trip. The trip moves to the top of the
     * feed (newest activity first) and the new pin is selected on the map.
     */
    fun addPlaceToTrip(tripId: String, place: TripPlace) {
        viewModelScope.launch {
            // Photos of the draft stop are uploaded before it is stored.
            val uploaded = uploadPlaces(listOf(place)).first()
            _uiState.update { state ->
                val trip = state.trips.find { it.id == tripId } ?: return@update state
                val updated = trip.copy(
                    places = trip.places + uploaded,
                    createdAt = System.currentTimeMillis()
                )
                state.copy(
                    trips = listOf(updated) + state.trips.filterNot { it.id == tripId },
                    mapSelection = MapSelection.EntrySelected(tripId, updated.places.lastIndex)
                )
            }
            persistTrip(tripId)
        }
    }

    /** True when the logged-in user liked the trip. */
    fun hasLiked(trip: Trip): Boolean =
        trip.likedBy.contains(_uiState.value.currentUserId)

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
        persistTrip(tripId)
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
     * Saves the edited content of the profile form from Settings: username
     * and e-mail in Firestore, and the e-mail also in Firebase Auth (the
     * place login and the password reset e-mail really read from).
     *
     * Unlike the optimistic writes of the rest of the ViewModel, this one
     * waits before touching the state: Settings must only say "Profile
     * updated" when the data really reached the database, and show
     * [ProfileEditError.SAVE_FAILED] otherwise. When the e-mail changes,
     * [currentPassword] re-authenticates the account first (Firebase
     * requires it); if the Firestore write then fails, the Auth e-mail is
     * rolled back so both sides never disagree.
     *
     * @return null on success or the error to show.
     */
    suspend fun updateProfile(
        username: String,
        email: String,
        currentPassword: String
    ): ProfileEditError? {
        val state = _uiState.value
        val name = username.trim()
        val mail = email.trim()
        if (name.isEmpty()) return ProfileEditError.EMPTY_USERNAME
        if (!mail.contains("@") || !mail.contains(".")) return ProfileEditError.INVALID_EMAIL
        if (state.users.any { it.id != state.currentUserId && it.username.equals(name, true) }) {
            return ProfileEditError.USERNAME_TAKEN
        }
        if (state.users.any { it.id != state.currentUserId && it.email.equals(mail, true) }) {
            return ProfileEditError.EMAIL_TAKEN
        }
        val me = state.users.find { it.id == state.currentUserId }
        if (me == null) return ProfileEditError.SAVE_FAILED

        // The address Auth signs in with; it can differ from the profile
        // document if an earlier change only reached Firestore.
        val previousEmail = authRepository.currentEmail
        val emailChanged = previousEmail != null && !mail.equals(previousEmail, true)
        if (emailChanged && currentPassword.isEmpty()) return ProfileEditError.WRONG_PASSWORD
        if (emailChanged) {
            // Firebase Auth first: re-authenticate and update the address,
            // so login by e-mail, login by username (which looks the
            // e-mail up in Firestore) and the password reset e-mail all
            // move to the new address together.
            authRepository.updateEmail(mail, currentPassword)?.let { return it }
        }
        if (!saveUserNow(me.copy(username = name, email = mail))) {
            // The profile write failed after Auth already changed: put the
            // e-mail back so both stay in sync (best effort, like the
            // registration rollback in FirebaseAuthRepository).
            if (emailChanged) {
                runCatching { authRepository.updateEmail(previousEmail, currentPassword) }
            }
            return ProfileEditError.SAVE_FAILED
        }
        _uiState.update { s ->
            s.copy(
                users = s.users.map { user ->
                    if (user.id == s.currentUserId) user.copy(username = name, email = mail) else user
                }
            )
        }
        return null
    }

    /**
     * Makes the photo picked at [localUri] the profile photo of the
     * logged-in user. The [photoStore] saves it first and returns the URL
     * every other user loads it from.
     */
    suspend fun setProfilePhoto(localUri: String) {
        val meId = _uiState.value.currentUserId
        try {
            val url = photoStore.upload(meId, localUri)
            updateUser(meId) { it.copy(avatarUrl = url) }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // The upload failed: the avatar keeps its current photo and the
            // user is warned instead of thinking the new one was saved.
            reportWriteError()
        }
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
        val me = _uiState.value.users.find { it.id == _uiState.value.currentUserId } ?: return
        val requesterIds = me.pendingFollowerRequestIds
        _uiState.update { s ->
            val meUser = s.users.find { it.id == s.currentUserId } ?: return@update s
            if (meUser.isPrivate == isPrivate) return@update s
            if (isPrivate) {
                s.copy(
                    users = s.users.map { user ->
                        if (user.id == meUser.id) user.copy(isPrivate = true) else user
                    }
                )
            } else {
                s.copy(
                    users = s.users.map { user ->
                        when {
                            user.id == meUser.id -> user.copy(
                                isPrivate = false,
                                pendingFollowerRequestIds = emptyList(),
                                followerIds = (user.followerIds + requesterIds).distinct()
                            )
                            requesterIds.contains(user.id) -> user.copy(
                                followingIds = (user.followingIds + meUser.id).distinct()
                            )
                            else -> user
                        }
                    }
                )
            }
        }
        val meAfter = _uiState.value.users.find { it.id == _uiState.value.currentUserId } ?: return
        persistUser(meAfter)
        if (!isPrivate) {
            // Going public accepts every pending request, so the requesters
            // also start following the logged-in user and must be persisted.
            val requesterIds = me.pendingFollowerRequestIds
            requesterIds.forEach { id ->
                _uiState.value.users.firstOrNull { it.id == id }?.let { persistUser(it) }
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
        _uiState.value.users.firstOrNull { it.id == id }?.let { persistUser(it) }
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
        updateUser(targetId) { it.copy(followerIds = it.followerIds + meId) }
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

    // --- Data loading and persistence ---

    /**
     * Loads the users and trips from the data repository. Called when the
     * app enters the main graph, so the screens show the real content of
     * the database instead of provisional fixtures.
     *
     * A failing read (no network, missing permissions, deleted project...)
     * never crashes the app: the session is kept and the state flags
     * [AppUiState.loadError] so the screens can show an error instead of
     * dying with an unhandled Firestore exception.
     */
    fun load() {
        viewModelScope.launch {
            val userId = repository.currentUserId ?: ""
            // Flag the start of the load, so a retry shows the spinner again.
            _uiState.update { it.copy(currentUserId = userId, isLoading = true, loadError = false) }
            try {
                val users = repository.loadUsers()
                val trips = repository.loadTrips()
                _uiState.update { state ->
                    state.copy(
                        currentUserId = userId,
                        users = users,
                        trips = trips,
                        isLoading = false,
                        loadError = false
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // The database could not be read: keep the session alive and
                // flag the failure instead of letting the app close.
                _uiState.update { it.copy(currentUserId = userId, isLoading = false, loadError = true) }
            }
        }
    }

    /** Clears the loaded data; the next sign-in loads it again. */
    fun onSignOut() {
        _uiState.update { AppUiState(currentUserId = "", users = emptyList(), trips = emptyList()) }
    }

    /** Sends the trip that was just changed to the data repository. */
    private fun persistTrip(tripId: String) {
        viewModelScope.launch {
            val trip = _uiState.value.trips.find { it.id == tripId } ?: return@launch
            try {
                repository.saveTrip(trip)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // The local state already changed: warn instead of failing silently.
                reportWriteError()
            }
        }
    }

    /** Sends a user change to the data repository. */
    private fun persistUser(user: User) {
        viewModelScope.launch {
            try {
                repository.saveUser(user)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // The local state already changed: warn instead of failing silently.
                reportWriteError()
            }
        }
    }

    /** Writes one user document right now and reports whether Firestore took it. */
    private suspend fun saveUserNow(user: User): Boolean = try {
        repository.saveUser(user)
        true
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        false
    }

    /**
     * Flags that a background save failed (no network, permissions...), so
     * the app can show a warning instead of pretending it was stored.
     */
    private fun reportWriteError() {
        _uiState.update { it.copy(writeError = true) }
    }

    /** Called once the warning about a failed save has been shown. */
    fun clearWriteError() {
        _uiState.update { it.copy(writeError = false) }
    }
}