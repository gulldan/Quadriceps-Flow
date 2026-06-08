package com.quadricepsflow.voice.data

import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class AudioStoreTest {

    private lateinit var dir: File
    private lateinit var store: AudioStore

    @Before
    fun setUp() {
        dir = File.createTempFile("audio", "").apply {
            delete()
            mkdirs()
        }
        store = AudioStore(dir, maxFiles = 3)
    }

    @After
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
    }

    @Test
    fun `keeps only newest files`() {
        repeat(5) { store.save(floatArrayOf(0f), 16_000, timestampMs = it.toLong()) }

        val names = dir.list()!!.sorted()
        assertEquals(listOf("2.wav", "3.wav", "4.wav"), names)
    }

    @Test
    fun `delete and deleteAll remove files`() {
        val f = store.save(floatArrayOf(0f), 16_000, timestampMs = 1)
        store.delete(f.absolutePath)
        assertFalse(f.exists())

        store.save(floatArrayOf(0f), 16_000, timestampMs = 2)
        store.deleteAll()
        assertTrue(dir.list()!!.isEmpty())
    }
}
