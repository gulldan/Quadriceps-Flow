package com.gigaflow.voice.asr

import android.content.Context
import android.os.SystemClock
import android.util.Log
import com.gigaflow.voice.data.readWave
import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** Owns the GigaAM sessions. Loading, decoding and closing have a single owner at a time. */
class AsrEngine(private val context: Context) {
    sealed interface State {
        data object NotLoaded : State
        data object Loading : State
        data object Ready : State
        data object Error : State
    }

    private val _state = MutableStateFlow<State>(State.NotLoaded)
    val state: StateFlow<State> = _state
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val modelLock = Mutex()
    private var recognizer: GigaAmRecognizer? = null
    private var idleRelease: Job? = null
    private var recording = false

    fun preload() {
        scope.launch {
            try {
                withRecognizer { }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                // The loading error is already published to the UI.
            }
        }
    }

    @Synchronized
    fun preloadForRecording() {
        recording = true
        cancelIdleRelease()
        preload()
    }

    @Synchronized
    fun recordingFinished() {
        recording = false
        scheduleIdleRelease()
    }

    suspend fun transcribe(samples: FloatArray, sampleRate: Int = SAMPLE_RATE): String =
        withRecognizer { it.transcribe(samples, sampleRate) }

    /** Queued history retries wait before reading their WAV into memory. */
    suspend fun transcribe(file: File): String = withRecognizer { model ->
        val wave = withContext(Dispatchers.IO) { readWave(file) }
        model.transcribe(wave.samples, wave.sampleRate)
    }

    private suspend fun <T> withRecognizer(block: suspend (GigaAmRecognizer) -> T): T {
        cancelIdleRelease()
        try {
            return withContext(Dispatchers.Default) {
                modelLock.withLock { block(recognizer ?: load()) }
            }
        } finally {
            scheduleIdleRelease()
        }
    }

    private fun load(): GigaAmRecognizer {
        _state.value = State.Loading
        try {
            val started = SystemClock.elapsedRealtime()
            val created = GigaAmRecognizer.open(context)
            recognizer = created
            _state.value = State.Ready
            Log.i(TAG, "GigaAM v4 and VAD loaded in ${SystemClock.elapsedRealtime() - started} ms")
            return created
        } catch (e: Exception) {
            _state.value = State.Error
            Log.e(TAG, "Failed to load GigaAM v4 or VAD", e)
            throw e
        }
    }

    @Synchronized
    private fun cancelIdleRelease() {
        idleRelease?.cancel()
        idleRelease = null
    }

    @Synchronized
    private fun scheduleIdleRelease() {
        if (recording) return
        cancelIdleRelease()
        idleRelease = scope.launch {
            delay(MODEL_IDLE_TIMEOUT_MS)
            modelLock.withLock {
                val loaded = recognizer ?: return@withLock
                recognizer = null
                try {
                    loaded.close()
                    NativeHeap.releaseUnusedPages()
                } finally {
                    _state.value = State.NotLoaded
                }
                Log.i(TAG, "Model released after idle timeout")
            }
        }
    }

    companion object {
        private const val TAG = "AsrEngine"
        const val SAMPLE_RATE = 16_000
        private const val MODEL_IDLE_TIMEOUT_MS = 30_000L
    }
}

// A large ONNX session can leave hundreds of MiB in the Android allocator after close().
private object NativeHeap {
    init {
        System.loadLibrary("flow_memory")
    }

    external fun releaseUnusedPages()
}
