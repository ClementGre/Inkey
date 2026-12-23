package io.github.clementgre.inkey.settings

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.provider.Settings
import android.view.inputmethod.InputMethodManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.RadioButtonUnchecked
import androidx.compose.material3.Button
import androidx.compose.material3.IconButton
import androidx.compose.material3.TextButton
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import io.github.clementgre.inkey.BuildConfig
import io.github.clementgre.inkey.core.LAYOUTS
import io.github.clementgre.inkey.ime.InkeyImeService
import io.github.clementgre.inkey.ui.InkeyColors

class SettingsActivity : ComponentActivity() {
    private var setupTick by mutableStateOf(0)

    private val micPermission = registerForActivityResult(ActivityResultContracts.RequestPermission()) { setupTick++ }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        if (intent.getBooleanExtra(EXTRA_REQUEST_MIC, false) && !hasMic()) {
            micPermission.launch(Manifest.permission.RECORD_AUDIO)
        }
        setContent {
            MaterialTheme(
                colorScheme = darkColorScheme(
                    background = InkeyColors.Background,
                    surface = InkeyColors.Background,
                    primary = InkeyColors.Accent,
                    surfaceVariant = InkeyColors.Letter,
                ),
            ) {
                // Read the tick so the setup steps refresh when we come back from system settings.
                setupTick
                SettingsScreen(
                    enabled = isEnabled(),
                    selected = isSelected(),
                    micGranted = hasMic(),
                    onEnable = { startActivity(Intent(Settings.ACTION_INPUT_METHOD_SETTINGS)) },
                    onSelect = { getSystemService(InputMethodManager::class.java).showInputMethodPicker() },
                    onMic = { micPermission.launch(Manifest.permission.RECORD_AUDIO) },
                )
            }
        }
    }

    override fun onResume() {
        super.onResume()
        setupTick++
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        // The input method picker is a dialog over us: refresh once it closes.
        if (hasFocus) setupTick++
    }

    private fun isEnabled() = getSystemService(InputMethodManager::class.java)
        .enabledInputMethodList.any { it.packageName == packageName }

    private fun isSelected() = Settings.Secure.getString(contentResolver, Settings.Secure.DEFAULT_INPUT_METHOD)
        ?.startsWith("$packageName/") == true

    private fun hasMic() =
        ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED

    companion object {
        const val EXTRA_REQUEST_MIC = "request_mic"
    }
}

@Composable
private fun SettingsScreen(
    enabled: Boolean,
    selected: Boolean,
    micGranted: Boolean,
    onEnable: () -> Unit,
    onSelect: () -> Unit,
    onMic: () -> Unit,
) {
    val context = LocalContext.current
    var prefs by remember { mutableStateOf(Prefs.load(context)) }
    fun update(p: KeyboardPrefs) {
        prefs = p
        Prefs.save(context, p)
    }

    Column(
        Modifier
            .fillMaxSize()
            .background(InkeyColors.Background)
            .safeDrawingPadding()
            .imePadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Text("Inkey", color = InkeyColors.Text, fontSize = 34.sp, fontWeight = FontWeight.SemiBold)
        Text("Swipe keyboard · ${BuildConfig.VERSION_NAME}", color = InkeyColors.Hint, fontSize = 14.sp)

        Section("Set up") {
            Step(done = enabled, title = "Enable Inkey", action = "Open settings", onClick = onEnable)
            Step(done = selected, title = "Choose Inkey as your keyboard", action = "Choose", onClick = onSelect)
            Step(done = micGranted, title = "Allow the microphone for dictation", action = "Allow", onClick = onMic)
        }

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
        }

        Section("Keys") {
            Text("Key height: ${prefs.keyHeightDp} dp", color = InkeyColors.Text, fontSize = 15.sp)
            Slider(
                value = prefs.keyHeightDp.toFloat(),
                onValueChange = { update(prefs.copy(keyHeightDp = it.toInt())) },
                valueRange = KeyboardPrefs.MIN_KEY_HEIGHT.toFloat()..KeyboardPrefs.MAX_KEY_HEIGHT.toFloat(),
                steps = KeyboardPrefs.MAX_KEY_HEIGHT - KeyboardPrefs.MIN_KEY_HEIGHT - 1,
            )
            Toggle("Vibrate on key press", prefs.haptics) { update(prefs.copy(haptics = it)) }
            Toggle("Capitalise sentences", prefs.autoCapitalize) { update(prefs.copy(autoCapitalize = it)) }
            Toggle("Double space types a period", prefs.doubleSpacePeriod) { update(prefs.copy(doubleSpacePeriod = it)) }
            Toggle("Paste chip after copying", prefs.clipboardChip) { update(prefs.copy(clipboardChip = it)) }
            Toggle("French spacing (space before : ; ! ?)", prefs.frenchSpacing) { update(prefs.copy(frenchSpacing = it)) }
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

        Section("Text shortcuts") {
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

        SuggestionsSection(prefs, ::update)

        RelaySection()

        FirefoxSection(prefs.firefoxBridge) { update(prefs.copy(firefoxBridge = it)) }

        Section("Dictation") {
            Text(
                "Any key stops dictation. Android's engine is the same one Samsung's keyboard uses: instant, " +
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
        }

        NanoSection(prefs.nanoCleanup, prefs.dictationLanguage) { update(prefs.copy(nanoCleanup = it)) }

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
        Spacer(Modifier.height(24.dp))
    }
}

@Composable
internal fun Section(title: String, content: @Composable () -> Unit) {
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(22.dp))
            .background(InkeyColors.Letter)
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text(title, color = InkeyColors.Accent, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
        content()
    }
}

@Composable
private fun Step(done: Boolean, title: String, action: String, onClick: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
        Icon(
            if (done) Icons.Outlined.CheckCircle else Icons.Outlined.RadioButtonUnchecked,
            contentDescription = null,
            tint = if (done) InkeyColors.Accent else InkeyColors.HintMuted,
            modifier = Modifier.size(22.dp),
        )
        Text(title, color = InkeyColors.Text, fontSize = 15.sp, modifier = Modifier.padding(start = 12.dp).weight(1f))
        if (!done) {
            Button(onClick = onClick) { Text(action) }
        }
    }
}

@Composable
internal fun Toggle(title: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
        Text(title, color = InkeyColors.Text, fontSize = 15.sp, modifier = Modifier.weight(1f))
        Switch(checked = checked, onCheckedChange = onChange)
    }
}
