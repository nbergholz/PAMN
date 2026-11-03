package com.ulpgc.tripping.ui.viewmodel

import androidx.lifecycle.ViewModel
import com.ulpgc.tripping.data.model.AuthFieldError
import com.ulpgc.tripping.data.model.AuthUiState
import com.ulpgc.tripping.data.model.LoginErrors
import com.ulpgc.tripping.data.model.RegisterErrors
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/**
 * ViewModel of the Login and Register screens (MVVM).
 *
 * For now it only validates the forms on the client side and flips
 * [AuthUiState.isLoggedIn]. Firebase Auth (sign in, account creation,
 * unique username check, password reset) plugs in here later.
 */
class AuthViewModel : ViewModel() {

    private val _uiState = MutableStateFlow(AuthUiState())
    val uiState: StateFlow<AuthUiState> = _uiState.asStateFlow()

    /** Validates the Login form and, when valid, signs the user in. */
    fun login(identifier: String, password: String): LoginErrors {
        val errors = LoginErrors(
            identifier = if (identifier.isBlank()) AuthFieldError.REQUIRED else null,
            password = if (password.isEmpty()) AuthFieldError.REQUIRED else null
        )
        if (errors.isValid) _uiState.update { it.copy(isLoggedIn = true) }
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
        if (errors.isValid) _uiState.update { it.copy(isLoggedIn = true) }
        return errors
    }

    /** Signs the user out (Settings → Log out). */
    fun logout() = _uiState.update { it.copy(isLoggedIn = false) }

    companion object {
        const val MIN_PASSWORD_LENGTH = 8

        // Simple shape check (something@something.tld); Firebase Auth
        // does the real validation once it is connected.
        private val EMAIL_PATTERN = Regex("^[^\\s@]+@[^\\s@]+\\.[^\\s@]+$")
    }
}
