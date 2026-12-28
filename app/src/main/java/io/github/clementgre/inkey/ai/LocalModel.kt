package io.github.clementgre.inkey.ai

import android.annotation.SuppressLint
import android.app.ActivityManager
import android.app.DownloadManager
import android.content.Context
import android.net.Uri
import android.os.SystemClock
import android.util.Log
import androidx.core.content.edit
import com.google.ai.edge.litertlm.Backend
import com.google.ai.edge.litertlm.Content
import com.google.ai.edge.litertlm.ConversationConfig
import com.google.ai.edge.litertlm.Engine
import com.google.ai.edge.litertlm.EngineConfig
import com.google.ai.edge.litertlm.SamplerConfig
import com.google.ai.edge.litertlm.ThinkingConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import kotlin.coroutines.coroutineContext

/**
 * The file of Gemma 4 E2B (Apache 2.0), about 2.6 GB. Android's download manager fetches it: it goes
 * on with the settings closed, and picks up where it stopped when the connection comes back.
 */
object LocalModelFile {
    private const val REVISION = "6e5c4f1e395deb959c494953478fa5cec4b8008f"
    private const val URL = "https://huggingface.co/litert-community/gemma-4-E2B-it-litert-lm/resolve/$REVISION/gemma-4-E2B-it.litertlm"
    private const val SHA256 = "181938105e0eefd105961417e8da75903eacda102c4fce9ce90f50b97139a63c"
    private const val NAME = "gemma-4-E2B-it.litertlm"
    private const val PART = "$NAME.part"
    private const val DOWNLOAD = "download"
    private const val MOBILE = "download_mobile"
    private const val SIZE_BYTES = 2_588_147_712L
    private const val NEEDED_BYTES = 3_200_000_000L
    private val checking = Mutex()

    sealed interface State {
        data object Missing : State
        /** [mobile]: allowed on mobile data too. */
        data class Downloading(val progress: Float?, val waiting: Boolean, val mobile: Boolean) : State
        data object Checking : State
        data class Failed(val reason: String) : State
        data object Installed : State
    }

    private fun dir(context: Context): File? = context.getExternalFilesDir("models")
    private fun prefs(context: Context) = context.getSharedPreferences("inkey_ai", Context.MODE_PRIVATE)
    private fun manager(context: Context) = context.getSystemService(DownloadManager::class.java)

    fun file(context: Context): File? = dir(context)?.let { File(it, NAME) }

    /** The file only gets its final name once its content was checked. */
    fun isInstalled(context: Context) = file(context)?.isFile == true

    fun state(context: Context): State {
        if (isInstalled(context)) return State.Installed
        val id = prefs(context).getLong(DOWNLOAD, -1)
        if (id < 0) return State.Missing
        manager(context).query(DownloadManager.Query().setFilterById(id)).use { c ->
            if (c == null || !c.moveToFirst()) return State.Missing
            fun long(column: String) = c.getLong(c.getColumnIndexOrThrow(column))
            val status = long(DownloadManager.COLUMN_STATUS).toInt()
            val total = long(DownloadManager.COLUMN_TOTAL_SIZE_BYTES)
            val progress = if (total > 0) long(DownloadManager.COLUMN_BYTES_DOWNLOADED_SO_FAR).toFloat() / total else null
            return when (status) {
                DownloadManager.STATUS_SUCCESSFUL -> State.Checking
                DownloadManager.STATUS_FAILED -> State.Failed("Download failed (${long(DownloadManager.COLUMN_REASON)})")
                else -> State.Downloading(progress, waiting = status != DownloadManager.STATUS_RUNNING, mobile = prefs(context).getBoolean(MOBILE, false))
            }
        }
    }

