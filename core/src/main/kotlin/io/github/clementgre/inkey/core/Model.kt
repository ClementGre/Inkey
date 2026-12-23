package io.github.clementgre.inkey.core

/** The nine places a finger can end a gesture on a key: a tap, or a swipe in one of eight directions. */
enum class Dir { CENTER, TOP_LEFT, TOP, TOP_RIGHT, LEFT, RIGHT, BOTTOM_LEFT, BOTTOM, BOTTOM_RIGHT }

/** What a gesture does. The Android side interprets these; the core never touches the system. */
sealed interface KeyAction {
    data class Text(val text: String) : KeyAction

    data object Backspace : KeyAction
    data object DeleteWordBefore : KeyAction
    data object DeleteWordAfter : KeyAction
    data object Space : KeyAction
    data object Enter : KeyAction
    data object NewLine : KeyAction

    /** OFF → ONCE → LOCKED. */
    data object ShiftUp : KeyAction
    data object ShiftOff : KeyAction

    /** OFF → ONCE → LOCKED → OFF, for a dedicated shift key. */
    data object ShiftCycle : KeyAction

    data object ToggleNumeric : KeyAction

    data object CursorLeft : KeyAction
    data object CursorRight : KeyAction
    data object SelectAll : KeyAction
    data object Copy : KeyAction
    data object Cut : KeyAction
    data object Paste : KeyAction
    data object Undo : KeyAction
    data object Redo : KeyAction

    data object Mic : KeyAction
    data object SwitchDictationLanguage : KeyAction

    /** Emoji page on and off. */
    data object Emoji : KeyAction

    /** The full, searchable emoji list. */
    data object EmojiAll : KeyAction

    /** Greek and maths page on and off. */
    data object Greek : KeyAction
    data object Clipboard : KeyAction

    /** Offers [emoji] in each skin tone. */
    data class SkinTones(val emoji: String) : KeyAction
    data object OpenBitwarden : KeyAction
    data object Settings : KeyAction
}

/** Icons are named here and drawn by the app, so the core stays free of Android. */
enum class KeyIcon {
    BACKSPACE, ENTER, SHIFT, CAPS_LOCK, MIC, STOP, EMOJI, CLIPBOARD, ABC, COPY, CUT, PASTE, SELECT_ALL, UNDO, REDO, SETTINGS, BITWARDEN,
}

data class KeyLabel(val text: String? = null, val icon: KeyIcon? = null)

data class Gesture(
    val action: KeyAction,
    /** Null: the gesture works but nothing is drawn for it. */
    val label: KeyLabel?,
    /** Drawn dimmer: symbols and accents, as opposed to letters. */
    val muted: Boolean = false,
)

enum class KeyStyle { LETTER, CONTROL, ACCENT, SPACE }

enum class SlideMode {
    NONE,

    /** Dragging sideways moves the cursor one character per step instead of typing. */
    CURSOR,
}

data class Key(
    val gestures: Map<Dir, Gesture>,
    val style: KeyStyle = KeyStyle.LETTER,
    /** Width relative to a letter key. Side keys are narrower because they mostly take taps. */
    val weight: Float = 1f,
    val longPress: KeyAction? = null,
    /** Held down, the tap action repeats (backspace). */
    val repeatable: Boolean = false,
    val slide: SlideMode = SlideMode.NONE,
    /** Drawn small in the top-left corner when [longPress] types something (digits on letters). */
    val longPressLabel: String? = null,
) {
    val center: Gesture? get() = gestures[Dir.CENTER]

    /** Keys without diagonal swipes read every swipe as one of four directions, which is more forgiving. */
    val hasDiagonals: Boolean get() = gestures.keys.any { it in DIAGONALS }

    /**
     * The gesture for a direction. A diagonal with nothing on it falls back to its horizontal
     * neighbour, so a sloppy swipe on a key that only has left/right swipes still works.
     */
    fun resolve(dir: Dir): Gesture? =
        gestures[dir] ?: when (dir) {
            Dir.TOP_LEFT, Dir.BOTTOM_LEFT -> gestures[Dir.LEFT]
            Dir.TOP_RIGHT, Dir.BOTTOM_RIGHT -> gestures[Dir.RIGHT]
            else -> null
        }
}

val DIAGONALS = setOf(Dir.TOP_LEFT, Dir.TOP_RIGHT, Dir.BOTTOM_LEFT, Dir.BOTTOM_RIGHT)

data class Page(val rows: List<List<Key>>)

enum class PageKind { MAIN, NUMERIC, GREEK, EMOJI }

data class Layout(
    val id: String,
    val name: String,
    val main: Page,
    val numeric: Page,
    val greek: Page = GREEK_PAGE,
    val emoji: Page = EMOJI_PAGE,
) {
    fun page(kind: PageKind): Page = when (kind) {
        PageKind.MAIN -> main
        PageKind.NUMERIC -> numeric
        PageKind.GREEK -> greek
        PageKind.EMOJI -> emoji
    }
}
