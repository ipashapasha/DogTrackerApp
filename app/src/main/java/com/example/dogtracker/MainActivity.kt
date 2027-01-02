package com.example.dogtracker

import android.content.Context
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.example.dogtracker.data.settings.AppLanguage
import com.example.dogtracker.ui.DogTrackerApp
import com.example.dogtracker.ui.theme.DogTrackerTheme

class MainActivity : ComponentActivity() {
    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(AppLanguage.wrap(newBase))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            DogTrackerTheme {
                DogTrackerApp()
            }
        }
    }
}
