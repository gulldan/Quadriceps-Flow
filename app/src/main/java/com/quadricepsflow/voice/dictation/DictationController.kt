package com.quadricepsflow.voice.dictation

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioManager
import android.media.ToneGenerator
import android.os.SystemClock
import android.util.Log
import android.widget.Toast
import androidx.core.content.ContextCompat
import com.quadricepsflow.voice.MainActivity
import com.quadricepsflow.voice.R
import com.quadricepsflow.voice.asr.AsrEngine
import com.quadricepsflow.voice.asr.AudioRecorder
import com.quadricepsflow.voice.data.AudioStore
import com.quadricepsflow.voice.data.DictationEntry
import com.quadricepsflow.voice.data.HistoryStore
import com.quadricepsflow.voice.data.SettingsStore
import com.quadricepsflow.voice.overlay.FlowAccessibilityService
import com.quadricepsflow.voice.overlay.TextInserter
import com.k2fsa.sherpa.onnx.WaveReader
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

sealed interface DictationState {
    data object Idle : DictationState

    /** Recording in progress; [startedAtMs] is SystemClock.elapsedRealtime() at start. */
    data class Recording(val startedAtMs: Long) : DictationState

    data object Processing : DictationState

    /** Recording error (mic busy, etc.) — dismissed with the close button. */
    data class Error(val message: String, val canRetry: Boolean = false) : DictationState
}

/**
 * Dictation state and flow (similar to Wispr Flow):
 * tap the bubble → record → ✓ → recognize → insert into the active field.
 *
 * Every dictation's audio is saved ([AudioStore]); failed recognitions land in
 * history as "failed" and can be transcribed again — see [retranscribe].
 * Recording is hard-capped at 5 minutes.
 */
