package com.example.egoridze.agent.audio

import android.content.Context
import android.os.Bundle
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import kotlinx.coroutines.CompletableDeferred
import java.util.Locale
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

class TtsResponder(
    context: Context,
) : AutoCloseable {
    private val initResult = CompletableDeferred<Int>()
    private val pendingUtterances = ConcurrentHashMap<String, CompletableDeferred<Boolean>>()
    private val textToSpeech = TextToSpeech(context.applicationContext) { status ->
        initResult.complete(status)
    }.apply {
        setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(utteranceId: String?) = Unit

            override fun onDone(utteranceId: String?) {
                utteranceId?.let { pendingUtterances.remove(it)?.complete(true) }
            }

            @Deprecated("Deprecated in Java")
            override fun onError(utteranceId: String?) {
                utteranceId?.let { pendingUtterances.remove(it)?.complete(false) }
            }

            override fun onError(utteranceId: String?, errorCode: Int) {
                utteranceId?.let { pendingUtterances.remove(it)?.complete(false) }
            }
        })
    }

    suspend fun speak(text: String): Boolean {
        val status = initResult.await()
        if (status != TextToSpeech.SUCCESS) return false

        val russianLocale = Locale.forLanguageTag("ru-RU")
        val locale = if (textToSpeech.isLanguageAvailable(russianLocale) >= TextToSpeech.LANG_AVAILABLE) {
            russianLocale
        } else {
            Locale.getDefault()
        }
        textToSpeech.language = locale

        val utteranceId = UUID.randomUUID().toString()
        val completion = CompletableDeferred<Boolean>()
        pendingUtterances[utteranceId] = completion

        val speakStatus = textToSpeech.speak(
            text,
            TextToSpeech.QUEUE_FLUSH,
            Bundle(),
            utteranceId,
        )
        if (speakStatus == TextToSpeech.ERROR) {
            pendingUtterances.remove(utteranceId)
            return false
        }

        return completion.await()
    }

    override fun close() {
        pendingUtterances.values.forEach { it.complete(false) }
        pendingUtterances.clear()
        textToSpeech.stop()
        textToSpeech.shutdown()
    }
}
