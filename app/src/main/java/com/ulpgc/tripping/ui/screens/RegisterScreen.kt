package com.ulpgc.tripping.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.ulpgc.tripping.data.model.AuthError
import com.ulpgc.tripping.data.model.RegisterErrors
import com.ulpgc.tripping.ui.components.AuthErrorMessage
import com.ulpgc.tripping.ui.components.AuthSubmitButton
import com.ulpgc.tripping.ui.components.AuthSwitchLink
import com.ulpgc.tripping.ui.components.AuthTextField
import com.ulpgc.tripping.ui.components.PasswordField
import com.ulpgc.tripping.ui.theme.PAMNTheme

/**
 * Register screen, reached from "Don't have an account? Register" on the
 * Login screen.
 *
 * Fields: name + surname, username, e-mail, password and its repetition.
 * [onRegister] validates the form (ViewModel) and returns the field errors
 * to show. A valid form is sent in the background: [isLoading] while it is
 * running, then [error] if Firebase rejected it (e.g. username taken).
 */
@Composable
fun RegisterScreen(
    onRegister: (fullName: String, username: String, email: String, password: String, repeatPassword: String) -> RegisterErrors,
    isLoading: Boolean,
    error: AuthError?,
    onLoginClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    var fullName by rememberSaveable { mutableStateOf("") }
    var username by rememberSaveable { mutableStateOf("") }
    var email by rememberSaveable { mutableStateOf("") }
    var password by rememberSaveable { mutableStateOf("") }
    var repeatPassword by rememberSaveable { mutableStateOf("") }
    var errors by remember { mutableStateOf(RegisterErrors()) }

    val focusManager = LocalFocusManager.current
    val next = { focusManager.moveFocus(FocusDirection.Down) }
    val submit = {
        focusManager.clearFocus()
        errors = onRegister(fullName, username, email, password, repeatPassword)
    }

    // SCROLL: keep the registration fields and submit action reachable
    // when the keyboard takes space or the device has a short window.
    Column(
        modifier = modifier
            .fillMaxSize()
            .imePadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 24.dp, vertical = 32.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(
            text = "Register",
            modifier = Modifier.semantics { heading() },
            style = MaterialTheme.typography.headlineMedium,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onBackground
        )
        Spacer(modifier = Modifier.height(8.dp))

        AuthTextField(
            value = fullName,
            onValueChange = {
                fullName = it
                errors = errors.copy(fullName = null)
            },
            label = "Name and surname",
            error = errors.fullName,
            onImeAction = { next() }
        )
        AuthTextField(
            value = username,
            onValueChange = {
                username = it
                errors = errors.copy(username = null)
            },
            label = "Username",
            error = errors.username,
            onImeAction = { next() }
        )
        AuthTextField(
            value = email,
            onValueChange = {
                email = it
                errors = errors.copy(email = null)
            },
            label = "E-mail",
            error = errors.email,
            keyboardType = KeyboardType.Email,
            onImeAction = { next() }
        )
        PasswordField(
            value = password,
            onValueChange = {
                password = it
                errors = errors.copy(password = null)
            },
            label = "Password",
            error = errors.password,
            onImeAction = { next() }
        )
        PasswordField(
            value = repeatPassword,
            onValueChange = {
                repeatPassword = it
                errors = errors.copy(repeatPassword = null)
            },
            label = "Repeat password",
            error = errors.repeatPassword,
            imeAction = ImeAction.Done,
            onImeAction = submit
        )

        AuthErrorMessage(error)
        Spacer(modifier = Modifier.height(8.dp))
        AuthSubmitButton(text = "Create account", isLoading = isLoading, onClick = submit)

        AuthSwitchLink(
            prompt = "Already have an account?",
            action = "Log in",
            onClick = onLoginClick,
            modifier = Modifier.align(Alignment.CenterHorizontally)
        )
    }
}

@Preview(showBackground = true, backgroundColor = 0xFFF5EFDF)
@Composable
private fun RegisterScreenPreview() {
    PAMNTheme {
        RegisterScreen(
            onRegister = { _, _, _, _, _ -> RegisterErrors() },
            isLoading = false,
            error = null,
            onLoginClick = {}
        )
    }
}
