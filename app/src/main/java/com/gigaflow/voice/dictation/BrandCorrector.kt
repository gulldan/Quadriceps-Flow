package com.gigaflow.voice.dictation

/**
 * Restores English tech/brand names that the Russian ASR writes phonetically in
 * Cyrillic (e.g. "гит хаб" → "GitHub", "гугл хром" → "Google Chrome").
 *
 * Only unambiguous phonetic spellings are replaced.
 */
object BrandCorrector {

    // Canonical Latin form → common Cyrillic ASR renderings (lowercase). Avoid variants
    // that collide with everyday Russian words (e.g. "хром", "питон", "докер", "зум").
    private val DICTIONARY: List<Pair<String, List<String>>> = listOf(
        "GitHub" to listOf("гитхаб", "гит хаб", "гитхап", "гит хап"),
        "GitLab" to listOf("гитлаб", "гит лаб"),
        "Google Chrome" to listOf("гугл хром", "гугл хроум"),
        "Google" to listOf("гугл", "гугол"),
        "YouTube" to listOf("ютуб", "ютьюб", "ю туб", "ютюб"),
        "Telegram" to listOf("телеграм"),
        "WhatsApp" to listOf("вотсап", "ватсап", "воцап"),
        "iPhone" to listOf("айфон"),
        "iPad" to listOf("айпад"),
        "Android" to listOf("андроид"),
        "Wi-Fi" to listOf("вай фай", "вайфай"),
        "JavaScript" to listOf("джаваскрипт", "джава скрипт"),
        "TypeScript" to listOf("тайпскрипт", "тайп скрипт"),
        "Kotlin" to listOf("котлин"),
        "Linux" to listOf("линукс"),
        "Windows" to listOf("виндовс", "виндоус"),
        "macOS" to listOf("макос"),
        "Photoshop" to listOf("фотошоп"),
        "Figma" to listOf("фигма"),
        "Slack" to listOf("слак", "слэк"),
        "Notion" to listOf("ноушн", "ноушен"),
        "Spotify" to listOf("спотифай"),
        "Netflix" to listOf("нетфликс"),
        "ChatGPT" to listOf("чат джи пи ти", "чат гпт", "чатгпт"),
        "API" to listOf("апи"),
        "URL" to listOf("урл"),
    )

    private val WHITESPACE = Regex("\\s+")

    // The bilingual model sometimes switches alphabets inside a word: "Teleграм", "GitHаб".
    private val MIXED_WORD = Regex("(?=\\p{L}*[A-Za-z])(?=\\p{L}*[а-яё])\\p{L}+", RegexOption.IGNORE_CASE)
    private val LATIN_TO_CYRILLIC = "abcdefghiklmnoprstuvz".zip("абсдефгхиклмнопрстувз").toMap()
    private val VARIANTS = DICTIONARY.flatMapTo(HashSet()) { it.second }

    // One regex per variant, longest variant first so multi-word phrases win over their
    // prefixes (e.g. "гугл хром" before "гугл"). Lookarounds keep matches on whole words.
    private val rules: List<Pair<Regex, String>> =
        DICTIONARY
            .flatMap { (canonical, variants) -> variants.map { it to canonical } }
            .sortedByDescending { it.first.length }
            .map { (variant, canonical) ->
                val body = variant.trim().split(WHITESPACE).joinToString("\\s+") { Regex.escape(it) }
                Regex("(?iu)(?<![\\p{L}\\p{Nd}])$body(?![\\p{L}\\p{Nd}])") to canonical
            }

    /** Returns [text] with known Cyrillic-rendered brand names restored to their Latin form. */
    fun correct(text: String): String {
        if (text.isEmpty()) return text
        var result = MIXED_WORD.replace(text) { word ->
            val cyrillic = word.value.lowercase().map { LATIN_TO_CYRILLIC[it] ?: it }.joinToString("")
            if (cyrillic in VARIANTS) cyrillic else word.value
        }
        for ((regex, canonical) in rules) {
            result = regex.replace(result) { canonical }
        }
        return result
    }
}
