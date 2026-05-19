package com.example.egoridze.agent.state

import com.example.egoridze.agent.model.AgentState
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
class AgentStateStore {
    private val _state = MutableStateFlow(AgentState())
    val state: StateFlow<AgentState> = _state.asStateFlow()

    fun update(transform: (AgentState) -> AgentState) {
        _state.update { current ->
            transform(current).copy(updatedAtMillis = System.currentTimeMillis())
        }
    }

    fun reset() {
        _state.value = AgentState(updatedAtMillis = System.currentTimeMillis())
    }

    fun updateModelStatus(
        wakeWordFrontendInstalled: Boolean,
        wakeWordInstalled: Boolean,
        wakeWordModelName: String?,
        wakeWordModelSource: String?,
        whisperModelInstalled: Boolean,
        whisperModelName: String?,
        whisperModelSource: String?,
    ) {
        update { state ->
            state.copy(
                wakeWordFrontendInstalled = wakeWordFrontendInstalled,
                wakeWordModelInstalled = wakeWordInstalled,
                wakeWordModelName = wakeWordModelName,
                wakeWordModelSource = wakeWordModelSource,
                whisperModelInstalled = whisperModelInstalled,
                whisperModelName = whisperModelName,
                whisperModelSource = whisperModelSource,
            )
        }
    }
}
