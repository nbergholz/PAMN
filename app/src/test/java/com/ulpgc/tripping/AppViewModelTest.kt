package com.ulpgc.tripping

import com.ulpgc.tripping.data.PreviewData
import com.ulpgc.tripping.data.model.AccountDeletion
import com.ulpgc.tripping.data.model.AccountDeletionError
import com.ulpgc.tripping.data.model.ActivityEntry
import com.ulpgc.tripping.data.model.ActivityType
import com.ulpgc.tripping.data.model.GeoBounds
import com.ulpgc.tripping.data.model.MapSelection
import com.ulpgc.tripping.data.model.NoticeText
import com.ulpgc.tripping.data.model.NotificationPrefs
import com.ulpgc.tripping.data.model.PlaceKind
import com.ulpgc.tripping.data.model.ProfileEditError
import com.ulpgc.tripping.data.model.Trip
import com.ulpgc.tripping.data.model.TripPlace
import com.ulpgc.tripping.data.model.TripPhoto
import com.ulpgc.tripping.data.model.startDate
import com.ulpgc.tripping.data.remote.DeviceTokens
import com.ulpgc.tripping.data.remote.PlaceResult
import com.ulpgc.tripping.data.remote.PushEvent
import com.ulpgc.tripping.data.remote.PushNotifier
import com.ulpgc.tripping.ui.viewmodel.AppViewModel
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * Unit tests for [AppViewModel], the ViewModel shared by the
 * Explore, Map and Profile screens.
 */
class AppViewModelTest {

    /** Records the events reported to the notify Worker. */
    private class FakePushNotifier : PushNotifier {
        val events = mutableListOf<PushEvent>()

        override suspend fun notify(event: PushEvent) {
            events += event
        }
    }

    /** Counts how often the push token of this device was invalidated. */
    private class FakeDeviceTokens : DeviceTokens {
        var unregistered = 0

        override fun register() = Unit

        override fun unregister() {
            unregistered++
        }
    }

    private lateinit var repository: FakeAppDataRepository
    private lateinit var auth: FakeAuthRepository
    private lateinit var pushes: FakePushNotifier
    private lateinit var activity: FakeActivityRepository
    private lateinit var viewModel: AppViewModel

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        repository = FakeAppDataRepository()
        // The signed-in account of the fixtures, so profile edits that
        // change the e-mail go through Firebase Auth like in production.
        auth = FakeAuthRepository(currentEmail = "daniela.melian102@alu.ulpgc.es")
        pushes = FakePushNotifier()
        activity = FakeActivityRepository()
        viewModel = AppViewModel(
            repository = repository,
            authRepository = auth,
            pushNotifier = pushes,
            activityRepository = activity
        )
        viewModel.load()
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    // --- Search: server-side prefix queries (points 5 and 17) ---

    @Test
    fun `the people search is a server-side prefix query over usernames`() {
        viewModel.onSearchQuery("nic")
        assertEquals(
            listOf("nicolas"),
            viewModel.uiState.value.peopleResults.map { it.username }
        )
        assertFalse(viewModel.uiState.value.searchLoading)

        // Prefix only: "ela" is inside "daniela" but does not start it.
        viewModel.onSearchQuery("ela")
        assertTrue(viewModel.uiState.value.peopleResults.isEmpty())

        // The Firestore prefix range is case-sensitive (documented
        // limitation), like every other exact match of the app.
        viewModel.onSearchQuery("NIC")
        assertTrue(viewModel.uiState.value.peopleResults.isEmpty())

        // The typed query lives in the state, so the search bar keeps it.
        viewModel.onSearchQuery("nic")
        assertEquals("nic", viewModel.uiState.value.query)
    }

    @Test
    fun `the people search never lists the logged-in user`() {
        // "d" only matches "daniela", who is the logged-in user (point 5).
        viewModel.onSearchQuery("d")
        assertTrue(viewModel.uiState.value.peopleResults.isEmpty())

        viewModel.onSearchQuery("l")
        assertEquals(
            listOf("lucia.travels"),
            viewModel.uiState.value.peopleResults.map { it.username }
        )
        assertTrue(
            viewModel.uiState.value.peopleResults
                .none { it.id == viewModel.uiState.value.currentUserId }
        )
    }

    @Test
    fun `the trip search matches only the beginning of the trip name`() {
        viewModel.onSearchQuery("Gre")
        assertEquals(listOf("Greece"), viewModel.uiState.value.tripResults.map { it.name })

        // Prefix only: "ece" is inside "Greece" but does not start it.
        viewModel.onSearchQuery("ece")
        assertTrue(viewModel.uiState.value.tripResults.isEmpty())

        // Places and authors are not searched (option A: trip name only)...
        viewModel.onSearchQuery("ath") // a stop of the trip "Greece"
        assertTrue(viewModel.uiState.value.tripResults.isEmpty())
        viewModel.onSearchQuery("d") // the author daniela
        assertTrue(viewModel.uiState.value.tripResults.isEmpty())

        // ...and the prefix range is case-sensitive, like Firestore.
        viewModel.onSearchQuery("greece")
        assertTrue(viewModel.uiState.value.tripResults.isEmpty())
    }

    @Test
    fun `trip results behind a locked profile are filtered out`() {
        // "Rome" belongs to mark, whose profile is private and not followed.
        viewModel.onSearchQuery("Rom")

        assertTrue(viewModel.uiState.value.tripResults.isEmpty())
        assertFalse(viewModel.uiState.value.searchLoading)
        // The hidden trip is not downloaded either (point 17).
        assertEquals(null, viewModel.tripById("t_rome"))
    }

    @Test
    fun `clearing the query empties the results`() {
        viewModel.onSearchQuery("Gre")
        assertTrue(viewModel.uiState.value.tripResults.isNotEmpty())

        viewModel.onSearchQuery("")

        assertTrue(viewModel.uiState.value.peopleResults.isEmpty())
        assertTrue(viewModel.uiState.value.tripResults.isEmpty())
        assertFalse(viewModel.uiState.value.searchLoading)
    }

    // --- On-demand loading (points 7, 14 and 17) ---

    /** Extra trips of one author, older than every sample trip. */
    private fun extraTrips(authorId: String, count: Int): List<Trip> =
        (1..count).map { i ->
            Trip(
                id = "t_extra_$i",
                name = "Extra $i",
                places = emptyList(),
                authorId = authorId,
                createdAt = 1_000L + i
            )
        }

    @Test
    fun `the feed only shows trips of the network`() {
        val feed = viewModel.uiState.value.feed
        // Network of the fixtures: daniela plus the profiles she follows.
        val network = setOf("u_daniela", "u_nicolas", "u_sofia")

        assertTrue(feed.isNotEmpty())
        assertTrue(feed.all { it.authorId in network })
        // Trips of anybody else never enter the feed...
        assertTrue(feed.none { it.authorId == "u_lucia" })
        assertTrue(feed.none { it.authorId == "u_mark" })
        assertTrue(feed.none { it.authorId == "u_pablo" })
        // ...because they are never even downloaded (point 17).
        assertEquals(null, viewModel.tripById("t_paris"))
        assertEquals(null, viewModel.tripById("t_rome"))
        assertEquals(null, viewModel.tripById("t_kyoto"))
    }

    @Test
    fun `following a new profile moves its trips into the feed`() {
        assertFalse(viewModel.uiState.value.feed.any { it.authorId == "u_lucia" })

        viewModel.toggleFollow("u_lucia")

        // The network changed, so the feed page and its live query were
        // restarted with the new one (point 7).
        assertTrue(viewModel.uiState.value.feed.any { it.id == "t_paris" })
        assertTrue(viewModel.uiState.value.feed.any { it.id == "t_amsterdam" })
        assertFalse(viewModel.uiState.value.feedLoading)

        // Unfollowing takes them out again.
        viewModel.toggleFollow("u_lucia")
        assertFalse(viewModel.uiState.value.feed.any { it.authorId == "u_lucia" })
    }

    @Test
    fun `the feed loads page by page and never the whole collection`() {
        // 35 trips in the database (10 samples + 25 extra of sofia)...
        val fake = FakeAppDataRepository(extraTrips = extraTrips("u_sofia", 25))
        val vm = AppViewModel(repository = fake, activityRepository = FakeActivityRepository())
        vm.load()

        // ...but only the first page of 20 is downloaded (point 14)...
        assertEquals(20, vm.uiState.value.feed.size)
        assertEquals(20, vm.uiState.value.trips.size)
        assertFalse(vm.uiState.value.feedEnd)

        // ...and the session load only ran the two queries a first page
        // needs: the profile and the feed page, never a whole collection.
        assertEquals(listOf("loadSessionUser", "loadFeedPage"), fake.reads.take(2))
        assertTrue(fake.reads.none { it == "loadTrip" || it == "loadTripsOf" || it == "countTripsOf" })

        vm.loadMoreFeed()

        // The rest of the network arrives with the cursor, and the end of
        // the list is flagged so the footer stops offering more.
        assertEquals(31, vm.uiState.value.feed.size)
        assertTrue(vm.uiState.value.feedEnd)

        // Asking again at the end does nothing.
        vm.loadMoreFeed()
        assertEquals(31, vm.uiState.value.feed.size)
    }

