package com.ulpgc.tripping.ui.components

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.res.stringResource
import androidx.core.app.ActivityCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.ulpgc.tripping.R

/** The Activity behind a Compose context (needed for the rationale checks). */
tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

/** Opens this app's page in the system settings, where permissions are changed. */
fun openAppSettings(context: Context) {
    val intent = Intent(
        Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
        Uri.fromParts("package", context.packageName, null)
    )
    // A device without that settings page: nothing to open, nothing to crash.
    runCatching { context.startActivity(intent) }
}

/**
 * Opens the notification settings of this app (API 26+), or its app page on
 * Android 7, which has no direct link to them.
 */
private fun openNotificationSettings(context: Context) {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) {
        openAppSettings(context)
        return
    }
    val intent = Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
        .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
    runCatching { context.startActivity(intent) }
}

/**
 * True when Tripping may show notifications on this phone: the permission
 * is granted (Android 13+) and they are not switched off in the system
 * settings (any version).
 */
fun areNotificationsEnabled(context: Context): Boolean =
    NotificationManagerCompat.from(context).areNotificationsEnabled()

/**
 * Whether notifications are enabled, read again every time the screen
 * resumes: after the permission dialog or a visit to the system settings
 * the screens show the new state without a restart. Previews show "off".
 */
@Composable
fun rememberNotificationsEnabled(): Boolean {
    val context = LocalContext.current
    val isInPreview = LocalInspectionMode.current
    val lifecycleOwner = LocalLifecycleOwner.current
    var enabled by remember { mutableStateOf(!isInPreview && areNotificationsEnabled(context)) }
    DisposableEffect(lifecycleOwner, isInPreview) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME && !isInPreview) {
                enabled = areNotificationsEnabled(context)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    return enabled
}

/**
 * Returns the action behind every "Turn on notifications" of the app (the
 * end of the tour and Settings). The permission is only asked when the user
 * asks for notifications, never on its own when the app opens.
 *
 * - Android 13+ without the permission: the system dialog.
 * - Refused and Android will not ask again, or notifications switched off
 *   in the system settings: a short dialog that leads to those settings.
 * - Already on: nothing.
 */
@Composable
fun rememberNotificationEnabler(): () -> Unit {
    val context = LocalContext.current
    var showSettingsDialog by rememberSaveable { mutableStateOf(false) }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        val activity = context.findActivity()
        // No rationale wanted after a refusal means the system dialog will
        // not show again ("Don't allow" twice): only the settings can help.
        if (!granted && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            activity != null &&
            !ActivityCompat.shouldShowRequestPermissionRationale(
                activity, Manifest.permission.POST_NOTIFICATIONS
            )
        ) {
            showSettingsDialog = true
        }
        // Refused once: respected, the next tap asks again.
    }

    if (showSettingsDialog) {
        ConfirmDialog(
            title = stringResource(R.string.notifications_off_title),
            message = stringResource(R.string.notifications_off_message),
            confirmLabel = stringResource(R.string.action_open_settings),
            dismissLabel = stringResource(R.string.action_not_now),
            isDestructive = false,
            onConfirm = {
                showSettingsDialog = false
                openNotificationSettings(context)
            },
            onDismiss = { showSettingsDialog = false }
        )
    }

    return {
        val needsPermission = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        when {
            areNotificationsEnabled(context) -> Unit
            needsPermission -> permissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            // Permission granted (or not needed), but switched off in the system.
            else -> showSettingsDialog = true
        }
    }
}
