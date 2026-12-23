package io.github.clementgre.inkey.settings

import android.content.Context
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.LifecycleResumeEffect
import io.github.clementgre.inkey.ai.Ai
import io.github.clementgre.inkey.ai.LocalModelFile
import io.github.clementgre.inkey.ai.LocalModelFile.State
import io.github.clementgre.inkey.ai.LocalUsage
import io.github.clementgre.inkey.ai.MemoryMode
import io.github.clementgre.inkey.core.Rewrite
import io.github.clementgre.inkey.core.UsageLog
import io.github.clementgre.inkey.suggest.PhoneModel
import io.github.clementgre.inkey.ui.InkeyColors
import io.github.clementgre.inkey.voice.NanoCleanup
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Where the AI features get their answers: an online model, the downloaded one, Gemini Nano. */
@Composable
fun AiModels(prefs: KeyboardPrefs, update: (KeyboardPrefs) -> Unit) {
    val context = LocalContext.current
    val ai = remember { Ai(context) }
    val nano = remember { PhoneModel() }
    DisposableEffect(Unit) {
        onDispose {
            ai.close()
            nano.close()
        }
    }
    var last by remember { mutableStateOf(Ai.last(context)) }
    // The keyboard changes it while this screen is open.
    LifecycleResumeEffect(Unit) {
        last = Ai.last(context)
        onPauseOrDispose {}
    }

    suspend fun test(model: String): String {
        val prompt = Rewrite.FIX.prompt(SAMPLE)
        val started = System.currentTimeMillis()
        val result = runCatching {
            ai.ask(Ai.Request(prompt, 200, whole = true, mayLeave = true, patienceMs = 30_000), prefs, only = model) { nano.ask(prompt, 200) }
        }
        last = Ai.last(context)
        return result.fold({ "${System.currentTimeMillis() - started} ms: ${it.trim()}" }, { Ai.describe(it) })
    }

    Section("Which model answers") {
        Hint(
            "An online model first if you add an API key, then the model on this phone if there's no connection or the answer is slow. " +
                "Without either, Gemini Nano is asked, but Android refuses it while another app is on screen.",
        )
        last?.let { Text("Last request, $it", color = InkeyColors.Text, fontSize = 14.sp) }
    }
    LocalModelSection(prefs, update) { test(Ai.GEMMA) }
    CloudSection(ai, prefs, update) { test(Ai.CLOUD) }
    GeminiNanoSection(nano) { test(Ai.NANO) }
}

private const val SAMPLE = "je voulait te dire que on se voit demain a midi"

@Composable
private fun LocalModelSection(prefs: KeyboardPrefs, update: (KeyboardPrefs) -> Unit, test: suspend () -> String) {
    val context = LocalContext.current
    var usage by remember { mutableStateOf(usageWords(context)) }
    LifecycleResumeEffect(Unit) {
        usage = usageWords(context)
        onPauseOrDispose {}
    }
    var state by remember { mutableStateOf(LocalModelFile.state(context)) }
    var error by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(state) {
        when (state) {
            is State.Downloading -> while (true) {
                delay(1000)
                state = withContext(Dispatchers.IO) { LocalModelFile.state(context) }
            }
            State.Checking -> {
                error = LocalModelFile.finish(context)
                state = LocalModelFile.state(context)
            }
            else -> {}
        }
    }
    LocalModelContent(
        state = state,
        error = error,
        download = { mobile ->
            error = LocalModelFile.download(context, mobile)
            state = LocalModelFile.state(context)
        },
        delete = {
            LocalModelFile.delete(context)
            state = LocalModelFile.state(context)
        },
        memory = prefs.memory(context),
        setMemory = { update(prefs.copy(memoryMode = it.id)) },
        usage = usage,
        test = { test().also { usage = usageWords(context) } },
    )
}

/** What the model used, in words, or null if it never ran this week. */
private fun usageWords(context: Context): String? {
    val week = LocalUsage.lastWeek(context)
    if (week.runs == 0) return null
    val battery = LocalUsage.batteryWh(context)
    fun words(u: UsageLog.Usage): String {
        val percent = u.batteryPercent(battery)
        val share = if (percent < 0.1) "under 0.1 %" else "about ${"%.1f".format(percent)} %"
        val time = if (u.ms < 60_000) "${(u.ms + 500) / 1000} s" else "${u.ms / 60_000} min ${u.ms / 1000 % 60} s"
        return "${u.runs} ${if (u.runs == 1) "answer" else "answers"}, $time of computing, $share of a full battery"
    }
    return "Today: ${words(LocalUsage.today(context))}.\nLast 7 days: ${words(week)}."
}

