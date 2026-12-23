package io.github.clementgre.inkey.ai

import com.anthropic.client.AnthropicClientAsync
import com.anthropic.client.okhttp.AnthropicOkHttpClientAsync
import com.anthropic.errors.AnthropicIoException
import com.anthropic.errors.AnthropicServiceException
import com.anthropic.errors.NotFoundException
import com.anthropic.errors.PaymentRequiredException
import com.anthropic.errors.PermissionDeniedException
import com.anthropic.errors.RateLimitException
import com.anthropic.errors.UnauthorizedException
import com.anthropic.models.messages.MessageCreateParams
import com.anthropic.models.messages.OutputConfig
import com.anthropic.models.messages.StopReason
import com.anthropic.models.messages.ThinkingConfigDisabled
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.future.await
import kotlinx.coroutines.withContext
import java.time.Duration

/** The Claude models to choose from, fastest first. */
enum class ClaudeModel(val id: String, val label: String, val note: String, internal val thinks: Boolean) {
    HAIKU("claude-haiku-5-5", "Haiku 5.5", "Fastest and cheapest", false),
    SONNET("claude-sonnet-5-6", "Sonnet 5.6", "Better writing, slower", true),
    OPUS("claude-opus-5-6", "Opus 5.6", "Best writing, slowest", true),
    ;

    companion object {
        fun of(id: String?) = entries.firstOrNull { it.id == id } ?: HAIKU
    }
}

/** Claude through Anthropic's API, with the person's own key. */
class CloudModel(key: String) {
    private val client: AnthropicClientAsync by lazy {
        AnthropicOkHttpClientAsync.builder()
            .apiKey(key)
            // Another model takes over on failure: retrying would only make the person wait.
            .maxRetries(0)
            .timeout(Duration.ofSeconds(30))
            .build()
    }

    /** Throws [CutShort] if the answer didn't fit and [whole] is needed. */
    suspend fun ask(model: ClaudeModel, prompt: String, maxTokens: Int, whole: Boolean): String = withContext(Dispatchers.IO) {
        val message = client.messages().create(request(model, prompt, maxTokens)).await()
        when (message.stopReason().orElse(null)) {
            StopReason.REFUSAL -> throw Declined()
            StopReason.MAX_TOKENS -> if (whole) throw CutShort()
            else -> {}
        }
        message.content().mapNotNull { it.text().orElse(null)?.text() }.joinToString("")
    }

    fun close() = client.close()

    class Declined : Exception("Claude declined this text")

    companion object {
        /** What the bigger models may think before they answer: it counts as output. */
        private const val THINKING_ROOM = 4000

        fun request(model: ClaudeModel, prompt: String, maxTokens: Int): MessageCreateParams = MessageCreateParams.builder()
            .model(model.id)
            .maxTokens((if (model.thinks) maxTokens + THINKING_ROOM else maxTokens).toLong())
            .outputConfig(OutputConfig.builder().effort(OutputConfig.Effort.LOW).build())
            // Only Haiku can answer without thinking first.
            .apply { if (!model.thinks) thinking(ThinkingConfigDisabled.builder().build()) }
            .addUserMessage(prompt)
            .build()

        /** What went wrong, in plain words, or null when it isn't about the API. Never includes the key or the text. */
        fun describe(e: Throwable): String? = when (e) {
            is UnauthorizedException -> "Claude refused the API key"
            is PaymentRequiredException -> "The Claude account has no credit left"
            is PermissionDeniedException -> "This API key can't use this model"
            is NotFoundException -> "This Claude model isn't available"
            is RateLimitException -> "Claude's usage limit is reached, try later"
            is AnthropicServiceException -> "Claude error ${e.statusCode()}"
            is AnthropicIoException -> "Couldn't reach Claude"
            else -> null
        }

        /** Errors that the next request would meet too. */
        fun lasts(e: Throwable) = e is UnauthorizedException || e is PaymentRequiredException ||
            e is PermissionDeniedException || e is NotFoundException || e is RateLimitException
    }
}
