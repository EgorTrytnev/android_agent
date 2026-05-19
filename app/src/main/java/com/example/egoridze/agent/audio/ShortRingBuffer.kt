package com.example.egoridze.agent.audio

class ShortRingBuffer(
    private val capacity: Int,
) {
    private val data = ShortArray(capacity)
    private var writeIndex = 0
    private var size = 0

    fun append(samples: ShortArray, length: Int = samples.size) {
        repeat(length) { index ->
            data[writeIndex] = samples[index]
            writeIndex = (writeIndex + 1) % capacity
            if (size < capacity) {
                size++
            }
        }
    }

    fun snapshot(): ShortArray {
        val result = ShortArray(size)
        val start = (writeIndex - size + capacity) % capacity
        for (index in 0 until size) {
            result[index] = data[(start + index) % capacity]
        }
        return result
    }

    fun snapshotTail(maxSamples: Int): ShortArray {
        val resultSize = maxSamples.coerceAtMost(size)
        val result = ShortArray(resultSize)
        val start = (writeIndex - resultSize + capacity) % capacity
        for (index in 0 until resultSize) {
            result[index] = data[(start + index) % capacity]
        }
        return result
    }

    fun clear() {
        writeIndex = 0
        size = 0
    }
}
