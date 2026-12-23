package io.github.clementgre.inkey.core

/** Finishing the current sentence with the phone's language model: what to ask, and how to read the answer. */
object SentenceEndings {
    private const val MAX_ENDING = 100
    private const val MIN_REPEAT = 4

    /** Whether the sentence before the cursor is long enough, and unfinished, so an ending makes sense. */
    fun wanted(textBefore: String): Boolean {
        val sentence = textBefore.takeLastWhile { it !in ".!?…\n" }.trim()
        return sentence.split(Regex("\\s+")).size >= 3
    }

    fun prompt(textBefore: String): String = buildString {
        val language = Language.of(textBefore)
        append("You finish sentences on a phone keyboard. Continue the text below, in ")
        append(if (language == null) "its language" else language.label).append(" and in its tone, ")
        append("up to the end of the sentence, in 10 words at most. ")
        append("Write only the words that come next, without repeating the text.\n\n")
        append("Text: ").append(textBefore)
    }

    /** What to type after [textBefore], with the space it needs, or null when the answer is no use. */
    fun parse(answer: String, textBefore: String): String? {
        val line = answer.lineSequence().map { unquote(it.trim()) }.firstOrNull { it.isNotEmpty() } ?: return null
        val sentence = textBefore.substringAfterLast('\n').trim()
        // Models often repeat the start of the sentence before going on.
        val repeated = (sentence.length downTo MIN_REPEAT).firstOrNull { line.startsWith(sentence.takeLast(it), ignoreCase = true) } ?: 0
        val rest = line.drop(repeated)
        val text = rest.trim().removePrefix("…").removePrefix("...").trim()
        if (text.isEmpty() || text.length > MAX_ENDING || Language.changed(textBefore, text)) return null
        val last = textBefore.lastOrNull()
        val tight = last == null || last.isWhitespace() || last == '\'' || last == '’' || text[0] in ".,)" ||
            (repeated > 0 && !rest[0].isWhitespace())
        return if (tight) text else " $text"
    }

    private fun unquote(s: String): String =
        if (s.length > 1 && (s.first() == '"' && s.last() == '"' || s.first() == '«' && s.last() == '»')) s.drop(1).dropLast(1).trim() else s
}
