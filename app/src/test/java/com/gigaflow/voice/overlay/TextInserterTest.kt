package com.gigaflow.voice.overlay

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

class TextInserterTest {

    @Test
    fun `explicitly shown hint is treated as an empty field`() {
        assertEquals(
            EditableField("", 0, 0),
            resolveEditableField("Message", "Message", true, -1, -1),
        )
    }

    @Test
    fun `matching hint with an empty selection is treated as an empty field`() {
        assertEquals(
            EditableField("", 0, 0),
            resolveEditableField("Message", "Message", false, 0, 0),
        )
    }

    @Test
    fun `ambiguous non-empty text without a selection falls back to paste`() {
        assertNull(resolveEditableField("Message", null, false, -1, -1))
    }

    @Test
    fun `real text with a cursor remains available for set text`() {
        assertEquals(
            EditableField("Message", 7, 7),
            resolveEditableField("Message", "Message", false, 7, 7),
        )
    }
}
