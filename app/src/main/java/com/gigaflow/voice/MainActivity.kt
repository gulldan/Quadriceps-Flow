package com.gigaflow.voice

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.gigaflow.voice.ui.MainScreen
import com.gigaflow.voice.ui.theme.QuadricepsFlowTheme

class MainActivity : ComponentActivity() {
    private var micGranted by mutableStateOf(false)
    private var couldExplainMic = false
    private val micPermission = registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        micGranted = granted
        // After repeated refusals Android no longer shows the dialog. Only app settings can help then.
        if (!granted && !couldExplainMic && !shouldShowRequestPermissionRationale(Manifest.permission.RECORD_AUDIO)) {
            startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", packageName, null)))
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val app = QuadricepsFlowApp.from(this)
        micGranted = hasMicrophone()
        setContent {
            QuadricepsFlowTheme {
                MainScreen(
                    engine = app.asrEngine,
                    settingsStore = app.settingsStore,
                    historyStore = app.historyStore,
                    controller = app.dictationController,
                    micGranted = micGranted,
                    onRequestMic = ::requestMicrophone,
                )
            }
        }
        if (savedInstanceState == null) handleMicrophoneRequest(intent)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleMicrophoneRequest(intent)
    }

    override fun onResume() {
        super.onResume()
        micGranted = hasMicrophone()
    }

    private fun handleMicrophoneRequest(intent: Intent) {
        if (intent.getBooleanExtra(EXTRA_REQUEST_MIC, false)) {
            intent.removeExtra(EXTRA_REQUEST_MIC)
            requestMicrophone()
        }
    }

    private fun requestMicrophone() {
        if (hasMicrophone()) return
        couldExplainMic = shouldShowRequestPermissionRationale(Manifest.permission.RECORD_AUDIO)
        micPermission.launch(Manifest.permission.RECORD_AUDIO)
    }

    private fun hasMicrophone() =
        checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED

    companion object {
        const val EXTRA_REQUEST_MIC = "request_mic"
    }
}
