package io.github.clementgre.inkey.ime

import android.view.View
import android.view.inputmethod.EditorInfo
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import io.github.clementgre.inkey.core.ClipSnippets
import io.github.clementgre.inkey.core.INKEY_6X4
import io.github.clementgre.inkey.core.Layout
import io.github.clementgre.inkey.core.ShiftState
import io.github.clementgre.inkey.settings.KeyboardPrefs

enum class Panel { KEYS, TOOLS, EMOJI }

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
    data class Listening(val partial: String, val level: Float) : DictationStatus
    data class Error(val message: String) : DictationStatus
}

/** Everything the keyboard UI draws. Written by the service, read by Compose. */
class KeyboardState {
    var layout: Layout by mutableStateOf(INKEY_6X4)
    var numeric by mutableStateOf(false)
    var shift by mutableStateOf(ShiftState.OFF)
    var panel by mutableStateOf(Panel.KEYS)
    var prefs by mutableStateOf(KeyboardPrefs())

    /** The editor's action (EditorInfo.IME_ACTION_*), or IME_ACTION_NONE when enter types a new line. */
    var enterAction by mutableStateOf(EditorInfo.IME_ACTION_NONE)
    var isPasswordField by mutableStateOf(false)

    var clip by mutableStateOf<ClipChip?>(null)
    var inline by mutableStateOf<List<InlineChip>>(emptyList())
    var dictation by mutableStateOf<DictationStatus>(DictationStatus.Idle)

    /** A short message shown in the strip, e.g. after switching the dictation language. */
    var notice by mutableStateOf<String?>(null)
}
