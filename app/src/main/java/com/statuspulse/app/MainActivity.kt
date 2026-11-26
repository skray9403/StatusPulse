package com.statuspulse.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.statuspulse.app.data.StatusRepository
import com.statuspulse.app.ui.MainScreen
import com.statuspulse.app.ui.theme.StatusPulseTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        StatusRepository.init(this)
        enableEdgeToEdge()
        setContent {
            StatusPulseTheme {
                MainScreen()
            }
        }
    }
}
