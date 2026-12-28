package io.github.clementgre.inkey.ime

import android.view.View
import android.view.inputmethod.EditorInfo
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import io.github.clementgre.inkey.core.ClipSnippets
import io.github.clementgre.inkey.core.INKEY_CENTRE
import io.github.clementgre.inkey.core.Layout
import io.github.clementgre.inkey.core.PageKind
import io.github.clementgre.inkey.core.Rewrite
import io.github.clementgre.inkey.core.ShiftState
import io.github.clementgre.inkey.core.ShortcutCompletions
import io.github.clementgre.inkey.relay.RelayAlias
import io.github.clementgre.inkey.settings.KeyboardPrefs

/** What fills the key area: the keys of the current page, or a panel. */
enum class Panel { KEYS, EMOJI_ALL, CLIPBOARD }

/** Something copied recently, offered as a "paste" chip. */
data class ClipChip(
    val text: String,
    val sensitive: Boolean,
    val copiedAt: Long,
    val snippets: List<ClipSnippets.Snippet>,
)

/** One Bitwarden (or other autofill service) suggestion, already inflated by the system. */
data class InlineChip(val view: View, val pinned: Boolean)

sealed interface DictationStatus {
    data object Idle : DictationStatus
    data class Listening(val level: Float) : DictationStatus
    data object Transcribing : DictationStatus
    data class Error(val message: String) : DictationStatus
}

/** The Relay bar: open while the person searches or picks an alias; typed letters go to [query]. */
data class RelayBar(
    val query: String = "",
    /** Site guessed from the app in front, used to rank aliases and label new ones. */
    val site: String? = null,
    val aliases: List<RelayAlias> = emptyList(),
    val busy: Boolean = false,
    val message: String? = null,
)

/** Everything the keyboard UI draws. Written by the service, read by Compose. */
class KeyboardState {
    var layout: Layout by mutableStateOf(INKEY_CENTRE)
    var page by mutableStateOf(PageKind.MAIN)
    var shift by mutableStateOf(ShiftState.OFF)
    var panel by mutableStateOf(Panel.KEYS)
    var prefs by mutableStateOf(KeyboardPrefs())

    /** Height of the navigation buttons drawn over the keyboard's bottom edge, in px (0 if none). */
    var navInsetPx by mutableIntStateOf(0)

    /** The editor's action (EditorInfo.IME_ACTION_*), or IME_ACTION_NONE when enter types a new line. */
    var enterAction by mutableIntStateOf(EditorInfo.IME_ACTION_NONE)
    var isPasswordField by mutableStateOf(false)

    var clip by mutableStateOf<ClipChip?>(null)
    var clipHistory by mutableStateOf<List<ClipItem>>(emptyList())
    var inline by mutableStateOf<List<InlineChip>>(emptyList())
    var dictation by mutableStateOf<DictationStatus>(DictationStatus.Idle)
    var relay by mutableStateOf<RelayBar?>(null)

    /** A short message shown in the strip, e.g. after switching the dictation language. */
    /** The rewrites that make sense for the selected text. */
    var rewrites by mutableStateOf<List<Rewrite>>(Rewrite.entries)
    var notice by mutableStateOf<String?>(null)

    /** Recently typed emoji, newest first, shown in the strip on the emoji page. */
    var recentEmoji by mutableStateOf<List<String>>(emptyList())

    /** Skin-tone choices offered in the strip after a long-press on a hand emoji. */
    var skinTones by mutableStateOf<List<String>?>(null)

    /** Text is selected in a field where it can be rewritten; [rewriting] while Gemini Nano works on it. */
    var selected by mutableStateOf(false)
    var rewriting by mutableStateOf(false)

    /** After Gemini Nano cleaned up a dictation or rewrote a selection: tapping "Original" puts the raw text back. */
    var cleanup by mutableStateOf<Cleanup?>(null)

    /** The next words, or ways to finish the one being typed, best first. */
    var suggestions by mutableStateOf<List<String>>(emptyList())
    /** The letters of the current word typed so far, for the suggestions' capitals. */
    var typed by mutableStateOf("")

    /** Emoji for the word just typed. */
    var emojiSuggestions by mutableStateOf<List<String>>(emptyList())

    /** A saved text whose shortcut or beginning was just typed, and the result of a sum ending with "=". */
    var completion by mutableStateOf<ShortcutCompletions.Completion?>(null)
    var mathAnswer by mutableStateOf<String?>(null)

    /** The word just removed from suggestions, for a moment, to undo it. */
    var forgotten by mutableStateOf<String?>(null)

    /** The next few words, from the exact character before the cursor. */
    var ending by mutableStateOf<String?>(null)

    /** Once typing starts, the paste chip leaves its place to the suggestions. */
    var typedSinceClip by mutableStateOf(false)
}

/** Text that Gemini Nano replaced; [undoMs] is how long the undo stays offered. */
data class Cleanup(val original: String, val cleaned: String, val at: Long, val undoMs: Long = 5000)
