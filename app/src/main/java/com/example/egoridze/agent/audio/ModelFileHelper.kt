package com.example.egoridze.agent.audio

import android.content.Context
import com.example.egoridze.agent.model.AgentSettings
import java.io.File

object ModelFileHelper {
    const val WAKE_WORD_ASSET_PATH = "models/wakeword/hey_rex.tflite"
    const val WAKE_WORD_MELSPECTROGRAM_ASSET_PATH = "models/wakeword/melspectrogram.tflite"
    const val WAKE_WORD_EMBEDDING_ASSET_PATH = "models/wakeword/embedding_model.tflite"
    const val BUNDLED_WAKE_WORD_FILE_NAME = "hey_rex.tflite"
    const val DEFAULT_IMPORTED_WAKE_WORD_FILE_NAME = "custom_wake_model.tflite"
    const val BUNDLED_WHISPER_ASSET_PATH = "models/STT/ggml-base.bin"
    const val BUNDLED_WHISPER_FILE_NAME = "ggml-base.bin"
    const val BUNDLED_SOURCE_LABEL = "Bundled asset"
    const val IMPORTED_SOURCE_LABEL = "Imported file"

    data class ModelSelection(
        val fileName: String,
        val sourceLabel: String,
        val isAvailable: Boolean,
    )

    fun wakeWordFrontendAssetsAvailable(context: Context): Boolean {
        return wakeWordFrontendAssetPaths().all { assetExists(context, it) }
    }

    fun wakeWordBundleAvailable(context: Context, settings: AgentSettings): Boolean {
        return wakeWordFrontendAssetsAvailable(context) &&
            currentWakeWordModelSelection(context, settings)?.isAvailable == true
    }

    fun wakeWordFrontendAssetPaths(): List<String> {
        return listOf(
            WAKE_WORD_ASSET_PATH,
            WAKE_WORD_MELSPECTROGRAM_ASSET_PATH,
            WAKE_WORD_EMBEDDING_ASSET_PATH,
        )
    }

    fun wakeWordAssetPaths(): List<String> = wakeWordFrontendAssetPaths()

    fun wakeWordClassifierModelsDir(context: Context): File {
        return File(context.filesDir, "models/wakeword")
    }

    fun currentWakeWordModelSelection(context: Context, settings: AgentSettings): ModelSelection? {
        val modelsDir = wakeWordClassifierModelsDir(context)
        val importedFileName = settings.wakeWordModelFileName
        if (!importedFileName.isNullOrBlank()) {
            val importedFile = File(modelsDir, importedFileName)
            if (importedFile.exists()) {
                return ModelSelection(
                    fileName = importedFile.name,
                    sourceLabel = IMPORTED_SOURCE_LABEL,
                    isAvailable = true,
                )
            }
        }

        if (bundledWakeWordAssetExists(context)) {
            return ModelSelection(
                fileName = BUNDLED_WAKE_WORD_FILE_NAME,
                sourceLabel = BUNDLED_SOURCE_LABEL,
                isAvailable = true,
            )
        }

        return null
    }

    fun ensureWakeWordModelFile(context: Context, settings: AgentSettings): File? {
        val modelsDir = wakeWordClassifierModelsDir(context).apply { mkdirs() }
        val importedFileName = settings.wakeWordModelFileName
        if (!importedFileName.isNullOrBlank()) {
            val importedFile = File(modelsDir, importedFileName)
            if (importedFile.exists()) {
                return importedFile
            }
        }

        if (!bundledWakeWordAssetExists(context)) {
            return null
        }

        val bundledFile = File(modelsDir, BUNDLED_WAKE_WORD_FILE_NAME)
        copyAssetIfNeeded(
            context = context,
            assetPath = WAKE_WORD_ASSET_PATH,
            destinationFile = bundledFile,
        )
        return bundledFile
    }

    private fun assetExists(context: Context, assetPath: String): Boolean {
        return try {
            context.assets.open(assetPath).use { true }
        } catch (_: Exception) {
            false
        }
    }

    fun bundledWakeWordAssetExists(context: Context): Boolean {
        return assetExists(context, WAKE_WORD_ASSET_PATH)
    }

    fun bundledWhisperAssetExists(context: Context): Boolean {
        return try {
            context.assets.open(BUNDLED_WHISPER_ASSET_PATH).use { true }
        } catch (_: Exception) {
            false
        }
    }

    fun whisperModelsDir(context: Context): File {
        return File(context.filesDir, "models/stt")
    }

    fun currentWhisperModelSelection(context: Context, settings: AgentSettings): ModelSelection? {
        val modelsDir = whisperModelsDir(context)
        val importedFileName = settings.whisperModelFileName
        if (!importedFileName.isNullOrBlank()) {
            val importedFile = File(modelsDir, importedFileName)
            if (importedFile.exists()) {
                return ModelSelection(
                    fileName = importedFile.name,
                    sourceLabel = IMPORTED_SOURCE_LABEL,
                    isAvailable = true,
                )
            }
        }

        if (bundledWhisperAssetExists(context)) {
            return ModelSelection(
                fileName = BUNDLED_WHISPER_FILE_NAME,
                sourceLabel = BUNDLED_SOURCE_LABEL,
                isAvailable = true,
            )
        }

        return null
    }

    fun ensureWhisperModelFile(context: Context, settings: AgentSettings): File? {
        val modelsDir = whisperModelsDir(context).apply { mkdirs() }
        val importedFileName = settings.whisperModelFileName
        if (!importedFileName.isNullOrBlank()) {
            val importedFile = File(modelsDir, importedFileName)
            if (importedFile.exists()) {
                return importedFile
            }
        }

        if (!bundledWhisperAssetExists(context)) {
            return null
        }

        val bundledFile = File(modelsDir, BUNDLED_WHISPER_FILE_NAME)
        copyAssetIfNeeded(
            context = context,
            assetPath = BUNDLED_WHISPER_ASSET_PATH,
            destinationFile = bundledFile,
        )
        return bundledFile
    }

    private fun copyAssetIfNeeded(
        context: Context,
        assetPath: String,
        destinationFile: File,
    ) {
        val assetLength = context.assets.openFd(assetPath).use { it.length }
        if (!destinationFile.exists() || destinationFile.length() != assetLength) {
            context.assets.open(assetPath).use { input ->
                destinationFile.outputStream().use { output ->
                    input.copyTo(output)
                }
            }
        }
    }
}