    @Test
    fun `a feed page that fails is flagged and retried from the same cursor`() {
        val fake = FakeAppDataRepository(extraTrips = extraTrips("u_sofia", 25))
        val vm = AppViewModel(repository = fake, activityRepository = FakeActivityRepository())
        vm.load()
        assertEquals(20, vm.uiState.value.feed.size)

        // The connection drops while asking for the second page.
        fake.failLoads = true
        vm.loadMoreFeed()

        // The screen is told about it, the spinner stops and nothing of
        // the missing page is appended (point 14).
        assertTrue(vm.uiState.value.feedPageError)
        assertFalse(vm.uiState.value.feedLoading)
        assertEquals(20, vm.uiState.value.feed.size)

        // The connection comes back: the retry runs from the same cursor,
        // so the page is loaded once and the list still ends at 31.
        fake.failLoads = false
        vm.loadMoreFeed()

        assertFalse(vm.uiState.value.feedPageError)
        assertFalse(vm.uiState.value.feedLoading)
        assertEquals(31, vm.uiState.value.feed.size)
        assertTrue(vm.uiState.value.feedEnd)
    }

    @Test
    fun `the profile loads its trips page by page with an exact post count`() {
        // Daniela has 27 trips in the database (2 samples + 25 extra).
        val vm = AppViewModel(repository = FakeAppDataRepository(extraTrips = extraTrips("u_daniela", 25)), activityRepository = FakeActivityRepository())
        vm.load()
        vm.ensureProfile("u_daniela")

        // The "posts" stat is counted on the server, so it tells the
        // truth even while only the first page of trips is loaded.
        assertEquals(27, vm.uiState.value.postCounts["u_daniela"])
        assertEquals(20, vm.tripsOf("u_daniela").size)
        assertFalse(vm.uiState.value.profileTripsEnd)
        assertFalse(vm.uiState.value.profileTripsLoading)

        vm.loadMoreProfileTrips()

        assertEquals(27, vm.tripsOf("u_daniela").size)
        assertTrue(vm.uiState.value.profileTripsEnd)
        assertFalse(vm.uiState.value.profileTripsError)
    }

    @Test
    fun `a trip outside the network is fetched on demand`() {
        // Nothing of mark was downloaded with the session (point 17)...
        assertEquals(null, viewModel.tripById("t_rome"))

        viewModel.ensureTrip("t_rome")

        // ...so the route fetches the document and its author itself.
        assertEquals("Rome", viewModel.tripById("t_rome")?.name)
        assertEquals("markwanderer", viewModel.userById("u_mark")?.username)
        assertFalse(viewModel.uiState.value.loadingIds.contains("t_rome"))
        assertFalse(viewModel.uiState.value.failedIds.contains("t_rome"))
    }

    @Test
    fun `a profile opened on demand loads its document first page and count`() {
        assertEquals(null, viewModel.userById("u_lucia"))

        viewModel.ensureProfile("u_lucia")

        assertEquals("lucia.travels", viewModel.userById("u_lucia")?.username)
        assertEquals(2, viewModel.uiState.value.postCounts["u_lucia"])
        assertEquals(2, viewModel.tripsOf("u_lucia").size)
        // Both trips fit in the first page, so there is nothing left.
        assertTrue(viewModel.uiState.value.profileTripsEnd)
        assertFalse(viewModel.uiState.value.profileTripsLoading)
        assertFalse(viewModel.uiState.value.failedIds.contains("u_lucia"))
    }

    @Test
    fun `a locked profile only fetches its document`() {
        viewModel.ensureProfile("u_mark")

        assertFalse(viewModel.canSeeProfileContent("u_mark"))
        // No trips, no count, no relations behind a lock (point 17)...
        assertTrue(viewModel.tripsOf("u_mark").isEmpty())
        assertEquals(null, viewModel.uiState.value.postCounts["u_mark"])
        assertEquals(null, viewModel.tripById("t_rome"))
        // ...and nothing left to paginate, so no "Load more" footer.
        assertTrue(viewModel.uiState.value.profileTripsEnd)
        assertFalse(viewModel.uiState.value.profileTripsLoading)
    }

    @Test
    fun `myTripsLoaded flips once the own trips for the map are fetched`() {
        // The map only shows "No trips yet" after this, never while loading.
        assertFalse(viewModel.uiState.value.myTripsLoaded)
        viewModel.ensureMyTrips()
        assertTrue(viewModel.uiState.value.myTripsLoaded)
        assertTrue(viewModel.tripsOf("u_daniela").isNotEmpty())
    }

    @Test
    fun `tripById returns the trip with that id`() {
        assertEquals("Gran Canaria", viewModel.tripById("t_gran_canaria")?.name)
        assertEquals(null, viewModel.tripById("nope"))
    }

    @Test
    fun `updateProfile saves valid data and rejects invalid input`() = runBlocking {
        assertEquals(
            null,
            viewModel.updateProfile("daniela.m", "daniela.m@alu.ulpgc.es", "secret123")
        )
        assertEquals("daniela.m", viewModel.currentUser()!!.username)
        assertEquals("daniela.m@alu.ulpgc.es", viewModel.currentUser()!!.email)

        assertEquals(ProfileEditError.EMPTY_USERNAME, viewModel.updateProfile("   ", "a@b.es", ""))
        assertEquals(ProfileEditError.INVALID_EMAIL, viewModel.updateProfile("otra", "sin-arroba", ""))
        assertEquals(ProfileEditError.USERNAME_TAKEN, viewModel.updateProfile("nicolas", "a@b.es", ""))
        // Failed attempts keep the previous data.
        assertEquals("daniela.m", viewModel.currentUser()!!.username)
        // Nothing failed for real, so no warning was raised.
        assertFalse(viewModel.uiState.value.writeError)
    }

    @Test
    fun `updateProfile applies a new e-mail to Firebase Auth and Firestore`() = runBlocking {
        val error = viewModel.updateProfile("daniela.m", "nueva@alu.ulpgc.es", "secret123")

        assertEquals(null, error)
        // Firebase Auth was re-authenticated and got the new address...
        assertEquals(listOf("nueva@alu.ulpgc.es" to "secret123"), auth.emailChanges)
        assertEquals("nueva@alu.ulpgc.es", auth.currentEmail)
        // ...and the profile document carries the same address, so the
        // login by username and the password reset e-mail agree with it.
        assertEquals("nueva@alu.ulpgc.es", viewModel.currentUser()!!.email)
        assertEquals("nueva@alu.ulpgc.es", repository.changedUsers().last().email)
    }

    @Test
    fun `updateProfile refuses an e-mail that another account already uses`() = runBlocking {
        // Firebase Auth itself refuses a taken address.
        auth.emailError = ProfileEditError.EMAIL_TAKEN

        val error = viewModel.updateProfile("daniela.m", "nbergholz@alu.ulpgc.es", "secret123")

        assertEquals(ProfileEditError.EMAIL_TAKEN, error)
        // Firestore was not touched.
        assertTrue(repository.changedUsers().isEmpty())
        assertEquals("daniela.melian102@alu.ulpgc.es", viewModel.currentUser()!!.email)
    }

    @Test
    fun `a username claimed during the save is refused and the e-mail rolled back`() = runBlocking {
        repository.claimRaceLost = true

        val error = viewModel.updateProfile("daniela.m", "nueva@alu.ulpgc.es", "secret123")

        assertEquals(ProfileEditError.USERNAME_TAKEN, error)
        // Firebase Auth got the new address and then the old one back.
        assertEquals("daniela.melian102@alu.ulpgc.es", auth.currentEmail)
        assertEquals("daniela", viewModel.currentUser()!!.username)
        assertTrue(repository.changedUsers().isEmpty())
        assertFalse(viewModel.uiState.value.writeError)
    }

    @Test
    fun `updateProfile asks for the current password before changing the e-mail`() = runBlocking {
        val error = viewModel.updateProfile("daniela.m", "nueva@alu.ulpgc.es", "")

        assertEquals(ProfileEditError.WRONG_PASSWORD, error)
        assertTrue(auth.emailChanges.isEmpty())
        assertEquals("daniela.melian102@alu.ulpgc.es", viewModel.currentUser()!!.email)
    }

