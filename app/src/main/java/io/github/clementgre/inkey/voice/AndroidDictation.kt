package io.github.clementgre.inkey.voice

import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import io.github.clementgre.inkey.core.SpeechSegments

/**
 * Android's own speech recogniser, preferring the on-device one. On a Samsung phone this is the
 * same engine the Samsung or Google keyboard uses, so quality and speed are about the same.
 *
 * The recogniser ends by itself at a short pause. From Android 13 it's asked to go on across pauses;
 * when it stops anyway, it's started again, until the person has paused for [PAUSE_SECONDS].
 */
class AndroidDictation(private val context: Context) : DictationEngine {
    private var session: Session? = null

    override val isActive get() = session != null

    override fun start(language: String, listener: DictationListener) {
        session?.close()
        session = Session(language, listener).also { it.begin() }
    }

    override fun finish() {
        session?.finish()
    }

    override fun stayAwake() {
        session?.stayAwake()
    }

    override fun cancel() {
        session?.close()
    }

    override fun release() = cancel()

    /** One dictation, over as many runs of the recogniser as it takes. Lives on the main thread. */
    private inner class Session(private val language: String, private val l: DictationListener) {
        private val main = Handler(Looper.getMainLooper())
        private val segments = SpeechSegments()
        private var recognizer: SpeechRecognizer? = null
        private var onDevice = SpeechRecognizer.isOnDeviceRecognitionAvailable(context)
        private var acrossPauses = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
        private var finishing = false
        private var level = 0f
        private var lastPartialAt = 0L

        /** The last time there was something new: words, or a key press. */
        private var lastActivity = SystemClock.elapsedRealtime()

        fun begin() {
            l.onListening(0f)
            main.postDelayed(::watchPause, WATCH_MS)
            listen()
        }

        private fun listen() {
            recognizer?.destroy()
            val r = when {
                onDevice -> SpeechRecognizer.createOnDeviceSpeechRecognizer(context)
                SpeechRecognizer.isRecognitionAvailable(context) -> SpeechRecognizer.createSpeechRecognizer(context)
                else -> {
                    fail("No speech recognition on this phone")
                    return
                }
            }
            recognizer = r
            r.setRecognitionListener(Listener(r))
            r.startListening(intent())
        }

        private fun intent() = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, language)
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
            // Google's recogniser reads these as Int and ignores a Long.
            putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, PAUSE_SECONDS * 1000)
            putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, PAUSE_SECONDS * 1000)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                putExtra(RecognizerIntent.EXTRA_ENABLE_FORMATTING, RecognizerIntent.FORMATTING_OPTIMIZE_QUALITY)
                if (acrossPauses) {
                    putExtra(RecognizerIntent.EXTRA_SEGMENTED_SESSION, RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS)
                }
            }
        }

        fun stayAwake() {
            lastActivity = SystemClock.elapsedRealtime()
        }

        private fun paused() = SystemClock.elapsedRealtime() - lastActivity >= PAUSE_SECONDS * 1000

        private fun watchPause() {
            if (session !== this || finishing) return
            if (paused()) finish() else main.postDelayed(::watchPause, WATCH_MS)
        }

        fun finish() {
            if (finishing) return
            finishing = true
            recognizer?.stopListening()
            // Between two runs, or with a recogniser that never answers, the live text is the result.
            main.postDelayed(::deliver, ANSWER_MS)
        }

        fun close() {
            if (session === this) session = null
            main.removeCallbacksAndMessages(null)
            recognizer?.destroy()
            recognizer = null
        }

        private fun deliver() {
            if (session !== this) return
            close()
            l.onFinal(segments.text)
        }

        private fun fail(message: String) {
            close()
            l.onError(message)
        }

        /** The recogniser stopped by itself: go on unless the person is done. */
        private fun runEnded() {
            if (finishing || segments.text.isEmpty() || paused()) deliver() else main.post { if (session === this && !finishing) listen() }
        }

        private inner class Listener(private val source: SpeechRecognizer) : RecognitionListener {
            /** Late answers of an earlier run don't count. */
            private val stale get() = session !== this@Session || recognizer !== source

            override fun onReadyForSpeech(params: Bundle?) = Unit
            override fun onBeginningOfSpeech() = Unit
            override fun onBufferReceived(buffer: ByteArray?) = Unit
            override fun onEndOfSpeech() = Unit
            override fun onEvent(eventType: Int, params: Bundle?) = Unit

            override fun onRmsChanged(rmsdB: Float) {
                if (stale || finishing) return
                level = 0.7f * level + 0.3f * ((rmsdB + 2f) / 12f).coerceIn(0f, 1f)
                l.onListening(level)
            }

            override fun onPartialResults(partialResults: Bundle?) {
                val partial = partialResults.best() ?: return
                if (stale) return
                val now = SystemClock.elapsedRealtime()
                update { onPartial(partial, now - lastPartialAt) }
                lastPartialAt = now
            }

            override fun onSegmentResults(segmentResults: Bundle) {
                if (!stale) update { onSegment(segmentResults.best()) }
            }

            override fun onEndOfSegmentedSession() {
                if (stale) return
                update { onSegment(null) }
                runEnded()
            }

            override fun onResults(results: Bundle?) {
                if (stale) return
                update { onFinal(results.best()) }
                runEnded()
            }

            override fun onError(error: Int) {
                if (stale) return
                val nothing = segments.text.isEmpty()
                val quiet = error == SpeechRecognizer.ERROR_NO_MATCH || error == SpeechRecognizer.ERROR_SPEECH_TIMEOUT
                val languageMissing = error == SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED ||
                    error == SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE
                update { onSegment(null) }
                when {
                    quiet -> runEnded()
                    // Whatever went wrong, the words already shown stay.
                    !nothing || finishing -> deliver()
                    // Some recognisers can't go on across pauses, and some have no on-device model.
                    acrossPauses && !languageMissing && error == SpeechRecognizer.ERROR_CLIENT -> {
                        acrossPauses = false
                        listen()
                    }
                    onDevice && (languageMissing || error == SpeechRecognizer.ERROR_CLIENT) -> {
                        onDevice = false
                        listen()
                    }
                    error == SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> fail("Allow the microphone in Inkey settings")
                    else -> fail("Dictation error ($error)")
                }
            }

            private fun Bundle?.best() = this?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()

            private fun update(change: SpeechSegments.() -> Unit) {
                val before = segments.text
                segments.change()
                if (segments.text == before) return
                stayAwake()
                l.onPartial(segments.text)
            }
        }
    }

    private companion object {
        const val WATCH_MS = 500L
        const val ANSWER_MS = 2_500L
    }
}
