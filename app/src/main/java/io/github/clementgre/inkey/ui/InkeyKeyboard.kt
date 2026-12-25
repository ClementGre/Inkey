package io.github.clementgre.inkey.ui

import android.view.HapticFeedbackConstants
import android.view.ContextThemeWrapper
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AlternateEmail
import androidx.compose.material.icons.outlined.ContentPaste
import androidx.compose.material.icons.outlined.EmojiEmotions
import androidx.compose.material.icons.outlined.KeyboardHide
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.emoji2.emojipicker.EmojiPickerView
import io.github.clementgre.inkey.core.Gesture
import io.github.clementgre.inkey.core.Dir
import io.github.clementgre.inkey.core.KeyAction
import io.github.clementgre.inkey.core.KeyIcon
import io.github.clementgre.inkey.core.KeyLabel
import io.github.clementgre.inkey.ime.DictationStatus
import io.github.clementgre.inkey.ime.KeyboardState
import io.github.clementgre.inkey.ime.InkeyImeService
import io.github.clementgre.inkey.ime.Panel

private const val ROWS = 4

@Composable
fun InkeyKeyboard(state: KeyboardState, service: InkeyImeService) {
    val view = LocalView.current
    val handler = remember(service) {
        object : KeyHandler {
            override fun onGesture(gesture: Gesture) = service.onGesture(gesture)
            override fun onAction(action: KeyAction) = service.perform(action)
            override fun onCursor(steps: Int) {
                service.moveCursor(steps)
                if (state.prefs.haptics) view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
            }
            override fun onPress() {
                if (state.prefs.haptics) view.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
            }
        }
    }
    val rowHeight = state.prefs.keyHeightDp.dp
    val density = LocalDensity.current
    // Room for Samsung's keyboard buttons (hide, switch) drawn over the bottom of the window.
    val bottomPadding = if (state.prefs.bottomPaddingAuto && state.navInsetPx > 0) {
        with(density) { state.navInsetPx.toDp() }
    } else if (state.prefs.bottomPaddingAuto) {
        rowHeight * 0.75f
    } else {
        state.prefs.manualBottomPaddingDp.dp
    }

    Column(
        Modifier
            .fillMaxWidth()
            .background(InkeyColors.Background)
            .padding(bottom = bottomPadding),
    ) {
        state.relay?.let { RelayBarView(it, service) } ?: Strip(state, service)
        val areaHeight = rowHeight * ROWS
        when (state.panel) {
            Panel.KEYS -> KeyGrid(state, handler, rowHeight)
            Panel.EMOJI_ALL -> EmojiPanel(service, areaHeight)
            Panel.CLIPBOARD -> ClipboardPanel(state, service, areaHeight)
        }
    }
}

@Composable
internal fun KeyGrid(state: KeyboardState, handler: KeyHandler, rowHeight: Dp) {
    val page = state.layout.page(state.page)
    val enter = enterIcon(state.enterAction)
    val recording = state.dictation is DictationStatus.Listening
    Column(Modifier.fillMaxWidth().padding(start = 3.dp, end = 3.dp, bottom = 2.dp)) {
        for (row in page.rows) {
            Row(Modifier.fillMaxWidth().height(rowHeight)) {
                for (k in row) {
                    // While listening, the mic key becomes the stop key: the same place the thumb started from.
                    val stopKey = recording && k.center?.action == KeyAction.Mic
                    val key = if (stopKey) k.copy(gestures = k.gestures + (Dir.CENTER to Gesture(KeyAction.Mic, KeyLabel(icon = KeyIcon.STOP)))) else k
                    KeyView(
                        key = key,
                        accentOverride = stopKey,
                        shift = state.shift,
                        enterIcon = enter,
                        handler = handler,
                        modifier = Modifier.weight(key.weight).fillMaxHeight(),
                        longPressMs = state.prefs.longPressMs.toLong(),
                        minSwipeDp = state.prefs.minSwipeDp,
                        learn = state.prefs.learnMode,
                    )
                }
            }
        }
    }
}

@Composable
private fun EmojiPanel(service: InkeyImeService, height: Dp) {
    Box(Modifier.fillMaxWidth().height(height)) {
        AndroidView(
            modifier = Modifier.fillMaxSize(),
            factory = { ctx ->
                EmojiPickerView(ContextThemeWrapper(ctx, android.R.style.Theme_Material_NoActionBar)).apply {
                    setBackgroundColor(InkeyColors.Background.toArgb())
                    setOnEmojiPickedListener { service.typeEmoji(it.emoji) }
                }
            },
        )
    }
}
