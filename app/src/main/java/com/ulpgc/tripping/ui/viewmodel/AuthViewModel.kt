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
 * [AuthUiState.isLoggedIn] also follows the session itself:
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

    /**
     * True while [AuthRepository.register] is running, from the moment the
     * form sends it until the answer arrives. Guards the listener above
     * against the early session of Firebase Auth described there.
     */
    private var signingUp = false

    /**
     * Set by the listener when it ignored the early session of a sign-up
     * in progress: the sign-up publishes that session itself when it
     * finishes, and is then also the one that stores the push token. If
     * the listener instead processes the event *after* the sign-up ended
     * (both orders happen), it publishes and stores as usual and this
     * stays false — the token of the new account is stored exactly once.
     */
    private var ignoredSignUpSession = false

    init {
        // Every state of the Firebase session reaches the UI, including
        // one that appears or disappears after startup. Every session also
        // stores this device's push token, which may have changed meanwhile.
        viewModelScope.launch {
            repository.observeSignedIn().collect { signedIn ->
                // A sign-up in progress: Firebase Auth signs in as soon as
                // the account exists, but register() writes the profile
                // after that. Publishing the session now would navigate to
                // the main graph before the profile exists and make the
                // healing of "interrupted" registrations race the
                // registration itself (issue #40: a second username claim
                // built from the e-mail local part). The sign-up publishes
                // the session itself through [send] when it finishes.
                if (signedIn && signingUp) {
                    ignoredSignUpSession = true
                    return@collect
                }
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
        if (errors.isValid) send(
            request = { repository.register(fullName.trim(), name, mail, password) },
            signUp = true,
            store = { copy(registerError = it) }
        )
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
        // user can already see is wrong. Same minimum as at registration.
        if (newPassword.length < MIN_PASSWORD_LENGTH) return PasswordChangeError.TOO_SHORT
        if (newPassword != confirm) return PasswordChangeError.MISMATCH
        return repository.updatePassword(current, newPassword)
    }

    /** Hides the errors of both forms (e.g. when switching screens). */
    fun clearError() = _uiState.update { it.copy(loginError = null, registerError = null) }

    /**
     * Runs a sign in / sign up request, ignoring taps while one is running.
     * [store] writes the answer into the field of the form that sent it, so
     * the rejection of one form can never reach the other screen.
     *
     * [signUp] marks the request as a registration: while it runs, the
     * auth-state listener ignores the early session of Firebase Auth (see
     * [signingUp]), and the session is published here instead, only after
     * `register()` returned — i.e. after the profile document really
     * reached Firestore. When the listener was the one that ignored that
     * session, this also stores the push token of the new account, which
     * the ignored event would have stored.
     */
    private fun send(
        request: suspend () -> AuthError?,
        signUp: Boolean = false,
        store: AuthUiState.(AuthError?) -> AuthUiState
    ) {
        if (_uiState.value.isLoading) return
        _uiState.update { it.copy(isLoading = true).store(null) }
        if (signUp) signingUp = true
        viewModelScope.launch {
            val error = request()
            // The sign-up is over; from here on the session is real.
            signingUp = false
            _uiState.update {
                it.copy(isLoading = false, isLoggedIn = error == null).store(error)
            }
            if (signUp && error == null && ignoredSignUpSession) deviceTokens.register()
            ignoredSignUpSession = false
        }
    }

    companion object {
        // Minimum password length, at registration and when changing it in
        // Settings (Firebase Auth itself only enforces 6).
        const val MIN_PASSWORD_LENGTH = 8

        // Simple shape check (something@something.tld); Firebase Auth
        // does the real validation.
        private val EMAIL_PATTERN = Regex("^[^\\s@]+@[^\\s@]+\\.[^\\s@]+$")
    }
}
