package com.example.egoridze.agent.state

import com.example.egoridze.agent.model.ActionResult
import com.example.egoridze.agent.model.AgentPhase
import com.example.egoridze.agent.model.AgentState
import com.example.egoridze.agent.model.VoiceIntent
import com.example.egoridze.agent.model.label

class VoiceAgentStateMachine {
    fun onServiceStarted(state: AgentState): AgentState {
        return state.copy(
            isServiceRunning = true,
            phase = AgentPhase.Idle,
            lastError = null,
        )
    }

    fun onWakeListening(state: AgentState, score: Float? = state.lastWakeWordScore): AgentState {
        return state.copy(
            phase = AgentPhase.WakeListening,
            lastWakeWordScore = score,
            lastError = null,
        )
    }

    fun onWakeWordDetected(state: AgentState, mediaApp: String?, score: Float?): AgentState {
        return state.copy(
            phase = AgentPhase.CommandCapturing,
            activeMediaApp = mediaApp,
            lastWakeWordScore = score,
            lastWakeWordEvent = if (score != null) {
                "Wake word detected (${String.format(java.util.Locale.US, "%.3f", score)})"
            } else {
                "Wake word detected"
            },
            lastError = null,
        )
    }

    fun onTranscribing(state: AgentState): AgentState {
        return state.copy(phase = AgentPhase.Transcribing, lastError = null)
    }

    fun onExecuting(state: AgentState, transcript: String, intent: VoiceIntent): AgentState {
        return state.copy(
            phase = AgentPhase.Executing,
            lastTranscript = transcript,
            lastIntentLabel = intent.label(),
            lastError = null,
        )
    }

    fun onSpeaking(state: AgentState, actionResult: ActionResult): AgentState {
        return state.copy(
            phase = AgentPhase.Speaking,
            lastActionResult = actionResult.spokenText,
            lastError = null,
        )
    }

    fun onStopped(state: AgentState): AgentState {
        return state.copy(
            isServiceRunning = false,
            phase = AgentPhase.Idle,
        )
    }

    fun onError(state: AgentState, message: String): AgentState {
        return state.copy(
            phase = AgentPhase.Error,
            lastError = message,
        )
    }
}
