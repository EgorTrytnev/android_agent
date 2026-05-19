package com.example.egoridze.agent.audio

import android.content.Context
import android.os.SystemClock
import com.example.egoridze.agent.debug.AgentLogger
import org.tensorflow.lite.Interpreter
import java.io.File
import java.io.FileInputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.MappedByteBuffer
import java.nio.channels.FileChannel
import kotlin.math.max
import kotlin.random.Random

data class WakeWordResult(
    val score: Float,
    val detected: Boolean,
)

interface WakeWordEngine : AutoCloseable {
    fun process(frame: ShortArray): WakeWordResult
    override fun close()
}

class TfliteWakeWordEngine(
    context: Context,
    classifierModelFile: File? = null,
    private val threshold: Float = 0.5f,
    private val cooldownMs: Long = 1_500L,
    private val logger: AgentLogger? = null,
) : WakeWordEngine {
    private val wakeWordInterpreter = createWakeInterpreter(
        context = context,
        assetPath = classifierModelFile?.absolutePath ?: ModelFileHelper.WAKE_WORD_ASSET_PATH,
        isFilePath = classifierModelFile != null,
        stageLabel = "wake classifier",
        logger = logger,
        tag = LOG_TAG,
    )
    private val featureExtractor = OpenWakeWordTfliteFeatureExtractor(
        context = context,
        logger = logger,
    )
    private val cooldownGate = WakeWordCooldownGate(cooldownMs = cooldownMs)
    private val featureFrames = ArrayDeque<FloatArray>(FEATURE_HISTORY_LIMIT)
    private val wakeWordInputBuffer = ByteBuffer.allocateDirect(
        WAKE_WORD_INPUT_FRAMES * EMBEDDING_SIZE * Float.SIZE_BYTES,
    ).order(ByteOrder.nativeOrder())
    private val wakeWordOutputBuffer = ByteBuffer.allocateDirect(Float.SIZE_BYTES)
        .order(ByteOrder.nativeOrder())

    private var lastScore = 0f
    private var predictionCount = 0

    init {
        runCatching {
            wakeWordInterpreter.allocateTensors()
        }.getOrElse { error ->
            throw IllegalStateException("Wake classifier allocation failed.", error)
        }
        seedFeatureHistory()
        logger?.i(
            LOG_TAG,
            "Wake TFLite pipeline initialized: threshold=$threshold, cooldownMs=$cooldownMs, " +
                "wakeInput=${wakeWordInterpreter.getInputTensor(0).shape().contentToString()}, " +
                "wakeOutput=${wakeWordInterpreter.getOutputTensor(0).shape().contentToString()}",
        )
    }

    override fun process(frame: ShortArray): WakeWordResult {
        if (frame.isEmpty()) {
            return WakeWordResult(score = lastScore, detected = false)
        }

        val newEmbeddings = featureExtractor.process(frame)
        if (newEmbeddings.isEmpty()) {
            return WakeWordResult(score = lastScore, detected = false)
        }

        var score = 0f
        newEmbeddings.forEach { embedding ->
            appendFeatureFrame(embedding)
            predictionCount++
            val rawScore = runWakeWordInference()
            val gatedScore = if (predictionCount <= WARMUP_PREDICTIONS) 0f else rawScore
            score = max(score, gatedScore)
        }

        lastScore = score.coerceAtLeast(0f)
        val detected = cooldownGate.detect(score = lastScore, threshold = threshold)
        return WakeWordResult(score = lastScore, detected = detected)
    }

    override fun close() {
        runCatching { featureExtractor.close() }
        wakeWordInterpreter.close()
    }

    private fun appendFeatureFrame(embedding: FloatArray) {
        if (featureFrames.size >= FEATURE_HISTORY_LIMIT) {
            featureFrames.removeFirst()
        }
        val normalized = FloatArray(EMBEDDING_SIZE)
        embedding.copyInto(normalized, endIndex = minOf(EMBEDDING_SIZE, embedding.size))
        featureFrames.addLast(normalized)
    }

    private fun runWakeWordInference(): Float {
        wakeWordInputBuffer.clear()
        featureFrames
            .toList()
            .takeLast(WAKE_WORD_INPUT_FRAMES)
            .forEach { frame ->
                repeat(EMBEDDING_SIZE) { index ->
                    wakeWordInputBuffer.putFloat(frame[index])
                }
            }
        wakeWordInputBuffer.rewind()

        wakeWordOutputBuffer.clear()
        wakeWordInterpreter.run(wakeWordInputBuffer, wakeWordOutputBuffer)
        wakeWordOutputBuffer.rewind()
        return wakeWordOutputBuffer.float.coerceAtLeast(0f)
    }

    private fun seedFeatureHistory() {
        val random = Random(SEED_HISTORY_RANDOM_SEED)
        val bootstrapAudio = ShortArray(SEED_HISTORY_AUDIO_SAMPLES) {
            random.nextInt(from = -1_000, until = 1_001).toShort()
        }
        val seededEmbeddings = featureExtractor.process(bootstrapAudio)
        if (seededEmbeddings.isEmpty()) {
            repeat(WAKE_WORD_INPUT_FRAMES) {
                featureFrames.addLast(FloatArray(EMBEDDING_SIZE))
            }
            logger?.i(LOG_TAG, "Wake history seeding fell back to zero embeddings.")
            return
        }
        seededEmbeddings.takeLast(FEATURE_HISTORY_LIMIT).forEach(::appendFeatureFrame)
        while (featureFrames.size < WAKE_WORD_INPUT_FRAMES) {
            featureFrames.addFirst(FloatArray(EMBEDDING_SIZE))
        }
        featureExtractor.reset()
        logger?.i(
            LOG_TAG,
            "Wake history seeded from deterministic noise: embeddings=${seededEmbeddings.size}, retained=${featureFrames.size}",
        )
    }

    companion object {
        private const val LOG_TAG = "WakeWordEngine"
        private const val WAKE_WORD_INPUT_FRAMES = 16
        private const val EMBEDDING_SIZE = 96
        private const val FEATURE_HISTORY_LIMIT = 120
        private const val WARMUP_PREDICTIONS = 5
        private const val SEED_HISTORY_AUDIO_SAMPLES = 16_000 * 4
        private const val SEED_HISTORY_RANDOM_SEED = 17
    }
}

