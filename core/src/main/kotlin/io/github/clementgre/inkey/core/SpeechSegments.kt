package io.github.clementgre.inkey.core

/**
 * The text of a dictation heard by Android's recogniser, which hands it over in pieces. After a pause
 * it may start again from an empty text without a word of warning, and its last result may hold only
 * the last piece. This keeps every piece, so that no word shown to the person disappears.
 */
class SpeechSegments {
    private var finished = ""
    private var current = ""

    val text: String get() = join(finished, current)

    /** Live text of the current piece. [sinceLast] is the time since the previous live text. */
    fun onPartial(partial: String, sinceLast: Long) {
        val words = partial.spokenWords()
        if (words.isEmpty()) return
        val known = current.spokenWords()
        val shrunk = words.size * 2 <= known.size
        when {
            !shrunk -> current = partial
            words.first() != known.first() && (known.size >= SURE_WORDS || sinceLast >= PAUSE_MS) -> {
                finished = text
                current = partial
            }
            // The same start, but much shorter: wait for more before giving up what's there.
            known.size < SURE_WORDS -> current = partial
        }
    }

    /** The recogniser is done with this piece, and will go on with another one. */
    fun onSegment(result: String?) {
        finished = join(finished, best(result, current))
        current = ""
    }

    /** The recogniser's last result: the whole text, or its last piece only. */
    fun onFinal(result: String?) {
        if (finished.isNotEmpty() && result != null && !lostWords(result, text) && result.spokenWords().first() == finished.spokenWords().firstOrNull()) {
            finished = result
            current = ""
        } else {
            onSegment(result)
        }
    }

    private fun best(result: String?, live: String): String =
        if (result.isNullOrBlank() || lostWords(result, live)) live else result

    private fun join(a: String, b: String) = listOf(a.trim(), b.trim()).filter { it.isNotEmpty() }.joinToString(" ")

    private companion object {
        /** A text this long that shrinks to half and starts differently is a new piece, pause or not. */
        const val SURE_WORDS = 6
        const val PAUSE_MS = 600L
    }
}

private val SPACES = Regex("\\s+")

/** The words with only their letters and digits, in lower case; punctuation standing alone is left out. */
internal fun String.spokenWords(): List<String> = split(SPACES).map { it.bare() }.filter { it.isNotEmpty() }

internal fun String.bare(): String = lowercase().filter { it.isLetterOrDigit() }

/**
 * Words the person removes with backspace while the dictation goes on. The engine doesn't know about
 * them and keeps sending everything it heard, so this keeps the text as it was after the removal, and
 * adds only what was said since.
 */
class DictationEdits {
    /** The text left after the last removal, or null when nothing was removed. */
    private var kept: String? = null

    /** Everything heard up to the last removal. */
    private var heard = emptyList<String>()

    val any get() = kept != null

    /** The text to show for everything [spoken] so far; [write] gives new words their written form. */
    fun apply(spoken: String, write: (String) -> String = { it }): String {
        val start = kept ?: return write(spoken.trim())
        val words = spoken.split(SPACES).filter { it.isNotEmpty() }
        val since = write(words.drop(alreadyHeard(words)).joinToString(" "))
        return listOf(start, since).filter { it.isNotEmpty() }.joinToString(" ")
    }

    /** Removes the last word shown. False when there was none left. */
    fun removeLastWord(spoken: String, write: (String) -> String = { it }): Boolean {
        val shown = apply(spoken, write).split(' ').dropLastWhile { it.bare().isEmpty() }
        kept = shown.dropLast(1).joinToString(" ")
        heard = spoken.split(SPACES).filter { it.isNotEmpty() }
        return shown.isNotEmpty()
    }

    /**
     * How many of [words] were already heard at the last removal. The engine may have corrected some
     * since, so this takes the start of [words] whose letters are the closest to what was heard.
     */
    private fun alreadyHeard(words: List<String>): Int {
        val same = words.zip(heard).takeWhile { (a, b) -> a.bare() == b.bare() }.size
        val old = heard.drop(same).joinToString("") { it.bare() }
        if (old.isEmpty()) return same
        // distances[i]: changes needed between the first i letters heard and the words read so far.
        var distances = IntArray(old.length + 1) { it }
        var best = same
        var bestDistance = distances.last()
        for (i in same until words.size) {
            for (letter in words[i].bare()) {
                val next = IntArray(old.length + 1)
                next[0] = distances[0] + 1
                for (k in 1..old.length) {
                    next[k] = minOf(next[k - 1] + 1, distances[k] + 1, distances[k - 1] + if (old[k - 1] == letter) 0 else 1)
                }
                distances = next
            }
            if (distances.last() <= bestDistance) {
                bestDistance = distances.last()
                best = i + 1
            }
        }
        // The last word may have been cut short when it was removed: "de", then "demain".
        val last = heard.last().bare()
        val unfinished = words.getOrNull(best)?.bare().orEmpty()
        return if (last.isNotEmpty() && unfinished.startsWith(last) && words.getOrNull(best - 1)?.bare() != last) best + 1 else best
    }
}