@Composable
internal fun LocalModelContent(
    state: State,
    error: String?,
    download: (mobile: Boolean) -> Unit,
    delete: () -> Unit,
    memory: MemoryMode,
    setMemory: (MemoryMode) -> Unit,
    usage: String?,
    test: suspend () -> String,
) {
    Section("Model on this phone") {
        Hint("Gemma 4 E2B, by Google, run by Inkey itself: it works offline and in every app, and your text stays on the phone.")
        when (state) {
            State.Missing, is State.Failed -> {
                Hint("2.6 GB to download from Hugging Face, over Wi-Fi unless you allow mobile data. You can leave Inkey meanwhile.")
                Button(onClick = { download(false) }) { Text("Download") }
            }
            is State.Downloading -> {
                val percent = state.progress?.let { " ${(it * 100).toInt()} %" }.orEmpty()
                val waiting = if (state.mobile) "Waiting for a connection…" else "Waiting for Wi-Fi…"
                Text(if (state.waiting) "$waiting$percent" else "Downloading…$percent", color = InkeyColors.Text, fontSize = 14.sp)
                if (state.progress != null) {
                    LinearProgressIndicator(progress = { state.progress }, modifier = Modifier.fillMaxWidth())
                } else {
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                }
                val offerMobile = state.waiting && !state.mobile
                if (offerMobile) {
                    val restart = if ((state.progress ?: 0f) > 0f) " The download starts again from zero." else ""
                    Hint("Mobile data would use 2.6 GB of your plan. It pauses while roaming.$restart")
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (offerMobile) Button(onClick = { download(true) }) { Text("Download on mobile data") }
                    TextButton(onClick = delete) { Text("Cancel") }
                }
            }
            State.Checking -> Text("Checking the file…", color = InkeyColors.Text, fontSize = 14.sp)
            State.Installed -> {
                Text("Keep it in memory", color = InkeyColors.Text, fontSize = 16.sp)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    MemoryMode.entries.forEach {
                        FilterChip(selected = it == memory, onClick = { setMemory(it) }, label = { Text(it.label) })
                    }
                }
                Hint(memory.note)
                usage?.let {
                    Text(it, color = InkeyColors.Text, fontSize = 14.sp)
                    Hint("The battery share is a rough estimate: it assumes the chip draws ${UsageLog.WATTS.toInt()} W while computing.")
                }
                TestRow(test) {
                    TextButton(onClick = delete) { Text("Delete") }
                }
            }
        }
        (error ?: (state as? State.Failed)?.reason)?.let { Text(it, color = InkeyColors.Recording, fontSize = 14.sp) }
    }
}

@Composable
private fun GeminiNanoSection(model: PhoneModel, test: suspend () -> String) {
    val scope = rememberCoroutineScope()
    var status by remember { mutableStateOf<String?>(null) }
    Section("Gemini Nano") {
        Hint("Built into some phones. It works here, in Inkey's own screen, but not while you type in other apps.")
        TestRow(test) {
            TextButton(onClick = {
                status = "Checking…"
                scope.launch { status = runCatching { model.status() }.getOrElse { NanoCleanup.describe(it) } }
            }) { Text("Check") }
            TextButton(onClick = {
                status = "Downloading…"
                scope.launch { status = runCatching { model.download() ?: "Downloaded" }.getOrElse { NanoCleanup.describe(it) } }
            }) { Text("Download") }
        }
        status?.let { Text(it, color = InkeyColors.Text, fontSize = 14.sp) }
    }
}

/** A Test button with [others] next to it, and the answer below. */
@Composable
internal fun TestRow(test: suspend () -> String, others: @Composable () -> Unit) {
    val scope = rememberCoroutineScope()
    var running by remember { mutableStateOf(false) }
    var result by remember { mutableStateOf<String?>(null) }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Button(enabled = !running, onClick = {
            running = true
            result = "Correcting: $SAMPLE"
            scope.launch {
                result = test()
                running = false
            }
        }) { Text("Test") }
        others()
    }
    result?.let { Text(it, color = InkeyColors.Text, fontSize = 14.sp) }
}
