package com.gigaflow.voice.data

import java.io.File
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class LegacyStorageCleanerTest {

    private lateinit var root: File
    private lateinit var filesDir: File
    private lateinit var cacheDir: File

    @Before
    fun setUp() {
        root = File.createTempFile("legacy-storage", "").apply {
            delete()
            mkdirs()
        }
        filesDir = File(root, "files").apply { mkdirs() }
        cacheDir = File(root, "cache").apply { mkdirs() }
    }

    @After
    fun tearDown() {
        root.deleteRecursively()
    }

    @Test
    fun `removes only obsolete llm files and reports reclaimed bytes`() {
        File(filesDir, "llm/model.litertlm").apply {
            parentFile!!.mkdirs()
            writeBytes(ByteArray(7))
        }
        File(cacheDir, "litertlm/model.xnnpack_cache").apply {
            parentFile!!.mkdirs()
            writeBytes(ByteArray(11))
        }
        val recording = File(filesDir, "recordings/keep.wav").apply {
            parentFile!!.mkdirs()
            writeBytes(ByteArray(3))
        }

        assertEquals(18, LegacyStorageCleaner.clean(filesDir, cacheDir))
        assertFalse(File(filesDir, "llm").exists())
        assertFalse(File(cacheDir, "litertlm").exists())
        assertTrue(recording.isFile)
    }
}
