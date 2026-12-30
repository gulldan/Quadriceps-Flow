package com.gigaflow.voice.asr

import org.junit.jupiter.api.Assertions.assertArrayEquals
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class SpeechSegmentsTest {
    @Test
    fun `silence and isolated spikes produce no segments`() {
        val probs = FloatArray(50) { 0.1f }
        probs[10] = 0.9f
        assertTrue(speechSegments(probs, probs.size * VAD_STEP).isEmpty())
    }

    @Test
    fun `nearby words stay together and a final word survives a partial window`() {
        val probs = FloatArray(63)
        for (i in 8..14) probs[i] = 0.8f
        for (i in 20..25) probs[i] = 0.8f
        for (i in 56..62) probs[i] = 0.8f
        val end = 62 * VAD_STEP + 380
        assertEquals(
            listOf(3 * VAD_STEP until 31 * VAD_STEP, 51 * VAD_STEP until end),
            speechSegments(probs, end),
        )
    }

    @Test
    fun `continuous dictation cuts at a low probability frame and covers every sample`() {
        val probs = FloatArray(3125) { 0.94f }
        probs[690] = 0.42f
        val end = probs.size * VAD_STEP
        val ranges = speechSegments(probs, end)
        assertEquals(0, ranges.first().first)
        assertEquals(690 * VAD_STEP - 1, ranges.first().last)
        assertEquals(end - 1, ranges.last().last)
        assertTrue(ranges.all { it.last - it.first + 1 <= 30 * AsrEngine.SAMPLE_RATE })
        assertTrue(ranges.zipWithNext().all { (a, b) -> a.last + 1 == b.first })
    }

    @Test
    fun `non-native sample rates retain duration and amplitude`() {
        assertArrayEquals(
            floatArrayOf(0f, 0.25f, 0.5f, 0.75f, 1f, 1f),
            resampleTo16k(floatArrayOf(0f, 0.5f, 1f), 8000), 0.0001f,
        )
        assertEquals(16000, resampleTo16k(FloatArray(44100), 44100).size)
    }
}
