package com.example.egoridze.agent.audio

import android.media.AudioManager
import android.media.ToneGenerator

class WakeWordEarconPlayer : AutoCloseable {
    private val toneGenerator = ToneGenerator(AudioManager.STREAM_NOTIFICATION, 70)

    fun playAcknowledgement() {
        toneGenerator.startTone(ToneGenerator.TONE_PROP_ACK, 120)
    }

    override fun close() {
        toneGenerator.release()
    }
}
