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
import androidx.compose.foundation.text.input.rememberTextFieldState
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
import androidx.compose.ui.autofill.ContentType
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.ulpgc.tripping.R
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
    val password = rememberTextFieldState()
    val repeatPassword = rememberTextFieldState()
    var errors by remember { mutableStateOf(RegisterErrors()) }

    val focusManager = LocalFocusManager.current
    val next = { focusManager.moveFocus(FocusDirection.Down) }
    val submit = {
        focusManager.clearFocus()
        errors = onRegister(fullName, username, email, password.text.toString(), repeatPassword.text.toString())
    }

    // TalkBack announces the pane title when this screen opens (WCAG 2.4.2).
    val screenTitle = stringResource(R.string.action_register)
    // SCROLL: keep the registration fields and submit action reachable
    // when the keyboard takes space or the device has a short window.
    Column(
        modifier = modifier
            .fillMaxSize()
            .imePadding()
            .semantics { paneTitle = screenTitle }
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 24.dp, vertical = 32.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(
            text = stringResource(R.string.action_register),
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
            label = stringResource(R.string.field_name),
            contentType = ContentType.PersonFullName,
            error = errors.fullName,
            onImeAction = { next() }
        )
        AuthTextField(
            value = username,
            onValueChange = {
                username = it
                errors = errors.copy(username = null)
            },
            label = stringResource(R.string.field_username),
            contentType = ContentType.NewUsername,
            error = errors.username,
            onImeAction = { next() }
        )
        AuthTextField(
            value = email,
            onValueChange = {
                email = it
                errors = errors.copy(email = null)
            },
            label = stringResource(R.string.field_email),
            contentType = ContentType.EmailAddress,
            error = errors.email,
            keyboardType = KeyboardType.Email,
            onImeAction = { next() }
        )
        PasswordField(
            state = password,
            label = stringResource(R.string.field_password),
            contentType = ContentType.NewPassword,
            error = errors.password,
            onImeAction = { next() },
            onTextChange = { errors = errors.copy(password = null) }
        )
        PasswordField(
            state = repeatPassword,
            label = stringResource(R.string.field_repeat_password),
            contentType = ContentType.NewPassword,
            error = errors.repeatPassword,
            imeAction = ImeAction.Done,
            onImeAction = submit,
            onTextChange = { errors = errors.copy(repeatPassword = null) }
        )

        AuthErrorMessage(error)
        Spacer(modifier = Modifier.height(8.dp))
        AuthSubmitButton(text = stringResource(R.string.register_submit), isLoading = isLoading, onClick = submit)

        AuthSwitchLink(
            prompt = stringResource(R.string.register_have_account),
            action = stringResource(R.string.action_log_in),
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
