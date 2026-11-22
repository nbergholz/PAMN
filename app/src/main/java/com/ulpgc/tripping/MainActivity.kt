package com.ulpgc.tripping

import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.ulpgc.tripping.data.local.AndroidLanguageStore
import com.ulpgc.tripping.data.local.SharedPreferencesOnboardingStore
import com.ulpgc.tripping.data.local.withAppLanguage
import com.ulpgc.tripping.notifications.PushTarget
import com.ulpgc.tripping.notifications.pushTargetOf
import com.ulpgc.tripping.ui.theme.PAMNTheme

class MainActivity : ComponentActivity() {

    // Android 12 and older have no per-app language: the chosen one is applied here.
    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(newBase.withAppLanguage())
    }

    /** Screen of a tapped notification, until the app has opened it. */
    private var pushTarget by mutableStateOf<PushTarget?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        // A recreated activity still holds the intent it was started with.
        if (savedInstanceState == null) pushTarget = pushTargetOf(intent)
        val onboardingStore = SharedPreferencesOnboardingStore(this)
        // Read once: it only chooses the first screen of this launch.
        val hasSeenOnboarding = onboardingStore.hasSeenOnboarding
        val languageStore = AndroidLanguageStore(this)
        // Read once: a new language always restarts the activity.
        val language = languageStore.language
        setContent {
            PAMNTheme {
                PamnApp(
                    pushTarget = pushTarget,
                    onPushTargetOpened = { pushTarget = null },
                    hasSeenOnboarding = hasSeenOnboarding,
                    onOnboardingSeen = onboardingStore::markOnboardingSeen,
                    language = language,
                    onLanguageChange = { newLanguage ->
                        if (newLanguage != language) {
                            languageStore.setLanguage(newLanguage)
                            if (languageStore.needsManualRestart) recreate()
                        }
                    }
                )
            }
        }
    }

    // singleTop: a notification tapped while the app is open arrives here.
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        pushTarget = pushTargetOf(intent)
    }
}
