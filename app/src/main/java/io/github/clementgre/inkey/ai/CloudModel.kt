package io.github.clementgre.inkey.ai

import com.anthropic.client.AnthropicClientAsync
import com.anthropic.client.okhttp.AnthropicOkHttpClientAsync
import com.anthropic.errors.AnthropicException
import com.anthropic.errors.AnthropicServiceException
import com.anthropic.models.messages.MessageCreateParams
import com.anthropic.models.messages.OutputConfig
import com.anthropic.models.messages.StopReason
import com.anthropic.models.messages.ThinkingConfigDisabled
import com.anthropic.models.models.ModelListParams
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.future.await
import kotlinx.coroutines.withContext
import java.time.Duration

/** Models behind a provider's API, asked with the person's own key. Failures are [CloudError]s. */
interface CloudModel {
    /** Throws [CutShort] if the answer didn't fit and [whole] is needed. */
    suspend fun ask(model: String, prompt: String, maxTokens: Int, whole: Boolean): String

    /** The names of the models this key can use. */
    suspend fun models(): List<String>

    fun close()

    companion object {
        /** What a model may think before it answers: it counts as output. */
        const val THINKING_ROOM = 4000

        // Another model takes over on failure: retrying would only make the person wait.
        val TIMEOUT: Duration = Duration.ofSeconds(30)

        fun of(format: CloudFormat, address: String, key: String): CloudModel = when (format) {
            CloudFormat.ANTHROPIC -> AnthropicModel(address, key)
            CloudFormat.OPENAI -> OpenAiModel(address, key)
        }
    }
}

/** What went wrong, in plain words that never include the key or the text. [lasts]: the next request would meet it too. */
class CloudError(message: String, val lasts: Boolean, cause: Throwable? = null) : Exception(message, cause) {
    companion object {
        fun declined(host: String) = CloudError("$host declined this text", lasts = false)

        fun unreachable(host: String, cause: Throwable) = CloudError("Couldn't reach $host", lasts = false, cause)

        fun of(status: Int, host: String, cause: Throwable? = null) = when (status) {
            401 -> CloudError("$host refused the API key", lasts = true, cause)
            402 -> CloudError("Your account at $host has no credit left", lasts = true, cause)
            403 -> CloudError("This API key can't use this model", lasts = true, cause)
            404 -> CloudError("$host doesn't have this model, or the address is wrong", lasts = true, cause)
            429 -> CloudError("The usage limit at $host is reached, try later", lasts = true, cause)
            else -> CloudError("Error $status from $host", lasts = false, cause)
        }
    }
}

/** The Anthropic format, through its official library. */
class AnthropicModel(address: String, key: String) : CloudModel {
    private val host = CloudAddress.host(address)
    private val client: AnthropicClientAsync by lazy {
        AnthropicOkHttpClientAsync.builder().baseUrl(address).apiKey(key).maxRetries(0).timeout(CloudModel.TIMEOUT)
            // The library sends the key as a bearer token; other servers may still look for the older header.
            // With that one set, the library leaves the token out.
            .apply { if (address != CloudFormat.ANTHROPIC.address) putHeader("x-api-key", key).putHeader("Authorization", "Bearer $key") }
            .build()
    }

    override suspend fun ask(model: String, prompt: String, maxTokens: Int, whole: Boolean): String = call {
        val message = client.messages().create(request(model, prompt, maxTokens)).await()
        when (message.stopReason().orElse(null)) {
            StopReason.REFUSAL -> throw CloudError.declined(host)
            StopReason.MAX_TOKENS -> if (whole) throw CutShort()
            else -> {}
        }
        message.content().mapNotNull { it.text().orElse(null)?.text() }.joinToString("")
    }

    override suspend fun models(): List<String> = call {
        client.models().list(ModelListParams.builder().limit(100).build()).await().data().map { it.id() }
    }

    private suspend fun <T> call(block: suspend () -> T): T = withContext(Dispatchers.IO) {
        try {
            block()
        } catch (e: AnthropicServiceException) {
            throw CloudError.of(e.statusCode(), host, e)
        } catch (e: AnthropicException) {
            throw CloudError.unreachable(host, e)
        }
    }

    override fun close() = client.close()

    companion object {
        private const val QUICK = "claude-haiku-5-5"
        private val LOW_EFFORT = setOf(QUICK, "claude-sonnet-5-6", "claude-opus-5-6")

        /** Other models, older or from other makers, may refuse the options that save time: they only get the basics. */
        fun request(model: String, prompt: String, maxTokens: Int): MessageCreateParams = MessageCreateParams.builder()
            .model(model)
            .maxTokens((if (model == QUICK) maxTokens else maxTokens + CloudModel.THINKING_ROOM).toLong())
            .apply {
                if (model in LOW_EFFORT) outputConfig(OutputConfig.builder().effort(OutputConfig.Effort.LOW).build())
                if (model == QUICK) thinking(ThinkingConfigDisabled.builder().build())
            }
            .addUserMessage(prompt)
            .build()
    }
}
