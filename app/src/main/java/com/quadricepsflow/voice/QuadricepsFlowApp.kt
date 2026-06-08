package com.quadricepsflow.voice

import android.app.Application
import com.quadricepsflow.voice.asr.AsrEngine
import com.quadricepsflow.voice.data.AudioStore
import com.quadricepsflow.voice.data.HistoryStore
import com.quadricepsflow.voice.data.SettingsStore
import com.quadricepsflow.voice.dictation.DictationController
import java.io.File

/**
 * Application composition root. All dependencies are created here by hand —
 * the graph is small enough that a DI framework is unnecessary.
 */
class QuadricepsFlowApp : Application() {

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
        fun from(context: android.content.Context): QuadricepsFlowApp =
            context.applicationContext as QuadricepsFlowApp
    }
}
