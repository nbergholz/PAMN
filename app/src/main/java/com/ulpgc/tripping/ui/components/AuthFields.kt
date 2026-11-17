package com.ulpgc.tripping.ui.components

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.ulpgc.tripping.data.model.AuthError
import com.ulpgc.tripping.data.model.AuthFieldError
import com.ulpgc.tripping.ui.viewmodel.AuthViewModel
import com.ulpgc.tripping.ui.theme.PAMNTheme

/** Rounded corners of the auth text fields (the pill shape of the sketch). */
private val AuthFieldShape = RoundedCornerShape(28.dp)

/**
 * Text field of the Login / Register forms: pill shaped, with the label
 * inside and the error message (if any) right below it.
 */
@Composable
fun AuthTextField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    error: AuthFieldError?,
    modifier: Modifier = Modifier,
    keyboardType: KeyboardType = KeyboardType.Text,
    imeAction: ImeAction = ImeAction.Next,
    onImeAction: () -> Unit = {}
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        modifier = modifier.fillMaxWidth(),
        label = { Text(label) },
        singleLine = true,
        shape = AuthFieldShape,
        isError = error != null,
        supportingText = error?.let { { Text(it.message()) } },
        keyboardOptions = KeyboardOptions(keyboardType = keyboardType, imeAction = imeAction),
        keyboardActions = KeyboardActions(onAny = { onImeAction() })
    )
}

/** [AuthTextField] for passwords, with an eye icon to show / hide the text. */
@Composable
fun PasswordField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    error: AuthFieldError?,
    modifier: Modifier = Modifier,
    imeAction: ImeAction = ImeAction.Next,
    onImeAction: () -> Unit = {}
) {
    var visible by rememberSaveable { mutableStateOf(false) }
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        modifier = modifier.fillMaxWidth(),
        label = { Text(label) },
        singleLine = true,
        shape = AuthFieldShape,
        isError = error != null,
        supportingText = error?.let { { Text(it.message()) } },
        visualTransformation = if (visible) VisualTransformation.None else PasswordVisualTransformation(),
        trailingIcon = {
            IconButton(onClick = { visible = !visible }) {
                Icon(
                    imageVector = if (visible) Icons.Filled.VisibilityOff else Icons.Filled.Visibility,
                    contentDescription = if (visible) "Hide password" else "Show password"
                )
            }
        },
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = imeAction),
        keyboardActions = KeyboardActions(onAny = { onImeAction() })
    )
}

/**
 * "Already have an account? Log in" line below the forms. The action is a
 * [TextButton], so it keeps the 48 dp touch target required by WCAG.
 */
@Composable
fun AuthSwitchLink(
    prompt: String,
    action: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Row(modifier = modifier, verticalAlignment = Alignment.CenterVertically) {
        Text(
            text = prompt,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        TextButton(onClick = onClick) {
            Text(text = action, fontWeight = FontWeight.SemiBold)
        }
    }
}

/**
 * Full width submit button of the forms. While [isLoading] it is disabled
 * and shows a spinner, so the request cannot be sent twice.
 */
@Composable
fun AuthSubmitButton(
    text: String,
    isLoading: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Button(onClick = onClick, enabled = !isLoading, modifier = modifier.fillMaxWidth()) {
        if (isLoading) {
            CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
        } else {
            Text(text)
        }
    }
}

/**
 * Why the last request failed, shown above the submit button. A polite
 * live region, so TalkBack reads it out when it appears.
 */
@Composable
fun AuthErrorMessage(error: AuthError?, modifier: Modifier = Modifier) {
    if (error == null) return
    Text(
        text = error.message(),
        modifier = modifier.semantics { liveRegion = LiveRegionMode.Polite },
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.error
    )
}

private fun AuthError.message(): String = when (this) {
    AuthError.WRONG_CREDENTIALS -> "Wrong e-mail, username or password"
    AuthError.EMAIL_TAKEN -> "There is already an account with this e-mail"
    AuthError.USERNAME_TAKEN -> "This username is already taken"
    AuthError.NETWORK -> "No connection. Check your internet and try again"
    AuthError.UNKNOWN -> "Something went wrong. Please try again"
}

/** Text shown below a field for each [AuthFieldError]. */
private fun AuthFieldError.message(): String = when (this) {
    AuthFieldError.REQUIRED -> "This field is required"
    AuthFieldError.INVALID_EMAIL -> "Enter a valid e-mail address"
    AuthFieldError.USERNAME_HAS_SPACES -> "The username cannot contain spaces"
    AuthFieldError.PASSWORD_TOO_SHORT ->
        "The password needs at least ${AuthViewModel.MIN_PASSWORD_LENGTH} characters"
    AuthFieldError.PASSWORD_MISMATCH -> "The passwords do not match"
}

@Preview(showBackground = true, backgroundColor = 0xFFF5EFDF)
@Composable
private fun AuthFieldsPreview() {
    PAMNTheme {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            AuthTextField(value = "daniela", onValueChange = {}, label = "Username", error = null)
            PasswordField(value = "password", onValueChange = {}, label = "Password", error = null)
            AuthSwitchLink(prompt = "Already registered?", action = "Log in", onClick = {})
            AuthSubmitButton(text = "Continue", isLoading = false, onClick = {})
            AuthErrorMessage(error = AuthError.NETWORK)
        }
    }
}
