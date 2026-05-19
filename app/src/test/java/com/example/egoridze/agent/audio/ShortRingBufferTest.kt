package com.example.egoridze.agent.audio

import org.junit.Assert.assertArrayEquals
import org.junit.Test

class ShortRingBufferTest {
    @Test
    fun `snapshotTail returns most recent samples in order`() {
        val buffer = ShortRingBuffer(capacity = 5)
        buffer.append(shortArrayOf(1, 2, 3))
        buffer.append(shortArrayOf(4, 5, 6))

        assertArrayEquals(shortArrayOf(4, 5, 6), buffer.snapshotTail(3))
        assertArrayEquals(shortArrayOf(2, 3, 4, 5, 6), buffer.snapshotTail(10))
    }

    @Test
    fun `clear resets buffered samples`() {
        val buffer = ShortRingBuffer(capacity = 4)
        buffer.append(shortArrayOf(1, 2, 3, 4))

        buffer.clear()

        assertArrayEquals(shortArrayOf(), buffer.snapshot())
        assertArrayEquals(shortArrayOf(), buffer.snapshotTail(2))
    }
}
