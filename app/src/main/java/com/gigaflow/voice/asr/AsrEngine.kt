package com.gigaflow.voice.asr

import android.content.Context
import android.os.Process
import android.util.Log
import com.k2fsa.sherpa.onnx.FeatureConfig
import com.k2fsa.sherpa.onnx.OfflineModelConfig
import com.k2fsa.sherpa.onnx.OfflineRecognizer
import com.k2fsa.sherpa.onnx.OfflineRecognizerConfig
import com.k2fsa.sherpa.onnx.OfflineTransducerModelConfig
import java.io.File
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * Wrapper around sherpa-onnx OfflineRecognizer with the GigaAM v3 model (NeMo transducer + punctuation).
 *
 * Configuration matches the C++ server in this repository (src/recognizer.cpp):
 * model_type=nemo_transducer, decoding=greedy_search, sample_rate=16000, feature_dim=64.
 *
 * The model is looked up first in external files (so it can be updated without rebuilding
 * the APK), then in the APK assets (the default path).
 */
class AsrEngine(private val context: Context) {

    sealed interface State {
        data object NotLoaded : State
        data object Loading : State
        data object Ready : State
        data class Error(val message: String) : State
    }

    private val _state = MutableStateFlow<State>(State.NotLoaded)
    val state: StateFlow<State> = _state

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val loadMutex = Mutex()
    private val decodeMutex = Mutex()
    private val releaseScheduleLock = Any()
    private var scheduledRelease: Job? = null
    private var uiHiddenRecycle: Job? = null
    private val activeOperations = AtomicInteger()

    @Volatile
    private var uiVisible = false

    @Volatile
    private var nativeMemoryWasUsed = false

    @Volatile
    private var releasing = false

    @Volatile
    private var recognizer: OfflineRecognizer? = null

    /** Non-blocking model warm-up for an explicit retry from the main screen. */
    fun preload() {
        preload(MODEL_IDLE_TIMEOUT_MS)
    }

    /** Keeps the model available for the maximum possible recording duration. */
    fun preloadForRecording() {
        preload(PRELOAD_FOR_RECORDING_TIMEOUT_MS)
    }

    private fun preload(releaseAfterMs: Long) {
        scheduleRelease(releaseAfterMs)
        // Increment before launching so an idle-release job that is already finishing
        // cannot recycle the process between the user's tap and this coroutine starting.
        activeOperations.incrementAndGet()
        scope.launch {
            try {
                runCatching { ensureLoaded() }
            } finally {
                activeOperations.decrementAndGet()
            }
        }
    }

    /** Releases the large native recognizer after a short period without transcription. */
    fun releaseAfterIdle() {
        scheduleRelease(MODEL_IDLE_TIMEOUT_MS)
    }

    /** Prevents process recycling while the app's own screen is visible. */
    fun setUiVisible(visible: Boolean) {
        uiVisible = visible
        synchronized(releaseScheduleLock) {
            uiHiddenRecycle?.cancel()
            uiHiddenRecycle = if (visible) {
                null
            } else {
                scope.launch {
                    // Avoid recycling between onStop/onStart during a configuration change.
                    delay(UI_HIDDEN_RECYCLE_GRACE_MS)
                    recycleProcessIfSafe()
                }
            }
        }
    }

    private suspend fun ensureLoaded(): OfflineRecognizer = loadMutex.withLock {
        recognizer?.let { return it }
        _state.value = State.Loading
        try {
            val created = withContext(Dispatchers.IO) { createRecognizer() }
            recognizer = created
            nativeMemoryWasUsed = true
            _state.value = State.Ready
            created
        } catch (t: Throwable) {
            Log.e(TAG, "Failed to load GigaAM v3 model", t)
            _state.value = State.Error(t.message ?: "не удалось загрузить модель")
            throw t
        }
    }

