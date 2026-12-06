package com.ulpgc.tripping

import android.app.Activity
import android.content.res.Resources
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.outlined.CloudOff
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocal
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.key
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.navigation
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.ulpgc.tripping.data.local.AppLanguage
import com.ulpgc.tripping.data.model.MapSelection
import com.ulpgc.tripping.data.model.NoticeText
import com.ulpgc.tripping.notifications.PushTarget
import com.ulpgc.tripping.ui.components.Avatar
import com.ulpgc.tripping.ui.components.ErrorState
import com.ulpgc.tripping.ui.components.ExitAppDialog
import com.ulpgc.tripping.ui.components.LoadingState
import com.ulpgc.tripping.ui.components.rememberNotificationEnabler
import com.ulpgc.tripping.ui.components.rememberNotificationsEnabled
import com.ulpgc.tripping.ui.components.rememberRetainedTripMap
import com.ulpgc.tripping.ui.screens.ActivityScreen
import com.ulpgc.tripping.ui.screens.AddEntryScreen
import com.ulpgc.tripping.ui.screens.EditTripScreen
import com.ulpgc.tripping.ui.screens.ExploreScreen
import com.ulpgc.tripping.ui.screens.LoginScreen
import com.ulpgc.tripping.ui.screens.MapScreen
import com.ulpgc.tripping.ui.screens.OnboardingScreen
import com.ulpgc.tripping.ui.screens.ProfileScreen
import com.ulpgc.tripping.ui.screens.RegisterScreen
import com.ulpgc.tripping.ui.screens.SettingsScreen
import com.ulpgc.tripping.ui.screens.TripDetailScreen
import com.ulpgc.tripping.ui.viewmodel.AppViewModel
import com.ulpgc.tripping.ui.viewmodel.AuthViewModel
import kotlinx.coroutines.launch

/** Navigation routes of the app. */
object Routes {
    /** Onboarding tour on the first launch, before Login / Register. */
    const val ONBOARDING = "onboarding"
    /** The same tour opened again from Settings. */
    const val TOUR = "tour"
    const val AUTH = "auth"
    const val LOGIN = "login"
    const val REGISTER = "register"
    const val EXPLORE = "explore"
    const val MAP = "map"
    const val PROFILE = "profile"
    const val USER = "user/{userId}"
    const val TRIP = "trip/{tripId}"
    const val TRIP_EDIT = "trip/{tripId}/edit"
    const val SETTINGS = "settings"
    const val ACTIVITY = "activity"
    const val ADD = "add?tripId={tripId}&lat={lat}&lon={lon}&name={name}"

    fun user(userId: String) = "user/$userId"
    fun trip(tripId: String) = "trip/$tripId"
    fun tripEdit(tripId: String) = "trip/$tripId/edit"

    /** Add Trip / Entry menu, optionally for a trip or at a spot of the map. */
    fun add(
        tripId: String? = null,
        lat: Double? = null,
        lon: Double? = null,
        name: String? = null
    ): String {
        val params = listOfNotNull(
            tripId?.let { "tripId=${Uri.encode(it)}" },
            lat?.let { "lat=$it" },
            lon?.let { "lon=$it" },
            name?.let { "name=${Uri.encode(it)}" }
        )
        return if (params.isEmpty()) "add" else "add?" + params.joinToString("&")
    }
}

/**
 * First screen of the app: the Map when somebody is signed in, otherwise
 * the onboarding tour until it has been seen once on this device, and
 * Login after that.
 */
fun startDestinationOf(isLoggedIn: Boolean, hasSeenOnboarding: Boolean): String =
    when {
        isLoggedIn -> Routes.MAP
        !hasSeenOnboarding -> Routes.ONBOARDING
        else -> Routes.AUTH
    }

/**
 * Navigates to [route] without ever leaving two copies of the same screen on
 * the back stack: when a screen with this exact route (same
 * filled-in arguments) is already somewhere below, it is brought back to the
 * top instead of pushing a duplicate, so Back never walks through two copies
 * of the same screen. A route that is not on the stack yet is pushed
 * normally.
 *
 * Call sites always navigate away from the screen they are on, except for
 * argument-less routes (the Profile tab), which are compared by pattern
 * against the destination on top below.
 */
private fun NavController.navigateSingle(route: String) {
    // Already the screen on top: popBackStack would return false without
    // popping anything (its inclusive = false keeps the top entry) and
    // navigate would push a duplicate, so there is nothing to do.
    if (currentBackStackEntry?.destination?.route == route) return
    // popBackStack matches the filled-in route against the arguments of each
    // entry and returns false when there is no copy to reuse.
    if (!popBackStack(route, inclusive = false)) {
        navigate(route)
    }
}

