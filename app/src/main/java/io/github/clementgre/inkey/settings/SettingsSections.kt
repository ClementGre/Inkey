package io.github.clementgre.inkey.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Button
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import android.content.ClipData
import androidx.lifecycle.compose.LifecycleResumeEffect
import io.github.clementgre.inkey.suggest.PhoneModel
import io.github.clementgre.inkey.suggest.Suggestions
import android.content.ClipboardManager
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.clementgre.inkey.core.SentenceEndings
import io.github.clementgre.inkey.core.Dir
import io.github.clementgre.inkey.core.Gesture
import io.github.clementgre.inkey.core.INKEY_6X4
import io.github.clementgre.inkey.core.KeyAction
import io.github.clementgre.inkey.core.ShiftState
import io.github.clementgre.inkey.ime.SiteBridge
import io.github.clementgre.inkey.ui.KeyHandler
import io.github.clementgre.inkey.ui.KeyView
import io.github.clementgre.inkey.voice.NanoCleanup
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardReturn
import androidx.compose.ui.Alignment
import io.github.clementgre.inkey.relay.RelayApi
import io.github.clementgre.inkey.relay.RelayStore
import io.github.clementgre.inkey.ui.InkeyColors
import io.github.clementgre.inkey.voice.ParakeetModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun RelaySection() {
    val context = LocalContext.current
    val store = remember { RelayStore(context) }
    val scope = rememberCoroutineScope()
    var hasKey by remember { mutableStateOf(store.hasKey) }
    var input by remember { mutableStateOf("") }
    var status by remember { mutableStateOf<String?>(null) }

    Section("Firefox Relay") {
        Text(
            "Paste your API key from relay.firefox.com → Settings. It's stored encrypted on this phone. " +
                "The @ button above the keys then lists, searches and creates aliases.",
            color = InkeyColors.Hint,
            fontSize = 14.sp,
        )
        if (hasKey) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = {
                    status = "Checking…"
                    scope.launch {
                        status = withContext(Dispatchers.IO) {
                            runCatching { RelayApi.list(store.apiKey ?: error("Key unreadable")) }
                                .map { store.cached = it; "Connected: ${it.size} aliases" }
                                .getOrElse { it.message ?: "Relay is unreachable" }
                        }
                    }
                }) { Text("Test") }
                TextButton(onClick = {
                    store.apiKey = null
                    store.cached = emptyList()
                    hasKey = false
                    status = null
                }) { Text("Remove key") }
            }
        } else {
            OutlinedTextField(
                value = input,
                onValueChange = { input = it.trim() },
                label = { Text("Relay API key") },
                singleLine = true,
                visualTransformation = PasswordVisualTransformation(),
                modifier = Modifier.fillMaxWidth(),
            )
            Button(enabled = input.isNotEmpty(), onClick = {
                store.apiKey = input
                input = ""
                hasKey = true
                status = "Saved"
            }) { Text("Save") }
        }
        status?.let { Text(it, color = InkeyColors.Text, fontSize = 14.sp) }
    }
}

@Composable
fun ParakeetDownload() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var installed by remember { mutableStateOf(ParakeetModel.isInstalled(context)) }
    var progress by remember { mutableStateOf<Float?>(null) }
    var error by remember { mutableStateOf<String?>(null) }

    if (installed) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Parakeet v3 is installed (about 640 MB).", color = InkeyColors.Text, fontSize = 14.sp, modifier = Modifier.weight(1f))
            TextButton(onClick = {
                ParakeetModel.delete(context)
                installed = false
            }) { Text("Delete") }
        }
        return
    }
    val p = progress
    if (p != null) {
        Text("Downloading… ${(p * 100).toInt()} %  Keep this screen open.", color = InkeyColors.Text, fontSize = 14.sp)
        LinearProgressIndicator(progress = { p }, modifier = Modifier.fillMaxWidth())
        return
    }
    Text("The model is about 490 MB to download. Use Wi-Fi.", color = InkeyColors.Hint, fontSize = 14.sp)
    Button(onClick = {
        error = null
        progress = 0f
        scope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching { ParakeetModel.download(context) { f -> progress = f } }
            }
            progress = null
            result.onSuccess { installed = true }.onFailure { error = it.message ?: "Download failed" }
        }
    }) { Text("Download Parakeet") }
    error?.let { Text(it, color = InkeyColors.Recording, fontSize = 14.sp) }
}

