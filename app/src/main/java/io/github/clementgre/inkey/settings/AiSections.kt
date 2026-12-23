package io.github.clementgre.inkey.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.LifecycleResumeEffect
import io.github.clementgre.inkey.core.SentenceEndings
import io.github.clementgre.inkey.suggest.PhoneModel
import io.github.clementgre.inkey.ui.InkeyColors
import io.github.clementgre.inkey.voice.NanoCleanup
import kotlinx.coroutines.launch

/** Everything on the AI page. */
@Composable
fun AiSections(prefs: KeyboardPrefs, update: (KeyboardPrefs) -> Unit) {
    RewriteSection(prefs, update)
    SentenceEndingsSection(prefs, update)
    NanoSection(prefs.nanoCleanup, prefs.dictationLanguage) { update(prefs.copy(nanoCleanup = it)) }
}

@Composable
private fun RewriteSection(prefs: KeyboardPrefs, update: (KeyboardPrefs) -> Unit) {
    Section("Rewrite (beta)") {
        Text(
            "Select text to see Fix, Shorten, Formal and Friendly above the keys. Gemini Nano rewrites only what's selected, on the phone. " +
                "An Original chip undoes it for 15 seconds.",
            color = InkeyColors.Hint,
            fontSize = 14.sp,
        )
        Toggle("Offer to rewrite selected text", prefs.rewriteButtons) { update(prefs.copy(rewriteButtons = it)) }
    }
}

@Composable
private fun SentenceEndingsSection(prefs: KeyboardPrefs, update: (KeyboardPrefs) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val model = remember { PhoneModel(context) }
    var status by remember { mutableStateOf<String?>(null) }
    var last by remember { mutableStateOf(PhoneModel.lastFromKeyboard(context)) }
    // The keyboard changes it while this screen is open.
    LifecycleResumeEffect(Unit) {
        last = PhoneModel.lastFromKeyboard(context)
        onPauseOrDispose {}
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
