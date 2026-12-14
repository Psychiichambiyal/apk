package com.englishtutor.offline.speech

import android.content.Context
import android.media.AudioAttributes
import android.os.Bundle
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import java.util.Locale
import java.util.UUID

/**
 * Offline Text-to-Speech wrapper using Android's built-in TTS engine.
 * Uses USAGE_VOICE_COMMUNICATION audio attributes so hardware AcousticEchoCanceler
 * can cleanly suppress speaker bleed during two-way barge-in.
 */
class TtsSpeaker(
    context: Context,
    private val onReady: (Boolean) -> Unit
) {
    private var tts: TextToSpeech? = null
    private var isReady = false
    private var currentCallback: (() -> Unit)? = null

    init {
        tts = TextToSpeech(context.applicationContext) { status ->
            val engine = tts
            if (status == TextToSpeech.SUCCESS && engine != null) {
                val res = engine.setLanguage(Locale.US)
                engine.setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_VOICE_COMMUNICATION)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                        .build()
                )
                engine.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                    override fun onStart(utteranceId: String?) {}
                    override fun onDone(utteranceId: String?) {
                        val cb = currentCallback
                        currentCallback = null
                        cb?.invoke()
                    }

                    @Deprecated("Deprecated in Java")
                    override fun onError(utteranceId: String?) {
                        val cb = currentCallback
                        currentCallback = null
                        cb?.invoke()
                    }

                    override fun onStop(utteranceId: String?, interrupted: Boolean) {
                        currentCallback = null
                    }
                })
                isReady = res != TextToSpeech.LANG_MISSING_DATA &&
                    res != TextToSpeech.LANG_NOT_SUPPORTED
                onReady(isReady)
            } else {
                isReady = false
                onReady(false)
            }
        }
    }

    fun speak(
        text: String,
        speechRate: Float = 0.9f,
        onDone: () -> Unit
    ) {
        val engine = tts
        if (!isReady || engine == null || text.isBlank()) {
            onDone()
            return
        }
        currentCallback = onDone
        engine.setSpeechRate(speechRate.coerceIn(0.6f, 1.3f))
        val id = UUID.randomUUID().toString()
        val params = Bundle()
        engine.speak(text, TextToSpeech.QUEUE_FLUSH, params, id)
    }

    fun stopImmediately() {
        currentCallback = null
        tts?.stop()
    }

    fun release() {
        currentCallback = null
        tts?.stop()
        tts?.shutdown()
        tts = null
    }
}
