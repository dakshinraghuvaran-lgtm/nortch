package com.nortch.app.island

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import com.nortch.app.util.Perms
import kotlinx.coroutines.flow.MutableStateFlow
import java.util.Locale

/**
 * Voice for messages: speak a reply instead of typing it (Android's own speech recognition,
 * in your phone's language), and have a message read out loud.
 */
object Voice {
    /** Listening to you right now. */
    val listening = MutableStateFlow(false)

    /** Reading a message out loud right now. */
    val speaking = MutableStateFlow(false)

    private var rec: SpeechRecognizer? = null

    fun canListen(ctx: Context) = try {
        SpeechRecognizer.isRecognitionAvailable(ctx)
    } catch (_: Throwable) {
        false
    }

    /**
     * Listens until you stop talking: [onText] gets the words as they come ([done] = the last
     * time), [onError] a short reason ("mic" when the microphone isn't allowed for Nortch).
     */
    fun listen(ctx: Context, onText: (String, Boolean) -> Unit, onError: (String) -> Unit) {
        if (!Perms.mic(ctx)) {
            onError("mic")
            return
        }
        stop()
        try {
            val r = SpeechRecognizer.createSpeechRecognizer(ctx)
            r.setRecognitionListener(object : RecognitionListener {
                override fun onReadyForSpeech(params: Bundle?) {}
                override fun onBeginningOfSpeech() {}
                override fun onRmsChanged(rmsdB: Float) {}
                override fun onBufferReceived(buffer: ByteArray?) {}
                override fun onEndOfSpeech() {}
                override fun onEvent(eventType: Int, params: Bundle?) {}
                override fun onPartialResults(partialResults: Bundle?) {
                    partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()?.takeIf { it.isNotBlank() }?.let { onText(it, false) }
                }

                override fun onResults(results: Bundle?) {
                    listening.value = false
                    results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()?.let { onText(it, true) }
                    release()
                }

                override fun onError(error: Int) {
                    listening.value = false
                    onError(if (error == SpeechRecognizer.ERROR_NO_MATCH || error == SpeechRecognizer.ERROR_SPEECH_TIMEOUT) "heard nothing" else "voice unavailable")
                    release()
                }
            })
            val i = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                .putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                .putExtra(RecognizerIntent.EXTRA_LANGUAGE, Locale.getDefault().toLanguageTag())
            r.startListening(i)
            rec = r
            listening.value = true
        } catch (_: Throwable) {
            listening.value = false
            onError("voice unavailable")
        }
    }

    fun stop() {
        try {
            rec?.stopListening()
        } catch (_: Throwable) {
        }
        release()
        listening.value = false
    }

    private fun release() {
        try {
            rec?.destroy()
        } catch (_: Throwable) {
        }
        rec = null
    }

    private var tts: TextToSpeech? = null
    private var ready = false
    private var waiting: String? = null

    /** Reads [text] out loud (in your phone's language). */
    fun speak(ctx: Context, text: String) {
        val t = tts
        if (t == null) {
            waiting = text
            tts = TextToSpeech(ctx.applicationContext) { status ->
                ready = status == TextToSpeech.SUCCESS
                if (ready) {
                    tts?.setOnUtteranceProgressListener(object : android.speech.tts.UtteranceProgressListener() {
                        override fun onStart(utteranceId: String?) {
                            speaking.value = true
                        }

                        override fun onDone(utteranceId: String?) {
                            speaking.value = false
                        }

                        @Deprecated("Deprecated in Java")
                        override fun onError(utteranceId: String?) {
                            speaking.value = false
                        }
                    })
                    waiting?.let { say(it) }
                }
                waiting = null
            }
            return
        }
        if (ready) say(text) else waiting = text
    }

    private fun say(text: String) {
        try {
            tts?.speak(text, TextToSpeech.QUEUE_FLUSH, null, "nortch")
        } catch (_: Throwable) {
        }
    }

    fun hush() {
        try {
            tts?.stop()
        } catch (_: Throwable) {
        }
        speaking.value = false
    }
}
