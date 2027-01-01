package com.example.dogtracker

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.example.dogtracker.ui.DogTrackerApp
import com.example.dogtracker.ui.theme.DogTrackerTheme

class MainActivity : ComponentActivity() {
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
