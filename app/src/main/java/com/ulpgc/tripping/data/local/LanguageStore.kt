package com.ulpgc.tripping.data.local

import android.app.LocaleManager
import android.content.Context
import android.content.res.Configuration
import android.os.Build
import android.os.LocaleList
import androidx.core.content.edit
import java.util.Locale

/**
 * Languages the app can be shown in, as BCP 47 tags. English is the
 * default: the app does not follow the phone's language on its own.
 */
enum class AppLanguage(val tag: String) {
    ENGLISH("en-US"),
    SPANISH("es-ES");

    companion object {
        val DEFAULT = ENGLISH

        /**
         * The language of a tag such as "es", "es-ES" or a comma-separated
         * list (first entry counts); empty or unsupported tags mean [DEFAULT].
         */
        fun fromTag(tag: String?): AppLanguage {
            val language = tag?.substringBefore(',')?.substringBefore('-')?.trim().orEmpty()
            return entries.firstOrNull { it.tag.substringBefore('-').equals(language, ignoreCase = true) } ?: DEFAULT
        }
    }
}

/** The language chosen in Settings, which can differ from the phone's language. */
interface LanguageStore {
    val language: AppLanguage

    /**
     * Saves and applies [language]. On Android 13+ the system restarts the
     * screen in the new language on its own; on older versions the caller
     * has to recreate the activity ([needsManualRestart]).
     */
    fun setLanguage(language: AppLanguage)

    val needsManualRestart: Boolean
}

/**
 * [LanguageStore] on top of Android's per-app language (Android 13+). The
 * system stores the choice, applies it to the whole app (screens and push
 * notifications) and lists the app under Settings → Apps → Language.
 * Android 12 and older have no per-app language, so the choice is kept in
 * SharedPreferences there. Without a choice, [withAppLanguage] keeps the
 * app in English on every version.
 */
class AndroidLanguageStore(context: Context) : LanguageStore {

    private val appContext = context.applicationContext

    override val needsManualRestart: Boolean = Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU

    override val language: AppLanguage
        get() = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val locales = appContext.getSystemService(LocaleManager::class.java).applicationLocales
            if (locales.size() == 0) AppLanguage.fromTag(savedTag(appContext))
            else AppLanguage.fromTag(locales.toLanguageTags())
        } else {
            AppLanguage.fromTag(savedTag(appContext))
        }

    /**
     * Saves the chosen language in the app preferences; the caller applies it
     * to the context itself, so switching languages does not need an activity
     * restart (and with it a blank frame).
     */
    override fun setLanguage(language: AppLanguage) {
        prefs(appContext).edit { putString(KEY_LANGUAGE, language.tag) }
    }
}

/**
 * Wraps this context so its resources use the app's language; call it from
 * `attachBaseContext` of activities and services. On Android 13+ a language
 * chosen in Settings is applied by the system itself, so only the case
 * "nothing chosen" needs wrapping: without it, a Spanish phone would get the
 * Spanish texts although English is the app's default. On Android 12 and
 * older the saved choice (or English) is applied here.
 */
fun Context.withAppLanguage(): Context {
    val language = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        val chosen = getSystemService(LocaleManager::class.java).applicationLocales
        if (chosen.size() == 0) AppLanguage.fromTag(savedTag(this)) else AppLanguage.fromTag(chosen.toLanguageTags())
    } else {
        AppLanguage.fromTag(savedTag(this))
    }
    val config = Configuration(resources.configuration)
    config.setLocale(Locale.forLanguageTag(language.tag))
    return createConfigurationContext(config)
}

private const val PREFS_NAME = "language"
private const val KEY_LANGUAGE = "app_language"

private fun prefs(context: Context) =
    context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

private fun savedTag(context: Context): String? = prefs(context).getString(KEY_LANGUAGE, null)
