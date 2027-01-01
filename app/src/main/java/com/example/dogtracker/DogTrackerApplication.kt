package com.example.dogtracker

import android.app.Application
import androidx.work.Configuration
import com.example.dogtracker.di.AppContainer
import com.example.dogtracker.reminders.AppWorkerFactory

class DogTrackerApplication : Application(), Configuration.Provider {
    lateinit var container: AppContainer
        private set

    // WorkManager's default initializer is removed in the manifest so workers get our factory.
    override val workManagerConfiguration: Configuration
        get() = Configuration.Builder()
            .setWorkerFactory(AppWorkerFactory(container))
            .build()

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
        container.reminderNotifier.createChannel()
        container.reminderScheduler.ensureScheduled()
    }
}
