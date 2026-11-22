package com.ulpgc.tripping.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.outlined.DeleteForever
import androidx.compose.material.icons.outlined.NotificationsOff
import androidx.compose.material.icons.outlined.Tour
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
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
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.intl.LocaleList
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.ulpgc.tripping.R
import com.ulpgc.tripping.data.PreviewData
import com.ulpgc.tripping.data.local.AppLanguage
import com.ulpgc.tripping.data.model.AccountDeletion
import com.ulpgc.tripping.data.model.AccountDeletionError
import com.ulpgc.tripping.data.model.NotificationPrefs
import com.ulpgc.tripping.data.model.PasswordChangeError
import com.ulpgc.tripping.data.model.ProfileEditError
import com.ulpgc.tripping.data.model.User
import com.ulpgc.tripping.ui.components.Avatar
import com.ulpgc.tripping.ui.components.ConfirmDialog
import com.ulpgc.tripping.ui.components.autofillContentType
import com.ulpgc.tripping.ui.components.rememberNotificationEnabler
import com.ulpgc.tripping.ui.components.rememberNotificationsEnabled
import com.ulpgc.tripping.ui.theme.PAMNTheme
import com.ulpgc.tripping.ui.viewmodel.AuthViewModel
import kotlinx.coroutines.launch

/**
 * Settings screen, opened with the gear icon on your own profile.
 *
 * Three sections:
 * - **Edit profile**: profile photo from the gallery (saved at once, can
 *   be removed after a confirmation), username and e-mail, validated by the ViewModel. The
 *   current password is required to apply a new e-mail to Firebase Auth.
 * - **Change password**: current / new / confirmation, validated by the
 *   ViewModel and applied to the real account through Firebase Auth.
 * - **Private / public profile**: when private, only your followers can
 *   see your posts and followers.
 * - **Notifications**: one switch per push type (new trips, follow
 *   requests, likes). Turning one on asks for the notification permission
 *   on Android 13+ if it is missing.
 * - **Account**: "Show app tour" opens the onboarding tour again; **Log
 *   out**, after a confirmation, goes back to the Login / Register screens.
 *
 * The screen only keeps UI state (fields, open dialogs); every action is a
 * lambda wired to the ViewModel.
 */
