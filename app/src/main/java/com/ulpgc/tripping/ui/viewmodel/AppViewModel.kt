package com.ulpgc.tripping.ui.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ulpgc.tripping.data.model.AccountDeletion
import com.ulpgc.tripping.data.model.AccountDeletionError
import com.ulpgc.tripping.data.model.ActivityGroup
import com.ulpgc.tripping.data.model.AppUiState
import com.ulpgc.tripping.data.model.MapSelection
import com.ulpgc.tripping.data.model.NoticeText
import com.ulpgc.tripping.data.model.NotificationPrefs
import com.ulpgc.tripping.data.model.ProfileEditError
import com.ulpgc.tripping.data.model.SavedNotice
import com.ulpgc.tripping.data.model.Trip
import com.ulpgc.tripping.data.model.TripPlace
import com.ulpgc.tripping.data.model.UndoNotice
import com.ulpgc.tripping.data.model.User
import com.ulpgc.tripping.data.model.groupActivity
import com.ulpgc.tripping.data.remote.ActivityRepository
import com.ulpgc.tripping.data.remote.AppDataRepository
import com.ulpgc.tripping.data.remote.AuthRepository
import com.ulpgc.tripping.data.remote.DeviceTokens
import com.ulpgc.tripping.data.remote.FirebaseActivityRepository
import com.ulpgc.tripping.data.remote.FirebaseAppDataRepository
import com.ulpgc.tripping.data.remote.FirebaseAuthRepository
import com.ulpgc.tripping.data.remote.FirebaseDeviceTokens
import com.ulpgc.tripping.data.remote.NominatimGeocoder
import com.ulpgc.tripping.data.remote.PlaceGeocoder
import com.ulpgc.tripping.data.remote.PlaceResult
import com.ulpgc.tripping.data.remote.PlaceSearch
import com.ulpgc.tripping.data.remote.PhotonPlaceSearch
import com.ulpgc.tripping.data.remote.PushEvent
import com.ulpgc.tripping.data.remote.PushNotifier
import com.ulpgc.tripping.data.remote.UsernameTakenException
import com.ulpgc.tripping.data.remote.WorkerPushNotifier
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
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
 *
 * All reads go through server-side queries (audit point 17): [load] pulls
 * only the session profile and the **first page of the feed** (me + the
 * profiles I follow, point 7), and every screen fetches what it still
 * needs on demand ([ensureProfile], [ensureTrip], [ensureMyTrips]) in
 * pages of a fixed size ([loadMoreFeed], [loadMoreProfileTrips], point
 * 14). The lists in the state are a **cache of loaded documents**, never
 * a copy of the whole database. Searches are prefix queries against
 * Firestore ([onSearchQuery], points 17 and 5).
 */
