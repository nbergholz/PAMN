package com.ulpgc.tripping

import com.ulpgc.tripping.data.PreviewData
import com.ulpgc.tripping.data.model.GeoBounds
import com.ulpgc.tripping.data.model.MapSelection
import com.ulpgc.tripping.data.model.PlaceKind
import com.ulpgc.tripping.data.model.ProfileEditError
import com.ulpgc.tripping.data.model.TripPlace
import com.ulpgc.tripping.data.model.TripPhoto
import com.ulpgc.tripping.data.model.startDate
import com.ulpgc.tripping.data.remote.PlaceResult
import com.ulpgc.tripping.data.remote.PhotoStore
import com.ulpgc.tripping.ui.viewmodel.AppViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import java.io.IOException
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * Unit tests for [AppViewModel], the ViewModel shared by the
 * Explore, Map and Profile screens.
 */
class AppViewModelTest {

    /** In-memory [PhotoStore]: hands out cloud URLs and records the uploads. */
    private class FakePhotoStore(var fail: Boolean = false) : PhotoStore {
        val uploads = mutableListOf<String>()

        override suspend fun upload(userId: String, localUri: String): String {
            if (fail) throw IOException("storage unreachable")
            uploads += localUri
            return "https://photos.test/$userId/${uploads.size}"
        }
    }

    private lateinit var repository: FakeAppDataRepository
    private lateinit var photos: FakePhotoStore
    private lateinit var auth: FakeAuthRepository
    private lateinit var viewModel: AppViewModel

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        repository = FakeAppDataRepository()
        photos = FakePhotoStore()
        // The signed-in account of the fixtures, so profile edits that
        // change the e-mail go through Firebase Auth like in production.
        auth = FakeAuthRepository(currentEmail = "daniela.melian102@alu.ulpgc.es")
        viewModel = AppViewModel(
            repository = repository,
            photoStore = photos,
            authRepository = auth
        )
        viewModel.load()
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun `searchUsers matches the beginning of the username ignoring case`() {
        assertEquals(
            listOf("nicolas"),
            viewModel.searchUsers("nic").map { it.username }
        )
        assertTrue(viewModel.searchUsers("  ").isEmpty())
        assertTrue(viewModel.searchUsers("zzz").isEmpty())
    }

    @Test
    fun `searchUsers only matches prefixes so one letter lists them all`() {
        // Every profile whose username starts with "d".
        assertEquals(
            listOf("daniela"),
            viewModel.searchUsers("d").map { it.username }
        )
        assertEquals(
            listOf("daniela"),
            viewModel.searchUsers("D").map { it.username }
        )
        // "ela" appears inside "daniela" but does not start it.
        assertTrue(viewModel.searchUsers("ela").isEmpty())
    }

    @Test
    fun `searchTrips matches name place and author`() {
        assertEquals(listOf("Greece"), viewModel.searchTrips("greece").map { it.name })
        assertEquals(
            listOf("Gran Canaria"),
            viewModel.searchTrips("las palmas").map { it.name }
        )
        // Without query every visible trip is returned; the private trip of
        // mark does not appear because the current user does not follow him.
        val visible = viewModel.searchTrips("")
        assertEquals(viewModel.uiState.value.trips.size - 1, visible.size)
        assertTrue(visible.none { it.authorId == "u_mark" })
    }

    @Test
    fun `searchTrips also matches prefixes of name place or author`() {
        // "ath" starts the place "Athens".
        assertEquals(listOf("Greece"), viewModel.searchTrips("ath").map { it.name })
        // "d" starts the author "daniela".
        assertEquals(
            listOf("Gran Canaria", "Tenerife"),
            viewModel.searchTrips("d").map { it.name }
        )
        // Inside-only matches are rejected.
        assertTrue(viewModel.searchTrips("ecia").isEmpty())
    }

    @Test
    fun `searchTrips looks into every place of a multi-stop trip`() {
        // The second and third stops of a trip are also searchable.
        assertEquals(listOf("Gran Canaria"), viewModel.searchTrips("tejeda").map { it.name })
        assertEquals(listOf("Greece"), viewModel.searchTrips("mykonos").map { it.name })
        assertEquals(listOf("Gran Canaria"), viewModel.searchTrips("maspalomas").map { it.name })
    }

