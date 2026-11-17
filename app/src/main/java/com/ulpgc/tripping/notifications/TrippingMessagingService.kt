package com.ulpgc.tripping.notifications

import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage
import com.ulpgc.tripping.data.remote.FirebaseDeviceTokens

/** Receives the pushes of the notify Worker, also while the app is closed. */
class TrippingMessagingService : FirebaseMessagingService() {

    override fun onNewToken(token: String) = FirebaseDeviceTokens().save(token)

    override fun onMessageReceived(message: RemoteMessage) = showPush(this, message.data)
}