@Composable
fun FirefoxSection(enabled: Boolean, onEnabled: (Boolean) -> Unit) {
    val context = LocalContext.current
    var token by remember { mutableStateOf(SiteBridge.tokenOf(context)) }

    Section("Firefox extension") {
        Text(
            "With the Inkey extension in Firefox, the Relay bar knows which site you're on. " +
                "The extension sends only the site's name (like github.com), to this phone only, never in private tabs.",
            color = InkeyColors.Hint,
            fontSize = 14.sp,
        )
        Toggle("Listen for the Firefox extension", enabled, onEnabled)
        if (enabled) {
            Text("Pairing code, paste it in the extension's settings:", color = InkeyColors.Text, fontSize = 14.sp)
            Text(token, color = InkeyColors.Accent, fontSize = 18.sp, fontFamily = FontFamily.Monospace)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = {
                    context.getSystemService(ClipboardManager::class.java)
                        .setPrimaryClip(ClipData.newPlainText("Inkey pairing code", token))
                }) { Text("Copy") }
                TextButton(onClick = { token = SiteBridge.newToken(context) }) { Text("New code") }
            }
        }
    }
}

/** The e key, live: try the swipe sensitivity and long-press delay on it. */
@Composable
fun SwipeTestKey(prefs: KeyboardPrefs) {
    val key = remember { INKEY_6X4.main.rows[1][2] }
    var result by remember { mutableStateOf("Try the e key: tap, swipe, or hold") }
    val handler = remember {
        object : KeyHandler {
            override fun onGesture(gesture: Gesture) {
                val dir = key.gestures.entries.firstOrNull { it.value == gesture }?.key
                val text = (gesture.action as? KeyAction.Text)?.text
                result = "${text ?: gesture.action} · ${dir?.let(::describe) ?: "tap"}"
            }
            override fun onAction(action: KeyAction) {
                result = "${(action as? KeyAction.Text)?.text ?: action} · long-press"
            }
            override fun onCursor(steps: Int) {}
            override fun onPress() {}
        }
    }
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        KeyView(
            key = key,
            shift = ShiftState.OFF,
            enterIcon = Icons.AutoMirrored.Outlined.KeyboardReturn,
            handler = handler,
            modifier = Modifier.width(72.dp).height(prefs.keyHeightDp.dp),
            longPressMs = prefs.longPressMs.toLong(),
            minSwipeDp = prefs.minSwipeDp,
        )
        Text(result, color = InkeyColors.Text, fontSize = 14.sp)
    }
}

private fun describe(dir: Dir) = when (dir) {
    Dir.CENTER -> "tap"
    Dir.TOP -> "swipe up"
    Dir.BOTTOM -> "swipe down"
    Dir.LEFT -> "swipe left"
    Dir.RIGHT -> "swipe right"
    Dir.TOP_LEFT -> "swipe up-left"
    Dir.TOP_RIGHT -> "swipe up-right"
    Dir.BOTTOM_LEFT -> "swipe down-left"
    Dir.BOTTOM_RIGHT -> "swipe down-right"
}

@Composable
fun NanoSection(enabled: Boolean, language: String, onEnabled: (Boolean) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val nano = remember { NanoCleanup(context) }
    var status by remember { mutableStateOf<String?>(null) }

    Section("Gemini Nano cleanup (beta)") {
        Text(
            "After a dictation, Gemini Nano fixes punctuation, grammar and spelling on the phone, in under 150 words. " +
                "The raw text shows first; an Original chip undoes the change for 5 seconds. " +
                "Google documents this for apps on screen, so it may be refused inside a keyboard: the strip then shows the error.",
            color = InkeyColors.Hint,
            fontSize = 14.sp,
        )
        Toggle("Clean up dictations", enabled, onEnabled)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = {
                status = "Checking…"
                scope.launch {
                    status = runCatching { nano.status(language) }.getOrElse { NanoCleanup.describe(it) }
                }
            }) { Text("Check") }
            TextButton(onClick = {
                status = "Downloading…"
                nano.download(language) { error -> status = error ?: "Downloaded" }
            }) { Text("Download model") }
            TextButton(onClick = {
                status = "Running…"
                scope.launch {
                    val started = System.currentTimeMillis()
                    status = runCatching { nano.clean("euh bonjour je voulais te dire que on se voit demain a midi", language) }
                        .map { "${System.currentTimeMillis() - started} ms: $it" }
                        .getOrElse { NanoCleanup.describe(it) }
                }
            }) { Text("Test") }
        }
        status?.let { Text(it, color = InkeyColors.Text, fontSize = 14.sp) }
    }
}

