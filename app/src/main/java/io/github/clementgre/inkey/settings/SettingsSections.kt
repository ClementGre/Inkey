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
import android.content.ClipboardManager
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.clementgre.inkey.ime.SiteBridge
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
