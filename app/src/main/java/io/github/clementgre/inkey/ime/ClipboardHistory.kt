package io.github.clementgre.inkey.ime

import android.content.Context
import androidx.core.content.edit
import org.json.JSONArray
import org.json.JSONObject

data class ClipItem(val text: String, val pinned: Boolean, val at: Long)

/**
 * The last copied texts, newest first, kept on the phone only. Passwords and other items marked
 * sensitive are never stored. Pinned items stay when the history is cleared or overflows.
 */
class ClipboardHistory(context: Context) {
    private val prefs = context.getSharedPreferences("inkey_clipboard", Context.MODE_PRIVATE)

    var items: List<ClipItem> = load()
        private set

    fun add(text: String) {
        if (text.isBlank()) return
        val existing = items.firstOrNull { it.text == text }
        val rest = items.filter { it.text != text }
        val item = ClipItem(text, existing?.pinned ?: false, System.currentTimeMillis())
        val unpinned = rest.filter { !it.pinned }.take(MAX - 1)
        items = (listOf(item) + rest.filter { it.pinned } + unpinned).sortedByDescending { it.at }
        save()
    }

    fun togglePin(item: ClipItem) {
        items = items.map { if (it.text == item.text) it.copy(pinned = !it.pinned) else it }
        save()
    }

    fun remove(item: ClipItem) {
        items = items.filter { it.text != item.text }
        save()
    }

    fun clearUnpinned() {
        items = items.filter { it.pinned }
        save()
    }

    private fun load(): List<ClipItem> = runCatching {
        val arr = JSONArray(prefs.getString(KEY, "[]"))
        (0 until arr.length()).map {
            val o = arr.getJSONObject(it)
            ClipItem(o.getString("t"), o.optBoolean("p"), o.optLong("a"))
        }
    }.getOrDefault(emptyList())

    private fun save() {
        val arr = JSONArray(items.map { JSONObject().put("t", it.text).put("p", it.pinned).put("a", it.at) })
        prefs.edit { putString(KEY, arr.toString()) }
    }

    private companion object {
        const val KEY = "items"
        const val MAX = 30
    }
}
