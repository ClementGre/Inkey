package io.github.clementgre.inkey.settings

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit
import io.github.clementgre.inkey.ai.MemoryMode
import io.github.clementgre.inkey.core.INKEY_CENTRE
import io.github.clementgre.inkey.core.layoutById
import org.json.JSONArray
import org.json.JSONObject

enum class VoiceEngine(val id: String, val label: String) {
    ANDROID("android", "Android (instant)"),
    PARAKEET("parakeet", "Parakeet (on-device model)"),
    ;

    companion object {
        fun of(id: String?) = entries.firstOrNull { it.id == id } ?: ANDROID
    }
}

/** A saved text. With [replace], typing the trigger then space becomes the text; the strip offers it either way. */
data class Shortcut(val trigger: String, val expansion: String, val replace: Boolean = true)

data class KeyboardPrefs(
    val keyHeightDp: Int = DEFAULT_KEY_HEIGHT,
    val haptics: Boolean = true,
    val autoCapitalize: Boolean = true,
    val doubleSpacePeriod: Boolean = true,
    val clipboardChip: Boolean = true,
    /** BCP-47 tag passed to Android's speech recogniser. */
    val dictationLanguage: String = "fr-FR",
    val layoutId: String = INKEY_CENTRE.id,
    /** Big white letters on the swipes, nothing else on the letter keys: easier to learn, and to read with low vision. */
    val learnMode: Boolean = false,
    /** Detect the space taken by the navigation buttons; otherwise use [bottomPaddingDp]. */
    val bottomPaddingAuto: Boolean = true,
    /** Manual bottom padding. -1 means three quarters of a row. */
    val bottomPaddingDp: Int = -1,
    val shortcuts: List<Shortcut> = emptyList(),
    val voiceEngine: VoiceEngine = VoiceEngine.ANDROID,
    val firefoxBridge: Boolean = false,
    /** How long a key is held before its long-press action, for every key. */
    val longPressMs: Int = 200,
    /** How far a finger must move before a touch counts as a swipe. */
    val minSwipeDp: Int = 16,
    /** French typography: no-break spaces before : ; ! ? */
    val frenchSpacing: Boolean = false,
    /** Write the numbers, times and dates of dictations in digits. */
    val dictationDigits: Boolean = true,
    /** Clean up dictations with a language model. */
    val nanoCleanup: Boolean = false,
    /** Next words in the strip, from the bundled word models. */
    val wordSuggestions: Boolean = true,
    /** Remember which words the person types, on the phone. */
    val learnWords: Boolean = true,
    /** Emoji in the strip for the word just typed. */
    val emojiSuggestions: Boolean = true,
    /** Sentence endings from a language model. */
    val sentenceEndings: Boolean = false,
    /** Rewrite buttons in the strip when text is selected. */
    val rewriteButtons: Boolean = true,
    /** Sentence endings may use the online model: it then gets the text around the cursor at each pause. */
    val cloudEndings: Boolean = true,
    /** How long the phone's model stays loaded, a [MemoryMode] id. Null until chosen: it then depends on the phone. */
    val memoryMode: String? = null,
) {
    /** The manual padding, resolving the "¾ of a row" default. */
    val manualBottomPaddingDp: Int get() = if (bottomPaddingDp < 0) keyHeightDp * 3 / 4 else bottomPaddingDp

    val shortcutMap: Map<String, String> get() = shortcuts.filter { it.replace && it.trigger.isNotBlank() }.associate { it.trigger to it.expansion }

    /** The same settings with every value within what the settings page allows. */
    fun withinLimits() = copy(
        keyHeightDp = keyHeightDp.coerceIn(MIN_KEY_HEIGHT, MAX_KEY_HEIGHT),
        bottomPaddingDp = bottomPaddingDp.coerceIn(-1, MAX_BOTTOM_PADDING),
        longPressMs = longPressMs.coerceIn(LONG_PRESS_RANGE),
        minSwipeDp = minSwipeDp.coerceIn(MIN_SWIPE_RANGE),
        layoutId = layoutById(layoutId).id,
    )

    companion object {
        const val DEFAULT_KEY_HEIGHT = 56
        const val MIN_KEY_HEIGHT = 40
        const val MAX_KEY_HEIGHT = 72
        const val MAX_BOTTOM_PADDING = 120
        val LONG_PRESS_RANGE = 100..600
        val MIN_SWIPE_RANGE = 6..40
        val DICTATION_LANGUAGES = listOf("fr-FR" to "Français", "en-US" to "English")
    }
}

fun KeyboardPrefs.memory(context: Context): MemoryMode = MemoryMode.of(memoryMode) ?: MemoryMode.default(context)

object Prefs {
    private const val FILE = "inkey"

