package com.example.egoridze.agent

import android.content.Context
import com.example.egoridze.agent.debug.AgentLogger
import com.example.egoridze.agent.debug.DebugConsoleStore
import com.example.egoridze.agent.audio.ModelFileHelper
import com.example.egoridze.agent.discovery.AndroidAppLauncher
import com.example.egoridze.agent.discovery.InstalledAppDiscovery
import com.example.egoridze.agent.intent.DisabledLlmFallbackResolver
import com.example.egoridze.agent.intent.IntentResolver
import com.example.egoridze.agent.intent.LlmFallbackResolver
import com.example.egoridze.agent.intent.RuleFirstIntentResolver
import com.example.egoridze.agent.media.AndroidMediaSessionClient
import com.example.egoridze.agent.media.MediaControlGateway
import com.example.egoridze.agent.media.MediaSessionClient
import com.example.egoridze.agent.media.SystemMediaControlGateway
import com.example.egoridze.agent.state.AgentStateStore
import com.example.egoridze.agent.state.VoiceAgentStateMachine
import com.example.egoridze.agent.storage.AgentPreferences

class AgentAppContainer(context: Context) {
    companion object {
        private const val LOG_TAG = "AgentAppContainer"
    }

    private val appContext = context.applicationContext

    val preferences = AgentPreferences(appContext)
    val stateStore = AgentStateStore()
    val debugConsoleStore = DebugConsoleStore()
    val logger = AgentLogger(debugConsoleStore)
    val stateMachine = VoiceAgentStateMachine()
    val appDiscovery = InstalledAppDiscovery(appContext)
    val appLauncher = AndroidAppLauncher(appContext)
    val llmFallbackResolver: LlmFallbackResolver = DisabledLlmFallbackResolver()
    val intentResolver: IntentResolver = RuleFirstIntentResolver(
        llmFallbackResolver = llmFallbackResolver,
        isLlmFallbackEnabled = { preferences.currentSettings().llmFallbackEnabled },
    )
    val mediaSessionClient: MediaSessionClient = AndroidMediaSessionClient(appContext)
    val mediaControlGateway: MediaControlGateway = SystemMediaControlGateway(
        mediaSessionClient = mediaSessionClient,
        appLauncher = appLauncher,
        logger = logger,
    )

    init {
        logger.i(LOG_TAG, "Agent container initialized.")
        syncModelState()
    }

    fun syncModelState() {
        val settings = preferences.currentSettings()
        val wakeWordSelection = ModelFileHelper.currentWakeWordModelSelection(
            context = appContext,
            settings = settings,
        )
        val whisperSelection = ModelFileHelper.currentWhisperModelSelection(
            context = appContext,
            settings = settings,
        )
        val wakeFrontendInstalled = ModelFileHelper.wakeWordFrontendAssetsAvailable(appContext)
        stateStore.updateModelStatus(
            wakeWordFrontendInstalled = wakeFrontendInstalled,
            wakeWordInstalled = wakeFrontendInstalled && wakeWordSelection?.isAvailable == true,
            wakeWordModelName = wakeWordSelection?.fileName,
            wakeWordModelSource = wakeWordSelection?.sourceLabel,
            whisperModelInstalled = whisperSelection?.isAvailable == true,
            whisperModelName = whisperSelection?.fileName,
            whisperModelSource = whisperSelection?.sourceLabel,
        )
        logger.i(
            LOG_TAG,
            "Model sync: wakeFrontendInstalled=$wakeFrontendInstalled, " +
                "wakeModel=${wakeWordSelection?.fileName ?: "none"}, " +
                "wakeSource=${wakeWordSelection?.sourceLabel ?: "none"}, " +
                "whisperModel=${whisperSelection?.fileName ?: "none"}, " +
                "source=${whisperSelection?.sourceLabel ?: "none"}",
        )
    }
}
