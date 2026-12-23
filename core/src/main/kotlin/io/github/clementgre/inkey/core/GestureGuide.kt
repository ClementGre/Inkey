package io.github.clementgre.inkey.core

/** Every gesture of every key, in words, for the gesture guide in settings. Built from the layout itself. */
object GestureGuide {
    data class Entry(val gesture: String, val result: String)

    data class KeyGuide(val name: String, val entries: List<Entry>)

    private val order = listOf(
        Dir.TOP to "↑", Dir.BOTTOM to "↓", Dir.LEFT to "←", Dir.RIGHT to "→",
        Dir.TOP_LEFT to "↖", Dir.TOP_RIGHT to "↗", Dir.BOTTOM_LEFT to "↙", Dir.BOTTOM_RIGHT to "↘",
    )

    /** Each key of [page] that does more than a tap, row by row. */
    fun of(page: Page): List<KeyGuide> = page.rows.flatten().map(::describe).filter { it.entries.isNotEmpty() }

    fun describe(key: Key): KeyGuide {
        val entries = mutableListOf<Entry>()
        for ((dir, arrow) in order) {
            val g = key.gestures[dir] ?: continue
            if (key.slide == SlideMode.CURSOR && (dir == Dir.LEFT || dir == Dir.RIGHT)) continue
            entries += Entry(arrow, name(g.action))
        }
        if (key.slide == SlideMode.CURSOR) entries.add(0, Entry("slide ↔", "move the cursor"))
        if (key.repeatable) entries += Entry("hold", "repeat, faster after 1.5 s")
        key.longPress?.let { entries += Entry("hold", name(it)) }
        return KeyGuide(key.center?.let { name(it.action, it.label) } ?: "?", entries)
    }

    private fun name(action: KeyAction, label: KeyLabel? = null): String = when (action) {
        is KeyAction.Text -> when (action.text) {
            NBSP -> "no-break space"
            NNBSP -> "narrow no-break space"
            "«$NBSP" -> "« and a space"
            "$NBSP»" -> "a space and »"
            else -> action.text
        }
        KeyAction.Space -> "space"
        KeyAction.Backspace -> "backspace"
        KeyAction.DeleteWordBefore -> "delete the word before"
        KeyAction.DeleteWordAfter -> "delete the word after"
        KeyAction.Enter -> "enter"
        KeyAction.NewLine -> "new line"
        KeyAction.ShiftUp, KeyAction.ShiftCycle -> "shift"
        KeyAction.ShiftOff -> "shift off"
        KeyAction.ToggleNumeric -> label?.text?.let { "$it page" } ?: "numbers page"
        KeyAction.CursorLeft -> "cursor left"
        KeyAction.CursorRight -> "cursor right"
        KeyAction.SelectAll -> "select all"
        KeyAction.Copy -> "copy"
        KeyAction.Cut -> "cut"
        KeyAction.Paste -> "paste"
        KeyAction.Undo -> "undo"
        KeyAction.Redo -> "redo"
        KeyAction.Mic -> "dictation"
        KeyAction.SwitchDictationLanguage -> "switch dictation language"
        KeyAction.Emoji -> "emoji page"
        KeyAction.EmojiAll -> "all emoji"
        KeyAction.Greek -> "Greek and maths page"
        KeyAction.Clipboard -> "clipboard history"
        is KeyAction.SkinTones -> "skin tones"
        KeyAction.OpenBitwarden -> "Bitwarden"
        KeyAction.Settings -> "Inkey settings"
        else -> action.toString()
    }
}
