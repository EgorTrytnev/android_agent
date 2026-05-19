package com.example.egoridze.agent.audio

interface SpeechToTextEngine {
    suspend fun transcribe(samples: ShortArray, sampleRate: Int): String
    suspend fun close()
}
