package com.quadricepsflow.voice.debug

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.SystemClock
import android.util.Log
import com.quadricepsflow.voice.QuadricepsFlowApp
import com.quadricepsflow.voice.overlay.FlowAccessibilityService
import com.quadricepsflow.voice.overlay.TextInserter
import com.k2fsa.sherpa.onnx.WaveReader
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Debug builds only: transcribe a WAV file via an adb broadcast, to exercise the
 * ASR pipeline on an emulator without a microphone:
 *
 * adb shell am broadcast -a com.quadricepsflow.voice.DEBUG_TRANSCRIBE \
 *   -n com.quadricepsflow.voice/.debug.DebugTranscribeReceiver \
 *   --es path /storage/emulated/0/Android/data/com.quadricepsflow.voice/files/test.wav
 *
 * Result is in logcat under the QuadricepsFlowDebug tag.
 */
class DebugTranscribeReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val path = intent.getStringExtra("path")
        if (path.isNullOrBlank()) {
            Log.e(TAG, "DEBUG_TRANSCRIBE: missing --es path")
            return
        }
        val insert = intent.getBooleanExtra("insert", false)
        val pending = goAsync()
        CoroutineScope(Dispatchers.Default).launch {
            try {
                val app = QuadricepsFlowApp.from(context)
                val wave = WaveReader.readWave(path)
                Log.i(TAG, "DEBUG_TRANSCRIBE: ${wave.samples.size} samples @${wave.sampleRate}Hz")
                val startedAt = SystemClock.elapsedRealtime()
                val recognized = app.asrEngine.transcribe(wave.samples, wave.sampleRate)
                val tookMs = SystemClock.elapsedRealtime() - startedAt
                Log.i(TAG, "DEBUG_TRANSCRIBE OK (${tookMs}ms): $recognized")

                // --ez insert true: additionally verify insertion into the active field.
                if (insert) {
                    val service = FlowAccessibilityService.instance
                    if (service == null) {
                        Log.e(TAG, "DEBUG_INSERT: accessibility service not running")
                    } else {
                        val prefs = app.settingsStore.settings.first()
                        val outcome = withContext(Dispatchers.Main) {
                            TextInserter.insert(service, recognized, prefs)
                        }
                        Log.i(TAG, "DEBUG_INSERT outcome=$outcome")
                    }
                }
            } catch (t: Throwable) {
                Log.e(TAG, "DEBUG broadcast FAILED", t)
            } finally {
                pending.finish()
            }
        }
    }

    private companion object {
        const val TAG = "QuadricepsFlowDebug"
    }
}
