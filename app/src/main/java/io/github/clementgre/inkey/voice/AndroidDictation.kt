package io.github.clementgre.inkey.voice

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer

/**
 * Android's own speech recogniser, preferring the on-device one. On a Samsung phone this is the
 * same engine the Samsung or Google keyboard uses, so quality and speed are about the same.
 */
class AndroidDictation(private val context: Context) : DictationEngine {
    private var recognizer: SpeechRecognizer? = null
    private var listener: DictationListener? = null
    private var triedFallback = false
    private var level = 0f

    override val isActive get() = recognizer != null

    override fun start(language: String, listener: DictationListener) {
        stopRecognizer()
        this.listener = listener
        triedFallback = false
        begin(language, onDevice = SpeechRecognizer.isOnDeviceRecognitionAvailable(context))
    }

    private fun begin(language: String, onDevice: Boolean) {
        val l = listener ?: return
        val r = when {
            onDevice -> SpeechRecognizer.createOnDeviceSpeechRecognizer(context)
            SpeechRecognizer.isRecognitionAvailable(context) -> SpeechRecognizer.createSpeechRecognizer(context)
            else -> {
                l.onError("No speech recognition on this phone")
                return
            }
        }
        recognizer = r
        r.setRecognitionListener(Listener(language, onDevice, l))
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, language)
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
            putExtra(RecognizerIntent.EXTRA_ENABLE_FORMATTING, RecognizerIntent.FORMATTING_OPTIMIZE_QUALITY)
        }
        l.onListening(0f)
        r.startListening(intent)
    }

    override fun finish() {
        recognizer?.stopListening()
    }

    override fun cancel() {
        stopRecognizer()
    }

    override fun release() = stopRecognizer()

    private fun stopRecognizer() {
        recognizer?.destroy()
        recognizer = null
    }

    private inner class Listener(val language: String, val onDevice: Boolean, val l: DictationListener) : RecognitionListener {
        private var partial = ""

        override fun onReadyForSpeech(params: Bundle?) = Unit
        override fun onBeginningOfSpeech() = Unit
        override fun onBufferReceived(buffer: ByteArray?) = Unit
        override fun onEndOfSpeech() = Unit
        override fun onEvent(eventType: Int, params: Bundle?) = Unit

        override fun onRmsChanged(rmsdB: Float) {
            level = 0.7f * level + 0.3f * ((rmsdB + 2f) / 12f).coerceIn(0f, 1f)
            l.onListening(level)
        }

        override fun onPartialResults(partialResults: Bundle?) {
            partial = partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull() ?: partial
            l.onPartial(partial)
        }

        override fun onResults(results: Bundle?) {
            val text = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()?.ifBlank { null } ?: partial
            stopRecognizer()
            l.onFinal(text)
        }

        override fun onError(error: Int) {
            stopRecognizer()
            val languageMissing = error == SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED ||
                error == SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE
            if (onDevice && !triedFallback && (languageMissing || error == SpeechRecognizer.ERROR_CLIENT)) {
                triedFallback = true
                begin(language, onDevice = false)
                return
            }
            when (error) {
                // Nothing heard: keep whatever partial text there was.
                SpeechRecognizer.ERROR_NO_MATCH, SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> l.onFinal(partial)
                SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> l.onError("Allow the microphone in Inkey settings")
                else -> l.onError("Dictation error ($error)")
            }
        }
    }
}
