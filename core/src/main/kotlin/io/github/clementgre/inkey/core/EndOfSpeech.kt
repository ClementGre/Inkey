package io.github.clementgre.inkey.core

/**
 * Tells when the person has stopped talking. Volume alone can't: quiet speech is as low as the noise
 * of a room. So it takes both a low volume and a transcription without new words for [silence] seconds.
 * All times are in seconds since the recording started.
 */
class EndOfSpeech(private val silence: Float) {
    private var lastLoud = 0f
    private var lastWord: Float? = null
    private var transcribed = 0f
    private var lastActivity = 0f

    /** The volume of the sound recorded just before [time], from 0 to 1. */
    @Synchronized
    fun onVolume(volume: Float, time: Float) {
        if (volume > LOUD) lastLoud = time
    }

    /** The audio is transcribed up to [until], and its last word ends at [wordEnd], if there is one. */
    @Synchronized
    fun onTranscribed(wordEnd: Float?, until: Float) {
        transcribed = until
        if (wordEnd != null) lastWord = wordEnd
    }

    /** The person did something else than talking at [time], like removing a word. */
    @Synchronized
    fun onActivity(time: Float) {
        lastActivity = time
    }

    @Synchronized
    fun isOver(time: Float): Boolean {
        val word = lastWord ?: return false
        return time - maxOf(lastLoud, lastActivity) > silence && transcribed - word > silence
    }

    private companion object {
        const val LOUD = 0.02f
    }
}

/** Whether the [final] text of a dictation lost a good part of the [live] text shown while speaking. */
fun lostWords(final: String, live: String): Boolean = wordCount(final) < wordCount(live) * 0.8f

private fun wordCount(text: String) = text.split(' ', '\n').count { word -> word.any { it.isLetterOrDigit() } }
