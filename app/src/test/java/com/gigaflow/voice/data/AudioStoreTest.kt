package com.gigaflow.voice.data

import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertArrayEquals
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows

class AudioStoreTest {

    private lateinit var dir: File
    private lateinit var store: AudioStore

    @BeforeEach
    fun setUp() {
        dir = File.createTempFile("audio", "").apply {
            delete()
            mkdirs()
        }
        store = AudioStore(dir, maxFiles = 3)
    }

    @AfterEach
    fun tearDown() {
        dir.deleteRecursively()
    }

    @Test
    fun `writes valid wav header and pcm data`() {
        val samples = floatArrayOf(0f, 0.5f, -0.5f, 1f, -1f)
        val file = store.save(samples, sampleRate = 16_000, timestampMs = 42)

        val bytes = file.readBytes()
        assertEquals(44 + samples.size * 2, bytes.size)
        assertEquals("RIFF", String(bytes, 0, 4, Charsets.US_ASCII))
        assertEquals("WAVE", String(bytes, 8, 4, Charsets.US_ASCII))

        val buf = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        assertEquals(16_000, buf.getInt(24)) // sample rate
        assertEquals(16, buf.getShort(34).toInt()) // bits per sample
        assertEquals(samples.size * 2, buf.getInt(40)) // data size

        val pcm = ShortArray(samples.size) { buf.getShort(44 + it * 2) }
        val expected = shortArrayOf(0, 16383, -16383, 32767, -32767)
        assertArrayEquals(expected, pcm)
        val saved = readWave(file)
        assertEquals(16000, saved.sampleRate)
        assertArrayEquals(samples, saved.samples, 0.00005f)
    }

    @Test
    fun `a WAV spanning multiple write buffers round trips every sample`() {
        val samples = FloatArray(24_019) { i -> (i % 511 - 255) / 256f }
        val file = store.save(samples, 16_000, 42)
        assertArrayEquals(samples, readWave(file).samples, 0.00007f)
        assertEquals(44L + samples.size * 2L, file.length())
        assertEquals(listOf(file.name), dir.list()!!.toList())
    }

    @Test
    fun `reader skips padded metadata before the audio`() {
        val file = store.save(floatArrayOf(0.5f), sampleRate = 44100, timestampMs = 1)
        val bytes = file.readBytes()
        val extra = ByteBuffer.allocate(bytes.size + 10).order(ByteOrder.LITTLE_ENDIAN)
        extra.put(bytes, 0, 36)
        extra.put("JUNK".toByteArray()).putInt(1).put(123).put(0)
        extra.put(bytes, 36, bytes.size - 36).putInt(4, extra.capacity() - 8)
        file.writeBytes(extra.array())
        val audio = readWave(file)
        assertEquals(44100, audio.sampleRate)
        assertArrayEquals(floatArrayOf(0.5f), audio.samples, 0.00005f)
    }

    @Test
    fun `reader rejects a truncated history recording`() {
        val file = store.save(floatArrayOf(0f), sampleRate = 16000, timestampMs = 1)
        file.writeBytes(file.readBytes().dropLast(1).toByteArray())
        assertThrows<IllegalArgumentException> { readWave(file) }
    }

    @Test
    fun `keeps only newest files`() {
        repeat(5) { store.save(floatArrayOf(0f), 16_000, timestampMs = it.toLong()) }

        val names = dir.list()!!.sorted()
        assertEquals(listOf("2.wav", "3.wav", "4.wav"), names)
    }

    @Test
    fun `delete removes the file`() {
        val f = store.save(floatArrayOf(0f), 16_000, timestampMs = 1)
        store.delete(f.absolutePath)
        assertFalse(f.exists())
    }
}
