package com.example.egoridze.agent.intent

import com.example.egoridze.agent.model.VoiceIntent
import java.util.Locale

class RuleFirstIntentResolver(
    private val llmFallbackResolver: LlmFallbackResolver,
    private val isLlmFallbackEnabled: () -> Boolean,
) : IntentResolver {
    private val openAppRegex = Regex("^(открой|запусти|open|launch)\\s+(.+)$")

    override suspend fun resolve(text: String): VoiceIntent {
        val normalized = normalize(text)
        if (normalized.isBlank()) return VoiceIntent.Unsupported(text)

        openAppRegex.matchEntire(normalized)?.let { match ->
            return VoiceIntent.OpenApp(appId = match.groupValues[2].trim())
        }

        if (
            containsAny(normalized, "сколько времени", "what time", "time is it") ||
            (normalized.contains("котор") && normalized.contains("час"))
        ) {
            return VoiceIntent.WhatTime
        }
        if (containsAny(normalized, "пауза", "поставь на паузу", "pause", "stop music")) {
            return VoiceIntent.Pause
        }
        if (containsAny(normalized, "следующий", "next track", "следующий трек", "skip track", "skip")) {
            return VoiceIntent.Next
        }
        if (containsAny(normalized, "предыдущий", "previous track", "назад", "верни трек")) {
            return VoiceIntent.Previous
        }
        if (containsAny(normalized, "включи музыку", "воспроизведи музыку", "play music", "resume music", "continue music", "продолжи музыку")) {
            return VoiceIntent.Play
        }

        if (isLlmFallbackEnabled()) {
            llmFallbackResolver.resolve(text)?.let { return it }
        }

        return VoiceIntent.Unsupported(text)
    }

    private fun containsAny(text: String, vararg patterns: String): Boolean {
        return patterns.any(text::contains)
    }

    private fun normalize(text: String): String {
        return text.lowercase(Locale.getDefault())
            .replace(Regex("[^\\p{L}\\p{N}\\s]"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()
    }
}
