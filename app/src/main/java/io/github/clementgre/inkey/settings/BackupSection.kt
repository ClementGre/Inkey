package io.github.clementgre.inkey.settings

import android.content.ActivityNotFoundException
import android.util.Log
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedButton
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
import io.github.clementgre.inkey.ui.InkeyColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

@Composable
fun BackupSection(update: (KeyboardPrefs) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var status by remember { mutableStateOf<String?>(null) }
    var picked by remember { mutableStateOf<Backup?>(null) }

    /** Runs [work] off the main thread, to its end even if the page closes, and shows what went wrong if it fails. */
    fun <T> attempt(failure: String, work: suspend () -> T, done: (T) -> Unit) {
        status = null
        scope.launch {
            withContext(NonCancellable) {
                try {
                    done(withContext(Dispatchers.IO) { work() })
                } catch (e: Backup.Unreadable) {
                    status = e.message
                } catch (e: Exception) {
                    Log.e("InkeyBackup", failure, e)
                    status = failure
                }
            }
        }
    }

    val save = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null) attempt("Couldn't save the backup there. Try another folder.", { Backup.write(context, uri) }) { status = "Backup saved" }
    }
    val open = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) attempt("Couldn't open this file.", { Backup.read(context, uri) }) { picked = it }
    }

    fun launch(pick: () -> Unit) = try {
        status = null
        picked = null
        pick()
    } catch (_: ActivityNotFoundException) {
        status = "This phone has no app to choose files."
    }

    BackupContent(
        onSave = { launch { save.launch("inkey-backup-${LocalDate.now()}.json") } },
        // Any type: phones disagree on what a .json file is.
        onOpen = { launch { open.launch(arrayOf("*/*")) } },
        picked = picked,
        onRestore = { backup ->
            picked = null
            attempt("Couldn't restore this backup.", { Backup.restore(context, backup) }) {
                update(it)
                status = "Backup restored"
            }
        },
        onCancel = { picked = null },
        status = status,
    )
}

@Composable
internal fun BackupContent(
    onSave: () -> Unit,
    onOpen: () -> Unit,
    /** The backup chosen to be restored, waiting for a yes. */
    picked: Backup?,
    onRestore: (Backup) -> Unit,
    onCancel: () -> Unit,
    status: String?,
) {
    Section(null) {
        Hint("Saves your settings, text shortcuts and learned words to a file. Restore it after reinstalling Inkey, or on another phone.")
        Hint(
            "Left out: your Claude and Firefox Relay keys, the Firefox pairing code, the clipboard history and the downloaded models. " +
                "You'll need to set those up again.",
        )
        Hint("The file isn't encrypted, and it holds words you typed. Keep it somewhere private.")
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = onSave) { Text("Save a backup") }
            OutlinedButton(onClick = onOpen) { Text("Restore…") }
        }
        status?.let { Text(it, color = InkeyColors.Text, fontSize = 14.sp) }
    }
    if (picked != null) {
        Section("Restore this backup?") {
            val contents = remember(picked) { picked.contents() }
            val date = picked.savedOn.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.LONG))
            Text("Saved on $date, with $contents.", color = InkeyColors.Text, fontSize = 15.sp)
            Hint("It replaces the ones on this phone.")
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = { onRestore(picked) }) { Text("Replace") }
                TextButton(onClick = onCancel) { Text("Cancel") }
            }
        }
    }
}
