package com.example.egoridze.agent.audio

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WakeWordCooldownGateTest {
    @Test
    fun `cooldown suppresses repeated detections`() {
        var now = 2_000L
        val gate = WakeWordCooldownGate(
            cooldownMs = 1_500L,
            clockMs = { now },
        )

        assertTrue(gate.detect(score = 0.8f, threshold = 0.5f))
        assertFalse(gate.detect(score = 0.9f, threshold = 0.5f))

        now = 3_700L
        assertTrue(gate.detect(score = 0.7f, threshold = 0.5f))
    }

    @Test
    fun `scores below threshold never trigger`() {
        val gate = WakeWordCooldownGate(
            cooldownMs = 1_500L,
            clockMs = { 5_000L },
        )

        assertFalse(gate.detect(score = 0.49f, threshold = 0.5f))
    }
}