class AppViewModel(
    private val repository: AppDataRepository = FirebaseAppDataRepository(),
    private val geocoder: PlaceGeocoder = NominatimGeocoder(),
    private val placeSearch: PlaceSearch = PhotonPlaceSearch(),
    private val authRepository: AuthRepository = FirebaseAuthRepository(),
    private val pushNotifier: PushNotifier = WorkerPushNotifier(),
    private val activityRepository: ActivityRepository = FirebaseActivityRepository(),
    private val deviceTokens: DeviceTokens = FirebaseDeviceTokens()
) : ViewModel() {

    private val _uiState = MutableStateFlow(
        AppUiState(currentUserId = repository.currentUserId ?: "", users = emptyList(), trips = emptyList())
    )
    val uiState: StateFlow<AppUiState> = _uiState.asStateFlow()

    private companion object {
        /** Trips fetched per feed page (point 14). */
        const val FEED_PAGE_SIZE = 20

        /** Trips fetched per profile page (point 14). */
        const val PROFILE_PAGE_SIZE = 20

        /** Maximum results of a server-side search (points 17 and 5). */
        const val SEARCH_LIMIT = 20

        /**
         * Own trips the map loads at once: every pin of the map at once
         * would defeat a paginated list, so the map caps itself instead.
         */
        const val MY_TRIPS_LIMIT = 100
    }

    // --- Session bookkeeping ---

    /** Collectors of the live queries; stopped again on sign-out. */
    private var watchJobs: List<Job> = emptyList()

    /** Collector of the live feed page; restarted when the network changes. */
    private var feedWatchJob: Job? = null

    /** In-flight search; cancelled as soon as a new keystroke arrives. */
    private var searchJob: Job? = null

    /**
     * Incremented on every sign-in and sign-out: work started for a
     * previous session notices the change and never writes into the state
     * of the next one.
     */
    private var sessionGen = 0

    /** Cursor (last document) of the next feed page; null means "start". */
    private var feedCursor: Any? = null

    /** Author whose trips the profile pagination currently walks through. */
    private var profileAuthorId: String? = null

    /** Cursor of the next page of that profile's trip list. */
    private var profileCursor: Any? = null

    /** True once the own-trip list of the map has been fetched. */
    private var myTripsLoaded = false
    private var myTripsLoading = false

    /** Ids a [cacheMissingUsers] call is already fetching (deduplication). */
    private val pendingUserLoads = mutableSetOf<String>()

    // --- Lookups (over the cache of loaded documents) ---

    fun userById(id: String): User? = _uiState.value.users.find { it.id == id }

    fun usernameOf(userId: String): String = userById(userId)?.username ?: ""

    /** Trips of one author that are already loaded, newest first. */
    fun tripsOf(userId: String): List<Trip> =
        _uiState.value.trips
            .filter { it.authorId == userId }
            .sortedByDescending { it.createdAt }

    fun usersByIds(ids: List<String>): List<User> =
        ids.mapNotNull { id -> userById(id) }

    fun currentUser(): User? = userById(_uiState.value.currentUserId)

    fun tripById(id: String): Trip? = _uiState.value.trips.find { it.id == id }

    // --- Search (Explore tab, server-side: points 17 and 5) ---

    /**
     * Runs the search of the Explore tab against Firestore: one prefix
     * query per keystroke over usernames and one over trip names, both
     * capped at [SEARCH_LIMIT]. The previous keystroke is cancelled, so
     * slow responses of an old query can never overwrite newer results.
     *
     * People results never include the logged-in user (point 5); trip
     * results are filtered by the visibility rule of their authors.
     */
    fun onSearchQuery(query: String) {
        _uiState.update { it.copy(query = query) }
        searchJob?.cancel()
        val q = query.trim()
        if (q.isEmpty()) {
            _uiState.update {
                it.copy(peopleResults = emptyList(), tripResults = emptyList(), searchLoading = false)
            }
            return
        }
        _uiState.update {
            it.copy(peopleResults = emptyList(), tripResults = emptyList(), searchLoading = true)
        }
        val gen = sessionGen
        searchJob = viewModelScope.launch {
            try {
                val meId = _uiState.value.currentUserId
                val people = repository.searchUsers(q, SEARCH_LIMIT)
                    .filterNot { it.id == meId }
                val trips = repository.searchTrips(q, SEARCH_LIMIT)
                // The visibility of a trip depends on its author's
                // document, so fetch the ones the cache does not know yet
                // before deciding what may be shown.
                val authors = repository.loadUsers(
                    trips.map { it.authorId }.distinct().filter { userById(it) == null }
                )
                if (gen != sessionGen) return@launch
                _uiState.update { s ->
                    val users = s.users.withAllUsers(authors + people)
                    val visible = trips.withoutPendingRemoval().filter { trip ->
                        users.find { it.id == trip.authorId }?.let { owner ->
                            canSee(owner, s.currentUserId, users)
                        } ?: true
                    }
                    s.copy(
                        peopleResults = people,
                        tripResults = visible,
                        // Cached so a tap on a result opens the screen
                        // instantly; trips behind a locked profile are
                        // left out of the cache as well.
                        trips = s.trips.withAllTrips(visible),
                        users = users,
                        searchLoading = false
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (gen == sessionGen) {
                    _uiState.update { it.copy(searchLoading = false) }
                }
            }
        }
    }

    // --- Photos of trips ---

    /**
     * Stores the photos of [places] that are not in the cloud yet as
     * blobs of the trip document and returns the places with the URL to
     * display. An http(s) URL is already shared and a file:// URL is
     * this device's copy of a blob already stored, so both are kept as
     * they are; a photo that cannot be stored is dropped instead of
     * being kept with a local picker URI (those die when the phone
     * restarts) and the failure is reported through the global warning.
     */
    private suspend fun preparePlaces(
        tripId: String,
        places: List<TripPlace>
    ): List<TripPlace> {
        var failed = false
        val prepared = places.map { place ->
            place.copy(
                photos = place.photos.mapNotNull { photo ->
                    if (photo.url.startsWith("http") || photo.url.startsWith("file:")) photo
                    else {
                        val url = try {
                            repository.setTripPhoto(tripId, photo.id, photo.url)
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            failed = true
                            null
                        }
                        url?.let { photo.copy(url = it) }
                    }
                }
            )
        }
        if (failed) reportWriteError()
        return prepared
    }

    /**
     * Saves the edited content of a trip from the edit screen: name and
     * the whole list of stops (places with their photos and captions).
     * Draft photos are stored as blobs before anything is saved, so a
     * local picker URI never reaches Firestore.
     */
    fun updateTrip(tripId: String, name: String, places: List<TripPlace>) {
        viewModelScope.launch {
            val previousPlaces = _uiState.value.trips.find { it.id == tripId }?.places
            val prepared = preparePlaces(tripId, places)
            // Only the name and the stops are rewritten: the transaction
            // keeps the likes and anything else another device changed.
            mutateTrip(tripId) { it.copy(name = name, places = prepared) }
            // A selected stop that no longer exists (or that shifted to
            // another stop when an earlier one was deleted) falls back
            // to its trip (point 30).
            _uiState.update { state ->
                val selection = state.mapSelection
                state.copy(
                    mapSelection = if (
                        selection is MapSelection.EntrySelected &&
                        selection.tripId == tripId &&
                        selection.isStale(previousPlaces, prepared)
                    ) {
                        MapSelection.TripSelected(tripId)
                    } else {
                        selection
                    }
                )
            }
        }
    }

    /**
     * True when the stop behind this selection is not the same one after
     * an edit: it was removed (the index is past the end) or an earlier
     * stop was deleted, which shifts the list and would point the pin at
     * another stop. The coordinates identify the stop, because renaming
     * or rewriting its text keeps them (point 30).
     */
    private fun MapSelection.EntrySelected.isStale(
        before: List<TripPlace>?,
        after: List<TripPlace>
    ): Boolean {
        val previous = before?.getOrNull(placeIndex) ?: return true
        val current = after.getOrNull(placeIndex) ?: return true
        return previous.latitude != current.latitude ||
            previous.longitude != current.longitude
    }

    /**
     * Removes a trip from the feed, from the search results and from the
     * profile of its author (all of them read the same cache). The trip
     * is only deleted in Firestore once the undo snackbar is gone
     * ([commitPendingRemoval]); until then "Undo" puts it back.
     */
    fun deleteTrip(tripId: String) {
        val current = _uiState.value
        val before = current.trips.find { it.id == tripId } ?: return
        startRemoval(
            PendingRemoval.TripDeleted(
                trip = before,
                feedIndex = current.feed.indexOfFirst { it.id == tripId },
                resultsIndex = current.tripResults.indexOfFirst { it.id == tripId }
            ),
            NoticeText.TripDeleted(before.name)
        )
        _uiState.update { state ->
            state.copy(
                trips = state.trips.filterNot { it.id == tripId },
                feed = state.feed.filterNot { it.id == tripId },
                tripResults = state.tripResults.filterNot { it.id == tripId },
                postCounts = state.postCounts.minusPost(before),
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
     * Tap on a pin of the map (docs/plan.md 5.3). The first tap highlights the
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

    /** A trip whose save is still in flight, with the input that created it. */
    private data class PendingTrip(
        val id: String,
        val name: String,
        val pinColorHex: String,
        val firstPlace: TripPlace
    )

    private var pendingTrip: PendingTrip? = null

    private var lastTripIdMillis = 0L

    /**
     * Creates a trip of the logged-in user with its first stop. The trip
     * goes to the top of the feed and its new pin is selected on the map.
     * Once saved, the followers are notified.
     *
     * @return the id of the new trip.
     */
    fun createTrip(name: String, pinColorHex: String, firstPlace: TripPlace): String {
        // A double tap while the first save is still in flight must not
        // create a second trip: the same input returns the same trip. A
        // different trip saved in the meantime is created as usual.
        pendingTrip
            ?.takeIf { it.name == name && it.pinColorHex == pinColorHex && it.firstPlace == firstPlace }
            ?.let { return it.id }
        // Two trips created within the same millisecond still get two ids.
        lastTripIdMillis = maxOf(System.currentTimeMillis(), lastTripIdMillis + 1)
        val tripId = "t_$lastTripIdMillis"
        pendingTrip = PendingTrip(tripId, name, pinColorHex, firstPlace)
        showSavedNotice(tripId, NoticeText.TripSaved(name.trim()))
        viewModelScope.launch {
            try {
                // The draft's photos are stored as blobs before the trip is
                // saved, so a local picker URI never reaches Firestore.
                val places = preparePlaces(tripId, listOf(firstPlace))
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
                        // The own trip belongs in the feed and in the profile
                        // list (both read the same cache) from the start.
                        trips = listOf(trip) + state.trips,
                        feed = listOf(trip) + state.feed,
                        postCounts = state.postCounts.plusPost(trip),
                        mapSelection = MapSelection.EntrySelected(tripId, 0)
                    )
                }
                try {
                    // A brand-new document: the whole trip is written at once.
                    repository.saveTrip(trip)
                    push(PushEvent.NewTrip(tripId))
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    // The trip only exists on this screen: remove it again so
                    // the feed never shows a trip the database does not have.
                    _uiState.update { s ->
                        if (s.trips.find { it.id == tripId } != trip) s
                        else s.copy(
                            trips = s.trips.filterNot { it.id == tripId },
                            feed = s.feed.filterNot { it.id == tripId },
                            postCounts = s.postCounts.minusPost(trip),
                            mapSelection = if (s.mapSelection.tripId == tripId) {
                                MapSelection.None
                            } else {
                                s.mapSelection
                            }
                        )
                    }
                    // The trip was not persisted, so never offer to add another stop.
                    _uiState.update { s ->
                        if (s.savedNotice?.tripId == tripId) s.copy(savedNotice = null) else s
                    }
                    reportWriteError()
                }
            } finally {
                // Another trip may have been started in the meantime.
                if (pendingTrip?.id == tripId) pendingTrip = null
            }
        }
        return tripId
    }

    /**
     * Adds a new stop to an existing trip. The trip keeps its place in
     * the feed (ordered by creation date, point 38) and the new pin is
     * selected on the map. Once saved, the followers are notified.
     */
    fun addPlaceToTrip(tripId: String, place: TripPlace) {
        tripById(tripId)?.let { showSavedNotice(tripId, NoticeText.StopAdded(it.name)) }
        viewModelScope.launch {
            // Photos of the draft stop are stored as blobs before it is saved.
            val prepared = preparePlaces(tripId, listOf(place)).first()
            val index = _uiState.value.trips.find { it.id == tripId }?.places?.size ?: return@launch
            // The creation date is written once and never rewritten:
            // bumping it here would send an old trip to the top of the
            // feed every time a stop is added to it.
            mutateTrip(tripId, onSaved = { push(PushEvent.NewStop(tripId, index)) }) {
                it.copy(places = it.places + prepared)
            }
            _uiState.update { state ->
                val trip = state.trips.find { it.id == tripId } ?: return@update state
                // Select the new pin; the trip stays where it was.
                state.copy(
                    mapSelection = MapSelection.EntrySelected(tripId, trip.places.lastIndex)
                )
            }
        }
    }

    private var lastSavedNoticeId = 0L

    /**
     * Shows the snackbar that confirms a saved trip or stop and offers
     * "Add another stop" for [tripId]. It appears right away, like the new
     * pin: a failed save is reported by the usual warning afterwards.
     */
    private fun showSavedNotice(tripId: String, message: NoticeText) {
        lastSavedNoticeId++
        _uiState.update { it.copy(savedNotice = SavedNotice(lastSavedNoticeId, tripId, message)) }
    }

    /** The snackbar of notice [noticeId] is gone (timeout, swipe or its action). */
    fun clearSavedNotice(noticeId: Long) {
        _uiState.update { if (it.savedNotice?.id == noticeId) it.copy(savedNotice = null) else it }
    }

    // --- Activity list and notification settings ---

    /** Rows of the activity list: likes and new stops of the same trip are grouped. */
    fun activityGroups(): List<ActivityGroup> = groupActivity(_uiState.value.activity)

    fun unreadActivityCount(): Int = _uiState.value.activity.count { !it.read }

    /** "Mark all as read" of the activity list. */
    fun markAllActivityRead() = markActivityRead(_uiState.value.activity.map { it.id })

    /** Marks the entries of a row as read once the user opened it. */
    fun markActivityRead(group: ActivityGroup) = markActivityRead(group.entries.map { it.id })

    /**
     * Marks the unread entries among [ids] as read. A failed write needs no
     * revert: the live query brings the stored state back.
     */
    private fun markActivityRead(ids: List<String>) {
        val unread = _uiState.value.activity.filter { !it.read && it.id in ids }.map { it.id }
        if (unread.isEmpty()) return
        _uiState.update { s -> s.copy(activity = s.activity.map { if (it.id in unread) it.copy(read = true) else it }) }
        viewModelScope.launch {
            try {
                activityRepository.markRead(_uiState.value.currentUserId, unread)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // See above.
            }
        }
    }

    /** Saves which kinds of push notifications the user wants (Settings). */
    fun setNotificationPrefs(prefs: NotificationPrefs) {
        val before = _uiState.value.notificationPrefs
        if (prefs == before) return
        _uiState.update { it.copy(notificationPrefs = prefs) }
        viewModelScope.launch {
            try {
                activityRepository.savePrefs(_uiState.value.currentUserId, prefs)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _uiState.update { s -> if (s.notificationPrefs != prefs) s else s.copy(notificationPrefs = before) }
                reportWriteError()
            }
        }
    }

    /** True when the logged-in user liked the trip. */
    fun hasLiked(trip: Trip): Boolean =
        trip.likedBy.contains(_uiState.value.currentUserId)

    /** Adds or removes the like of the logged-in user on a trip; a saved like notifies the author. */
    fun toggleLike(tripId: String) {
        val me = _uiState.value.currentUserId
        val isLike = _uiState.value.trips.find { it.id == tripId }?.likedBy?.contains(me) == false
        mutateTrip(tripId, onSaved = { if (isLike) push(PushEvent.Like(tripId)) }) { trip ->
            trip.copy(
                likedBy = if (trip.likedBy.contains(me)) {
                    trip.likedBy - me
                } else {
                    trip.likedBy + me
                }
            )
        }
    }

    // --- Settings screen ---

    /**
     * Saves the edited content of the profile form from Settings: the
     * e-mail in Firebase Auth (the place login and the password reset
     * e-mail really read from), then username and e-mail in Firestore
     * ([AppDataRepository.updateAccount]: the username claim, which also
     * carries the e-mail for the login by username).
     *
     * The username is checked against the server
     * ([AppDataRepository.usernameTaken]), not against the cache: a taken
     * name of an account that was never loaded here must be rejected too
     * (point 17); the transaction of the save has the final word. A taken
     * e-mail is refused by Firebase Auth itself. Like the rest of the
     * ViewModel, this one waits before touching the state: Settings must
     * only say "Profile updated" when the data really reached the
     * database, and show [ProfileEditError.SAVE_FAILED] otherwise. When
     * the e-mail changes, [currentPassword] re-authenticates the account
     * first (Firebase requires it); if the Firestore write then fails,
     * the Auth e-mail is rolled back so both sides never disagree.
     *
     * @return null on success or the error to show.
     */
    suspend fun updateProfile(
        username: String,
        email: String,
        currentPassword: String
    ): ProfileEditError? {
        val name = username.trim()
        val mail = email.trim()
        if (name.isEmpty()) return ProfileEditError.EMPTY_USERNAME
        if (!mail.contains("@") || !mail.contains(".")) return ProfileEditError.INVALID_EMAIL
        val meId = _uiState.value.currentUserId
        val me = currentUser() ?: repository.loadUser(meId)
        if (me == null) return ProfileEditError.SAVE_FAILED
        // Unchanged values are taken by definition: skip their queries.
        try {
            if (!name.equals(me.username) && repository.usernameTaken(name, meId)) {
                return ProfileEditError.USERNAME_TAKEN
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // Unverifiable right now: better refuse than overwrite a
            // name somebody else is using.
            return ProfileEditError.SAVE_FAILED
        }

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
        val saveError = try {
            repository.updateAccount(meId, name, mail)
            null
        } catch (e: CancellationException) {
            throw e
        } catch (e: UsernameTakenException) {
            // Somebody claimed the name between the check and the save.
            ProfileEditError.USERNAME_TAKEN
        } catch (e: Exception) {
            ProfileEditError.SAVE_FAILED
        }
        if (saveError != null) {
            // The Firestore write failed after Auth already changed: put the
            // e-mail back so both stay in sync (best effort, like the
            // registration rollback in FirebaseAuthRepository).
            if (emailChanged) {
                runCatching { authRepository.updateEmail(previousEmail, currentPassword) }
            }
            return saveError
        }
        _uiState.update { s -> s.replaceUser(me.copy(username = name, email = mail)) }
        return null
    }

    /**
     * Makes the photo picked at [localUri] the profile photo of the
     * logged-in user. The [repository] stores it as a blob in the user
     * document (Phase 4: no Cloud Storage) and returns the URL to display
     * on this device.
     */
    suspend fun setProfilePhoto(localUri: String) {
        val meId = _uiState.value.currentUserId
        // A removal of the old photo that still waits for its snackbar is
        // dropped: the new photo replaces it anyway, and writing the
        // removal afterwards would delete the new one.
        if (pendingRemoval is PendingRemoval.AvatarRemoved) {
            pendingRemoval = null
            _uiState.update { it.copy(undoNotice = null) }
        }
        try {
            val url = repository.setAvatarPhoto(meId, localUri)
            _uiState.update { s ->
                s.users.find { it.id == meId }
                    ?.let { s.replaceUser(it.copy(avatarUrl = url)) } ?: s
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // Saving failed: the avatar keeps its current photo and the
            // user is warned instead of thinking the new one was saved.
            reportWriteError()
        }
    }

    /**
     * Removes the profile photo; the avatar shows the initial again at
     * once. The photo is only deleted in Firestore once the undo snackbar
     * is gone ([commitPendingRemoval]), so "Undo" needs no new upload.
     */
    fun removeProfilePhoto() {
        val me = currentUser() ?: return
        val photo = me.avatarUrl ?: return
        startRemoval(PendingRemoval.AvatarRemoved(me.id, photo), NoticeText.AvatarRemoved)
        _uiState.update { s -> s.replaceUser(me.withPendingRemoval()) }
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
     *
     * An author the cache does not know yet counts as visible (the
     * callers fetch the document first and re-check).
     */
    fun canSeeProfileContent(ownerId: String): Boolean =
        _uiState.value.let { s -> canSee(s.users.find { it.id == ownerId }, s.currentUserId, s.users) }

    private fun canSee(owner: User?, meId: String, users: List<User>): Boolean {
        owner ?: return true
        if (!owner.isPrivate) return true
        if (owner.id == meId) return true
        return users.find { it.id == meId }?.followingIds?.contains(owner.id) == true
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
     *
     * When the target document is not in the cache yet, it is fetched
     * first and the action runs once it arrived.
     *
     * Following or unfollowing changes the network of the feed (me +
     * followed profiles, point 7), so the feed page and its live query
     * are restarted as soon as the write succeeds.
     */
    fun toggleFollow(targetId: String) {
        val meId = _uiState.value.currentUserId
        if (targetId == meId) return
        val me = userById(meId) ?: return
        val target = userById(targetId) ?: run {
            fetchUserThen(targetId) { toggleFollow(targetId) }
            return
        }

        if (me.followingIds.contains(targetId)) {
            // Unfollow: the two sides go in one atomic batch. The `-`
            // operator drops every copy, so a follower duplicated by an
            // old double tap is cleaned up here too.
            updateUsers(
                mapOf(
                    meId to { u: User -> u.copy(followingIds = u.followingIds - targetId) },
                    targetId to { u: User -> u.copy(followerIds = u.followerIds - meId) }
                ),
                onSaved = ::refreshFeed
            )
            return
        }
        if (target.isPrivate) {
            if (!target.pendingFollowerRequestIds.contains(meId)) {
                // distinct(): two quick taps must not queue the same
                // request twice (the owner would see it in the dialog).
                updateUser(targetId, onSaved = { push(PushEvent.FollowRequest(targetId)) }) {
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
            ),
            onSaved = ::refreshFeed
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

    /**
     * Rejects a request without connecting the two users. The request
     * disappears at once but is only removed in Firestore once the undo
     * snackbar is gone ([commitPendingRemoval]).
     */
    fun declineFollowRequest(requesterId: String) {
        val me = currentUser() ?: return
        val index = me.pendingFollowerRequestIds.indexOf(requesterId)
        if (index < 0) return
        val name = userById(requesterId)?.username
        startRemoval(
            PendingRemoval.RequestDeclined(me.id, requesterId, index),
            NoticeText.RequestDeclined(name)
        )
        _uiState.update { s -> s.replaceUser(me.withPendingRemoval()) }
    }

    // --- Data loading: session, feed pages and live queries (points 7, 14, 17) ---

    /**
     * Reads the session profile and the first page of the feed when the
     * app enters the main graph. Nothing else is downloaded: every other
     * screen fetches what it needs on demand ([ensureProfile],
     * [ensureTrip], [ensureMyTrips], [onSearchQuery]).
     *
     * A failing read (no network, missing permissions, deleted project...)
     * never crashes the app: the session is kept and the state flags
     * [AppUiState.loadError] so the screens can show an error instead of
     * dying with an unhandled Firestore exception.
     *
     * From then on the live queries keep the state up to date: a like, a
     * follow or an accepted request from another device reaches the
     * screens without restarting the app (see [watchData]).
     */
    fun load() {
        // A removal still waiting for its undo snackbar belongs to the
        // state about to be dropped: write it now.
        commitPendingRemoval()
        sessionGen++
        val gen = sessionGen
        val userId = repository.currentUserId ?: ""
        // A retry or a new session starts from a clean slate.
        _uiState.update { AppUiState(currentUserId = userId, users = emptyList(), trips = emptyList()) }
        feedCursor = null
        profileAuthorId = null
        profileCursor = null
        myTripsLoaded = false
        myTripsLoading = false
        pendingUserLoads.clear()
        searchJob?.cancel()
        searchJob = null
        viewModelScope.launch {
            try {
                val me = repository.loadSessionUser()
                if (me == null && userId.isNotEmpty()) {
                    // Signed in but the profile document could not be
                    // rebuilt: the session is unusable, flag it like any
                    // other failed read so the screens offer a retry.
                    throw IllegalStateException("session profile missing")
                }
                _uiState.update { s ->
                    s.copy(
                        currentUserId = userId,
                        users = listOfNotNull(me),
                        isLoading = false,
                        loadError = false
                    )
                }
                if (me != null) {
                    fetchFirstFeedPage()
                    // The banner of follow requests resolves these ids.
                    cacheMissingUsers(me.pendingFollowerRequestIds)
                } else {
                    // Signed out: there is no network to paginate.
                    _uiState.update { it.copy(feedEnd = true) }
                }
                if (gen == sessionGen) {
                    _uiState.update { it.copy(isLoading = false, loadError = false) }
                    watchData()
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // The database could not be read: keep the session alive and
                // flag the failure instead of letting the app close.
                if (gen == sessionGen) {
                    _uiState.update { it.copy(currentUserId = userId, isLoading = false, loadError = true) }
                }
            }
        }
    }

    /**
     * Fetches the newest feed page (me + followed profiles, point 7) into
     * the state and moves the cursor to its end. The caller handles the
     * error: [load] flags [AppUiState.loadError], a refresh after a
     * follow flags [AppUiState.feedPageError].
     */
    private suspend fun fetchFirstFeedPage() {
        val network = networkIdsOf()
        val page = repository.loadFeedPage(network, FEED_PAGE_SIZE, null)
        feedCursor = page.cursor
        _uiState.update { s ->
            s.copy(
                feed = page.items.withoutPendingRemoval(),
                feedEnd = page.cursor == null,
                feedLoading = false,
                feedPageError = false,
                trips = s.trips.withAllTrips(page.items)
            )
        }
        cacheMissingUsers(page.items.map { it.authorId })
    }

    /** Ids whose trips belong to my feed: me and everyone I follow. */
    private fun networkIdsOf(): List<String> {
        val me = currentUser() ?: return emptyList()
        return (listOf(me.id) + me.followingIds).distinct()
    }

    /**
     * Loads the next feed page after the cursor and appends it (point 14).
     * Doubles as the retry of a page that failed ([AppUiState.feedPageError]),
     * because the cursor only moves when a page really arrived.
     */
    fun loadMoreFeed() {
        val state = _uiState.value
        if (state.isLoading || state.feedLoading || state.feedEnd) return
        val gen = sessionGen
        _uiState.update { it.copy(feedLoading = true, feedPageError = false) }
        viewModelScope.launch {
            try {
                val network = networkIdsOf()
                if (network.isEmpty()) {
                    if (gen == sessionGen) {
                        _uiState.update { it.copy(feedLoading = false, feedEnd = true) }
                    }
                    return@launch
                }
                val page = repository.loadFeedPage(network, FEED_PAGE_SIZE, feedCursor)
                if (gen != sessionGen) return@launch
                feedCursor = page.cursor
                _uiState.update { s ->
                    s.copy(
                        feed = s.feed.withAllTrips(page.items),
                        trips = s.trips.withAllTrips(page.items),
                        feedLoading = false,
                        feedEnd = page.cursor == null
                    )
                }
                cacheMissingUsers(page.items.map { it.authorId })
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (gen == sessionGen) {
                    _uiState.update { it.copy(feedLoading = false, feedPageError = true) }
                }
            }
        }
    }

    /**
     * Loads the profile document of [userId] when the cache does not know
     * it yet and continues with the content of that profile (trips page 1,
     * the "posts" count and the follower/following documents).
     *
     * A locked profile (private and not followed) only loads its document:
     * its trips and relations are never fetched (point 17). The fetch
     * states live in [AppUiState.loadingIds] and [AppUiState.failedIds],
     * so the screen shows a spinner, an error with retry, or "not found"
     * instead of flashing the wrong state.
     */
    fun ensureProfile(userId: String) {
        if (userId.isEmpty()) return
        val cached = userById(userId)
        if (cached != null) {
            // The document arrived by another path (feed, search): a
            // stale fetch error no longer applies.
            if (userId in _uiState.value.failedIds) {
                _uiState.update { it.copy(failedIds = it.failedIds - userId) }
            }
            loadProfileContent(userId)
            return
        }
        if (userId in _uiState.value.loadingIds) return
        val gen = sessionGen
        _uiState.update { it.copy(loadingIds = it.loadingIds + userId, failedIds = it.failedIds - userId) }
        viewModelScope.launch {
            try {
                val user = repository.loadUser(userId)
                if (gen != sessionGen) return@launch
                _uiState.update { s ->
                    s.copy(
                        loadingIds = s.loadingIds - userId,
                        users = if (user == null) s.users else s.users.withAllUsers(listOf(user))
                    )
                }
                if (user != null) loadProfileContent(userId)
            } catch (e: CancellationException) {
                if (gen == sessionGen) {
                    _uiState.update { it.copy(loadingIds = it.loadingIds - userId) }
                }
                throw e
            } catch (e: Exception) {
                if (gen == sessionGen) {
                    _uiState.update { s ->
                        s.copy(loadingIds = s.loadingIds - userId, failedIds = s.failedIds + userId)
                    }
                }
            }
        }
    }

    /**
     * Loads the first page of the trip list of [userId], the exact number
     * of its posts (counted on the server, without downloading them) and
     * its follower/following documents — once per profile and only when
     * the profile is visible.
     */
    private fun loadProfileContent(userId: String) {
        val owner = userById(userId) ?: return
        if (profileAuthorId == userId) return
        profileAuthorId = userId
        profileCursor = null
        if (!canSeeProfileContent(userId)) {
            // Locked: no trips, no count, no relations. The screen shows
            // the private notice and there is nothing left to paginate.
            _uiState.update {
                it.copy(profileTripsLoading = false, profileTripsEnd = true, profileTripsError = false)
            }
            return
        }
        val gen = sessionGen
        _uiState.update { it.copy(profileTripsLoading = true, profileTripsEnd = false, profileTripsError = false) }
        viewModelScope.launch {
            try {
                val page = repository.loadTripsOf(userId, PROFILE_PAGE_SIZE, null)
                val count = repository.countTripsOf(userId)
                // Followers, following and (on my own profile) the people
                // waiting for an answer; only the ids the cache lacks.
                val relationIds = (
                    owner.followerIds + owner.followingIds +
                        if (userId == _uiState.value.currentUserId) owner.pendingFollowerRequestIds
                        else emptyList()
                    ).distinct().filter { userById(it) == null }
                val relations = repository.loadUsers(relationIds)
                if (gen != sessionGen) return@launch
                profileCursor = page.cursor
                _uiState.update { s ->
                    s.copy(
                        trips = s.trips.withAllTrips(page.items),
                        profileTripsLoading = false,
                        profileTripsEnd = page.cursor == null,
                        postCounts = s.postCounts + (userId to count),
                        users = s.users.withAllUsers(relations)
                    )
                }
            } catch (e: CancellationException) {
                if (gen == sessionGen) {
                    _uiState.update { it.copy(profileTripsLoading = false) }
                }
                throw e
            } catch (e: Exception) {
                if (gen == sessionGen) {
                    _uiState.update { it.copy(profileTripsLoading = false, profileTripsError = true) }
                }
            }
        }
    }

    /**
     * Loads the next page of trips of the profile being opened (point 14)
     * and appends it to the cache. Also the retry of a failed page: the
     * cursor only moves when a page really arrived, so after a failure it
     * fetches the same page again.
     */
    fun loadMoreProfileTrips() {
        val authorId = profileAuthorId ?: return
        val state = _uiState.value
        if (state.isLoading || state.profileTripsLoading || state.profileTripsEnd) return
        val gen = sessionGen
        _uiState.update { it.copy(profileTripsLoading = true, profileTripsError = false) }
        viewModelScope.launch {
            try {
                val page = repository.loadTripsOf(authorId, PROFILE_PAGE_SIZE, profileCursor)
                if (gen != sessionGen) return@launch
                profileCursor = page.cursor
                _uiState.update { s ->
                    s.copy(
                        trips = s.trips.withAllTrips(page.items),
                        profileTripsLoading = false,
                        profileTripsEnd = page.cursor == null
                    )
                }
            } catch (e: CancellationException) {
                if (gen == sessionGen) {
                    _uiState.update { it.copy(profileTripsLoading = false) }
                }
                throw e
            } catch (e: Exception) {
                if (gen == sessionGen) {
                    _uiState.update { it.copy(profileTripsLoading = false, profileTripsError = true) }
                }
            }
        }
    }

    /**
     * Fetches one trip document (and its author) when a route opens a
     * trip the cache does not hold — deep links and cold starts used to
     * depend on the whole collection being downloaded (point 17).
     */
    fun ensureTrip(tripId: String) {
        if (tripId.isEmpty()) return
        val cached = tripById(tripId)
        if (cached != null) {
            if (tripId in _uiState.value.failedIds) {
                _uiState.update { it.copy(failedIds = it.failedIds - tripId) }
            }
            cacheMissingUsers(listOf(cached.authorId))
            return
        }
        if (tripId in _uiState.value.loadingIds) return
        val gen = sessionGen
        _uiState.update { it.copy(loadingIds = it.loadingIds + tripId, failedIds = it.failedIds - tripId) }
        viewModelScope.launch {
            try {
                val trip = repository.loadTrip(tripId)
                if (gen != sessionGen) return@launch
                _uiState.update { s ->
                    s.copy(
                        loadingIds = s.loadingIds - tripId,
                        trips = if (trip == null) s.trips else s.trips.withAllTrips(listOf(trip))
                    )
                }
                if (trip != null) cacheMissingUsers(listOf(trip.authorId))
            } catch (e: CancellationException) {
                if (gen == sessionGen) {
                    _uiState.update { it.copy(loadingIds = it.loadingIds - tripId) }
                }
                throw e
            } catch (e: Exception) {
                if (gen == sessionGen) {
                    _uiState.update { s ->
                        s.copy(loadingIds = s.loadingIds - tripId, failedIds = s.failedIds + tripId)
                    }
                }
            }
        }
    }

    /**
     * Loads the trips of the logged-in user for the map and the Add Entry
     * menu (up to [MY_TRIPS_LIMIT]; the map draws all of its pins at once,
     * so it caps itself instead of paginating).
     */
    fun ensureMyTrips() {
        val meId = _uiState.value.currentUserId
        if (meId.isEmpty() || myTripsLoaded || myTripsLoading) return
        myTripsLoading = true
        val gen = sessionGen
        viewModelScope.launch {
            try {
                val page = repository.loadTripsOf(meId, MY_TRIPS_LIMIT, null)
                myTripsLoaded = true
                if (gen == sessionGen) {
                    _uiState.update { s ->
                        s.copy(trips = s.trips.withAllTrips(page.items), myTripsLoaded = true)
                    }
                }
            } catch (e: CancellationException) {
                myTripsLoading = false
                throw e
            } catch (e: Exception) {
                // No map-wide error state: revisiting the tab retries.
            }
            myTripsLoading = false
        }
    }

    /** Collectors of the live queries; stopped again on sign-out. */
    private fun watchData() {
        if (watchJobs.isEmpty()) {
            val meId = _uiState.value.currentUserId
            if (meId.isNotEmpty()) {
                watchJobs = listOf(
                    viewModelScope.launch {
                        // The own document carries the follow lists, the
                        // privacy switch and the profile data: a change
                        // made on another device reaches this one live.
                        repository.observeUser(meId).collect { user ->
                            if (user == null) return@collect
                            val previous = userById(meId)?.followingIds
                            _uiState.update { s ->
                                s.copy(
                                    users = s.users.withAllUsers(listOf(user)),
                                    peopleResults = s.peopleResults.withAllUsers(listOf(user))
                                )
                            }
                            // Following somebody on another device changes
                            // my network: the feed has to watch the new one.
                            if (previous != null && previous != user.followingIds) {
                                refreshFeed()
                            }
                        }
                    },
                    viewModelScope.launch {
                        activityRepository.observeEntries(meId).collect { entries ->
                            _uiState.update { it.copy(activity = entries) }
                            // The rows show the avatars of the actors.
                            cacheMissingUsers(entries.map { it.actorId })
                        }
                    },
                    viewModelScope.launch {
                        activityRepository.observePrefs(meId).collect { prefs ->
                            _uiState.update { it.copy(notificationPrefs = prefs) }
                        }
                    }
                )
            }
        }
        startFeedWatch(networkIdsOf())
    }

    /**
     * Watches the first page of the feed: a like, a new trip or a delete
     * reaches the Explore tab without restarting the app (point 27). The
     * **first** emission of a fresh watcher replaces the page (it is the
     * newest state of the network); later emissions merge, so pages the
     * user already scrolled to are never dropped.
     */
    private fun startFeedWatch(networkIds: List<String>) {
        feedWatchJob?.cancel()
        feedWatchJob = null
        if (networkIds.isEmpty()) return
        var firstEmission = true
        feedWatchJob = viewModelScope.launch {
            repository.observeFeed(networkIds).collect { page ->
                _uiState.update { s ->
                    val feed = if (firstEmission) page.withoutPendingRemoval() else s.feed.withAllTrips(page)
                    firstEmission = false
                    s.copy(feed = feed, trips = s.trips.withAllTrips(page))
                }
                cacheMissingUsers(page.map { it.authorId })
            }
        }
    }

    /**
     * Reloads the first feed page and restarts its live query after the
     * network of the feed changed (follow/unfollow here or on another
     * device). Failures flag [AppUiState.feedPageError], whose footer
     * offers a retry.
     */
    private fun refreshFeed() {
        _uiState.update { it.copy(feedLoading = true, feedPageError = false) }
        startFeedWatch(networkIdsOf())
        val gen = sessionGen
        viewModelScope.launch {
            try {
                fetchFirstFeedPage()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (gen == sessionGen) {
                    _uiState.update { it.copy(feedLoading = false, feedPageError = true) }
                }
            }
        }
    }

    /**
     * Fetches the user documents of [ids] that are not in the cache yet,
     * in one chunked query (the `in` limit of Firestore is 30, handled by
     * the repository). Feed cards and relation lists need the author of
     * every trip they show; the ids already being fetched are skipped so
     * concurrent emissions cannot queue the same query twice.
     */
    private fun cacheMissingUsers(ids: List<String>) {
        val missing = ids.distinct().filter {
            it.isNotEmpty() && userById(it) == null && it !in pendingUserLoads
        }
        if (missing.isEmpty()) return
        pendingUserLoads += missing
        val gen = sessionGen
        viewModelScope.launch {
            try {
                val users = repository.loadUsers(missing)
                if (gen == sessionGen) {
                    _uiState.update { s -> s.copy(users = s.users.withAllUsers(users)) }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // Cards fall back to an empty author; the next emission
                // or ensure tries again (the ids are not pending anymore).
            } finally {
                pendingUserLoads -= missing
            }
        }
    }

    /** Clears the loaded data; the next sign-in loads it again. */
    fun onSignOut() {
        // Written with this session's generation: if it fails, the restore
        // is skipped instead of reaching the next session's state.
        commitPendingRemoval()
        sessionGen++
        // Stop the live collectors first, so a late emission cannot
        // repopulate the state of the next session with this session's data.
        stopWatching()
        feedCursor = null
        profileAuthorId = null
        profileCursor = null
        myTripsLoaded = false
        myTripsLoading = false
        pendingUserLoads.clear()
        _uiState.update { AppUiState(currentUserId = "", users = emptyList(), trips = emptyList()) }
    }

    /** Stops every live query (own profile, feed, activity) and a running search. */
    private fun stopWatching() {
        watchJobs.forEach { it.cancel() }
        watchJobs = emptyList()
        feedWatchJob?.cancel()
        feedWatchJob = null
        searchJob?.cancel()
        searchJob = null
    }

    // --- Account deletion (Settings) ---

    /**
     * Deletes the signed-in account for good: checks [password] (Firebase
     * requires a fresh login and it confirms the intent), removes all of
     * the user's data from Firestore ([AppDataRepository.deleteUserData]),
     * invalidates this device's push token and finally deletes the Firebase
     * Auth account, which ends the session and brings back Login.
     *
     * It runs in [viewModelScope], not in the screen's scope: the profile
     * disappears on the way, and the Settings screen with it, which must
     * not cancel a half-finished deletion. The live queries are stopped
     * first for the same reason, and a removal still waiting for its undo
     * snackbar is dropped instead of being written into the deleted data.
     *
     * Progress and errors are reported in [AppUiState.accountDeletion].
     */
    fun deleteAccount(password: String) {
        if (_uiState.value.accountDeletion == AccountDeletion.InProgress) return
        val userId = _uiState.value.currentUserId
        if (password.isEmpty() || userId.isEmpty()) {
            _uiState.update { it.copy(accountDeletion = AccountDeletion.Failed(AccountDeletionError.WRONG_PASSWORD)) }
            return
        }
        _uiState.update { it.copy(accountDeletion = AccountDeletion.InProgress) }
        viewModelScope.launch {
            authRepository.verifyPassword(password)?.let { error ->
                _uiState.update { it.copy(accountDeletion = AccountDeletion.Failed(error)) }
                return@launch
            }
            pendingRemoval = null
            stopWatching()
            try {
                repository.deleteUserData(userId)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // Part of the data may be gone already; a new attempt picks
                // up the rest. Until then the app shows what is left.
                _uiState.update { it.copy(accountDeletion = AccountDeletion.Failed(AccountDeletionError.FAILED)) }
                watchData()
                return@launch
            }
            deviceTokens.unregister()
            if (authRepository.deleteAccount()) {
                _uiState.update { it.copy(accountDeletion = AccountDeletion.Done) }
            } else {
                // The data is gone but the login still exists: the dialog
                // stays open, and trying again deletes the login.
                _uiState.update { it.copy(accountDeletion = AccountDeletion.Failed(AccountDeletionError.FAILED)) }
            }
        }
    }

    /** The delete-account dialog was closed: forget a shown error. */
    fun clearAccountDeletionError() {
        if (_uiState.value.accountDeletion is AccountDeletion.Failed) {
            _uiState.update { it.copy(accountDeletion = AccountDeletion.Idle) }
        }
    }

    // --- Removals with undo (Shneiderman: easy reversal of actions) ---

    /**
     * A removal the screens already show as done, whose write waits until
     * the undo snackbar is gone. Only one is pending at a time, like the
     * snackbar itself: a new removal writes the previous one first.
     */
    private sealed interface PendingRemoval {
        data class TripDeleted(
            val trip: Trip,
            /**
             * Positions in the feed and in the search results (-1 when not
             * listed there): "Undo" puts the trip back exactly where it was,
             * also between trips with the same creation time.
             */
            val feedIndex: Int,
            val resultsIndex: Int
        ) : PendingRemoval

        data class AvatarRemoved(val userId: String, val avatarUrl: String) : PendingRemoval

        data class RequestDeclined(
            val ownerId: String,
            val requesterId: String,
            /** Position in the request list, so "Undo" puts it back there. */
            val index: Int
        ) : PendingRemoval
    }

    private var pendingRemoval: PendingRemoval? = null
    private var lastUndoNoticeId = 0L

    /**
     * Makes [removal] the pending one and shows its snackbar. A removal
     * that was still pending is written first. The caller then removes
     * the item from the state.
     */
    private fun startRemoval(removal: PendingRemoval, message: NoticeText) {
        commitPendingRemoval()
        pendingRemoval = removal
        lastUndoNoticeId++
        _uiState.update { it.copy(undoNotice = UndoNotice(lastUndoNoticeId, message)) }
    }

    /**
     * "Undo" in the snackbar of notice [noticeId]: puts the removed item
     * back. Nothing was written, so nothing has to be stored again. An
     * answer to an older notice (already written) is ignored.
     */
    fun undoRemoval(noticeId: Long) {
        if (noticeId != _uiState.value.undoNotice?.id) return
        val removal = pendingRemoval ?: return
        pendingRemoval = null
        _uiState.update { it.copy(undoNotice = null) }
        restoreRemoved(removal)
    }

    /**
     * Writes the pending removal: its snackbar went away without "Undo",
     * another removal replaces it, or the session ends (logout, reload).
     * [noticeId] ignores a late answer to an older snackbar; null writes
     * whatever is pending.
     */
    fun commitPendingRemoval(noticeId: Long? = null) {
        if (noticeId != null && noticeId != _uiState.value.undoNotice?.id) return
        val removal = pendingRemoval ?: return
        pendingRemoval = null
        _uiState.update { it.copy(undoNotice = null) }
        writeRemoval(removal, viewModelScope)
    }

    /**
     * Sends [removal] to Firestore. When it fails, the item comes back on
     * the screens (unless the session changed meanwhile) and the user is
     * warned instead of believing it was removed.
     */
    private fun writeRemoval(removal: PendingRemoval, scope: CoroutineScope) {
        val gen = sessionGen
        scope.launch {
            try {
                when (removal) {
                    is PendingRemoval.TripDeleted -> repository.deleteTrip(removal.trip.id)
                    is PendingRemoval.AvatarRemoved -> repository.removeAvatarPhoto(removal.userId)
                    is PendingRemoval.RequestDeclined -> repository.updateUser(removal.ownerId) {
                        it.copy(pendingFollowerRequestIds = it.pendingFollowerRequestIds - removal.requesterId)
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (gen == sessionGen) {
                    restoreRemoved(removal)
                    reportWriteError()
                }
            }
        }
    }

    /** Puts a removed item back into the state (after "Undo" or a failed write). */
    private fun restoreRemoved(removal: PendingRemoval) {
        _uiState.update { s ->
            when (removal) {
                is PendingRemoval.TripDeleted -> {
                    val trip = removal.trip
                    // A snapshot may already have brought it back.
                    if (s.trips.any { it.id == trip.id }) return@update s
                    s.copy(
                        trips = (s.trips + trip).sortedByDescending { it.createdAt },
                        feed = s.feed.withTripAt(removal.feedIndex, trip),
                        tripResults = s.tripResults.withTripAt(removal.resultsIndex, trip),
                        postCounts = s.postCounts.plusPost(trip)
                    )
                }
                is PendingRemoval.AvatarRemoved -> {
                    val user = s.users.find { it.id == removal.userId } ?: return@update s
                    s.replaceUser(user.copy(avatarUrl = removal.avatarUrl))
                }
                is PendingRemoval.RequestDeclined -> {
                    val user = s.users.find { it.id == removal.ownerId } ?: return@update s
                    val requests = user.pendingFollowerRequestIds
                    if (removal.requesterId in requests) return@update s
                    s.replaceUser(
                        user.copy(
                            pendingFollowerRequestIds = requests.toMutableList().apply {
                                add(minOf(removal.index, size), removal.requesterId)
                            }
                        )
                    )
                }
            }
        }
    }

    /** Puts [trip] back at [index] (-1: it was not listed, nothing to do). */
    private fun List<Trip>.withTripAt(index: Int, trip: Trip): List<Trip> =
        if (index < 0 || any { it.id == trip.id }) this
        else toMutableList().apply { add(minOf(index, size), trip) }

    /** Leaves out the trip whose delete waits for the undo snackbar. */
    private fun List<Trip>.withoutPendingRemoval(): List<Trip> {
        val deletedId = (pendingRemoval as? PendingRemoval.TripDeleted)?.trip?.id ?: return this
        return filterNot { it.id == deletedId }
    }

    /**
     * Applies the pending removal to a user document, so a fresh read of
     * it (a snapshot of the own profile) cannot bring the item back
     * while the snackbar still offers "Undo".
     */
    private fun User.withPendingRemoval(): User = when (val removal = pendingRemoval) {
        is PendingRemoval.AvatarRemoved ->
            if (id == removal.userId) copy(avatarUrl = null) else this
        is PendingRemoval.RequestDeclined ->
            if (id == removal.ownerId) {
                copy(pendingFollowerRequestIds = pendingFollowerRequestIds - removal.requesterId)
            } else {
                this
            }
        else -> this
    }

    /**
     * The app is closing (e.g. "Exit" right after a delete): the snackbar
     * will never answer, so the pending removal is written now.
     * [viewModelScope] is already cancelled here, so it runs on a scope of
     * its own; Firestore queues the write as soon as it is started.
     */
    override fun onCleared() {
        pendingRemoval?.let { removal ->
            pendingRemoval = null
            writeRemoval(removal, CoroutineScope(Dispatchers.Main.immediate))
        }
    }

    // --- Optimistic writes ---

    /**
     * Optimistically applies [transform] to trip [tripId] and sends the
     * same change to Firestore as a transaction over the **latest**
     * stored copy, so a like or an edit made by another device in the
     * meantime is never overwritten by a stale local copy. When the
     * write fails, the optimistic change is put back only if the
     * screens still show it (a snapshot may have already replaced it)
     * and the user is warned through [AppUiState.writeError].
     *
     * The trip lives in the feed, in the cache and in the search results
     * at the same time, so the change is applied to all three.
     *
     * @param onSaved runs after the change really reached Firestore.
     */
    private fun mutateTrip(tripId: String, onSaved: (() -> Unit)? = null, transform: (Trip) -> Trip) {
        val before = _uiState.value.trips.find { it.id == tripId } ?: return
        val after = transform(before)
        _uiState.update { s -> s.replaceTrip(after) }
        viewModelScope.launch {
            try {
                repository.updateTrip(tripId, transform)
                onSaved?.invoke()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _uiState.update { s ->
                    if (s.trips.find { it.id == tripId } != after) s
                    else {
                        // A pin selected while the change was still
                        // optimistic can point past the restored trip
                        // (the rollback of a just added stop): fall back
                        // to the trip, like updateTrip does for a stop
                        // that no longer exists.
                        val selection = s.mapSelection
                        val pointsPastTrip = selection is MapSelection.EntrySelected &&
                            selection.tripId == tripId &&
                            selection.placeIndex >= before.places.size
                        val restored = s.replaceTrip(before)
                        if (pointsPastTrip) {
                            restored.copy(mapSelection = MapSelection.TripSelected(tripId))
                        } else {
                            restored
                        }
                    }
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
     *
     * @param onSaved runs after the change really reached Firestore.
     */
    private fun updateUser(id: String, onSaved: (() -> Unit)? = null, transform: (User) -> User) {
        val before = _uiState.value.users.find { it.id == id } ?: return
        val after = transform(before)
        _uiState.update { s -> s.replaceUser(after) }
        viewModelScope.launch {
            try {
                repository.updateUser(id, transform)
                onSaved?.invoke()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _uiState.update { s ->
                    if (s.users.find { it.id == id } != after) s
                    else s.replaceUser(before)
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
     *
     * @param onSaved runs after the batch really reached Firestore (used
     * to refresh the feed of a new network); it never runs on failure.
     */
    private fun updateUsers(transforms: Map<String, (User) -> User>, onSaved: (() -> Unit)? = null) {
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
            s.copy(
                users = s.users.map { u -> afters[u.id] ?: u },
                peopleResults = s.peopleResults.map { u -> afters[u.id] ?: u }
            )
        }
        val gen = sessionGen
        viewModelScope.launch {
            try {
                repository.updateUserBatch(stored)
                if (gen == sessionGen) onSaved?.invoke()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (gen == sessionGen) {
                    _uiState.update { s ->
                        s.copy(
                            users = s.users.map { u ->
                                val after = afters[u.id] ?: return@map u
                                // A snapshot may already hold a fresher value: keep it.
                                if (u != after) u else befores.getValue(u.id)
                            },
                            peopleResults = s.peopleResults.map { u ->
                                val after = afters[u.id] ?: return@map u
                                if (u != after) u else befores.getValue(u.id)
                            }
                        )
                    }
                    reportWriteError()
                }
            }
        }
    }

    /**
     * Loads [userId] once and runs [then] with the fresh document; gives
     * up silently when it does not exist or the session changed meanwhile.
     */
    private fun fetchUserThen(userId: String, then: (User) -> Unit) {
        val gen = sessionGen
        viewModelScope.launch {
            val user = try {
                repository.loadUser(userId)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                null
            }
            if (gen != sessionGen || user == null) return@launch
            _uiState.update { s -> s.copy(users = s.users.withAllUsers(listOf(user))) }
            then(user)
        }
    }

    /**
     * Reports a saved [event] to the notify Worker. A failed report is not
     * shown: the change itself is stored, only the push to the other user
     * is lost.
     */
    private fun push(event: PushEvent) {
        viewModelScope.launch {
            try {
                pushNotifier.notify(event)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // Lost push, see above.
            }
        }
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

    // --- Cache helpers (document lists keyed by id, newest trips first) ---

    /**
     * Replaces [items] by id or appends them, keeping trips newest first.
     * Every read of trips goes through here, so a trip whose delete waits
     * for the undo snackbar is kept off the screens.
     */
    private fun List<Trip>.withAllTrips(items: List<Trip>): List<Trip> {
        val fresh = items.withoutPendingRemoval()
        if (fresh.isEmpty()) return this
        val newIds = fresh.map { it.id }.toSet()
        return (filterNot { it.id in newIds } + fresh).sortedByDescending { it.createdAt }
    }

    /**
     * Same for user documents (their order carries no meaning); a removal
     * that waits for the undo snackbar is applied to the fresh copies too.
     */
    private fun List<User>.withAllUsers(items: List<User>): List<User> {
        if (items.isEmpty()) return this
        val fresh = items.map { it.withPendingRemoval() }
        val newIds = fresh.map { it.id }.toSet()
        return filterNot { it.id in newIds } + fresh
    }

    /** Applies [trip] to the cache, the feed and the search results. */
    private fun AppUiState.replaceTrip(trip: Trip): AppUiState = copy(
        trips = trips.map { if (it.id == trip.id) trip else it },
        feed = feed.map { if (it.id == trip.id) trip else it },
        tripResults = tripResults.map { if (it.id == trip.id) trip else it }
    )

    /** Applies [user] to the cache and to the people search results. */
    private fun AppUiState.replaceUser(user: User): AppUiState = copy(
        users = users.map { if (it.id == user.id) user else it },
        peopleResults = peopleResults.map { if (it.id == user.id) user else it }
    )

    /** +1 on the "posts" stat of the author, when that stat is loaded. */
    private fun Map<String, Int>.plusPost(trip: Trip): Map<String, Int> =
        this[trip.authorId]?.let { this + (trip.authorId to (it + 1)) } ?: this

    /** -1 on the "posts" stat of the author, when that stat is loaded. */
    private fun Map<String, Int>.minusPost(trip: Trip): Map<String, Int> =
        this[trip.authorId]?.let { this + (trip.authorId to (it - 1)) } ?: this
}
