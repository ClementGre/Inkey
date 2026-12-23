package io.github.clementgre.inkey.core

import java.io.DataInputStream
import java.text.Normalizer
import kotlin.math.exp
import kotlin.math.ln

/** Splits text into words for prediction. The model builder (tools/build_ngrams.py) must split the same way. */
object Tokens {
    const val START = "<s>"
    private const val ENDS = ".!?…\n"
    private val token = Regex(
        """(?:[jldcmtsn]|qu|jusqu|lorsqu|puisqu|quoiqu|quelqu)'(?=\p{L})|\p{L}+(?:['-]\p{L}+)*|[.!?…\n]|\S""",
        RegexOption.IGNORE_CASE,
    )

    /** The word being typed ("" between words) and the two words before it, null where nothing useful is known. */
    data class Context(val before: String?, val previous: String?, val partial: String, val recent: List<String>)

    fun normalise(text: CharSequence) = text.toString().replace('’', '\'').replace('\u202f', ' ').replace('\u00a0', ' ')

    fun isElision(word: String) = word.length > 1 && word.endsWith("'")

    /** Reads the text before the cursor. */
    fun context(textBefore: CharSequence): Context {
        // A letter added at the end always joins the word being typed, or stands alone between
        // words. It also makes "j'" split like "j'ai".
        val all = token.findAll(normalise(textBefore) + "x").map { it.value }.toList()
        var a: String? = null
        var b: String? = START
        val recent = mutableListOf<String>()
        for (t in all.dropLast(1)) {
            if (t[0].isLetter()) {
                a = b
                b = t.lowercase()
                recent += b
            } else {
                // Punctuation inside a sentence breaks the context; the end of one starts another.
                a = null
                b = if (t in ENDS) START else null
            }
        }
        return Context(a, b, all.last().dropLast(1), recent.takeLast(8))
    }

    /** Whether a new word can start here: after a space, an opening bracket or an elision, not after "3" or "end." */
    fun canStartWord(textBefore: CharSequence): Boolean {
        val last = normalise(textBefore).lastOrNull() ?: return true
        return last.isWhitespace() || last in "(\"«'"
    }

    /** Lowercase without accents, so "tres" finds "très". */
    fun fold(word: String): String {
        val lower = word.lowercase().replace("œ", "oe").replace("æ", "ae")
        if (lower.all { it.code < 128 }) return lower
        return Normalizer.normalize(lower, Normalizer.Form.NFD).filter { Character.getType(it) != Character.NON_SPACING_MARK.toInt() }
    }
}

/** Which words follow which in one language, read from a file made by tools/build_ngrams.py. */
class NgramModel private constructor(
    private val words: Array<String>,
    private val wordScores: FloatArray,
    private val bigrams: Array<Followers>,
    private val trigramKeys: IntArray,
    private val trigrams: Array<Followers>,
) {
    class Followers(val ids: IntArray, val p: FloatArray)

    private val folded = Array(words.size) { Tokens.fold(words[it]) }
    private val ids = HashMap<String, Int>(words.size * 2).apply { words.forEachIndexed { i, w -> put(w.lowercase(), i) } }

    operator fun contains(word: String) = word in ids

    /** Log probability of a word on its own, to tell the languages apart. */
    fun logProbability(word: String): Float = ids[word]?.let { ln(wordScores[it]) } ?: UNKNOWN

    /** Scores the words that can come after [before] [previous], starting with [partial] if it's not empty. */
    fun score(before: String?, previous: String?, partial: String, add: (String, Float) -> Unit) {
        val b = code(previous)
        val a = code(before)
        val two = if (b == null) null else bigrams[if (b == START_ID) 0 else b + 1]
        val three = if (a == null || b == null) null else trigramKeys.binarySearch(key(a, b)).takeIf { it >= 0 }?.let { trigrams[it] }
        val scores = HashMap<Int, Float>()
        val weights = when {
            three != null -> Triple(0.6f, 0.3f, 0.1f)
            two != null -> Triple(0f, 0.8f, 0.2f)
            else -> Triple(0f, 0f, 1f)
        }
        three?.let { f -> f.ids.forEachIndexed { i, w -> scores.merge(w, weights.first * f.p[i], Float::plus) } }
        two?.let { f -> f.ids.forEachIndexed { i, w -> scores.merge(w, weights.second * f.p[i], Float::plus) } }
        if (partial.isEmpty()) {
            for (w in 0 until minOf(COMMON, words.size)) scores.merge(w, weights.third * wordScores[w], Float::plus)
            scores.forEach { (w, s) -> add(words[w], s) }
        } else {
            val start = Tokens.fold(partial)
            for (w in words.indices) {
                if (folded[w].startsWith(start)) add(words[w], (scores[w] ?: 0f) + weights.third * wordScores[w])
            }
        }
    }

    private fun code(word: String?): Int? = if (word == Tokens.START) START_ID else word?.let { ids[it] }

    companion object {
        private const val START_ID = 0xFFFF
        private const val COMMON = 60
        private const val UNKNOWN = -16f

        // Shifted so keys sort as signed integers in the file's unsigned order.
        private fun key(a: Int, b: Int) = ((a shl 16) or b) xor Int.MIN_VALUE

        fun read(input: DataInputStream): NgramModel {
            val magic = ByteArray(4).also(input::readFully)
            require(String(magic) == "INK1") { "Not an Inkey word model" }
            fun probability() = exp(-input.readUnsignedByte() / 16f)
            fun followers(): Followers {
                val n = input.readUnsignedByte()
                val ids = IntArray(n)
                val p = FloatArray(n)
                for (i in 0 until n) {
                    ids[i] = input.readUnsignedShort()
                    p[i] = probability()
                }
                return Followers(ids, p)
            }
            val count = input.readUnsignedShort()
            val scores = FloatArray(count)
            val words = Array(count) { i ->
                val raw = ByteArray(input.readUnsignedByte()).also(input::readFully)
                scores[i] = probability()
                String(raw)
            }
            val bigrams = Array(count + 1) { followers() }
            val contexts = input.readInt()
            val keys = IntArray(contexts)
            val trigrams = Array(contexts) { i ->
                keys[i] = key(input.readUnsignedShort(), input.readUnsignedShort())
                followers()
            }
            return NgramModel(words, scores, bigrams, keys, trigrams)
        }
    }
}

