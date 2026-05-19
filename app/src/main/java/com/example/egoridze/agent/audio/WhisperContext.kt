package com.example.egoridze.agent.audio

import android.os.Build
import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.Executors

private const val LOG_TAG = "WhisperContext"

class WhisperContext private constructor(private var ptr: Long) {
    private val scope = CoroutineScope(
        Executors.newSingleThreadExecutor().asCoroutineDispatcher(),
    )

    suspend fun transcribeData(data: FloatArray): String = withContext(scope.coroutineContext) {
        require(ptr != 0L) { "Whisper context has already been released." }
        val numThreads = WhisperCpuConfig.preferredThreadCount
        WhisperLib.fullTranscribe(ptr, numThreads, data)
        val segmentCount = WhisperLib.getTextSegmentCount(ptr)
        return@withContext buildString {
            for (index in 0 until segmentCount) {
                append(WhisperLib.getTextSegment(ptr, index))
            }
        }
    }

    suspend fun release() = withContext(scope.coroutineContext) {
        if (ptr != 0L) {
            WhisperLib.freeContext(ptr)
            ptr = 0
        }
    }

    @Suppress("ProtectedInFinal")
    protected fun finalize() {
        runBlocking {
            release()
        }
    }

    companion object {
        fun createContextFromFile(filePath: String): WhisperContext {
            val ptr = WhisperLib.initContext(filePath)
            check(ptr != 0L) { "Couldn't create whisper context with path $filePath" }
            return WhisperContext(ptr)
        }

        fun getSystemInfo(): String = WhisperLib.getSystemInfo()
    }
}

private object WhisperLib {
    init {
        Log.d(LOG_TAG, "Primary ABI: ${Build.SUPPORTED_ABIS.firstOrNull()}")
        val cpuInfo = runCatching {
            File("/proc/cpuinfo").inputStream().bufferedReader().use { it.readText() }
        }.getOrNull().orEmpty()
        when {
            Build.SUPPORTED_ABIS.firstOrNull() == "armeabi-v7a" && cpuInfo.contains("vfpv4") -> {
                System.loadLibrary("whisper_vfpv4")
            }
            Build.SUPPORTED_ABIS.firstOrNull() == "arm64-v8a" && cpuInfo.contains("fphp") -> {
                System.loadLibrary("whisper_v8fp16_va")
            }
            else -> {
                System.loadLibrary("whisper")
            }
        }
    }

    external fun initContext(modelPath: String): Long
    external fun freeContext(contextPtr: Long)
    external fun fullTranscribe(contextPtr: Long, numThreads: Int, audioData: FloatArray)
    external fun getTextSegmentCount(contextPtr: Long): Int
    external fun getTextSegment(contextPtr: Long, index: Int): String
    external fun getSystemInfo(): String
}
