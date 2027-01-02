package com.example.dogtracker

import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.example.dogtracker.data.settings.AppLanguage
import androidx.compose.runtime.mutableStateOf
import com.example.dogtracker.ui.AppLink
import com.example.dogtracker.ui.DogTrackerApp
import com.example.dogtracker.ui.components.LanguageCrossfade
import com.example.dogtracker.ui.theme.DogTrackerTheme

class MainActivity : ComponentActivity() {
    /** A link from a home screen widget, waiting for the app to act on it. */
    private val pendingLink = mutableStateOf<AppLink?>(null)

    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(AppLanguage.wrap(newBase))
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        if (AppLanguage.overriddenBy(this, newConfig)) recreate()
    }

    /** A widget tapped while the app is open (the widgets' intents reuse the running activity). */
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        pendingLink.value = AppLink.parse(intent.dataString)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // After a rotation the link was already handled.
        if (savedInstanceState == null) pendingLink.value = AppLink.parse(intent?.dataString)
        enableEdgeToEdge()
        setContent {
            DogTrackerTheme {
                LanguageCrossfade {
                    DogTrackerApp(link = pendingLink.value, onLinkHandled = { pendingLink.value = null })
                }
            }
        }
    }
}