@Composable
fun SettingsScreen(
    user: User,
    onBack: () -> Unit,
    onUpdateProfile: suspend (String, String, String) -> ProfileEditError?,
    onChangePassword: suspend (String, String, String) -> PasswordChangeError?,
    onSetPrivate: (Boolean) -> Unit,
    onLogout: () -> Unit,
    onPickPhoto: (uri: String) -> Unit,
    onRemovePhoto: () -> Unit,
    notificationPrefs: NotificationPrefs,
    onNotificationPrefsChange: (NotificationPrefs) -> Unit,
    modifier: Modifier = Modifier,
    onShowTour: () -> Unit = {},
    language: AppLanguage = AppLanguage.DEFAULT,
    onLanguageChange: (AppLanguage) -> Unit = {},
    accountDeletion: AccountDeletion = AccountDeletion.Idle,
    onDeleteAccount: (password: String) -> Unit = {},
    onDeleteAccountDialogClosed: () -> Unit = {}
) {
    // Photo Picker: no storage permission needed.
    val photoPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) onPickPhoto(uri.toString())
    }

    var username by rememberSaveable(user.username) { mutableStateOf(user.username) }
    var email by rememberSaveable(user.email) { mutableStateOf(user.email) }
    // Needed only when the e-mail changes: Firebase Auth re-authenticates.
    var profilePassword by rememberSaveable { mutableStateOf("") }
    // The result of a save is one-shot feedback: it must not outlive this
    // visit of the screen (a new visit, a rotation), or "Profile updated"
    // would come back on its own without any new action (point 37).
    var profileMessage by remember { mutableStateOf("") }
    // The result messages are set inside coroutines, outside composition.
    val resources = LocalResources.current
    var profileOk by remember { mutableStateOf(false) }
    // The profile is saved against Firestore: the result arrives async.
    val scope = rememberCoroutineScope()

    var currentPassword by rememberSaveable { mutableStateOf("") }
    var newPassword by rememberSaveable { mutableStateOf("") }
    var confirmPassword by rememberSaveable { mutableStateOf("") }
    // One-shot feedback, same rule as the profile result (point 37).
    var passwordMessage by remember { mutableStateOf("") }
    var passwordOk by remember { mutableStateOf(false) }

    // Confirmations for the profile photo removal and the logout.
    var confirmRemovePhoto by rememberSaveable { mutableStateOf(false) }
    var confirmLogout by rememberSaveable { mutableStateOf(false) }
    var showDeleteAccount by rememberSaveable { mutableStateOf(false) }

    // IME: shrinks the screen (top bar + list) when the keyboard opens,
    // so the focused field and the Save buttons of the LazyColumn below
    // it stay reachable (point 41, same pattern as Login / Register).
    Column(modifier = modifier.fillMaxSize().imePadding()) {
        // Top bar with the back arrow.
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = stringResource(R.string.action_back)
                )
            }
            Text(
                text = stringResource(R.string.settings_title),
                modifier = Modifier.semantics { heading() },
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface
            )
        }

        // SCROLL: every settings block (edit profile, change password,
        // privacy switch) lives in this LazyColumn. The weight(1f) is what
        // makes it scrollable: inside this Column, a LazyColumn with
        // fillMaxSize() gets unbounded height and gets cut off instead.
        LazyColumn(
            modifier = Modifier.weight(1f),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // --- Edit profile ---
            item(key = "edit-profile") {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    SectionHeader(stringResource(R.string.settings_edit_profile))
                    // Profile photo: saved right after picking, apart from
                    // the "Save changes" button of the text fields.
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Avatar(username = user.username, size = 72.dp, photoUrl = user.avatarUrl)
                        Spacer(modifier = Modifier.width(16.dp))
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            OutlinedButton(
                                onClick = {
                                    photoPicker.launch(
                                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                    )
                                }
                            ) {
                                Text(
                                    stringResource(
                                        if (user.avatarUrl == null) R.string.settings_choose_photo
                                        else R.string.settings_change_photo
                                    )
                                )
                            }
                            if (user.avatarUrl != null) {
                                TextButton(
                                    onClick = { confirmRemovePhoto = true },
                                    colors = ButtonDefaults.textButtonColors(
                                        contentColor = MaterialTheme.colorScheme.error
                                    )
                                ) {
                                    Text(stringResource(R.string.settings_remove_photo))
                                }
                            }
                        }
                    }
                    OutlinedTextField(
                        value = username,
                        onValueChange = { username = it },
                        modifier = Modifier
                            .fillMaxWidth()
                            .autofillContentType(ContentType.NewUsername),
                        label = { Text(stringResource(R.string.field_username)) },
                        singleLine = true
                    )
                    OutlinedTextField(
                        value = email,
                        onValueChange = { email = it },
                        modifier = Modifier
                            .fillMaxWidth()
                            .autofillContentType(ContentType.EmailAddress),
                        label = { Text(stringResource(R.string.field_email)) },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email)
                    )
                    OutlinedTextField(
                        value = profilePassword,
                        onValueChange = { profilePassword = it },
                        modifier = Modifier
                            .fillMaxWidth()
                            .autofillContentType(ContentType.Password),
                        label = { Text(stringResource(R.string.field_current_password)) },
                        supportingText = { Text(stringResource(R.string.settings_password_for_email)) },
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password)
                    )
                    Button(
                        onClick = {
                            // Waits for the writes (Firestore and, when the
                            // e-mail changed, Firebase Auth): the success
                            // message only appears when everything took it.
                            scope.launch {
                                val error =
                                    onUpdateProfile(username, email, profilePassword)
                                profileOk = error == null
                                profileMessage = when (error) {
                                    null -> {
                                        profilePassword = ""
                                        resources.getString(R.string.settings_profile_updated)
                                    }
                                    ProfileEditError.EMPTY_USERNAME -> resources.getString(R.string.settings_error_empty_username)
                                    ProfileEditError.USERNAME_TAKEN -> resources.getString(R.string.settings_error_username_taken)
                                    ProfileEditError.INVALID_EMAIL -> resources.getString(R.string.field_error_invalid_email)
                                    ProfileEditError.EMAIL_TAKEN ->
                                        resources.getString(R.string.settings_error_email_taken)
                                    ProfileEditError.WRONG_PASSWORD ->
                                        if (profilePassword.isBlank()) {
                                            resources.getString(R.string.settings_error_password_needed)
                                        } else {
                                            resources.getString(R.string.settings_error_wrong_password)
                                        }
                                    ProfileEditError.SAVE_FAILED ->
                                        resources.getString(R.string.settings_error_save_failed)
                                }
                            }
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(stringResource(R.string.action_save_changes))
                    }
                    ResultMessage(message = profileMessage, success = profileOk)
                }
            }

            // --- Change password ---
            item(key = "change-password") {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    SectionHeader(stringResource(R.string.settings_change_password))
                    OutlinedTextField(
                        value = currentPassword,
                        onValueChange = { currentPassword = it },
                        modifier = Modifier
                            .fillMaxWidth()
                            .autofillContentType(ContentType.Password),
                        label = { Text(stringResource(R.string.field_current_password)) },
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password)
                    )
                    OutlinedTextField(
                        value = newPassword,
                        onValueChange = { newPassword = it },
                        modifier = Modifier
                            .fillMaxWidth()
                            .autofillContentType(ContentType.NewPassword),
                        label = { Text(stringResource(R.string.field_new_password)) },
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password)
                    )
                    OutlinedTextField(
                        value = confirmPassword,
                        onValueChange = { confirmPassword = it },
                        modifier = Modifier
                            .fillMaxWidth()
                            .autofillContentType(ContentType.NewPassword),
                        label = { Text(stringResource(R.string.field_confirm_new_password)) },
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password)
                    )
                    Button(
                        onClick = {
                            // Waits for Firebase Auth: the success message
                            // only appears when the password really changed.
                            scope.launch {
                                val error =
                                    onChangePassword(currentPassword, newPassword, confirmPassword)
                                passwordOk = error == null
                                passwordMessage = when (error) {
                                    null -> {
                                        currentPassword = ""
                                        newPassword = ""
                                        confirmPassword = ""
                                        resources.getString(R.string.settings_password_changed)
                                    }
                                    PasswordChangeError.WRONG_CURRENT ->
                                        resources.getString(R.string.settings_error_wrong_password)
                                    PasswordChangeError.TOO_SHORT ->
                                        resources.getQuantityString(
                                            R.plurals.settings_error_new_password_short,
                                            AuthViewModel.MIN_PASSWORD_LENGTH,
                                            AuthViewModel.MIN_PASSWORD_LENGTH
                                        )
                                    PasswordChangeError.MISMATCH ->
                                        resources.getString(R.string.field_error_password_mismatch)
                                    PasswordChangeError.FAILED ->
                                        resources.getString(R.string.settings_error_password_failed)
                                }
                            }
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(stringResource(R.string.settings_change_password))
                    }
                    ResultMessage(message = passwordMessage, success = passwordOk)
                }
            }

            // --- Privacy ---
            item(key = "privacy") {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    SectionHeader(stringResource(R.string.settings_privacy))
                    Row(
                        // The whole row is the switch, so TalkBack reads its label and
                        // explanation with it and a tap on the text toggles it too.
                        modifier = Modifier
                            .fillMaxWidth()
                            .toggleable(value = user.isPrivate, role = Role.Switch, onValueChange = onSetPrivate),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            Text(
                                text = stringResource(R.string.settings_private_profile),
                                style = MaterialTheme.typography.bodyLarge,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = stringResource(R.string.settings_private_profile_hint),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Spacer(modifier = Modifier.width(12.dp))
                        Switch(checked = user.isPrivate, onCheckedChange = null)
                    }
                }
            }

            // --- Notifications ---
            item(key = "notifications") {
                // The switches choose which pushes the Worker sends; the
                // phone shows them only while notifications are allowed.
                // Turning a switch on, or "Turn on" in the notice, asks for
                // that (permission dialog or system settings).
                val notificationsOn = rememberNotificationsEnabled()
                val enableNotifications = rememberNotificationEnabler()
                val change = { prefs: NotificationPrefs, turnedOn: Boolean ->
                    onNotificationPrefsChange(prefs)
                    if (turnedOn) enableNotifications()
                }
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    SectionHeader(stringResource(R.string.settings_notifications))
                    if (!notificationsOn) {
                        NotificationsOffNotice(onTurnOn = enableNotifications)
                    }
                    SettingSwitch(stringResource(R.string.settings_notify_new_trips), notificationPrefs.newTrips) {
                        change(notificationPrefs.copy(newTrips = it), it)
                    }
                    SettingSwitch(stringResource(R.string.settings_notify_follow_requests), notificationPrefs.followRequests) {
                        change(notificationPrefs.copy(followRequests = it), it)
                    }
                    SettingSwitch(stringResource(R.string.settings_notify_likes), notificationPrefs.likes) {
                        change(notificationPrefs.copy(likes = it), it)
                    }
                }
            }

            // --- Language ---
            item(key = "language") {
                Column(
                    // One group of radio buttons: TalkBack says "1 of 2" and so on.
                    modifier = Modifier.selectableGroup(),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    SectionHeader(stringResource(R.string.settings_language))
                    // Each language is named in itself, so it can be found in any language.
                    LanguageOption(
                        stringResource(R.string.language_english),
                        language == AppLanguage.ENGLISH,
                        localeTag = AppLanguage.ENGLISH.tag
                    ) { onLanguageChange(AppLanguage.ENGLISH) }
                    LanguageOption(
                        stringResource(R.string.language_spanish),
                        language == AppLanguage.SPANISH,
                        localeTag = AppLanguage.SPANISH.tag
                    ) { onLanguageChange(AppLanguage.SPANISH) }
                }
            }

            // --- Account ---
            item(key = "account") {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    SectionHeader(stringResource(R.string.settings_account))
                    OutlinedButton(
                        onClick = onShowTour,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Tour,
                            contentDescription = null
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(stringResource(R.string.settings_show_tour))
                    }
                    OutlinedButton(
                        onClick = { confirmLogout = true },
                        modifier = Modifier.fillMaxWidth(),
                        colors = ButtonDefaults.outlinedButtonColors(
                            contentColor = MaterialTheme.colorScheme.error
                        )
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.Logout,
                            contentDescription = null
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(stringResource(R.string.action_log_out))
                    }
                    TextButton(
                        onClick = { showDeleteAccount = true },
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp),
                        colors = ButtonDefaults.textButtonColors(
                            contentColor = MaterialTheme.colorScheme.error
                        )
                    ) {
                        Icon(imageVector = Icons.Outlined.DeleteForever, contentDescription = null)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(stringResource(R.string.settings_delete_account))
                    }
                }
            }
        }
    }

    if (showDeleteAccount) {
        DeleteAccountDialog(
            state = accountDeletion,
            onDelete = onDeleteAccount,
            onDismiss = {
                showDeleteAccount = false
                onDeleteAccountDialogClosed()
            }
        )
    }

    if (confirmRemovePhoto) {
        ConfirmDialog(
            title = stringResource(R.string.confirm_remove_avatar_title),
            message = stringResource(R.string.confirm_remove_avatar_message),
            confirmLabel = stringResource(R.string.action_remove),
            onConfirm = {
                confirmRemovePhoto = false
                onRemovePhoto()
            },
            onDismiss = { confirmRemovePhoto = false }
        )
    }

    if (confirmLogout) {
        ConfirmDialog(
            title = stringResource(R.string.confirm_logout_title),
            message = stringResource(R.string.confirm_logout_message),
            confirmLabel = stringResource(R.string.action_log_out),
            onConfirm = {
                confirmLogout = false
                onLogout()
            },
            onDismiss = { confirmLogout = false },
            isDestructive = false
        )
    }
}

