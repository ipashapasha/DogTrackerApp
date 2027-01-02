package com.example.dogtracker.data.settings

import android.annotation.SuppressLint
import android.app.Activity
import android.app.LocaleManager
import android.content.Context
import android.content.res.Configuration
import android.os.Build
import android.os.LocaleList
import androidx.core.content.edit
import java.util.Locale

/**
 * The app language picked in the app (Eng / Рус); without a pick the app follows the system.
 * Android 13+ keeps per-app languages itself (and shows them in system settings); on 11–12 the
 * pick is saved here and applied to each context through [wrap]. No AppCompat needed.
 */
object AppLanguage {
    private const val PREFS = "app_language"
    private const val KEY_TAG = "tag"

    /** Set just before an Android 11–12 recreate for a switch, so the new screen fades in. */
    @Volatile
    private var recreatedForSwitch = false

    fun consumeRecreatedForSwitch(): Boolean = recreatedForSwitch.also { recreatedForSwitch = false }

    /** Switches the app to [tag] ("en", "ru"); on Android 11–12 the screen is recreated. */
    @SuppressLint("ApplySharedPref")
    fun set(activity: Activity, tag: String) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            // The activity handles the locale change itself (manifest configChanges): no recreate.
            activity.getSystemService(LocaleManager::class.java).applicationLocales = LocaleList.forLanguageTags(tag)
        } else {
            // Read back in attachBaseContext right away, so it has to be on disk before recreate().
            activity.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit(commit = true) { putString(KEY_TAG, tag) }
            recreatedForSwitch = true
            activity.recreate()
        }
    }

    /**
     * On Android 11–12 the activity handles locale changes itself, so a system language change would
     * replace the picked language; true when that happened and the activity should be recreated.
     */
    fun overriddenBy(context: Context, config: Configuration): Boolean {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) return false
        val tag = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY_TAG, null) ?: return false
        return config.locales[0].language != Locale.forLanguageTag(tag).language
    }

    /** For attachBaseContext: [base] in the picked language on Android 11–12, unchanged otherwise. */
    fun wrap(base: Context): Context {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) return base
        val tag = base.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY_TAG, null) ?: return base
        val locale = Locale.forLanguageTag(tag)
        Locale.setDefault(locale)
        val config = Configuration(base.resources.configuration).apply { setLocales(LocaleList(locale)) }
        return base.createConfigurationContext(config)
    }
}
