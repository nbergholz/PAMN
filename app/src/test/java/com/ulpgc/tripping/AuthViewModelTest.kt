package com.ulpgc.tripping

import com.ulpgc.tripping.data.model.AuthError
import com.ulpgc.tripping.data.model.AuthFieldError
import com.ulpgc.tripping.data.model.LoginErrors
import com.ulpgc.tripping.data.model.PasswordChangeError
import com.ulpgc.tripping.data.model.RegisterErrors
import com.ulpgc.tripping.data.remote.AuthRepository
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

    /** In-memory [AuthRepository]: answers with [error] and records the calls. */
    private class FakeAuthRepository(var error: AuthError? = null) : AuthRepository {
        override var isSignedIn = false
        var signInCalls = 0
        var lastRegister: List<String>? = null

        override suspend fun signIn(identifier: String, password: String): AuthError? {
            signInCalls++
            if (error == null) isSignedIn = true
            return error
        }

        override suspend fun register(
            fullName: String,
            username: String,
            email: String,
            password: String
        ): AuthError? {
            lastRegister = listOf(fullName, username, email, password)
            if (error == null) isSignedIn = true
            return error
        }

        override fun signOut() {
            isSignedIn = false
        }

        var resetCalls = 0

        override suspend fun sendPasswordResetEmail(identifier: String): AuthError? {
            resetCalls++
            return error
        }

        var passwordError: PasswordChangeError? = null
        var lastPasswordChange: List<String>? = null

        override suspend fun updatePassword(
            currentPassword: String,
            newPassword: String
        ): PasswordChangeError? {
            lastPasswordChange = listOf(currentPassword, newPassword)
            return passwordError
        }
    }

    private lateinit var repository: FakeAuthRepository
    private lateinit var viewModel: AuthViewModel

    @Before
    fun setUp() {
        // viewModelScope runs on Main; Unconfined runs the fake calls at once.
        Dispatchers.setMain(UnconfinedTestDispatcher())
        repository = FakeAuthRepository()
        viewModel = AuthViewModel(repository)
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
        assertTrue(AuthViewModel(repository).uiState.value.isLoggedIn)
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
        assertNull(state.error)
    }

    @Test
    fun `rejected login shows the error and stays logged out`() {
        repository.error = AuthError.WRONG_CREDENTIALS
        assertTrue(viewModel.login("nicolas", "wrong").isValid)
        val state = viewModel.uiState.value
        assertFalse(state.isLoggedIn)
        assertFalse(state.isLoading)
        assertEquals(AuthError.WRONG_CREDENTIALS, state.error)
    }

    @Test
    fun `clearError hides the error`() {
        repository.error = AuthError.NETWORK
        viewModel.login("nicolas", "secret")
        viewModel.clearError()
        assertNull(viewModel.uiState.value.error)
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
    fun `register with a taken username shows the error`() {
        repository.error = AuthError.USERNAME_TAKEN
        viewModel.register("Ana Pérez", "ana", "ana@example.com", "password1", "password1")
        assertEquals(AuthError.USERNAME_TAKEN, viewModel.uiState.value.error)
        assertFalse(viewModel.uiState.value.isLoggedIn)
    }

    @Test
    fun `a failed registration can be retried with the same data`() {
        // The repository undoes the half-made account when Firestore cannot
        // write the profile, so the retry is not rejected for ever with
        // "e-mail already registered" and no session is left behind.
        repository.error = AuthError.NETWORK
        viewModel.register("Ana Pérez", "ana", "ana@example.com", "password1", "password1")
        assertEquals(AuthError.NETWORK, viewModel.uiState.value.error)
        assertFalse(viewModel.uiState.value.isLoggedIn)

        repository.error = null
        val errors = viewModel.register(
            "Ana Pérez", "ana", "ana@example.com", "password1", "password1"
        )

        assertTrue(errors.isValid)
        assertNull(viewModel.uiState.value.error)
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
        assertEquals(PasswordChangeError.MISMATCH, viewModel.changePassword("old123", "new1234", "other123"))
        // Firebase Auth is never reached with an invalid form.
        assertNull(repository.lastPasswordChange)
    }

    @Test
    fun `changePassword sends both passwords to Firebase Auth`() = runTest {
        assertNull(viewModel.changePassword("old123", "new1234", "new1234"))
        assertEquals(listOf("old123", "new1234"), repository.lastPasswordChange)
    }

    @Test
    fun `changePassword shows the reason Firebase Auth rejected it`() = runTest {
        repository.passwordError = PasswordChangeError.WRONG_CURRENT
        assertEquals(PasswordChangeError.WRONG_CURRENT, viewModel.changePassword("wrong", "new1234", "new1234"))

        repository.passwordError = PasswordChangeError.FAILED
        assertEquals(PasswordChangeError.FAILED, viewModel.changePassword("old123", "new1234", "new1234"))
    }
}
