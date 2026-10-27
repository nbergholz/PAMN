package com.example.pamn

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        // The theme is applied inside PamnApp so that it can honour the
        // dark-mode choice stored in the ViewModel (Settings dialog).
        setContent {
            PamnApp()
        }
    }
}