/**
 * Navigates to the profile of [userId]. Your own profile is the Profile tab:
 * tapping your own id anywhere (a followers list, the search
 * results, an author link of yours) reuses that tab instead of stacking
 * user/{id} for the same person, so Back never walks through two views of
 * the same profile. Other profiles are opened with [navigateSingle].
 */
private fun NavController.navigateToProfile(userId: String, currentUserId: String) {
    val route =
        if (userId == currentUserId) Routes.PROFILE
        else Routes.user(userId)
    navigateSingle(route)
}

/** The snackbar text of a [NoticeText]. */
private fun NoticeText.text(resources: Resources): String = when (this) {
    is NoticeText.TripSaved -> resources.getString(R.string.notice_trip_saved, tripName)
    is NoticeText.StopAdded -> resources.getString(R.string.notice_stop_added, tripName)
    is NoticeText.TripDeleted -> resources.getString(R.string.notice_trip_deleted, tripName)
    NoticeText.AvatarRemoved -> resources.getString(R.string.notice_avatar_removed)
    is NoticeText.RequestDeclined -> if (username != null) {
        resources.getString(R.string.notice_request_declined_from, username)
    } else {
        resources.getString(R.string.notice_request_declined)
    }
}

private data class BottomTab(
    val route: String,
    @StringRes val label: Int,
    val icon: ImageVector,
    @StringRes val contentDescription: Int
)

private val bottomTabs = listOf(
    BottomTab(Routes.EXPLORE, R.string.tab_friends, Icons.Filled.Groups, R.string.cd_tab_friends),
    BottomTab(Routes.MAP, R.string.tab_map, Icons.Filled.Public, R.string.cd_tab_map),
    BottomTab(Routes.PROFILE, R.string.tab_profile, Icons.Filled.Person, R.string.cd_tab_profile)
)

/** The tab that owns [route], or null when the route is a detail screen. */
private fun tabRouteOf(route: String?): String? =
    when (route) {
        Routes.EXPLORE, Routes.MAP, Routes.PROFILE -> route
        else -> null
    }

/**
 * Root of the UI: bottom navigation with the three main tabs (Friends,
 * Map as the start destination, and Profile) plus the detail routes used to open
 * other people's profiles, the full content of a trip and Settings.
 *
 * While nobody is signed in, the app starts on the auth graph (Login /
 * Register) without the bottom bar instead; on the first launch of an
 * install the onboarding tour comes before it ([hasSeenOnboarding], saved
 * through [onOnboardingSeen]).
 *
 * [pushTarget] is the screen of a tapped notification; it is opened once
 * somebody is signed in, then reported back with [onPushTargetOpened].
 */
// The language the UI is being rendered in. PamnApp provides it so screens
// reading it recompose when the user picks another language, without
// restarting the activity or remounting the screen.
val LocalAppLanguage = compositionLocalOf<AppLanguage> { AppLanguage.DEFAULT }

