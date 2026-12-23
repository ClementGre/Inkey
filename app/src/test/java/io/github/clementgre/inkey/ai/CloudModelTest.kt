package io.github.clementgre.inkey.ai

import com.sun.net.httpserver.HttpServer
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.InetSocketAddress

/** Both formats against a fake server that plays the given replies in order. */
class CloudModelTest {
    private class Received(val path: String, val key: String?, val oldKey: String?, val body: String)

    private val received = mutableListOf<Received>()
    private val replies = ArrayDeque<Pair<Int, String>>()
    private val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0).apply {
        createContext("/") { x ->
            val headers = x.requestHeaders
            received += Received(x.requestURI.path, headers.getFirst("Authorization"), headers.getFirst("x-api-key"), x.requestBody.readBytes().decodeToString())
            val (status, body) = replies.removeFirst()
            x.responseHeaders.add("Content-Type", "application/json")
            x.sendResponseHeaders(status, body.toByteArray().size.toLong())
            x.responseBody.use { it.write(body.toByteArray()) }
        }
        start()
    }
    private val address = "http://127.0.0.1:${server.address.port}"
    private val openAi = OpenAiModel("$address/v1", "k")
    private val anthropic = AnthropicModel(address, "k")

    @After fun stop() = server.stop(0)

    private fun reply(status: Int, body: String) = replies.addLast(status to body)

    private fun choice(content: String, finish: String = "stop") =
        """{"choices":[{"index":0,"finish_reason":"$finish","message":{"role":"assistant","refusal":null,"content":$content}}]}"""

    private fun failure(model: CloudModel) = assertThrows(Exception::class.java) { runBlocking { model.ask("m", "Hi", 40, whole = true) } }

    @Test fun `OpenAI format`() = runBlocking {
        reply(200, choice("\"Ça va !\""))
        assertEquals("Ça va !", openAi.ask("mistral-small-latest", "SAVA !", 40, whole = true))
        assertEquals("/v1/chat/completions", received[0].path)
        assertEquals("Bearer k", received[0].key)
        val body = JSONObject(received[0].body)
        assertEquals("mistral-small-latest", body.getString("model"))
        assertEquals("SAVA !", body.getJSONArray("messages").getJSONObject(0).getString("content"))
        assertTrue(body.getInt("max_tokens") > 40)
        assertFalse(body.has("reasoning_effort"))
    }

    @Test fun `no key, no header`() = runBlocking {
        reply(200, choice("\"ok\""))
        OpenAiModel("$address/v1", "").ask("m", "Hi", 40, whole = true)
        assertNull(received[0].key)
    }

    @Test fun `thoughts are left out`() = runBlocking {
        reply(200, choice("""[{"type":"thinking","thinking":[{"type":"text","text":"hmm"}]},{"type":"text","text":"Oui"}]"""))
        reply(200, choice("\"<think>hmm\\nhmm</think>\\n\\nOui\""))
        repeat(2) { assertEquals("Oui", openAi.ask("m", "Hi", 40, whole = true)) }
    }

    @Test fun `a refused option is changed once and remembered`() = runBlocking {
        reply(400, """{"error":{"message":"Unsupported parameter: 'max_tokens' is not supported with this model. Use 'max_completion_tokens' instead.","param":"max_tokens"}}""")
        reply(200, choice("\"ok\""))
        reply(200, choice("\"ok\""))
        repeat(2) { openAi.ask("m", "Hi", 40, whole = true) }
        assertEquals(listOf(false, true, true), received.map { JSONObject(it.body).has("max_completion_tokens") })
    }

    @Test fun `another bad request isn't repeated`() {
        reply(400, """{"error":{"message":"No"}}""")
        assertEquals("Error 400 from 127.0.0.1", failure(openAi).message)
        assertEquals(1, received.size)
    }

    @Test fun `cut or declined answers don't pass`() {
        reply(200, choice("\"Ou\"", finish = "length"))
        assertTrue(failure(openAi) is CutShort)
        reply(200, choice("null", finish = "content_filter"))
        assertEquals("127.0.0.1 declined this text", failure(openAi).message)
    }

    @Test fun `errors are said the same way in both formats`() {
        for (model in listOf(openAi, anthropic)) {
            reply(401, """{"type":"error","error":{"type":"authentication_error","message":"secret detail"}}""")
            val refused = failure(model) as CloudError
            assertEquals("127.0.0.1 refused the API key", refused.message)
            assertTrue(refused.lasts)
            reply(503, "{}")
            assertFalse((failure(model) as CloudError).lasts)
        }
        reply(429, """{"error":{"code":"insufficient_quota"}}""")
        assertTrue(failure(openAi).message!!.contains("no credit"))
        reply(200, "<html>")
        assertTrue(failure(openAi).message!!.contains("OpenAI format"))
        server.stop(0)
        for (model in listOf(openAi, anthropic)) assertEquals("Couldn't reach 127.0.0.1", failure(model).message)
    }

    @Test fun `Anthropic format`() = runBlocking {
        reply(200, """{"id":"msg_1","type":"message","role":"assistant","model":"x","content":[{"type":"text","text":"Ça va !"}],"stop_reason":"end_turn","stop_sequence":null,"usage":{"input_tokens":3,"output_tokens":4}}""")
        assertEquals("Ça va !", anthropic.ask("claude-haiku-5-5", "SAVA !", 40, whole = true))
        assertEquals("/v1/messages", received[0].path)
        assertEquals("Bearer k", received[0].key)
        assertEquals("k", received[0].oldKey)
    }

    @Test fun `both list their models`() = runBlocking {
        reply(200, """{"object":"list","data":[{"id":"b","object":"model"},{"id":"a","object":"model"}]}""")
        assertEquals(listOf("a", "b"), openAi.models())
        reply(200, """{"data":[{"id":"claude-haiku-5-5","type":"model","display_name":"Haiku","created_at":"2026-01-01T00:00:00Z"}],"has_more":false,"first_id":"claude-haiku-5-5","last_id":"claude-haiku-5-5"}""")
        assertEquals(listOf("claude-haiku-5-5"), anthropic.models())
        assertEquals(listOf("/v1/models", "/v1/models"), received.map { it.path })
    }

    @Test fun `only known models get the options that save time`() {
        val quick = AnthropicModel.request("claude-haiku-5-5", "Hi", 40)
        assertTrue(quick.thinking().get().isDisabled())
        assertEquals(40L, quick.maxTokens())
        val opus = AnthropicModel.request("claude-opus-5-6", "Hi", 40)
        assertFalse(opus.thinking().isPresent)
        assertTrue(opus.outputConfig().isPresent && opus.maxTokens() > 1000)
        assertFalse(AnthropicModel.request("other", "Hi", 40).outputConfig().isPresent)
    }

    @Test fun `addresses are completed`() {
        fun openAi(s: String) = CloudAddress.clean(s, CloudFormat.OPENAI)
        assertEquals("https://api.openai.com/v1", openAi(""))
        assertEquals("https://api.mistral.ai/v1", openAi("api.mistral.ai"))
        assertEquals("https://openrouter.ai/api/v1", openAi("https://openrouter.ai/api/v1/"))
        assertEquals("https://openrouter.ai/api/v1", openAi("https://openrouter.ai/api/v1/chat/completions"))
        assertEquals("http://192.168.1.20:11434/v1", openAi("http://192.168.1.20:11434"))
        assertEquals("https://api.anthropic.com", CloudAddress.clean("https://api.anthropic.com/v1/", CloudFormat.ANTHROPIC))
    }

    @Test fun `keys only travel encrypted, except at home`() {
        for (s in listOf("http://api.mistral.ai", "http://10.evil.com", "http://8.8.8.8", "ftp://x.y", "https://a b", "https://me:pw@x.y")) {
            assertThrows(s, CloudAddress.Invalid::class.java) { CloudAddress.clean(s, CloudFormat.OPENAI) }
        }
        for (s in listOf("localhost", "nas.local", "10.0.0.2", "172.20.0.1", "100.100.1.1")) assertTrue(s, CloudAddress.isPrivate(s))
        for (s in listOf("172.32.0.1", "example.com", "11.0.0.1", "local")) assertFalse(s, CloudAddress.isPrivate(s))
    }
}
