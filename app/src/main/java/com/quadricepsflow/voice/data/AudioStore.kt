package com.quadricepsflow.voice.data

import java.io.File
import java.io.FileOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Stores dictation audio as WAV (16-bit PCM mono) so it can be transcribed again
 * from history (like "Retry Transcript" in Wispr Flow).
 * Only the [maxFiles] most recent recordings are kept — older files are deleted.
 *
 * No Android dependencies — covered by unit tests (AudioStoreTest).
 */
class AudioStore(
    private val dir: File,
    private val maxFiles: Int = DEFAULT_MAX_FILES,
) {

    /** Saves float [-1;1] samples as WAV and returns the file. */
    fun save(samples: FloatArray, sampleRate: Int, timestampMs: Long): File {
        dir.mkdirs()
        val file = File(dir, "$timestampMs.wav")

        val dataSize = samples.size * 2
        val buffer = ByteBuffer.allocate(WAV_HEADER_SIZE + dataSize)
            .order(ByteOrder.LITTLE_ENDIAN)

        buffer.put("RIFF".toByteArray(Charsets.US_ASCII))
        buffer.putInt(36 + dataSize)
        buffer.put("WAVE".toByteArray(Charsets.US_ASCII))
        buffer.put("fmt ".toByteArray(Charsets.US_ASCII))
        buffer.putInt(16) // fmt chunk size
        buffer.putShort(1) // PCM
        buffer.putShort(1) // mono
        buffer.putInt(sampleRate)
        buffer.putInt(sampleRate * 2) // byte rate
        buffer.putShort(2) // block align
        buffer.putShort(16) // bits per sample
        buffer.put("data".toByteArray(Charsets.US_ASCII))
        buffer.putInt(dataSize)
        for (s in samples) {
            val v = (s.coerceIn(-1f, 1f) * Short.MAX_VALUE).toInt()
            buffer.putShort(v.toShort())
        }

        FileOutputStream(file).use { it.write(buffer.array()) }
        trim()
        return file
    }

    fun delete(path: String?) {
        if (path != null) File(path).delete()
    }

    fun deleteAll() {
        dir.listFiles()?.forEach { it.delete() }
    }

    /** Deletes the oldest recordings beyond the limit (filenames are timestamps). */
    private fun trim() {
        val files = dir.listFiles { f -> f.extension == "wav" } ?: return
        files.sortedByDescending { it.name }
            .drop(maxFiles)
            .forEach { it.delete() }
    }

    companion object {
        const val DEFAULT_MAX_FILES = 20
        private const val WAV_HEADER_SIZE = 44
    }
}
