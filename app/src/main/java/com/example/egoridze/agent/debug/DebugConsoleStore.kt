package com.example.egoridze.agent.debug

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

data class DebugLogEntry(
    val timestamp: String,
    val level: DebugLogLevel,
    val tag: String,
    val message: String,
)

enum class DebugLogLevel {
    Debug,
    Info,
    Warn,
    Error,
}

class DebugConsoleStore(
    private val maxEntries: Int = 400,
) {
    private val _entries = MutableStateFlow<List<DebugLogEntry>>(emptyList())
    val entries: StateFlow<List<DebugLogEntry>> = _entries.asStateFlow()

    fun append(entry: DebugLogEntry) {
        _entries.update { current ->
            (current + entry).takeLast(maxEntries)
        }
    }

    fun clear() {
        _entries.value = emptyList()
    }
}
