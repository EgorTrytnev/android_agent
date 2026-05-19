package com.example.egoridze.agent.intent

import com.example.egoridze.agent.model.VoiceIntent

interface IntentResolver {
    suspend fun resolve(text: String): VoiceIntent
}

interface LlmFallbackResolver {
    suspend fun resolve(text: String): VoiceIntent?
}

class DisabledLlmFallbackResolver : LlmFallbackResolver {
    override suspend fun resolve(text: String): VoiceIntent? = null
}
