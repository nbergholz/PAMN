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

/** Why a sign in / sign up was rejected by Firebase. */
enum class AuthError { WRONG_CREDENTIALS, EMAIL_TAKEN, USERNAME_TAKEN, NETWORK, UNKNOWN }

/**
 * State exposed by [com.ulpgc.tripping.ui.viewmodel.AuthViewModel].
 *
 * @param isLoggedIn whether a user is signed in. It follows the Firebase
 * session itself: true on app start after a previous login even when
 * Firebase restores that session a moment later (point 23), and false
 * again when the session disappears, e.g. a sign-out on another device.
 * @param isLoading whether a sign in / sign up request is running.
 * @param loginError why the last sign in was rejected by Firebase, null if
 * it was not.
 * @param registerError why the last sign up was rejected by Firebase, null
 * if it was not. Each form keeps its own error: a rejection of Register can
 * then never show up on Login when the user goes back (point 28).
 */
data class AuthUiState(
    val isLoggedIn: Boolean = false,
    val isLoading: Boolean = false,
    val loginError: AuthError? = null,
    val registerError: AuthError? = null
)
