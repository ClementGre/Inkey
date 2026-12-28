package io.github.clementgre.inkey.settings

import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.sp
import io.github.clementgre.inkey.ui.InkeyColors

/** Everything on the AI page. */
@Composable
fun AiSections(prefs: KeyboardPrefs, update: (KeyboardPrefs) -> Unit) {
    Section("What it does") {
        Toggle("Offer to rewrite selected text", prefs.rewriteButtons) { update(prefs.copy(rewriteButtons = it)) }
        Hint("Select text to see Fix, Shorten, Formal and Friendly above the keys, or just Fix for a single word. An Original chip undoes it for 15 seconds.")
        Toggle("Clean up dictations", prefs.nanoCleanup) { update(prefs.copy(nanoCleanup = it)) }
        Hint("Fixes punctuation, grammar and spelling after a dictation of up to 150 words. An Original chip undoes it for 5 seconds.")
        Toggle("Finish my sentences", prefs.sentenceEndings) { update(prefs.copy(sentenceEndings = it)) }
        Hint("Offers the next few words when you pause, and nothing when it would have to guess.")
    }
    AiModels(prefs, update)
}

@Composable
internal fun Hint(text: String) = Text(text, color = InkeyColors.Hint, fontSize = 14.sp)
