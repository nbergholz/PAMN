package com.example.pamn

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
import com.example.pamn.ui.viewmodel.AppViewModel

/** Navigation routes of the app. */
object Routes {
    const val EXPLORE = "explore"
    const val PROFILE = "profile"
    const val USER = "user/{userId}"

    fun user(userId: String) = "user/$userId"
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
 * scope (Friends/Explore and Profile) plus the detail route used to open
 * other people's profiles.
 */
@Composable
fun PamnApp(viewModel: AppViewModel = viewModel()) {
    val state by viewModel.uiState.collectAsState()
    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route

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
                        onBack = { navController.popBackStack() },
                        onUserClick = { userId ->
                            navController.navigate(Routes.user(userId))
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
                        onBack = { navController.popBackStack() },
                        onUserClick = { otherId ->
                            if (otherId != user.id) {
                                navController.navigate(Routes.user(otherId))
                            }
                        },
                        onToggleFollow = { viewModel.toggleFollow(user.id) }
                    )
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
            val selected = when (tab.route) {
                Routes.EXPLORE -> currentRoute == Routes.EXPLORE
                else -> currentRoute == Routes.PROFILE ||
                    currentRoute?.startsWith("user/") == true
            }
            NavigationBarItem(
                selected = selected,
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
