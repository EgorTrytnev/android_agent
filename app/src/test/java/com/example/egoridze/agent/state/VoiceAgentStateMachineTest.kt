package com.example.egoridze.agent.state

import com.example.egoridze.agent.model.ActionResult
import com.example.egoridze.agent.model.AgentPhase
import com.example.egoridze.agent.model.AgentState
import com.example.egoridze.agent.model.VoiceIntent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class VoiceAgentStateMachineTest {
    private val stateMachine = VoiceAgentStateMachine()

    @Test
    fun `service start marks agent as running`() {
        val result = stateMachine.onServiceStarted(AgentState())
        assertTrue(result.isServiceRunning)
        assertEquals(AgentPhase.Idle, result.phase)
    }

    @Test
    fun `wake word detection enters command capturing`() {
        val result = stateMachine.onWakeWordDetected(
            state = AgentState(isServiceRunning = true),
            mediaApp = "Spotify",
            score = 0.73f,
        )
        assertEquals(AgentPhase.CommandCapturing, result.phase)
        assertEquals("Spotify", result.activeMediaApp)
        assertEquals("Wake word detected (0.730)", result.lastWakeWordEvent)
    }

    @Test
    fun `executing stores transcript and intent`() {
        val result = stateMachine.onExecuting(
            state = AgentState(isServiceRunning = true),
            transcript = "открой telegram",
            intent = VoiceIntent.OpenApp("telegram"),
        )
        assertEquals(AgentPhase.Executing, result.phase)
        assertEquals("открой telegram", result.lastTranscript)
        assertEquals("OpenApp(telegram)", result.lastIntentLabel)
    }

    @Test
    fun `speaking stores last action result`() {
        val result = stateMachine.onSpeaking(
            state = AgentState(isServiceRunning = true),
            actionResult = ActionResult(
                spokenText = "Открываю Telegram.",
                resumePlaybackAfterSpeech = true,
            ),
        )
        assertEquals(AgentPhase.Speaking, result.phase)
        assertEquals("Открываю Telegram.", result.lastActionResult)
    }

    @Test
    fun `error puts agent into error phase`() {
        val result = stateMachine.onError(AgentState(isServiceRunning = true), "Boom")
        assertEquals(AgentPhase.Error, result.phase)
        assertEquals("Boom", result.lastError)
    }
}
