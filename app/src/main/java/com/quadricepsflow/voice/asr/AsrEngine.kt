package com.quadricepsflow.voice.asr

import android.content.Context
import android.util.Log
import com.k2fsa.sherpa.onnx.FeatureConfig
import com.k2fsa.sherpa.onnx.OfflineModelConfig
import com.k2fsa.sherpa.onnx.OfflineRecognizer
import com.k2fsa.sherpa.onnx.OfflineRecognizerConfig
import com.k2fsa.sherpa.onnx.OfflineTransducerModelConfig
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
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

    @Volatile
    private var recognizer: OfflineRecognizer? = null

    /** Non-blocking model warm-up. */
    fun preload() {
        if (recognizer != null) return
        scope.launch { runCatching { ensureLoaded() } }
    }

    private suspend fun ensureLoaded(): OfflineRecognizer = loadMutex.withLock {
        recognizer?.let { return it }
        _state.value = State.Loading
        try {
            val created = withContext(Dispatchers.IO) { createRecognizer() }
            recognizer = created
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
        val rec = ensureLoaded()
        return decodeMutex.withLock {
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
    }

    companion object {
        private const val TAG = "AsrEngine"
        const val SAMPLE_RATE = 16_000
        private const val FEATURE_DIM = 64
        private const val MODEL_DIR = "sherpa-onnx-nemo-transducer-punct-giga-am-v3-russian-2025-12-16"
        private val MODEL_FILES =
            listOf("encoder.int8.onnx", "decoder.onnx", "joiner.onnx", "tokens.txt")
    }
}