class DictationController(
    private val context: Context,
    private val engine: AsrEngine,
    private val history: HistoryStore,
    private val settings: SettingsStore,
    private val audioStore: AudioStore,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val recorder = AudioRecorder()

    private val _state = MutableStateFlow<DictationState>(DictationState.Idle)
    val state: StateFlow<DictationState> = _state

    /** Loudness envelope for the waveform in the recording pill. */
    val amplitude: StateFlow<Float> = recorder.amplitude

    /** History entries currently being re-transcribed (drives the UI spinner). */
    private val _retranscribing = MutableStateFlow<Set<Long>>(emptySet())
    val retranscribing: StateFlow<Set<Long>> = _retranscribing

    private var maxDurationJob: Job? = null

    /** Bubble tap: start recording or finish the current one. */
    fun toggle() {
        when (_state.value) {
            is DictationState.Idle -> start()
            is DictationState.Recording -> finish()
            is DictationState.Error -> cancel()
            is DictationState.Processing -> Unit
        }
    }

    fun start() {
        if (_state.value !is DictationState.Idle) return

        if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO)
            != PackageManager.PERMISSION_GRANTED
        ) {
            toast(R.string.toast_no_mic)
            context.startActivity(
                Intent(context, MainActivity::class.java)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    .putExtra(MainActivity.EXTRA_REQUEST_MIC, true),
            )
            return
        }

        // Warm up the model in parallel with recording: it is usually ready by the time "✓" is tapped.
        engine.preload()

        // Show the recording pill immediately. Microphone init (AudioRecord.build +
        // startRecording, audio-HAL warm-up) and the start tone run on a background thread:
        // on the main thread they blocked a frame and the pill animated in with stutters.
        _state.value = DictationState.Recording(SystemClock.elapsedRealtime())
        maxDurationJob = scope.launch {
            delay(MAX_DURATION_MS)
            finish()
        }
        scope.launch {
            val started = withContext(Dispatchers.IO) { recorder.start() }
            if (started) {
                playStartCue()
            } else {
                maxDurationJob?.cancel()
                _state.value = DictationState.Error(context.getString(R.string.error_mic_busy))
            }
        }
    }

    fun cancel() {
        maxDurationJob?.cancel()
        if (_state.value is DictationState.Recording) {
            scope.launch { recorder.cancel() }
        }
        _state.value = DictationState.Idle
    }

    fun finish() {
        if (_state.value !is DictationState.Recording) return
        maxDurationJob?.cancel()
        _state.value = DictationState.Processing

        scope.launch {
            val samples = recorder.stop()
            val durationMs = samples.size * 1000L / AsrEngine.SAMPLE_RATE
            if (durationMs < MIN_DURATION_MS) {
                toast(R.string.toast_too_short)
                _state.value = DictationState.Idle
                return@launch
            }
            process(samples, durationMs)
        }
    }

    private suspend fun process(samples: FloatArray, durationMs: Long) {
        val timestampMs = System.currentTimeMillis()
        // Save the audio before recognition: even on failure it can be transcribed again.
        val audioPath = withContext(Dispatchers.IO) {
            runCatching { audioStore.save(samples, AsrEngine.SAMPLE_RATE, timestampMs) }
                .onFailure { Log.e(TAG, "Failed to save audio", it) }
                .getOrNull()?.absolutePath
        }

        fun failedEntry() = DictationEntry(
            text = "",
            timestampMs = timestampMs,
            durationMs = durationMs,
            recognitionMs = 0,
            audioPath = audioPath,
            ok = false,
        )

        val recognizedAt = SystemClock.elapsedRealtime()
        val recognized = try {
            engine.transcribe(samples)
        } catch (t: Throwable) {
            Log.e(TAG, "Transcription failed", t)
            toast(R.string.toast_failed_saved)
            history.add(failedEntry())
            _state.value = DictationState.Idle
            return
        }
        val recognitionMs = SystemClock.elapsedRealtime() - recognizedAt

        if (recognized.isBlank()) {
            toast(R.string.toast_empty_saved)
            history.add(failedEntry())
            _state.value = DictationState.Idle
            return
        }

        // Restore English brand/tech names the ASR rendered phonetically in Cyrillic.
        val text = BrandCorrector.correct(recognized)
        val prefs = settings.settings.first()
        val service = FlowAccessibilityService.instance
        val outcome = if (service != null) {
            TextInserter.insert(service, text, prefs)
        } else {
            TextInserter.copyToClipboard(context, text)
            TextInserter.Outcome.CLIPBOARD
        }
        if (outcome == TextInserter.Outcome.CLIPBOARD) {
            toast(R.string.toast_copied)
        }

        history.add(
            DictationEntry(
                text = text,
                timestampMs = timestampMs,
                durationMs = durationMs,
                recognitionMs = recognitionMs,
                audioPath = audioPath,
            ),
        )
        _state.value = DictationState.Idle
    }

    /**
     * "Transcribe again" from history: reads the saved WAV, runs it through the model,
     * updates the entry, and puts the result on the clipboard.
     */
    fun retranscribe(entry: DictationEntry) {
        val path = entry.audioPath
        if (path == null || !File(path).isFile) {
            toast(R.string.toast_audio_missing)
            return
        }
        if (entry.timestampMs in _retranscribing.value) return
        _retranscribing.update { it + entry.timestampMs }

        scope.launch {
            try {
                val wave = withContext(Dispatchers.IO) { WaveReader.readWave(path) }
                val text = BrandCorrector.correct(engine.transcribe(wave.samples, wave.sampleRate))
                if (text.isBlank()) {
                    toast(R.string.toast_empty_result)
                } else {
                    history.updateText(entry.timestampMs, text)
                    TextInserter.copyToClipboard(context, text)
                    toast(R.string.toast_retry_copied)
                }
            } catch (t: Throwable) {
                Log.e(TAG, "Retranscribe failed", t)
                toast(R.string.error_recognition)
            } finally {
                _retranscribing.update { it - entry.timestampMs }
            }
        }
    }

    fun deleteEntry(entry: DictationEntry) {
        scope.launch {
            history.delete(entry.timestampMs)?.audioPath?.let { path ->
                withContext(Dispatchers.IO) { audioStore.delete(path) }
            }
        }
    }

    fun clearHistory() {
        scope.launch {
            history.clear()
            withContext(Dispatchers.IO) { audioStore.deleteAll() }
        }
    }

    private fun playStartCue() = runCatching {
        val tone = ToneGenerator(AudioManager.STREAM_NOTIFICATION, START_CUE_VOLUME)
        tone.startTone(ToneGenerator.TONE_PROP_BEEP, 80)
        scope.launch {
            delay(250)
            tone.release()
        }
    }

    private fun toast(resId: Int) {
        Toast.makeText(context, resId, Toast.LENGTH_SHORT).show()
    }

    companion object {
        private const val TAG = "DictationController"
        const val MAX_DURATION_MS = 5 * 60 * 1000L
        const val WARN_AFTER_MS = 4 * 60 * 1000L
        private const val MIN_DURATION_MS = 400L
        private const val START_CUE_VOLUME = 60
    }
}
