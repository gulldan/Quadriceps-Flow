package com.gigaflow.voice.asr

internal const val VAD_STEP = 640 // One GigaAM VAD probability per 40 ms at 16 kHz.
private const val RATE = AsrEngine.SAMPLE_RATE
private const val PADDING = RATE / 5
private const val MERGE_GAP = RATE * 7 / 10
internal const val MAX_SEGMENT_SAMPLES = RATE * 30

internal fun speechSegments(probabilities: FloatArray, sampleCount: Int): List<IntRange> {
    val speech = mutableListOf<IntRange>()
    var onset = -1
    var silence = -1

    fun finish(end: Int) {
        if (end - onset > RATE / 10) {
            val previous = speech.lastOrNull()
            val start = if (previous != null && onset - (previous.last + 1) <= MERGE_GAP) {
                speech.removeAt(speech.lastIndex).first
            } else {
                onset
            }
            speech.add(start until end)
        }
        onset = -1
        silence = -1
    }

    for ((step, probability) in probabilities.withIndex()) {
        val sample = step * VAD_STEP
        if (probability >= 0.5f) {
            if (onset < 0) onset = sample
            silence = -1
        } else if (probability < 0.35f && onset >= 0) {
            if (silence < 0) silence = sample
            if (sample + VAD_STEP - silence >= RATE / 10) finish(silence)
        }
    }
    if (onset >= 0) finish(sampleCount)

    return buildList {
        for (range in speech) {
            var start = (range.first - PADDING).coerceAtLeast(0)
            val end = (range.last + 1 + PADDING).coerceAtMost(sampleCount)
            while (end - start > MAX_SEGMENT_SAMPLES) {
                // Bound encoder memory on long dictations. Prefer a weak speech frame
                // near the limit and retain contiguous audio on either side of the cut.
                val latest = minOf(start + MAX_SEGMENT_SAMPLES, end - RATE) / VAD_STEP
                val earliest = latest - 4 * RATE / VAD_STEP
                val cut = (latest downTo earliest).minBy { probabilities[it] } * VAD_STEP
                add(start until cut)
                start = cut
            }
            add(start until end)
        }
    }
}
