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
import kotlinx.coroutines.Job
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
            mutateTrip(tripId) { trip ->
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
            // Only the name and the stops are rewritten: the transaction
            // keeps the likes and anything else another device changed.
            mutateTrip(tripId) { it.copy(name = name, places = uploaded) }
            // A selected stop that no longer exists falls back to its trip.
            _uiState.update { state ->
                val selection = state.mapSelection
                state.copy(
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
        }
    }

    /** Removes a trip from the feed and from the profile of its author. */
    fun deleteTrip(tripId: String) {
        val before = _uiState.value.trips.find { it.id == tripId }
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
                // The trip is gone locally but still in the database: put
                // it back (if no snapshot already restored it) and warn
                // instead of pretending the delete worked.
                if (before != null) {
                    _uiState.update { s ->
                        if (s.trips.any { it.id == tripId }) s
                        else s.copy(
                            trips = (s.trips + before).sortedByDescending { it.createdAt }
                        )
                    }
                }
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
            try {
                // A brand-new document: the whole trip is written at once.
                repository.saveTrip(trip)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // The trip only exists on this screen: remove it again so
                // the feed never shows a trip the database does not have.
                _uiState.update { s ->
                    if (s.trips.find { it.id == tripId } != trip) s
                    else s.copy(
                        trips = s.trips.filterNot { it.id == tripId },
                        mapSelection = if (s.mapSelection.tripId == tripId) {
                            MapSelection.None
                        } else {
                            s.mapSelection
                        }
                    )
                }
                reportWriteError()
            }
        }
        return tripId
    }

    /**
     * Adds a new stop to an existing trip. The trip keeps its place in
     * the feed (ordered by creation date, point 38) and the new pin is
     * selected on the map.
     */
    fun addPlaceToTrip(tripId: String, place: TripPlace) {
        viewModelScope.launch {
            // Photos of the draft stop are uploaded before it is stored.
            val uploaded = uploadPlaces(listOf(place)).first()
            // The creation date is written once and never rewritten:
            // bumping it here would send an old trip to the top of the
            // feed every time a stop is added to it.
            mutateTrip(tripId) { it.copy(places = it.places + uploaded) }
            _uiState.update { state ->
                val trip = state.trips.find { it.id == tripId } ?: return@update state
                // Select the new pin; the trip stays where it was.
                state.copy(
                    mapSelection = MapSelection.EntrySelected(tripId, trip.places.lastIndex)
                )
            }
        }
    }

    /** True when the logged-in user liked the trip. */
    fun hasLiked(trip: Trip): Boolean =
        trip.likedBy.contains(_uiState.value.currentUserId)

    /** Adds or removes the like of the logged-in user on a trip. */
    fun toggleLike(tripId: String) {
        val me = _uiState.value.currentUserId
        mutateTrip(tripId) { trip ->
            trip.copy(
                likedBy = if (trip.likedBy.contains(me)) {
                    trip.likedBy - me
                } else {
                    trip.likedBy + me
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
        if (!updateUserNow(me.id) { it.copy(username = name, email = mail) }) {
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
     * requesters start following the logged-in user. My document and
     * every requester's document change in one atomic batch, so a
     * failure can never store only one half of those follows.
     */
    fun setProfilePrivate(isPrivate: Boolean) {
        val state = _uiState.value
        val me = state.users.find { it.id == state.currentUserId } ?: return
        if (me.isPrivate == isPrivate) return
        if (isPrivate) {
            updateUser(me.id) { it.copy(isPrivate = true) }
            return
        }
        // Going public: accept the requests this device knows about.
        // Only ids whose document exists take part (a deleted account
        // leaves no ghost follower behind). A request that arrives
        // while the batch runs stays pending, and a pending request on
        // a public profile is now visible in the banner, so it can
        // still be accepted or declined later.
        val requesterIds = me.pendingFollowerRequestIds.filter { id ->
            state.users.any { it.id == id }
        }
        val transforms = mutableMapOf<String, (User) -> User>()
        transforms[me.id] = { latest ->
            latest.copy(
                isPrivate = false,
                pendingFollowerRequestIds =
                    latest.pendingFollowerRequestIds.filterNot { it in requesterIds },
                followerIds = (latest.followerIds + requesterIds).distinct()
            )
        }
        requesterIds.forEach { id ->
            transforms[id] = { requester ->
                requester.copy(followingIds = (requester.followingIds + me.id).distinct())
            }
        }
        updateUsers(transforms)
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
            // Unfollow: the two sides go in one atomic batch. The `-`
            // operator drops every copy, so a follower duplicated by an
            // old double tap is cleaned up here too.
            updateUsers(
                mapOf(
                    meId to { u: User -> u.copy(followingIds = u.followingIds - targetId) },
                    targetId to { u: User -> u.copy(followerIds = u.followerIds - meId) }
                )
            )
            return
        }
        if (target.isPrivate) {
            if (!target.pendingFollowerRequestIds.contains(meId)) {
                // distinct(): two quick taps must not queue the same
                // request twice (the owner would see it in the dialog).
                updateUser(targetId) {
                    it.copy(pendingFollowerRequestIds = (it.pendingFollowerRequestIds + meId).distinct())
                }
            }
            return
        }
        // Follow a public profile: both documents in one batch, and the
        // transform builds the list from the latest stored copy so a
        // change from another device in the meantime is not lost.
        updateUsers(
            mapOf(
                meId to { u: User -> u.copy(followingIds = (u.followingIds + targetId).distinct()) },
                targetId to { u: User -> u.copy(followerIds = (u.followerIds + meId).distinct()) }
            )
        )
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
     *
     * The requests are listed whatever the visibility of the profile:
     * a race between a request and the switch to public can leave one
     * behind on a public profile, and hiding it there made it
     * impossible to ever accept or decline it (point 29).
     */
    fun pendingRequestsForMe(): List<User> {
        val me = currentUser() ?: return emptyList()
        return usersByIds(me.pendingFollowerRequestIds)
    }

    /**
     * Accepts a request: the requester starts following the logged-in user.
     *
     * Both documents are written in one atomic batch and every list is
     * deduplicated, so a double tap on "Accept" can never add the
     * follower twice (point 29): the second tap finds no pending
     * request anymore and its transform stores nothing new.
     */
    fun acceptFollowRequest(requesterId: String) {
        val meId = _uiState.value.currentUserId
        updateUsers(
            mapOf(
                meId to { u: User ->
                    if (requesterId !in u.pendingFollowerRequestIds) u
                    else u.copy(
                        pendingFollowerRequestIds = u.pendingFollowerRequestIds - requesterId,
                        followerIds = (u.followerIds + requesterId).distinct()
                    )
                },
                requesterId to { u: User ->
                    u.copy(followingIds = (u.followingIds + meId).distinct())
                }
            )
        )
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
     *
     * From then on the snapshot listeners keep the state up to date: a
     * like, a follow or an accepted request from another device reaches
     * the screens without restarting the app (see [watchData]).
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
                // The one-shot read succeeded: from now on the snapshot
                // listeners keep the state up to date. Starting them here
                // (and not before) keeps a failed load empty, so the error
                // screen never sits on top of half of the database.
                watchData()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // The database could not be read: keep the session alive and
                // flag the failure instead of letting the app close.
                _uiState.update { it.copy(currentUserId = userId, isLoading = false, loadError = true) }
            }
        }
    }

    /** Collectors of the snapshot streams; stopped again on sign-out. */
    private var watchJobs: List<Job> = emptyList()

    /**
     * Collects the snapshot streams of the repository: every change made
     * by another device (a like on your trip, a follow, an answered
     * request...) replaces the local copy as soon as Firestore knows it,
     * so the screens update live instead of only at the next start. The
     * collectors run once for the whole session, however often [load]
     * is called (initial load, retry).
     */
    private fun watchData() {
        if (watchJobs.isNotEmpty()) return
        watchJobs = listOf(
            viewModelScope.launch {
                repository.observeUsers().collect { users ->
                    _uiState.update { it.copy(users = users) }
                }
            },
            viewModelScope.launch {
                repository.observeTrips().collect { trips ->
                    _uiState.update { it.copy(trips = trips) }
                }
            }
        )
    }

    /** Clears the loaded data; the next sign-in loads it again. */
    fun onSignOut() {
        // Stop the snapshot collectors first, so a late snapshot cannot
        // repopulate the state of the next session with this session's data.
        watchJobs.forEach { it.cancel() }
        watchJobs = emptyList()
        _uiState.update { AppUiState(currentUserId = "", users = emptyList(), trips = emptyList()) }
    }

    /**
     * Optimistically applies [transform] to trip [tripId] and sends the
     * same change to Firestore as a transaction over the **latest**
     * stored copy, so a like or an edit made by another device in the
     * meantime is never overwritten by a stale local copy. When the
     * write fails, the optimistic change is put back only if the
     * screens still show it (a snapshot may have already replaced it)
     * and the user is warned through [AppUiState.writeError].
     */
    private fun mutateTrip(tripId: String, transform: (Trip) -> Trip) {
        val before = _uiState.value.trips.find { it.id == tripId } ?: return
        val after = transform(before)
        _uiState.update { s ->
            s.copy(trips = s.trips.map { if (it.id == tripId) after else it })
        }
        viewModelScope.launch {
            try {
                repository.updateTrip(tripId, transform)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _uiState.update { s ->
                    if (s.trips.find { it.id == tripId } != after) s
                    else s.copy(trips = s.trips.map { if (it.id == tripId) before else it })
                }
                reportWriteError()
            }
        }
    }

    /**
     * Optimistically applies [transform] to user [id] and sends the same
     * change to Firestore as a transaction over the **latest** stored
     * copy: follow lists are touched by two devices at once (you follow
     * while the other accepts), so writing the whole local copy would
     * drop the change of the other device. Reverts the optimistic
     * change and warns when the write fails.
     */
    private fun updateUser(id: String, transform: (User) -> User) {
        val before = _uiState.value.users.find { it.id == id } ?: return
        val after = transform(before)
        _uiState.update { s ->
            s.copy(users = s.users.map { if (it.id == id) after else it })
        }
        viewModelScope.launch {
            try {
                repository.updateUser(id, transform)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _uiState.update { s ->
                    if (s.users.find { it.id == id } != after) s
                    else s.copy(users = s.users.map { if (it.id == id) before else it })
                }
                reportWriteError()
            }
        }
    }

    /**
     * Optimistically applies [transforms] (keyed by user id) to the
     * local state and sends them to Firestore as **one atomic batch**:
     * a follow writes the two sides of the same relationship, so
     * committing them one by one could leave half of it stored when a
     * write fails in between (point 29). Like [updateUser], every
     * optimistic change is put back when the write fails and the
     * screens still show it, and the user is warned.
     */
    private fun updateUsers(transforms: Map<String, (User) -> User>) {
        if (transforms.isEmpty()) return
        // Only users the state knows take part optimistically: an id
        // that is not there is a stale reference (e.g. a deleted
        // account) and must not be written either.
        val befores = transforms.keys
            .mapNotNull { id -> _uiState.value.users.find { it.id == id }?.let { id to it } }
            .toMap()
        if (befores.isEmpty()) return
        val stored = transforms.filterKeys { it in befores }
        val afters = befores.mapValues { (id, before) -> stored.getValue(id)(before) }
        // Nothing changed (e.g. the second tap of a double tap): there
        // is no write to send at all.
        if (afters == befores) return
        _uiState.update { s ->
            s.copy(users = s.users.map { u -> afters[u.id] ?: u })
        }
        viewModelScope.launch {
            try {
                repository.updateUserBatch(stored)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _uiState.update { s ->
                    s.copy(
                        users = s.users.map { u ->
                            val after = afters[u.id] ?: return@map u
                            // A snapshot may already hold a fresher value: keep it.
                            if (u != after) u else befores.getValue(u.id)
                        }
                    )
                }
                reportWriteError()
            }
        }
    }

    /** Writes one user change right now and reports whether Firestore took it. */
    private suspend fun updateUserNow(id: String, transform: (User) -> User): Boolean = try {
        repository.updateUser(id, transform)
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