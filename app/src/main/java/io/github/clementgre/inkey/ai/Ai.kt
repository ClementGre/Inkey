package io.github.clementgre.inkey.ai

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.SystemClock
import android.text.format.DateFormat
import android.util.Log
import androidx.core.content.edit
import io.github.clementgre.inkey.core.SentenceEndings
import io.github.clementgre.inkey.settings.KeyboardPrefs
import io.github.clementgre.inkey.settings.memory
import io.github.clementgre.inkey.voice.NanoCleanup
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.util.Date

/**
 * Picks who writes: the provider the person gave a key for when there's a connection, the downloaded
 * model when there isn't or it's too slow, then Gemini Nano, which Android only allows on screen.
 */
class Ai(private val context: Context) {
    private val account = CloudAccount(context)
    private val local = LocalModel.of(context)
    private var cloud: Pair<String, CloudModel>? = null
    private var cloudRestUntil = 0L

    /** Something to write. [mayLeave] is whether the text may go to the provider, [patienceMs] how long it gets when another model waits. */
    class Request(val prompt: String, val maxTokens: Int, val whole: Boolean, val mayLeave: Boolean, val patienceMs: Long)

    /** [nano] asks Gemini Nano the same thing its own way. [only] tests a single model. Throws when every model fails. */
    suspend fun ask(request: Request, prefs: KeyboardPrefs, only: String? = null, nano: suspend () -> String): String {
        local.memory = prefs.memory(context)
        val started = SystemClock.elapsedRealtime()
        val failures = mutableListOf<String>()
        try {
            val answer = firstAnswer(attempts(request, prefs, nano, only)) { attempt, e ->
                failures += "${attempt.name}: ${describe(e)}"
                if (attempt.name == CLOUD) restCloud(e)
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

    /**
     * The next few words of [textBefore], or null when they'd be a guess. The downloaded model goes first:
     * only that one can go on from the middle of a word and tell how sure it is. The others are asked for
     * it in words. [completions] are what the last word could become, [whole] is whether it's a word already.
     */
    suspend fun goOn(
        textBefore: String, completions: List<String>, whole: Boolean, mayLeave: Boolean, prefs: KeyboardPrefs, nano: suspend (String) -> String,
    ): String? {
        local.memory = prefs.memory(context)
        // Loading the model at each pause would be a waste when another one is ready.
        val spare = local.memory == MemoryMode.SAVE && account.isReady && mayLeave && isOnline()
        if (local.canGoOn && !spare) {
            val started = SystemClock.elapsedRealtime()
            try {
                val words = local.goOn(textBefore, completions)
                remember("$GEMMA answered in ${SystemClock.elapsedRealtime() - started} ms")
                return words
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w("InkeyAi", "Can't go on with the text: ${e.message}")
            }
        }
        val prompt = SentenceEndings.prompt(textBefore)
        val request = Request(prompt, ENDING_TOKENS, whole = false, mayLeave = mayLeave, patienceMs = 2_500)
        return SentenceEndings.parse(ask(request, prefs) { nano(prompt) }, textBefore, whole)
    }

    private fun attempts(request: Request, prefs: KeyboardPrefs, nano: suspend () -> String, only: String?) = buildList {
        val hasLocal = local.isInstalled && only == null
        val resting = hasLocal && SystemClock.elapsedRealtime() < cloudRestUntil && cloud?.first == account.stamp
        if (account.isSet && (account.isReady || only == CLOUD) && request.mayLeave && !resting) {
            add(
                Attempt(CLOUD, if (hasLocal) request.patienceMs else null) {
                    if (!account.isReady) throw NoModel()
                    // A server at home answers without internet too.
                    if (!CloudAddress.isPrivate(account.host) && !isOnline()) throw NoConnection()
                    cloud().ask(account.model, request.prompt, request.maxTokens, request.whole)
                },
            )
        }
        if (local.isInstalled) add(Attempt(GEMMA) { local.ask(request.prompt, request.maxTokens, request.whole) })
        add(Attempt(NANO) { nano() })
    }.filter { only == null || it.name == only }

    private fun cloud(): CloudModel {
        val stamp = account.stamp ?: throw KeyUnreadable()
        cloud?.let { (known, model) -> if (known == stamp) return model else model.close() }
        return CloudModel.of(account.format, account.address, account.key() ?: throw KeyUnreadable()).also { cloud = stamp to it }
    }

    /** Goes straight to the phone's model for a while, instead of waiting for the provider at every request. */
    private fun restCloud(e: Exception) {
        val ms = when {
            e is CloudError && e.lasts -> 600_000L
            e is TooSlow || e is CloudError -> 60_000L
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
        if (local.isInstalled && !(account.isReady && mayLeave && isOnline())) local.warmUp()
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

    /** The models the saved key can use. */
    suspend fun cloudModels(): List<String> = cloud().models()

    fun close() {
        cloud?.second?.close()
        cloud = null
        local.releaseIfIdle()
    }

    class WrongLanguage : Exception("It came back in another language, nothing was replaced")
    class NoConnection : Exception("No internet connection")
    class KeyUnreadable : Exception("The API key can't be read, enter it again")
    class NoModel : Exception("Choose a model first")

    companion object {
        const val CLOUD = "Online model"
        const val GEMMA = "Gemma"
        const val NANO = "Gemini Nano"
        private const val LAST = "last"
        private const val ENDING_TOKENS = 40

        private fun log(context: Context) = context.getSharedPreferences("inkey_ai", Context.MODE_PRIVATE)

        /** How the last request went, and with which model. Never contains any text typed or received. */
        fun last(context: Context): String? = log(context).getString(LAST, null)

        fun describe(e: Throwable): String = when (e) {
            is WrongLanguage, is NoConnection, is KeyUnreadable, is NoModel, is TooSlow, is CutShort, is CloudError -> e.message.orEmpty()
            else -> NanoCleanup.describe(e)
        }
    }
}
