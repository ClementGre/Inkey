package io.github.clementgre.inkey.ai

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.SystemClock
import android.text.format.DateFormat
import androidx.core.content.edit
import com.anthropic.errors.AnthropicException
import io.github.clementgre.inkey.settings.KeyboardPrefs
import io.github.clementgre.inkey.settings.memory
import io.github.clementgre.inkey.voice.NanoCleanup
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.util.Date

/**
 * Picks who writes: Claude when the person gave an API key and there's a connection, the downloaded
 * model when there isn't or it's too slow, then Gemini Nano, which Android only allows on screen.
 */
class Ai(private val context: Context) {
    private val key = CloudKey(context)
    private val local = LocalModel.of(context)
    private var cloud: Pair<String, CloudModel>? = null
    private var cloudRestUntil = 0L

    /** Something to write. [mayLeave] is whether the text may go to Claude, [patienceMs] how long Claude gets when another model waits. */
    class Request(val prompt: String, val maxTokens: Int, val whole: Boolean, val mayLeave: Boolean, val patienceMs: Long)

    /** [nano] asks Gemini Nano the same thing its own way. [only] tests a single model. Throws when every model fails. */
    suspend fun ask(request: Request, prefs: KeyboardPrefs, only: String? = null, nano: suspend () -> String): String {
        local.memory = prefs.memory(context)
        val started = SystemClock.elapsedRealtime()
        val failures = mutableListOf<String>()
        try {
            val answer = firstAnswer(attempts(request, prefs, nano, only)) { attempt, e ->
                failures += "${attempt.name}: ${describe(e)}"
                if (attempt.name == CLAUDE) restCloud(e)
            }
            val before = if (failures.isEmpty()) "" else " (${failures.joinToString("; ")})"
            remember("${answer.from} answered in ${SystemClock.elapsedRealtime() - started} ms$before")
            return answer.text
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            remember(failures.joinToString("; "))
            throw e
        }
    }

    private fun attempts(request: Request, prefs: KeyboardPrefs, nano: suspend () -> String, only: String?) = buildList {
        val hasLocal = local.isInstalled && only == null
        val resting = hasLocal && SystemClock.elapsedRealtime() < cloudRestUntil && cloud?.first == key.stamp
        if (key.isSet && request.mayLeave && !resting) {
            add(
                Attempt(CLAUDE, if (hasLocal) request.patienceMs else null) {
                    if (!isOnline()) throw NoConnection()
                    cloud().ask(ClaudeModel.of(prefs.cloudModel), request.prompt, request.maxTokens, request.whole)
                },
            )
        }
        if (local.isInstalled) add(Attempt(GEMMA) { local.ask(request.prompt, request.maxTokens, request.whole) })
        add(Attempt(NANO) { nano() })
    }.filter { only == null || it.name == only }

    private fun cloud(): CloudModel {
        val stamp = key.stamp ?: throw KeyUnreadable()
        cloud?.let { (known, model) -> if (known == stamp) return model else model.close() }
        return CloudModel(key.value ?: throw KeyUnreadable()).also { cloud = stamp to it }
    }

    /** Goes straight to the phone's model for a while, instead of waiting for Claude at every request. */
    private fun restCloud(e: Exception) {
        val ms = when {
            CloudModel.lasts(e) -> 600_000L
            e is TooSlow || e is AnthropicException -> 60_000L
            else -> return
        }
        cloudRestUntil = SystemClock.elapsedRealtime() + ms
    }

    private fun isOnline(): Boolean {
        val manager = context.getSystemService(ConnectivityManager::class.java)
        val network = manager.getNetworkCapabilities(manager.activeNetwork) ?: return false
        return network.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
    }

    /** Loads the phone's model early when it's the one that will answer. */
    fun warmUp(mayLeave: Boolean) {
        if (local.isInstalled && !(key.isSet && mayLeave && isOnline())) local.warmUp()
    }

    /** The keyboard opened: in the "Always ready" mode, the model loads now unless memory is short. */
    fun keepReady(prefs: KeyboardPrefs) {
        local.memory = prefs.memory(context)
        if (prefs.rewriteButtons || prefs.nanoCleanup || prefs.sentenceEndings) local.keepReady()
    }

    /** Installs the model if its download ended while the settings were closed. */
    fun finishDownload(scope: CoroutineScope) {
        scope.launch(Dispatchers.IO) { LocalModelFile.finish(context) }
    }

    fun releaseIfIdle() = local.releaseIfIdle()

    private fun remember(outcome: String) {
        log(context).edit { putString(LAST, "${DateFormat.getTimeFormat(context).format(Date())}: $outcome") }
    }

    fun close() {
        cloud?.second?.close()
        cloud = null
        local.releaseIfIdle()
    }

    class WrongLanguage : Exception("It came back in another language, nothing was replaced")
    class NoConnection : Exception("No internet connection")
    class KeyUnreadable : Exception("The Claude API key can't be read, enter it again")

    companion object {
        const val CLAUDE = "Claude"
        const val GEMMA = "Gemma"
        const val NANO = "Gemini Nano"
        private const val LAST = "last"

        private fun log(context: Context) = context.getSharedPreferences("inkey_ai", Context.MODE_PRIVATE)

        /** How the last request went, and with which model. Never contains any text typed or received. */
        fun last(context: Context): String? = log(context).getString(LAST, null)

        fun describe(e: Throwable): String = when (e) {
            is WrongLanguage, is NoConnection, is KeyUnreadable, is TooSlow, is CutShort, is CloudModel.Declined -> e.message.orEmpty()
            else -> CloudModel.describe(e) ?: NanoCleanup.describe(e)
        }
    }
}
