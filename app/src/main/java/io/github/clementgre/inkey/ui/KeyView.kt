package io.github.clementgre.inkey.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.clementgre.inkey.core.Dir
import io.github.clementgre.inkey.core.Gesture
import io.github.clementgre.inkey.core.Gestures
import io.github.clementgre.inkey.core.Key
import io.github.clementgre.inkey.core.KeyAction
import io.github.clementgre.inkey.core.KeyIcon
import io.github.clementgre.inkey.core.KeyStyle
import io.github.clementgre.inkey.core.ShiftState
import io.github.clementgre.inkey.core.SlideMode
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Callbacks from a key to the keyboard. */
interface KeyHandler {
    fun onGesture(gesture: Gesture)
    fun onAction(action: KeyAction)
    fun onCursor(steps: Int)
    fun onPress()
}

private const val REPEAT_MS = 60L
private const val FAST_REPEAT_MS = 18L
private const val FAST_AFTER_MS = 1_500L

@Composable
fun KeyView(
    key: Key,
    shift: ShiftState,
    enterIcon: ImageVector,
    handler: KeyHandler,
    modifier: Modifier = Modifier,
    accentOverride: Boolean = false,
    longPressMs: Long = 200,
    minSwipeDp: Int = 16,
    learn: Boolean = false,
) {
    // null = not pressed; otherwise where the finger would end the gesture right now.
    var active by remember { mutableStateOf<Dir?>(null) }
    val currentKey by rememberUpdatedState(key)
    val h by rememberUpdatedState(handler)
    val density = LocalDensity.current
    val minSwipe = with(density) { minSwipeDp.dp.toPx() }
    val holdMs by rememberUpdatedState(longPressMs)
    val slideStep = with(density) { 9.dp.toPx() }

    val (base, pressed) = when {
        key.style == KeyStyle.ACCENT || accentOverride -> InkeyColors.AccentKey to InkeyColors.AccentKeyPressed
        key.style == KeyStyle.LETTER -> InkeyColors.Letter to InkeyColors.LetterPressed
        else -> InkeyColors.Control to InkeyColors.ControlPressed
    }
    val bg by animateColorAsState(if (active != null) pressed else base, tween(if (active != null) 0 else 140), label = "key")

    Box(
        modifier
            .padding(horizontal = 2.5.dp, vertical = 3.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(bg)
            .pointerInput(Unit) {
                coroutineScope {
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        down.consume()
                        val k = currentKey
                        h.onPress()
                        active = Dir.CENTER
                        var consumedByHold = false
                        var sliding = false
                        var slideOrigin = down.position.x

                        val holdJob = launch {
                            delay(holdMs)
                            if (active != Dir.CENTER || sliding) return@launch
                            val center = k.center?.action
                            if (k.repeatable && center != null) {
                                consumedByHold = true
                                // Two speeds: steady at first, then much faster after a second and a half.
                                var held = 0L
                                while (true) {
                                    h.onAction(center)
                                    val step = if (held < FAST_AFTER_MS) REPEAT_MS else FAST_REPEAT_MS
                                    delay(step)
                                    held += step
                                }
                            } else if (k.longPress != null) {
                                consumedByHold = true
                                h.onPress()
                                h.onAction(k.longPress!!)
                            }
                        }

                        while (true) {
                            val event = awaitPointerEvent()
                            val change = event.changes.firstOrNull { it.id == down.id } ?: break
                            if (!change.pressed) {
                                change.consume()
                                break
                            }
                            val dx = change.position.x - down.position.x
                            val dy = change.position.y - down.position.y
                            if (k.slide == SlideMode.CURSOR) {
                                // Vertical swipes on the space bar type its no-break spaces; sideways slides move the cursor.
                                if (!sliding && !consumedByHold && kotlin.math.abs(dy) > minSwipe && kotlin.math.abs(dy) > kotlin.math.abs(dx)) {
                                    val d = if (dy < 0) Dir.TOP else Dir.BOTTOM
                                    if (k.gestures[d] != null && d != active) {
                                        active = d
                                        holdJob.cancel()
                                    }
                                } else if (!sliding && kotlin.math.abs(dx) > minSwipe && active == Dir.CENTER) {
                                    sliding = true
                                    holdJob.cancel()
                                    slideOrigin = change.position.x
                                }
                                if (sliding) {
                                    val steps = ((change.position.x - slideOrigin) / slideStep).toInt()
                                    if (steps != 0) {
                                        h.onCursor(steps)
                                        slideOrigin += steps * slideStep
                                    }
                                }
                            } else if (!consumedByHold) {
                                val d = Gestures.direction(dx, dy, minSwipe, k.hasDiagonals)
                                if (d != active) {
                                    active = d
                                    if (d != Dir.CENTER) holdJob.cancel()
                                }
                            }
                            change.consume()
                        }
                        holdJob.cancel()
                        val dir = active ?: Dir.CENTER
                        active = null
                        if (!consumedByHold && !sliding) k.resolve(dir)?.let { h.onGesture(it) }
                    }
                }
            },
    ) {
        if (learn && key.style == KeyStyle.LETTER) LearnLabels(key, shift, active) else KeyLabels(key, shift, enterIcon, active)
    }
}

