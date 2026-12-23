package io.github.clementgre.inkey.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest

private const val FLASH_MS = 90L

/**
 * A touch target that lights up and shrinks a little under the finger, then fades back. The light
 * stays at least [FLASH_MS], as a quick tap can start and end between two frames.
 */
internal fun Modifier.pressable(
    shape: Shape,
    color: Color = Color.Transparent,
    longClickLabel: String? = null,
    onLongClick: (() -> Unit)? = null,
    onClick: () -> Unit,
): Modifier = composed {
    val source = remember { MutableInteractionSource() }
    var pressed by remember { mutableStateOf(false) }
    LaunchedEffect(source) {
        source.interactions.collectLatest {
            if (it is PressInteraction.Press) {
                pressed = true
            } else if (it is PressInteraction.Release || it is PressInteraction.Cancel) {
                pressed = true
                delay(FLASH_MS)
                pressed = false
            }
        }
    }
    val fill by animateColorAsState(if (pressed) InkeyColors.ChipPressed else color, tween(if (pressed) 0 else 220), label = "press")
    val size by animateFloatAsState(if (pressed) 0.94f else 1f, tween(if (pressed) 40 else 160), label = "press size")
    scale(size).clip(shape).background(fill)
        .combinedClickable(source, indication = null, onLongClickLabel = longClickLabel, onLongClick = onLongClick, onClick = onClick)
}

/** [text] in full within [maxWidth]: smaller when it's long, then on two lines, and cut only as a last resort. */
@Composable
internal fun FitText(text: String, maxWidth: Dp, largest: Float, modifier: Modifier = Modifier) {
    val measurer = rememberTextMeasurer()
    val width = with(LocalDensity.current) { maxWidth.roundToPx() }.coerceAtLeast(1)
    val (size, lines) = remember(measurer, text, width, largest) { fit(measurer, text, width, largest) }
    Text(text, modifier.widthIn(max = maxWidth), color = InkeyColors.Text, style = fitStyle(size), maxLines = lines, softWrap = lines > 1, overflow = TextOverflow.Ellipsis)
}

private fun fitStyle(size: Float) = TextStyle(
    fontSize = size.sp,
    lineHeight = (size * 1.15f).sp,
    textAlign = TextAlign.Center,
    platformStyle = PlatformTextStyle(includeFontPadding = false),
)

private fun fit(measurer: TextMeasurer, text: String, width: Int, largest: Float): Pair<Float, Int> {
    // Breaking a lone word in two reads worse than small letters.
    val smallestLine = if (' ' in text) 11f else 8f
    sizes(largest, smallestLine).firstOrNull {
        measurer.measure(text, fitStyle(it), softWrap = false, maxLines = 1).size.width <= width
    }?.let { return it to 1 }
    val twoLines = sizes(12f, 9f).firstOrNull {
        !measurer.measure(text, fitStyle(it), maxLines = 2, constraints = Constraints(maxWidth = width)).hasVisualOverflow
    }
    return (twoLines ?: 9f) to 2
}

private fun sizes(from: Float, to: Float) = generateSequence(from) { it - 0.5f }.takeWhile { it >= to }
