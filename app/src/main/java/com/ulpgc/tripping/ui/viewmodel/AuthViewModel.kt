package com.ulpgc.tripping.ui.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ulpgc.tripping.data.model.AuthError
import com.ulpgc.tripping.data.model.AuthFieldError
import com.ulpgc.tripping.data.model.AuthUiState
import com.ulpgc.tripping.data.model.LoginErrors
import com.ulpgc.tripping.data.model.PasswordChangeError
import com.ulpgc.tripping.data.model.RegisterErrors
import com.ulpgc.tripping.data.remote.AuthRepository
import com.ulpgc.tripping.data.remote.DeviceTokens
import com.ulpgc.tripping.data.remote.FirebaseAuthRepository
import com.ulpgc.tripping.data.remote.FirebaseDeviceTokens
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * ViewModel of the Login and Register screens (MVVM).
 *
 * The forms are validated on the client side first; only valid forms are
 * sent to [repository] (Firebase Auth + Firestore). Its answer arrives
 * later through [uiState]: [AuthUiState.isLoggedIn] or the error of the
 * form that sent the request ([AuthUiState.loginError] /
 * [AuthUiState.registerError]).
 *
 * [AuthUiState.isLoggedIn] also follows the session itself (point 23):
 * Firebase restores a persisted session asynchronously after process
 * start, so deciding it once at construction could leave the app on
 * Login although there is a session, and a session dropped elsewhere
 * (sign-out on another device) must log the UI out as well.
 */
class AuthViewModel(
    private val repository: AuthRepository = FirebaseAuthRepository(),
    private val deviceTokens: DeviceTokens = FirebaseDeviceTokens()
) : ViewModel() {

    private val _uiState = MutableStateFlow(AuthUiState(isLoggedIn = repository.isSignedIn))
    val uiState: StateFlow<AuthUiState> = _uiState.asStateFlow()

    init {
        // Every state of the Firebase session reaches the UI, including
        // one that appears or disappears after startup. Every session also
        // stores this device's push token, which may have changed meanwhile.
        viewModelScope.launch {
            repository.observeSignedIn().collect { signedIn ->
                _uiState.update { it.copy(isLoggedIn = signedIn) }
                if (signedIn) deviceTokens.register()
            }
        }
    }

    /** Validates the Login form and, when valid, signs the user in. */
    fun login(identifier: String, password: String): LoginErrors {
        val errors = LoginErrors(
            identifier = if (identifier.isBlank()) AuthFieldError.REQUIRED else null,
            password = if (password.isEmpty()) AuthFieldError.REQUIRED else null
        )
        if (errors.isValid) send({ repository.signIn(identifier.trim(), password) }) {
            copy(loginError = it)
        }
        return errors
    }

    /** Validates the Register form and, when valid, signs the new user in. */
    fun register(
        fullName: String,
        username: String,
        email: String,
        password: String,
        repeatPassword: String
    ): RegisterErrors {
        val mail = email.trim()
        val name = username.trim()
        val errors = RegisterErrors(
            fullName = if (fullName.isBlank()) AuthFieldError.REQUIRED else null,
            username = when {
                name.isEmpty() -> AuthFieldError.REQUIRED
                name.any { it.isWhitespace() } -> AuthFieldError.USERNAME_HAS_SPACES
                else -> null
            },
            email = when {
                mail.isEmpty() -> AuthFieldError.REQUIRED
                !EMAIL_PATTERN.matches(mail) -> AuthFieldError.INVALID_EMAIL
                else -> null
            },
            password = when {
                password.isEmpty() -> AuthFieldError.REQUIRED
                password.length < MIN_PASSWORD_LENGTH -> AuthFieldError.PASSWORD_TOO_SHORT
                else -> null
            },
            repeatPassword = when {
                repeatPassword.isEmpty() -> AuthFieldError.REQUIRED
                repeatPassword != password -> AuthFieldError.PASSWORD_MISMATCH
                else -> null
            }
        )
        if (errors.isValid) send({ repository.register(fullName.trim(), name, mail, password) }) {
            copy(registerError = it)
        }
        return errors
    }

    /** Signs the user out (Settings → Log out); the device stops receiving their pushes. */
    fun logout() {
        deviceTokens.unregister()
        repository.signOut()
        _uiState.update { it.copy(isLoggedIn = false) }
    }

    /**
     * Sends the password reset e-mail of the given identifier (e-mail or
     * username); null when Firebase accepted it.
     */
    suspend fun sendPasswordResetEmail(identifier: String): AuthError? =
        repository.sendPasswordResetEmail(identifier.trim())

    /**
     * Validates the change-password form of Settings and, when valid,
     * really changes the password of the signed-in account through
     * Firebase Auth (re-authenticate + updatePassword). Returns null on
     * success or the error to show.
     */
    suspend fun changePassword(
        current: String,
        newPassword: String,
        confirm: String
    ): PasswordChangeError? {
        // Checked here first: no round trip to Firebase for a form the
        // user can already see is wrong (Firebase enforces 6 too).
        if (newPassword.length < MIN_CHANGED_PASSWORD_LENGTH) return PasswordChangeError.TOO_SHORT
        if (newPassword != confirm) return PasswordChangeError.MISMATCH
        return repository.updatePassword(current, newPassword)
    }

    /** Hides the errors of both forms (e.g. when switching screens). */
    fun clearError() = _uiState.update { it.copy(loginError = null, registerError = null) }

    /**
     * Runs a sign in / sign up request, ignoring taps while one is running.
     * [store] writes the answer into the field of the form that sent it, so
     * the rejection of one form can never reach the other screen (point 28).
     */
    private fun send(
        request: suspend () -> AuthError?,
        store: AuthUiState.(AuthError?) -> AuthUiState
    ) {
        if (_uiState.value.isLoading) return
        _uiState.update { it.copy(isLoading = true).store(null) }
        viewModelScope.launch {
            val error = request()
            _uiState.update {
                it.copy(isLoading = false, isLoggedIn = error == null).store(error)
            }
        }
    }

    companion object {
        const val MIN_PASSWORD_LENGTH = 8

        // Minimum length of a new password: the same one Firebase Auth
        // enforces, and the number Settings shows in its error message.
        const val MIN_CHANGED_PASSWORD_LENGTH = 6

        // Simple shape check (something@something.tld); Firebase Auth
        // does the real validation.
        private val EMAIL_PATTERN = Regex("^[^\\s@]+@[^\\s@]+\\.[^\\s@]+$")
    }
}
