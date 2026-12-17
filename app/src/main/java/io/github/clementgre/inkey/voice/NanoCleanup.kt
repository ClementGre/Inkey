package io.github.clementgre.inkey.voice

import android.content.Context
import android.util.Log
import com.google.mlkit.genai.common.DownloadCallback
import com.google.mlkit.genai.common.FeatureStatus
import com.google.mlkit.genai.common.GenAiException
import com.google.mlkit.genai.proofreading.Proofreader
import com.google.mlkit.genai.proofreading.ProofreaderOptions
import com.google.mlkit.genai.proofreading.Proofreading
import com.google.mlkit.genai.proofreading.ProofreadingRequest
import kotlinx.coroutines.guava.await

/**
 * Cleans up dictated text with Gemini Nano through ML Kit's on-device proofreading API
 * (punctuation, grammar, spelling), in its mode for text that came from speech.
 *
 * Google documents these APIs for apps in the foreground; whether a keyboard counts is what the
 * "test" reports: it times one call or names the error.
 */
class NanoCleanup(private val context: Context) {
    private val clients = mutableMapOf<Int, Proofreader>()

    private fun client(languageTag: String): Proofreader {
        val language = if (languageTag.startsWith("en")) ProofreaderOptions.Language.ENGLISH else ProofreaderOptions.Language.FRENCH
        return clients.getOrPut(language) {
            Proofreading.getClient(
                ProofreaderOptions.builder(context)
                    .setInputType(ProofreaderOptions.InputType.VOICE)
                    .setLanguage(language)
                    .build(),
            )
        }
    }

    /** "available", "downloadable", ... in plain words, for the settings screen. */
    suspend fun status(languageTag: String): String = when (client(languageTag).checkFeatureStatus().await()) {
        FeatureStatus.AVAILABLE -> "Ready"
        FeatureStatus.DOWNLOADABLE -> "Supported, the model needs a download"
        FeatureStatus.DOWNLOADING -> "Downloading the model…"
        else -> "Not available on this phone"
    }

    /** Starts the model download if needed; [onDone] gets null on success or an error message. */
    fun download(languageTag: String, onDone: (String?) -> Unit) {
        client(languageTag).downloadFeature(object : DownloadCallback {
            override fun onDownloadStarted(bytesToDownload: Long) {}
            override fun onDownloadProgress(totalBytesDownloaded: Long) {}
            override fun onDownloadCompleted() = onDone(null)
            override fun onDownloadFailed(e: GenAiException) = onDone(describe(e))
        })
    }

    /** The cleaned-up text, or the input unchanged when there's nothing better. Throws on failure. */
    suspend fun clean(text: String, languageTag: String): String {
        val result = client(languageTag).runInference(ProofreadingRequest.builder(text).build()).await()
        return result.results.firstOrNull()?.text?.takeIf { it.isNotBlank() } ?: text
    }

    fun close() {
        clients.values.forEach { it.close() }
        clients.clear()
    }

    companion object {
        /** About 150 words: the API takes up to 256 tokens. */
        const val MAX_WORDS = 150

        /** A one-line description for the screen; the full stack trace goes to logcat under "InkeyNano". */
        fun describe(e: Throwable): String {
            Log.e("InkeyNano", "Gemini Nano call failed", e)
            val cause = generateSequence(e) { it.cause }.firstOrNull { it is GenAiException } as GenAiException?
            return when {
                cause != null -> "Gemini Nano error ${cause.errorCode}: ${cause.message ?: "no details"}"
                else -> "${e.javaClass.simpleName}: ${e.message ?: "no details"}" +
                    (e.stackTrace.firstOrNull()?.let { " (at ${it.className.substringAfterLast('.')}.${it.methodName})" } ?: "")
            }
        }
    }
}
