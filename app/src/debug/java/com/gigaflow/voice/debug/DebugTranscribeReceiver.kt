package com.gigaflow.voice.debug

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.SystemClock
import android.util.Log
import com.gigaflow.voice.QuadricepsFlowApp
import com.gigaflow.voice.data.readWave
import com.gigaflow.voice.overlay.FlowAccessibilityService
import com.gigaflow.voice.overlay.TextInserter
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Debug builds only: transcribe a WAV file via an adb broadcast, to exercise the
 * ASR pipeline on an emulator without a microphone:
 *
 * adb shell 'run-as com.gigaflow.voice.debug sh -c "mkdir -p files && cat > files/test.wav"' < test.wav
 * adb shell am broadcast -a com.gigaflow.voice.DEBUG_TRANSCRIBE \
 *   -n com.gigaflow.voice.debug/com.gigaflow.voice.debug.DebugTranscribeReceiver \
 *   --es path /data/data/com.gigaflow.voice.debug/files/test.wav
 *
 * Ordered broadcasts return the full transcript. Timing is logged under QuadricepsFlowDebug.
 */
class DebugTranscribeReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val path = intent.getStringExtra("path")
        if (path.isNullOrBlank()) {
            Log.e(TAG, "DEBUG_TRANSCRIBE: missing --es path")
            return
        }
        val insert = intent.getBooleanExtra("insert", false)
        val ordered = isOrderedBroadcast
        val pending = goAsync()
        CoroutineScope(Dispatchers.Default).launch {
            try {
                val app = QuadricepsFlowApp.from(context)
                val wave = readWave(File(path))
                Log.i(TAG, "DEBUG_TRANSCRIBE: ${wave.samples.size} samples @${wave.sampleRate}Hz")
                val startedAt = SystemClock.elapsedRealtime()
                val recognized = app.asrEngine.transcribe(wave.samples, wave.sampleRate)
                val tookMs = SystemClock.elapsedRealtime() - startedAt
                if (ordered) pending.resultData = recognized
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