    /**
     * Starts the download, on mobile data too if [mobile], or returns why it can't. Android can't change
     * the network of a download that's already there, so an unfinished one starts again from zero.
     */
    fun download(context: Context, mobile: Boolean): String? {
        // It may have finished just before the tap.
        state(context).let { if (it == State.Checking || it == State.Installed) return null }
        if (mobile && mobileLimit(context) < SIZE_BYTES) return "This phone only downloads files this big over Wi-Fi"
        val dir = dir(context) ?: return "The phone's storage isn't available"
        delete(context)
        if (dir.usableSpace < NEEDED_BYTES) return "Not enough space: the model needs about 3 GB free"
        val request = DownloadManager.Request(Uri.parse(URL))
            .setTitle("Inkey's writing model")
            .setAllowedOverMetered(mobile)
            .setAllowedOverRoaming(false)
            .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE)
            .setDestinationInExternalFilesDir(context, "models", PART)
        val id = manager(context).enqueue(request)
        prefs(context).edit {
            putLong(DOWNLOAD, id)
            putBoolean(MOBILE, mobile)
        }
        return null
    }

    /** The biggest download Android lets through on mobile data: some phones set one. */
    private fun mobileLimit(context: Context) = minOf(
        DownloadManager.getMaxBytesOverMobile(context) ?: Long.MAX_VALUE,
        DownloadManager.getRecommendedMaxBytesOverMobile(context) ?: Long.MAX_VALUE,
    )

    /** Checks a finished download and installs it. Returns null when there's nothing wrong. */
    suspend fun finish(context: Context): String? = withContext(Dispatchers.IO) {
        checking.withLock {
            if (state(context) != State.Checking) return@withLock null
            val part = File(dir(context), PART)
            val digest = MessageDigest.getInstance("SHA-256")
            val intact = try {
                part.inputStream().use { input ->
                    val buffer = ByteArray(1 shl 20)
                    while (true) {
                        val n = input.read(buffer)
                        if (n < 0) break
                        digest.update(buffer, 0, n)
                        coroutineContext.ensureActive()
                    }
                }
                digest.digest().joinToString("") { "%02x".format(it) } == SHA256
            } catch (_: IOException) {
                false
            }
            // Deleted from the settings while it was being read.
            if (state(context) != State.Checking) return@withLock null
            val installed = intact && part.renameTo(File(dir(context), NAME))
            if (installed) forgetDownload(context) else delete(context)
            if (installed) null else "The downloaded file was damaged, try again"
        }
    }

    fun delete(context: Context) {
        LocalModel.of(context).releaseIfIdle()
        forgetDownload(context)
        dir(context)?.listFiles()?.forEach { it.delete() }
        LocalModel.cacheDir(context).deleteRecursively()
    }

    private fun forgetDownload(context: Context) {
        val id = prefs(context).getLong(DOWNLOAD, -1)
        if (id >= 0) manager(context).remove(id)
        prefs(context).edit {
            remove(DOWNLOAD)
            remove(MOBILE)
        }
    }
}

/**
 * Runs the downloaded model inside Inkey with LiteRT-LM, so Android doesn't mind which app is on
 * screen. It takes a lot of memory: how long it stays there is up to [memory], and it leaves anyway
 * when Android runs short. The keyboard and the settings share it, so it's never there twice.
 */