@Composable
fun SuggestionsSection(prefs: KeyboardPrefs, update: (KeyboardPrefs) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val model = remember { PhoneModel(context) }
    var status by remember { mutableStateOf<String?>(null) }
    var forgotten by remember { mutableStateOf(false) }
    var last by remember { mutableStateOf(PhoneModel.lastFromKeyboard(context)) }
    // The keyboard changes it while this screen is open.
    LifecycleResumeEffect(Unit) {
        last = PhoneModel.lastFromKeyboard(context)
        onPauseOrDispose {}
    }

    Section("Suggestions") {
        Text(
            "The next three words above the keys, in French and English at once. They work offline. " +
                "Long-press a word to never see it again. A sum like 24*3= gets its result.",
            color = InkeyColors.Hint,
            fontSize = 14.sp,
        )
        Toggle("Suggest words", prefs.wordSuggestions) { update(prefs.copy(wordSuggestions = it)) }
        if (prefs.wordSuggestions) {
            Toggle("Learn from what I type", prefs.learnWords) { update(prefs.copy(learnWords = it)) }
            Text("Learned words stay on this phone. Private tabs and password fields are skipped.", color = InkeyColors.Hint, fontSize = 14.sp)
            TextButton(onClick = {
                Suggestions.eraseLearned(context)
                forgotten = true
            }) { Text(if (forgotten) "Erased" else "Erase learned and removed words") }
        }
        Toggle("Suggest emoji for the word typed", prefs.emojiSuggestions) { update(prefs.copy(emojiSuggestions = it)) }
    }

    Section("Rewrite (beta)") {
        Text(
            "Select text to see Fix, Shorten, Formal and Friendly above the keys. Gemini Nano rewrites only what's selected, on the phone. " +
                "An Original chip undoes it for 15 seconds.",
            color = InkeyColors.Hint,
            fontSize = 14.sp,
        )
        Toggle("Offer to rewrite selected text", prefs.rewriteButtons) { update(prefs.copy(rewriteButtons = it)) }
    }

    Section("Sentence endings (beta)") {
        Text(
            "Gemini Nano, the model built into the phone, finishes your sentence when you pause. " +
                "Everything stays on the phone. Android may refuse it inside a keyboard: the last attempt shows below.",
            color = InkeyColors.Hint,
            fontSize = 14.sp,
        )
        Toggle("Use Gemini Nano", prefs.sentenceEndings) { update(prefs.copy(sentenceEndings = it)) }
        if (prefs.sentenceEndings) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = {
                    status = "Checking…"
                    scope.launch { status = runCatching { model.status() }.getOrElse { NanoCleanup.describe(it) } }
                }) { Text("Check") }
                TextButton(onClick = {
                    status = "Downloading…"
                    scope.launch { status = runCatching { model.download() ?: "Downloaded" }.getOrElse { NanoCleanup.describe(it) } }
                }) { Text("Download model") }
                TextButton(onClick = {
                    status = "Running…"
                    scope.launch {
                        val started = System.currentTimeMillis()
                        val text = "Je voulais te dire que"
                        status = runCatching { SentenceEndings.parse(model.ask(SentenceEndings.prompt(text), 40), text) }
                            .map { "${System.currentTimeMillis() - started} ms: $text${it ?: " (no useful answer)"}" }
                            .getOrElse { NanoCleanup.describe(it) }
                    }
                }) { Text("Test") }
            }
            status?.let { Text(it, color = InkeyColors.Text, fontSize = 14.sp) }
            last?.let { Text("Last use from the keyboard, $it", color = InkeyColors.Hint, fontSize = 14.sp) }
        }
    }
}
