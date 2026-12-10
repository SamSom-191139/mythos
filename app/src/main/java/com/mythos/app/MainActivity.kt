package com.mythos.app

import android.os.Bundle
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.activity.ComponentActivity
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.ComposeView
import com.mythos.app.data.SettingsRepository
import com.mythos.app.navigation.MythosNavGraph
import com.mythos.app.ui.browser.FullscreenHelper
import com.mythos.app.ui.theme.MythosTheme

class MainActivity : ComponentActivity() {

    private var isFullscreen by mutableStateOf(false)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        val settingsRepository = SettingsRepository(applicationContext)

        val rootContainer = FrameLayout(this).apply {
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        }

        val fullscreenOverlay = FrameLayout(this).apply {
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
            visibility = View.GONE
            setBackgroundColor(android.graphics.Color.BLACK)
        }

        val fullscreenHelper = FullscreenHelper(
            activity = this,
            fullscreenContainer = fullscreenOverlay,
            onFullscreenChanged = { active -> isFullscreen = active }
        )

        val composeView = ComposeView(this).apply {
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
            setContent {
                MythosTheme {
                    MythosNavGraph(
                        settingsRepository = settingsRepository,
                        fullscreenHelper = fullscreenHelper,
                        isFullscreen = isFullscreen
                    )
                }
            }
        }

        rootContainer.addView(composeView)
        rootContainer.addView(fullscreenOverlay)
        setContentView(rootContainer)
    }
}
