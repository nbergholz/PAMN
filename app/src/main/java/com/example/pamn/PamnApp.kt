package com.example.pamn

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.Person
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.example.pamn.ui.screens.ExploreScreen
import com.example.pamn.ui.screens.ProfileScreen
import com.example.pamn.ui.screens.TripDetailScreen
import com.example.pamn.ui.theme.PAMNTheme
import com.example.pamn.ui.viewmodel.AppViewModel

/** Navigation routes of the app. */
object Routes {
    const val EXPLORE = "explore"
    const val PROFILE = "profile"
    const val USER = "user/{userId}"
    const val TRIP = "trip/{tripId}"

    fun user(userId: String) = "user/$userId"
    fun trip(tripId: String) = "trip/$tripId"
}

private data class BottomTab(
    val route: String,
    val label: String,
    val icon: ImageVector,
    val contentDescription: String
)

private val bottomTabs = listOf(
    BottomTab(Routes.EXPLORE, "Friends", Icons.Filled.Groups, "Friends feed"),
    BottomTab(Routes.PROFILE, "Profile", Icons.Filled.Person, "My profile")
)

/**
 * Root of the UI: bottom navigation with the two tabs of the current
 * scope (Friends/Explore and Profile) plus the detail routes used to open
 * other people's profiles and the full content of a trip.
 *
 * It also applies the app theme, honouring the dark-mode choice made in
 * Settings ([AppViewModel.setDarkTheme]).
 */
@Composable
fun PamnApp(viewModel: AppViewModel = viewModel()) {
    val state by viewModel.uiState.collectAsState()
    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route

    PAMNTheme(darkTheme = state.darkTheme ?: isSystemInDarkTheme()) {
        Scaffold(
            containerColor = MaterialTheme.colorScheme.background,
            bottomBar = {
                PamnBottomBar(currentRoute = currentRoute) { route ->
                    navController.navigate(route) {
                        popUpTo(navController.graph.findStartDestination().id) {
                            saveState = true
                        }
                        launchSingleTop = true
                        restoreState = true
                    }
                }
            }
        ) { innerPadding ->
            NavHost(
                navController = navController,
                startDestination = Routes.EXPLORE,
                modifier = Modifier.padding(innerPadding)
            ) {
                composable(Routes.EXPLORE) {
                    ExploreScreen(
                        query = state.query,
                        onQueryChange = viewModel::onSearchQuery,
                        people = viewModel.searchUsers(state.query),
                        trips = viewModel.searchTrips(state.query),
                        users = state.users,
                        onUserClick = { userId ->
                            navController.navigate(Routes.user(userId))
                        },
                        onTripClick = { tripId ->
                            navController.navigate(Routes.trip(tripId))
                        }
                    )
                }

                composable(Routes.PROFILE) {
                    val me = viewModel.currentUser()
                    if (me != null) {
                        ProfileScreen(
                            user = me,
                            trips = viewModel.tripsOf(me.id),
                            followers = viewModel.usersByIds(me.followerIds),
                            following = viewModel.usersByIds(me.followingIds),
                            isOwnProfile = true,
                            isFollowing = false,
                            darkTheme = state.darkTheme,
                            onDarkThemeChange = viewModel::setDarkTheme,
                            onBack = { navController.popBackStack() },
                            onUserClick = { userId ->
                                navController.navigate(Routes.user(userId))
                            },
                            onTripClick = { tripId ->
                                navController.navigate(Routes.trip(tripId))
                            },
                            onToggleFollow = {}
                        )
                    }
                }

                composable(Routes.USER) { entry ->
                    val userId = entry.arguments?.getString("userId") ?: state.currentUserId
                    val user = viewModel.userById(userId)
                    if (user != null) {
                        ProfileScreen(
                            user = user,
                            trips = viewModel.tripsOf(user.id),
                            followers = viewModel.usersByIds(user.followerIds),
                            following = viewModel.usersByIds(user.followingIds),
                            isOwnProfile = false,
                            isFollowing = viewModel.isFollowing(user.id),
                            darkTheme = state.darkTheme,
                            onDarkThemeChange = viewModel::setDarkTheme,
                            onBack = { navController.popBackStack() },
                            onUserClick = { otherId ->
                                if (otherId != user.id) {
                                    navController.navigate(Routes.user(otherId))
                                }
                            },
                            onTripClick = { tripId ->
                                navController.navigate(Routes.trip(tripId))
                            },
                            onToggleFollow = { viewModel.toggleFollow(user.id) }
                        )
                    }
                }

                composable(Routes.TRIP) { entry ->
                    val tripId = entry.arguments?.getString("tripId")
                    val trip = tripId?.let { viewModel.tripById(it) }
                    if (trip != null) {
                        TripDetailScreen(
                            trip = trip,
                            author = viewModel.userById(trip.authorId),
                            onBack = { navController.popBackStack() },
                            onAuthorClick = {
                                if (trip.authorId != state.currentUserId) {
                                    navController.navigate(Routes.user(trip.authorId))
                                } else {
                                    navController.navigate(Routes.PROFILE)
                                }
                            }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun PamnBottomBar(
    currentRoute: String?,
    onNavigate: (String) -> Unit
) {
    NavigationBar(containerColor = MaterialTheme.colorScheme.surface) {
        bottomTabs.forEach { tab ->
            // Detail screens (a trip) keep no tab highlighted.
            val selectedRoute = when {
                currentRoute == Routes.EXPLORE -> Routes.EXPLORE
                currentRoute == Routes.PROFILE ||
                    currentRoute?.startsWith("user/") == true -> Routes.PROFILE
                else -> null
            }
            NavigationBarItem(
                selected = selectedRoute == tab.route,
                onClick = { onNavigate(tab.route) },
                icon = {
                    Icon(
                        imageVector = tab.icon,
                        contentDescription = tab.contentDescription
                    )
                },
                label = { Text(tab.label) },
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
