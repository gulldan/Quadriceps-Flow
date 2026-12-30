package com.gigaflow.voice.asr

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import android.content.Context
import android.content.pm.ApplicationInfo
import android.os.ParcelFileDescriptor
import java.io.Closeable
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.channels.FileChannel

internal class GigaAmRecognizer private constructor(
    private val ctc: ModelSession,
    private val vad: ModelSession,
) : Closeable {
    // The engine serializes inference. Each ONNX input can borrow this buffer until run() returns.
    private val inputBuffer = ByteBuffer.allocateDirect(MAX_SEGMENT_SAMPLES * Float.SIZE_BYTES)
        .order(ByteOrder.nativeOrder()).asFloatBuffer()

    fun transcribe(samples: FloatArray, sampleRate: Int): String {
        val pcm = resampleTo16k(samples, sampleRate)
        if (pcm.size < FFT_SIZE || pcm.all { it == 0f }) return ""

        val frames = 1 + (pcm.size - FFT_SIZE) / HOP
        val probabilities = FloatArray((frames + 3) / 4)
        // Each independent 10 s window has 1000 mel frames. Its last FFT overlaps
        // the first FFT of the next window by one hop, as in GigaAM.speech_probs.
        for (start in 0..pcm.size - FFT_SIZE step WINDOW) {
            val length = minOf(pcm.size - start, WINDOW + FFT_SIZE - HOP)
            infer(vad, pcm, start, length) { output ->
                val scores = output.floatBuffer
                scores.get(probabilities, start / VAD_STEP, scores.remaining())
            }
        }
        return speechSegments(probabilities, pcm.size).map { range ->
            infer(ctc, pcm, range.first, range.last - range.first + 1) { output ->
                Charsets.UTF_8.decode(output.byteBuffer).toString().trim().replace(WHITESPACE, " ")
            }
        }.filter { it.isNotEmpty() }.joinToString(" ")
    }

    private inline fun <T> infer(
        model: ModelSession, pcm: FloatArray, start: Int, length: Int, read: (OnnxTensor) -> T,
    ): T {
        inputBuffer.clear()
        inputBuffer.put(pcm, start, length)
        inputBuffer.flip()
        OnnxTensor.createTensor(env, inputBuffer, longArrayOf(1, length.toLong())).use { input ->
            model.session.run(mapOf("waveform" to input)).use { result ->
                return read(result[0] as OnnxTensor)
            }
        }
    }

    override fun close() {
        try {
            ctc.close()
        } finally {
            vad.close()
        }
    }

    companion object {
        private const val MODEL_DIR = "gigaam-v4-ctc"
        private const val FFT_SIZE = 320
        private const val HOP = 160
        private const val WINDOW = AsrEngine.SAMPLE_RATE * 10
        private val env = OrtEnvironment.getEnvironment().apply { setTelemetry(false) }

        fun open(context: Context): GigaAmRecognizer {
            val threads = Runtime.getRuntime().availableProcessors().coerceIn(1, 4)
            val vad = openSession(context, "vad.onnx", 1)
            try {
                val ctc = openSession(context, "ctc.int8.onnx", threads)
                try {
                    return GigaAmRecognizer(ctc, vad)
                } catch (t: Throwable) {
                    ctc.close()
                    throw t
                }
            } catch (t: Throwable) {
                vad.close()
                throw t
            }
        }

        private fun openSession(context: Context, name: String, threads: Int): ModelSession {
            val path = "$MODEL_DIR/$name"
            // Other apps can write to external files on Android 10, so release builds ignore them.
            val debuggable = context.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE != 0
            val external = if (debuggable) context.getExternalFilesDir(null)?.resolve("models/$path") else null
            val options = OrtSession.SessionOptions()
            try {
                options.setIntraOpNumThreads(threads)
                val session = if (external != null && external.isFile) {
                    env.createSession(external.absolutePath, options)
                } else {
                    context.assets.openFd(path).use { asset ->
                        ParcelFileDescriptor.AutoCloseInputStream(asset.parcelFileDescriptor).use { stream ->
                            val model = stream.channel.map(FileChannel.MapMode.READ_ONLY, asset.startOffset, asset.length)
                            env.createSession(model, options)
                        }
                    }
                }
                return ModelSession(session, options)
            } catch (t: Throwable) {
                options.close()
                throw t
            }
        }
    }

    // ONNX Runtime requires SessionOptions to stay alive until its session is closed.
    private class ModelSession(val session: OrtSession, val options: OrtSession.SessionOptions) : Closeable {
        override fun close() {
            try {
                session.close()
            } finally {
                options.close()
            }
        }
    }
}

private val WHITESPACE = Regex("\\s+")

internal fun resampleTo16k(samples: FloatArray, sampleRate: Int): FloatArray {
    require(sampleRate > 0) { "Invalid sample rate $sampleRate" }
    val target = AsrEngine.SAMPLE_RATE
    if (sampleRate == target || samples.isEmpty()) return samples
    val length = (samples.size.toLong() * target + sampleRate / 2) / sampleRate
    require(length <= Int.MAX_VALUE) { "Audio is too long to resample" }
    return FloatArray(length.toInt()) { i ->
        val position = i.toLong() * sampleRate
        val left = (position / target).toInt().coerceAtMost(samples.lastIndex)
        val fraction = (position % target).toFloat() / target
        samples[left] + (samples[minOf(left + 1, samples.lastIndex)] - samples[left]) * fraction
    }
}
