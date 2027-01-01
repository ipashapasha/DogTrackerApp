package com.example.dogtracker

import android.app.Application
import com.example.dogtracker.di.AppContainer

class DogTrackerApplication : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
    }
}