@Composable
private fun KeyLabels(key: Key, shift: ShiftState, enterIcon: ImageVector, active: Dir?) {
    val swiping = active != null && active != Dir.CENTER
    key.longPressLabel?.let { digit ->
        Box(Modifier.fillMaxSize().padding(horizontal = 6.dp, vertical = 4.dp), contentAlignment = Alignment.TopStart) {
            Text(digit, color = InkeyColors.HintMuted, fontSize = 9.sp, style = TextStyle(platformStyle = PlatformTextStyle(includeFontPadding = false)))
        }
    }
    for ((dir, gesture) in key.gestures) {
        val label = gesture.label ?: continue
        val isActive = dir == active && swiping
        val align = when (dir) {
            Dir.CENTER -> Alignment.Center
            Dir.TOP_LEFT -> Alignment.TopStart
            Dir.TOP -> Alignment.TopCenter
            Dir.TOP_RIGHT -> Alignment.TopEnd
            Dir.LEFT -> Alignment.CenterStart
            Dir.RIGHT -> Alignment.CenterEnd
            Dir.BOTTOM_LEFT -> Alignment.BottomStart
            Dir.BOTTOM -> Alignment.BottomCenter
            Dir.BOTTOM_RIGHT -> Alignment.BottomEnd
        }
        val isCenter = dir == Dir.CENTER
        // Side icons on a control key (123, enter) stay small and near the edge, clear of its label.
        val tight = key.style != KeyStyle.LETTER && key.style != KeyStyle.SPACE &&
            (key.gestures[Dir.LEFT]?.label?.icon != null || key.gestures[Dir.RIGHT]?.label?.icon != null)
        val color = when {
            isActive -> InkeyColors.Accent
            isCenter && swiping -> InkeyColors.HintMuted
            isCenter -> InkeyColors.Text
            gesture.action.isShift() && shift != ShiftState.OFF -> InkeyColors.Accent
            gesture.muted -> InkeyColors.HintMuted
            else -> InkeyColors.Hint
        }
        Box(Modifier.fillMaxSize().padding(horizontal = if (tight) 3.dp else 6.dp, vertical = 4.dp), contentAlignment = align) {
            val icon = when {
                gesture.action == KeyAction.Enter -> enterIcon
                gesture.action.isShift() && shift == ShiftState.LOCKED -> KeyIcon.CAPS_LOCK.vector()
                else -> label.icon?.vector()
            }
            if (icon != null) {
                Icon(icon, contentDescription = null, tint = color, modifier = Modifier.size(if (tight && !isCenter && !isActive) 9.dp else iconSize(isCenter, isActive)))
            } else {
                val text = label.text.orEmpty().let { if (gesture.action is KeyAction.Text) shift.apply(it) else it }
                val size = when {
                    tight && !isCenter && !isActive -> 8.sp
                    else -> textSize(key, isCenter, isActive, text)
                }
                Text(
                    text = text,
                    color = color,
                    fontSize = size,
                    // Tight line boxes so hints above and below don't collide with the letter on short keys.
                    style = TextStyle(
                        lineHeight = size,
                        platformStyle = PlatformTextStyle(includeFontPadding = false),
                        lineHeightStyle = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.Both),
                    ),
                    fontWeight = if (isCenter && key.style == KeyStyle.LETTER) FontWeight.Medium else FontWeight.Normal,
                    maxLines = 1,
                    softWrap = false,
                )
            }
        }
    }
}