/** A labelled switch row; the whole row is the toggle, so it is one 48dp target. */
/**
 * One row of the language choice: the whole row is the radio button.
 * [localeTag] makes TalkBack read the name in its own language
 * ("Español" with a Spanish voice), WCAG 3.1.2.
 */
@Composable
private fun LanguageOption(
    label: String,
    selected: Boolean,
    localeTag: String? = null,
    onSelect: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .selectable(selected = selected, role = Role.RadioButton, onClick = onSelect),
        verticalAlignment = Alignment.CenterVertically
    ) {
        RadioButton(selected = selected, onClick = null)
        Spacer(modifier = Modifier.width(12.dp))
        Text(
            text = if (localeTag == null) {
                AnnotatedString(label)
            } else {
                buildAnnotatedString {
                    withStyle(SpanStyle(localeList = LocaleList(localeTag))) { append(label) }
                }
            },
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurface
        )
    }
}

/**
 * Asks for the password before deleting the account: Firebase only deletes
 * an account that just proved its password, and it confirms a step that
 * cannot be undone (WCAG 3.3.4). While the deletion runs, the dialog shows
 * a spinner and cannot be dismissed; errors are announced (WCAG 4.1.3).
 */
@Composable
private fun DeleteAccountDialog(
    state: AccountDeletion,
    onDelete: (password: String) -> Unit,
    onDismiss: () -> Unit
) {
    var password by rememberSaveable { mutableStateOf("") }
    val busy = state == AccountDeletion.InProgress
    val error = (state as? AccountDeletion.Failed)?.error
    AlertDialog(
        onDismissRequest = { if (!busy) onDismiss() },
        title = { Text(stringResource(R.string.delete_account_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(stringResource(R.string.delete_account_message))
                Text(stringResource(R.string.delete_account_password_hint))
                OutlinedTextField(
                    value = password,
                    onValueChange = { password = it },
                    modifier = Modifier
                        .fillMaxWidth()
                        .autofillContentType(ContentType.Password),
                    label = { Text(stringResource(R.string.field_password)) },
                    singleLine = true,
                    enabled = !busy,
                    isError = error == AccountDeletionError.WRONG_PASSWORD,
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password)
                )
                if (busy) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                        Spacer(modifier = Modifier.width(12.dp))
                        Text(
                            text = stringResource(R.string.delete_account_in_progress),
                            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }
                        )
                    }
                }
                if (error != null) {
                    Text(
                        text = stringResource(
                            if (error == AccountDeletionError.WRONG_PASSWORD) R.string.delete_account_wrong_password
                            else R.string.delete_account_failed
                        ),
                        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.error
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { onDelete(password) }, enabled = password.isNotEmpty() && !busy) {
                Text(stringResource(R.string.action_delete), color = MaterialTheme.colorScheme.error)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, enabled = !busy) {
                Text(stringResource(R.string.action_cancel))
            }
        }
    )
}