    @Test
    fun `a wrong current password keeps the e-mail unchanged everywhere`() = runBlocking {
        auth.emailError = ProfileEditError.WRONG_PASSWORD

        val error = viewModel.updateProfile("daniela.m", "nueva@alu.ulpgc.es", "bad")

        assertEquals(ProfileEditError.WRONG_PASSWORD, error)
        assertEquals("daniela.melian102@alu.ulpgc.es", viewModel.currentUser()!!.email)
        assertTrue(repository.changedUsers().isEmpty())
    }

    @Test
    fun `a failed profile write rolls the e-mail in Firebase Auth back`() = runBlocking {
        repository.failWrites = true

        val error = viewModel.updateProfile("daniela.m", "nueva@alu.ulpgc.es", "secret123")

        assertEquals(ProfileEditError.SAVE_FAILED, error)
        // Firebase Auth got the new address and then the old one back...
        assertEquals(
            listOf("nueva@alu.ulpgc.es", "daniela.melian102@alu.ulpgc.es"),
            auth.emailChanges.map { it.first }
        )
        assertEquals("daniela.melian102@alu.ulpgc.es", auth.currentEmail)
        // ...and the state still shows the profile as it was.
        assertEquals("daniela", viewModel.currentUser()!!.username)
        assertEquals("daniela.melian102@alu.ulpgc.es", viewModel.currentUser()!!.email)
    }

    @Test
    fun `updateProfile reports SAVE_FAILED when Firestore rejects the write`() = runBlocking {
        // Offline: the validation passes but the document never lands, so
        // Settings must not claim "Profile updated".
        val fake = FakeAppDataRepository(failWrites = true)
        val vm = AppViewModel(
            repository = fake,
            authRepository = FakeAuthRepository(currentEmail = "daniela.melian102@alu.ulpgc.es"),
            activityRepository = FakeActivityRepository()
        )
        vm.load()

        val error = vm.updateProfile("daniela.m", "daniela.m@alu.ulpgc.es", "secret123")

        assertEquals(ProfileEditError.SAVE_FAILED, error)
        // The in-memory profile stays as it was: nothing was persisted.
        assertEquals("daniela", vm.currentUser()!!.username)
        assertFalse(vm.uiState.value.writeError)
    }

    @Test
    fun `a failed background write flags writeError so the app can warn`() = runBlocking {
        val fake = FakeAppDataRepository(failWrites = true)
        val vm = AppViewModel(repository = fake, activityRepository = FakeActivityRepository())
        vm.load()

        vm.toggleLike("t_gran_canaria")

        assertTrue(vm.uiState.value.writeError)
        // Once the snackbar has been shown the flag is reset, and a later
        // success must not raise it again.
        vm.clearWriteError()
        assertFalse(vm.uiState.value.writeError)
        fake.failWrites = false
        vm.toggleLike("t_gran_canaria")
        assertFalse(vm.uiState.value.writeError)
    }

    @Test
    fun `a failed write puts the optimistic change back`() {
        // Offline: the like must not stay on the screen as if it had been
        // saved, otherwise the user believes a change that never happened.
        val fake = FakeAppDataRepository(failWrites = true)
        val vm = AppViewModel(repository = fake, activityRepository = FakeActivityRepository())
        vm.load()
        vm.ensureTrip("t_rome")
        val before = vm.tripById("t_rome")!!

        vm.toggleLike("t_rome")

        assertEquals(before, vm.tripById("t_rome"))
        assertTrue(vm.uiState.value.writeError)
    }

    // --- Push notifications ---

    @Test
    fun `a saved like notifies the trip author, an unlike does not`() {
        viewModel.ensureTrip("t_rome")

        viewModel.toggleLike("t_rome")
        viewModel.toggleLike("t_rome")

        assertEquals(listOf<PushEvent>(PushEvent.Like("t_rome")), pushes.events)
    }

    @Test
    fun `a like that could not be saved notifies nobody`() {
        val notifier = FakePushNotifier()
        val vm = AppViewModel(repository = FakeAppDataRepository(failWrites = true), pushNotifier = notifier, activityRepository = FakeActivityRepository())
        vm.load()
        vm.ensureTrip("t_rome")

        vm.toggleLike("t_rome")

        assertTrue(notifier.events.isEmpty())
    }

    @Test
    fun `a saved new trip notifies the followers`() {
        val tripId = viewModel.createTrip("Iceland", "#DB6637", TripPlace(name = "Reykjavik"))

        assertEquals(listOf<PushEvent>(PushEvent.NewTrip(tripId)), pushes.events)
    }

    @Test
    fun `a new stop notifies the followers with its index`() {
        val tripId = viewModel.createTrip("Iceland", "#DB6637", TripPlace(name = "Reykjavik"))

        viewModel.addPlaceToTrip(tripId, TripPlace(name = "Vik"))

        assertEquals(PushEvent.NewStop(tripId, 1), pushes.events.last())
    }

    @Test
    fun `a trip or stop that could not be saved notifies nobody`() {
        val notifier = FakePushNotifier()
        val vm = AppViewModel(repository = FakeAppDataRepository(failWrites = true), pushNotifier = notifier, activityRepository = FakeActivityRepository())
        vm.load()

        val tripId = vm.createTrip("Iceland", "#DB6637", TripPlace(name = "Reykjavik"))
        vm.addPlaceToTrip(tripId, TripPlace(name = "Vik"))

        assertTrue(notifier.events.isEmpty())
    }

    @Test
    fun `live activity entries stay unread until they are marked as read`() {
        activity.entries.value = listOf(
            ActivityEntry("like_t1_u_lucia", ActivityType.LIKE, "u_lucia", "lucia", "t1", "Iceland", createdAt = 2, read = false),
            ActivityEntry("followRequest_u_mark", ActivityType.FOLLOW_REQUEST, "u_mark", "mark", createdAt = 1, read = true)
        )
        assertEquals(1, viewModel.unreadActivityCount())

        viewModel.markAllActivityRead()

        assertEquals(0, viewModel.unreadActivityCount())
        assertEquals(listOf("like_t1_u_lucia"), activity.markedRead)
    }

    @Test
    fun `opening one activity row marks only that row as read`() {
        activity.entries.value = listOf(
            ActivityEntry("like_t1_u_lucia", ActivityType.LIKE, "u_lucia", "lucia", "t1", "Iceland", createdAt = 3, read = false),
            ActivityEntry("like_t1_u_mark", ActivityType.LIKE, "u_mark", "mark", "t1", "Iceland", createdAt = 2, read = false),
            ActivityEntry("followRequest_u_sofia", ActivityType.FOLLOW_REQUEST, "u_sofia", "sofia", createdAt = 1, read = false)
        )

        viewModel.markActivityRead(viewModel.activityGroups().first())

        assertEquals(1, viewModel.unreadActivityCount())
        assertEquals(listOf("like_t1_u_lucia", "like_t1_u_mark"), activity.markedRead)
    }

    @Test
    fun `notification settings are saved, and put back when the write fails`() {
        viewModel.setNotificationPrefs(NotificationPrefs(likes = false))
        assertEquals(NotificationPrefs(likes = false), activity.prefs.value)

        activity.failWrites = true
        viewModel.setNotificationPrefs(NotificationPrefs(likes = false, newTrips = false))

        assertEquals(NotificationPrefs(likes = false), viewModel.uiState.value.notificationPrefs)
        assertTrue(viewModel.uiState.value.writeError)
    }

    @Test
    fun `a follow request notifies the private profile, following a public one does not`() {
        viewModel.ensureProfile("u_mark")

        viewModel.toggleFollow("u_mark")
        viewModel.toggleFollow("u_lucia")

        assertEquals(listOf<PushEvent>(PushEvent.FollowRequest("u_mark")), pushes.events)
    }

    @Test
    fun `a failed delete brings the trip back and warns`() {
        val fake = FakeAppDataRepository(failWrites = true)
        val vm = AppViewModel(repository = fake, activityRepository = FakeActivityRepository())
        vm.load()
        val before = vm.tripById("t_gran_canaria")!!

        vm.deleteTrip("t_gran_canaria")
        // The write only starts once the undo snackbar is gone.
        vm.commitPendingRemoval()

        // The trip is in the database again on the screen, and the user
        // is told the delete did not happen.
        assertEquals(before, vm.tripById("t_gran_canaria"))
        assertTrue(vm.uiState.value.writeError)
    }

    @Test
    fun `a like from another device reaches the state without reloading`() {
        // The snapshot listeners started with load(): a change made
        // elsewhere shows up on its own, no restart needed. The trip
        // belongs to the network, so the live feed query watches it.
        val trip = viewModel.tripById("t_greece")!!

        repository.remoteTrip(trip.copy(likedBy = trip.likedBy + "u_pablo"))

        assertTrue(viewModel.tripById("t_greece")!!.likedBy.contains("u_pablo"))
    }

