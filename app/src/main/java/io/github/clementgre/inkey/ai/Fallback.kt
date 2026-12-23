package io.github.clementgre.inkey.ai

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.withTimeout

/** One model to try. Past [timeoutMs] it counts as failed, null waits for as long as it takes. */
class Attempt(val name: String, val timeoutMs: Long? = null, val run: suspend () -> String)

class Answer(val from: String, val text: String)

class TooSlow(name: String) : Exception("$name took too long")

/**
 * The first answer, trying [attempts] in order. When they all fail, throws the first failure: it's
 * about the model the person would rather use.
 */
suspend fun firstAnswer(attempts: List<Attempt>, onFailure: (Attempt, Exception) -> Unit = { _, _ -> }): Answer {
    var first: Exception? = null
    for (attempt in attempts) {
        val failure = try {
            val text = if (attempt.timeoutMs == null) attempt.run() else withTimeout(attempt.timeoutMs) { attempt.run() }
            return Answer(attempt.name, text)
        } catch (_: TimeoutCancellationException) {
            TooSlow(attempt.name)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            e
        }
        onFailure(attempt, failure)
        if (first == null) first = failure
    }
    throw first ?: IllegalStateException("No model is set up")
}
