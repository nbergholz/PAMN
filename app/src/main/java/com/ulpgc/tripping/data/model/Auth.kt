package com.ulpgc.tripping.data.model

/** Possible problems with a single field of the Login / Register forms. */
enum class AuthFieldError { REQUIRED, INVALID_EMAIL, USERNAME_HAS_SPACES, PASSWORD_TOO_SHORT, PASSWORD_MISMATCH }

/** Field errors of the Login form; all null means the form is valid. */
data class LoginErrors(
    val identifier: AuthFieldError? = null,
    val password: AuthFieldError? = null
) {
    val isValid: Boolean get() = identifier == null && password == null
}

/** Field errors of the Register form; all null means the form is valid. */
data class RegisterErrors(
    val fullName: AuthFieldError? = null,
    val username: AuthFieldError? = null,
    val email: AuthFieldError? = null,
    val password: AuthFieldError? = null,
    val repeatPassword: AuthFieldError? = null
) {
    val isValid: Boolean
        get() = listOf(fullName, username, email, password, repeatPassword).all { it == null }
}

/**
 * State exposed by [com.ulpgc.tripping.ui.viewmodel.AuthViewModel].
 *
 * @param isLoggedIn whether a user is signed in. Kept in memory only until
 * Firebase Auth is connected, so the Login screen shows on every app start.
 */
data class AuthUiState(
    val isLoggedIn: Boolean = false
)
