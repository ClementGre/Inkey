package io.github.clementgre.inkey.ui

import android.view.ViewGroup
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.AlternateEmail
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Calculate
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.ShortText
import androidx.compose.material.icons.outlined.ContentPaste
import androidx.compose.material.icons.outlined.Email
import androidx.compose.material.icons.outlined.Keyboard
import androidx.compose.material.icons.outlined.Link
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Phone
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.Sms
import androidx.compose.material.icons.outlined.Stop
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import io.github.clementgre.inkey.core.ClipSnippets
import io.github.clementgre.inkey.ime.ClipChip
import io.github.clementgre.inkey.ime.DictationStatus
import io.github.clementgre.inkey.ime.KeyboardState
import io.github.clementgre.inkey.ime.InkeyImeService
import io.github.clementgre.inkey.ime.Panel
import io.github.clementgre.inkey.core.Rewrite
import io.github.clementgre.inkey.core.ShortcutCompletions
import io.github.clementgre.inkey.core.matchCase
import io.github.clementgre.inkey.core.PageKind
import androidx.compose.material.icons.automirrored.outlined.Undo
import io.github.clementgre.inkey.settings.KeyboardPrefs
import io.github.clementgre.inkey.settings.VoiceEngine
import kotlinx.coroutines.delay

internal val STRIP_HEIGHT = 44.dp

