package io.github.clementgre.inkey.ai

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException

class FallbackTest {
    private var tried = mutableListOf<String>()

    private fun model(name: String, timeoutMs: Long? = null, run: suspend () -> String) = Attempt(name, timeoutMs) {
        tried += name
        run()
    }

    @Test fun `the first model answers alone`() = runBlocking {
        val answer = firstAnswer(listOf(model("cloud") { "yes" }, model("phone") { "no" }))
        assertEquals("cloud", answer.from)
        assertEquals("yes", answer.text)
        assertEquals(listOf("cloud"), tried)
    }

    @Test fun `no connection falls back to the phone`() = runBlocking {
        val failures = mutableListOf<String>()
        val answer = firstAnswer(listOf(model("cloud") { throw IOException("offline") }, model("phone") { "yes" })) { a, e -> failures += "${a.name} ${e.message}" }
        assertEquals("phone", answer.from)
        assertEquals(listOf("cloud offline"), failures)
    }

    @Test fun `a slow connection falls back to the phone`() = runBlocking {
        var failure: Exception? = null
        val answer = firstAnswer(listOf(model("cloud", 50) { awaitCancellation() }, model("phone") { "yes" })) { _, e -> failure = e }
        assertEquals("phone", answer.from)
        assertTrue(failure is TooSlow)
    }

    @Test fun `when all fail the first failure is reported`() = runBlocking {
        val error = runCatching { firstAnswer(listOf(model("cloud") { throw IOException("first") }, model("phone") { throw IOException("second") })) }.exceptionOrNull()
        assertEquals("first", error?.message)
        assertEquals(listOf("cloud", "phone"), tried)
    }

    @Test fun `typing on stops everything`() = runBlocking {
        val started = CompletableDeferred<Unit>()
        val job = async { firstAnswer(listOf(model("cloud", 10_000) { started.complete(Unit); awaitCancellation() }, model("phone") { "yes" })) }
        started.await()
        job.cancelAndJoin()
        assertEquals(listOf("cloud"), tried)
    }

    @Test fun `only Haiku answers without thinking`() {
        val haiku = CloudModel.request(ClaudeModel.HAIKU, "Hi", 40)
        assertTrue(haiku.thinking().get().isDisabled())
        assertEquals(40L, haiku.maxTokens())
        for (model in listOf(ClaudeModel.SONNET, ClaudeModel.OPUS)) {
            val request = CloudModel.request(model, "Hi", 40)
            assertFalse(request.thinking().isPresent)
            assertTrue(request.maxTokens() > 1000)
        }
    }
}
