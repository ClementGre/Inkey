package io.github.clementgre.inkey.settings

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.provider.Settings
import android.view.inputmethod.InputMethodManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.RadioButtonUnchecked
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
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
            SettingsTheme {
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
internal fun SettingsTheme(content: @Composable () -> Unit) = MaterialTheme(
    colorScheme = darkColorScheme(
        background = InkeyColors.Background,
        surface = InkeyColors.Background,
        primary = InkeyColors.Accent,
        surfaceVariant = InkeyColors.Letter,
    ),
    content = content,
)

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

    val setUp = enabled && selected && micGranted
    val steps: @Composable () -> Unit = {
        Section("Set up") {
            Step(done = enabled, title = "Enable Inkey", action = "Open settings", onClick = onEnable)
            Step(done = selected, title = "Choose Inkey as your keyboard", action = "Choose", onClick = onSelect)
            Step(done = micGranted, title = "Allow the microphone for dictation", action = "Allow", onClick = onMic)
        }
    }

    // Null is the menu. Saved, so turning the phone or a trip to another app keeps the page.
    var page by rememberSaveable { mutableStateOf<SettingsPage?>(null) }
    val menuScroll = rememberScrollState()
    BackHandler(enabled = page != null) { page = null }

    AnimatedContent(
        targetState = page,
        transitionSpec = {
            val side = if (targetState != null) 1 else -1
            (slideInHorizontally { side * it / 6 } + fadeIn()) togetherWith (slideOutHorizontally { -side * it / 6 } + fadeOut())
        },
        modifier = Modifier.fillMaxSize().background(InkeyColors.Background),
        label = "settings page",
    ) { shown ->
        if (shown == null) {
            SettingsMenu(menuScroll, onOpen = { page = it }, steps = steps.takeIf { !setUp })
        } else {
            SettingsSubpage(shown, prefs, ::update, onBack = { page = null })
        }
    }
}

/** A card of settings. No [title] when it is the only one on its page, whose name says it already. */
@Composable
internal fun Section(title: String?, content: @Composable () -> Unit) {
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(22.dp))
            .background(InkeyColors.Letter)
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        if (title != null) Text(title, color = InkeyColors.Accent, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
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