    @Test
    fun `a follow from another device reaches the state without restarting`() {
        val me = viewModel.currentUser()!!

        repository.remoteUser(me.copy(followerIds = me.followerIds + "u_lucia"))

        assertTrue(viewModel.currentUser()!!.followerIds.contains("u_lucia"))
    }

    @Test
    fun `an edit keeps a like that only the database has`() = runBlocking {
        // The snapshot listener has not delivered anything yet, so the
        // screens hold a stale copy of the trip...
        val fake = FakeAppDataRepository(emitSnapshots = false)
        val vm = AppViewModel(repository = fake, activityRepository = FakeActivityRepository())
        vm.load()
        val stale = vm.tripById("t_tenerife")!!
        // ...while another device already liked it in the database.
        val remoteLike = "u_lucia"
        fake.remoteTrip(stale.copy(likedBy = stale.likedBy + remoteLike))

        vm.updateTrip("t_tenerife", "Tenerife Norte", stale.places)

        // The write is a transaction over the latest stored copy: the edit
        // lands and the like of the other device is not lost.
        val stored = fake.storedTrip("t_tenerife")!!
        assertEquals("Tenerife Norte", stored.name)
        assertTrue(stored.likedBy.contains(remoteLike))
    }

    @Test
    fun `sign out stops the snapshot collectors`() {
        viewModel.onSignOut()
        assertTrue(viewModel.uiState.value.trips.isEmpty())

        // A late snapshot must not refill the state of the next session.
        repository.remoteTrip(PreviewData.trips.first())

        assertTrue(viewModel.uiState.value.trips.isEmpty())
    }

    @Test
    fun `setProfilePhoto stores the picked photo and shows it in the state`() {
        val fake = FakeAppDataRepository()
        val vm = AppViewModel(repository = fake, activityRepository = FakeActivityRepository())
        vm.load()
        val me = vm.currentUser()!!
        val othersBefore = vm.uiState.value.users.filter { it.id != me.id }

        runBlocking { vm.setProfilePhoto("content://picked/1") }

        // The repository received the picked URI and the state shows the
        // URL it returned to display on this device.
        assertEquals(listOf("content://picked/1"), fake.avatarPhotos)
        assertEquals("file:///fake/avatars/${me.id}.jpg", vm.currentUser()!!.avatarUrl)
        // Only the logged-in user changes.
        assertEquals(othersBefore, vm.uiState.value.users.filter { it.id != me.id })
    }

    @Test
    fun `removeProfilePhoto goes back to the initial avatar`() {
        runBlocking { viewModel.setProfilePhoto("content://picked/1") }
        assertEquals("file:///fake/avatars/u_daniela.jpg", viewModel.currentUser()!!.avatarUrl)

        viewModel.removeProfilePhoto()

        assertEquals(null, viewModel.currentUser()!!.avatarUrl)
        // Stored until the undo snackbar is gone, then deleted.
        assertEquals("file:///fake/avatars/u_daniela.jpg", repository.storedUser("u_daniela")!!.avatarUrl)
        viewModel.commitPendingRemoval()
        assertEquals(null, repository.storedUser("u_daniela")!!.avatarUrl)
    }

    @Test
    fun `undo keeps the profile photo`() {
        runBlocking { viewModel.setProfilePhoto("content://picked/1") }
        viewModel.removeProfilePhoto()

        viewModel.undoRemoval(viewModel.uiState.value.undoNotice!!.id)

        assertEquals("file:///fake/avatars/u_daniela.jpg", viewModel.currentUser()!!.avatarUrl)
        assertEquals("file:///fake/avatars/u_daniela.jpg", repository.storedUser("u_daniela")!!.avatarUrl)
        assertEquals(null, viewModel.uiState.value.undoNotice)
    }

    @Test
    fun `a live update of the own profile keeps a removed photo hidden until it is written`() {
        runBlocking { viewModel.setProfilePhoto("content://picked/1") }
        viewModel.removeProfilePhoto()

        // Another device edits the profile while the snackbar is shown:
        // the snapshot still carries the photo, which is not deleted yet.
        val stored = repository.storedUser("u_daniela")!!
        repository.remoteUser(stored.copy(realName = "Daniela M."))

        assertEquals("Daniela M.", viewModel.currentUser()!!.realName)
        assertEquals(null, viewModel.currentUser()!!.avatarUrl)
    }

    @Test
    fun `a new profile photo cancels the pending removal of the old one`() {
        runBlocking { viewModel.setProfilePhoto("content://picked/1") }
        viewModel.removeProfilePhoto()

        runBlocking { viewModel.setProfilePhoto("content://picked/2") }
        // Writing the old removal now would delete the new photo.
        viewModel.commitPendingRemoval()

        assertEquals(null, viewModel.uiState.value.undoNotice)
        assertEquals("file:///fake/avatars/u_daniela.jpg", viewModel.currentUser()!!.avatarUrl)
        assertEquals("file:///fake/avatars/u_daniela.jpg", repository.storedUser("u_daniela")!!.avatarUrl)
    }

    @Test
    fun `a profile photo that cannot be removed brings the old one back and warns`() {
        runBlocking { viewModel.setProfilePhoto("content://picked/1") }
        val photo = viewModel.currentUser()!!.avatarUrl!!
        repository.failWrites = true

        viewModel.removeProfilePhoto()
        // The removal is only written once the undo snackbar is gone.
        assertEquals(null, viewModel.currentUser()!!.avatarUrl)
        viewModel.commitPendingRemoval()

        // The optimistic initial must not stay as if the removal had
        // worked: Firestore rejected it, so the photo is shown again.
        assertEquals(photo, viewModel.currentUser()!!.avatarUrl)
        assertTrue(viewModel.uiState.value.writeError)
    }

    @Test
    fun `a profile photo that cannot be saved keeps the old one and warns`() {
        val failing = AppViewModel(repository = FakeAppDataRepository(failWrites = true), activityRepository = FakeActivityRepository())
        failing.load()
        val before = failing.currentUser()!!.avatarUrl

        runBlocking { failing.setProfilePhoto("content://picked/2") }

        assertEquals(before, failing.currentUser()!!.avatarUrl)
        assertTrue(failing.uiState.value.writeError)
    }

    @Test
    fun `load flags the error instead of crashing when the repository cannot be read`() {
        // A failing read (Firestore offline, permissions...) must not close
        // the app: the state keeps the session and flags the error.
        val failing = AppViewModel(repository = FakeAppDataRepository(failLoads = true), activityRepository = FakeActivityRepository())
        failing.load()

        assertTrue(failing.uiState.value.loadError)
        // Loading is over (otherwise the screens would keep spinning forever).
        assertFalse(failing.uiState.value.isLoading)
        assertTrue(failing.uiState.value.users.isEmpty())
        assertTrue(failing.uiState.value.trips.isEmpty())
        // The session itself is still known even though nothing could be read.
        assertEquals("u_daniela", failing.uiState.value.currentUserId)
    }

    @Test
    fun `load succeeds without flagging an error for a healthy repository`() {
        // setUp() already loaded through a repository that works.
        assertFalse(viewModel.uiState.value.loadError)
        assertFalse(viewModel.uiState.value.isLoading)
        assertTrue(viewModel.uiState.value.users.isNotEmpty())
        assertTrue(viewModel.uiState.value.trips.isNotEmpty())
    }

    @Test
    fun `the state starts as loading until the session data arrives`() {
        // A fresh ViewModel has not read anything yet: the screens must show
        // the spinner, not a blank page, until load() finishes.
        val vm = AppViewModel(repository = FakeAppDataRepository(), activityRepository = FakeActivityRepository())
        assertTrue(vm.uiState.value.isLoading)

        vm.load()

        assertFalse(vm.uiState.value.isLoading)
        assertFalse(vm.uiState.value.loadError)
    }

    @Test
    fun `loading again after a failure clears the error`() {
        val fake = FakeAppDataRepository(failLoads = true)
        val vm = AppViewModel(repository = fake, activityRepository = FakeActivityRepository())
        vm.load()
        assertTrue(vm.uiState.value.loadError)

        // The connection comes back and the user taps "Try again".
        fake.failLoads = false
        vm.load()

        assertFalse(vm.uiState.value.loadError)
        assertFalse(vm.uiState.value.isLoading)
        assertTrue(vm.uiState.value.trips.isNotEmpty())
    }