@Composable
private fun SettingSwitch(label: String, checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .toggleable(value = checked, role = Role.Switch, onValueChange = onCheckedChange),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            modifier = Modifier.weight(1f),
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurface
        )
        Spacer(modifier = Modifier.width(12.dp))
        Switch(checked = checked, onCheckedChange = null)
    }
}

/**
 * Shown above the notification switches while the phone does not allow
 * Tripping's notifications (permission not given, or switched off in the
 * system), so the switches never look on while nothing would arrive.
 */
@Composable
private fun NotificationsOffNotice(onTurnOn: () -> Unit) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceVariant,
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(start = 16.dp, end = 8.dp, top = 8.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = Icons.Outlined.NotificationsOff,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(modifier = Modifier.width(12.dp))
            Text(
                text = stringResource(R.string.settings_notifications_off),
                modifier = Modifier.weight(1f),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface
            )
            Spacer(modifier = Modifier.width(8.dp))
            TextButton(onClick = onTurnOn, modifier = Modifier.heightIn(min = 48.dp)) {
                Text(stringResource(R.string.action_turn_on))
            }
        }
    }
}

@Composable
private fun SectionHeader(title: String, modifier: Modifier = Modifier) {
    Text(
        text = title,
        modifier = modifier.semantics { heading() },
        style = MaterialTheme.typography.titleSmall,
        fontWeight = FontWeight.Bold,
        color = MaterialTheme.colorScheme.primary
    )
}

