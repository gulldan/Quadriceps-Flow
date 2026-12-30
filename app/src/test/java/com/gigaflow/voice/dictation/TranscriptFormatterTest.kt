package com.gigaflow.voice.dictation

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

class TranscriptFormatterTest {

    // --- compose: basic cases ---

    @Test
    fun `blank recognition returns null`() {
        assertNull(TranscriptFormatter.compose("", 0, 0, "   "))
        assertNull(TranscriptFormatter.compose("text", 4, 4, ""))
    }

    @Test
    fun `insert into empty field capitalizes and places cursor at end`() {
        val r = TranscriptFormatter.compose("", 0, 0, "привет, мир.")!!
        assertEquals("Привет, мир.", r.newFieldText)
        assertEquals(12, r.cursorPosition)
        assertEquals("Привет, мир.", r.insertedText)
    }

    @Test
    fun `append after sentence end adds space and capitalizes`() {
        val r = TranscriptFormatter.compose("Привет.", 7, 7, "как дела?")!!
        assertEquals("Привет. Как дела?", r.newFieldText)
        assertEquals(17, r.cursorPosition)
    }

    @Test
    fun `append after unfinished sentence adds space without capitalizing`() {
        val r = TranscriptFormatter.compose("я хотел сказать", 15, 15, "что всё хорошо.")!!
        assertEquals("я хотел сказать что всё хорошо.", r.newFieldText)
    }

    @Test
    fun `negative selection means append at end`() {
        val r = TranscriptFormatter.compose("Текст.", -1, -1, "ещё")!!
        assertEquals("Текст. Ещё", r.newFieldText)
        assertEquals(10, r.cursorPosition)
    }

    // --- compose: selection and mid-text ---

    @Test
    fun `selection is replaced`() {
        val r = TranscriptFormatter.compose("Удали ЭТО сейчас", 6, 9, "вон то")!!
        assertEquals("Удали вон то сейчас", r.newFieldText)
        assertEquals(12, r.cursorPosition)
    }

    @Test
    fun `reversed selection is normalized`() {
        val r = TranscriptFormatter.compose("Удали ЭТО сейчас", 9, 6, "вон то")!!
        assertEquals("Удали вон то сейчас", r.newFieldText)
    }

    @Test
    fun `insert mid-text adds trailing space before following word`() {
        val r = TranscriptFormatter.compose("Привет. мир", 8, 8, "дивный")!!
        assertEquals("Привет. Дивный мир", r.newFieldText)
        assertEquals(15, r.cursorPosition)
    }

    @Test
    fun `out of range selection is clamped`() {
        val r = TranscriptFormatter.compose("аб", 100, 200, "в")!!
        assertEquals("аб в", r.newFieldText)
    }

    // --- compose: spacing and punctuation ---

    @Test
    fun `no space inserted before leading punctuation`() {
        val r = TranscriptFormatter.compose("привет", 6, 6, ", мир")!!
        assertEquals("привет, мир", r.newFieldText)
    }

    @Test
    fun `no double space when prefix ends with whitespace`() {
        val r = TranscriptFormatter.compose("Привет. ", 8, 8, "мир")!!
        assertEquals("Привет. Мир", r.newFieldText)
    }

    @Test
    fun `autoSpace disabled keeps text glued`() {
        val r = TranscriptFormatter.compose("абв", 3, 3, "где", autoSpace = false)!!
        assertEquals("абвгде", r.newFieldText)
    }

    @Test
    fun `autoCapitalize disabled keeps raw case`() {
        val r = TranscriptFormatter.compose("", 0, 0, "привет. как дела?", autoCapitalize = false)!!
        assertEquals("привет. как дела?", r.newFieldText)
    }

    @Test
    fun `newline starts new sentence`() {
        val r = TranscriptFormatter.compose("строка\n", 7, 7, "новая мысль")!!
        assertEquals("строка\nНовая мысль", r.newFieldText)
    }

    // --- capitalizeSentences ---

    @Test
    fun `inner sentences are capitalized`() {
        assertEquals(
            "Привет, мир. Как дела? Всё хорошо!",
            TranscriptFormatter.capitalizeSentences(
                "привет, мир. как дела? всё хорошо!",
                capitalizeFirst = true,
            ),
        )
    }

    @Test
    fun `ellipsis triggers capitalization`() {
        assertEquals(
            "ну… Не знаю",
            TranscriptFormatter.capitalizeSentences("ну… не знаю", capitalizeFirst = false),
        )
    }

    // --- countWords ---

    @Test
    fun `counts words separated by any whitespace`() {
        assertEquals(0, TranscriptFormatter.countWords("  "))
        assertEquals(3, TranscriptFormatter.countWords("раз два  три"))
        assertEquals(2, TranscriptFormatter.countWords("раз\nдва\n"))
    }
}