    @Test
    fun `addTripPhoto appends the image to the chosen place only`() {
        val trip = viewModel.tripById("t_gran_canaria")!!
        val otherPlaceBefore = trip.places[0].photos.size

        viewModel.addTripPhoto("t_gran_canaria", 1, "https://example.com/new.jpg")

        val updated = viewModel.tripById("t_gran_canaria")!!
        // The picked photo lands in Tejeda (index 1)...
        assertEquals(3, updated.places[1].photos.size)
        assertEquals("https://example.com/new.jpg", updated.places[1].photos.last().url)
        // ...and the other stops stay untouched.
        assertEquals(otherPlaceBefore, updated.places[0].photos.size)
    }

    @Test
    fun `addTripPhoto uploads the local URI and saves only the cloud URL`() {
        viewModel.addTripPhoto("t_gran_canaria", 1, "content://picked/new.jpg")

        // The state holds the cloud URL of the copy in Storage...
        val photo = viewModel.tripById("t_gran_canaria")!!.places[1].photos.last()
        assertEquals("https://photos.test/u_daniela/1", photo.url)
        assertEquals(listOf("content://picked/new.jpg"), photos.uploads)
        // ...and so does the document written to the repository.
        val saved = repository.changedTrips().last()
        assertEquals("https://photos.test/u_daniela/1", saved.places[1].photos.last().url)
    }