    @Test
    fun `private profiles only open after an accepted follow request`() {
        // mark's profile was never downloaded with the session: opening
        // it fetches the document on demand (point 17), and it stays
        // locked because the logged-in user does not follow him.
        viewModel.ensureProfile("u_mark")
        assertFalse(viewModel.canSeeProfileContent("u_mark"))
        assertTrue(viewModel.uiState.value.feed.none { it.authorId == "u_mark" })
        assertTrue(viewModel.tripsOf("u_mark").isEmpty())

        // Following a private profile sends a request instead of following.
        viewModel.toggleFollow("u_mark")
        assertTrue(viewModel.hasPendingRequest("u_mark"))
        assertFalse(viewModel.isFollowing("u_mark"))
        assertFalse(viewModel.canSeeProfileContent("u_mark"))

        // Cancelling the request leaves everything as it was.
        viewModel.cancelFollowRequest("u_mark")
        assertFalse(viewModel.hasPendingRequest("u_mark"))
        assertFalse(viewModel.isFollowing("u_mark"))

        // Your own profile is always visible to you.
        viewModel.setProfilePrivate(true)
        assertTrue(viewModel.canSeeProfileContent(viewModel.uiState.value.currentUserId))
        assertTrue(viewModel.canSeeProfileContent("u_daniela"))
    }

    @Test
    fun `follow requests connect the users only when accepted`() {
        // The sample data gives daniela requests from pablo and eva.
        assertEquals(
            listOf("pablo_trip", "eva.wild"),
            viewModel.pendingRequestsForMe().map { it.username }
        )

        // Declining does not connect anyone.
        viewModel.declineFollowRequest("u_eva")
        assertEquals(listOf("pablo_trip"), viewModel.pendingRequestsForMe().map { it.username })
        assertFalse(viewModel.userById("u_eva")!!.followingIds.contains("u_daniela"))
        assertFalse(viewModel.currentUser()!!.followerIds.contains("u_eva"))

        // Accepting makes the requester follow the logged-in user.
        viewModel.acceptFollowRequest("u_pablo")
        assertTrue(viewModel.pendingRequestsForMe().isEmpty())
        assertTrue(viewModel.userById("u_pablo")!!.followingIds.contains("u_daniela"))
        assertTrue(viewModel.currentUser()!!.followerIds.contains("u_pablo"))
    }

    @Test
    fun `a double tap on Accept adds the follower only once`() {
        viewModel.acceptFollowRequest("u_pablo")
        viewModel.acceptFollowRequest("u_pablo")

        // One follower on the screen and one in the database: the
        // second tap must not duplicate the first one (point 29).
        assertEquals(1, viewModel.currentUser()!!.followerIds.count { it == "u_pablo" })
        assertEquals(1, viewModel.userById("u_pablo")!!.followingIds.count { it == "u_daniela" })
        assertEquals(1, repository.storedUser("u_daniela")!!.followerIds.count { it == "u_pablo" })
        assertEquals(1, repository.storedUser("u_pablo")!!.followingIds.count { it == "u_daniela" })
        assertTrue(viewModel.pendingRequestsForMe().none { it.id == "u_pablo" })
        // The second tap finds nothing left to change and does not even
        // send a write: one atomic batch for the whole accept.
        assertEquals(listOf(listOf("u_daniela", "u_pablo")), repository.batchWrites())
    }

    @Test
    fun `a request left on a public profile stays visible until it is answered`() {
        // A race between a request and the switch to public can leave a
        // request behind on a public profile: it used to be hidden
        // forever, so it could never be accepted or declined.
        val me = viewModel.currentUser()!!
        repository.remoteUser(
            me.copy(isPrivate = false, pendingFollowerRequestIds = listOf("u_pablo"))
        )

        assertEquals(listOf("pablo_trip"), viewModel.pendingRequestsForMe().map { it.username })

        // Answering it works on a public profile exactly like on a
        // private one, and cleans it from the list.
        viewModel.acceptFollowRequest("u_pablo")
        assertTrue(viewModel.pendingRequestsForMe().isEmpty())
        assertTrue(viewModel.currentUser()!!.followerIds.contains("u_pablo"))
        assertTrue(viewModel.userById("u_pablo")!!.followingIds.contains("u_daniela"))
    }

    @Test
    fun `a failed follow batch changes nothing and warns`() {
        repository.failWrites = true
        val before = viewModel.currentUser()!!

        viewModel.acceptFollowRequest("u_pablo")

        // All or nothing: no half-written follow, and the snackbar flag
        // tells the user the save did not happen.
        assertEquals(before, viewModel.currentUser())
        assertEquals(before, repository.storedUser("u_daniela"))
        assertTrue(viewModel.uiState.value.writeError)
    }

    @Test
    fun `public profiles are still followed instantly`() {
        // pablo is public and is not followed yet, so no request is needed.
        val target = "u_pablo"
        assertFalse(viewModel.hasPendingRequest(target))
        viewModel.toggleFollow(target)
        assertTrue(viewModel.isFollowing(target))
        assertFalse(viewModel.hasPendingRequest(target))
    }

    @Test
    fun `toggleFollow updates both users and can be undone`() {
        val target = "u_lucia"
        assertFalse(viewModel.isFollowing(target))

        viewModel.toggleFollow(target)
        assertTrue(viewModel.isFollowing(target))
        assertTrue(viewModel.userById(target)!!.followerIds.contains("u_daniela"))
        assertTrue(viewModel.currentUser()!!.followingIds.contains(target))

        viewModel.toggleFollow(target)
        assertFalse(viewModel.isFollowing(target))
        assertFalse(viewModel.userById(target)!!.followerIds.contains("u_daniela"))
    }

    @Test
    fun `toggleFollow does nothing on the current user`() {
        val me = viewModel.currentUser()!!
        val before = viewModel.userById(me.id)
        viewModel.toggleFollow(me.id)
        assertEquals(before, viewModel.userById(me.id))
    }

    @Test
    fun `toggleLike likes and unlikes a trip`() {
        // Rome and Paris are outside the network, so they are fetched
        // on demand first (point 17)...
        viewModel.ensureTrip("t_rome")
        viewModel.ensureTrip("t_paris")
        // Rome arrives with no likes at all.
        val rome = viewModel.tripById("t_rome")!!
        assertTrue(rome.likedBy.isEmpty())
        assertFalse(viewModel.hasLiked(rome))

        viewModel.toggleLike("t_rome")

        val liked = viewModel.tripById("t_rome")!!
        assertTrue(viewModel.hasLiked(liked))
        assertEquals(listOf("u_daniela"), liked.likedBy)

        viewModel.toggleLike("t_rome")

        val unliked = viewModel.tripById("t_rome")!!
        assertFalse(viewModel.hasLiked(unliked))
        assertTrue(unliked.likedBy.isEmpty())
        // The likes of the other trips stay untouched.
        assertEquals(3, viewModel.tripById("t_greece")!!.likedBy.size)
        assertEquals(2, viewModel.tripById("t_paris")!!.likedBy.size)
    }

    @Test
    fun `updateTrip saves the edited name places and photo captions`() {
        viewModel.updateTrip(
            "t_tenerife",
            "Tenerife Norte",
            listOf(
                TripPlace(
                    name = "Puerto de la Cruz",
                    photos = listOf(
                        TripPhoto(
                            id = "new_photo",
                            url = "https://photos.test/pool.jpg",
                            description = "By the pool"
                        )
                    )
                )
            )
        )

        val trip = viewModel.tripById("t_tenerife")!!
        assertEquals("Tenerife Norte", trip.name)
        assertEquals(listOf("Puerto de la Cruz"), trip.places.map { it.name })
        // The description belongs to the photo and is saved with the trip.
        assertEquals("By the pool", trip.places[0].photos[0].description)
        // An already hosted photo keeps its URL and is never uploaded again.
        assertEquals("https://photos.test/pool.jpg", trip.places[0].photos[0].url)
        assertTrue(repository.tripPhotos.isEmpty())
        // The rest of the trips stay untouched.
        assertEquals("Gran Canaria", viewModel.tripById("t_gran_canaria")!!.name)
    }

    @Test
    fun `updateTrip stores draft photos as blobs before persisting`() {
        val trip = viewModel.tripById("t_gran_canaria")!!
        val draft = trip.places[0].copy(
            photos = trip.places[0].photos + TripPhoto(id = "draft", url = "content://draft/1")
        )

        viewModel.updateTrip(trip.id, trip.name, listOf(draft) + trip.places.drop(1))

        // The state holds this device's copy of the blob, never the
        // picker URI...
        val expected = "file:///fake/trips/${trip.id}/draft.jpg"
        assertEquals(expected, viewModel.tripById(trip.id)!!.places[0].photos.last().url)
        // ...and the saved trip does too.
        val saved = repository.changedTrips().last()
        assertEquals(expected, saved.places[0].photos.last().url)
        assertTrue(saved.places.none { place -> place.photos.any { it.url.startsWith("content://") } })
        // The bytes were stored first, under the id of the photo.
        assertEquals("content://draft/1", repository.tripPhotos["${trip.id}/draft"])
    }

