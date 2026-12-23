package io.github.clementgre.inkey.ai

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import okhttp3.Call
import okhttp3.Callback
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/** The OpenAI format (chat completions), which most providers and home servers understand. */
class OpenAiModel(private val address: String, private val key: String) : CloudModel {
    private val host = CloudAddress.host(address)
    private val client by lazy {
        // Not following redirects: the key is for this address only.
        OkHttpClient.Builder().callTimeout(CloudModel.TIMEOUT).readTimeout(CloudModel.TIMEOUT).followRedirects(false).build()
    }

    /** Which options a model takes. Servers differ, and say so in the error when one is wrong. */
    private data class Options(val completionTokens: Boolean, val effort: Boolean)

    private val isOpenAi = host == CloudAddress.host(CloudFormat.OPENAI.address)
    private val known = ConcurrentHashMap<String, Options>()

    override suspend fun ask(model: String, prompt: String, maxTokens: Int, whole: Boolean): String = withContext(Dispatchers.IO) {
        var options = known[model] ?: Options(completionTokens = isOpenAi, effort = isOpenAi)
        var reply = send(chat(model, prompt, maxTokens, options))
        repeat(2) {
            if (reply.status != 400) return@repeat
            options = when {
                options.effort && "reasoning_effort" in reply.body -> options.copy(effort = false)
                "max_tokens" in reply.body || "max_completion_tokens" in reply.body -> options.copy(completionTokens = !options.completionTokens)
                else -> return@repeat
            }
            reply = send(chat(model, prompt, maxTokens, options))
        }
        val answer = read(reply)
        known[model] = options
        try {
            val choice = answer.getJSONArray("choices").getJSONObject(0)
            val message = choice.getJSONObject("message")
            if (choice.optString("finish_reason") == "content_filter" || !message.isNull("refusal")) throw CloudError.declined(host)
            if (whole && choice.optString("finish_reason") == "length") throw CutShort()
            text(message).replace(thoughts, "").trim()
        } catch (e: JSONException) {
            throw unreadable(e)
        }
    }

    override suspend fun models(): List<String> = withContext(Dispatchers.IO) {
        val answer = read(send(request("models").get().build()))
        try {
            val data = answer.getJSONArray("data")
            (0 until data.length()).map { data.getJSONObject(it).getString("id") }.sorted()
        } catch (e: JSONException) {
            throw unreadable(e)
        }
    }

    override fun close() {
        client.dispatcher.cancelAll()
        client.dispatcher.executorService.shutdown()
        client.connectionPool.evictAll()
    }

    private fun chat(model: String, prompt: String, maxTokens: Int, options: Options): Request {
        val body = JSONObject()
            .put("model", model)
            .put("messages", JSONArray().put(JSONObject().put("role", "user").put("content", prompt)))
            .put(if (options.completionTokens) "max_completion_tokens" else "max_tokens", maxTokens + CloudModel.THINKING_ROOM)
        if (options.effort) body.put("reasoning_effort", "low")
        return request("chat/completions").post(body.toString().toRequestBody("application/json".toMediaType())).build()
    }

    private fun request(path: String) = Request.Builder().url("$address/$path")
        .apply { if (key.isNotEmpty()) header("Authorization", "Bearer $key") }

    /** A plain string, or for some models a list of parts with their thoughts among them. */
    private fun text(message: JSONObject): String {
        val parts = message.optJSONArray("content") ?: return if (message.isNull("content")) "" else message.getString("content")
        return (0 until parts.length()).mapNotNull { parts.optJSONObject(it) }.filter { it.optString("type") == "text" }.joinToString("") { it.optString("text") }
    }

    private class Reply(val status: Int, val body: String)

    private fun read(reply: Reply): JSONObject {
        if (reply.status == 429 && "insufficient_quota" in reply.body) throw CloudError.of(402, host)
        if (reply.status !in 200..299) throw CloudError.of(reply.status, host)
        return try {
            JSONObject(reply.body)
        } catch (e: JSONException) {
            throw unreadable(e)
        }
    }

    // The cause could quote the answer: leave it out.
    private fun unreadable(e: JSONException) = CloudError("$host doesn't answer in the OpenAI format (${e.javaClass.simpleName})", lasts = true)

    private suspend fun send(request: Request): Reply = suspendCancellableCoroutine { waiting ->
        val call = client.newCall(request)
        waiting.invokeOnCancellation { call.cancel() }
        call.enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) = waiting.resumeWithException(CloudError.unreachable(host, e))

            override fun onResponse(call: Call, response: Response) {
                val reply = runCatching { response.use { Reply(it.code, it.body?.string().orEmpty()) } }
                reply.fold({ waiting.resume(it) }, { waiting.resumeWithException(CloudError.unreachable(host, it)) })
            }
        })
    }

    private companion object {
        // Some home servers leave the thoughts in the answer.
        val thoughts = Regex("<think>.*?</think>", RegexOption.DOT_MATCHES_ALL)
    }
}
