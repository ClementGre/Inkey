package io.github.clementgre.inkey.ai

import com.google.ai.edge.litertlm.Engine
import com.google.ai.edge.litertlm.InputData
import com.google.ai.edge.litertlm.SamplerConfig
import com.google.ai.edge.litertlm.Session
import com.google.ai.edge.litertlm.SessionConfig
import io.github.clementgre.inkey.core.SentenceEndings
import io.github.clementgre.inkey.core.Tokens
import kotlinx.coroutines.flow.toList
import kotlin.math.exp

/**
 * Goes on with a text from its last character. Instead of being asked for an ending, the model is made
 * to believe that it's writing the text itself, so it can't start over or answer. It also says how
 * likely each of its words is, and only the likely ones are kept.
 */
class Continuation(private val engine: Engine) {
    /** [completions]: words that the last one, if unfinished, could be. Null when what follows is a guess. */
    suspend fun of(textBefore: String, completions: List<String>): String? {
        val text = textBefore.trimEnd()
        val partial = if (text.length == textBefore.length) Tokens.context(textBefore).partial else ""
        if (partial.isEmpty()) return session(text).use { SentenceEndings.fit(next(it) ?: return null, textBefore) }

        // Models read whole words: "ret" isn't the start of "retard" to them. So settle the word first.
        val start = text.dropLast(partial.length)
        val words = (listOf(partial) + completions.filter { it.startsWith(partial, ignoreCase = true) }).distinctBy { it.lowercase() }
        val space = start.takeLastWhile { it == ' ' }
        val word = if (words.size == 1) partial else session(start.dropLast(space.length)).use { s ->
            val likely = words.associateWith { exp(score(s, space + it).sum()) }
            likely.maxBy { it.value }.takeIf { it.value >= SURE_CHOICE * likely.values.sum() }?.key ?: return null
        }
        // A new session: after scoring, going on with the same one fails when two words start alike.
        val rest = session(start + word).use { next(it) }.orEmpty()
        // A word that goes on after all isn't one of the known ones.
        if (rest.firstOrNull()?.isLetterOrDigit() == true) return null
        return SentenceEndings.fit(word.drop(partial.length) + rest, textBefore)
    }

    private fun session(text: String): Session {
        val config = SessionConfig(SamplerConfig(topK = 1, topP = 1.0, temperature = 1.0), maxOutputTokens = MAX_TOKENS, applyPromptTemplate = false)
        val session = engine.createSession(config)
        try {
            session.runPrefill(listOf(InputData.Text(OPENING + text)))
        } catch (e: Throwable) {
            session.close()
            throw e
        }
        return session
    }

    private suspend fun next(s: Session): String? {
        val pieces = s.clone().use { it.runDecodeStream().toList() }.filter { it.isNotEmpty() }
        if (pieces.isEmpty()) return null
        val p = score(s, pieces.joinToString("")).map { exp(it) }
        // One piece per token, except for characters made of several.
        return if (p.size == pieces.size) SentenceEndings.sure(pieces, p) else null
    }

    /** How likely each token of [text] is to come next, as logarithms. */
    private fun score(s: Session, text: String): List<Float> = s.clone().use { it.runTextScoring(listOf(text)).first().tokenScores.orEmpty() }

    private companion object {
        const val MAX_TOKENS = 8

        /** How much likelier than the others together a word must be to finish the one being typed. */
        const val SURE_CHOICE = 0.5f

        /** Gemma's own format: the request is over, and the answer already starts with the person's text. */
        const val OPENING = "<|turn>user\nWrite a short text message, in the language it starts in. No emoji.<turn|>\n<|turn>model\n"
    }
}
