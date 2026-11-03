package com.ulpgc.tripping

import com.ulpgc.tripping.data.model.AuthFieldError
import com.ulpgc.tripping.data.model.LoginErrors
import com.ulpgc.tripping.data.model.RegisterErrors
import com.ulpgc.tripping.ui.viewmodel.AuthViewModel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** Unit tests for [AuthViewModel], the ViewModel of Login and Register. */
class AuthViewModelTest {

    private lateinit var viewModel: AuthViewModel

    @Before
    fun setUp() {
        viewModel = AuthViewModel()
    }

    @Test
    fun `nobody is logged in on start`() {
        assertFalse(viewModel.uiState.value.isLoggedIn)
    }

    @Test
    fun `login with empty fields reports required and stays logged out`() {
        val errors = viewModel.login(" ", "")
        assertEquals(LoginErrors(AuthFieldError.REQUIRED, AuthFieldError.REQUIRED), errors)
        assertFalse(viewModel.uiState.value.isLoggedIn)
    }

    @Test
    fun `login with filled fields logs in`() {
        assertTrue(viewModel.login("nicolas", "secret").isValid)
        assertTrue(viewModel.uiState.value.isLoggedIn)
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
        assertFalse(viewModel.uiState.value.isLoggedIn)
    }

    @Test
    fun `register with valid data logs in`() {
        val errors = viewModel.register(
            "Ana Pérez", " ana ", "ana@example.com ", "password1", "password1"
        )
        assertTrue(errors.isValid)
        assertTrue(viewModel.uiState.value.isLoggedIn)
    }

    @Test
    fun `logout signs the user out`() {
        viewModel.login("nicolas", "secret")
        viewModel.logout()
        assertFalse(viewModel.uiState.value.isLoggedIn)
    }
}
