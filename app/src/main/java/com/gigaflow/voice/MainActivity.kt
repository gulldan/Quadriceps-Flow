package com.gigaflow.voice

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.gigaflow.voice.ui.MainScreen
import com.gigaflow.voice.ui.theme.QuadricepsFlowTheme

class MainActivity : ComponentActivity() {

    private lateinit var app: QuadricepsFlowApp

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        app = QuadricepsFlowApp.from(this)
        val requestMic = intent.getBooleanExtra(EXTRA_REQUEST_MIC, false)
        setContent {
            QuadricepsFlowTheme {
                MainScreen(
                    engine = app.asrEngine,
                    settingsStore = app.settingsStore,
                    historyStore = app.historyStore,
                    controller = app.dictationController,
                    requestMicOnStart = requestMic,
                )
            }
        }
    }

    override fun onStart() {
        super.onStart()
        app.asrEngine.setUiVisible(true)
    }

    override fun onStop() {
        app.asrEngine.setUiVisible(false)
        super.onStop()
    }

    companion object {
        const val EXTRA_REQUEST_MIC = "request_mic"
    }
}