/** Success (brand blue) or error (maroon) feedback line of a form. */
@Composable
private fun ResultMessage(message: String, success: Boolean) {
    if (message.isNotEmpty()) {
        Text(
            text = message,
            // Announced by TalkBack as soon as it appears (WCAG 4.1.3),
            // like the errors of the login and register forms.
            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
            style = MaterialTheme.typography.bodyMedium,
            color = if (success) MaterialTheme.colorScheme.secondary
            else MaterialTheme.colorScheme.error
        )
    }
}

@Preview(showBackground = true, backgroundColor = 0xFFF5EFDF)
@Composable
private fun SettingsScreenPreview() {
    PAMNTheme {
        SettingsScreen(
            user = PreviewData.users.first(),
            onBack = {},
            onUpdateProfile = { _, _, _ -> null },
            onChangePassword = { _, _, _ -> null },
            onSetPrivate = {},
            onLogout = {},
            onPickPhoto = {},
            onRemovePhoto = {},
            notificationPrefs = NotificationPrefs(likes = false),
            onNotificationPrefsChange = {},
            language = AppLanguage.SPANISH
        )
    }
}

@Preview(showBackground = true, backgroundColor = 0xFFF5EFDF)
@Composable
private fun NotificationsOffNoticePreview() {
    PAMNTheme {
        NotificationsOffNotice(onTurnOn = {})
    }
}
