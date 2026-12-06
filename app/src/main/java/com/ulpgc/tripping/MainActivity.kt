package com.ulpgc.tripping

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.PixelCopy
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.core.graphics.createBitmap
import com.ulpgc.tripping.data.local.AndroidLanguageStore
import com.ulpgc.tripping.data.local.SharedPreferencesOnboardingStore
import com.ulpgc.tripping.data.local.withAppLanguage
import com.ulpgc.tripping.notifications.PushTarget
import com.ulpgc.tripping.notifications.pushTargetOf
import com.ulpgc.tripping.ui.components.LanguageFade
import com.ulpgc.tripping.ui.components.PendingLanguageFrame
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
                Box(modifier = Modifier.fillMaxSize()) {
                    PamnApp(
                        pushTarget = pushTarget,
                        onPushTargetOpened = { pushTarget = null },
                        hasSeenOnboarding = hasSeenOnboarding,
                        onOnboardingSeen = onboardingStore::markOnboardingSeen,
                        language = language,
                        onLanguageChange = { newLanguage ->
                            if (newLanguage != language) {
                                // Freeze the frame on screen first: the recreated
                                // activity fades in from it instead of flashing.
                                storeCurrentFrame {
                                    languageStore.setLanguage(newLanguage)
                                    if (languageStore.needsManualRestart) recreate()
                                }
                            }
                        }
                    )
                    LanguageFade()
                }
            }
        }
    }

    /**
     * Keeps the frame that is on screen right now in [PendingLanguageFrame]
     * and then runs [onChange]. The bitmap survives the recreation that the
     * language change causes, so the new activity can fade in from it.
     * If the frame cannot be taken, the language change still happens.
     */
    private fun storeCurrentFrame(onChange: () -> Unit) {
        val decor = window.decorView
        if (decor.width <= 0 || decor.height <= 0) {
            onChange()
            return
        }
        val frame = createBitmap(decor.width, decor.height, Bitmap.Config.ARGB_8888)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            PixelCopy.request(window, frame, { result ->
                if (result == PixelCopy.SUCCESS) PendingLanguageFrame.bitmap = frame
                onChange()
            }, Handler(Looper.getMainLooper()))
        } else {
            // API 24 and 25: PixelCopy does not exist, draw the view tree.
            decor.draw(Canvas(frame))
            PendingLanguageFrame.bitmap = frame
            onChange()
        }
    }

    // singleTop: a notification tapped while the app is open arrives here.
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        pushTarget = pushTargetOf(intent)
    }
}
