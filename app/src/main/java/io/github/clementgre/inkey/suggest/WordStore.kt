package io.github.clementgre.inkey.suggest

import android.annotation.SuppressLint
import android.content.Context
import android.util.Log
import io.github.clementgre.inkey.core.NgramModel
import io.github.clementgre.inkey.core.WordPredictor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.DataInputStream
import java.io.File
import java.util.Locale

/** The word models and the learned words. The keyboard and the settings share it, so a change in one shows in the other. */
class WordStore private constructor(private val context: Context) {
    // One thread at a time: the predictor isn't thread-safe.
    private val worker = Dispatchers.Default.limitedParallelism(1)

    // Kept out of backups: it holds pieces of what was typed.
    private val file = File(context.noBackupFilesDir, "learned_words.tsv")

    private val predictor by lazy {
        val languages = if (Locale.getDefault().language == "en") listOf("en", "fr") else listOf("fr", "en")
        WordPredictor(languages.map { l -> DataInputStream(context.assets.open("words_$l.bin").buffered()).use(NgramModel::read) })
            .also { if (file.isFile) it.load(file.readText()) }
    }

    suspend fun <T> use(block: WordPredictor.() -> T): T = withContext(worker) { predictor.block() }

    /** Like [use], and saves what [block] changed. */
    suspend fun <T> edit(block: WordPredictor.() -> T): T = use { block().also { save() } }

    /** Everything that was learned, for a backup made by the person. */
    suspend fun export(): String = use { learned.save().also { save(it) } }

    /** Replaces everything that was learned with what [export] gave. Throws if it can't be written. */
    suspend fun import(text: String) = use {
        load(text)
        // Always: words just loaded don't count as changed.
        write(learned.save())
    }

    private fun WordPredictor.save() {
        if (learned.changed) save(learned.save())
    }

    private fun save(text: String) {
        runCatching { write(text) }.onFailure { Log.e("InkeyWords", "Couldn't save the learned words", it) }
    }

    private fun write(text: String) {
        val tmp = File(file.path + ".tmp")
        tmp.writeText(text)
        check(tmp.renameTo(file))
    }

    companion object {
        // Holds the application context.
        @SuppressLint("StaticFieldLeak")
        private var instance: WordStore? = null

        @Synchronized
        fun of(context: Context) = instance ?: WordStore(context.applicationContext).also { instance = it }
    }
}