private class OpenWakeWordTfliteFeatureExtractor(
    context: Context,
    private val logger: AgentLogger?,
) : AutoCloseable {
    private val melspectrogramInterpreter = createWakeInterpreter(
        context = context,
        assetPath = ModelFileHelper.WAKE_WORD_MELSPECTROGRAM_ASSET_PATH,
        stageLabel = "wake melspectrogram",
        logger = logger,
        tag = LOG_TAG,
    )
    private val embeddingInterpreter = createWakeInterpreter(
        context = context,
        assetPath = ModelFileHelper.WAKE_WORD_EMBEDDING_ASSET_PATH,
        stageLabel = "wake embedding",
        logger = logger,
        tag = LOG_TAG,
    )
    private val rawAudioBuffer = ShortRingBuffer(RAW_AUDIO_HISTORY_SAMPLES)
    private val melspectrogramFrames = ArrayDeque<FloatArray>(MELSPECTROGRAM_HISTORY_LIMIT)
    private var remainder = ShortArray(0)
    private var currentMelspecInputSize = 1_280

    init {
        runCatching {
            melspectrogramInterpreter.resizeInput(0, intArrayOf(1, currentMelspecInputSize), true)
            melspectrogramInterpreter.allocateTensors()
            embeddingInterpreter.allocateTensors()
        }.getOrElse { error ->
            throw IllegalStateException("Wake feature extractor allocation failed.", error)
        }
        repeat(MELSPECTROGRAM_WINDOW_FRAMES) {
            melspectrogramFrames.addLast(FloatArray(MELSPECTROGRAM_BINS) { 1f })
        }
        logger?.i(
            LOG_TAG,
            "Wake TFLite preprocessor initialized: " +
                "melspecInput=${melspectrogramInterpreter.getInputTensor(0).shape().contentToString()}, " +
                "melspecOutput=${melspectrogramInterpreter.getOutputTensor(0).shape().contentToString()}, " +
                "embeddingInput=${embeddingInterpreter.getInputTensor(0).shape().contentToString()}, " +
                "embeddingOutput=${embeddingInterpreter.getOutputTensor(0).shape().contentToString()}",
        )
    }

    fun process(frame: ShortArray): List<FloatArray> {
        if (frame.isEmpty()) {
            return emptyList()
        }

        val combined = if (remainder.isEmpty()) {
            frame
        } else {
            ShortArray(remainder.size + frame.size).also { merged ->
                remainder.copyInto(merged, destinationOffset = 0)
                frame.copyInto(merged, destinationOffset = remainder.size)
            }
        }

        val wholeChunkCount = combined.size / AUDIO_CHUNK_SIZE
        val remainingStart = wholeChunkCount * AUDIO_CHUNK_SIZE
        remainder = if (remainingStart < combined.size) {
            combined.copyOfRange(remainingStart, combined.size)
        } else {
            ShortArray(0)
        }

        if (wholeChunkCount == 0) {
            return emptyList()
        }

        val embeddings = ArrayList<FloatArray>(wholeChunkCount)
        repeat(wholeChunkCount) { chunkIndex ->
            val start = chunkIndex * AUDIO_CHUNK_SIZE
            val end = start + AUDIO_CHUNK_SIZE
            val chunk = combined.copyOfRange(start, end)
            rawAudioBuffer.append(chunk)

            val melspectrogramInput = rawAudioBuffer.snapshotTail(AUDIO_CHUNK_SIZE + MELSPECTROGRAM_CONTEXT_SAMPLES)
            val melFrames = runMelspectrogram(melspectrogramInput)
            appendMelFrames(melFrames)

            val embedding = runEmbedding()
            embeddings += embedding
        }

        return embeddings
    }

    override fun close() {
        melspectrogramInterpreter.close()
        embeddingInterpreter.close()
    }

    fun reset() {
        rawAudioBuffer.clear()
        melspectrogramFrames.clear()
        repeat(MELSPECTROGRAM_WINDOW_FRAMES) {
            melspectrogramFrames.addLast(FloatArray(MELSPECTROGRAM_BINS) { 1f })
        }
        remainder = ShortArray(0)
    }

    private fun appendMelFrames(frames: List<FloatArray>) {
        frames.forEach { frame ->
            if (melspectrogramFrames.size >= MELSPECTROGRAM_HISTORY_LIMIT) {
                melspectrogramFrames.removeFirst()
            }
            melspectrogramFrames.addLast(frame)
        }
    }

    private fun runMelspectrogram(audio: ShortArray): List<FloatArray> {
        ensureMelspectrogramInputSize(audio.size)

        val inputBuffer = ByteBuffer.allocateDirect(audio.size * Float.SIZE_BYTES)
            .order(ByteOrder.nativeOrder())
        audio.forEach { sample ->
            inputBuffer.putFloat(sample.toFloat())
        }
        inputBuffer.rewind()

        val outputTensor = melspectrogramInterpreter.getOutputTensor(0)
        val outputShape = outputTensor.shape()
        val outputBuffer = ByteBuffer.allocateDirect(outputTensor.numElements() * Float.SIZE_BYTES)
            .order(ByteOrder.nativeOrder())

        melspectrogramInterpreter.run(inputBuffer, outputBuffer)
        outputBuffer.rewind()

        val frameCount = outputShape.getOrElse(1) { 0 }
        val melBins = outputShape.getOrElse(2) { MELSPECTROGRAM_BINS }
        val frames = ArrayList<FloatArray>(frameCount)
        repeat(frameCount) {
            val frame = FloatArray(melBins)
            repeat(melBins) { melIndex ->
                frame[melIndex] = outputBuffer.float / MELSPECTROGRAM_SCALE + MELSPECTROGRAM_OFFSET
            }
            frames += frame
        }
        return frames
    }

    private fun runEmbedding(): FloatArray {
        val melWindow = melspectrogramFrames.toList().takeLast(MELSPECTROGRAM_WINDOW_FRAMES)
        val inputBuffer = ByteBuffer.allocateDirect(
            MELSPECTROGRAM_WINDOW_FRAMES * MELSPECTROGRAM_BINS * Float.SIZE_BYTES,
        ).order(ByteOrder.nativeOrder())
        melWindow.forEach { frame ->
            repeat(MELSPECTROGRAM_BINS) { melIndex ->
                inputBuffer.putFloat(frame[melIndex])
            }
        }
        inputBuffer.rewind()

        val outputTensor = embeddingInterpreter.getOutputTensor(0)
        val outputBuffer = ByteBuffer.allocateDirect(outputTensor.numElements() * Float.SIZE_BYTES)
            .order(ByteOrder.nativeOrder())

        embeddingInterpreter.run(inputBuffer, outputBuffer)
        outputBuffer.rewind()

        return FloatArray(outputTensor.numElements()) { outputBuffer.float }
    }

    private fun ensureMelspectrogramInputSize(sampleCount: Int) {
        if (currentMelspecInputSize == sampleCount) return
        runCatching {
            melspectrogramInterpreter.resizeInput(0, intArrayOf(1, sampleCount), true)
            melspectrogramInterpreter.allocateTensors()
            currentMelspecInputSize = sampleCount
        }.getOrElse { error ->
            throw IllegalStateException(
                "Wake melspectrogram resize failed for sampleCount=$sampleCount.",
                error,
            )
        }
    }

    companion object {
        private const val LOG_TAG = "WakeWordPreprocessor"
        private const val AUDIO_CHUNK_SIZE = 1_280
        private const val RAW_AUDIO_HISTORY_SAMPLES = 160_000
        private const val MELSPECTROGRAM_CONTEXT_SAMPLES = 160 * 3
        private const val MELSPECTROGRAM_WINDOW_FRAMES = 76
        private const val MELSPECTROGRAM_HISTORY_LIMIT = 10 * 97
        private const val MELSPECTROGRAM_BINS = 32
        private const val MELSPECTROGRAM_SCALE = 10f
        private const val MELSPECTROGRAM_OFFSET = 2f
    }
}