    @Test
    fun `a draft photo that cannot be uploaded is dropped and warns`() {
        // Only the blob write fails: the trip document itself can be saved.
        repository.failTripPhotoUploads = true
        val trip = viewModel.tripById("t_gran_canaria")!!
        val photosBefore = trip.places[0].photos.size
        val draft = trip.places[0].copy(
            photos = trip.places[0].photos + TripPhoto(id = "draft", url = "content://draft/1")
        )

        viewModel.updateTrip(trip.id, trip.name, listOf(draft) + trip.places.drop(1))

        // The rest of the edit still lands, without the photo nobody
        // could store, and the user is warned instead of thinking it was
        // saved with the trip.
        val saved = viewModel.tripById(trip.id)!!
        assertEquals(photosBefore, saved.places[0].photos.size)
        assertTrue(saved.places[0].photos.none { it.id == "draft" })
        assertTrue(viewModel.uiState.value.writeError)
        // No local picker URI ever reaches Firestore...
        val persisted = repository.changedTrips().last()
        assertTrue(persisted.places.none { place -> place.photos.any { it.url.startsWith("content://") } })
        // ...and the blob was never stored either.
        assertFalse(repository.tripPhotos.containsKey("${trip.id}/draft"))
    }

    @Test
    fun `every place keeps its own date`() {
        viewModel.updateTrip(
            "t_tenerife",
            "Tenerife",
            listOf(
                TripPlace(name = "Santa Cruz", date = "02/02/2026"),
                TripPlace(name = "La Laguna", date = "03/02/2026")
            )
        )

        val trip = viewModel.tripById("t_tenerife")!!
        // Every stop shows its own date...
        assertEquals("02/02/2026", trip.places[0].date)
        assertEquals("03/02/2026", trip.places[1].date)
        // ...and the trip begins with the date of the first one.
        assertEquals("02/02/2026", trip.startDate)
    }

    @Test
    fun `deleteTrip removes the trip from the feed and the profile`() {
        viewModel.deleteTrip("t_gran_canaria")

        assertEquals(null, viewModel.tripById("t_gran_canaria"))
        assertTrue(viewModel.tripsOf("u_daniela").none { it.id == "t_gran_canaria" })
        assertTrue(viewModel.uiState.value.feed.none { it.id == "t_gran_canaria" })
    }

    // --- Removals with undo (Shneiderman: easy reversal of actions) ---

    @Test
    fun `a deleted trip is only removed from Firestore once its snackbar is gone`() {
        viewModel.deleteTrip("t_gran_canaria")

        // Gone from the screens at once, still stored, and undoable.
        assertEquals(null, viewModel.tripById("t_gran_canaria"))
        assertTrue(repository.deletedTrips().isEmpty())
        val notice = viewModel.uiState.value.undoNotice!!
        assertEquals(NoticeText.TripDeleted("Gran Canaria"), notice.message)

        viewModel.commitPendingRemoval(notice.id)

        assertEquals(listOf("t_gran_canaria"), repository.deletedTrips())
        assertEquals(null, viewModel.uiState.value.undoNotice)
    }

    @Test
    fun `undo brings a deleted trip back without writing anything`() {
        val before = viewModel.tripById("t_gran_canaria")!!
        val feedBefore = viewModel.uiState.value.feed.map { it.id }
        assertTrue("t_gran_canaria" in feedBefore)
        viewModel.deleteTrip("t_gran_canaria")

        viewModel.undoRemoval(viewModel.uiState.value.undoNotice!!.id)

        assertEquals(before, viewModel.tripById("t_gran_canaria"))
        assertEquals(feedBefore, viewModel.uiState.value.feed.map { it.id })
        assertTrue(repository.deletedTrips().isEmpty())
        assertEquals(null, viewModel.uiState.value.undoNotice)
    }

    @Test
    fun `a live update during the undo window does not bring the deleted trip back`() {
        viewModel.deleteTrip("t_gran_canaria")

        // Another trip of the feed changes: the live query sends the whole
        // page again, which still holds the trip that is not deleted yet.
        val other = viewModel.tripById("t_greece")!!
        repository.remoteTrip(other.copy(likedBy = other.likedBy + "u_pablo"))

        assertTrue(viewModel.tripById("t_greece")!!.likedBy.contains("u_pablo"))
        assertEquals(null, viewModel.tripById("t_gran_canaria"))
        assertTrue(viewModel.uiState.value.feed.none { it.id == "t_gran_canaria" })
    }

    @Test
    fun `a new removal writes the pending one first`() {
        viewModel.deleteTrip("t_gran_canaria")
        val first = viewModel.uiState.value.undoNotice!!

        viewModel.deleteTrip("t_tenerife")

        assertEquals(listOf("t_gran_canaria"), repository.deletedTrips())
        // A late "Undo" from the first snackbar changes nothing any more.
        viewModel.undoRemoval(first.id)
        assertEquals(null, viewModel.tripById("t_gran_canaria"))
        assertEquals(null, viewModel.tripById("t_tenerife"))
    }

    @Test
    fun `signing out writes the pending removal`() {
        viewModel.deleteTrip("t_gran_canaria")

        viewModel.onSignOut()

        assertEquals(listOf("t_gran_canaria"), repository.deletedTrips())
    }

    @Test
    fun `a declined follow request can be undone until its snackbar is gone`() {
        viewModel.declineFollowRequest("u_eva")

        assertEquals(listOf("pablo_trip"), viewModel.pendingRequestsForMe().map { it.username })
        assertTrue(repository.storedUser("u_daniela")!!.pendingFollowerRequestIds.contains("u_eva"))
        val notice = viewModel.uiState.value.undoNotice!!
        assertEquals(NoticeText.RequestDeclined("eva.wild"), notice.message)

        viewModel.undoRemoval(notice.id)

        // Back in its old place in the list.
        assertEquals(
            listOf("pablo_trip", "eva.wild"),
            viewModel.pendingRequestsForMe().map { it.username }
        )
    }

    @Test
    fun `a declined follow request is removed from Firestore once its snackbar is gone`() {
        viewModel.declineFollowRequest("u_eva")

        viewModel.commitPendingRemoval(viewModel.uiState.value.undoNotice!!.id)

        assertFalse(repository.storedUser("u_daniela")!!.pendingFollowerRequestIds.contains("u_eva"))
        assertEquals(listOf("pablo_trip"), viewModel.pendingRequestsForMe().map { it.username })
    }

    @Test
    fun `going public accepts every pending follow request`() {
        // The sample data gives daniela 2 pending requests while private.
        assertEquals(2, viewModel.pendingRequestsForMe().size)

        viewModel.setProfilePrivate(false)

        assertFalse(viewModel.currentUser()!!.isPrivate)
        // The banner has nothing left to show...
        assertTrue(viewModel.pendingRequestsForMe().isEmpty())
        // ...and both requesters follow the profile now.
        assertTrue(viewModel.userById("u_pablo")!!.followingIds.contains("u_daniela"))
        assertTrue(viewModel.userById("u_eva")!!.followingIds.contains("u_daniela"))
        assertTrue(viewModel.currentUser()!!.followerIds.contains("u_pablo"))
        assertTrue(viewModel.currentUser()!!.followerIds.contains("u_eva"))
        // Every document changed in one atomic batch: my profile and
        // the two requesters together, never one half of the follows.
        assertEquals(
            listOf(listOf("u_daniela", "u_pablo", "u_eva")),
            repository.batchWrites()
        )
    }

    @Test
    fun `following a public profile writes both documents in one batch`() {
        viewModel.toggleFollow("u_lucia")

        assertEquals(listOf(listOf("u_daniela", "u_lucia")), repository.batchWrites())
        // And undoing it is one batch as well.
        viewModel.toggleFollow("u_lucia")
        assertEquals(
            listOf(listOf("u_daniela", "u_lucia"), listOf("u_daniela", "u_lucia")),
            repository.batchWrites()
        )
    }

    @Test
    fun `tripsOf returns only the trips of that user`() {
        val trips = viewModel.tripsOf("u_daniela")
        assertEquals(2, trips.size)
        assertTrue(trips.all { it.authorId == "u_daniela" })
    }

    // --- Map screen ---

    private val selection get() = viewModel.uiState.value.mapSelection

    @Test
    fun `first tap on a pin selects its whole trip`() {
        assertEquals(MapSelection.None, selection)
        viewModel.onPinClick("t_gran_canaria", 1)
        assertEquals(MapSelection.TripSelected("t_gran_canaria"), selection)
    }

