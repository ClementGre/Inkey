package io.github.clementgre.inkey.settings

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.clementgre.inkey.ai.Ai
import io.github.clementgre.inkey.ai.CloudAccount
import io.github.clementgre.inkey.ai.CloudAddress
import io.github.clementgre.inkey.ai.CloudFormat
import io.github.clementgre.inkey.ui.InkeyColors
import kotlinx.coroutines.CancellationException

/** The provider in use, as the page shows it. */
internal data class Provider(val format: CloudFormat, val host: String, val model: String)

@Composable
internal fun CloudSection(ai: Ai, prefs: KeyboardPrefs, update: (KeyboardPrefs) -> Unit, test: suspend () -> String) {
    val context = LocalContext.current
    val account = remember { CloudAccount(context) }
    fun read() = if (account.isSet) Provider(account.format, account.host, account.model) else null
    var provider by remember { mutableStateOf(read()) }
    var choosing by remember { mutableStateOf(false) }
    CloudContent(
        provider = provider,
        endings = prefs.cloudEndings,
        setEndings = { update(prefs.copy(cloudEndings = it)) },
        save = { format, address, key ->
            account.save(format, address, key)
            provider = read()
            choosing = !account.isReady
        },
        remove = {
            account.clear()
            provider = null
        },
        chooseModel = { choosing = true },
        test = test,
    )
    if (choosing) {
        ModelDialog(account.model, load = ai::cloudModels, onDismiss = { choosing = false }) {
            account.model = it
            provider = read()
            choosing = false
        }
    }
}

@Composable
internal fun CloudContent(
    provider: Provider?,
    endings: Boolean,
    setEndings: (Boolean) -> Unit,
    save: (CloudFormat, String, String) -> Unit,
    remove: () -> Unit,
    chooseModel: () -> Unit,
    test: suspend () -> String,
) {
    Section("Online model, with your API key") {
        if (provider == null) {
            Hint(
                "Optional, and billed by the provider you choose. The text to rewrite, clean up or finish is sent to them. " +
                    "Password fields and private tabs are never sent.",
            )
            ProviderForm(save)
            return@Section
        }
        Hint("The text to rewrite, clean up or finish is sent to ${provider.host}, in the ${provider.format.label} format. Password fields and private tabs are never sent.")
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                if (provider.model.isEmpty()) "No model chosen yet" else "Model: ${provider.model}",
                color = InkeyColors.Text,
                fontSize = 15.sp,
                modifier = Modifier.weight(1f),
            )
            TextButton(onClick = chooseModel) { Text(if (provider.model.isEmpty()) "Choose" else "Change") }
        }
        Toggle("Use it to finish my sentences", endings, setEndings)
        Hint("Used when the phone's own model isn't downloaded, can't answer or is set to save memory. This sends the text before the cursor each time you pause.")
        TestRow(test) {
            TextButton(onClick = remove) { Text("Remove") }
        }
        Hint("To use another provider, remove this one first.")
    }
}

@Composable
private fun ProviderForm(save: (CloudFormat, String, String) -> Unit) {
    var format by remember { mutableStateOf(CloudFormat.ANTHROPIC) }
    var address by remember { mutableStateOf(format.address) }
    var key by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }

    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        CloudFormat.entries.forEach {
            FilterChip(
                selected = it == format,
                onClick = {
                    // Keep an address typed by hand.
                    if (address.isBlank() || address == format.address) address = it.address
                    format = it
                    error = null
                },
                label = { Text("${it.label} format") },
            )
        }
    }
    Hint("Most other providers use the OpenAI format, and so do servers you run yourself. Change the address to theirs.")
    OutlinedTextField(
        value = address,
        onValueChange = { address = it.trim() },
        label = { Text("Address") },
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
        modifier = Modifier.fillMaxWidth(),
    )
    OutlinedTextField(
        value = key,
        onValueChange = { key = it.trim() },
        label = { Text("API key") },
        singleLine = true,
        visualTransformation = PasswordVisualTransformation(),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
        modifier = Modifier.fillMaxWidth(),
    )
    Hint("You get the key from the provider's website. It's stored encrypted on this phone. A server of yours may not need one.")
    error?.let { Text(it, color = InkeyColors.Recording, fontSize = 14.sp) }
    Button(
        enabled = key.isNotEmpty() || (format == CloudFormat.OPENAI && address != format.address),
        onClick = {
            try {
                save(format, CloudAddress.clean(address, format), key)
            } catch (e: CloudAddress.Invalid) {
                error = e.message
            }
        },
    ) { Text("Save") }
}

/** Picks a model from the provider's own list, or takes any name typed. */
@Composable
private fun ModelDialog(current: String, load: suspend () -> List<String>, onDismiss: () -> Unit, onChoose: (String) -> Unit) {
    var name by remember { mutableStateOf(current) }
    var models by remember { mutableStateOf<List<String>?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(Unit) {
        try {
            models = load()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            error = Ai.describe(e)
        }
    }
    // The current name would hide the others.
    val shown = models.orEmpty().filter { name == current || it.contains(name, ignoreCase = true) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Choose a model") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it.trim() },
                    label = { Text("Model name") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                    modifier = Modifier.fillMaxWidth(),
                )
                Hint("Small, fast models suit a keyboard best.")
                val problem = error
                when {
                    problem != null -> Text("No list: $problem. You can type the name.", color = InkeyColors.Recording, fontSize = 14.sp)
                    models == null -> Hint("Getting the list…")
                    else -> LazyColumn(Modifier.heightIn(max = 280.dp)) {
                        items(shown) {
                            Text(it, color = InkeyColors.Text, fontSize = 15.sp, modifier = Modifier.fillMaxWidth().clickable { onChoose(it) }.padding(vertical = 10.dp))
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(enabled = name.isNotEmpty(), onClick = { onChoose(name) }) { Text("Use") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}
