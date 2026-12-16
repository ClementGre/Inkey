package io.github.clementgre.inkey.ime

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer

/**
 * Interim dictation through Android's own speech recogniser, preferring the on-device one.
 * Milestone 5 replaces this with Parakeet running in our app; the keyboard side stays the same.
 */
class Dictation(
    private val context: Context,
    private val onUpdate: (DictationStatus) -> Unit,
    private val onFinal: (String) -> Unit,
) {
    private var recognizer: SpeechRecognizer? = null
    private var triedFallback = false
    private var level = 0f

    val isActive get() = recognizer != null

    fun start(language: String) {
        stop()
        triedFallback = false
        begin(language, onDevice = SpeechRecognizer.isOnDeviceRecognitionAvailable(context))
    }

    private fun begin(language: String, onDevice: Boolean) {
        val r = if (onDevice) {
            SpeechRecognizer.createOnDeviceSpeechRecognizer(context)
        } else if (SpeechRecognizer.isRecognitionAvailable(context)) {
            SpeechRecognizer.createSpeechRecognizer(context)
        } else {
            onUpdate(DictationStatus.Error("No speech recognition on this phone"))
            return
        }
        recognizer = r
        r.setRecognitionListener(Listener(language, onDevice))
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, language)
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
            putExtra(RecognizerIntent.EXTRA_ENABLE_FORMATTING, RecognizerIntent.FORMATTING_OPTIMIZE_QUALITY)
        }
        onUpdate(DictationStatus.Listening("", 0f))
        r.startListening(intent)
    }

    /** Stops listening; whatever was heard so far still arrives as a final result. */
    fun finish() {
        recognizer?.stopListening()
    }

    fun stop() {
        recognizer?.destroy()
        recognizer = null
    }

    private inner class Listener(val language: String, val onDevice: Boolean) : RecognitionListener {
        private var partial = ""

        override fun onReadyForSpeech(params: Bundle?) = Unit
        override fun onBeginningOfSpeech() = Unit
        override fun onBufferReceived(buffer: ByteArray?) = Unit
        override fun onEndOfSpeech() = Unit
        override fun onEvent(eventType: Int, params: Bundle?) = Unit

        override fun onRmsChanged(rmsdB: Float) {
            // Roughly -2..10 dB; smooth it so the indicator doesn't flicker.
            level = 0.7f * level + 0.3f * ((rmsdB + 2f) / 12f).coerceIn(0f, 1f)
            onUpdate(DictationStatus.Listening(partial, level))
        }

        override fun onPartialResults(partialResults: Bundle?) {
            partial = partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull() ?: partial
            onUpdate(DictationStatus.Listening(partial, level))
        }

        override fun onResults(results: Bundle?) {
            val text = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull().orEmpty()
            stop()
            onUpdate(DictationStatus.Idle)
            if (text.isNotBlank()) onFinal(text)
        }

        override fun onError(error: Int) {
            stop()
            val languageMissing = error == SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED ||
                error == SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE
            if (onDevice && !triedFallback && (languageMissing || error == SpeechRecognizer.ERROR_CLIENT)) {
                // The on-device recogniser lacks this language: try the regular one once.
                triedFallback = true
                begin(language, onDevice = false)
                return
            }
            onUpdate(
                when (error) {
                    SpeechRecognizer.ERROR_NO_MATCH, SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> DictationStatus.Idle
                    SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> DictationStatus.Error("Allow the microphone in Inkey settings")
                    else -> DictationStatus.Error("Dictation error ($error)")
                },
            )
        }
    }
}
