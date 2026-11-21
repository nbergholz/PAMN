package com.ulpgc.tripping.data.local

import android.content.Context
import androidx.core.content.edit

/**
 * Remembers whether this install has already shown the onboarding tour.
 *
 * The flag only lives on the device: a new install shows the tour again
 * (unless Android's auto-backup restores the preferences), and it is not
 * tied to an account.
 */
interface OnboardingStore {
    val hasSeenOnboarding: Boolean
    fun markOnboardingSeen()
}

/**
 * [OnboardingStore] on top of SharedPreferences. The flag is read once at
 * startup to choose the first screen, so a synchronous read is needed; the
 * file holds a single boolean, which keeps that read cheap.
 */
class SharedPreferencesOnboardingStore(context: Context) : OnboardingStore {

    private val prefs = context.applicationContext
        .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    override val hasSeenOnboarding: Boolean
        get() = prefs.getBoolean(KEY_SEEN, false)

    override fun markOnboardingSeen() {
        if (!hasSeenOnboarding) prefs.edit { putBoolean(KEY_SEEN, true) }
    }

    private companion object {
        const val PREFS_NAME = "onboarding"
        const val KEY_SEEN = "onboarding_seen"
    }
}
