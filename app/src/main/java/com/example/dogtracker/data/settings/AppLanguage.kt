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

    /** Switches the app to [tag] ("en", "ru") and recreates the screen. */
    @SuppressLint("ApplySharedPref")
    fun set(activity: Activity, tag: String) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            // The system recreates the activity with the new configuration.
            activity.getSystemService(LocaleManager::class.java).applicationLocales = LocaleList.forLanguageTags(tag)
        } else {
            // Read back in attachBaseContext right away, so it has to be on disk before recreate().
            activity.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit(commit = true) { putString(KEY_TAG, tag) }
            activity.recreate()
        }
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