/** What the person tends to type: counts of their words, alone and after the one or two words before. */
class LearnedWords {
    // "" → word counts; "b" → words after b; "a b" → words after a b.
    private val counts = HashMap<String, HashMap<String, Int>>()
    private val shown = HashMap<String, String>()
    private var entries = 0
    private val forgotten = HashSet<String>()
    var changed = false
        private set

    /** Never suggests [word] again, in any capitals. */
    fun forget(word: String) {
        val w = word.lowercase()
        forgotten += w
        counts.values.forEach { it.remove(w) }
        changed = true
    }

    /** Undoes [forget]; what was learned about the word is gone. */
    fun restore(word: String) {
        forgotten -= word.lowercase()
        changed = true
    }

    fun isForgotten(word: String) = word.lowercase() in forgotten

    fun add(before: String?, previous: String?, word: String) {
        val w = word.lowercase()
        // "Paris" in the middle of a sentence is a name; a capital at the start says nothing.
        if (previous != Tokens.START || w !in shown) shown[w] = if (previous == Tokens.START) w else word
        count("", w)
        if (previous != null) count(previous, w)
        if (previous != null && before != null) count("$before $previous", w)
        changed = true
        if (entries > MAX_ENTRIES) fade()
    }

    private fun count(context: String, word: String) {
        val words = counts.getOrPut(context) { HashMap() }
        if (word !in words) entries++
        words.merge(word, 1, Int::plus)
    }

    /** Halves every count, forgetting what was typed only once. */
    private fun fade() {
        counts.values.forEach { words ->
            words.replaceAll { _, c -> c / 2 }
            words.values.removeAll { it == 0 }
        }
        counts.values.removeAll { it.isEmpty() }
        entries = counts.values.sumOf { it.size }
        shown.keys.retainAll(counts[""]?.keys.orEmpty())
    }

    /** Scores learned words. [known] tells real words apart: others count only once typed a few times, as they may be typos. */
    fun score(before: String?, previous: String?, partial: String, known: (String) -> Boolean, add: (String, Float) -> Unit) {
        val start = Tokens.fold(partial)
        fun from(context: String, weight: Float, doubt: Int) {
            val words = counts[context] ?: return
            val total = words.values.sum() + doubt
            words.forEach { (w, c) ->
                if (!Tokens.fold(w).startsWith(start)) return@forEach
                if (!known(w) && (counts[""]?.get(w) ?: 0) < TRUSTED) return@forEach
                add(shown[w] ?: w, weight * c / total)
            }
        }
        from("", 0.1f, 200)
        if (previous != null) from(previous, 0.3f, 3)
        if (previous != null && before != null) from("$before $previous", 0.5f, 2)
    }

    fun save(): String {
        changed = false
        return buildString {
            forgotten.forEach { append(FORGOTTEN).append('\t').append(it).append("\t1\n") }
            counts.forEach { (context, words) ->
                words.forEach { (w, c) -> append(context).append('\t').append(if (context.isEmpty()) shown[w] ?: w else w).append('\t').append(c).append('\n') }
            }
        }
    }