    @Test
    fun `tapping a pin of the selected trip opens that stop`() {
        viewModel.onPinClick("t_gran_canaria", 1)
        viewModel.onPinClick("t_gran_canaria", 1)
        assertEquals(MapSelection.EntrySelected("t_gran_canaria", 1), selection)
        // Another stop of the same trip switches the detail directly.
        viewModel.onPinClick("t_gran_canaria", 2)
        assertEquals(MapSelection.EntrySelected("t_gran_canaria", 2), selection)
    }

    @Test
    fun `tapping a pin of another trip selects that trip`() {
        viewModel.onPinClick("t_gran_canaria", 0)
        viewModel.onPinClick("t_gran_canaria", 0)
        viewModel.onPinClick("t_tenerife", 0)
        assertEquals(MapSelection.TripSelected("t_tenerife"), selection)
    }

    @Test
    fun `back to trip and empty map tap step the selection back`() {
        viewModel.onPinClick("t_tenerife", 0)
        viewModel.onPinClick("t_tenerife", 1)
        viewModel.selectTripOnMap("t_tenerife")
        assertEquals(MapSelection.TripSelected("t_tenerife"), selection)
        viewModel.clearMapSelection()
        assertEquals(MapSelection.None, selection)
    }

    @Test
    fun `deleting the selected trip clears the map selection`() {
        viewModel.onPinClick("t_tenerife", 0)
        viewModel.deleteTrip("t_tenerife")
        assertEquals(MapSelection.None, selection)
    }

    @Test
    fun `removing the selected stop falls back to its trip`() {
        viewModel.onPinClick("t_gran_canaria", 2)
        viewModel.onPinClick("t_gran_canaria", 2)
        val trip = viewModel.tripById("t_gran_canaria")!!
        viewModel.updateTrip(trip.id, trip.name, trip.places.take(2))
        assertEquals(MapSelection.TripSelected("t_gran_canaria"), selection)
    }

    @Test
    fun `deleting an earlier stop falls back instead of pointing at another stop`() {
        // Select Tejeda (index 1) and then delete Las Palmas (index 0):
        // the list shifts, so index 1 would now be Maspalomas.
        viewModel.onPinClick("t_gran_canaria", 1)
        viewModel.onPinClick("t_gran_canaria", 1)
        val trip = viewModel.tripById("t_gran_canaria")!!
        viewModel.updateTrip(trip.id, trip.name, trip.places.drop(1))
        assertEquals(MapSelection.TripSelected("t_gran_canaria"), selection)
    }

    @Test
    fun `renaming the selected stop keeps the stop selected`() {
        viewModel.onPinClick("t_gran_canaria", 1)
        viewModel.onPinClick("t_gran_canaria", 1)
        val trip = viewModel.tripById("t_gran_canaria")!!
        val renamed = trip.places.mapIndexed { index, place ->
            if (index == 1) place.copy(name = "Tejeda centro") else place
        }
        viewModel.updateTrip(trip.id, trip.name, renamed)
        assertEquals(MapSelection.EntrySelected("t_gran_canaria", 1), selection)
    }

    @Test
    fun `every sample stop of the logged-in user has coordinates`() {
        val places = viewModel.tripsOf("u_daniela").flatMap { it.places }
        assertTrue(places.all { it.latitude != null && it.longitude != null })
    }

    // --- Creating trips and entries ---

    private val newPlace = TripPlace(
        name = "Agaete",
        date = "15/03/2026",
        description = "Swimming in the natural pools.",
        latitude = 28.1000,
        longitude = -15.7000
    )

    @Test
    fun `long press drops a preview pin that a pin tap replaces`() {
        viewModel.onMapLongPress(28.1, -15.7)
        assertEquals(MapSelection.NewLocation(28.1, -15.7), selection)
        viewModel.onPinClick("t_tenerife", 0)
        assertEquals(MapSelection.TripSelected("t_tenerife"), selection)
    }

    @Test
    fun `createTrip stores the trip in the feed and selects its pin`() {
        val tripId = viewModel.createTrip("  Norte  ", "#2C7F86", newPlace)

        val trip = viewModel.tripById(tripId)!!
        assertEquals("Norte", trip.name)
        assertEquals("u_daniela", trip.authorId)
        assertEquals("#2C7F86", trip.pinColorHex)
        assertEquals(listOf(newPlace), trip.places)
        assertEquals(MapSelection.EntrySelected(tripId, 0), selection)
        // The new trip belongs to the feed and to the profile list from
        // the start (both read the same cache). Its exact position follows
        // the created_at order of the query, so only membership is
        // asserted: the sample trips carry fixed hours of today, which
        // can be later than the moment this test runs.
        assertTrue(viewModel.uiState.value.feed.any { it.id == tripId })
        assertEquals(3, viewModel.tripsOf("u_daniela").size)
    }

    @Test
    fun `createTrip stores the photos of the first stop before saving`() {
        val place = TripPlace(
            name = "San Andrés",
            photos = listOf(TripPhoto(id = "draft", url = "content://draft/1"))
        )

        val tripId = viewModel.createTrip("Viaje nuevo", "#DB6637", place)

        // The blob is stored before the document and the state shows
        // this device's copy of it.
        assertEquals(
            "file:///fake/trips/$tripId/draft.jpg",
            viewModel.tripById(tripId)!!.places[0].photos[0].url
        )
        assertEquals("content://draft/1", repository.tripPhotos["$tripId/draft"])
        val saved = repository.changedTrips().last()
        assertEquals("file:///fake/trips/$tripId/draft.jpg", saved.places[0].photos[0].url)
    }

    @Test
    fun `a trip that could not be saved leaves the feed and warns`() {
        val fake = FakeAppDataRepository(failWrites = true)
        val vm = AppViewModel(repository = fake, activityRepository = FakeActivityRepository())
        vm.load()
        val feedBefore = vm.uiState.value.feed.size
        val tripsBefore = vm.uiState.value.trips.size
        val postsBefore = vm.uiState.value.postCounts["u_daniela"]

        val tripId = vm.createTrip("Iceland", "#DB6637", TripPlace(name = "Reykjavik"))

        // The optimistic trip existed only on this screen: it is removed
        // again so the feed never shows a trip the database does not have.
        assertEquals(null, vm.tripById(tripId))
        assertEquals(feedBefore, vm.uiState.value.feed.size)
        assertEquals(tripsBefore, vm.uiState.value.trips.size)
        assertEquals(postsBefore, vm.uiState.value.postCounts["u_daniela"])
        assertEquals(MapSelection.None, vm.uiState.value.mapSelection)
        // Nothing was persisted and the user is warned.
        assertEquals(null, fake.storedTrip(tripId))
        assertTrue(fake.changedTrips().isEmpty())
        assertEquals(null, vm.uiState.value.savedNotice)
    }

    @Test
    fun `saving a trip or stop offers to add another stop to it`() {
        val tripId = viewModel.createTrip("Iceland", "#DB6637", TripPlace(name = "Reykjavik"))
        val created = viewModel.uiState.value.savedNotice!!
        assertEquals(tripId, created.tripId)
        assertEquals(NoticeText.TripSaved("Iceland"), created.message)

        viewModel.addPlaceToTrip(tripId, TripPlace(name = "Vik"))
        val added = viewModel.uiState.value.savedNotice!!
        assertEquals(tripId, added.tripId)
        assertEquals(NoticeText.StopAdded("Iceland"), added.message)
        assertTrue(added.id != created.id)

        // A late answer to the first snackbar leaves the second one alone.
        viewModel.clearSavedNotice(created.id)
        assertEquals(added, viewModel.uiState.value.savedNotice)
        viewModel.clearSavedNotice(added.id)
        assertEquals(null, viewModel.uiState.value.savedNotice)
    }

    @Test
    fun `a trip that could not be saved offers no further stop`() {
        val vm = AppViewModel(
            repository = FakeAppDataRepository(failWrites = true),
            activityRepository = FakeActivityRepository()
        )
        vm.load()

        vm.createTrip("Iceland", "#DB6637", TripPlace(name = "Reykjavik"))

        // The trip is gone again, so "Add another stop" would lead nowhere.
        assertEquals(null, vm.uiState.value.savedNotice)
        assertTrue(vm.uiState.value.writeError)
    }

    @Test
    fun `a double tap on Save stores a single trip`() {
        // The write is held in flight, like a Firestore save that has not
        // answered yet when the second tap of a double tap arrives.
        val hold = CompletableDeferred<Unit>()
        repository.holdSaveTrip = hold

        val first = viewModel.createTrip("Iceland", "#DB6637", TripPlace(name = "Reykjavik"))
        val second = viewModel.createTrip("Iceland", "#DB6637", TripPlace(name = "Reykjavik"))

        // The second tap works on the same trip instead of creating a
        // duplicate one.
        assertEquals(first, second)
        hold.complete(Unit)

        // One trip in the database, in the feed and in the profile...
        assertEquals(1, repository.changedTrips().count { it.id == first })
        assertEquals(1, viewModel.uiState.value.feed.count { it.id == first })
        assertEquals(1, viewModel.tripsOf("u_daniela").count { it.id == first })
        // ...and the followers are notified exactly once.
        assertEquals(listOf<PushEvent>(PushEvent.NewTrip(first)), pushes.events)
        // The guard is released once the save finished: the next Save
        // creates a new trip as usual.
        viewModel.createTrip("Second", "#DB6637", TripPlace(name = "Reykjavik"))
        hold.complete(Unit)
        assertEquals("Second", repository.changedTrips().last().name)
    }

