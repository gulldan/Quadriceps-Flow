package com.quadricepsflow.voice.dictation

/**
 * Pure logic for preparing recognized text before inserting it into an input field.
 * No Android dependencies — covered by unit tests (TranscriptFormatterTest).
 *
 * GigaAM v3 emits lowercase text with punctuation (".", ",", "?", "!", "—", etc.),
 * so sentence beginnings are optionally capitalized. No other "correction" of the
 * model output is performed.
 */
object TranscriptFormatter {

    /** Insertion result: the new field content, the cursor position, and the fragment actually inserted. */
    data class Insertion(
        val newFieldText: String,
        val cursorPosition: Int,
        val insertedText: String,
    )

    private val SENTENCE_END = charArrayOf('.', '!', '?', '…')
    private val NO_SPACE_BEFORE = charArrayOf('.', ',', '!', '?', ':', ';', '…', ')')
    private val WORD_SPLIT = Regex("\\s+")

    fun countWords(text: String): Int = text.split(WORD_SPLIT).count { it.isNotBlank() }

    /**
     * Inserts [recognized] into [fieldText] at the selection [selectionStart]..[selectionEnd].
     *
     * A negative selection (AccessibilityNodeInfo returns -1 when there is none) is
     * treated as "cursor at the end of the text".
     *
     * @return null if there is nothing to insert after trimming.
     */
    fun compose(
        fieldText: String,
        selectionStart: Int,
        selectionEnd: Int,
        recognized: String,
        autoSpace: Boolean = true,
        autoCapitalize: Boolean = true,
    ): Insertion? {
        val text = recognized.trim()
        if (text.isEmpty()) return null

        var start = if (selectionStart < 0) fieldText.length else selectionStart
        var end = if (selectionEnd < 0) fieldText.length else selectionEnd
        start = start.coerceIn(0, fieldText.length)
        end = end.coerceIn(0, fieldText.length)
        if (start > end) start = end.also { end = start }

        val prefix = fieldText.substring(0, start)
        val suffix = fieldText.substring(end)

        var result = if (autoCapitalize) {
            capitalizeSentences(text, capitalizeFirst = startsNewSentence(prefix))
        } else {
            text
        }

        if (autoSpace) {
            if (prefix.isNotEmpty() &&
                !prefix.last().isWhitespace() &&
                result.first() !in NO_SPACE_BEFORE
            ) {
                result = " $result"
            }
            if (suffix.isNotEmpty() &&
                !suffix.first().isWhitespace() &&
                suffix.first() !in NO_SPACE_BEFORE
            ) {
                result = "$result "
            }
        }

        val newText = prefix + result + suffix
        return Insertion(
            newFieldText = newText,
            cursorPosition = (prefix + result).length,
            insertedText = result,
        )
    }

    /** A new sentence starts after an empty prefix or one ending with a sentence terminator / newline. */
    private fun startsNewSentence(prefix: String): Boolean {
        // Trailing spaces and tabs are insignificant, but a newline is significant, so we keep it.
        val trimmed = prefix.trimEnd(' ', '\t')
        return trimmed.isEmpty() || trimmed.last() in SENTENCE_END || trimmed.last() == '\n'
    }

    /** Capitalizes the first letter (if [capitalizeFirst]) and letters after `.`, `!`, `?`, `…`. */
    internal fun capitalizeSentences(text: String, capitalizeFirst: Boolean): String {
        val sb = StringBuilder(text.length)
        var capitalizeNext = capitalizeFirst
        for (ch in text) {
            if (capitalizeNext && ch.isLetter()) {
                sb.append(ch.titlecaseChar())
                capitalizeNext = false
            } else {
                sb.append(ch)
            }
            if (ch in SENTENCE_END) capitalizeNext = true
        }
        return sb.toString()
    }
}
