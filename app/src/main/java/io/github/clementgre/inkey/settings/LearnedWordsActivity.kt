package io.github.clementgre.inkey.settings

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.LifecycleResumeEffect
import io.github.clementgre.inkey.core.LearnedWords
import io.github.clementgre.inkey.core.LearnedWords.Entry
import io.github.clementgre.inkey.core.Tokens
import io.github.clementgre.inkey.core.WordPredictor
import io.github.clementgre.inkey.suggest.WordStore
import io.github.clementgre.inkey.ui.InkeyColors
import kotlinx.coroutines.launch

/** Everything the suggestions learned, to look through, correct and remove. */
class LearnedWordsActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        setContent { SettingsTheme { LearnedWordsScreen(onBack = ::finish) } }
    }
}

internal enum class WordList(val label: String, val about: String) {
    NEW("New", "Words Inkey didn't know, that you typed at least ${LearnedWords.TRUSTED} times or added. They're suggested. Tap one to correct it."),
    WAITING("Waiting", "Unknown words typed fewer than ${LearnedWords.TRUSTED} times, maybe typos. They aren't suggested yet."),
    KNOWN("Common", "Words Inkey already knew. What you type often comes first."),
    REMOVED("Removed", "Never suggested or learned."),
}

/** What the page shows, read in one go. */
internal data class WordLists(val new: List<Entry>, val waiting: List<Entry>, val known: List<Entry>, val removed: List<String>) {
    operator fun get(list: WordList) = when (list) {
        WordList.NEW -> new
        WordList.WAITING -> waiting
        WordList.KNOWN -> known
        WordList.REMOVED -> removed.map { Entry(it, 0) }
    }

    companion object {
        fun of(predictor: WordPredictor): WordLists {
            val (new, known) = predictor.learned.words().partition { it.byHand || !predictor.knows(it.word.lowercase()) }
            return WordLists(new, predictor.learned.waiting(), known, predictor.learned.forgotten())
        }
    }
}

@Composable
private fun LearnedWordsScreen(onBack: () -> Unit) {
    val store = WordStore.of(LocalContext.current)
    val scope = rememberCoroutineScope()
    var lists by remember { mutableStateOf<WordLists?>(null) }
    LifecycleResumeEffect(Unit) {
        scope.launch { lists = store.use { WordLists.of(this) } }
        onPauseOrDispose {}
    }
    LearnedWordsContent(lists, onBack) { change ->
        scope.launch {
            lists = store.edit {
                learned.change()
                WordLists.of(this)
            }
        }
    }
}

@Composable
internal fun LearnedWordsContent(lists: WordLists?, onBack: () -> Unit, change: (LearnedWords.() -> Unit) -> Unit) {
    var list by rememberSaveable { mutableStateOf(WordList.NEW) }
    var search by rememberSaveable { mutableStateOf("") }
    // The word being corrected, "" for a new one.
    var editing by rememberSaveable { mutableStateOf<String?>(null) }
    var erasing by rememberSaveable { mutableStateOf(false) }
    val start = Tokens.fold(search.trim())
    val shown = remember(lists, list, start) { lists?.get(list).orEmpty().filter { start in Tokens.fold(it.word) } }

    LazyColumn(
        Modifier.fillMaxSize().background(InkeyColors.Background).safeDrawingPadding().imePadding().padding(horizontal = 20.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 16.dp)) {
                IconButton(onClick = onBack, modifier = Modifier.offset(x = (-12).dp)) {
                    Icon(Icons.AutoMirrored.Outlined.ArrowBack, "Back", tint = InkeyColors.Text)
                }
                Text("Learned words", color = InkeyColors.Text, fontSize = 26.sp, fontWeight = FontWeight.SemiBold)
            }
        }
        item {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                WordList.entries.forEach {
                    val count = lists?.get(it)?.size?.let { n -> " $n" }.orEmpty()
                    FilterChip(selected = it == list, onClick = { list = it }, label = { Text(it.label + count) })
                }
            }
        }
        item { Text(list.about, color = InkeyColors.Hint, fontSize = 14.sp) }
        item { WordField("Search", search, Modifier.fillMaxWidth()) { search = it } }
        item {
            Row {
                TextButton(onClick = { editing = "" }) { Text("Add a word") }
                TextButton(onClick = { erasing = true }) { Text("Erase everything", color = InkeyColors.Recording) }
            }
        }
        if (lists != null && shown.isEmpty()) item { Text("Nothing here.", color = InkeyColors.HintMuted, fontSize = 15.sp) }
        items(shown, key = { it.word }) { entry ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f).clickable(enabled = list != WordList.REMOVED) { editing = entry.word }.padding(vertical = 8.dp)) {
                    Text(entry.word, color = InkeyColors.Text, fontSize = 16.sp)
                    if (list != WordList.REMOVED) Text(describe(entry), color = InkeyColors.Hint, fontSize = 13.sp)
                }
                if (list == WordList.REMOVED) {
                    TextButton(onClick = { change { restore(entry.word) } }) { Text("Allow again") }
                } else {
                    IconButton(onClick = { change { forget(entry.word) } }) {
                        Icon(Icons.Outlined.Delete, "Remove ${entry.word}", tint = InkeyColors.HintMuted)
                    }
                }
            }
        }
    }

    editing?.let { word ->
        EditWord(word, onDismiss = { editing = null }) { new ->
            change { if (word.isEmpty()) addByHand(new) else rename(word, new) }
            editing = null
        }
    }
    if (erasing) {
        AlertDialog(
            onDismissRequest = { erasing = false },
            title = { Text("Erase everything?") },
            text = { Text("Inkey forgets every word it learned, and the words you removed may come back. This can't be undone.") },
            confirmButton = {
                TextButton(onClick = {
                    change { clear() }
                    erasing = false
                }) { Text("Erase") }
            },
            dismissButton = { TextButton(onClick = { erasing = false }) { Text("Cancel") } },
        )
    }
}

private fun describe(entry: Entry) = when {
    entry.byHand -> "Added or corrected by you"
    entry.count == 1 -> "Typed once"
    else -> "Typed ${entry.count} times"
}

@Composable
private fun EditWord(word: String, onDismiss: () -> Unit, onSave: (String) -> Unit) {
    var text by rememberSaveable { mutableStateOf(word) }
    val new = Tokens.normalise(text.trim())
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (word.isEmpty()) "Add a word" else "Correct “$word”") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                WordField("Word", text) { text = it }
                Text("One word, with the capitals it should have.", color = InkeyColors.Hint, fontSize = 14.sp)
            }
        },
        confirmButton = { TextButton(enabled = LearnedWords.isWord(new), onClick = { onSave(new) }) { Text("Save") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

/** Typed as an address, so Inkey doesn't learn what's searched or corrected here. */
@Composable
private fun WordField(label: String, value: String, modifier: Modifier = Modifier, onChange: (String) -> Unit) {
    OutlinedTextField(
        value = value,
        onValueChange = onChange,
        label = { Text(label) },
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
        modifier = modifier,
    )
}
