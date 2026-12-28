package io.github.clementgre.inkey.core

/**
 * The next few words of the sentence being written, from a language model: when to ask, what to ask,
 * and how much of the answer to believe. An ending goes on from the exact character before the cursor.
 */
object SentenceEndings {
    /** No answer: how models say that they'd have to guess. */
    private const val UNSURE = "-"
    private const val MAX_WORDS = 5

    // A word below this is a guess, and so is a series of words that are only likely one by one.
    private const val SURE_WORD = 0.45f
    private const val SURE_ALL = 0.3f

    /** Words that lead to another one: an ending can't stop there. */
    private val leading = (
        "le la les l un une des du de d à au aux en dans sur sous avec sans pour par chez vers et ou mais que qu qui dont où si ne n se s me m te t " +
            "ce cet cette ces mon ma mes ton ta tes son sa ses notre nos votre vos leur leurs je j tu il elle on nous vous ils elles est es suis sont ai as a ont étais était étaient avais avait très plus quelques " +
            "the a an of to in on at by for from with without about into and or but that which who if as my your his her its our their this these those " +
            "i you he she we they it is are am was were be been will would can could very new some any no more end i'm it's concernant regarding"
        ).split(' ').toSet()

    /** Whether there's an unfinished sentence, with enough words to guess what follows. */
    fun wanted(textBefore: String): Boolean {
        val sentence = textBefore.takeLastWhile { it !in ".!?…\n" }.trim()
        return sentence.split(Regex("\\s+")).size >= 3
    }

    /**
     * The start of [pieces], what a model wrote after the text, up to the first word it wasn't sure of.
     * [p] is how likely it found each piece. Null when even the first word is a guess.
     */
    fun sure(pieces: List<String>, p: List<Float>): String? {
        val kept = StringBuilder()
        var end = 0
        var word = 1f
        var all = 1f
        for ((i, piece) in pieces.withIndex()) {
            // A piece that doesn't go on with a word starts another: the one before is whole.
            if (kept.isNotEmpty() && !(piece[0].isLetterOrDigit() && kept.last().isLetterOrDigit()) && piece[0] !in "'’-") {
                end = kept.length
                word = 1f
                if (piece[0] == ' ' && kept.trim().count { it == ' ' } + 1 >= MAX_WORDS) break
            }
            word *= p[i]
            all *= p[i]
            if (word < SURE_WORD || all < SURE_ALL || '\n' in piece || piece.any { it.isSurrogate() }) break
            kept.append(piece)
            if (piece.last() in ".!?…" || i == pieces.lastIndex && piece.last() !in "'’-") end = kept.length
            if (piece.last() in ".!?…") break
        }
        val text = withoutLeading(kept.substring(0, end))
        return text.takeIf { it.any(Char::isLetterOrDigit) }
    }

    /** "to the store to buy some" stops at "to the store". */
    private fun withoutLeading(text: String): String {
        var t = text.trimEnd()
        while (true) {
            val last = t.takeLastWhile { it.isLetter() || it == '\'' || it == '’' }
            // The end of a word that's being typed looks like anything.
            if (last.isEmpty() || last.length == t.length || last.replace('’', '\'').removeSuffix("'").lowercase() !in leading) return t
            t = t.dropLast(last.length).trimEnd(' ', ',')
        }
    }

    /** For models that only take instructions. They repeat the last word, which shows where they go on from. */
    fun prompt(textBefore: String): String = buildString {
        val language = Language.of(textBefore)
        append("You suggest the next words on a phone keyboard. The text below stops in the middle of a sentence, maybe in the middle of a word. ")
        append("Write its last word again, whole, then the 1 to 5 words most likely to follow in the same sentence")
        append(if (language == null) ", in the same language. " else ", in ${language.label}. ")
        append("Prefer few words. Never start a new sentence, and invent no names, places, times or facts. ")
        append("If many different things could follow, write only $UNSURE\n\n")
        append("Text: I will send it to you as soon as pos\nAnswer: possible\n\n")
        append("Text: Merci beaucoup pour\nAnswer: pour ton aide\n\n")
        append("Text: Yesterday I saw\nAnswer: $UNSURE\n\n")
        append("Text: ").append(textBefore.trimEnd().substringAfterLast('\n')).append("\nAnswer:")
    }

    /**
     * What to type right after [textBefore], or null when the answer is no use. [whole]: the last word
     * is a complete one, so an answer that doesn't repeat it can only be what follows.
     */
    fun parse(answer: String, textBefore: String, whole: Boolean): String? {
        val line = answer.trim().lineSequence().first().removePrefix("Answer:").trim().trim('"', '«', '»', '…').trim()
        val text = textBefore.trimEnd()
        val last = text.takeLastWhile { !it.isWhitespace() }
        if (line == UNSURE || last.isEmpty()) return null
        val sentence = text.substringAfterLast('\n')
        // From the longest repeat to the last word alone.
        val repeated = (sentence.length downTo last.length).firstOrNull { line.startsWith(sentence.takeLast(it), ignoreCase = true) }
        val rest = when {
            repeated != null -> line.drop(repeated).trimEnd()
            // A capital would be another sentence.
            whole && line.firstOrNull()?.isLowerCase() == true -> " $line"
            else -> return null
        }
        return fit(rest, textBefore)?.takeIf { it.trim().split(Regex("\\s+")).size <= MAX_WORDS && !Language.changed(textBefore, it) }
    }

    /** [rest] goes on after the last visible character of [textBefore]; the space may be typed already. */
    fun fit(rest: String, textBefore: String): String? {
        val spaced = textBefore.lastOrNull()?.isWhitespace() == true
        if (spaced && !rest.startsWith(" ")) return null
        return (if (spaced) rest.drop(1) else rest).takeIf { it.any(Char::isLetterOrDigit) }
    }
}

/** An ending on offer: [text] was to follow [before]. It stays while the person types what it says. */
class OfferedEnding(before: String, private val text: String) {
    // The text the keyboard sees starts later as more is typed: only its end can be compared.
    private val before = before.takeLast(40)

    /** What's left of it once the text is [now], or null when something else was typed, or all of it. */
    fun rest(now: String): String? {
        // The longest first: "ha" then "haha" would match several.
        val typed = (text.length - 1 downTo 0).firstOrNull { now.endsWith(before + text.take(it), ignoreCase = true) } ?: return null
        return text.drop(typed).takeIf { it.any(Char::isLetterOrDigit) }
    }
}
