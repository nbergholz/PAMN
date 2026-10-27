package com.example.pamn.ui.viewmodel

import androidx.lifecycle.ViewModel
import com.example.pamn.data.SampleData
import com.example.pamn.data.model.AppUiState
import com.example.pamn.data.model.Trip
import com.example.pamn.data.model.User
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/**
 * ViewModel shared by the Explore and Profile screens (MVVM).
 *
 * It holds the whole UI state in a single [StateFlow] and exposes
 * intent-style actions so the composables stay stateless and previewable.
 */
class AppViewModel : ViewModel() {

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
     * Users whose username *starts with* [query], ignoring case.
     * Runs on every keystroke, so the results update reactively while typing.
     */
    fun searchUsers(query: String): List<User> {
        val q = query.trim()
        if (q.isEmpty()) return emptyList()
        return _uiState.value.users.filter { it.username.startsWith(q, ignoreCase = true) }
    }

    /** Trips whose title, place or author's username starts with [query]. */
    fun searchTrips(query: String): List<Trip> {
        val q = query.trim()
        if (q.isEmpty()) return _uiState.value.trips
        return _uiState.value.trips.filter { trip ->
            trip.name.startsWith(q, ignoreCase = true) ||
                trip.place.startsWith(q, ignoreCase = true) ||
                usernameOf(trip.authorId).startsWith(q, ignoreCase = true)
        }
    }

    // --- Settings ---

    /** Explicit dark-mode choice from the Settings dialog. */
    fun setDarkTheme(enabled: Boolean) = _uiState.update { it.copy(darkTheme = enabled) }

    // --- Follow / unfollow ---

    fun isFollowing(targetId: String): Boolean {
        val me = currentUser() ?: return false
        return me.followingIds.contains(targetId)
    }

    fun toggleFollow(targetId: String) {
        val state = _uiState.value
        if (targetId == state.currentUserId) return
        val me = state.users.find { it.id == state.currentUserId } ?: return
        val target = state.users.find { it.id == targetId } ?: return

        val nowFollowing = !me.followingIds.contains(targetId)
        val updatedMe = if (nowFollowing) {
            me.copy(followingIds = me.followingIds + targetId)
        } else {
            me.copy(followingIds = me.followingIds - targetId)
        }
        val updatedTarget = if (nowFollowing) {
            target.copy(followerIds = target.followerIds + state.currentUserId)
        } else {
            target.copy(followerIds = target.followerIds - state.currentUserId)
        }

        _uiState.update { s ->
            s.copy(
                users = s.users.map { user ->
                    when (user.id) {
                        state.currentUserId -> updatedMe
                        targetId -> updatedTarget
                        else -> user
                    }
                }
            )
        }
    }
}
