package io.github.clementgre.inkey.core

/**
 * What the person tends to type: counts of their words, alone and after the one or two words before.
 * A word the models don't have may be a typo, so it waits, alone, until it was typed [TRUSTED] times.
 */
class LearnedWords {
    /** A word and how often it was typed. [byHand]: added or corrected in the settings. */
    data class Entry(val word: String, val count: Int, val byHand: Boolean = false)

    // "" → word counts; "b" → words after b; "a b" → words after a b. All in lowercase.
    private val counts = HashMap<String, HashMap<String, Int>>()

    // The capitals to show each word with.
    private val shown = HashMap<String, String>()

    // Unknown words typed too few times, the latest last.
    private val waiting = LinkedHashMap<String, Int>()
    private val byHand = HashSet<String>()
    private val forgotten = HashSet<String>()
    private var entries = 0
    var changed = false
        private set

    /** How many words are learned, without those waiting. */
    val size get() = counts[""]?.size ?: 0

    /** The learned words, the most typed first. */
    fun words(): List<Entry> = counts[""].orEmpty().map { (w, c) -> Entry(shown[w] ?: w, c, w in byHand) }.sortedWith(mostTyped)

    /** Unknown words that were typed too few times to be suggested. */
    fun waiting(): List<Entry> = waiting.map { (w, c) -> Entry(shown[w] ?: w, c) }.sortedWith(mostTyped)

    /** Words that are never learned or suggested. */
    fun forgotten(): List<String> = forgotten.sorted()

    /** Never learns or suggests [word] again, in any capitals. */
    fun forget(word: String) {
        val w = word.lowercase()
        remove(setOf(w))
        forgotten += w
        changed = true
    }

    /** Undoes [forget]; what was learned about the word is gone. */
    fun restore(word: String) {
        forgotten -= word.lowercase()
        changed = true
    }

    fun isForgotten(word: String) = word.lowercase() in forgotten

    /** Adds [word] with these capitals, without waiting for it to be typed. */
    fun addByHand(word: String) {
        val w = word.lowercase()
        forgotten -= w
        val typed = waiting.remove(w) ?: 0
        val words = counts.getOrPut("") { HashMap() }
        words[w] = maxOf(words[w] ?: 0, typed, TRUSTED)
        shown[w] = word
        byHand += w
        entries = countEntries()
        changed = true
    }

    /** Corrects the spelling or the capitals of a word, keeping what was learned about it. */
    fun rename(from: String, to: String) {
        val old = from.lowercase()
        val new = to.lowercase()
        if (old != new) {
            counts.values.forEach { words -> words.remove(old)?.let { words.merge(new, it, Int::plus) } }
            counts.keys.filter { old in it.split(' ') }.forEach { context ->
                val moved = counts.remove(context).orEmpty()
                val target = counts.getOrPut(context.split(' ').joinToString(" ") { if (it == old) new else it }) { HashMap() }
                moved.forEach { (w, c) -> target.merge(w, c, Int::plus) }
            }
            waiting.remove(old)?.let { waiting.merge(new, it, Int::plus) }
            shown -= old
            byHand -= old
        }
        addByHand(to)
    }

    /** Counts a word that was typed. [known] tells the words of the models apart, in lowercase. */
    fun add(before: String?, previous: String?, word: String, known: (String) -> Boolean) {
        val w = word.lowercase()
        if (w in forgotten) return
        // "Paris" in the middle of a sentence is a name; a capital at the start says nothing.
        if (w !in byHand && (previous != Tokens.START || w !in shown)) shown[w] = if (previous == Tokens.START) w else word
        changed = true
        var times = 1
        if (!isLearned(w) && !known(w)) {
            times += waiting.remove(w) ?: 0
            if (times < TRUSTED) {
                waiting[w] = times
                while (waiting.size > MAX_WAITING) waiting.keys.first().let { waiting -= it; shown -= it }
                return
            }
        }
        count("", w, times)
        // What comes after a possible typo isn't worth keeping: the typo would be in the file with it.
        fun usable(context: String?) = context == Tokens.START || context != null && context !in forgotten && (isLearned(context) || known(context))
        if (usable(previous)) {
            // The first times went uncounted here: make up for them, so the word shows from now on.
            count(previous!!, w, times)
            if (usable(before)) count("$before $previous", w, times)
        }
        if (entries > MAX_ENTRIES) fade()
    }

    private fun isLearned(w: String) = counts[""]?.containsKey(w) == true

    private fun count(context: String, word: String, times: Int) {
        val words = counts.getOrPut(context) { HashMap() }
        if (word !in words) entries++
        words.merge(word, times, Int::plus)
    }

    /** Takes every trace of [words] out. */
    private fun remove(words: Set<String>) {
        counts.keys.removeAll { context -> context.split(' ').any { it in words } }
        counts.values.forEach { it.keys.removeAll(words) }
        counts.values.removeAll { it.isEmpty() }
        waiting.keys.removeAll(words)
        shown.keys.removeAll(words)
        byHand.removeAll(words)
        entries = countEntries()
    }