private fun createWakeInterpreter(
    context: Context,
    assetPath: String,
    isFilePath: Boolean = false,
    stageLabel: String,
    logger: AgentLogger?,
    tag: String,
): Interpreter {
    logger?.i(
        tag,
        "Loading $stageLabel model from ${if (isFilePath) "file" else "asset"}=$assetPath",
    )
    return runCatching {
        val mappedBuffer = if (isFilePath) {
            loadWakeMappedFile(assetPath)
        } else {
            loadWakeMappedAsset(context, assetPath)
        }
        Interpreter(mappedBuffer, createWakeInterpreterOptions())
    }.getOrElse { error ->
        throw IllegalStateException("Failed to create $stageLabel interpreter.", error)
    }
}

private fun createWakeInterpreterOptions(): Interpreter.Options {
    return Interpreter.Options().apply {
        setNumThreads(2)
        setUseXNNPACK(false)
    }
}

private fun loadWakeMappedAsset(context: Context, assetPath: String): MappedByteBuffer {
    val fileDescriptor = context.assets.openFd(assetPath)
    FileInputStream(fileDescriptor.fileDescriptor).channel.use { channel ->
        return channel.map(
            FileChannel.MapMode.READ_ONLY,
            fileDescriptor.startOffset,
            fileDescriptor.declaredLength,
        )
    }
}

private fun loadWakeMappedFile(filePath: String): MappedByteBuffer {
    FileInputStream(filePath).channel.use { channel ->
        return channel.map(
            FileChannel.MapMode.READ_ONLY,
            0L,
            channel.size(),
        )
    }
}

class WakeWordCooldownGate(
    private val cooldownMs: Long,
    private val clockMs: () -> Long = { SystemClock.elapsedRealtime() },
) {
    private var lastDetectionAtMs = 0L

    fun detect(score: Float, threshold: Float): Boolean {
        val now = clockMs()
        val detected = score >= threshold && now - lastDetectionAtMs >= cooldownMs
        if (detected) {
            lastDetectionAtMs = now
        }
        return detected
    }
}
