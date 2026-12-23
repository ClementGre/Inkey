package io.github.clementgre.inkey.ui

import android.view.inputmethod.EditorInfo
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.Assignment
import androidx.compose.material.icons.automirrored.outlined.ArrowForward
import androidx.compose.material.icons.automirrored.outlined.Backspace
import androidx.compose.material.icons.automirrored.outlined.KeyboardReturn
import androidx.compose.material.icons.automirrored.outlined.KeyboardTab
import androidx.compose.material.icons.automirrored.outlined.Redo
import androidx.compose.material.icons.automirrored.outlined.Send
import androidx.compose.material.icons.automirrored.outlined.Undo
import androidx.compose.material.icons.outlined.Keyboard
import androidx.compose.material.icons.outlined.ArrowUpward
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.ContentCut
import androidx.compose.material.icons.outlined.ContentPaste
import androidx.compose.material.icons.outlined.EmojiEmotions
import androidx.compose.material.icons.outlined.KeyboardCapslock
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.material.icons.outlined.Stop
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.SelectAll
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import io.github.clementgre.inkey.core.KeyIcon

/** The keyboard's palette: true black behind rounded graphite keys, one soft blue accent. */
object InkeyColors {
    val Background = Color(0xFF000000)
    val Letter = Color(0xFF1C1C1F)
    val LetterPressed = Color(0xFF2E2E33)
    val Control = Color(0xFF121214)
    val ControlPressed = Color(0xFF26262A)
    val Accent = Color(0xFF8AB4FF)
    val AccentKey = Color(0xFF233A66)
    val AccentKeyPressed = Color(0xFF2F4C85)
    val Text = Color(0xFFF2F2F5)
    val Hint = Color(0xFFA0A0A8)
    val HintMuted = Color(0xFF5E5E66)
    val Chip = Color(0xFF26262A)
    val ChipPressed = Color(0xFF4A4A54)
    val Recording = Color(0xFFFF5A5F)
}

fun KeyIcon.vector(): ImageVector = when (this) {
    KeyIcon.BACKSPACE -> Icons.AutoMirrored.Outlined.Backspace
    KeyIcon.ENTER -> Icons.AutoMirrored.Outlined.KeyboardReturn
    KeyIcon.SHIFT -> Icons.Outlined.ArrowUpward
    KeyIcon.CAPS_LOCK -> Icons.Outlined.KeyboardCapslock
    KeyIcon.MIC -> Icons.Outlined.Mic
    KeyIcon.STOP -> Icons.Outlined.Stop
    KeyIcon.CLIPBOARD -> Icons.AutoMirrored.Outlined.Assignment
    KeyIcon.ABC -> Icons.Outlined.Keyboard
    KeyIcon.EMOJI -> Icons.Outlined.EmojiEmotions
    KeyIcon.COPY -> Icons.Outlined.ContentCopy
    KeyIcon.CUT -> Icons.Outlined.ContentCut
    KeyIcon.PASTE -> Icons.Outlined.ContentPaste
    KeyIcon.SELECT_ALL -> Icons.Outlined.SelectAll
    KeyIcon.UNDO -> Icons.AutoMirrored.Outlined.Undo
    KeyIcon.REDO -> Icons.AutoMirrored.Outlined.Redo
    KeyIcon.SETTINGS -> Icons.Outlined.Settings
    KeyIcon.BITWARDEN -> Icons.Outlined.Shield
}

/** The enter key shows what it will do in this field: search, send, go, next or done. */
fun enterIcon(action: Int): ImageVector = when (action) {
    EditorInfo.IME_ACTION_SEARCH -> Icons.Outlined.Search
    EditorInfo.IME_ACTION_SEND -> Icons.AutoMirrored.Outlined.Send
    EditorInfo.IME_ACTION_GO -> Icons.AutoMirrored.Outlined.ArrowForward
    EditorInfo.IME_ACTION_NEXT -> Icons.AutoMirrored.Outlined.KeyboardTab
    EditorInfo.IME_ACTION_PREVIOUS -> Icons.AutoMirrored.Outlined.ArrowBack
    EditorInfo.IME_ACTION_DONE -> Icons.Outlined.Check
    else -> Icons.AutoMirrored.Outlined.KeyboardReturn
}