class LocalModel private constructor(private val context: Context) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val lock = Mutex()
    private var engine: Engine? = null
    private var usedAt = 0L
    private var release: Job? = null

    @Volatile private var cantGoOn = false

    val isInstalled get() = LocalModelFile.isInstalled(context)

    @Volatile var memory = MemoryMode.BALANCED

    /** Loads the model ahead of a likely request: it can take several seconds. */
    fun warmUp() {
        if (!isInstalled) return
        scope.launch { runCatching { lock.withLock { loaded() } }.onFailure { Log.e(TAG, "Couldn't load the model", it) } }
    }

    /** Loads the model if it's meant to stay loaded. */
    fun keepReady() {
        if (memory == MemoryMode.ALWAYS && engine == null && !isMemoryLow()) warmUp()
    }

    private fun isMemoryLow() = ActivityManager.MemoryInfo()
        .also { context.getSystemService(ActivityManager::class.java).getMemoryInfo(it) }.lowMemory

    /** Throws [CutShort] if the answer didn't fit and [whole] is needed. */
    suspend fun ask(prompt: String, maxTokens: Int, whole: Boolean): String = withContext(Dispatchers.IO) {
        lock.withLock {
            val config = ConversationConfig(
                samplerConfig = SamplerConfig(topK = 20, topP = 0.95, temperature = 0.4),
                maxOutputToken = maxTokens,
                thinkingConfig = ThinkingConfig(enableThinking = false),
            )
            val started = SystemClock.elapsedRealtime()
            loaded().createConversation(config).use { conversation ->
                val text = StringBuilder()
                var parts = 0
                var done = false
                try {
                    conversation.sendMessageStream(prompt).collect { part ->
                        part.contents.contents.forEach { if (it is Content.Text) text.append(it.text) }
                        parts++
                    }
                    done = true
                } finally {
                    // The person typed on: stop computing an answer nobody will see.
                    if (!done) runCatching { conversation.cancelProcess() }
                    usedAt = SystemClock.elapsedRealtime()
                    LocalUsage.add(context, usedAt - started)
                }
                // One part per token. The reason LiteRT-LM gives for the end is "stop" even at the limit.
                if (whole && parts >= maxTokens) throw CutShort()
                text.toString()
            }.also { if (memory == MemoryMode.SAVE) unload() }
        }
    }

    /** Whether [goOn] is worth a try: it needs parts of LiteRT-LM that not every graphics chip may support. */
    val canGoOn get() = isInstalled && !cantGoOn && prefs().getInt(GO_ON_TRIES, 0) < 2

    /** The next words of [textBefore], or null when they'd be a guess. See [Continuation]. */
    suspend fun goOn(textBefore: String, completions: List<String>): String? = withContext(Dispatchers.IO) {
        lock.withLock {
            val engine = loaded()
            val started = SystemClock.elapsedRealtime()
            // As for the graphics chip: until it worked once, count the tries that took the keyboard down.
            val tries = prefs().getInt(GO_ON_TRIES, 0)
            if (tries >= 0) prefs().edit(commit = true) { putInt(GO_ON_TRIES, tries + 1) }
            var works = false
            try {
                Continuation(engine).of(textBefore, completions).also { works = true }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                cantGoOn = true
                throw e
            } finally {
                if (tries >= 0) prefs().edit { putInt(GO_ON_TRIES, if (works) -1 else tries) }
                usedAt = SystemClock.elapsedRealtime()
                LocalUsage.add(context, usedAt - started)
                if (memory == MemoryMode.SAVE) unload()
            }
        }
    }

    private fun prefs() = context.getSharedPreferences("inkey_ai", Context.MODE_PRIVATE)

    /** Call with [lock] held. */
    private fun loaded(): Engine {
        usedAt = SystemClock.elapsedRealtime()
        scheduleRelease()
        engine?.let { return it }
        val path = LocalModelFile.file(context)?.takeIf { it.isFile }?.path ?: throw IOException("The model isn't installed")
        return load(path).also {
            engine = it
            usedAt = SystemClock.elapsedRealtime()
        }
    }

    /** On the graphics chip, or the processor where that fails. */
    private fun load(path: String): Engine {
        val prefs = prefs()
        // A driver problem can take the whole keyboard down: after two tries that never ended, don't insist.
        val unfinished = prefs.getInt(GPU_TRIES, 0)
        if (unfinished < 2) {
            prefs.edit(commit = true) { putInt(GPU_TRIES, unfinished + 1) }
            val gpu = runCatching { start(path, Backend.GPU()) }.onFailure { Log.w(TAG, "No GPU for the model", it) }.getOrNull()
            prefs.edit { remove(GPU_TRIES) }
            if (gpu != null) return gpu
        }
        return start(path, Backend.CPU())
    }

    private fun start(path: String, backend: Backend): Engine {
        val cache = cacheDir(context).apply { mkdirs() }
        val engine = Engine(EngineConfig(modelPath = path, backend = backend, maxNumTokens = CONTEXT_TOKENS, cacheDir = cache.path))
        try {
            engine.initialize()
        } catch (e: Exception) {
            runCatching { engine.close() }
            throw e
        }
        return engine
    }

    private fun scheduleRelease() {
        if (release?.isActive == true) return
        release = scope.launch {
            while (true) {
                delay(CHECK_MS)
                val idle = lock.withLock {
                    val unused = SystemClock.elapsedRealtime() - usedAt
                    val done = engine == null || unused > memory.idleMs || (unused > CHECK_MS && isMemoryLow())
                    done.also { if (it) unload() }
                }
                if (idle) break
            }
        }
    }

    private fun unload() {
        engine?.let { runCatching { it.close() } }
        engine = null
    }

    /** Frees the memory now, unless an answer is being written. */
    fun releaseIfIdle() {
        if (engine == null) return
        scope.launch {
            if (lock.tryLock()) try { unload() } finally { lock.unlock() }
        }
    }

    companion object {
        private const val TAG = "InkeyLocalModel"
        private const val CHECK_MS = 20_000L
        private const val GPU_TRIES = "gpu_tries"
        private const val GO_ON_TRIES = "go_on_tries"

        /** Prompt and answer together. The longest rewrite takes about 600 tokens each way. */
        private const val CONTEXT_TOKENS = 2048

        // Holds the application context, which lives as long as the process.
        @SuppressLint("StaticFieldLeak")
        @Volatile private var shared: LocalModel? = null

        fun of(context: Context): LocalModel = shared ?: synchronized(this) {
            shared ?: LocalModel(context.applicationContext ?: context).also { shared = it }
        }

        fun cacheDir(context: Context) = File(context.cacheDir, "local_model")
    }
}
