package com.ulpgc.tripping.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.autofill.ContentType
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.ulpgc.tripping.R
import com.ulpgc.tripping.data.model.AuthError
import com.ulpgc.tripping.data.model.LoginErrors
import com.ulpgc.tripping.ui.components.AuthErrorMessage
import com.ulpgc.tripping.ui.components.AuthSubmitButton
import com.ulpgc.tripping.ui.components.AuthSwitchLink
import com.ulpgc.tripping.ui.components.AuthTextField
import com.ulpgc.tripping.ui.components.PasswordField
import com.ulpgc.tripping.ui.theme.PAMNTheme
import kotlinx.coroutines.launch

/**
 * Login screen, shown on app start while nobody is signed in.
 *
 * Fields: e-mail or username and password. "Forgot password?" sends a
 * reset e-mail through Firebase Auth to the typed identifier.
 *
 * The screen is stateless towards the app: [onLogin] validates the form
 * (ViewModel) and returns the field errors to show. When the form is valid
 * the request runs in the background: [isLoading] while it is running, then
 * [error] if Firebase rejected it.
 */
@Composable
fun LoginScreen(
    onLogin: (String, String) -> LoginErrors,
    isLoading: Boolean,
    error: AuthError?,
    onRegisterClick: () -> Unit,
    onForgotPassword: suspend (String) -> AuthError?,
    modifier: Modifier = Modifier
) {
    var identifier by rememberSaveable { mutableStateOf("") }
    var password by rememberSaveable { mutableStateOf("") }
    var errors by remember { mutableStateOf(LoginErrors()) }

    val focusManager = LocalFocusManager.current
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()

    val submit = {
        focusManager.clearFocus()
        errors = onLogin(identifier, password)
    }

    Box(modifier = modifier.fillMaxSize()) {
        // SCROLL: keep the login fields and submit action reachable above the keyboard.
        Column(
            modifier = Modifier
                .fillMaxSize()
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp, vertical = 32.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = stringResource(R.string.action_log_in),
                modifier = Modifier.semantics { heading() },
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onBackground
            )
            Spacer(modifier = Modifier.height(8.dp))

            AuthTextField(
                value = identifier,
                onValueChange = {
                    identifier = it
                    errors = errors.copy(identifier = null)
                },
                label = stringResource(R.string.field_identifier),
                // Either one works here, so a password manager may fill in what it saved.
                contentType = ContentType.Username + ContentType.EmailAddress,
                error = errors.identifier,
                onImeAction = { focusManager.moveFocus(FocusDirection.Down) }
            )
            PasswordField(
                value = password,
                onValueChange = {
                    password = it
                    errors = errors.copy(password = null)
                },
                label = stringResource(R.string.field_password),
                error = errors.password,
                imeAction = ImeAction.Done,
                onImeAction = submit
            )

            AuthErrorMessage(error)
            Spacer(modifier = Modifier.height(8.dp))
            AuthSubmitButton(text = stringResource(R.string.action_log_in), isLoading = isLoading, onClick = submit)

            val resetSent = stringResource(R.string.login_reset_sent)
            val resetFailed = stringResource(R.string.login_reset_failed)

            TextButton(
                onClick = {
                    scope.launch {
                        val error = onForgotPassword(identifier.trim())
                        if (error == null) {
                            snackbarHostState.showSnackbar(resetSent)
                        } else {
                            snackbarHostState.showSnackbar(resetFailed)
                        }
                    }
                },
                modifier = Modifier.align(Alignment.CenterHorizontally)
            ) {
                Text(stringResource(R.string.login_forgot_password))
            }

            AuthSwitchLink(
                prompt = stringResource(R.string.login_no_account),
                action = stringResource(R.string.action_register),
                onClick = onRegisterClick,
                modifier = Modifier.align(Alignment.CenterHorizontally)
            )
        }

        SnackbarHost(
            hostState = snackbarHostState,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .imePadding()
        )
    }
}

@Preview(showBackground = true, backgroundColor = 0xFFF5EFDF)
@Composable
private fun LoginScreenPreview() {
    PAMNTheme {
        LoginScreen(
            onLogin = { _, _ -> LoginErrors() },
            isLoading = false,
            error = null,
            onRegisterClick = {},
            onForgotPassword = { _ -> null }
        )
    }
}