    private fun countEntries() = counts.values.sumOf { it.size }

    /** Halves every count, forgetting what was typed only once, except words added by hand. */
    private fun fade() {
        counts.forEach { (context, words) ->
            words.replaceAll { w, c -> if (context.isEmpty() && w in byHand) maxOf(c / 2, 1) else c / 2 }
            words.values.removeAll { it == 0 }
        }
        counts.values.removeAll { it.isEmpty() }
        entries = countEntries()
        shown.keys.retainAll { isLearned(it) || it in waiting }
    }

    /** Scores the learned words that can come after [before] [previous], starting with [partial]. */
    fun score(before: String?, previous: String?, partial: String, add: (String, Float) -> Unit) {
        val start = Tokens.fold(partial)
        fun from(context: String, weight: Float, doubt: Int) {
            val words = counts[context] ?: return
            val total = words.values.sum() + doubt
            words.forEach { (w, c) -> if (Tokens.fold(w).startsWith(start)) add(shown[w] ?: w, weight * c / total) }
        }
        from("", 0.1f, 200)
        if (previous != null) from(previous, 0.3f, 3)
        if (previous != null && before != null) from("$before $previous", 0.5f, 2)
    }

    /** One line each: context, word, count. */
    fun save(): String {
        changed = false
        return buildString {
            fun line(context: String, word: String, count: Int) = append(context).append('\t').append(word).append('\t').append(count).append('\n')
            line(VERSION, "version", 2)
            forgotten.forEach { line(FORGOTTEN, it, 1) }
            byHand.forEach { line(BY_HAND, it, 1) }
            waiting.forEach { (w, c) -> line(WAITING, shown[w] ?: w, c) }
            counts.forEach { (context, words) ->
                words.forEach { (w, c) -> line(context, if (context.isEmpty()) shown[w] ?: w else w, c) }
            }
        }
    }

    /** Replaces everything with what [save] gave, now or in an older version. Skips what it can't read. */
    fun load(saved: String, known: (String) -> Boolean = { true }) {
        clear()
        var version = 1
        saved.lineSequence().forEach { line ->
            val (context, word, count) = line.split('\t').takeIf { it.size == 3 } ?: return@forEach
            val n = count.toIntOrNull()?.takeIf { it > 0 } ?: return@forEach
            val w = word.lowercase()
            if (w.isEmpty()) return@forEach
            when (context) {
                VERSION -> version = n
                FORGOTTEN -> forgotten += w
                BY_HAND -> byHand += w
                WAITING -> {
                    waiting[w] = n
                    shown[w] = word
                }
                else -> {
                    if (context.isEmpty()) shown[w] = word
                    counts.getOrPut(context) { HashMap() }[w] = n
                }
            }
        }
        entries = countEntries()
        // The first version kept every word from the start, typos too.
        if (version < 2) {
            val doubtful = counts[""].orEmpty().filter { (w, c) -> c < TRUSTED && !known(w) }
            val capitals = doubtful.mapValues { (w, _) -> shown[w] ?: w }
            remove(doubtful.keys)
            waiting += doubtful
            shown += capitals
        }
        changed = version < 2
    }

    fun clear() {
        counts.clear()
        waiting.clear()
        byHand.clear()
        forgotten.clear()
        shown.clear()
        entries = 0
        changed = true
    }

    companion object {
        /** How often an unknown word must be typed to be learned. */
        const val TRUSTED = 3
        const val MAX_LENGTH = 24
        private const val MAX_ENTRIES = 40_000
        private const val MAX_WAITING = 500

        // First column of the special lines; contexts are made of words, or [Tokens.START].
        private const val VERSION = "#"
        private const val FORGOTTEN = "!"
        private const val BY_HAND = "+"
        private const val WAITING = "?"

        private val mostTyped = compareByDescending<Entry> { it.count }.thenBy { it.word.lowercase() }

        /** Whether [text] is one word that can be learned. */
        fun isWord(text: String) =
            text.length in 1..MAX_LENGTH && text.last().isLetter() && Tokens.context(text).let { it.partial == Tokens.normalise(text) && it.previous == Tokens.START }
    }
}

/**
 * Holds back the last word typed until the next one, so a word that's corrected right away is never
 * learned. Each function returns a text whose last word is now sure, to learn, or null.
 */
class PendingWord {
    private var text: String? = null

    /** A word was just finished, at the end of [text]. */
    fun finished(text: String): String? {
        // "word", then the space taken back, then "word.": it's the same one.
        if (this.text?.let(::end) == end(text)) return null
        return take().also { this.text = text }
    }

    /** The field changed. [deleting]: the last key took text out. */
    fun changed(before: String, after: String, deleting: Boolean): String? {
        val word = text ?: return null
        if (deleting) {
            if (!before.contains(end(word), ignoreCase = true)) text = null
            return null
        }
        // Sent: the field is empty and nobody deleted anything.
        return if (before.isBlank() && after.isBlank()) take() else null
    }

    /** The field is closing. */
    fun take(): String? = text.also { text = null }

    private fun end(text: String) = text.takeLast(40)
}