/** A single letter a–z (or its capital): what learn mode shows on the swipes. */
private fun Gesture.isLetter(): Boolean =
    (action as? KeyAction.Text)?.text?.singleOrNull()?.let { it in 'a'..'z' } == true

/**
 * Learn mode, on letter keys: the tap letter and the swiped letters, big and white, each on the side
 * it's swiped towards. Accents, symbols and digits are hidden but still typed. While swiping, the
 * character about to be typed (letter or not) fills the key.
 */
@Composable
internal fun LearnLabels(key: Key, shift: ShiftState, active: Dir?) {
    val swiping = active != null && active != Dir.CENTER
    val chosen = active?.let { key.gestures[it] }?.takeIf { swiping }
    if (chosen != null) {
        val text = (chosen.action as? KeyAction.Text)?.text?.let(shift::apply) ?: chosen.label?.text.orEmpty()
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text(text, color = InkeyColors.Accent, fontSize = 30.sp, fontWeight = FontWeight.Bold, style = tight(30.sp), maxLines = 1, softWrap = false)
        }
        return
    }
    val hasTop = key.gestures[Dir.TOP]?.isLetter() == true
    for ((dir, gesture) in key.gestures) {
        if (dir != Dir.CENTER && !gesture.isLetter()) continue
        val text = shift.apply((gesture.action as? KeyAction.Text)?.text ?: continue)
        val center = dir == Dir.CENTER
        val size = if (center) 21.sp else 16.sp
        val align = when (dir) {
            Dir.CENTER -> Alignment.Center
            Dir.TOP -> Alignment.TopCenter
            Dir.BOTTOM -> Alignment.BottomCenter
            Dir.LEFT -> Alignment.CenterStart
            Dir.RIGHT -> Alignment.CenterEnd
            Dir.TOP_LEFT -> Alignment.TopStart
            Dir.TOP_RIGHT -> Alignment.TopEnd
            Dir.BOTTOM_LEFT -> Alignment.BottomStart
            Dir.BOTTOM_RIGHT -> Alignment.BottomEnd
        }
        // Under a top letter, the tap letter and its side letters move to the lower part of the key.
        val low = hasTop && (dir == Dir.CENTER || dir == Dir.LEFT || dir == Dir.RIGHT)
        val place = if (!low) align else when (dir) {
            Dir.LEFT -> Alignment.BottomStart
            Dir.RIGHT -> Alignment.BottomEnd
            else -> Alignment.BottomCenter
        }
        Box(Modifier.fillMaxSize().padding(start = 6.dp, end = 6.dp, top = 2.dp, bottom = if (low) 4.dp else 2.dp), contentAlignment = place) {
            Text(
                text,
                color = InkeyColors.Text,
                fontSize = size,
                fontWeight = if (center) FontWeight.Medium else FontWeight.SemiBold,
                style = tight(size),
                maxLines = 1,
                softWrap = false,
            )
        }
    }
}

private fun tight(size: TextUnit) = TextStyle(
    lineHeight = size,
    platformStyle = PlatformTextStyle(includeFontPadding = false),
    lineHeightStyle = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.Both),
)

private fun KeyAction.isShift() = this == KeyAction.ShiftUp || this == KeyAction.ShiftCycle

private fun iconSize(center: Boolean, active: Boolean): Dp = when {
    center -> 22.dp
    active -> 18.dp
    else -> 12.dp
}

private fun textSize(key: Key, center: Boolean, active: Boolean, text: String): TextUnit = when {
    center && key.style == KeyStyle.SPACE -> 11.sp
    center && key.style != KeyStyle.LETTER -> 14.sp
    center -> if (text.length > 1) 17.sp else 21.sp
    active -> 18.sp
    text.length > 1 -> 9.sp
    else -> 10.5.sp
}
