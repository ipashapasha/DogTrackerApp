package com.example.dogtracker

import android.content.Context
import android.content.res.Configuration
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.example.dogtracker.data.settings.AppLanguage
import com.example.dogtracker.ui.DogTrackerApp
import com.example.dogtracker.ui.components.LanguageCrossfade
import com.example.dogtracker.ui.theme.DogTrackerTheme

class MainActivity : ComponentActivity() {
    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(AppLanguage.wrap(newBase))
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        if (AppLanguage.overriddenBy(this, newConfig)) recreate()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            DogTrackerTheme {
                LanguageCrossfade {
                    DogTrackerApp()
                }
            }
        }
    }
}