@Composable
fun PamnApp(
    pushTarget: PushTarget? = null,
    onPushTargetOpened: () -> Unit = {},
    hasSeenOnboarding: Boolean = true,
    onOnboardingSeen: () -> Unit = {},
    language: AppLanguage = AppLanguage.DEFAULT,
    onLanguageChange: (AppLanguage) -> Unit = {},
    viewModel: AppViewModel = viewModel(),
    authViewModel: AuthViewModel = viewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val authState by authViewModel.uiState.collectAsStateWithLifecycle()
    val navController = rememberNavController()
    // One map for the Map tab while logged in, created here above the
    // NavHost so switching tabs does not destroy and rebuild it: every
    // destroyed MapLibre map leaves native memory behind (bug 13).
    val mainMap = if (authState.isLoggedIn) rememberRetainedTripMap() else null
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route
    // The bottom bar highlights the tab the current screen belongs to: a tab
    // highlights itself and every detail screen (trip, profile, add,
    // settings) the tab it was opened from. The origin tab is
    // remembered here instead of read from the ComposeNavigator back stack:
    // that state cannot be read on the first frame, because the navigator is
    // attached only once the NavHost sets the graph.
    val currentTab = tabRouteOf(currentRoute)
    var lastTabRoute by rememberSaveable { mutableStateOf(Routes.MAP) }
    LaunchedEffect(currentTab) {
        if (currentTab != null) lastTabRoute = currentTab
    }
    val selectedTabRoute = currentTab ?: lastTabRoute
    // Decided once at startup; every later change of the session (login,
    // logout, a session restored late or dropped from another device) is
    // handled by the LaunchedEffect below.
    val startDestination = remember { startDestinationOf(authState.isLoggedIn, hasSeenOnboarding) }
    // The screens shown while signed out. The first-launch tour belongs
    // here: the session effect below must neither kick it to Login nor
    // treat it as part of the app. The replay from Settings (TOUR) is
    // inside the app and only hides the bottom bar.
    val isAuthScreen = currentRoute == Routes.LOGIN ||
        currentRoute == Routes.REGISTER ||
        currentRoute == Routes.ONBOARDING
    val showBottomBar = !isAuthScreen && currentRoute != Routes.TOUR

    // Back on the first screen of the stack (nothing left to pop) would
    // close the app, so it asks first; a second Back while the dialog is
    // open exits. On the Map, a selected pin or sheet is closed first by
    // the Map's own back handler, so this one stays off meanwhile.
    var showExitDialog by rememberSaveable { mutableStateOf(false) }
    val isRootScreen = backStackEntry != null && navController.previousBackStackEntry == null
    val mapHandlesBack = currentRoute == Routes.MAP && state.mapSelection !is MapSelection.None
    BackHandler(enabled = isRootScreen && !mapHandlesBack) { showExitDialog = true }
    if (showExitDialog) {
        val context = LocalContext.current
        ExitAppDialog(
            onExit = {
                showExitDialog = false
                (context as? Activity)?.finish()
            },
            onCancel = { showExitDialog = false }
        )
    }

    // Login / Register finish asynchronously: once Firebase signed the user
    // in, leave the auth graph for the Map, so Back cannot return to Login.
    // The data of the session is loaded from Firestore once somebody is in.
    // The session can also disappear while the app is open (logout, or a
    // sign-out on another device): the data is then dropped and
    // the whole back stack is replaced by the auth graph, so Back cannot
    // return into the app. Logout relies on this same path, keeping the
    // navigation in exactly one place.
    LaunchedEffect(authState.isLoggedIn) {
        if (authState.isLoggedIn) {
            // Somebody who already uses the app (e.g. signed in before
            // the tour existed) does not need it after a logout.
            onOnboardingSeen()
            // A rotation recreates the Activity (and this effect) but the
            // ViewModel keeps the session in memory. Reloading then would
            // wipe the state, flash the loading screen over the open
            // screen and close any dialog (e.g. the followers list, point
            // 40). Only a session without data — first start or right
            // after signing in — loads; a failed load keeps its error
            // screen, which offers its own Retry. The notification
            // permission is not asked here: the end of the tour and
            // Settings ask for it when the user wants notifications.
            val sessionLoaded = state.users.isNotEmpty() || state.loadError
            if (!sessionLoaded) {
                viewModel.load()
            }
            if (isAuthScreen) {
                navController.navigate(Routes.MAP) {
                    popUpTo(Routes.AUTH) { inclusive = true }
                }
            }
        } else {
            viewModel.onSignOut()
            // Only after the graph exists (never on the first frame) and
            // only when not already inside the auth graph.
            if (!isAuthScreen && currentRoute != null) {
                navController.navigate(Routes.AUTH) {
                    popUpTo(navController.graph.id) { inclusive = true }
                }
            }
        }
    }

    // A tapped notification opens its screen once the main graph is shown
    // (after Login, if nobody was signed in). Follow requests are a dialog of
    // the Profile tab, so that tab is opened with the dialog showing.
    var showRequestsOnOpen by remember { mutableStateOf(false) }
    LaunchedEffect(pushTarget, authState.isLoggedIn, isAuthScreen, currentRoute == null) {
        if (pushTarget == null || !authState.isLoggedIn || isAuthScreen || currentRoute == null) {
            return@LaunchedEffect
        }
        when (pushTarget) {
            is PushTarget.Trip -> navController.navigateSingle(Routes.trip(pushTarget.tripId))
            PushTarget.FollowRequests -> {
                showRequestsOnOpen = true
                navController.navigate(Routes.PROFILE) {
                    popUpTo(Routes.MAP)
                    launchSingleTop = true
                }
            }
        }
        onPushTargetOpened()
    }

    // One warning for every optimistic write that could not reach Firestore
    // (like, follow, delete, privacy switch...): shown once, then cleared.
    val snackbarHostState = remember { SnackbarHostState() }
    // The snackbars are shown from coroutines, outside composition.
    val resources = LocalResources.current
    LaunchedEffect(state.writeError) {
        if (state.writeError) {
            snackbarHostState.showSnackbar(
                resources.getString(R.string.write_error)
            )
            viewModel.clearWriteError()
        }
    }

    // Removals (a deleted trip, the profile photo, a declined request) are
    // shown as done at once but written only once this snackbar is gone, so
    // "Undo" can still take them back. Material stretches the duration for
    // users who asked the system for more time to act (accessibility).
    LaunchedEffect(state.undoNotice) {
        val notice = state.undoNotice ?: return@LaunchedEffect
        val result = snackbarHostState.showSnackbar(
            message = notice.message.text(resources),
            actionLabel = resources.getString(R.string.action_undo),
            duration = SnackbarDuration.Long
        )
        if (result == SnackbarResult.ActionPerformed) {
            viewModel.undoRemoval(notice.id)
        } else {
            viewModel.commitPendingRemoval(notice.id)
        }
    }

    // After saving a trip or stop: confirms the save and offers "Add another
    // stop", which opens the Add menu with that trip already chosen, so
    // logging several stops in a row needs no detour through the menu.
    LaunchedEffect(state.savedNotice) {
        val notice = state.savedNotice ?: return@LaunchedEffect
        val result = snackbarHostState.showSnackbar(
            message = notice.message.text(resources),
            actionLabel = resources.getString(R.string.action_add_another_stop),
            duration = SnackbarDuration.Long
        )
        if (result == SnackbarResult.ActionPerformed) {
            navController.navigate(Routes.add(tripId = notice.tripId))
        }
        viewModel.clearSavedNotice(notice.id)
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        bottomBar = {
            if (showBottomBar) {
                // Your own photo for the Profile tab of the bar, the same
                // one the feed and the profile header show.
                val me = state.users.find { it.id == state.currentUserId }
                PamnBottomBar(
                    selectedRoute = selectedTabRoute,
                    profileUsername = me?.username,
                    profilePhotoUrl = me?.avatarUrl,
                    language = language
                ) { route ->
                    // Opening the Friends tab from another screen starts the
                    // tab over: the previous search is dropped so the tab
                    // shows the feed again instead of stale results.
                    if (route == Routes.EXPLORE && currentTab != Routes.EXPLORE) {
                        viewModel.onSearchQuery("")
                    }
                    navController.navigate(route) {
                        // Map is the root of the main section, also when
                        // the app started on the auth graph. The stack is
                        // deliberately not saved and restored: restoring
                        // would bring back the screens stacked above a tab
                        // (a profile opened from the Friends search, your
                        // own profile from a followers list), so tapping
                        // Friends could reopen a profile instead of the
                        // feed and leave the user with no way back.
                        popUpTo(Routes.MAP)
                        launchSingleTop = true
                    }
                }
            }
        }
    ) { innerPadding ->
        NavHost(
            navController = navController,
            startDestination = startDestination,
            modifier = Modifier
                .padding(innerPadding)
                .consumeWindowInsets(innerPadding)
        ) {
            composable(Routes.ONBOARDING) {
                // Leaving the tour replaces it with the auth graph, so
                // Back from Login closes the app instead of reopening it.
                fun leaveTour(openRegister: Boolean) {
                    onOnboardingSeen()
                    navController.navigate(Routes.AUTH) {
                        popUpTo(Routes.ONBOARDING) { inclusive = true }
                    }
                    // Register always has Login below it on the stack.
                    if (openRegister) navController.navigate(Routes.REGISTER)
                }
                OnboardingScreen(
                    isReplay = false,
                    onLogin = { leaveTour(openRegister = false) },
                    onCreateAccount = { leaveTour(openRegister = true) },
                    onClose = { leaveTour(openRegister = false) },
                    notificationsEnabled = rememberNotificationsEnabled(),
                    onEnableNotifications = rememberNotificationEnabler()
                )
            }

            composable(Routes.TOUR) {
                OnboardingScreen(
                    isReplay = true,
                    onLogin = {},
                    onCreateAccount = {},
                    onClose = { navController.popBackStack() },
                    notificationsEnabled = rememberNotificationsEnabled(),
                    onEnableNotifications = rememberNotificationEnabler()
                )
            }

            navigation(startDestination = Routes.LOGIN, route = Routes.AUTH) {
                composable(Routes.LOGIN) {
                    LoginScreen(
                        onLogin = authViewModel::login,
                        isLoading = authState.isLoading,
                        error = authState.loginError,
                        onRegisterClick = {
                            authViewModel.clearError()
                            navController.navigate(Routes.REGISTER) {
                                popUpTo(Routes.LOGIN)
                                launchSingleTop = true
                            }
                        },
                        onForgotPassword = authViewModel::sendPasswordResetEmail
                    )
                }

                composable(Routes.REGISTER) {
                    RegisterScreen(
                        onRegister = authViewModel::register,
                        isLoading = authState.isLoading,
                        error = authState.registerError,
                        onLoginClick = {
                            authViewModel.clearError()
                            // Login is always below Register on the stack.
                            navController.popBackStack(Routes.LOGIN, inclusive = false)
                        }
                    )
                }
            }

            composable(Routes.EXPLORE) {
                // The feed is paginated and the search runs on the server:
                // the results live in the state, not computed per frame.
                val searching = state.query.isNotBlank()
                ExploreScreen(
                    query = state.query,
                    onQueryChange = viewModel::onSearchQuery,
                    people = state.peopleResults,
                    trips = if (searching) state.tripResults else state.feed,
                    users = state.users,
                    currentUserId = state.currentUserId,
                    onUserClick = { userId ->
                        navController.navigateToProfile(userId, state.currentUserId)
                    },
                    onTripClick = { tripId ->
                        navController.navigateSingle(Routes.trip(tripId))
                    },
                    onTripLikeClick = { tripId ->
                        viewModel.toggleLike(tripId)
                    },
                    searchLoading = state.searchLoading,
                    feedLoading = state.feedLoading || state.isLoading,
                    feedEnd = state.feedEnd,
                    feedPageError = state.feedPageError,
                    onLoadMoreFeed = viewModel::loadMoreFeed
                )
            }

            composable(Routes.MAP) {
                // Only the logged-in user's own trips are drawn on the map;
                // they are fetched on demand (up to a cap, see ensureMyTrips).
                LaunchedEffect(Unit) { viewModel.ensureMyTrips() }
                val myTrips = viewModel.tripsOf(state.currentUserId)
                // Only shown while logged in, when the retained map exists.
                if (mainMap != null) MapScreen(
                    retainedMap = mainMap,
                    trips = myTrips,
                    selection = state.mapSelection,
                    onPinClick = viewModel::onPinClick,
                    onMapClick = viewModel::clearMapSelection,
                    onMapLongPress = viewModel::onMapLongPress,
                    onBackToTrip = viewModel::selectTripOnMap,
                    onOpenTrip = { tripId ->
                        navController.navigateSingle(Routes.trip(tripId))
                    },
                    onAddEntry = { tripId, lat, lon, name ->
                        navController.navigate(Routes.add(tripId, lat, lon, name))
                    },
                    lookUpPlaceName = viewModel::lookUpPlaceName,
                    showNoTripsHint = state.myTripsLoaded && myTrips.isEmpty()
                )
            }

            composable(
                route = Routes.ADD,
                arguments = listOf("tripId", "lat", "lon", "name").map { name ->
                    navArgument(name) {
                        type = NavType.StringType
                        nullable = true
                        defaultValue = null
                    }
                }
            ) { entry ->
                // Add Trip / Entry menu. Saving goes back to the map, where
                // the new pin is selected.
                LaunchedEffect(Unit) { viewModel.ensureMyTrips() }
                val args = entry.arguments
                AddEntryScreen(
                    trips = viewModel.tripsOf(state.currentUserId),
                    initialTripId = args?.getString("tripId"),
                    initialLatitude = args?.getString("lat")?.toDoubleOrNull(),
                    initialLongitude = args?.getString("lon")?.toDoubleOrNull(),
                    initialPlaceName = args?.getString("name"),
                    lookUpPlaceName = viewModel::lookUpPlaceName,
                    searchPlaces = viewModel::searchPlaces,
                    onBack = { navController.popBackStack() },
                    onCreateTrip = { name, color, place ->
                        viewModel.createTrip(name, color, place)
                        navController.popBackStack()
                    },
                    onAddToTrip = { tripId, place ->
                        viewModel.addPlaceToTrip(tripId, place)
                        navController.popBackStack()
                    }
                )
            }

            composable(Routes.PROFILE) {
                // Reading state.users here subscribes this destination to the
                // StateFlow, so the screen refreshes whenever it changes.
                val meId = state.currentUserId
                // The profile document and its trips are fetched on demand
                // (nothing downloads whole collections anymore).
                LaunchedEffect(meId) { viewModel.ensureProfile(meId) }
                val me = state.users.find { it.id == state.currentUserId }
                // While loading, after a failed load, or if the user document
                // is gone: a state instead of a blank page.
                when {
                    state.isLoading -> LoadingState()
                    state.loadError -> ErrorState(
                        title = stringResource(R.string.error_data_title),
                        message = stringResource(R.string.error_data_message),
                        icon = Icons.Outlined.CloudOff,
                        onRetry = viewModel::load
                    )
                    me == null && meId in state.loadingIds -> LoadingState()
                    me == null && meId in state.failedIds -> ErrorState(
                        title = stringResource(R.string.error_own_profile_title),
                        message = stringResource(R.string.error_own_profile_message),
                        icon = Icons.Outlined.CloudOff,
                        onRetry = { viewModel.ensureProfile(meId) }
                    )
                    me == null -> ErrorState(
                        title = stringResource(R.string.error_own_profile_missing_title),
                        message = stringResource(R.string.error_own_profile_missing_message),
                        onRetry = viewModel::load
                    )
                    else -> ProfileScreen(
                        user = me,
                        trips = viewModel.tripsOf(me.id),
                        postCount = state.postCounts[me.id] ?: viewModel.tripsOf(me.id).size,
                        tripsLoading = state.profileTripsLoading,
                        tripsEnd = state.profileTripsEnd,
                        tripsError = state.profileTripsError,
                        onLoadMoreTrips = viewModel::loadMoreProfileTrips,
                        followers = viewModel.usersByIds(me.followerIds),
                        following = viewModel.usersByIds(me.followingIds),
                        isOwnProfile = true,
                        isFollowing = false,
                        isContentLocked = false,
                        onBack = { navController.popBackStack() },
                        onUserClick = { userId ->
                            navController.navigateToProfile(userId, state.currentUserId)
                        },
                        onTripClick = { tripId ->
                            navController.navigateSingle(Routes.trip(tripId))
                        },
                        onEditTripClick = { tripId ->
                            navController.navigate(Routes.tripEdit(tripId))
                        },
                        onSettingsClick = { navController.navigate(Routes.SETTINGS) },
                        pendingRequests = viewModel.pendingRequestsForMe(),
                        onAcceptRequest = viewModel::acceptFollowRequest,
                        onDeclineRequest = viewModel::declineFollowRequest,
                        showRequestsOnOpen = showRequestsOnOpen,
                        onRequestsShown = { showRequestsOnOpen = false },
                        unreadActivity = viewModel.unreadActivityCount(),
                        onActivityClick = { navController.navigateSingle(Routes.ACTIVITY) }
                    )
                }
            }

            composable(Routes.USER) { entry ->
                val userId = entry.arguments?.getString("userId") ?: state.currentUserId
                // On-demand fetch of the profile document (and its content
                // only when it is visible), so the route also works for a
                // profile that was never loaded anywhere else.
                LaunchedEffect(userId) { viewModel.ensureProfile(userId) }
                // Derived from the collected state on purpose: this is what
                // makes Follow / Unfollow and the private lock re-compose.
                val user = state.users.find { it.id == userId }
                // The shared profile route can also be reached from an old
                // back stack or a direct user/{id} link. Never show the
                // visitor version (with its inert Follow button) for yourself.
                LaunchedEffect(user?.id, state.currentUserId) {
                    if (user != null && user.id == state.currentUserId) {
                        navController.navigateToProfile(user.id, state.currentUserId)
                    }
                }
                when {
                    state.isLoading -> LoadingState()
                    state.loadError -> ErrorState(
                        title = stringResource(R.string.error_data_title),
                        message = stringResource(R.string.error_data_message),
                        icon = Icons.Outlined.CloudOff,
                        onRetry = viewModel::load,
                        onBack = { navController.popBackStack() }
                    )
                    user == null && userId in state.loadingIds -> LoadingState()
                    user == null && userId in state.failedIds -> ErrorState(
                        title = stringResource(R.string.error_profile_title),
                        message = stringResource(R.string.error_profile_message),
                        icon = Icons.Outlined.CloudOff,
                        onRetry = { viewModel.ensureProfile(userId) },
                        onBack = { navController.popBackStack() }
                    )
                    user == null -> ErrorState(
                        title = stringResource(R.string.error_own_profile_missing_title),
                        message = stringResource(R.string.error_profile_missing_message),
                        onBack = { navController.popBackStack() }
                    )
                    user.id == state.currentUserId -> LoadingState()
                    else -> ProfileScreen(
                        user = user,
                        trips = viewModel.tripsOf(user.id),
                        postCount = state.postCounts[user.id] ?: viewModel.tripsOf(user.id).size,
                        tripsLoading = state.profileTripsLoading,
                        tripsEnd = state.profileTripsEnd,
                        tripsError = state.profileTripsError,
                        onLoadMoreTrips = viewModel::loadMoreProfileTrips,
                        followers = viewModel.usersByIds(user.followerIds),
                        following = viewModel.usersByIds(user.followingIds),
                        isOwnProfile = false,
                        isFollowing = viewModel.isFollowing(user.id),
                        isContentLocked = !viewModel.canSeeProfileContent(user.id),
                        isRequestPending = viewModel.hasPendingRequest(user.id),
                        onBack = { navController.popBackStack() },
                        onUserClick = { otherId ->
                            // Tapping the owner of this screen is a no-op;
                            // your own id reuses the Profile tab.
                            if (otherId != user.id) {
                                navController.navigateToProfile(otherId, state.currentUserId)
                            }
                        },
                        onTripClick = { tripId ->
                            navController.navigateSingle(Routes.trip(tripId))
                        },
                        onToggleFollow = { viewModel.toggleFollow(user.id) },
                        onSettingsClick = { navController.navigate(Routes.SETTINGS) },
                        onCancelRequest = { viewModel.cancelFollowRequest(user.id) }
                    )
                }
            }

            composable(Routes.TRIP) { entry ->
                val tripId = entry.arguments?.getString("tripId")
                // The trip document (and its author) is fetched on demand,
                // so this route no longer needs the whole trips collection.
                LaunchedEffect(tripId) { viewModel.ensureTrip(tripId ?: "") }
                val trip = state.trips.find { it.id == tripId }
                when {
                    state.isLoading -> LoadingState()
                    state.loadError -> ErrorState(
                        title = stringResource(R.string.error_data_title),
                        message = stringResource(R.string.error_data_message),
                        icon = Icons.Outlined.CloudOff,
                        onRetry = viewModel::load,
                        onBack = { navController.popBackStack() }
                    )
                    trip == null && tripId != null && tripId in state.loadingIds -> LoadingState()
                    trip == null && tripId != null && tripId in state.failedIds -> ErrorState(
                        title = stringResource(R.string.error_trip_title),
                        message = stringResource(R.string.error_trip_message),
                        icon = Icons.Outlined.CloudOff,
                        onRetry = { viewModel.ensureTrip(tripId) },
                        onBack = { navController.popBackStack() }
                    )
                    trip == null -> ErrorState(
                        title = stringResource(R.string.error_trip_missing_title),
                        message = stringResource(R.string.error_trip_missing_message),
                        onBack = { navController.popBackStack() }
                    )
                    // The author turned their profile private (or stopped
                    // following you) while the trip was open: the feed
                    // already filters these trips, so the detail checks
                    // the rule again on every recomposition.
                    !viewModel.canSeeProfileContent(trip.authorId) -> ErrorState(
                        title = stringResource(R.string.error_trip_private_title),
                        message = stringResource(R.string.error_trip_private_message),
                        icon = Icons.Outlined.Lock,
                        onBack = { navController.popBackStack() }
                    )
                    else -> TripDetailScreen(
                        trip = trip,
                        author = viewModel.userById(trip.authorId),
                        currentUserId = state.currentUserId,
                        isLiked = viewModel.hasLiked(trip),
                        onLikeClick = { viewModel.toggleLike(trip.id) },
                        onEditClick = {
                            navController.navigate(Routes.tripEdit(trip.id))
                        },
                        onBack = { navController.popBackStack() },
                        onAuthorClick = {
                            navController.navigateToProfile(trip.authorId, state.currentUserId)
                        }
                    )
                }
            }

            composable(Routes.TRIP_EDIT) { entry ->
                // Editor of a trip: reached from the pencil icon next to
                // each trip of your own profile or in the trip detail.
                val tripId = entry.arguments?.getString("tripId")
                LaunchedEffect(tripId) { viewModel.ensureTrip(tripId ?: "") }
                val trip = state.trips.find { it.id == tripId }
                when {
                    state.isLoading -> LoadingState()
                    state.loadError -> ErrorState(
                        title = stringResource(R.string.error_data_title),
                        message = stringResource(R.string.error_data_message),
                        icon = Icons.Outlined.CloudOff,
                        onRetry = viewModel::load,
                        onBack = { navController.popBackStack() }
                    )
                    trip == null && tripId != null && tripId in state.loadingIds -> LoadingState()
                    trip == null && tripId != null && tripId in state.failedIds -> ErrorState(
                        title = stringResource(R.string.error_trip_title),
                        message = stringResource(R.string.error_trip_message),
                        icon = Icons.Outlined.CloudOff,
                        onRetry = { viewModel.ensureTrip(tripId) },
                        onBack = { navController.popBackStack() }
                    )
                    trip == null -> ErrorState(
                        title = stringResource(R.string.error_trip_missing_title),
                        message = stringResource(R.string.error_trip_missing_message),
                        onBack = { navController.popBackStack() }
                    )
                    else -> EditTripScreen(
                        trip = trip,
                        onBack = { navController.popBackStack() },
                        onSave = { name, places ->
                            viewModel.updateTrip(trip.id, name, places)
                            navController.popBackStack()
                        },
                        onDelete = {
                            viewModel.deleteTrip(trip.id)
                            navController.popBackStack()
                            // Opened from the detail of this trip: that
                            // screen would now show "Trip not found", so
                            // leave it as well.
                            val previous = navController.currentBackStackEntry
                            if (previous?.destination?.route == Routes.TRIP &&
                                previous.arguments?.getString("tripId") == trip.id
                            ) {
                                navController.popBackStack()
                            }
                        }
                    )
                }
            }

            composable(Routes.ACTIVITY) {
                // Reading state here subscribes this destination to the StateFlow.
                val me = state.users.find { it.id == state.currentUserId }
                ActivityScreen(
                    groups = viewModel.activityGroups(),
                    avatarOf = { userId -> state.users.find { it.id == userId }?.avatarUrl },
                    pendingRequestIds = me?.pendingFollowerRequestIds.orEmpty().toSet(),
                    onBack = { navController.popBackStack() },
                    onTripClick = { tripId -> navController.navigateSingle(Routes.trip(tripId)) },
                    onUserClick = { userId -> navController.navigateToProfile(userId, state.currentUserId) },
                    onAcceptRequest = viewModel::acceptFollowRequest,
                    onDeclineRequest = viewModel::declineFollowRequest,
                    onMarkRead = viewModel::markActivityRead,
                    onMarkAllRead = viewModel::markAllActivityRead
                )
            }

            composable(Routes.SETTINGS) {
                // Read from the collected state (not uiState.value) so the
                // private/public switch recomposes as soon as it is tapped.
                val meId = state.currentUserId
                LaunchedEffect(meId) { viewModel.ensureProfile(meId) }
                val me = state.users.find { it.id == state.currentUserId }
                val scope = rememberCoroutineScope()
                when {
                    state.isLoading -> LoadingState()
                    state.loadError -> ErrorState(
                        title = stringResource(R.string.error_data_title),
                        message = stringResource(R.string.error_data_message),
                        icon = Icons.Outlined.CloudOff,
                        onRetry = viewModel::load,
                        onBack = { navController.popBackStack() }
                    )
                    me == null && meId in state.loadingIds -> LoadingState()
                    me == null && meId in state.failedIds -> ErrorState(
                        title = stringResource(R.string.error_own_profile_title),
                        message = stringResource(R.string.error_own_profile_message),
                        icon = Icons.Outlined.CloudOff,
                        onRetry = { viewModel.ensureProfile(meId) },
                        onBack = { navController.popBackStack() }
                    )
                    me == null -> ErrorState(
                        title = stringResource(R.string.error_own_profile_missing_title),
                        message = stringResource(R.string.error_own_profile_missing_message),
                        onRetry = viewModel::load,
                        onBack = { navController.popBackStack() }
                    )
                    else -> {
                        CompositionLocalProvider(LocalAppLanguage provides language) {
                            SettingsScreen(
                            user = me,
                            onBack = { navController.popBackStack() },
                            onUpdateProfile = viewModel::updateProfile,
                            onChangePassword = authViewModel::changePassword,
                            onSetPrivate = viewModel::setProfilePrivate,
                            onPickPhoto = { uri -> scope.launch { viewModel.setProfilePhoto(uri) } },
                            onRemovePhoto = viewModel::removeProfilePhoto,
                            notificationPrefs = state.notificationPrefs,
                            onNotificationPrefsChange = viewModel::setNotificationPrefs,
                            onShowTour = { navController.navigateSingle(Routes.TOUR) },
                            language = language,
                            onLanguageChange = onLanguageChange,
                            accountDeletion = state.accountDeletion,
                            onDeleteAccount = viewModel::deleteAccount,
                            onDeleteAccountDialogClosed = viewModel::clearAccountDeletionError,
                            onLogout = {
                                // The LaunchedEffect above sees isLoggedIn turn
                                // false and clears the whole back stack (incl.
                                // saved tab states) on its own, so Back cannot
                                // return into the app. A removal still waiting
                                // for its undo snackbar is written while the
                                // session is still signed in.
                                viewModel.commitPendingRemoval()
                                authViewModel.logout()
                            }
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PamnBottomBar(
    selectedRoute: String?,
    profileUsername: String?,
    profilePhotoUrl: String?,
    language: AppLanguage,
    onNavigate: (String) -> Unit
) {
    key(language) {
        NavigationBar(containerColor = MaterialTheme.colorScheme.surface) {
            bottomTabs.forEach { tab ->
                NavigationBarItem(
                    selected = selectedRoute == tab.route,
                    onClick = { onNavigate(tab.route) },
                    icon = {
                        // The Profile tab shows your circular photo instead of
                        // the generic person icon; the Avatar falls
                        // back to your initial while the photo loads or when
                        // there is none yet.
                        if (tab.route == Routes.PROFILE && profileUsername != null) {
                            Avatar(
                                username = profileUsername,
                                size = 24.dp,
                                photoUrl = profilePhotoUrl
                            )
                        } else {
                            Icon(
                                imageVector = tab.icon,
                                contentDescription = stringResource(tab.contentDescription)
                            )
                        }
                    },
                    label = { Text(stringResource(tab.label)) },
                    colors = NavigationBarItemDefaults.colors(
                        selectedIconColor = MaterialTheme.colorScheme.primary,
                        selectedTextColor = MaterialTheme.colorScheme.primary,
                        indicatorColor = MaterialTheme.colorScheme.primaryContainer,
                        unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                        unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                )
            }
        }
    }
}
