package io.github.clementgre.inkey.settings

import android.content.Context
import android.net.Uri
import io.github.clementgre.inkey.BuildConfig
import io.github.clementgre.inkey.core.LearnedWords
import io.github.clementgre.inkey.suggest.WordStore
import org.json.JSONException
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.time.LocalDate

/**
 * The person's settings, text shortcuts and learned words, as one JSON file.
 * API keys, the Firefox pairing code and the clipboard history live elsewhere and never get in.
 */
class Backup(
    val savedOn: LocalDate,
    /** The saved settings by name, as [Prefs] stores them. Shortcuts are one of them. */
    val settings: Map<String, Any>,
    /** What [WordStore] exported. Its format is its own business: it reads the older ones too. */
    val learnedWords: String,
) {
    /** Settings the file doesn't have, because an older Inkey wrote it, stay as in [current]. */
    fun prefs(current: Map<String, *>): KeyboardPrefs = Prefs.read(current + settings).withinLimits()

    /** What the file holds, for the person to check before restoring it. */
    fun contents(): String {
        val shortcuts = Prefs.read(settings).shortcuts.size
        val words = LearnedWords().apply { load(learnedWords) }.size
        return "your settings, ${count(shortcuts, "text shortcut")} and ${count(words, "learned word")}"
    }

    fun toJson(appVersion: String): String = JSONObject()
        .put("app", APP)
        .put("format", FORMAT)
        .put("version", appVersion)
        .put("savedOn", savedOn.toString())
        .put("settings", JSONObject(settings))
        .put("learnedWords", learnedWords)
        .toString(2)

    /** A file that can't be restored, with a [message] for the person. */
    class Unreadable(message: String) : IOException(message)

    companion object {
        private const val APP = "inkey"
        private const val FORMAT = 1
        private const val MAX_BYTES = 20_000_000

        private fun count(n: Int, what: String) = "$n $what${if (n == 1) "" else "s"}"

        fun parse(json: String): Backup {
            val o = try {
                JSONObject(json)
            } catch (_: JSONException) {
                throw Unreadable("This isn't an Inkey backup.")
            }
            val settings = o.optJSONObject("settings")
            if (o.optString("app") != APP || settings == null) throw Unreadable("This isn't an Inkey backup.")
            if (o.optInt("format") > FORMAT) throw Unreadable("This backup comes from a newer Inkey. Update Inkey first.")
            return Backup(
                savedOn = runCatching { LocalDate.parse(o.optString("savedOn")) }.getOrElse { throw Unreadable("This backup is damaged.") },
                settings = settings.keys().asSequence().associateWith { settings.get(it) },
                learnedWords = o.optString("learnedWords"),
            )
        }

        suspend fun of(context: Context) = Backup(
            savedOn = LocalDate.now(),
            settings = Prefs.of(context).all.mapNotNull { (k, v) -> v?.let { k to it } }.toMap(),
            learnedWords = WordStore.of(context).export(),
        )

        suspend fun write(context: Context, to: Uri) {
            val json = of(context).toJson(BuildConfig.VERSION_NAME)
            val out = context.contentResolver.openOutputStream(to, "wt") ?: throw IOException("No file to write to")
            out.use { it.write(json.toByteArray()) }
        }

        fun read(context: Context, from: Uri): Backup {
            val input = context.contentResolver.openInputStream(from) ?: throw IOException("No file to read")
            return parse(input.use(::readAtMost))
        }

        /** Any file can be picked: a film shouldn't fill the memory. */
        private fun readAtMost(input: InputStream): String {
            val out = ByteArrayOutputStream()
            val buffer = ByteArray(64 * 1024)
            while (true) {
                val n = input.read(buffer)
                if (n < 0) return out.toString("UTF-8")
                out.write(buffer, 0, n)
                if (out.size() > MAX_BYTES) throw Unreadable("This isn't an Inkey backup.")
            }
        }

        /** Replaces the learned words, and returns the settings to put in place. */
        suspend fun restore(context: Context, backup: Backup): KeyboardPrefs {
            WordStore.of(context).import(backup.learnedWords)
            return backup.prefs(Prefs.of(context).all)
        }
    }
}
