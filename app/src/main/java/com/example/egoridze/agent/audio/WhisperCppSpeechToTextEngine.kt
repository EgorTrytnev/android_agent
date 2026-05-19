package com.example.egoridze.agent.audio

import android.content.Context
import com.example.egoridze.agent.storage.AgentPreferences
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

class WhisperCppSpeechToTextEngine(
    context: Context,
    private val preferences: AgentPreferences,
) : SpeechToTextEngine {
    private val appContext = context.applicationContext
    private val mutex = Mutex()
    private var whisperContext: WhisperContext? = null
    private var loadedModelPath: String? = null

    override suspend fun transcribe(samples: ShortArray, sampleRate: Int): String {
        require(sampleRate == SAMPLE_RATE) {
            "Whisper.cpp engine expects $SAMPLE_RATE Hz audio, got $sampleRate."
        }
        val context = getOrCreateContext()
        val floatAudio = FloatArray(samples.size) { index ->
            (samples[index] / 32767.0f).coerceIn(-1f, 1f)
        }
        return context.transcribeData(floatAudio).trim()
    }

    override suspend fun close() {
        mutex.withLock {
            whisperContext?.release()
            whisperContext = null
            loadedModelPath = null
        }
    }

    private suspend fun getOrCreateContext(): WhisperContext {
        return mutex.withLock {
            val modelFile = ModelFileHelper.ensureWhisperModelFile(
                context = appContext,
                settings = preferences.currentSettings(),
            ) ?: error("Whisper model is not available.")
            check(modelFile.exists()) {
                "Whisper model file ${modelFile.name} does not exist."
            }
            val modelPath = modelFile.absolutePath
            val currentContext = whisperContext
            if (currentContext != null && loadedModelPath == modelPath) {
                return@withLock currentContext
            }

            whisperContext?.release()
            WhisperContext.createContextFromFile(modelPath).also {
                whisperContext = it
                loadedModelPath = modelPath
            }
        }
    }

    companion object {
        private const val SAMPLE_RATE = 16_000
    }
}