    private fun createRecognizer(): OfflineRecognizer {
        // ORT intra-op threads are best kept on the "big" cluster rather than spread across all cores.
        // On a heterogeneous big.LITTLE SoC, scaling to 8 regresses: the LITTLE cores stall the
        // intra-op barrier and add synchronization overhead. The sweet spot is 3-4 (measured on device);
        // coerceIn(2, 4) yields 4 on a flagship and never drops to 1 on weaker hardware.
        val numThreads = Runtime.getRuntime().availableProcessors().coerceIn(2, 4)

        val externalDir = File(context.getExternalFilesDir(null), "models/$MODEL_DIR")
        val useExternal = MODEL_FILES.all { File(externalDir, it).isFile }

        fun path(file: String): String =
            if (useExternal) File(externalDir, file).absolutePath else "$MODEL_DIR/$file"

        val config = OfflineRecognizerConfig(
            featConfig = FeatureConfig(sampleRate = SAMPLE_RATE, featureDim = FEATURE_DIM),
            modelConfig = OfflineModelConfig(
                transducer = OfflineTransducerModelConfig(
                    encoder = path("encoder.int8.onnx"),
                    decoder = path("decoder.onnx"),
                    joiner = path("joiner.onnx"),
                ),
                tokens = path("tokens.txt"),
                modelType = "nemo_transducer",
                numThreads = numThreads,
                provider = "cpu",
                debug = false,
            ),
            decodingMethod = "greedy_search",
        )

        Log.i(TAG, "Loading GigaAM v3 (${if (useExternal) "external" else "assets"}, threads=$numThreads)")
        val startMs = System.currentTimeMillis()
        val rec = OfflineRecognizer(
            assetManager = if (useExternal) null else context.assets,
            config = config,
        )
        Log.i(TAG, "Model loaded in ${System.currentTimeMillis() - startMs} ms")
        return rec
    }

    /**
     * Transcribes mono PCM float32 [-1;1]. Thread-safe; concurrent calls are
     * serialized (there is a single recognizer, and only one dictation at a time).
     */
    suspend fun transcribe(samples: FloatArray, sampleRate: Int = SAMPLE_RATE): String {
        activeOperations.incrementAndGet()
        cancelScheduledRelease()
        try {
            return decodeMutex.withLock {
                // Loading and decoding share this lock with idle release so a recognizer
                // cannot be destroyed between ensureLoaded() and its first use.
                val rec = ensureLoaded()
                withContext(Dispatchers.Default) {
                    val stream = rec.createStream()
                    try {
                        stream.acceptWaveform(samples, sampleRate)
                        rec.decode(stream)
                        rec.getResult(stream).text.trim()
                    } finally {
                        stream.release()
                    }
                }
            }
        } finally {
            activeOperations.decrementAndGet()
            releaseAfterIdle()
        }
    }

    private fun scheduleRelease(delayMs: Long) {
        synchronized(releaseScheduleLock) {
            scheduledRelease?.cancel()
            scheduledRelease = scope.launch {
                delay(delayMs)
                releaseRecognizer()
            }
        }
    }

    private fun cancelScheduledRelease() {
        synchronized(releaseScheduleLock) {
            scheduledRelease?.cancel()
            scheduledRelease = null
        }
    }

    private suspend fun releaseRecognizer() {
        decodeMutex.withLock {
            loadMutex.withLock {
                val loaded = recognizer
                if (loaded != null) {
                    recognizer = null
                    _state.value = State.NotLoaded
                    // Once native destruction starts, finish it even if a new transcription
                    // cancels the idle job; that transcription will wait and reload cleanly.
                    releasing = true
                    try {
                        withContext(NonCancellable + Dispatchers.IO) { loaded.release() }
                    } finally {
                        releasing = false
                    }
                    Log.i(TAG, "Model released after idle timeout")
                    recycleProcessIfSafe()
                }
            }
        }
    }

    /**
     * ONNX Runtime returns the recognizer but its allocator retains hundreds of MB of
     * freed pages. Recycling the background-only accessibility process returns those
     * pages to Android; AccessibilityManager immediately binds the enabled service again.
     */
    private fun recycleProcessIfSafe() {
        if (!nativeMemoryWasUsed || recognizer != null || releasing || uiVisible) return
        if (activeOperations.get() != 0) return
        Log.i(TAG, "Recycling idle background process to reclaim native memory")
        Process.killProcess(Process.myPid())
    }

    companion object {
        private const val TAG = "AsrEngine"
        const val SAMPLE_RATE = 16_000
        private const val FEATURE_DIM = 64
        private const val MODEL_IDLE_TIMEOUT_MS = 30_000L
        private const val PRELOAD_FOR_RECORDING_TIMEOUT_MS = 6 * 60_000L
        private const val UI_HIDDEN_RECYCLE_GRACE_MS = 1_000L
        private const val MODEL_DIR = "sherpa-onnx-nemo-transducer-punct-giga-am-v3-russian-2025-12-16"
        private val MODEL_FILES =
            listOf("encoder.int8.onnx", "decoder.onnx", "joiner.onnx", "tokens.txt")
    }
}
