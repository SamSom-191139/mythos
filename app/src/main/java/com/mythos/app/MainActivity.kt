package com.mythos.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.mythos.app.data.SettingsRepository
import com.mythos.app.navigation.MythosNavGraph
import com.mythos.app.ui.theme.MythosTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        val settingsRepository = SettingsRepository(applicationContext)

        setContent {
            MythosTheme {
                MythosNavGraph(settingsRepository = settingsRepository)
            }
        }
    }
}