    @Test
    fun `a different trip saved while another is in flight is created too`() {
        val hold = CompletableDeferred<Unit>()
        repository.holdSaveTrip = hold

        val first = viewModel.createTrip("Iceland", "#DB6637", TripPlace(name = "Reykjavik"))
        val second = viewModel.createTrip("Norway", "#DB6637", TripPlace(name = "Oslo"))

        // Only a repeated Save of the same input is swallowed: a new trip
        // started before the first write answered must not be lost.
        assertNotEquals(first, second)
        hold.complete(Unit)
        assertEquals(listOf("Iceland", "Norway"), repository.changedTrips().map { it.name })
        assertEquals(1, viewModel.uiState.value.feed.count { it.id == second })
    }

    @Test
    fun `addPlaceToTrip appends the stop and keeps the trip in place`() {
        val orderBefore = viewModel.uiState.value.trips.map { it.id }
        val createdBefore = viewModel.tripById("t_tenerife")!!.createdAt

        viewModel.addPlaceToTrip("t_tenerife", newPlace)

        // The stop is appended and its pin is selected...
        val trip = viewModel.tripById("t_tenerife")!!
        assertEquals(3, trip.places.size)
        assertEquals("Agaete", trip.places.last().name)
        assertEquals("Swimming in the natural pools.", trip.places.last().description)
        assertEquals(MapSelection.EntrySelected("t_tenerife", 2), selection)
        // ...but the creation date is untouched, so an old trip does not
        // jump to the top of the feed when a stop is added (point 38).
        assertEquals(createdBefore, trip.createdAt)
        assertEquals(trip.createdAt, repository.storedTrip("t_tenerife")!!.createdAt)
        assertEquals(orderBefore, viewModel.uiState.value.trips.map { it.id })
    }

    @Test
    fun `a stop that could not be saved rolls the trip back and warns`() {
        val fake = FakeAppDataRepository(failWrites = true)
        val vm = AppViewModel(repository = fake, activityRepository = FakeActivityRepository())
        vm.load()
        val before = vm.tripById("t_tenerife")!!

        vm.addPlaceToTrip("t_tenerife", newPlace)

        // The optimistic stop never reached Firestore, so the trip is
        // shown as it really is and the user is warned.
        assertEquals(before, vm.tripById("t_tenerife"))
        assertEquals(before, fake.storedTrip("t_tenerife"))
        assertTrue(fake.changedTrips().isEmpty())
        assertTrue(vm.uiState.value.writeError)
        // The pin selection falls back to the trip: the index set while
        // the stop was still optimistic points past the restored trip.
        assertEquals(MapSelection.TripSelected("t_tenerife"), vm.uiState.value.mapSelection)
    }

    @Test
    fun `lookUpPlaceName asks the geocoder`() = runBlocking {
        val vm = AppViewModel(repository = FakeAppDataRepository(), geocoder = { lat, lon -> if (lat > 0 && lon < 0) "Tejeda" else null }, activityRepository = FakeActivityRepository())
        assertEquals("Tejeda", vm.lookUpPlaceName(27.99, -15.61))
        assertEquals(null, vm.lookUpPlaceName(-1.0, 1.0))
    }

    @Test
    fun `searchPlaces trims the query and passes the bias point`() = runBlocking {
        val sweden = PlaceResult("Sweden", "", 59.67, 14.52, PlaceKind.COUNTRY)
        var asked: Triple<String, Double?, Double?>? = null
        val vm = AppViewModel(repository = FakeAppDataRepository(), placeSearch = { q, lat, lon ->
            asked = Triple(q, lat, lon)
            listOf(sweden)
        }, activityRepository = FakeActivityRepository())
        assertEquals(listOf(sweden), vm.searchPlaces("  Sweden ", 28.0, -15.6))
        assertEquals(Triple("Sweden", 28.0, -15.6), asked)
    }

    @Test
    fun `a whole country can be the stop of a trip`() {
        val bounds = GeoBounds(north = 69.06, south = 55.14, east = 24.18, west = 10.59)
        val country = TripPlace(
            name = "Sweden",
            latitude = 59.67,
            longitude = 14.52,
            kind = PlaceKind.COUNTRY,
            bounds = bounds
        )
        val tripId = viewModel.createTrip("Scandinavia", "#5B6FB5", country)

        val stop = viewModel.tripById(tripId)!!.places.single()
        assertEquals(PlaceKind.COUNTRY, stop.kind)
        assertEquals(bounds, stop.bounds)
    }

    // --- Account deletion ---

    private fun deletionViewModel(tokens: FakeDeviceTokens = FakeDeviceTokens()) =
        AppViewModel(
            repository = repository,
            authRepository = auth,
            pushNotifier = pushes,
            activityRepository = activity,
            deviceTokens = tokens
        ).also { it.load() }

    @Test
    fun `deleting the account removes the user's data, the push token and the login`() {
        val tokens = FakeDeviceTokens()
        val vm = deletionViewModel(tokens)

        vm.deleteAccount("passwort")

        assertEquals(AccountDeletion.Done, vm.uiState.value.accountDeletion)
        assertEquals(listOf("passwort"), auth.verifiedPasswords)
        assertEquals(listOf("u_daniela"), repository.deletedUsers)
        assertTrue(auth.accountDeleted)
        assertEquals(1, tokens.unregistered)
        // Nothing of the user is left, neither own data nor traces elsewhere.
        assertTrue(repository.storedUsers().none { it.id == "u_daniela" })
        assertTrue(repository.storedTrips().none { it.authorId == "u_daniela" })
        assertTrue(repository.storedTrips().none { "u_daniela" in it.likedBy })
        assertTrue(
            repository.storedUsers().none {
                "u_daniela" in it.followerIds + it.followingIds + it.pendingFollowerRequestIds
            }
        )
    }

    @Test
    fun `a wrong password deletes nothing`() {
        auth.verifyPasswordError = AccountDeletionError.WRONG_PASSWORD
        val vm = deletionViewModel()

        vm.deleteAccount("wrong")

        assertEquals(
            AccountDeletion.Failed(AccountDeletionError.WRONG_PASSWORD),
            vm.uiState.value.accountDeletion
        )
        assertTrue(repository.deletedUsers.isEmpty())
        assertFalse(auth.accountDeleted)
    }

    @Test
    fun `an empty password is rejected without asking Firebase`() {
        val vm = deletionViewModel()

        vm.deleteAccount("")

        assertEquals(
            AccountDeletion.Failed(AccountDeletionError.WRONG_PASSWORD),
            vm.uiState.value.accountDeletion
        )
        assertTrue(auth.verifiedPasswords.isEmpty())
    }

    @Test
    fun `when the data cannot be deleted, the login is kept so the user can try again`() {
        val vm = deletionViewModel()
        repository.failWrites = true

        vm.deleteAccount("passwort")

        assertEquals(AccountDeletion.Failed(AccountDeletionError.FAILED), vm.uiState.value.accountDeletion)
        assertFalse(auth.accountDeleted)

        // Closing the dialog forgets the error; a new attempt succeeds.
        vm.clearAccountDeletionError()
        assertEquals(AccountDeletion.Idle, vm.uiState.value.accountDeletion)
        repository.failWrites = false
        vm.deleteAccount("passwort")
        assertEquals(AccountDeletion.Done, vm.uiState.value.accountDeletion)
    }

    @Test
    fun `when Firebase refuses to delete the login, the error is shown`() {
        auth.deleteAccountFails = true
        val vm = deletionViewModel()

        vm.deleteAccount("passwort")

        assertEquals(AccountDeletion.Failed(AccountDeletionError.FAILED), vm.uiState.value.accountDeletion)
        assertFalse(auth.accountDeleted)
    }

    @Test
    fun `a removal waiting for its undo snackbar is dropped, not written into the deleted account`() {
        val vm = deletionViewModel()
        val ownTrip = vm.uiState.value.trips.first { it.authorId == "u_daniela" }
        vm.deleteTrip(ownTrip.id)

        vm.deleteAccount("passwort")
        vm.onSignOut()

        // The trip went with the account data, never through deleteTrip.
        assertTrue(repository.deletedTrips().isEmpty())
    }
}
