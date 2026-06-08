package com.quadricepsflow.voice.asr

import android.annotation.SuppressLint
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.util.Log
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.min
import kotlin.math.sqrt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.withContext

/**
 * Microphone capture: 16 kHz, mono, PCM16 — exactly the GigaAM input format.
 * The whole recording is buffered in memory (no streaming recognition is used);
 * 5 minutes is about 9.6 MB, and DictationController enforces the duration limit.
 */
class AudioRecorder {

    /** Loudness envelope 0..1 for drawing the waveform (updated roughly every 50 ms). */
    private val _amplitude = MutableStateFlow(0f)
    val amplitude: StateFlow<Float> = _amplitude

    private val recording = AtomicBoolean(false)
    private var record: AudioRecord? = null
    private var readThread: Thread? = null
    private val chunks = ArrayList<ShortArray>()

    val isRecording: Boolean get() = recording.get()

    /** @return false if the microphone could not be acquired (e.g. permission missing). */
    @SuppressLint("MissingPermission")
    fun start(): Boolean {
        if (!recording.compareAndSet(false, true)) return true

        val minBuffer = AudioRecord.getMinBufferSize(
            AsrEngine.SAMPLE_RATE,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT,
        )
        val rec = try {
            AudioRecord.Builder()
                .setAudioSource(MediaRecorder.AudioSource.VOICE_RECOGNITION)
                .setAudioFormat(
                    AudioFormat.Builder()
                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .setSampleRate(AsrEngine.SAMPLE_RATE)
                        .setChannelMask(AudioFormat.CHANNEL_IN_MONO)
                        .build(),
                )
                .setBufferSizeInBytes(maxOf(minBuffer * 4, AsrEngine.SAMPLE_RATE)) // >= 0.5 s
                .build()
        } catch (t: Throwable) {
            Log.e(TAG, "AudioRecord init failed", t)
            recording.set(false)
            return false
        }

        if (rec.state != AudioRecord.STATE_INITIALIZED) {
            rec.release()
            recording.set(false)
            return false
        }

        synchronized(chunks) { chunks.clear() }
        record = rec
        rec.startRecording()
        if (rec.recordingState != AudioRecord.RECORDSTATE_RECORDING) {
            Log.e(TAG, "startRecording failed (mic busy?)")
            rec.release()
            record = null
            recording.set(false)
            return false
        }

        readThread = Thread({ readLoop(rec) }, "quadriceps-audio").also { it.start() }
        return true
    }

    private fun readLoop(rec: AudioRecord) {
        val buf = ShortArray(CHUNK_SAMPLES)
        while (recording.get()) {
            val n = rec.read(buf, 0, buf.size)
            if (n <= 0) continue
            synchronized(chunks) { chunks.add(buf.copyOf(n)) }

            // Chunk RMS -> level 0..1 (with slight gain so speech is visible).
            var sum = 0.0
            for (i in 0 until n) {
                val v = buf[i] / 32768.0
                sum += v * v
            }
            val rms = sqrt(sum / n).toFloat()
            _amplitude.value = min(1f, rms * 14f)
        }
    }

    /** Stops recording and returns the whole recording as float32 [-1;1]. */
    suspend fun stop(): FloatArray = withContext(Dispatchers.IO) {
        recording.set(false)
        readThread?.join(1_000)
        readThread = null
        record?.run {
            runCatching { stop() }
            release()
        }
        record = null
        _amplitude.value = 0f

        val parts = synchronized(chunks) { chunks.toList().also { chunks.clear() } }
        val total = parts.sumOf { it.size }
        val out = FloatArray(total)
        var pos = 0
        for (part in parts) {
            for (s in part) out[pos++] = s / 32768f
        }
        out
    }

    /** Stops recording and discards what was captured. */
    suspend fun cancel() {
        stop()
    }

    companion object {
        private const val TAG = "AudioRecorder"
        private const val CHUNK_SAMPLES = 800 // 50 ms at 16 kHz
    }
}
