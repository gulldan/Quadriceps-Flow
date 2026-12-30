package com.gigaflow.voice.data

import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.channels.FileChannel

internal data class WaveAudio(val samples: FloatArray, val sampleRate: Int)

/** Reads the first channel of a PCM WAV, including files with optional RIFF chunks. */
internal fun readWave(file: File): WaveAudio = file.inputStream().channel.use { channel ->
    require(channel.size() in 12..Int.MAX_VALUE.toLong()) { "Invalid WAV size" }
    val wav = channel.map(FileChannel.MapMode.READ_ONLY, 0, channel.size()).order(ByteOrder.LITTLE_ENDIAN)
    require(wav.fourCC() == "RIFF") { "Missing RIFF header" }
    val riffSize = wav.int.toUInt().toLong()
    require(riffSize in 4..channel.size() - 8 && wav.fourCC() == "WAVE") { "Invalid WAVE header" }
    wav.limit((riffSize + 8).toInt())
    var format = 0
    var channels = 0
    var rate = 0
    var bits = 0
    var stride = 0
    while (wav.remaining() >= 8) {
        val tag = wav.fourCC()
        val size = wav.int
        val start = wav.position()
        require(size in 0..wav.remaining()) { "Truncated WAV chunk $tag" }
        when (tag) {
            "fmt " -> {
                require(size >= 16) { "Truncated PCM format" }
                format = wav.getShort(start).toInt()
                channels = wav.getShort(start + 2).toInt()
                rate = wav.getInt(start + 4)
                stride = wav.getShort(start + 12).toInt()
                bits = wav.getShort(start + 14).toInt()
                require((format == 1 && bits in listOf(8, 16, 32)) || (format == 3 && bits == 32)) {
                    "Unsupported WAV encoding $format/$bits"
                }
                require(channels > 0 && rate > 0 && stride == channels * (bits / 8)) { "Invalid PCM format" }
            }
            "data" -> {
                require(stride > 0 && size % stride == 0) { "Invalid WAV data" }
                val samples = FloatArray(size / stride) { i ->
                    val offset = start + i * stride
                    when {
                        format == 3 -> wav.getFloat(offset)
                        bits == 32 -> wav.getInt(offset) / 2147483648f
                        bits == 16 -> wav.getShort(offset) / 32768f
                        else -> ((wav.get(offset).toInt() and 255) - 128) / 128f
                    }
                }
                return@use WaveAudio(samples, rate)
            }
        }
        wav.position(start + size)
        if (size % 2 != 0 && wav.hasRemaining()) wav.get()
    }
    error("Missing WAV data")
}

private fun ByteBuffer.fourCC() = ByteArray(4).also { get(it) }.toString(Charsets.US_ASCII)