    fun of(context: Context): SharedPreferences = context.getSharedPreferences(FILE, Context.MODE_PRIVATE)

    fun load(context: Context): KeyboardPrefs = read(of(context).all)

    /** Reads saved [values], falling back to the default for any that is missing or of the wrong type. */
    fun read(values: Map<String, *>): KeyboardPrefs {
        val p = Values(values)
        val d = KeyboardPrefs()
        return KeyboardPrefs(
            keyHeightDp = p.getInt("keyHeightDp", d.keyHeightDp),
            haptics = p.getBoolean("haptics", d.haptics),
            autoCapitalize = p.getBoolean("autoCapitalize", d.autoCapitalize),
            doubleSpacePeriod = p.getBoolean("doubleSpacePeriod", d.doubleSpacePeriod),
            clipboardChip = p.getBoolean("clipboardChip", d.clipboardChip),
            dictationLanguage = p.getString("dictationLanguage", d.dictationLanguage) ?: d.dictationLanguage,
            // A layout that no longer exists (Inkey 6×4, Familiar) falls back to Inkey Centre.
            layoutId = layoutById(p.getString("layoutId", d.layoutId)).id,
            learnMode = p.getBoolean("learnMode", d.learnMode),
            bottomPaddingAuto = p.getBoolean("bottomPaddingAuto", d.bottomPaddingAuto),
            bottomPaddingDp = p.getInt("bottomPaddingDp", d.bottomPaddingDp),
            shortcuts = parseShortcuts(p.getString("shortcuts", null)),
            voiceEngine = VoiceEngine.of(p.getString("voiceEngine", null)),
            firefoxBridge = p.getBoolean("firefoxBridge", d.firefoxBridge),
            longPressMs = p.getInt("longPressMs", d.longPressMs),
            minSwipeDp = p.getInt("minSwipeDp", d.minSwipeDp),
            frenchSpacing = p.getBoolean("frenchSpacing", d.frenchSpacing),
            dictationDigits = p.getBoolean("dictationDigits", d.dictationDigits),
            nanoCleanup = p.getBoolean("nanoCleanup", d.nanoCleanup),
            wordSuggestions = p.getBoolean("wordSuggestions", d.wordSuggestions),
            learnWords = p.getBoolean("learnWords", d.learnWords),
            emojiSuggestions = p.getBoolean("emojiSuggestions", d.emojiSuggestions),
            sentenceEndings = p.getBoolean("sentenceEndings", d.sentenceEndings),
            rewriteButtons = p.getBoolean("rewriteButtons", d.rewriteButtons),
            cloudEndings = p.getBoolean("cloudEndings", d.cloudEndings),
            memoryMode = p.getString("memoryMode", null),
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
            putBoolean("learnMode", prefs.learnMode)
            putBoolean("bottomPaddingAuto", prefs.bottomPaddingAuto)
            putInt("bottomPaddingDp", prefs.bottomPaddingDp)
            putString("shortcuts", JSONArray(prefs.shortcuts.map { JSONObject().put("t", it.trigger).put("e", it.expansion).put("r", it.replace) }).toString())
            putString("voiceEngine", prefs.voiceEngine.id)
            putBoolean("firefoxBridge", prefs.firefoxBridge)
            putInt("longPressMs", prefs.longPressMs)
            putInt("minSwipeDp", prefs.minSwipeDp)
            putBoolean("frenchSpacing", prefs.frenchSpacing)
            putBoolean("dictationDigits", prefs.dictationDigits)
            putBoolean("nanoCleanup", prefs.nanoCleanup)
            putBoolean("wordSuggestions", prefs.wordSuggestions)
            putBoolean("learnWords", prefs.learnWords)
            putBoolean("emojiSuggestions", prefs.emojiSuggestions)
            putBoolean("sentenceEndings", prefs.sentenceEndings)
            putBoolean("rewriteButtons", prefs.rewriteButtons)
            putBoolean("cloudEndings", prefs.cloudEndings)
            putString("memoryMode", prefs.memoryMode)
        }
    }

    /** Reads like [SharedPreferences], but a value of the wrong type counts as missing instead of crashing. */
    private class Values(private val map: Map<String, *>) {
        fun getInt(key: String, default: Int) = map[key] as? Int ?: default
        fun getBoolean(key: String, default: Boolean) = map[key] as? Boolean ?: default
        fun getString(key: String, default: String?) = map[key] as? String ?: default
    }

    private fun parseShortcuts(json: String?): List<Shortcut> {
        if (json == null) return emptyList()
        return runCatching {
            val arr = JSONArray(json)
            (0 until arr.length()).map { arr.getJSONObject(it).let { o -> Shortcut(o.getString("t"), o.getString("e"), o.optBoolean("r", true)) } }
        }.getOrDefault(emptyList())
    }
}
