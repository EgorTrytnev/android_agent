package com.example.egoridze.agent.model

enum class AgentPhase {
    Idle,
    WakeListening,
    CommandCapturing,
    Transcribing,
    Executing,
    Speaking,
    Error,
}

sealed interface VoiceIntent {
    data object Play : VoiceIntent
    data object Pause : VoiceIntent
    data object Next : VoiceIntent
    data object Previous : VoiceIntent
    data object WhatTime : VoiceIntent
    data class OpenApp(val appId: String) : VoiceIntent
    data class Unsupported(val rawText: String) : VoiceIntent
}

data class ActionResult(
    val spokenText: String,
    val resumePlaybackAfterSpeech: Boolean,
)

data class AgentSettings(
    val preferredMusicPackage: String? = null,
    val appAliases: Map<String, String> = emptyMap(),
    val wakeWordModelFileName: String? = null,
    val whisperModelFileName: String? = null,
    val llmFallbackEnabled: Boolean = false,
)

data class AgentState(
    val isServiceRunning: Boolean = false,
    val phase: AgentPhase = AgentPhase.Idle,
    val lastWakeWordScore: Float? = null,
    val lastWakeWordEvent: String? = null,
    val lastTranscript: String? = null,
    val lastIntentLabel: String? = null,
    val lastActionResult: String? = null,
    val lastError: String? = null,
    val activeMediaApp: String? = null,
    val wakeWordFrontendInstalled: Boolean = false,
    val wakeWordModelInstalled: Boolean = false,
    val wakeWordModelName: String? = null,
    val wakeWordModelSource: String? = null,
    val whisperModelInstalled: Boolean = false,
    val whisperModelName: String? = null,
    val whisperModelSource: String? = null,
    val updatedAtMillis: Long = System.currentTimeMillis(),
)

data class LaunchableApp(
    val packageName: String,
    val label: String,
    val isMusicApp: Boolean,
)

data class MediaPlaybackSnapshot(
    val packageName: String? = null,
    val appLabel: String? = null,
    val isPlaying: Boolean = false,
)

data class MediaCommandResult(
    val success: Boolean,
    val packageName: String? = null,
    val launchedApp: Boolean = false,
)

fun VoiceIntent.label(): String {
    return when (this) {
        VoiceIntent.Next -> "Next"
        VoiceIntent.Pause -> "Pause"
        VoiceIntent.Play -> "Play"
        VoiceIntent.Previous -> "Previous"
        is VoiceIntent.OpenApp -> "OpenApp(${appId})"
        is VoiceIntent.Unsupported -> "Unsupported"
        VoiceIntent.WhatTime -> "WhatTime"
    }
}
