package com.ulpgc.tripping.notifications

import android.content.Context
import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage
import com.ulpgc.tripping.data.local.withAppLanguage
import com.ulpgc.tripping.data.remote.FirebaseDeviceTokens

/** Receives the pushes of the notify Worker, also while the app is closed. */
class TrippingMessagingService : FirebaseMessagingService() {

    // Notification texts in the language chosen in Settings (Android 12 and older).
    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(newBase.withAppLanguage())
    }

    override fun onNewToken(token: String) = FirebaseDeviceTokens().save(token)

    override fun onMessageReceived(message: RemoteMessage) = showPush(this, message.data)
}
