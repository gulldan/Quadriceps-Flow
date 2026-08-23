package com.gigaflow.voice.data

import java.io.File

/** Removes local-LLM artifacts left by versions that predated the dictionary corrector. */
internal object LegacyStorageCleaner {

    fun clean(filesDir: File, cacheDir: File): Long =
        listOf(
            File(filesDir, "llm"),
            File(cacheDir, "litertlm"),
        ).sumOf(::deleteAndCount)

    private fun deleteAndCount(path: File): Long {
        if (!path.exists()) return 0
        val bytes = size(path)
        path.deleteRecursively()
        return bytes
    }

    private fun size(path: File): Long =
        if (path.isFile) path.length() else path.listFiles()?.sumOf(::size) ?: 0
}
