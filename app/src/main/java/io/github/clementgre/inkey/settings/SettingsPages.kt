package io.github.clementgre.inkey.settings

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Bolt
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Keyboard
import androidx.compose.material.icons.outlined.Swipe
import androidx.compose.material.icons.outlined.Lightbulb
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.material.icons.outlined.SettingsBackupRestore
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.clementgre.inkey.BuildConfig
import io.github.clementgre.inkey.core.LAYOUTS
import io.github.clementgre.inkey.ime.InkeyImeService
import io.github.clementgre.inkey.ui.InkeyColors

/** The categories of the settings menu, in the order they show. */
enum class SettingsPage(val title: String, val about: String, val icon: ImageVector) {
    KEYBOARD("Layout and keys", "Layout, key height, swipes, vibration", Icons.Outlined.Keyboard),
    GESTURES("Gesture guide", "Every swipe and long-press, key by key", Icons.Outlined.Swipe),
    TYPING("Typing", "Capitals, periods, French spacing", Icons.Outlined.Edit),
    SUGGESTIONS("Suggestions", "Next words, emoji, paste chip", Icons.Outlined.Lightbulb),
    SHORTCUTS("Text shortcuts", "Saved texts, like @@ for your email", Icons.Outlined.Bolt),
    DICTATION("Dictation", "Speech engine, language", Icons.Outlined.Mic),
    AI("AI", "Rewrite, endings, dictation cleanup", Icons.Outlined.AutoAwesome),
    PRIVACY("Passwords and aliases", "Bitwarden, Firefox Relay", Icons.Outlined.Shield),
    BACKUP("Backup", "Save or restore settings, shortcuts, words", Icons.Outlined.SettingsBackupRestore),
}

@Composable
internal fun SettingsMenu(
    scroll: ScrollState,
    onOpen: (SettingsPage) -> Unit,
    /** The set-up steps, while some are left to do. */
    steps: (@Composable () -> Unit)?,
) {
    Page(scroll) {
        Text("Inkey", color = InkeyColors.Text, fontSize = 34.sp, fontWeight = FontWeight.SemiBold)
        Text("Swipe keyboard · ${BuildConfig.VERSION_NAME}", color = InkeyColors.Hint, fontSize = 14.sp)
        steps?.invoke()
        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp)).background(InkeyColors.Letter)) {
            SettingsPage.entries.forEach { MenuRow(it) { onOpen(it) } }
        }
        TrySection()
    }
}

@Composable
private fun MenuRow(page: SettingsPage, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = onClick).padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Icon(page.icon, null, tint = InkeyColors.Accent, modifier = Modifier.size(24.dp))
        Column(Modifier.weight(1f)) {
            Text(page.title, color = InkeyColors.Text, fontSize = 16.sp)
            Text(page.about, color = InkeyColors.Hint, fontSize = 13.sp)
        }
        Icon(Icons.AutoMirrored.Outlined.KeyboardArrowRight, null, tint = InkeyColors.HintMuted)
    }
}

@Composable
internal fun SettingsSubpage(page: SettingsPage, prefs: KeyboardPrefs, update: (KeyboardPrefs) -> Unit, onBack: () -> Unit) {
    Page(rememberScrollState()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack, modifier = Modifier.offset(x = (-12).dp)) {
                Icon(Icons.AutoMirrored.Outlined.ArrowBack, "Back", tint = InkeyColors.Text)
            }
            Text(page.title, color = InkeyColors.Text, fontSize = 26.sp, fontWeight = FontWeight.SemiBold)
        }
        when (page) {
            SettingsPage.KEYBOARD -> {
                LayoutSection(prefs, update)
                KeysSection(prefs, update)
                BottomSpaceSection(prefs, update)
                TrySection()
            }
            SettingsPage.GESTURES -> GestureGuideSection(prefs)
            SettingsPage.TYPING -> {
                TypingSection(prefs, update)
                TrySection()
            }
            SettingsPage.SUGGESTIONS -> SuggestionsSection(prefs, update)
            SettingsPage.SHORTCUTS -> ShortcutsSection(prefs, update)
            SettingsPage.DICTATION -> DictationSection(prefs, update)
            SettingsPage.AI -> AiSections(prefs, update)
            SettingsPage.BACKUP -> BackupSection(update)
            SettingsPage.PRIVACY -> {
                BitwardenSection()
                RelaySection()
                FirefoxSection(prefs.firefoxBridge) { update(prefs.copy(firefoxBridge = it)) }
            }
        }
    }
}