    fun load(saved: String) {
        clear()
        saved.lineSequence().forEach { line ->
            val (context, word, count) = line.split('\t').takeIf { it.size == 3 } ?: return@forEach
            val n = count.toIntOrNull() ?: return@forEach
            if (context == FORGOTTEN) {
                forgotten += word
                return@forEach
            }
            if (context.isEmpty()) shown[word.lowercase()] = word
            counts.getOrPut(context) { HashMap() }[word.lowercase()] = n
            entries++
        }
        changed = false
    }

    fun clear() {
        counts.clear()
        forgotten.clear()
        shown.clear()
        entries = 0
        changed = true
    }

    private companion object {
        const val MAX_ENTRIES = 40_000
        const val TRUSTED = 3

        // Marks forgotten words in the saved file; no context is ever a "!".
        const val FORGOTTEN = "!"
    }
}

/**
 * Suggests the next word, or the end of the one being typed, in any of [models]' languages at once.
 * The first model is the likeliest language until something is typed. Not thread-safe.
 */
class WordPredictor(private val models: List<NgramModel>, val learned: LearnedWords = LearnedWords()) {
    // How likely each language is, kept from one field to the next.
    private var languages = FloatArray(models.size) { if (it == 0) 0.8f else 0.2f }

    fun suggest(textBefore: CharSequence, count: Int = 3): List<String> {
        val c = Tokens.context(textBefore)
        if (c.partial.isEmpty() && !Tokens.canStartWord(textBefore)) return emptyList()
        guessLanguage(c.recent)
        val scores = LinkedHashMap<String, Candidate>()
        rank(c.before, c.previous, c.partial, RAW).forEach { (word, score) ->
            if (Tokens.isElision(word)) {
                // "j'" alone helps nobody: offer "j'ai", "j'étais".
                val next = rank(c.previous, word.lowercase(), "", RAW).filterNot { Tokens.isElision(it.word) }
                val total = next.sumOf { it.score.toDouble() }.toFloat()
                next.take(2).forEach { merge(scores, word + it.word, score * it.score / total) }
            } else {
                merge(scores, word, score)
            }
        }
        val typed = c.partial.lowercase()
        return scores.values.filter { it.word.lowercase() != typed && !learned.isForgotten(it.word) }.sortedByDescending { it.score }.take(count).map { it.word }
    }

    /** Remembers the word that ends [text], unless it doesn't look like one. */
    fun learn(text: CharSequence) {
        val c = Tokens.context(text)
        if (c.partial.length !in 1..MAX_LENGTH || !c.partial.last().isLetter()) return
        val start = text.length - c.partial.length
        // The tail of a code, handle or address, like 3x or @name.
        if (start > 0 && !Tokens.canStartWord(text.subSequence(0, start))) return
        if (c.previous != null && Tokens.isElision(c.previous)) {
            val earlier = Tokens.context(Tokens.normalise(text).dropLast(c.partial.length + c.previous.length))
            learned.add(earlier.before, earlier.previous, c.previous)
        }
        learned.add(c.before, c.previous, c.partial)
    }

    private data class Candidate(val word: String, val score: Float)

    private fun merge(into: MutableMap<String, Candidate>, word: String, score: Float) {
        val old = into[word.lowercase()]
        into[word.lowercase()] = if (old == null) Candidate(word, score) else Candidate(old.word, old.score + score)
    }

    private fun rank(before: String?, previous: String?, partial: String, count: Int): List<Candidate> {
        val scores = HashMap<String, Candidate>()
        val byLikelihood = models.indices.sortedByDescending { languages[it] }
        for (i in byLikelihood) models[i].score(before, previous, partial) { w, s -> merge(scores, w, s * languages[i]) }
        learned.score(before, previous, partial, known = { w -> models.any { w in it } }) { w, s -> merge(scores, w, s) }
        return scores.values.sortedByDescending { it.score }.take(count)
    }

    private fun guessLanguage(recent: List<String>) {
        if (recent.isEmpty()) return
        val logs = models.map { m -> recent.sumOf { m.logProbability(it).toDouble() } }
        val best = logs.max()
        val raw = logs.map { exp(it - best).toFloat() }
        // Never rule a language out: people switch in the middle of a sentence.
        languages = FloatArray(models.size) { 0.05f + raw[it] / raw.sum() }
        val total = languages.sum()
        for (i in languages.indices) languages[i] /= total
    }

    private companion object {
        const val RAW = 12
        const val MAX_LENGTH = 24
    }
}

/** Gives a suggestion the capitals of what's being typed. */
fun matchCase(word: String, partial: String, shift: ShiftState): String = when {
    shift == ShiftState.LOCKED || (partial.length > 1 && partial.all { it.isUpperCase() }) -> word.uppercase()
    shift == ShiftState.ONCE && partial.isEmpty() || partial.firstOrNull()?.isUpperCase() == true -> word.replaceFirstChar { it.titlecase() }
    else -> word
}
