package io.github.clementgre.inkey.settings

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.clementgre.inkey.core.GestureGuide
import io.github.clementgre.inkey.core.PageKind
import io.github.clementgre.inkey.core.layoutById
import io.github.clementgre.inkey.ui.InkeyColors

/** Every swipe and long-press of the current layout, key by key, read from the layout itself. */
@Composable
internal fun GestureGuideSection(prefs: KeyboardPrefs) {
    val layout = layoutById(prefs.layoutId)
    var kind by rememberSaveable { mutableStateOf(PageKind.MAIN) }
    val pages = listOf(PageKind.MAIN to "Letters", PageKind.NUMERIC to "Numbers", PageKind.GREEK to "Greek", PageKind.EMOJI to "Emoji")

    Section("Gestures on ${layout.name}") {
        Text(
            "Swipes are drawn on the keys. Hold is a long-press (${prefs.longPressMs} ms, set in Layout and keys).",
            color = InkeyColors.Hint,
            fontSize = 14.sp,
        )
        SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
            pages.forEachIndexed { i, (k, name) ->
                SegmentedButton(
                    selected = kind == k,
                    onClick = { kind = k },
                    shape = SegmentedButtonDefaults.itemShape(i, pages.size),
                ) { Text(name, fontSize = 12.sp, maxLines = 1) }
            }
        }
        Column {
            GestureGuide.of(layout.page(kind)).forEach { key ->
                Row(Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
                    Text(
                        key.name,
                        color = InkeyColors.Text,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Medium,
                        modifier = Modifier.width(76.dp),
                    )
                    Text(
                        key.entries.joinToString("   ") { "${it.gesture} ${it.result}" },
                        color = InkeyColors.Hint,
                        fontSize = 14.sp,
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
    }
}
