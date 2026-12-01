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
import androidx.compose.foundation.text.input.KeyboardActionHandler
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.TextObfuscationMode
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedSecureTextField
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.autofill.ContentType
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentType
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.ulpgc.tripping.R
import com.ulpgc.tripping.data.model.AuthError
import com.ulpgc.tripping.data.model.AuthFieldError
import com.ulpgc.tripping.ui.viewmodel.AuthViewModel
import com.ulpgc.tripping.ui.theme.PAMNTheme
import kotlinx.coroutines.flow.drop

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
    /** What the field holds, for autofill and password managers (WCAG 1.3.5). */
    contentType: ContentType? = null,
    imeAction: ImeAction = ImeAction.Next,
    onImeAction: () -> Unit = {}
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        modifier = modifier
            .fillMaxWidth()
            .autofillContentType(contentType),
        label = { Text(label) },
        singleLine = true,
        shape = AuthFieldShape,
        isError = error != null,
        supportingText = error?.let { { Text(it.message()) } },
        keyboardOptions = KeyboardOptions(keyboardType = keyboardType, imeAction = imeAction),
        keyboardActions = KeyboardActions(onAny = { onImeAction() })
    )
}

/**
 * Tells autofill services (Google Password Manager and others) what a field
 * holds, so they can fill it in and offer to save new accounts (WCAG 1.3.5).
 */
fun Modifier.autofillContentType(type: ContentType?): Modifier =
    if (type == null) this else semantics { contentType = type }

/**
 * Password input on top of [OutlinedSecureTextField]. The text lives in
 * [state] (hoisted by the screen, saved across rotation); read it with
 * `state.text` and empty it with `state.clearText()`. Unless [visible], the
 * characters are hidden as the system setting says (some phones briefly show
 * the last one typed).
 */
@Composable
fun SecureField(
    state: TextFieldState,
    label: String,
    modifier: Modifier = Modifier,
    /** [ContentType.NewPassword] where a password is chosen, so password managers offer to save it. */
    contentType: ContentType = ContentType.Password,
    enabled: Boolean = true,
    isError: Boolean = false,
    supportingText: (@Composable () -> Unit)? = null,
    trailingIcon: (@Composable () -> Unit)? = null,
    visible: Boolean = false,
    shape: Shape = OutlinedTextFieldDefaults.shape,
    imeAction: ImeAction = ImeAction.Default,
    onImeAction: (() -> Unit)? = null
) {
    OutlinedSecureTextField(
        state = state,
        modifier = modifier
            .fillMaxWidth()
            .autofillContentType(contentType),
        enabled = enabled,
        label = { Text(label) },
        supportingText = supportingText,
        trailingIcon = trailingIcon,
        isError = isError,
        textObfuscationMode = if (visible) TextObfuscationMode.Visible else TextObfuscationMode.System,
        keyboardOptions = KeyboardOptions(
            keyboardType = KeyboardType.Password,
            imeAction = imeAction,
            autoCorrectEnabled = false
        ),
        onKeyboardAction = onImeAction?.let { action -> KeyboardActionHandler { action() } },
        shape = shape
    )
}

/** [SecureField] of the login / register forms, with an eye icon to show / hide the text. */
@Composable
fun PasswordField(
    state: TextFieldState,
    label: String,
    error: AuthFieldError?,
    modifier: Modifier = Modifier,
    /** [ContentType.NewPassword] where a password is chosen, so password managers offer to save it. */
    contentType: ContentType = ContentType.Password,
    imeAction: ImeAction = ImeAction.Next,
    onImeAction: () -> Unit = {},
    /** Called after every edit, e.g. to clear the field's error. */
    onTextChange: () -> Unit = {}
) {
    var visible by rememberSaveable { mutableStateOf(false) }
    val currentOnTextChange by rememberUpdatedState(onTextChange)
    LaunchedEffect(state) {
        // drop(1): the current text is not an edit.
        snapshotFlow { state.text.toString() }.drop(1).collect { currentOnTextChange() }
    }
    SecureField(
        state = state,
        label = label,
        modifier = modifier,
        contentType = contentType,
        isError = error != null,
        supportingText = error?.let { { Text(it.message()) } },
        trailingIcon = {
            IconButton(onClick = { visible = !visible }) {
                Icon(
                    imageVector = if (visible) Icons.Filled.VisibilityOff else Icons.Filled.Visibility,
                    contentDescription = stringResource(if (visible) R.string.cd_hide_password else R.string.cd_show_password)
                )
            }
        },
        visible = visible,
        shape = AuthFieldShape,
        imeAction = imeAction,
        onImeAction = onImeAction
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

@Composable
private fun AuthError.message(): String = stringResource(
    when (this) {
        AuthError.WRONG_CREDENTIALS -> R.string.auth_error_wrong_credentials
        AuthError.EMAIL_TAKEN -> R.string.auth_error_email_taken
        AuthError.USERNAME_TAKEN -> R.string.auth_error_username_taken
        AuthError.NETWORK -> R.string.auth_error_network
        AuthError.UNKNOWN -> R.string.auth_error_unknown
    }
)

/** Text shown below a field for each [AuthFieldError]. */
@Composable
private fun AuthFieldError.message(): String = when (this) {
    AuthFieldError.REQUIRED -> stringResource(R.string.field_error_required)
    AuthFieldError.INVALID_EMAIL -> stringResource(R.string.field_error_invalid_email)
    AuthFieldError.USERNAME_HAS_SPACES -> stringResource(R.string.field_error_username_spaces)
    AuthFieldError.PASSWORD_TOO_SHORT ->
        pluralStringResource(
            R.plurals.field_error_password_short,
            AuthViewModel.MIN_PASSWORD_LENGTH,
            AuthViewModel.MIN_PASSWORD_LENGTH
        )
    AuthFieldError.PASSWORD_MISMATCH -> stringResource(R.string.field_error_password_mismatch)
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
            PasswordField(state = rememberTextFieldState("password"), label = "Password", error = null)
            AuthSwitchLink(prompt = "Already registered?", action = "Log in", onClick = {})
            AuthSubmitButton(text = "Continue", isLoading = false, onClick = {})
            AuthErrorMessage(error = AuthError.NETWORK)
        }
    }
}
