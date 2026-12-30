package com.gigaflow.voice.data

import android.content.Context
import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.gigaflow.voice.dictation.TranscriptFormatter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json

private val Context.historyDataStore by preferencesDataStore(
    name = "history",
    corruptionHandler = ReplaceFileCorruptionHandler { emptyPreferences() },
)

@Serializable
data class DictationEntry(
    val text: String,
    val timestampMs: Long,
    val durationMs: Long,
    val recognitionMs: Long,
    /** WAV with the dictation audio — for "Transcribe again" (may already be deleted). */
    val audioPath: String? = null,
    /** false — recognition failed (empty result or error). */
    val ok: Boolean = true,
)

data class DictationStats(
    val totalDictations: Long = 0,
    val totalWords: Long = 0,
    val totalDurationMs: Long = 0,
)

/** Dictation history (the last [MAX_ENTRIES]) and cumulative stats, as in Wispr Flow. */
class HistoryStore(private val context: Context) {

    private val json = Json { ignoreUnknownKeys = true }
    private val listSerializer = ListSerializer(DictationEntry.serializer())

    // The UI collects this on the main thread, so the JSON is parsed elsewhere.
    val entries: Flow<List<DictationEntry>> = context.historyDataStore.data
        .map { it.readEntries() }
        .flowOn(Dispatchers.Default)

    val stats: Flow<DictationStats> = context.historyDataStore.data.map { p ->
        DictationStats(
            totalDictations = p[TOTAL_DICTATIONS] ?: 0,
            totalWords = p[TOTAL_WORDS] ?: 0,
            totalDurationMs = p[TOTAL_DURATION] ?: 0,
        )
    }

    suspend fun add(entry: DictationEntry) {
        val words = TranscriptFormatter.countWords(entry.text)
        context.historyDataStore.edit { p ->
            val updated = (listOf(entry) + p.readEntries()).take(MAX_ENTRIES)
            p[ENTRIES] = json.encodeToString(listSerializer, updated)
            if (entry.ok) {
                p[TOTAL_DICTATIONS] = (p[TOTAL_DICTATIONS] ?: 0) + 1
                p[TOTAL_WORDS] = (p[TOTAL_WORDS] ?: 0) + words
                p[TOTAL_DURATION] = (p[TOTAL_DURATION] ?: 0) + entry.durationMs
            }
        }
    }

    /** Updates an entry's text after re-transcription (the entry becomes ok). */
    suspend fun updateText(timestampMs: Long, text: String) {
        context.historyDataStore.edit { p ->
            val updated = p.readEntries().map {
                if (it.timestampMs == timestampMs) it.copy(text = text, ok = true) else it
            }
            p[ENTRIES] = json.encodeToString(listSerializer, updated)
        }
    }

    /** Only the entries the user confirmed are removed. Lifetime statistics are retained. */
    suspend fun delete(ids: Set<Long>): List<DictationEntry> {
        var removed = emptyList<DictationEntry>()
        context.historyDataStore.edit { p ->
            val (selected, remaining) = p.readEntries().partition { it.timestampMs in ids }
            if (selected.isEmpty()) return@edit
            removed = selected
            if (remaining.isEmpty()) p.remove(ENTRIES)
            else p[ENTRIES] = json.encodeToString(listSerializer, remaining)
        }
        return removed
    }

    private fun androidx.datastore.preferences.core.Preferences.readEntries(): List<DictationEntry> =
        this[ENTRIES]?.let { raw ->
            runCatching { json.decodeFromString(listSerializer, raw) }.getOrDefault(emptyList())
        } ?: emptyList()

    private companion object {
        const val MAX_ENTRIES = 100
        val ENTRIES = stringPreferencesKey("entries_json")
        val TOTAL_DICTATIONS = longPreferencesKey("total_dictations")
        val TOTAL_WORDS = longPreferencesKey("total_words")
        val TOTAL_DURATION = longPreferencesKey("total_duration_ms")
    }
}
