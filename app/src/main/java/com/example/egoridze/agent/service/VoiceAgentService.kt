package com.example.egoridze.agent.service

import android.Manifest
import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.os.SystemClock
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.example.egoridze.R
import com.example.egoridze.agent.audio.CommandCaptureEngine
import com.example.egoridze.agent.audio.ModelFileHelper
import com.example.egoridze.agent.audio.ShortRingBuffer
import com.example.egoridze.agent.audio.SpeechToTextEngine
import com.example.egoridze.agent.audio.TfliteWakeWordEngine
import com.example.egoridze.agent.audio.TtsResponder
import com.example.egoridze.agent.audio.WakeWordEngine
import com.example.egoridze.agent.audio.WakeWordEarconPlayer
import com.example.egoridze.agent.audio.WhisperCppSpeechToTextEngine
import com.example.egoridze.agent.model.ActionResult
import com.example.egoridze.agent.model.VoiceIntent
import com.example.egoridze.agent.model.label
import com.example.egoridze.agentAppContainer
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.util.Locale

class VoiceAgentService : Service() {
    companion object {
        const val ACTION_START_AGENT = "com.example.egoridze.action.START_AGENT"
        const val ACTION_STOP_AGENT = "com.example.egoridze.action.STOP_AGENT"

        private const val LOG_TAG = "VoiceAgentService"
        private const val CHANNEL_ID = "voice-agent"
        private const val NOTIFICATION_ID = 1_001
        private const val SAMPLE_RATE = 16_000
        private const val FRAME_SIZE = 1_280
        private const val PRE_ROLL_SAMPLES = SAMPLE_RATE / 2
        private const val DEBUG_WAKE_SCORE_THRESHOLD = 0.15f
        private const val DEBUG_WAKE_SCORE_LOG_INTERVAL_MS = 1_500L
        private const val WAKE_SCORE_THRESHOLD_FOR_DEBUG_TEXT = 0.50f

        private val timeFormatter = DateTimeFormatter.ofPattern("HH:mm", Locale.getDefault())

        fun startIntent(context: Context): Intent {
            return Intent(context, VoiceAgentService::class.java).setAction(ACTION_START_AGENT)
        }

        fun stopIntent(context: Context): Intent {
            return Intent(context, VoiceAgentService::class.java).setAction(ACTION_STOP_AGENT)
        }
    }

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val appContainer by lazy { applicationContext.agentAppContainer() }
    private val notificationManager by lazy {
        getSystemService(NotificationManager::class.java)
    }
    private val logger by lazy { appContainer.logger }

