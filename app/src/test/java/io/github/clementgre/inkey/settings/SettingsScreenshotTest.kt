package io.github.clementgre.inkey.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import app.cash.paparazzi.DeviceConfig
import app.cash.paparazzi.Paparazzi
import io.github.clementgre.inkey.ai.CloudFormat
import io.github.clementgre.inkey.ai.LocalModelFile.State
import io.github.clementgre.inkey.ai.MemoryMode
import io.github.clementgre.inkey.core.LearnedWords.Entry
import io.github.clementgre.inkey.ui.InkeyColors
import org.junit.Rule
import org.junit.Test
import java.time.LocalDate

/** Renders the settings menu and the pages that need no phone service. */
class SettingsScreenshotTest {
    @get:Rule
    val paparazzi = Paparazzi(deviceConfig = DeviceConfig.PIXEL_6, showSystemUi = false)

    private fun shot(content: @Composable () -> Unit) = paparazzi.snapshot {
        MaterialTheme(colorScheme = darkColorScheme(background = InkeyColors.Background, primary = InkeyColors.Accent)) {
            Box(Modifier.fillMaxSize().background(InkeyColors.Background)) { content() }
        }
    }

    private fun page(page: SettingsPage) = shot { SettingsSubpage(page, KeyboardPrefs(), {}, {}) }

    @Test fun menu() = shot { SettingsMenu(rememberScrollState(), {}, null) }

    @Test fun keyboard() = page(SettingsPage.KEYBOARD)

    @Test fun typing() = page(SettingsPage.TYPING)

    @Test fun suggestions() = page(SettingsPage.SUGGESTIONS)

    @Test fun dictation() = page(SettingsPage.DICTATION)

    @Test fun ai() = page(SettingsPage.AI)

    @Test fun backup() = shot {
        Column {
            BackupContent({}, {}, Backup(LocalDate.of(2026, 12, 23), mapOf("shortcuts" to """[{"t":"@@","e":"me@example.com"}]"""), "\tParis\t4\n\tsalut\t2\n"), {}, {}, null)
        }
    }

    @Test fun learnedWords() = shot {
        val new = listOf(Entry("Zorblax", 14), Entry("Inkey", 3, byHand = true), Entry("tkt", 9))
        LearnedWordsContent(WordLists(new, listOf(Entry("voiy", 1)), listOf(Entry("de", 210)), listOf("beurk")), {}) {}
    }

    @Test fun aiModelsMissing() = shot {
        Column {
            LocalModelContent(State.Missing, null, {}, {}, MemoryMode.BALANCED, {}, null) { "" }
            CloudContent(null, true, {}, { _, _, _ -> }, {}, {}) { "" }
        }
    }

    @Test fun aiModelWaiting() = shot {
        Column {
            LocalModelContent(State.Downloading(null, waiting = true, mobile = false), null, {}, {}, MemoryMode.BALANCED, {}, null) { "" }
            LocalModelContent(State.Downloading(0.42f, waiting = true, mobile = false), null, {}, {}, MemoryMode.BALANCED, {}, null) { "" }
            LocalModelContent(State.Downloading(0.42f, waiting = true, mobile = true), null, {}, {}, MemoryMode.BALANCED, {}, null) { "" }
        }
    }

    @Test fun aiOnlineModel() = shot { CloudContent(Provider(CloudFormat.OPENAI, "api.mistral.ai", "mistral-small-latest"), true, {}, { _, _, _ -> }, {}, {}) { "" } }

    @Test fun aiModelsReady() = shot {
        Column {
            LocalModelContent(State.Downloading(0.42f, waiting = false, mobile = false), null, {}, {}, MemoryMode.BALANCED, {}, null) { "" }
            LocalModelContent(State.Installed, null, {}, {}, MemoryMode.ALWAYS, {}, "Today: 12 answers, 41 s of computing, about 0.3 % of a full battery.\nLast 7 days: 58 answers, 3 min 20 s of computing, about 1.6 % of a full battery.") { "" }
        }
    }
}
