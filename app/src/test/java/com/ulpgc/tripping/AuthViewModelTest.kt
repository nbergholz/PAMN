package com.ulpgc.tripping

import com.ulpgc.tripping.data.model.AuthError
import com.ulpgc.tripping.data.model.AuthFieldError
import com.ulpgc.tripping.data.model.LoginErrors
import com.ulpgc.tripping.data.model.PasswordChangeError
import com.ulpgc.tripping.data.model.RegisterErrors
import com.ulpgc.tripping.data.remote.DeviceTokens
import com.ulpgc.tripping.ui.viewmodel.AuthViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** Unit tests for [AuthViewModel], the ViewModel of Login and Register. */
@OptIn(ExperimentalCoroutinesApi::class)
class AuthViewModelTest {

    /** Counts how often the push token of the device is stored and invalidated. */
    private class FakeDeviceTokens : DeviceTokens {
        var registered = 0
        var unregistered = 0

        override fun register() {
            registered++
        }

        override fun unregister() {
            unregistered++
        }
    }

    private lateinit var repository: FakeAuthRepository
    private lateinit var tokens: FakeDeviceTokens
    private lateinit var viewModel: AuthViewModel

    @Before
    fun setUp() {
        // viewModelScope runs on Main; Unconfined runs the fake calls at once.
        Dispatchers.setMain(UnconfinedTestDispatcher())
        repository = FakeAuthRepository()
        tokens = FakeDeviceTokens()
        viewModel = AuthViewModel(repository, tokens)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun `nobody is logged in on start`() {
        assertFalse(viewModel.uiState.value.isLoggedIn)
    }

    @Test
    fun `a remembered session starts logged in`() {
        repository.isSignedIn = true
        assertTrue(AuthViewModel(repository, tokens).uiState.value.isLoggedIn)
    }

    @Test
    fun `a session stores the push token and logging out invalidates it`() {
        assertEquals(0, tokens.registered)

        viewModel.login("test", "passwort")
        assertEquals(1, tokens.registered)

        viewModel.logout()
        assertEquals(1, tokens.unregistered)
    }

    @Test
    fun `a session restored after start logs the user in without asking for the password`() {
        // Firebase restores a persisted session asynchronously after
        // process start: it can arrive a moment after the ViewModel was
        // created, and the UI must follow it instead of
        // staying on Login with the state read only once at startup.
        assertFalse(viewModel.uiState.value.isLoggedIn)

        repository.isSignedIn = true // the auth-state listener fires

        assertTrue(viewModel.uiState.value.isLoggedIn)
    }

    @Test
    fun `losing the session while the app is open logs the user out`() {
        viewModel.login("nicolas", "secret")
        assertTrue(viewModel.uiState.value.isLoggedIn)

        // The session disappears without any local tap, e.g. a sign-out
        // from another device: the UI must log out on its own.
        repository.signOut()

        assertFalse(viewModel.uiState.value.isLoggedIn)
    }

    @Test
    fun `login with empty fields reports required and sends nothing`() {
        val errors = viewModel.login(" ", "")
        assertEquals(LoginErrors(AuthFieldError.REQUIRED, AuthFieldError.REQUIRED), errors)
        assertEquals(0, repository.signInCalls)
        assertFalse(viewModel.uiState.value.isLoggedIn)
    }

    @Test
    fun `login with filled fields logs in`() {
        assertTrue(viewModel.login("nicolas", "secret").isValid)
        val state = viewModel.uiState.value
        assertTrue(state.isLoggedIn)
        assertFalse(state.isLoading)
        assertNull(state.loginError)
        assertNull(state.registerError)
    }

    @Test
    fun `rejected login shows the error and stays logged out`() {
        repository.error = AuthError.WRONG_CREDENTIALS
        assertTrue(viewModel.login("nicolas", "wrong").isValid)
        val state = viewModel.uiState.value
        assertFalse(state.isLoggedIn)
        assertFalse(state.isLoading)
        assertEquals(AuthError.WRONG_CREDENTIALS, state.loginError)
        assertNull(state.registerError)
    }

    @Test
    fun `clearError hides the errors of both forms`() {
        repository.error = AuthError.NETWORK
        viewModel.login("nicolas", "secret")
        viewModel.clearError()
        val state = viewModel.uiState.value
        assertNull(state.loginError)
        assertNull(state.registerError)
    }

    @Test
    fun `register reports every invalid field`() {
        val errors = viewModel.register("", "my name", "no-mail", "short", "other")
        assertEquals(
            RegisterErrors(
                fullName = AuthFieldError.REQUIRED,
                username = AuthFieldError.USERNAME_HAS_SPACES,
                email = AuthFieldError.INVALID_EMAIL,
                password = AuthFieldError.PASSWORD_TOO_SHORT,
                repeatPassword = AuthFieldError.PASSWORD_MISMATCH
            ),
            errors
        )
        assertNull(repository.lastRegister)
        assertFalse(viewModel.uiState.value.isLoggedIn)
    }

    @Test
    fun `register with valid data sends trimmed values and logs in`() {
        val errors = viewModel.register(
            "Ana Pérez", " ana ", "ana@example.com ", "password1", "password1"
        )
        assertTrue(errors.isValid)
        assertEquals(listOf("Ana Pérez", "ana", "ana@example.com", "password1"), repository.lastRegister)
        assertTrue(viewModel.uiState.value.isLoggedIn)
    }

    @Test
    fun `a sign-up in progress does not log the UI in before its profile exists`() {
        // Issue #40: Firebase Auth signs in as soon as the account exists,
        // but register() writes the profile document after that, in the
        // same call. Publishing the session in between would navigate to
        // the main graph while the profile is still missing, so the
        // healing of "interrupted" registrations raced the registration
        // and left a second username claim built from the e-mail
        // ("lucia" for "lucia.travels"), which also logged in.
        var loggedInDuringRequest: Boolean? = null
        repository.duringRegister = {
            loggedInDuringRequest = viewModel.uiState.value.isLoggedIn
        }

        viewModel.register("Lucía Fernández", "lucia.travels", "lucia@example.com", "password1", "password1")

        // The auth-state event fired inside register(): it must be ignored...
        assertEquals(false, loggedInDuringRequest)
        // ...and the session appears once the sign-up really finished,
        // together with the push token of the new account (which only the
        // ignored listener event used to store).
        assertTrue(viewModel.uiState.value.isLoggedIn)
        assertFalse(viewModel.uiState.value.isLoading)
        assertEquals(1, tokens.registered)
    }

    @Test
    fun `a failed sign-up does not swallow a later session`() {
        // The sign-up guard must be released when the request answers, also
        // with an error: a session arriving afterwards (a retry, a restored
        // session) has to reach the UI again.
        repository.error = AuthError.NETWORK
        viewModel.register("Ana Pérez", "ana", "ana@example.com", "password1", "password1")
        assertEquals(AuthError.NETWORK, viewModel.uiState.value.registerError)
        assertFalse(viewModel.uiState.value.isLoggedIn)

        repository.isSignedIn = true // the auth-state listener fires again
        assertTrue(viewModel.uiState.value.isLoggedIn)
    }

    @Test
    fun `register with a taken username shows the error`() {
        repository.error = AuthError.USERNAME_TAKEN
        viewModel.register("Ana Pérez", "ana", "ana@example.com", "password1", "password1")
        assertEquals(AuthError.USERNAME_TAKEN, viewModel.uiState.value.registerError)
        assertFalse(viewModel.uiState.value.isLoggedIn)
    }

    @Test
    fun `the error of a rejected registration never reaches the login form`() {
        // Point 28: after a failed sign up, going back to Login with the
        // system must not show the register error ("username taken") there.
        repository.error = AuthError.USERNAME_TAKEN
        viewModel.register("Ana Pérez", "ana", "ana@example.com", "password1", "password1")
        val state = viewModel.uiState.value
        assertEquals(AuthError.USERNAME_TAKEN, state.registerError)
        assertNull(state.loginError)
    }

    @Test
    fun `the error of a rejected login never reaches the register form`() {
        repository.error = AuthError.WRONG_CREDENTIALS
        viewModel.login("nicolas", "wrong")
        val state = viewModel.uiState.value
        assertEquals(AuthError.WRONG_CREDENTIALS, state.loginError)
        assertNull(state.registerError)
    }

    @Test
    fun `a failed registration can be retried with the same data`() {
        // The repository undoes the half-made account when Firestore cannot
        // write the profile, so the retry is not rejected for ever with
        // "e-mail already registered" and no session is left behind.
        repository.error = AuthError.NETWORK
        viewModel.register("Ana Pérez", "ana", "ana@example.com", "password1", "password1")
        assertEquals(AuthError.NETWORK, viewModel.uiState.value.registerError)
        assertFalse(viewModel.uiState.value.isLoggedIn)

        repository.error = null
        val errors = viewModel.register(
            "Ana Pérez", "ana", "ana@example.com", "password1", "password1"
        )

        assertTrue(errors.isValid)
        assertNull(viewModel.uiState.value.registerError)
        assertTrue(viewModel.uiState.value.isLoggedIn)
    }

    @Test
    fun `logout signs the user out`() {
        viewModel.login("nicolas", "secret")
        viewModel.logout()
        assertFalse(viewModel.uiState.value.isLoggedIn)
        assertFalse(repository.isSignedIn)
    }

    @Test
    fun `sendPasswordResetEmail sends the identifier`() = runTest {
        assertNull(viewModel.sendPasswordResetEmail("ana@example.com"))
        assertEquals(1, repository.resetCalls)
    }

    // --- Change password (Settings) ---

    @Test
    fun `changePassword rejects a short or mismatched new password without asking Firebase`() = runTest {
        assertEquals(PasswordChangeError.TOO_SHORT, viewModel.changePassword("old123", "abc", "abc"))
        assertEquals(PasswordChangeError.MISMATCH, viewModel.changePassword("old123", "new12345", "other123"))
        // Firebase Auth is never reached with an invalid form.
        assertNull(repository.lastPasswordChange)
    }

    @Test
    fun `changePassword needs the same 8 characters as the registration`() = runTest {
        // 7 characters would pass Firebase Auth (minimum 6), but not the app.
        assertEquals(PasswordChangeError.TOO_SHORT, viewModel.changePassword("old123", "new1234", "new1234"))
        assertNull(viewModel.changePassword("old123", "new12345", "new12345"))
    }

    @Test
    fun `changePassword sends both passwords to Firebase Auth`() = runTest {
        assertNull(viewModel.changePassword("old123", "new12345", "new12345"))
        assertEquals(listOf("old123", "new12345"), repository.lastPasswordChange)
    }

    @Test
    fun `changePassword shows the reason Firebase Auth rejected it`() = runTest {
        repository.passwordError = PasswordChangeError.WRONG_CURRENT
        assertEquals(PasswordChangeError.WRONG_CURRENT, viewModel.changePassword("wrong", "new12345", "new12345"))

        repository.passwordError = PasswordChangeError.FAILED
        assertEquals(PasswordChangeError.FAILED, viewModel.changePassword("old123", "new12345", "new12345"))
    }
}
