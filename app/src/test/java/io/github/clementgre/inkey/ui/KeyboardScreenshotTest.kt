package io.github.clementgre.inkey.ui

import android.view.inputmethod.EditorInfo
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AlternateEmail
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.cash.paparazzi.DeviceConfig
import app.cash.paparazzi.Paparazzi
import com.android.resources.Density
import io.github.clementgre.inkey.core.PageKind
import io.github.clementgre.inkey.core.FRAPPE_FLUIDE
import io.github.clementgre.inkey.core.Gesture
import io.github.clementgre.inkey.core.KeyAction
import io.github.clementgre.inkey.core.ShiftState
import io.github.clementgre.inkey.core.ShortcutCompletions
import io.github.clementgre.inkey.ime.KeyboardState
import org.junit.Rule
import org.junit.Test

/** Renders the key grid on the JVM so the design can be reviewed without a phone. */
class KeyboardScreenshotTest {
    @get:Rule
    val paparazzi = Paparazzi(deviceConfig = DeviceConfig.PIXEL_6, showSystemUi = false)

    private val noop = object : KeyHandler {
        override fun onGesture(gesture: Gesture) = Unit
        override fun onAction(action: KeyAction) = Unit
        override fun onCursor(steps: Int) = Unit
        override fun onPress() = Unit
    }

    private fun shot(configure: KeyboardState.() -> Unit) {
        val state = KeyboardState().apply(configure)
        paparazzi.snapshot {
            Column(Modifier.fillMaxWidth().background(InkeyColors.Background)) {
                Box(Modifier.fillMaxWidth().height(44.dp))
                KeyGrid(state, noop, state.prefs.keyHeightDp.dp)
            }
        }
    }

    @Test fun inkeyMain() = shot { enterAction = EditorInfo.IME_ACTION_SEND }

    @Test fun inkeyShift() = shot { shift = ShiftState.ONCE }

    @Test fun learnMode() = shot { prefs = prefs.copy(learnMode = true) }

    @Test fun learnModeShift() = shot { prefs = prefs.copy(learnMode = true); shift = ShiftState.ONCE }

    /** Learn mode while swiping up on h: the j about to be typed fills the key. */
    @Test fun learnModeSwiping() {
        val h = io.github.clementgre.inkey.core.INKEY_CENTRE.main.rows[2][2]
        paparazzi.snapshot {
            Box(Modifier.width(68.dp).height(56.dp).background(InkeyColors.LetterPressed)) {
                LearnLabels(h, ShiftState.OFF, io.github.clementgre.inkey.core.Dir.TOP)
            }
        }
    }

    @Test fun inkeyNumeric() = shot { page = PageKind.NUMERIC }

    @Test fun inkeyGreek() = shot { page = PageKind.GREEK }

    @Test fun inkeyEmoji() = shot { page = PageKind.EMOJI }

    private val noPick = object : SuggestionHandler {
        override fun onWord(word: String) = Unit
        override fun onForget(word: String) = Unit
        override fun onPhrase(text: String) = Unit
        override fun onCompletion(completion: ShortcutCompletions.Completion) = Unit
        override fun onEmoji(emoji: String) = Unit
    }

    private fun strip(configure: KeyboardState.() -> Unit) {
        val state = KeyboardState().apply(configure)
        paparazzi.snapshot {
            Column(Modifier.fillMaxWidth().background(InkeyColors.Background)) {
                Row(Modifier.fillMaxWidth().height(STRIP_HEIGHT).padding(horizontal = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (state.selected) Rewrites(state.rewrites, state.rewriting, {}, {}) {} else Words(state, noPick)
                    StripIcon(Icons.Outlined.AlternateEmail, "Firefox Relay") {}
                    StripIcon(Icons.Outlined.Shield, "Bitwarden") {}
                }
                KeyGrid(state, noop, state.prefs.keyHeightDp.dp)
            }
        }
    }

    @Test fun suggestedWords() = strip { suggestions = listOf("suis", "ne", "veux") }

    @Test fun suggestedEmoji() = strip {
        suggestions = listOf("à", "et", "de")
        emojiSuggestions = listOf("🎂", "🥳")
    }

    /** A 360 dp wide phone, the narrowest in use. */
    private fun narrow(configure: KeyboardState.() -> Unit) {
        paparazzi.unsafeUpdateConfig(DeviceConfig.PIXEL_6.copy(density = Density.XXHIGH, xdpi = 480, ydpi = 480))
        strip(configure)
    }

    @Test fun narrowLongWords() = narrow {
        suggestions = listOf("malheureusement", "professionnellement", "anticonstitutionnellement")
        emojiSuggestions = listOf("🎂")
    }

    @Test fun narrowLongEnding() = narrow {
        ending = "qu'on pourrait se retrouver demain midi devant la gare si tu es toujours disponible."
        suggestions = listOf("que", "de", "si")
    }

    @Test fun rewriteSelection() = strip { selected = true }

    @Test fun suggestedMath() = strip { mathAnswer = "72" }

    @Test fun suggestedShortcut() = strip {
        completion = ShortcutCompletions.Completion(3, "12 rue des Lilas, 69003 Lyon")
        suggestions = listOf("adresse", "adresses", "adroit")
    }

    @Test fun suggestedEnding() = strip {
        ending = "qu'on se voit demain midi."
        suggestions = listOf("que", "de", "si")
    }

    @Test fun frappeFluide() = shot { layout = FRAPPE_FLUIDE }
}
