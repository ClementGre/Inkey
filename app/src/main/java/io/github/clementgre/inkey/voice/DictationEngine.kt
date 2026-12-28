package io.github.clementgre.inkey.voice

/** Events from a dictation engine. Called from any thread. */
interface DictationListener {
    fun onListening(level: Float)

    /** Live text while speaking, when the engine has it. */
    fun onPartial(text: String)

    /** Recording stopped and the engine is working on the text. */
    fun onTranscribing()

    /** The final text, possibly empty. The engine is idle afterwards. */
    fun onFinal(text: String)

    fun onError(message: String)
}

/** Dictation ends by itself after this long without new words: long enough to think. */
const val PAUSE_SECONDS = 8

interface DictationEngine {
    val isActive: Boolean

    fun start(language: String, listener: DictationListener)

    /** Stops listening; the final text still arrives. */
    fun finish()

    /** The person did something, like removing a word: count the pause from now. */
    fun stayAwake()

    /** Stops listening and drops what was heard. */
    fun cancel()

    fun release()
}
