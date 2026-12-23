package io.github.clementgre.inkey.core

import java.text.Normalizer
import kotlin.math.abs

/** A word of a transcription, with its punctuation, and when it was spoken in seconds from the start of the audio. */
data class SpokenWord(val text: String, val start: Float, val end: Float) {
    /** The word alone, to compare transcriptions whose capitals, accents or punctuation differ. */
    val bare: String = Normalizer.normalize(text.lowercase(), Normalizer.Form.NFD).filter { it.isLetterOrDigit() }

    companion object {
        /**
         * Joins a model's pieces of words into words. A piece that starts a word starts with a space,
         * and punctuation standing alone, like the French " ?", belongs to the word before it.
         */
        fun join(tokens: List<String>, starts: List<Float>, durations: List<Float>): List<SpokenWord> {
            val words = mutableListOf<SpokenWord>()
            for ((i, token) in tokens.withIndex()) {
                val start = starts.getOrNull(i) ?: break
                val end = start + (durations.getOrNull(i) ?: 0f)
                val spoken = token.any { it.isLetterOrDigit() }
                val last = words.lastOrNull()
                if (last == null && !spoken) continue
                if (last == null || (token.startsWith(" ") && spoken)) {
                    words += SpokenWord(token.trimStart(), start, end)
                } else {
                    // Punctuation is often timed inside the pause that follows the word.
                    words[words.lastIndex] = SpokenWord(last.text + token, last.start, if (spoken) end else last.end)
                }
            }
            return words
        }
    }
}

/**
 * The live text of a dictation in progress. The audio is transcribed again and again while the person
 * talks; a finished sentence is locked, so that only the audio after it is transcribed the next time.
 *
 * A pause doesn't lock anything, since people also pause to look for their words. A sentence is locked
 * when two transcriptions in a row end it at the same place, with the next few words already spoken.
 */
class LiveTranscript {
    private val locked = StringBuilder()
    private var previous = emptyList<SpokenWord>()

    /** The last lock was in the middle of a sentence. */
    private var midSentence = false

    /** The locked text followed by [words], the transcription of the audio after it. */
    fun textWith(words: List<SpokenWord>): String {
        val current = words.joinToString(" ") { it.text }
        return when {
            locked.isEmpty() -> current
            current.isEmpty() -> locked.toString()
            else -> "$locked ${if (midSentence) continued(current) else current}"
        }
    }

    /**
     * Takes a transcription of the [seconds] of audio not locked yet, and locks what it can.
     * Returns how many of those seconds are now locked, or null when nothing was.
     * [quietest] picks where to cut the audio between two times.
     */
    fun update(words: List<SpokenWord>, seconds: Float, quietest: (Float, Float) -> Float): Float? {
        val last = lastSentenceEnd(words) ?: if (seconds > LONG_SECONDS) bestBreak(words, seconds) else null
        if (last == null) {
            previous = words
            return null
        }
        val next = words[last + 1]
        val cut = quietest(minOf(words[last].end, next.start), next.start)
        val text = textWith(words.take(last + 1))
        locked.setLength(0)
        locked.append(text)
        midSentence = text.last() !in ".?!…" && next.text.first().isLowerCase()
        previous = words.drop(last + 1).map { SpokenWord(it.text, it.start - cut, it.end - cut) }
        return cut
    }

    private fun lastSentenceEnd(words: List<SpokenWord>): Int? =
        (words.size - 1 - WORDS_AFTER downTo 0).firstOrNull { i ->
            endsSentence(words, i) && samePlaceBefore(words, i)?.let { endsSentence(previous, it) } == true
        }

    /**
     * Where to cut a long stretch without any confirmed sentence end: preferably at punctuation and
     * at a long pause, away from the last words, which may still change.
     */
    private fun bestBreak(words: List<SpokenWord>, seconds: Float): Int? =
        (0 until words.size - WORDS_AFTER)
            .filter { words[it].end > MIN_BREAK_SECONDS && words[it + 1].start < seconds - UNSETTLED_SECONDS }
            .filter { seconds > TOO_LONG_SECONDS || samePlaceBefore(words, it) != null }
            .maxByOrNull { i ->
                val pause = words[i + 1].start - words[i].end
                val punctuation = when {
                    endsSentence(words, i) -> 1f
                    words[i].text.last() in ",;:" -> 0.5f
                    else -> 0f
                }
                pause + punctuation
            }

    /** The index in the previous transcription of the word at [i], when the words around it are the same. */
    private fun samePlaceBefore(words: List<SpokenWord>, i: Int): Int? {
        val around = -2..2
        return previous.indices
            .filter { abs(previous[it].start - words[i].start) < SAME_TIME_SECONDS }
            .filter { j -> around.all { words.getOrNull(i + it)?.bare == previous.getOrNull(j + it)?.bare } }
            .minByOrNull { abs(previous[it].start - words[i].start) }
    }

    private companion object {
        /** Words that must follow a sentence before it's locked. */
        const val WORDS_AFTER = 4
        const val SAME_TIME_SECONDS = 0.6f

        /** Past this length without a sentence end, the text is locked at the best other place. */
        const val LONG_SECONDS = 20f

        /** Past this length, it's locked even if the transcriptions don't agree. */
        const val TOO_LONG_SECONDS = 30f
        const val MIN_BREAK_SECONDS = 5f
        const val UNSETTLED_SECONDS = 3f

        val ABBREVIATIONS = setOf("m", "mm", "mme", "mlle", "dr", "pr", "st", "ste", "mr", "mrs", "ms", "prof", "etc", "ex", "cf", "vs", "p")

        /** An ellipsis is a hesitation, and "M. Martin" or "3.5" are not the end of anything. */
        fun endsSentence(words: List<SpokenWord>, i: Int): Boolean {
            val next = words.getOrNull(i + 1)?.text?.firstOrNull { it.isLetterOrDigit() } ?: return false
            if (next.isLowerCase()) return false
            val text = words[i].text.trimEnd('"', '»', '”', ')', ' ', '\u00A0', '\u202F')
            return when (text.lastOrNull()) {
                '?', '!' -> true
                '.' -> !text.endsWith("..") && words[i].bare !in ABBREVIATIONS && !(words[i].bare.length == 1 && words[i].bare[0].isLetter())
                else -> false
            }
        }

        /** The model starts every stretch of audio with a capital, even in the middle of a sentence. */
        fun continued(text: String): String =
            if (text == "I" || text.startsWith("I ") || text.startsWith("I'")) text else text.replaceFirstChar { it.lowercase() }
    }
}

/** The middle of the quietest 40 ms between two times, in seconds: the safest place to cut speech. */
fun quietestPoint(audio: FloatArray, sampleRate: Int, from: Float, to: Float): Float {
    val window = sampleRate / 25
    val first = (from * sampleRate).toInt().coerceIn(0, audio.size)
    val end = (to * sampleRate).toInt().coerceIn(first, audio.size)
    val quietest = (first..end - window step window / 4).minByOrNull { start ->
        var sum = 0.0
        for (i in start until start + window) sum += audio[i] * audio[i]
        sum
    } ?: return (from + to) / 2
    return (quietest + window / 2f) / sampleRate
}
