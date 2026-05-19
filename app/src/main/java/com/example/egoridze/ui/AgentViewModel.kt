package com.example.egoridze.ui

import android.app.Application
import android.net.Uri
import androidx.documentfile.provider.DocumentFile
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.egoridze.agent.audio.ModelFileHelper
import com.example.egoridze.agent.audio.TfliteWakeWordEngine
import com.example.egoridze.agent.audio.TtsResponder
import com.example.egoridze.agent.audio.WhisperCppSpeechToTextEngine
import com.example.egoridze.agent.debug.DebugLogEntry
import com.example.egoridze.agent.model.AgentSettings
import com.example.egoridze.agent.model.AgentState
import com.example.egoridze.agent.model.LaunchableApp
import com.example.egoridze.agentAppContainer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.io.File

data class AgentUiState(
    val agentState: AgentState = AgentState(),
    val settings: AgentSettings = AgentSettings(),
    val launcherApps: List<LaunchableApp> = emptyList(),
    val musicApps: List<LaunchableApp> = emptyList(),
    val debugLogs: List<DebugLogEntry> = emptyList(),
)

class AgentViewModel(
    application: Application,
) : AndroidViewModel(application) {
    private val container = application.agentAppContainer()
    private val launcherApps = MutableStateFlow<List<LaunchableApp>>(emptyList())
    private val musicApps = MutableStateFlow<List<LaunchableApp>>(emptyList())

    val uiState: StateFlow<AgentUiState> = combine(
        container.stateStore.state,
        container.preferences.settingsFlow,
        launcherApps,
        musicApps,
        container.debugConsoleStore.entries,
    ) { agentState, settings, launchers, music, debugLogs ->
        AgentUiState(
            agentState = agentState,
            settings = settings,
            launcherApps = launchers,
            musicApps = music,
            debugLogs = debugLogs,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = AgentUiState(),
    )

    init {
        container.logger.i("AgentViewModel", "UI ViewModel initialized.")
        refreshInstalledApps()
        refreshModelState()
    }

    fun refreshInstalledApps() {
        viewModelScope.launch(Dispatchers.IO) {
            launcherApps.value = container.appDiscovery.getLaunchableApps()
            musicApps.value = container.appDiscovery.getMusicApps()
            container.logger.i(
                "AgentViewModel",
                "Installed apps refreshed: launchers=${launcherApps.value.size}, musicApps=${musicApps.value.size}",
            )
        }
    }

    fun refreshModelState() {
        container.syncModelState()
    }

    fun setPreferredMusicPackage(packageName: String?) {
        container.preferences.setPreferredMusicPackage(packageName)
        container.logger.i("AgentViewModel", "Preferred music package changed to ${packageName ?: "none"}")
    }

    fun saveAlias(alias: String, packageName: String) {
        container.preferences.upsertAppAlias(alias, packageName)
        container.logger.i("AgentViewModel", "Alias saved: '$alias' -> $packageName")
    }

    fun removeAlias(alias: String) {
        container.preferences.removeAlias(alias)
        container.logger.i("AgentViewModel", "Alias removed: '$alias'")
    }

    fun importWhisperModel(uri: Uri) {
        viewModelScope.launch(Dispatchers.IO) {
            val application = getApplication<Application>()
            val modelsDir = ModelFileHelper.whisperModelsDir(application).apply { mkdirs() }
            val sourceName = DocumentFile.fromSingleUri(application, uri)?.name.orEmpty()
            val fileName = when {
                sourceName.isBlank() -> "ggml-base.bin"
                sourceName.endsWith(".bin") -> sourceName
                else -> "$sourceName.bin"
            }
            val outputFile = File(modelsDir, fileName)
            application.contentResolver.openInputStream(uri)?.use { input ->
                outputFile.outputStream().use { output ->
                    input.copyTo(output)
                }
            }
            container.preferences.setWhisperModelFileName(outputFile.name)
            container.syncModelState()
            container.logger.i("AgentViewModel", "Custom whisper model imported: ${outputFile.name}")
        }
    }

    fun importWakeWordModel(uri: Uri) {
        viewModelScope.launch(Dispatchers.IO) {
            val application = getApplication<Application>()
            val modelsDir = ModelFileHelper.wakeWordClassifierModelsDir(application).apply { mkdirs() }
            val sourceName = DocumentFile.fromSingleUri(application, uri)?.name.orEmpty()
            val fileName = when {
                sourceName.isBlank() -> ModelFileHelper.DEFAULT_IMPORTED_WAKE_WORD_FILE_NAME
                sourceName.endsWith(".tflite", ignoreCase = true) -> sourceName
                else -> "$sourceName.tflite"
            }
            val outputFile = File(modelsDir, fileName)
            application.contentResolver.openInputStream(uri)?.use { input ->
                outputFile.outputStream().use { output ->
                    input.copyTo(output)
                }
            }
            container.preferences.setWakeWordModelFileName(outputFile.name)
            container.syncModelState()
            container.logger.i("AgentViewModel", "Custom wake word model imported: ${outputFile.name}")
        }
    }

    fun useBundledWakeWordModel() {
        container.preferences.setWakeWordModelFileName(null)
        container.syncModelState()
        container.logger.i("AgentViewModel", "Switched back to bundled wake word model.")
    }

    fun useBundledWhisperModel() {
        container.preferences.setWhisperModelFileName(null)
        container.syncModelState()
        container.logger.i("AgentViewModel", "Switched back to bundled whisper model.")
    }

    fun runWakeSelfCheck() {
        viewModelScope.launch(Dispatchers.IO) {
            val application = getApplication<Application>()
            val settings = container.preferences.currentSettings()
            val wakeFrontendInstalled = ModelFileHelper.wakeWordFrontendAssetsAvailable(application)
            val wakeWordSelection = ModelFileHelper.currentWakeWordModelSelection(
                context = application,
                settings = settings,
            )
            if (!wakeFrontendInstalled || wakeWordSelection == null) {
                container.logger.e(
                    "AgentDiagnostics",
                    "Wake self-check skipped: frontendReady=$wakeFrontendInstalled, classifier=${wakeWordSelection?.fileName ?: "missing"}, requiredAssets=${ModelFileHelper.wakeWordAssetPaths()}",
                )
                return@launch
            }
            val wakeWordModelFile = ModelFileHelper.ensureWakeWordModelFile(
                context = application,
                settings = settings,
            )
            container.logger.i(
                "AgentDiagnostics",
                "Starting wake self-check (TFLite): classifier=${wakeWordSelection.fileName}, source=${wakeWordSelection.sourceLabel}",
            )
            runCatching {
                val engine = TfliteWakeWordEngine(
                    context = application,
                    classifierModelFile = wakeWordModelFile,
                    logger = container.logger,
                )
                try {
                    repeat(6) { engine.process(ShortArray(1_280)) }
                } finally {
                    engine.close()
                }
            }.onSuccess {
                container.logger.i("AgentDiagnostics", "Wake self-check completed successfully.")
            }.onFailure { error ->
                container.logger.e("AgentDiagnostics", "Wake self-check failed.", error)
            }
        }
    }

    fun runSttSelfCheck() {
        viewModelScope.launch(Dispatchers.IO) {
            val application = getApplication<Application>()
            container.logger.i("AgentDiagnostics", "Starting STT self-check.")
            val result = runCatching {
                val engine = WhisperCppSpeechToTextEngine(application, container.preferences)
                try {
                    engine.transcribe(ShortArray(16_000), 16_000)
                } finally {
                    engine.close()
                }
            }
            result.onSuccess { transcript ->
                container.logger.i(
                    "AgentDiagnostics",
                    "STT self-check completed. Transcript='${if (transcript.isBlank()) "<empty>" else transcript}'",
                )
            }.onFailure { error ->
                container.logger.e("AgentDiagnostics", "STT self-check failed.", error)
            }
        }
    }

    fun runTtsSelfCheck() {
        viewModelScope.launch(Dispatchers.IO) {
            val application = getApplication<Application>()
            container.logger.i("AgentDiagnostics", "Starting TTS self-check.")
            val result = runCatching {
                val responder = TtsResponder(application)
                try {
                    responder.speak("Проверка синтеза речи.")
                } finally {
                    responder.close()
                }
            }
            result.onSuccess { success ->
                container.logger.i("AgentDiagnostics", "TTS self-check completed: success=$success")
            }.onFailure { error ->
                container.logger.e("AgentDiagnostics", "TTS self-check failed.", error)
            }
        }
    }

    fun clearDebugLogs() {
        container.logger.clear()
        container.logger.i("AgentViewModel", "Debug console cleared.")
    }

    companion object {
        fun factory(application: Application) = viewModelFactory {
            initializer { AgentViewModel(application) }
        }
    }
}
