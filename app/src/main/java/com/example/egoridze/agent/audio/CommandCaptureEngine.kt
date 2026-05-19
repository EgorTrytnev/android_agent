package com.example.egoridze.agent.audio

import android.media.AudioRecord
import kotlin.math.abs

class CommandCaptureEngine(
    private val sampleRate: Int = 16_000,
    private val frameSize: Int = 1_280,
    private val maxCommandDurationMs: Int = 4_000,
    private val postSpeechSilenceMs: Int = 800,
    private val speechThreshold: Int = 1_100,
) {
    fun capture(record: AudioRecord, preRoll: ShortArray): ShortArray {
        val collector = ShortArrayCollector(initialCapacity = preRoll.size + sampleRate * 4)
        collector.append(preRoll)

        val frame = ShortArray(frameSize)
        val maxSamples = sampleRate * maxCommandDurationMs / 1_000
        var speechDetected = false
        var trailingSilenceMs = 0

        while (collector.size < maxSamples + preRoll.size) {
            val read = record.read(frame, 0, frame.size)
            if (read <= 0) break
            collector.append(frame, read)

            val chunk = if (read == frame.size) frame else frame.copyOf(read)
            val chunkDurationMs = (read * 1_000) / sampleRate
            if (isSpeech(chunk)) {
                speechDetected = true
                trailingSilenceMs = 0
            } else if (speechDetected) {
                trailingSilenceMs += chunkDurationMs
                if (trailingSilenceMs >= postSpeechSilenceMs) {
                    break
                }
            }
        }

        return collector.toShortArray()
    }

    private fun isSpeech(frame: ShortArray): Boolean {
        if (frame.isEmpty()) return false
        val averageAmplitude = frame.sumOf { abs(it.toInt()) } / frame.size
        return averageAmplitude >= speechThreshold
    }
}

private class ShortArrayCollector(initialCapacity: Int) {
    private var buffer = ShortArray(initialCapacity.coerceAtLeast(1))
    var size: Int = 0
        private set

    fun append(data: ShortArray, length: Int = data.size) {
        ensureCapacity(size + length)
        data.copyInto(buffer, destinationOffset = size, endIndex = length)
        size += length
    }

    fun toShortArray(): ShortArray {
        return buffer.copyOf(size)
    }

    private fun ensureCapacity(requiredCapacity: Int) {
        if (requiredCapacity <= buffer.size) return
        var newCapacity = buffer.size
        while (newCapacity < requiredCapacity) {
            newCapacity *= 2
        }
        buffer = buffer.copyOf(newCapacity)
    }
}
