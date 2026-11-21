package com.ulpgc.tripping.data.remote

import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.SetOptions
import com.google.firebase.messaging.FirebaseMessaging

/** Private per-user document with the FCM tokens and notification preferences (README, push notifications). */
internal const val USER_PRIVATE = "user_private"

/** The FCM token of this device, stored for the signed-in user so the Worker can reach it. */
interface DeviceTokens {
    /** Stores the token of this device for the signed-in user. */
    fun register()

    /**
     * Invalidates the token of this device, so it gets no pushes after
     * sign-out. The stale entry in Firestore is removed by the Worker the
     * next time FCM rejects it.
     */
    fun unregister()
}

class FirebaseDeviceTokens : DeviceTokens {

    override fun register() {
        FirebaseMessaging.getInstance().token.addOnSuccessListener(::save)
    }

    override fun unregister() {
        FirebaseMessaging.getInstance().deleteToken()
    }

    /** Adds [token] to the signed-in user's private document; also used when FCM rotates it. */
    fun save(token: String) {
        val uid = FirebaseAuth.getInstance().currentUser?.uid ?: return
        FirebaseFirestore.getInstance().collection(USER_PRIVATE).document(uid).set(
            mapOf("fcm_tokens" to FieldValue.arrayUnion(token), "updated_at" to FieldValue.serverTimestamp()),
            SetOptions.merge()
        )
    }
}