/** The bar above the keys: paste, Bitwarden, dictation status, notices. */
@Composable
fun Strip(state: KeyboardState, service: InkeyImeService) {
    // Chips expire on their own: a stale "paste" is noise.
    state.clip?.let { clip ->
        LaunchedEffect(clip) {
            delay((InkeyImeService.CLIP_CHIP_MS - (System.currentTimeMillis() - clip.copiedAt)).coerceAtLeast(0))
            if (state.clip == clip) state.clip = null
        }
    }
    state.notice?.let { notice ->
        LaunchedEffect(notice) {
            delay(1800)
            if (state.notice == notice) state.notice = null
        }
    }

    Row(
        Modifier.fillMaxWidth().height(STRIP_HEIGHT).padding(horizontal = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        when (val d = state.dictation) {
            is DictationStatus.Listening -> DictationBar(d.level, null, state, service)
            DictationStatus.Transcribing -> DictationBar(0f, "Transcribing…", state, service)
            is DictationStatus.Error -> {
                Chip(icon = null, text = d.message, modifier = Modifier.weight(1f)) { service.cancelDictation() }
            }
            DictationStatus.Idle -> {
                if (state.selected && state.notice == null) {
                    Rewrites(state.rewriting, service::rewriteSelection, service::cancelRewrite) {
                        // Pasting over a selection is common too.
                        state.clip?.let { ClipChips(it, service) }
                    }
                } else if (hasChips(state)) Row(
                    Modifier.weight(1f).horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    state.notice?.let { Chip(icon = null, text = it) {} }
                    state.cleanup?.let { c ->
                        LaunchedEffect(c) {
                            delay(c.undoMs)
                            if (state.cleanup == c) state.cleanup = null
                        }
                        Chip(Icons.AutoMirrored.Outlined.Undo, "Original") { service.restoreOriginal() }
                    }
                    state.forgotten?.let { word ->
                        LaunchedEffect(word) {
                            delay(4000)
                            if (state.forgotten == word) state.forgotten = null
                        }
                        Chip(Icons.AutoMirrored.Outlined.Undo, "“$word” won't be suggested again") { service.undoForget(word) }
                    }
                    val emojis = state.skinTones ?: if (state.page == PageKind.EMOJI) state.recentEmoji else emptyList()
                    emojis.forEach { e ->
                        Box(
                            Modifier.size(38.dp).clip(CircleShape).clickable { service.typeEmoji(e) },
                            contentAlignment = Alignment.Center,
                        ) { Text(e, fontSize = 22.sp) }
                    }
                    state.clip?.takeIf { showsClip(state) }?.let { ClipChips(it, service) }
                    state.inline.forEach { chip ->
                        key(chip.view) {
                            AndroidView(
                                factory = { chip.view.also { (it.parent as? ViewGroup)?.removeView(it) } },
                                modifier = Modifier.height(InkeyImeService.CHIP_HEIGHT_DP.dp),
                            )
                        }
                    }
                    if (state.isPasswordField && state.inline.isEmpty()) {
                        Chip(Icons.Outlined.Lock, "Open Bitwarden") { service.openBitwarden() }
                    }
                } else {
                    Words(state, service.pickHandler)
                }
                // Always one tap away: clipboard history, Relay aliases, Bitwarden.
                if (state.panel != Panel.KEYS) {
                    StripIcon(Icons.Outlined.Keyboard, "Keyboard", active = true) { state.panel = Panel.KEYS }
                }
                if (state.page == PageKind.EMOJI || state.panel == Panel.EMOJI_ALL) {
                    StripIcon(Icons.Outlined.Settings, "Settings") { service.openSettings() }
                }
                StripIcon(Icons.Outlined.ContentPaste, "Clipboard history", active = state.panel == Panel.CLIPBOARD) {
                    state.panel = if (state.panel == Panel.CLIPBOARD) Panel.KEYS else Panel.CLIPBOARD
                }
                StripIcon(Icons.Outlined.AlternateEmail, "Firefox Relay") { service.toggleRelay() }
                StripIcon(Icons.Outlined.Shield, "Bitwarden") { service.openBitwarden() }
            }
        }
    }
}

/** Ways to rewrite the selected text; [after] follows them. */
@Composable
internal fun RowScope.Rewrites(busy: Boolean, onRewrite: (Rewrite) -> Unit, onCancel: () -> Unit, after: @Composable () -> Unit) {
    Row(
        Modifier.weight(1f).horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (busy) {
            Chip(Icons.Outlined.AutoAwesome, "Rewriting… tap to cancel", onClick = onCancel)
        } else {
            Rewrite.entries.forEachIndexed { i, r -> Chip(if (i == 0) Icons.Outlined.AutoAwesome else null, r.label) { onRewrite(r) } }
            after()
        }
    }
}

private fun hasSuggestions(state: KeyboardState) = state.suggestions.isNotEmpty() || state.emojiSuggestions.isNotEmpty() ||
    state.completion != null || state.mathAnswer != null || state.ending != null

/** The clipboard waits for typing to start, then leaves its place to the suggestions. */
private fun showsClip(state: KeyboardState) = state.clip != null && !(state.typedSinceClip && hasSuggestions(state))

/** Whether something more pressing than suggestions fills the strip. */
private fun hasChips(state: KeyboardState) = state.notice != null || state.cleanup != null || state.forgotten != null || state.skinTones != null ||
    (state.page == PageKind.EMOJI && state.recentEmoji.isNotEmpty()) || showsClip(state) || state.inline.isNotEmpty() || state.isPasswordField

/** What the suggestions do when touched. */
interface SuggestionHandler {
    fun onWord(word: String)
    fun onForget(word: String)
    fun onPhrase(text: String)
    fun onCompletion(completion: ShortcutCompletions.Completion)
    fun onEmoji(emoji: String)
}

/**
 * Three words side by side, with emoji after them. A saved text, a sum or a sentence ending is
 * likelier to be wanted, so it goes first and the words slide to its right.
 */
@Composable
internal fun RowScope.Words(state: KeyboardState, handler: SuggestionHandler) {
    val shown = state.suggestions.map { it to matchCase(it, state.typed, state.shift) }
    if (state.completion != null || state.mathAnswer != null || state.ending != null) {
        Row(
            Modifier.weight(1f).horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            state.completion?.let { c -> Chip(Icons.Outlined.ShortText, c.text.replace(Regex("\\s+"), " "), Modifier.widthIn(max = 230.dp)) { handler.onCompletion(c) } }
            state.mathAnswer?.let { a -> Chip(Icons.Outlined.Calculate, a) { handler.onPhrase(a) } }
            state.ending?.let { e -> Chip(Icons.Outlined.AutoAwesome, e.trim(), Modifier.widthIn(max = 230.dp)) { handler.onPhrase(e) } }
            state.emojiSuggestions.forEach { EmojiSuggestion(it, handler) }
            shown.forEach { (word, text) -> Chip(null, text) { handler.onWord(word) } }
        }
        return
    }
    Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
        shown.forEachIndexed { i, (word, text) ->
            if (i > 0) Box(Modifier.size(width = 1.dp, height = 18.dp).background(InkeyColors.Chip))
            Box(
                Modifier.weight(1f).height(40.dp).clip(RoundedCornerShape(12.dp))
                    .combinedClickable(onLongClickLabel = "Never suggest", onLongClick = { handler.onForget(word) }) { handler.onWord(word) }
                    .padding(horizontal = 4.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(text, color = InkeyColors.Text, fontSize = 16.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        // Next to three words there's room for one emoji.
        state.emojiSuggestions.take(if (shown.size < 3) 2 else 1).forEach { EmojiSuggestion(it, handler) }
    }
}

@Composable
private fun EmojiSuggestion(emoji: String, handler: SuggestionHandler) {
    Box(Modifier.size(38.dp).clip(CircleShape).clickable { handler.onEmoji(emoji) }, contentAlignment = Alignment.Center) {
        Text(emoji, fontSize = 21.sp)
    }
}

@Composable
private fun ClipChips(clip: ClipChip, service: InkeyImeService) {
    val preview = if (clip.sensitive) "••••••••" else clip.text.replace(Regex("\\s+"), " ").trim()
    Row(
        Modifier.height(InkeyImeService.CHIP_HEIGHT_DP.dp).clip(RoundedCornerShape(18.dp)).background(InkeyColors.Chip),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(
            Modifier.fillMaxHeight().clickable { service.pasteClip(clip.text) }.padding(start = 12.dp, end = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(Icons.Outlined.ContentPaste, null, tint = InkeyColors.Accent, modifier = Modifier.size(16.dp))
            Text(
                preview,
                color = InkeyColors.Text,
                fontSize = 14.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(start = 6.dp).widthIn(max = 180.dp),
            )
        }
        Box(
            Modifier.fillMaxHeight().clickable { service.dismissClip() }.padding(start = 2.dp, end = 10.dp),
            contentAlignment = Alignment.Center,
        ) {
            Icon(Icons.Outlined.Close, "Dismiss", tint = InkeyColors.Hint, modifier = Modifier.size(14.dp))
        }
    }
    clip.snippets.forEach { s ->
        val icon = when (s.kind) {
            ClipSnippets.Kind.CODE -> Icons.Outlined.Sms
            ClipSnippets.Kind.URL -> Icons.Outlined.Link
            ClipSnippets.Kind.EMAIL -> Icons.Outlined.Email
            ClipSnippets.Kind.PHONE -> Icons.Outlined.Phone
        }
        Chip(icon, s.text) { service.pasteClip(s.text) }
    }
}

@Composable
private fun RowScope.DictationBar(level: Float, status: String?, state: KeyboardState, service: InkeyImeService) {
    val pulse by rememberInfiniteTransition(label = "pulse").animateFloat(
        initialValue = 0.85f,
        targetValue = 1.15f,
        animationSpec = infiniteRepeatable(tween(700), RepeatMode.Reverse),
        label = "pulse",
    )
    val language = if (state.prefs.voiceEngine == VoiceEngine.PARAKEET) {
        "Parakeet"
    } else {
        KeyboardPrefs.DICTATION_LANGUAGES.firstOrNull { it.first == state.prefs.dictationLanguage }?.second.orEmpty()
    }
    Box(
        Modifier
            .padding(start = 8.dp, end = 10.dp)
            .size(12.dp)
            .scale(if (status != null) 1f else pulse * (0.8f + 0.6f * level))
            .clip(CircleShape)
            .background(if (status != null) InkeyColors.Accent else InkeyColors.Recording),
    )
    Text(
        // Live words go straight into the text field; the strip shows the state.
        text = status ?: "Listening… ($language) · any key stops",
        color = InkeyColors.Hint,
        fontSize = 14.sp,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier.weight(1f),
    )
    StripIcon(Icons.Outlined.Close, "Cancel") { service.cancelDictation() }
    StripIcon(Icons.Outlined.Stop, "Stop", tint = InkeyColors.Recording) { service.toggleDictation() }
}

@Composable
private fun Chip(icon: ImageVector?, text: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Row(
        modifier
            .height(InkeyImeService.CHIP_HEIGHT_DP.dp)
            .clip(RoundedCornerShape(18.dp))
            .background(InkeyColors.Chip)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) {
            Icon(icon, null, tint = InkeyColors.Accent, modifier = Modifier.size(16.dp))
            Spacer(Modifier.size(6.dp))
        }
        Text(text, color = InkeyColors.Text, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
internal fun StripIcon(
    icon: ImageVector,
    description: String,
    tint: Color = InkeyColors.Hint,
    active: Boolean = false,
    onClick: () -> Unit,
) {
    Box(
        Modifier.size(width = 38.dp, height = 40.dp).clip(CircleShape).background(if (active) InkeyColors.Chip else Color.Transparent).clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, description, tint = if (active) InkeyColors.Accent else tint, modifier = Modifier.size(21.dp))
    }
}
