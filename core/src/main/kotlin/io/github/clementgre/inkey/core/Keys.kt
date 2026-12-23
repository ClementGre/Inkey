package io.github.clementgre.inkey.core

import io.github.clementgre.inkey.core.Dir.BOTTOM
import io.github.clementgre.inkey.core.Dir.BOTTOM_LEFT
import io.github.clementgre.inkey.core.Dir.BOTTOM_RIGHT
import io.github.clementgre.inkey.core.Dir.CENTER
import io.github.clementgre.inkey.core.Dir.LEFT
import io.github.clementgre.inkey.core.Dir.RIGHT
import io.github.clementgre.inkey.core.Dir.TOP
import io.github.clementgre.inkey.core.Dir.TOP_LEFT
import io.github.clementgre.inkey.core.Dir.TOP_RIGHT

/* Keys and helpers shared by every layout and page. */

const val NBSP = "\u00A0"

/** Narrow no-break space: French typography before ; ! ? */
const val NNBSP = "\u202F"

/** A gesture that types [s] and shows [display]. */
internal fun txt(s: String, display: String = s) = Gesture(KeyAction.Text(s), KeyLabel(display))

/** Same, drawn dimmer: symbols as opposed to letters. */
internal fun sym(s: String, display: String = s) = Gesture(KeyAction.Text(s), KeyLabel(display), muted = true)

internal fun iconGesture(action: KeyAction, icon: KeyIcon) = Gesture(action, KeyLabel(icon = icon))

/** A key typing [center], with optional swipes. */
internal fun keyOf(
    center: Gesture,
    tl: Gesture? = null,
    t: Gesture? = null,
    tr: Gesture? = null,
    l: Gesture? = null,
    r: Gesture? = null,
    bl: Gesture? = null,
    b: Gesture? = null,
    br: Gesture? = null,
    style: KeyStyle = KeyStyle.LETTER,
    longPress: KeyAction? = null,
    longPressLabel: String? = null,
): Key {
    val map = linkedMapOf(CENTER to center)
    listOf(TOP_LEFT to tl, TOP to t, TOP_RIGHT to tr, LEFT to l, RIGHT to r, BOTTOM_LEFT to bl, BOTTOM to b, BOTTOM_RIGHT to br)
        .forEach { (d, g) -> if (g != null) map[d] = g }
    return Key(map, style = style, longPress = longPress, longPressLabel = longPressLabel)
}

/** Tap deletes a character (held: repeats); swipe left deletes a word, right the word after. */
val BACKSPACE_KEY = Key(
    gestures = mapOf(
        CENTER to iconGesture(KeyAction.Backspace, KeyIcon.BACKSPACE),
        LEFT to Gesture(KeyAction.DeleteWordBefore, null),
        RIGHT to Gesture(KeyAction.DeleteWordAfter, null),
    ),
    style = KeyStyle.CONTROL,
    repeatable = true,
)

val ENTER_KEY = Key(
    gestures = mapOf(CENTER to iconGesture(KeyAction.Enter, KeyIcon.ENTER)),
    style = KeyStyle.ACCENT,
    longPress = KeyAction.NewLine,
)

/** Tap starts dictation; long-press switches the dictation language (French / English). */
val MIC_KEY = Key(
    gestures = mapOf(CENTER to iconGesture(KeyAction.Mic, KeyIcon.MIC)),
    style = KeyStyle.CONTROL,
    longPress = KeyAction.SwitchDictationLanguage,
)

/**
 * The space bar: slide sideways to move the cursor. With [nonBreaking], swipe up types a
 * no-break space (before : and inside « ») and swipe down a narrow one (before ; ! ?).
 */
internal fun spaceBar(weight: Float, label: String = "FR · EN", nonBreaking: Boolean = true): Key {
    val gestures = linkedMapOf(CENTER to Gesture(KeyAction.Space, KeyLabel(label)))
    if (nonBreaking) {
        gestures[TOP] = Gesture(KeyAction.Text(NBSP), KeyLabel("⍽"), muted = true)
        gestures[BOTTOM] = Gesture(KeyAction.Text(NNBSP), KeyLabel("⍽"), muted = true)
    }
    return Key(gestures, style = KeyStyle.SPACE, weight = weight, slide = SlideMode.CURSOR)
}

// ---------------------------------------------------------------- the 6×4 grid's side keys

/** The side column (backspace, shift, enter, 123) is as wide as the letter columns. */
internal const val SIDE6 = 1f

internal val BACKSPACE6 = BACKSPACE_KEY.copy(weight = SIDE6)
/** As wide as a letter, like every key but the space bar. */
internal val MIC6 = MIC_KEY
/** Enter, with the clipboard on its swipes: ↑ copy, ↓ paste, ← clipboard history. */
internal val ENTER6 = ENTER_KEY.copy(
    weight = SIDE6,
    gestures = ENTER_KEY.gestures + mapOf(
        TOP to Gesture(KeyAction.Copy, KeyLabel(icon = KeyIcon.COPY)),
        BOTTOM to Gesture(KeyAction.Paste, KeyLabel(icon = KeyIcon.PASTE)),
        LEFT to Gesture(KeyAction.Clipboard, KeyLabel(icon = KeyIcon.CLIPBOARD)),
    ),
)

/** Tap: shift once, tap again: caps lock, third tap: off. Swipe down: off. Long-press: Greek page. */
internal val SHIFT6 = Key(
    gestures = mapOf(
        CENTER to iconGesture(KeyAction.ShiftCycle, KeyIcon.SHIFT),
        BOTTOM to Gesture(KeyAction.ShiftOff, null),
    ),
    style = KeyStyle.CONTROL,
    weight = SIDE6,
    longPress = KeyAction.Greek,
)

/**
 * Tap switches letters / numbers (or back to letters from any other page). Swipes: ← emoji page,
 * → Greek and maths page (the same swipe again comes back); diagonals select all, cut, undo, redo.
 * Long-press: settings. Copy, paste and clipboard history are on the enter key.
 * As wide as a letter; its side swipes show as small hints.
 */
internal fun pageKey6(label: String) = Key(
    gestures = mapOf(
        CENTER to Gesture(KeyAction.ToggleNumeric, KeyLabel(label)),
        LEFT to Gesture(KeyAction.Emoji, KeyLabel(icon = KeyIcon.EMOJI)),
        RIGHT to Gesture(KeyAction.Greek, KeyLabel("αβ")),
        TOP_LEFT to Gesture(KeyAction.SelectAll, null),
        TOP_RIGHT to Gesture(KeyAction.Cut, null),
        BOTTOM_LEFT to Gesture(KeyAction.Undo, null),
        BOTTOM_RIGHT to Gesture(KeyAction.Redo, null),
    ),
    style = KeyStyle.CONTROL,
    weight = SIDE6,
    longPress = KeyAction.Settings,
)

internal val SPACE6 = spaceBar(2f)
