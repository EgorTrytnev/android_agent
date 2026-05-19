package com.example.egoridze.agent.intent

import com.example.egoridze.agent.model.VoiceIntent
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RuleFirstIntentResolverTest {
    private val resolver = RuleFirstIntentResolver(
        llmFallbackResolver = DisabledLlmFallbackResolver(),
        isLlmFallbackEnabled = { false },
    )

    @Test
    fun `resolves russian play command`() = runBlocking {
        val result = resolver.resolve("Пожалуйста, включи музыку")
        assertEquals(VoiceIntent.Play, result)
    }

    @Test
    fun `resolves english pause command`() = runBlocking {
        val result = resolver.resolve("pause music")
        assertEquals(VoiceIntent.Pause, result)
    }

    @Test
    fun `resolves time question with extra words`() = runBlocking {
        val result = resolver.resolve("скажи, пожалуйста, который сейчас час")
        assertEquals(VoiceIntent.WhatTime, result)
    }

    @Test
    fun `resolves open app command`() = runBlocking {
        val result = resolver.resolve("открой telegram")
        assertEquals(VoiceIntent.OpenApp("telegram"), result)
    }

    @Test
    fun `returns unsupported for unknown command`() = runBlocking {
        val result = resolver.resolve("сделай мне кофе")
        assertTrue(result is VoiceIntent.Unsupported)
    }
}
