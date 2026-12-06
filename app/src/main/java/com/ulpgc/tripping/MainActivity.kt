package com.ulpgc.tripping

import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.ulpgc.tripping.data.local.AndroidLanguageStore
import com.ulpgc.tripping.data.local.AppLanguage
import com.ulpgc.tripping.data.local.SharedPreferencesOnboardingStore
import com.ulpgc.tripping.data.local.withAppLanguage
import com.ulpgc.tripping.notifications.PushTarget
import com.ulpgc.tripping.notifications.pushTargetOf
import com.ulpgc.tripping.ui.theme.PAMNTheme
import java.util.Locale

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
        // Read once: the initial language of this launch.
        val language = languageStore.language
        setContent {
            PAMNTheme {
                // The language is state so that picking another one recomposes the UI.
                val languageState = remember { mutableStateOf(language) }
                PamnApp(
                    pushTarget = pushTarget,
                    onPushTargetOpened = { pushTarget = null },
                    hasSeenOnboarding = hasSeenOnboarding,
                    onOnboardingSeen = onboardingStore::markOnboardingSeen,
                    language = languageState.value,
                    onLanguageChange = { newLanguage ->
                        if (newLanguage != languageState.value) {
                            languageStore.setLanguage(newLanguage)
                            applyLanguageInPlace(newLanguage)
                            languageState.value = newLanguage
                        }
                    }
                )
            }
        }
    }

    /**
     * Applies the language to this context in place, so switching languages
     * does not have to recreate the activity, which flashed a blank frame
     * while the window was being swapped.
     */
    private fun applyLanguageInPlace(language: AppLanguage) {
        val config = Configuration(resources.configuration).apply {
            setLocale(Locale.forLanguageTag(language.tag))
        }
        resources.updateConfiguration(config, resources.displayMetrics)
    }

    // singleTop: a notification tapped while the app is open arrives here.
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        pushTarget = pushTargetOf(intent)
    }
}