    @Test
    fun `a trip photo that cannot be uploaded never reaches the state`() {
        photos.fail = true

        viewModel.addTripPhoto("t_gran_canaria", 1, "content://picked/new.jpg")

        // The local URI is not kept either: it would die on the next reboot.
        assertEquals(2, viewModel.tripById("t_gran_canaria")!!.places[1].photos.size)
        assertTrue(repository.changedTrips().isEmpty())
        // The failure is reported through the global warning (point 19).
        assertTrue(viewModel.uiState.value.writeError)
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
    fun `updateProfile refuses an e-mail that another user already uses`() = runBlocking {
        val error = viewModel.updateProfile("daniela.m", "nbergholz@alu.ulpgc.es", "secret123")

        assertEquals(ProfileEditError.EMAIL_TAKEN, error)
        // Neither Firebase Auth nor Firestore was touched.
        assertTrue(auth.emailChanges.isEmpty())
        assertTrue(repository.changedUsers().isEmpty())
        assertEquals("daniela.melian102@alu.ulpgc.es", viewModel.currentUser()!!.email)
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
            authRepository = FakeAuthRepository(currentEmail = "daniela.melian102@alu.ulpgc.es")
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
        val vm = AppViewModel(repository = fake)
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
        val vm = AppViewModel(repository = fake)
        vm.load()
        val before = vm.tripById("t_rome")!!

        vm.toggleLike("t_rome")

        assertEquals(before, vm.tripById("t_rome"))
        assertTrue(vm.uiState.value.writeError)
    }

    @Test
    fun `a failed delete brings the trip back and warns`() {
        val fake = FakeAppDataRepository(failWrites = true)
        val vm = AppViewModel(repository = fake)
        vm.load()
        val before = vm.tripById("t_gran_canaria")!!

        vm.deleteTrip("t_gran_canaria")

        // The trip is in the database again on the screen, and the user
        // is told the delete did not happen.
        assertEquals(before, vm.tripById("t_gran_canaria"))
        assertTrue(vm.uiState.value.writeError)
    }

    @Test
    fun `a like from another device reaches the state without reloading`() {
        // The snapshot listeners started with load(): a change made
        // elsewhere shows up on its own, no restart needed.
        val trip = viewModel.tripById("t_rome")!!

        repository.remoteTrip(trip.copy(likedBy = trip.likedBy + "u_lucia"))

        assertTrue(viewModel.tripById("t_rome")!!.likedBy.contains("u_lucia"))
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
        val vm = AppViewModel(
            repository = fake,
            photoStore = PhotoStore { userId, _ -> "https://photos.test/$userId/1" }
        )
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
    fun `setProfilePhoto saves the URL returned by the photo store`() {
        val store = PhotoStore { userId, localUri -> "https://photos.test/$userId?from=$localUri" }
        val vm = AppViewModel(repository = FakeAppDataRepository(), photoStore = store)
        vm.load()
        val me = vm.currentUser()!!
        val othersBefore = vm.uiState.value.users.filter { it.id != me.id }

        runBlocking { vm.setProfilePhoto("content://picked/1") }

        assertEquals("https://photos.test/${me.id}?from=content://picked/1", vm.currentUser()!!.avatarUrl)
        // Only the logged-in user changes.
        assertEquals(othersBefore, vm.uiState.value.users.filter { it.id != me.id })
    }

    @Test
    fun `removeProfilePhoto goes back to the initial avatar`() {
        runBlocking { viewModel.setProfilePhoto("content://picked/1") }
        assertEquals("https://photos.test/u_daniela/1", viewModel.currentUser()!!.avatarUrl)

        viewModel.removeProfilePhoto()

        assertEquals(null, viewModel.currentUser()!!.avatarUrl)
    }

    @Test
    fun `a profile photo that cannot be uploaded keeps the old one and warns`() {
        photos.fail = true
        val before = viewModel.currentUser()!!.avatarUrl

        runBlocking { viewModel.setProfilePhoto("content://picked/2") }

        assertEquals(before, viewModel.currentUser()!!.avatarUrl)
        assertTrue(viewModel.uiState.value.writeError)
    }

    @Test
    fun `load flags the error instead of crashing when the repository cannot be read`() {
        // A failing read (Firestore offline, permissions...) must not close
        // the app: the state keeps the session and flags the error.
        val failing = AppViewModel(repository = FakeAppDataRepository(failLoads = true))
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
        val vm = AppViewModel(repository = FakeAppDataRepository())
        assertTrue(vm.uiState.value.isLoading)

        vm.load()

        assertFalse(vm.uiState.value.isLoading)
        assertFalse(vm.uiState.value.loadError)
    }

    @Test
    fun `loading again after a failure clears the error`() {
        val fake = FakeAppDataRepository(failLoads = true)
        val vm = AppViewModel(repository = fake)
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
        // mark is private and the current user does not follow him.
        assertFalse(viewModel.canSeeProfileContent("u_mark"))
        assertTrue(viewModel.searchTrips("").none { it.authorId == "u_mark" })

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
                        TripPhoto(id = "new_photo", url = "u", description = "By the pool")
                    )
                )
            )
        )

        val trip = viewModel.tripById("t_tenerife")!!
        assertEquals("Tenerife Norte", trip.name)
        assertEquals(listOf("Puerto de la Cruz"), trip.places.map { it.name })
        // The description belongs to the photo and is saved with the trip.
        assertEquals("By the pool", trip.places[0].photos[0].description)
        // The rest of the trips stay untouched.
        assertEquals("Gran Canaria", viewModel.tripById("t_gran_canaria")!!.name)
    }

    @Test
    fun `updateTrip uploads draft photos before persisting`() {
        val trip = viewModel.tripById("t_gran_canaria")!!
        val draft = trip.places[0].copy(
            photos = trip.places[0].photos + TripPhoto(id = "draft", url = "content://draft/1")
        )

        viewModel.updateTrip(trip.id, trip.name, listOf(draft) + trip.places.drop(1))

        // The state holds the cloud URL, never the picker URI...
        assertEquals(
            "https://photos.test/u_daniela/1",
            viewModel.tripById(trip.id)!!.places[0].photos.last().url
        )
        // ...and the saved document does too.
        val saved = repository.changedTrips().last()
        assertEquals("https://photos.test/u_daniela/1", saved.places[0].photos.last().url)
        assertTrue(saved.places.none { place -> place.photos.any { it.url.startsWith("content://") } })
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
        assertTrue(viewModel.searchTrips("").none { it.id == "t_gran_canaria" })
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
    fun `createTrip puts the trip first and selects its pin`() {
        val tripId = viewModel.createTrip("  Norte  ", "#2C7F86", newPlace)

        val trip = viewModel.uiState.value.trips.first()
        assertEquals(tripId, trip.id)
        assertEquals("Norte", trip.name)
        assertEquals("u_daniela", trip.authorId)
        assertEquals("#2C7F86", trip.pinColorHex)
        assertEquals(listOf(newPlace), trip.places)
        assertEquals(MapSelection.EntrySelected(tripId, 0), selection)
        assertEquals(3, viewModel.tripsOf("u_daniela").size)
    }

    @Test
    fun `createTrip uploads the photos of the first stop before saving`() {
        val place = TripPlace(
            name = "San Andrés",
            photos = listOf(TripPhoto(id = "draft", url = "content://draft/1"))
        )

        val tripId = viewModel.createTrip("Viaje nuevo", "#DB6637", place)

        assertEquals(
            "https://photos.test/u_daniela/1",
            viewModel.tripById(tripId)!!.places[0].photos[0].url
        )
        val saved = repository.changedTrips().last()
        assertEquals("https://photos.test/u_daniela/1", saved.places[0].photos[0].url)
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
    fun `lookUpPlaceName asks the geocoder`() = runBlocking {
        val vm = AppViewModel(repository = FakeAppDataRepository(), geocoder = { lat, lon -> if (lat > 0 && lon < 0) "Tejeda" else null })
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
        })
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
}