    private var agentJob: Job? = null
    private var audioRecord: AudioRecord? = null
    private var wakeWordEngine: WakeWordEngine? = null
    private var speechToTextEngine: SpeechToTextEngine? = null
    private var ttsResponder: TtsResponder? = null
    private var earconPlayer: WakeWordEarconPlayer? = null
    private var lastWakeScoreDebugAtMs = 0L

    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()
        logger.i(LOG_TAG, "VoiceAgentService created.")
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        logger.d(LOG_TAG, "onStartCommand: action=${intent?.action ?: "none"}")
        when (intent?.action) {
            ACTION_STOP_AGENT -> stopAgent()
            ACTION_START_AGENT -> startAgent()
        }
        return START_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        stopAgent()
        serviceScope.cancel()
        logger.i(LOG_TAG, "VoiceAgentService destroyed.")
        super.onDestroy()
    }

    private fun startAgent() {
        if (agentJob?.isActive == true) return
        if (!hasMicrophonePermission()) {
            reportError("Нет доступа к микрофону.")
            stopSelf()
            return
        }

        logger.i(LOG_TAG, "Starting foreground voice agent.")
        startForeground(NOTIFICATION_ID, buildNotification(getString(R.string.agent_notification_text)))
        appContainer.syncModelState()
        appContainer.stateStore.update { appContainer.stateMachine.onServiceStarted(it) }

        agentJob = serviceScope.launch {
            runCatching { runAgentLoop() }
                .onFailure { error ->
                    if (error !is CancellationException) {
                        logger.e(LOG_TAG, "Agent loop failed.", error)
                        reportError(buildThrowableMessage(error))
                    }
                }
            cleanupResources()
            appContainer.stateStore.update { appContainer.stateMachine.onStopped(it) }
            stopForeground(STOP_FOREGROUND_REMOVE)
            logger.i(LOG_TAG, "Foreground voice agent stopped.")
            stopSelf()
        }
    }

    private fun stopAgent() {
        logger.i(LOG_TAG, "Stop requested.")
        runCatching {
            audioRecord?.takeIf { it.recordingState == AudioRecord.RECORDSTATE_RECORDING }?.stop()
        }
        agentJob?.cancel()
        agentJob = null
    }

    @SuppressLint("MissingPermission")
    private suspend fun runAgentLoop() {
        val settings = appContainer.preferences.currentSettings()
        val wakeFrontendInstalled = ModelFileHelper.wakeWordFrontendAssetsAvailable(this)
        val wakeWordSelection = ModelFileHelper.currentWakeWordModelSelection(
            context = this,
            settings = settings,
        )
        val wakeWordInstalled = wakeFrontendInstalled && wakeWordSelection?.isAvailable == true
        val whisperModelSelection = ModelFileHelper.currentWhisperModelSelection(
            context = this,
            settings = settings,
        )
        val wakeWordModelFile = ModelFileHelper.ensureWakeWordModelFile(
            context = this,
            settings = settings,
        )
        val whisperModelFile = ModelFileHelper.ensureWhisperModelFile(
            context = this,
            settings = settings,
        )
        appContainer.stateStore.updateModelStatus(
            wakeWordFrontendInstalled = wakeFrontendInstalled,
            wakeWordInstalled = wakeWordInstalled,
            wakeWordModelName = wakeWordSelection?.fileName,
            wakeWordModelSource = wakeWordSelection?.sourceLabel,
            whisperModelInstalled = whisperModelSelection?.isAvailable == true,
            whisperModelName = whisperModelSelection?.fileName,
            whisperModelSource = whisperModelSelection?.sourceLabel,
        )
        logger.i(
            LOG_TAG,
            "Agent loop init: wakeFrontendInstalled=$wakeFrontendInstalled, wakeModel=${wakeWordSelection?.fileName ?: "none"}, wakeSource=${wakeWordSelection?.sourceLabel ?: "none"}, whisperModel=${whisperModelSelection?.fileName ?: "none"}, whisperSource=${whisperModelSelection?.sourceLabel ?: "none"}",
        )
        check(wakeWordInstalled) {
            "Wake word bundle не готов. Frontend assets: ${ModelFileHelper.wakeWordAssetPaths().joinToString()}, classifier=${wakeWordSelection?.fileName ?: "missing"}"
        }
        check(wakeWordModelFile?.exists() == true) { "Wake word classifier не найден ни во встроенных assets, ни среди пользовательских файлов." }
        check(whisperModelFile?.exists() == true) { "Whisper model не найдена ни во встроенных assets, ни среди пользовательских файлов." }

        val record = buildAudioRecord()
        val wakeWord = TfliteWakeWordEngine(
            context = this,
            classifierModelFile = wakeWordModelFile,
            logger = logger,
        )
        val captureEngine = CommandCaptureEngine()
        val stt = WhisperCppSpeechToTextEngine(this, appContainer.preferences)
        val tts = TtsResponder(this)
        val earcon = WakeWordEarconPlayer()

        audioRecord = record
        wakeWordEngine = wakeWord
        speechToTextEngine = stt
        ttsResponder = tts
        earconPlayer = earcon

        val preRollBuffer = ShortRingBuffer(PRE_ROLL_SAMPLES)
        val frame = ShortArray(FRAME_SIZE)

        record.startRecording()
        logger.i(
            LOG_TAG,
            "Microphone started: sampleRate=$SAMPLE_RATE, frameSize=$FRAME_SIZE, preRollSamples=$PRE_ROLL_SAMPLES",
        )
        appContainer.stateStore.update { appContainer.stateMachine.onWakeListening(it, 0f) }
        updateNotification("Слушаю ключевую фразу")

        while (agentJob?.isActive == true) {
            val read = record.read(frame, 0, frame.size)
            if (read <= 0) continue

            val chunk = if (read == frame.size) frame.copyOf() else frame.copyOf(read)
            preRollBuffer.append(chunk)

            val wakeWordResult = wakeWord.process(chunk)
            appContainer.stateStore.update {
                appContainer.stateMachine.onWakeListening(it, wakeWordResult.score)
            }
            maybeLogWakeScore(wakeWordResult.score)
            if (wakeWordResult.detected) {
                logger.i(
                    LOG_TAG,
                    "Wake word detected: phrase='hey rex', score=${"%.3f".format(Locale.US, wakeWordResult.score)}, success=true",
                )
                handleWakeWordDetected(
                    record = record,
                    captureEngine = captureEngine,
                    stt = stt,
                    tts = tts,
                    earcon = earcon,
                    preRoll = preRollBuffer.snapshot(),
                    wakeWordScore = wakeWordResult.score,
                )
                updateNotification("Слушаю ключевую фразу")
            }
        }
    }

    private suspend fun handleWakeWordDetected(
        record: AudioRecord,
        captureEngine: CommandCaptureEngine,
        stt: SpeechToTextEngine,
        tts: TtsResponder,
        earcon: WakeWordEarconPlayer,
        preRoll: ShortArray,
        wakeWordScore: Float,
    ) {
        val mediaSnapshot = appContainer.mediaControlGateway.snapshot()
        logger.i(
            LOG_TAG,
            "Handling wake event: mediaPackage=${mediaSnapshot.packageName ?: "none"}, mediaLabel=${mediaSnapshot.appLabel ?: "none"}, playing=${mediaSnapshot.isPlaying}",
        )
        if (mediaSnapshot.isPlaying) {
            val paused = appContainer.mediaControlGateway.pauseActiveSession()
            logger.i(LOG_TAG, "Paused active media before command: success=$paused")
        }

        appContainer.stateStore.update {
            appContainer.stateMachine.onWakeWordDetected(it, mediaSnapshot.appLabel, wakeWordScore)
        }
        earcon.playAcknowledgement()
        logger.i(LOG_TAG, "Wake acknowledgement sound played.")
        updateNotification("Записываю команду")

        val commandSamples = captureEngine.capture(record, preRoll)
        logger.i(
            LOG_TAG,
            "Command captured: samples=${commandSamples.size}, durationMs=${commandSamples.size * 1000 / SAMPLE_RATE}",
        )
        appContainer.stateStore.update { appContainer.stateMachine.onTranscribing(it) }
        updateNotification("Распознаю команду")

        val transcript = stt.transcribe(commandSamples, SAMPLE_RATE).trim()
        logger.i(LOG_TAG, "Transcript: ${if (transcript.isBlank()) "<empty>" else transcript}")
        val intent = appContainer.intentResolver.resolve(transcript)
        logger.i(LOG_TAG, "Intent resolved: ${intent.label()}")
        appContainer.stateStore.update {
            appContainer.stateMachine.onExecuting(it, transcript, intent)
        }
        updateNotification("Выполняю команду")

        val actionResult = executeIntent(intent)
        logger.i(
            LOG_TAG,
            "Agent reply: '${actionResult.spokenText}', resumeAfterSpeech=${actionResult.resumePlaybackAfterSpeech}",
        )
        appContainer.stateStore.update {
            appContainer.stateMachine.onSpeaking(it, actionResult)
        }
        updateNotification(actionResult.spokenText)
        val spoken = tts.speak(actionResult.spokenText)
        logger.i(LOG_TAG, "TTS completed: success=$spoken")

        if (actionResult.resumePlaybackAfterSpeech && mediaSnapshot.isPlaying) {
            val resumed = appContainer.mediaControlGateway.resume(
                mediaSnapshot.packageName ?: appContainer.preferences.currentSettings().preferredMusicPackage,
            )
            logger.i(LOG_TAG, "Resume after speech: success=$resumed")
        }

        appContainer.stateStore.update {
            appContainer.stateMachine.onWakeListening(it, it.lastWakeWordScore)
        }
        logger.i(LOG_TAG, "Returned to wake listening state.")
    }

    private fun maybeLogWakeScore(score: Float) {
        val now = SystemClock.elapsedRealtime()
        val shouldLog = score >= DEBUG_WAKE_SCORE_THRESHOLD && now - lastWakeScoreDebugAtMs >= DEBUG_WAKE_SCORE_LOG_INTERVAL_MS
        if (!shouldLog) return
        lastWakeScoreDebugAtMs = now
        logger.d(
            LOG_TAG,
            "Wake score observed: ${"%.3f".format(Locale.US, score)} (threshold=${"%.2f".format(Locale.US, WAKE_SCORE_THRESHOLD_FOR_DEBUG_TEXT)})",
        )
    }

    private suspend fun executeIntent(intent: VoiceIntent): ActionResult {
        val settings = appContainer.preferences.currentSettings()
        return when (intent) {
            VoiceIntent.Play -> {
                val result = appContainer.mediaControlGateway.play(settings.preferredMusicPackage)
                ActionResult(
                    spokenText = if (result.success) "Включаю музыку." else "Не удалось запустить музыку.",
                    resumePlaybackAfterSpeech = false,
                )
            }
            VoiceIntent.Pause -> {
                val success = appContainer.mediaControlGateway.pauseActiveSession()
                ActionResult(
                    spokenText = if (success) "Ставлю на паузу." else "Не нашел активное воспроизведение.",
                    resumePlaybackAfterSpeech = false,
                )
            }
            VoiceIntent.Next -> {
                val success = appContainer.mediaControlGateway.skipNext()
                ActionResult(
                    spokenText = if (success) "Переключаю на следующий трек." else "Не удалось переключить трек.",
                    resumePlaybackAfterSpeech = false,
                )
            }
            VoiceIntent.Previous -> {
                val success = appContainer.mediaControlGateway.skipPrevious()
                ActionResult(
                    spokenText = if (success) "Возвращаю предыдущий трек." else "Не удалось вернуть предыдущий трек.",
                    resumePlaybackAfterSpeech = false,
                )
            }
            VoiceIntent.WhatTime -> ActionResult(
                spokenText = "Сейчас ${LocalTime.now().format(timeFormatter)}.",
                resumePlaybackAfterSpeech = true,
            )
            is VoiceIntent.OpenApp -> {
                val app = appContainer.appDiscovery.resolveLaunchableApp(intent.appId, settings.appAliases)
                val success = app?.let { appContainer.appLauncher.launchPackage(it.packageName) } == true
                ActionResult(
                    spokenText = if (success) {
                        "Открываю ${app?.label}."
                    } else {
                        "Не удалось найти приложение ${intent.appId}."
                    },
                    resumePlaybackAfterSpeech = true,
                )
            }
            is VoiceIntent.Unsupported -> ActionResult(
                spokenText = if (intent.rawText.isBlank()) {
                    "Я не расслышал команду."
                } else {
                    "Пока не умею выполнять команду ${intent.rawText}."
                },
                resumePlaybackAfterSpeech = false,
            )
        }.also { result ->
            appContainer.stateStore.update { state ->
                state.copy(lastIntentLabel = intent.label(), lastActionResult = result.spokenText)
            }
        }
    }

    @SuppressLint("MissingPermission")
    private fun buildAudioRecord(): AudioRecord {
        val minBufferSize = AudioRecord.getMinBufferSize(
            SAMPLE_RATE,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT,
        )
        check(minBufferSize > 0) { "AudioRecord buffer size is invalid: $minBufferSize" }
        return AudioRecord.Builder()
            .setAudioSource(MediaRecorder.AudioSource.VOICE_RECOGNITION)
            .setAudioFormat(
                AudioFormat.Builder()
                    .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                    .setSampleRate(SAMPLE_RATE)
                    .setChannelMask(AudioFormat.CHANNEL_IN_MONO)
                    .build(),
            )
            .setBufferSizeInBytes(maxOf(minBufferSize * 4, FRAME_SIZE * 8))
            .build()
    }

    private fun hasMicrophonePermission(): Boolean {
        return ContextCompat.checkSelfPermission(
            this,
            Manifest.permission.RECORD_AUDIO,
        ) == android.content.pm.PackageManager.PERMISSION_GRANTED
    }

    private fun reportError(message: String) {
        appContainer.stateStore.update { appContainer.stateMachine.onError(it, message) }
        logger.e(LOG_TAG, message)
        updateNotification(message)
    }

    private fun buildThrowableMessage(error: Throwable): String {
        val messages = buildList {
            var current: Throwable? = error
            while (current != null) {
                val part = current.message?.takeIf { it.isNotBlank() } ?: current::class.java.simpleName
                if (isEmpty() || last() != part) {
                    add(part)
                }
                current = current.cause
            }
        }
        return messages.joinToString(separator = "\nCaused by: ")
            .ifBlank { "Голосовой агент остановлен из-за ошибки." }
    }

    private fun createNotificationChannel() {
        val channel = NotificationChannel(
            CHANNEL_ID,
            getString(R.string.agent_channel_name),
            NotificationManager.IMPORTANCE_LOW,
        ).apply {
            description = getString(R.string.agent_channel_description)
        }
        notificationManager.createNotificationChannel(channel)
    }

    private fun updateNotification(contentText: String) {
        notificationManager.notify(NOTIFICATION_ID, buildNotification(contentText))
    }

    private fun buildNotification(contentText: String): Notification {
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_home)
            .setContentTitle(getString(R.string.agent_notification_title))
            .setContentText(contentText)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .build()
    }

    private suspend fun cleanupResources() {
        runCatching {
            speechToTextEngine?.close()
            logger.i(LOG_TAG, "STT engine closed.")
        }.onFailure {
            logger.w(LOG_TAG, "Failed to close STT engine.", it)
        }
        runCatching {
            ttsResponder?.close()
            logger.i(LOG_TAG, "TTS responder closed.")
        }.onFailure {
            logger.w(LOG_TAG, "Failed to close TTS responder.", it)
        }
        runCatching {
            wakeWordEngine?.close()
            logger.i(LOG_TAG, "Wake word engine closed.")
        }.onFailure {
            logger.w(LOG_TAG, "Failed to close wake word engine.", it)
        }
        runCatching {
            earconPlayer?.close()
            logger.i(LOG_TAG, "Wake earcon player closed.")
        }.onFailure {
            logger.w(LOG_TAG, "Failed to close wake earcon player.", it)
        }
        runCatching {
            audioRecord?.apply {
                if (recordingState == AudioRecord.RECORDSTATE_RECORDING) {
                    stop()
                }
                release()
            }
            logger.i(LOG_TAG, "AudioRecord released.")
        }.onFailure {
            logger.w(LOG_TAG, "Failed to release AudioRecord.", it)
        }
        speechToTextEngine = null
        ttsResponder = null
        wakeWordEngine = null
        earconPlayer = null
        audioRecord = null
    }
}