/** One scrolling page, clear of the system bars and the keyboard. */
@Composable
private fun Page(scroll: ScrollState, content: @Composable ColumnScope.() -> Unit) {
    Column(
        Modifier
            .fillMaxSize()
            .safeDrawingPadding()
            .imePadding()
            .verticalScroll(scroll)
            .padding(horizontal = 20.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        content()
        Spacer(Modifier.height(24.dp))
    }
}

@Composable
private fun LayoutSection(prefs: KeyboardPrefs, update: (KeyboardPrefs) -> Unit) {
    Section("Layout") {
        LAYOUTS.forEach { layout ->
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                RadioButton(
                    selected = prefs.layoutId == layout.id,
                    onClick = { update(prefs.copy(layoutId = layout.id)) },
                )
                Text(layout.name, color = InkeyColors.Text, fontSize = 15.sp)
            }
        }
        Toggle("Learn mode", prefs.learnMode) { update(prefs.copy(learnMode = it)) }
        Text(
            "Letter keys show only their letters, with the swiped ones big and white, and the character " +
                "you're about to type shows large while you swipe. Accents, symbols and digits still work.",
            color = InkeyColors.Hint,
            fontSize = 14.sp,
        )
    }
}

@Composable
private fun KeysSection(prefs: KeyboardPrefs, update: (KeyboardPrefs) -> Unit) {
    Section("Keys") {
        Text("Key height: ${prefs.keyHeightDp} dp", color = InkeyColors.Text, fontSize = 15.sp)
        Slider(
            value = prefs.keyHeightDp.toFloat(),
            onValueChange = { update(prefs.copy(keyHeightDp = it.toInt())) },
            valueRange = KeyboardPrefs.MIN_KEY_HEIGHT.toFloat()..KeyboardPrefs.MAX_KEY_HEIGHT.toFloat(),
            steps = KeyboardPrefs.MAX_KEY_HEIGHT - KeyboardPrefs.MIN_KEY_HEIGHT - 1,
        )
        Toggle("Vibrate on key press", prefs.haptics) { update(prefs.copy(haptics = it)) }
        Text("Long-press delay: ${prefs.longPressMs} ms", color = InkeyColors.Text, fontSize = 15.sp)
        Slider(
            value = prefs.longPressMs.toFloat(),
            onValueChange = { update(prefs.copy(longPressMs = (it / 10).toInt() * 10)) },
            valueRange = KeyboardPrefs.LONG_PRESS_RANGE.first.toFloat()..KeyboardPrefs.LONG_PRESS_RANGE.last.toFloat(),
        )
        Text("Swipe sensitivity: ${prefs.minSwipeDp} dp before a touch becomes a swipe", color = InkeyColors.Text, fontSize = 15.sp)
        Slider(
            value = prefs.minSwipeDp.toFloat(),
            onValueChange = { update(prefs.copy(minSwipeDp = it.toInt())) },
            valueRange = KeyboardPrefs.MIN_SWIPE_RANGE.first.toFloat()..KeyboardPrefs.MIN_SWIPE_RANGE.last.toFloat(),
        )
        SwipeTestKey(prefs)
    }
}

@Composable
private fun BottomSpaceSection(prefs: KeyboardPrefs, update: (KeyboardPrefs) -> Unit) {
    Section("Bottom space") {
        Text(
            "Keeps the keys above the navigation buttons Samsung draws under the keyboard.",
            color = InkeyColors.Hint,
            fontSize = 14.sp,
        )
        Toggle("Detect automatically", prefs.bottomPaddingAuto) { update(prefs.copy(bottomPaddingAuto = it)) }
        if (!prefs.bottomPaddingAuto) {
            Text("Bottom space: ${prefs.manualBottomPaddingDp} dp", color = InkeyColors.Text, fontSize = 15.sp)
            Slider(
                value = prefs.manualBottomPaddingDp.toFloat(),
                onValueChange = { update(prefs.copy(bottomPaddingDp = it.toInt())) },
                valueRange = 0f..KeyboardPrefs.MAX_BOTTOM_PADDING.toFloat(),
            )
        }
    }
}

@Composable
private fun TypingSection(prefs: KeyboardPrefs, update: (KeyboardPrefs) -> Unit) {
    Section(null) {
        Toggle("Capitalise sentences", prefs.autoCapitalize) { update(prefs.copy(autoCapitalize = it)) }
        Toggle("Double space types a period", prefs.doubleSpacePeriod) { update(prefs.copy(doubleSpacePeriod = it)) }
        Toggle("French spacing (space before : ; ! ?)", prefs.frenchSpacing) { update(prefs.copy(frenchSpacing = it)) }
    }
}

