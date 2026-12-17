package io.github.clementgre.inkey.ui

import android.view.inputmethod.EditorInfo
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.cash.paparazzi.DeviceConfig
import app.cash.paparazzi.Paparazzi
import io.github.clementgre.inkey.core.PageKind
import io.github.clementgre.inkey.core.FRAPPE_FLUIDE
import io.github.clementgre.inkey.core.Gesture
import io.github.clementgre.inkey.core.KeyAction
import io.github.clementgre.inkey.core.ShiftState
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

    @Test fun inkeyNumeric() = shot { page = PageKind.NUMERIC }

    @Test fun inkeyGreek() = shot { page = PageKind.GREEK }

    @Test fun inkeyEmoji() = shot { page = PageKind.EMOJI }

    @Test fun frappeFluide() = shot { layout = FRAPPE_FLUIDE }
}
