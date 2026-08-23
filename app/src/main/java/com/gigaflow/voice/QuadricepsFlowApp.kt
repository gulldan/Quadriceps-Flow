package com.gigaflow.voice

import android.app.Application
import android.util.Log
import com.gigaflow.voice.asr.AsrEngine
import com.gigaflow.voice.data.AudioStore
import com.gigaflow.voice.data.HistoryStore
import com.gigaflow.voice.data.LegacyStorageCleaner
import com.gigaflow.voice.data.SettingsStore
import com.gigaflow.voice.dictation.DictationController
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * Application composition root. All dependencies are created here by hand —
 * the graph is small enough that a DI framework is unnecessary.
 */
class QuadricepsFlowApp : Application() {

    private val applicationScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    lateinit var asrEngine: AsrEngine
        private set
    lateinit var historyStore: HistoryStore
        private set
    lateinit var settingsStore: SettingsStore
        private set
    lateinit var dictationController: DictationController
        private set

    override fun onCreate() {
        super.onCreate()
        applicationScope.launch {
            val removedBytes = LegacyStorageCleaner.clean(filesDir, cacheDir)
            if (removedBytes > 0) {
                Log.i(TAG, "Removed $removedBytes bytes of unused legacy LLM data")
            }
        }
        asrEngine = AsrEngine(this)
        settingsStore = SettingsStore(this)
        historyStore = HistoryStore(this)
        dictationController = DictationController(
            context = this,
            engine = asrEngine,
            history = historyStore,
            settings = settingsStore,
            audioStore = AudioStore(File(filesDir, "recordings")),
        )
    }

    companion object {
        private const val TAG = "QuadricepsFlowApp"

        fun from(context: android.content.Context): QuadricepsFlowApp =
            context.applicationContext as QuadricepsFlowApp
    }
}
