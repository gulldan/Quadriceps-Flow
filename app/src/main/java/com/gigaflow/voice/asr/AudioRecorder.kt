package com.gigaflow.voice.asr

import android.annotation.SuppressLint
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.util.Log
import kotlin.math.min
import kotlin.math.sqrt
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.selects.select
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/** A capture owns one AudioRecord until its reader has stopped and the microphone is released. */
internal class AudioRecorder(private val io: CoroutineDispatcher = Dispatchers.IO) {
    private val level = MutableStateFlow(0f)
    val amplitude: StateFlow<Float> = level

    /** Returns PCM for an accepted recording and discards cancelled PCM without converting it. */
    @SuppressLint("MissingPermission")
    suspend fun capture(
        keepAudio: Deferred<Boolean>,
        maxDurationMs: Long,
        onStarted: suspend () -> Unit,
    ): FloatArray? = withContext(io) {
        if (keepAudio.isCompleted) return@withContext null
        val minBuffer = AudioRecord.getMinBufferSize(RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
        val mic = AudioRecord.Builder()
            .setAudioSource(MediaRecorder.AudioSource.VOICE_RECOGNITION)
            .setAudioFormat(
                AudioFormat.Builder()
                    .setSampleRate(RATE)
                    .setChannelMask(AudioFormat.CHANNEL_IN_MONO)
                    .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                    .build(),
            )
            .setBufferSizeInBytes(maxOf(minBuffer * 4, RATE))
            .build()
        val chunks = try {
            check(mic.state == AudioRecord.STATE_INITIALIZED)
            if (keepAudio.isCompleted) return@withContext null
            mic.startRecording()
            check(mic.recordingState == AudioRecord.RECORDSTATE_RECORDING)
            onStarted()
            readPcm(
                keepAudio, maxDurationMs,
                read = { buffer, count -> mic.read(buffer, 0, count) },
                onLevel = { level.value = it },
                stop = {
                    try {
                        mic.stop()
                    } catch (e: IllegalStateException) {
                        Log.w("AudioRecorder", "Microphone already stopped", e)
                    }
                },
            )
        } finally {
            try {
                mic.release()
            } finally {
                level.value = 0f
            }
        }
        if (chunks == null) return@withContext null
        val samples = FloatArray(chunks.sumOf { it.size })
        var offset = 0
        for (chunk in chunks) for (sample in chunk) samples[offset++] = sample / 32768f
        samples
    }
}

private const val RATE = AsrEngine.SAMPLE_RATE

/** Stop the hardware before joining its blocking reader. Cancelling discards the PCM chunks. */
internal suspend fun readPcm(
    keepAudio: Deferred<Boolean>,
    maxDurationMs: Long,
    read: (ShortArray, Int) -> Int,
    onLevel: (Float) -> Unit,
    stop: () -> Unit,
): List<ShortArray>? = coroutineScope {
    val chunks = ArrayList<ShortArray>()
    val reader = async {
        val limit = (maxDurationMs * RATE / 1000).toInt()
        val buffer = ShortArray(RATE / 20)
        var size = 0
        while (isActive && size < limit) {
            val count = read(buffer, min(buffer.size, limit - size))
            if (count <= 0 && !isActive) break
            check(count > 0) { "AudioRecord.read returned $count" }
            chunks.add(buffer.copyOf(count))
            size += count
            var sum = 0.0
            for (i in 0 until count) {
                val sample = buffer[i] / 32768.0
                sum += sample * sample
            }
            onLevel(min(1f, sqrt(sum / count).toFloat() * 14f))
        }
    }
    val keep = try {
        withTimeoutOrNull(maxDurationMs) {
            select {
                keepAudio.onAwait { it }
                reader.onAwait { true }
            }
        } ?: true
    } finally {
        reader.cancel()
        stop()
    }
    if (keep) chunks else null
}