@Composable
private fun ShortcutsSection(prefs: KeyboardPrefs, update: (KeyboardPrefs) -> Unit) {
    Section(null) {
        Text(
            "Type the shortcut, or the first letters of the text, and it shows above the keys. For example @@ → your email. " +
                "With Replace on, the shortcut then space also becomes the text by itself.",
            color = InkeyColors.Hint,
            fontSize = 14.sp,
        )
        prefs.shortcuts.forEachIndexed { i, sc ->
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = sc.trigger,
                    onValueChange = { v -> update(prefs.copy(shortcuts = prefs.shortcuts.toMutableList().also { it[i] = sc.copy(trigger = v.trim()) })) },
                    label = { Text("Type") },
                    singleLine = true,
                    modifier = Modifier.weight(0.35f),
                )
                OutlinedTextField(
                    value = sc.expansion,
                    onValueChange = { v -> update(prefs.copy(shortcuts = prefs.shortcuts.toMutableList().also { it[i] = sc.copy(expansion = v) })) },
                    label = { Text("Becomes") },
                    modifier = Modifier.weight(0.65f),
                )
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("Replace", color = InkeyColors.Hint, fontSize = 11.sp)
                    Switch(
                        checked = sc.replace,
                        onCheckedChange = { v -> update(prefs.copy(shortcuts = prefs.shortcuts.toMutableList().also { it[i] = sc.copy(replace = v) })) },
                    )
                }
                IconButton(onClick = { update(prefs.copy(shortcuts = prefs.shortcuts.filterIndexed { j, _ -> j != i })) }) {
                    Icon(Icons.Outlined.Delete, "Delete", tint = InkeyColors.Hint)
                }
            }
        }
        TextButton(onClick = { update(prefs.copy(shortcuts = prefs.shortcuts + Shortcut("", ""))) }) { Text("Add a shortcut") }
    }
}

@Composable
private fun DictationSection(prefs: KeyboardPrefs, update: (KeyboardPrefs) -> Unit) {
    Section(null) {
        Text(
            "Backspace removes the last word while you talk, and any other key stops dictation. It also stops after 8 seconds without a word. Android's engine is the same one Samsung's keyboard uses: instant, " +
                "one language at a time. Parakeet runs a larger model on the phone: a second or two slower, " +
                "more accurate, and it detects French or English by itself. Its live preview is re-transcribed about once a second; the final text replaces it when you stop.",
            color = InkeyColors.Hint,
            fontSize = 14.sp,
        )
        VoiceEngine.entries.forEach { engine ->
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                RadioButton(selected = prefs.voiceEngine == engine, onClick = { update(prefs.copy(voiceEngine = engine)) })
                Text(engine.label, color = InkeyColors.Text, fontSize = 15.sp)
            }
        }
        if (prefs.voiceEngine == VoiceEngine.ANDROID) {
            Text("Language (long-press the mic to switch)", color = InkeyColors.Hint, fontSize = 13.sp)
            val langs = KeyboardPrefs.DICTATION_LANGUAGES
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                langs.forEachIndexed { i, (tag, name) ->
                    SegmentedButton(
                        selected = prefs.dictationLanguage == tag,
                        onClick = { update(prefs.copy(dictationLanguage = tag)) },
                        shape = SegmentedButtonDefaults.itemShape(i, langs.size),
                    ) { Text(name) }
                }
            }
        } else {
            ParakeetDownload()
        }
        Toggle("Write numbers in digits", prefs.dictationDigits) { update(prefs.copy(dictationDigits = it)) }
        Hint("For example 15h30, 23 décembre or 20 %. Words that may not be a number, like \"un\" or \"deux ou trois\", stay as they are.")
    }
}

@Composable
private fun BitwardenSection() {
    val context = LocalContext.current
    Section("Bitwarden") {
        Text(
            "For Bitwarden suggestions above the keys: in Bitwarden, open Settings → Autofill → " +
                "Autofill services, turn the service on and pick \"Inline\" as the display.",
            color = InkeyColors.Hint,
            fontSize = 14.sp,
        )
        Button(
            onClick = {
                InkeyImeService.BITWARDEN_PACKAGES.firstNotNullOfOrNull {
                    context.packageManager.getLaunchIntentForPackage(it)
                }?.let(context::startActivity)
            },
            colors = ButtonDefaults.buttonColors(containerColor = InkeyColors.Chip, contentColor = InkeyColors.Text),
        ) { Text("Open Bitwarden") }
    }
}

@Composable
private fun TrySection() {
    Section("Try it") {
        var text by remember { mutableStateOf("") }
        OutlinedTextField(
            value = text,
            onValueChange = { text = it },
            modifier = Modifier.fillMaxWidth(),
            placeholder = { Text("Type here…") },
            minLines = 2,
        )
    }
}
