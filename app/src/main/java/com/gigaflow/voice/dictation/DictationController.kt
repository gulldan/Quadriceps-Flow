package com.gigaflow.voice.dictation

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.SystemClock
import android.util.Log
import android.widget.Toast
import androidx.core.content.ContextCompat
import com.gigaflow.voice.MainActivity
import com.gigaflow.voice.R
import com.gigaflow.voice.asr.AsrEngine
import com.gigaflow.voice.asr.AudioRecorder
import com.gigaflow.voice.data.AudioStore
import com.gigaflow.voice.data.DictationEntry
import com.gigaflow.voice.data.HistoryStore
import com.gigaflow.voice.data.SettingsStore
import com.gigaflow.voice.overlay.FlowAccessibilityService
import com.gigaflow.voice.overlay.TextInserter
import com.gigaflow.voice.withAppLanguage
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

sealed interface DictationState {
    data object Idle : DictationState

    data object Starting : DictationState
    data object Stopping : DictationState

    /** Recording in progress; [startedAtMs] is SystemClock.elapsedRealtime() at start. */
    data class Recording(val startedAtMs: Long) : DictationState

    data object Processing : DictationState

    /** Recording error (mic busy, etc.) — dismissed with the close button. */
    data class Error(val message: String) : DictationState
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

    private var captureEnd: CompletableDeferred<Boolean>? = null
    private var insertWhenReady = false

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

        val end = CompletableDeferred<Boolean>()
        captureEnd = end
        insertWhenReady = true
        _state.value = DictationState.Starting
        engine.preloadForRecording()
        scope.launch {
            try {
                val samples = try {
                    recorder.capture(end, MAX_DURATION_MS) {
                        withContext(Dispatchers.Main.immediate) {
                            if (!end.isCompleted) _state.value = DictationState.Recording(SystemClock.elapsedRealtime())
                        }
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Log.w(TAG, "Microphone capture failed", e)
                    if (!end.isCompleted) _state.value = DictationState.Error(message(R.string.error_mic_busy))
                    return@launch
                } ?: return@launch
                _state.value = DictationState.Processing
                val durationMs = samples.size * 1000L / AsrEngine.SAMPLE_RATE
                if (durationMs >= MIN_DURATION_MS) {
                    process(samples, durationMs)
                } else if (insertWhenReady) {
                    toast(R.string.toast_too_short)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Could not finish dictation", e)
                _state.value = DictationState.Error(message(R.string.error_recognition))
            } finally {
                captureEnd = null
                insertWhenReady = false
                engine.recordingFinished()
                if (_state.value !is DictationState.Error) _state.value = DictationState.Idle
            }
        }
    }

    fun cancel() {
        if (_state.value is DictationState.Error) _state.value = DictationState.Idle
        if ((_state.value == DictationState.Starting || _state.value is DictationState.Recording) &&
            captureEnd?.complete(false) == true
        ) _state.value = DictationState.Stopping
    }

    fun finish() {
        if (_state.value is DictationState.Recording && captureEnd?.complete(true) == true) {
            _state.value = DictationState.Processing
        }
    }

    /** Save an interrupted recording locally, even if another service instance connects during decoding. */
    fun onServiceDisconnected() {
        insertWhenReady = false
        when (_state.value) {
            DictationState.Starting, is DictationState.Error -> cancel()
            is DictationState.Recording -> finish()
            else -> Unit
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
        } catch (e: CancellationException) {
            throw e
        } catch (t: Exception) {
            Log.e(TAG, "Transcription failed", t)
            toast(if (audioPath == null) R.string.error_recognition else R.string.toast_failed_saved)
            history.add(failedEntry())
            return
        }
        val recognitionMs = SystemClock.elapsedRealtime() - recognizedAt

        if (recognized.isBlank()) {
            toast(if (audioPath == null) R.string.toast_empty_result else R.string.toast_empty_saved)
            history.add(failedEntry())
            return
        }

        // Restore English brand/tech names the ASR rendered phonetically in Cyrillic.
        val text = BrandCorrector.correct(recognized)
        history.add(
            DictationEntry(
                text = text,
                timestampMs = timestampMs,
                durationMs = durationMs,
                recognitionMs = recognitionMs,
                audioPath = audioPath,
            ),
        )

        val prefs = settings.settings.first()
        if (insertWhenReady) {
            FlowAccessibilityService.instance?.let { service ->
                if (TextInserter.insert(service, text, prefs) == TextInserter.Outcome.CLIPBOARD) {
                    toast(R.string.toast_copied)
                }
            }
        }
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
                val text = BrandCorrector.correct(engine.transcribe(File(path)))
                if (text.isBlank()) {
                    toast(R.string.toast_empty_result)
                } else {
                    history.updateText(entry.timestampMs, text)
                    TextInserter.copyToClipboard(context, text)
                    toast(R.string.toast_retry_copied)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (t: Exception) {
                Log.e(TAG, "Retranscribe failed", t)
                toast(R.string.error_recognition)
            } finally {
                _retranscribing.update { it - entry.timestampMs }
            }
        }
    }

    fun deleteEntry(entry: DictationEntry) = deleteEntries(setOf(entry.timestampMs))

    fun deleteEntries(ids: Set<Long>) {
        scope.launch {
            val removed = history.delete(ids)
            withContext(Dispatchers.IO) { removed.forEach { audioStore.delete(it.audioPath) } }
        }
    }

    private fun message(resId: Int): String = context.withAppLanguage().getString(resId)

    private fun toast(resId: Int) {
        Toast.makeText(context, message(resId), Toast.LENGTH_SHORT).show()
    }

    companion object {
        private const val TAG = "DictationController"
        const val MAX_DURATION_MS = 5 * 60 * 1000L
        const val WARN_AFTER_MS = 4 * 60 * 1000L
        private const val MIN_DURATION_MS = 400L
    }
}
