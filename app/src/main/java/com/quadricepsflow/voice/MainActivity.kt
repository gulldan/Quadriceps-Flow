package com.quadricepsflow.voice

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.quadricepsflow.voice.ui.MainScreen
import com.quadricepsflow.voice.ui.theme.QuadricepsFlowTheme

class MainActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        val app = QuadricepsFlowApp.from(this)
        // Warm up the model ahead of time so the first dictation does not wait for loading.
        app.asrEngine.preload()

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

    companion object {
        const val EXTRA_REQUEST_MIC = "request_mic"
    }
}
