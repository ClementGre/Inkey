package io.github.clementgre.inkey.settings

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit
import io.github.clementgre.inkey.core.INKEY_6X4

data class KeyboardPrefs(
    val keyHeightDp: Int = DEFAULT_KEY_HEIGHT,
    val haptics: Boolean = true,
    val autoCapitalize: Boolean = true,
    val doubleSpacePeriod: Boolean = true,
    val clipboardChip: Boolean = true,
    /** BCP-47 tag passed to the speech recogniser. */
    val dictationLanguage: String = "fr-FR",
    val layoutId: String = INKEY_6X4.id,
) {
    companion object {
        const val DEFAULT_KEY_HEIGHT = 56
        const val MIN_KEY_HEIGHT = 40
        const val MAX_KEY_HEIGHT = 72
        val DICTATION_LANGUAGES = listOf("fr-FR" to "Français", "en-US" to "English")
    }
}

object Prefs {
    private const val FILE = "inkey"

    fun of(context: Context): SharedPreferences = context.getSharedPreferences(FILE, Context.MODE_PRIVATE)

    fun load(context: Context): KeyboardPrefs {
        val p = of(context)
        val d = KeyboardPrefs()
        return KeyboardPrefs(
            keyHeightDp = p.getInt("keyHeightDp", d.keyHeightDp),
            haptics = p.getBoolean("haptics", d.haptics),
            autoCapitalize = p.getBoolean("autoCapitalize", d.autoCapitalize),
            doubleSpacePeriod = p.getBoolean("doubleSpacePeriod", d.doubleSpacePeriod),
            clipboardChip = p.getBoolean("clipboardChip", d.clipboardChip),
            dictationLanguage = p.getString("dictationLanguage", d.dictationLanguage) ?: d.dictationLanguage,
            layoutId = p.getString("layoutId", d.layoutId) ?: d.layoutId,
        )
    }

    fun save(context: Context, prefs: KeyboardPrefs) {
        of(context).edit {
            putInt("keyHeightDp", prefs.keyHeightDp)
            putBoolean("haptics", prefs.haptics)
            putBoolean("autoCapitalize", prefs.autoCapitalize)
            putBoolean("doubleSpacePeriod", prefs.doubleSpacePeriod)
            putBoolean("clipboardChip", prefs.clipboardChip)
            putString("dictationLanguage", prefs.dictationLanguage)
            putString("layoutId", prefs.layoutId)
        }
    }
}
