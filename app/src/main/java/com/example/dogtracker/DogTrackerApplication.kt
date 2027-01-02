package com.example.dogtracker

import android.app.Application
import android.content.Context
import androidx.work.Configuration
import com.example.dogtracker.data.settings.AppLanguage
import com.example.dogtracker.di.AppContainer
import com.example.dogtracker.reminders.AppWorkerFactory
import java.util.Locale

class DogTrackerApplication : Application(), Configuration.Provider {
    lateinit var container: AppContainer
        private set

    // WorkManager's default initializer is removed in the manifest so workers get our factory.
    override val workManagerConfiguration: Configuration
        get() = Configuration.Builder()
            .setWorkerFactory(AppWorkerFactory(container))
            .build()

    // Reminder texts come from this context, so on Android 11–12 it takes the picked language too.
    override fun attachBaseContext(base: Context) {
        super.attachBaseContext(AppLanguage.wrap(base))
    }

    private var widgetLocale: Locale? = null

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
        container.reminderNotifier.createChannel()
        container.reminderScheduler.ensureScheduled()
        widgetLocale = resources.configuration.locales[0]
        container.widgetUpdater.start()
        container.widgetRefreshScheduler.ensureScheduled()
    }

    /** The widgets' texts are in the app language: a switch (Android 13+ applies it here) redraws them. */
    override fun onConfigurationChanged(newConfig: android.content.res.Configuration) {
        super.onConfigurationChanged(newConfig)
        val locale = newConfig.locales[0]
        if (locale != widgetLocale) {
            widgetLocale = locale
            container.widgetUpdater.redrawNow()
        }
    }
}
