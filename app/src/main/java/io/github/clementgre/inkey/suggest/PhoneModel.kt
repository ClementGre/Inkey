package io.github.clementgre.inkey.suggest

import android.os.SystemClock
import com.google.mlkit.genai.common.DownloadStatus
import com.google.mlkit.genai.common.FeatureStatus
import com.google.mlkit.genai.common.GenAiException
import com.google.mlkit.genai.prompt.Candidate
import com.google.mlkit.genai.prompt.Generation
import com.google.mlkit.genai.prompt.TextPart
import com.google.mlkit.genai.prompt.generateContentRequest
import io.github.clementgre.inkey.ai.CutShort
import io.github.clementgre.inkey.voice.NanoCleanup
import kotlinx.coroutines.CancellationException

/**
 * Free-form requests to Gemini Nano, the language model built into the phone, through ML Kit's
 * Prompt API. Google limits how much each app can ask, and documents it for the app on screen: when
 * it refuses a call, the next ones wait instead of insisting.
 */
class PhoneModel {
    private val client = lazy { Generation.getClient() }
    private var restUntil = 0L

    class Resting : Exception("Gemini Nano was refused a moment ago, waiting before asking again")

    suspend fun status(): String = when (client.value.checkStatus()) {
        FeatureStatus.AVAILABLE -> "Ready"
        FeatureStatus.DOWNLOADABLE -> "Supported, the model needs a download"
        FeatureStatus.DOWNLOADING -> "Downloading the model…"
        else -> "Not available on this phone"
    }

    /** Downloads the model if needed. Returns null on success or an error message. */
    suspend fun download(): String? {
        var error: String? = null
        client.value.download().collect { if (it is DownloadStatus.DownloadFailed) error = NanoCleanup.describe(it.e) }
        return error
    }

    /** Throws [CutShort] if the answer didn't fit and [whole] is needed. */
    suspend fun ask(prompt: String, maxTokens: Int, whole: Boolean = false): String {
        val request = generateContentRequest(TextPart(prompt)) {
            temperature = 0.4f
            topK = 20
            maxOutputTokens = maxTokens
        }
        val answer = client.value.generateContent(request).candidates.firstOrNull() ?: return ""
        if (whole && answer.finishReason == Candidate.FinishReason.MAX_TOKENS) throw CutShort()
        return answer.text
    }

    /** Like [ask], for requests the person didn't make: after a refusal, the next ones wait. */
    suspend fun askQuietly(prompt: String, maxTokens: Int): String {
        if (SystemClock.elapsedRealtime() < restUntil) throw Resting()
        return try {
            ask(prompt, maxTokens)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            restUntil = SystemClock.elapsedRealtime() + restAfter(e)
            throw e
        }
    }

    private fun restAfter(e: Exception): Long {
        val error = e as? GenAiException
        val asked = error?.retryDelay?.toMillis() ?: 0
        if (asked > 0) return asked
        return when (error?.errorCode) {
            GenAiException.ErrorCode.BUSY -> 20_000
            GenAiException.ErrorCode.PER_APP_BATTERY_USE_QUOTA_EXCEEDED -> 3_600_000
            else -> 300_000
        }
    }

    fun close() {
        if (client.isInitialized()) client.value.close()
    }
}
