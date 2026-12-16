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

/*
 * "Inkey 6×4": our own French + English layout, inspired by Thumb-Key's French layouts.
 *
 * - 15 letter keys (5 columns × 3 rows) hold the 15 most frequent letters of French and English
 *   combined: e a s i t n r o u l d c m p h. The most frequent sit in the middle row.
 * - The 11 rarer letters (g b f v q j x y z k w) are swipes in a straight direction (left, right,
 *   down), each next to a letter it often goes with: q beside u, b beside p, z beside s...
 * - Accents follow the shape of the accent, on every vowel:
 *       ↖ grave (è à ù)   ↑ circumflex (ê â û î ô)   ↗ acute (é)   ↓ diaeresis (ë ü ï) / cedilla (ç)
 * - The apostrophe and hyphen, very common in French (l'été, peut-être), are on the e key.
 * - Symbols fill the remaining diagonals, dimmed so letters stand out.
 * - A sixth, narrower column holds backspace, shift and enter; the bottom row has
 *   comma, space, period, mic (on the right, for the thumb) and the 123 key. Comma and period carry the rest of the
 *   punctuation (? ! ; : … " ( ) « » /).
 */

private fun t(s: String, display: String = s) = Gesture(KeyAction.Text(s), KeyLabel(display))

private fun m(s: String, display: String = s) = Gesture(KeyAction.Text(s), KeyLabel(display), muted = true)

private fun letter(
    center: String,
    tl: Gesture? = null,
    t: Gesture? = null,
    tr: Gesture? = null,
    l: Gesture? = null,
    r: Gesture? = null,
    bl: Gesture? = null,
    b: Gesture? = null,
    br: Gesture? = null,
    style: KeyStyle = KeyStyle.LETTER,
): Key {
    val map = linkedMapOf(CENTER to t(center))
    listOf(TOP_LEFT to tl, TOP to t, TOP_RIGHT to tr, LEFT to l, RIGHT to r, BOTTOM_LEFT to bl, BOTTOM to b, BOTTOM_RIGHT to br)
        .forEach { (d, g) -> if (g != null) map[d] = g }
    return Key(map, style = style)
}

private fun icon(action: KeyAction, icon: KeyIcon) = Gesture(action, KeyLabel(icon = icon))

private const val SIDE6 = 0.8f

private val BACKSPACE6 = BACKSPACE_KEY.copy(weight = SIDE6)
private val ENTER6 = ENTER_KEY.copy(weight = SIDE6)

/** Tap: shift once, tap again: caps lock, third tap: off. Swipe down: off. */
private val SHIFT6 = Key(
    gestures = mapOf(
        CENTER to icon(KeyAction.ShiftCycle, KeyIcon.SHIFT),
        BOTTOM to Gesture(KeyAction.ShiftOff, null),
    ),
    style = KeyStyle.CONTROL,
    weight = SIDE6,
)

/** Tap switches letters/numbers; swipes are the edit actions (select all, copy, cut, paste, undo, redo). */
private fun pageKey6(label: String) = Key(
    gestures = mapOf(
        CENTER to Gesture(KeyAction.ToggleNumeric, KeyLabel(label)),
        TOP_LEFT to Gesture(KeyAction.SelectAll, null),
        TOP to Gesture(KeyAction.Copy, KeyLabel(icon = KeyIcon.COPY)),
        TOP_RIGHT to Gesture(KeyAction.Cut, null),
        BOTTOM to Gesture(KeyAction.Paste, KeyLabel(icon = KeyIcon.PASTE)),
        RIGHT to Gesture(KeyAction.Undo, null),
        BOTTOM_RIGHT to Gesture(KeyAction.Redo, null),
    ),
    style = KeyStyle.CONTROL,
    weight = SIDE6,
)

private val SPACE6 = Key(
    gestures = mapOf(CENTER to Gesture(KeyAction.Space, KeyLabel("FR · EN"))),
    style = KeyStyle.SPACE,
    weight = 2f,
    slide = SlideMode.CURSOR,
)

private val COMMA = letter(",", t = m("?"), tr = m("!"), l = m(";"), r = m(":"), b = m("…"), style = KeyStyle.CONTROL)
private val PERIOD = letter(
    ".",
    t = m("\""),
    tl = m("("),
    tr = m(")"),
    l = m("«\u00A0", "«"),
    r = m("\u00A0»", "»"),
    b = m("/"),
    style = KeyStyle.CONTROL,
)

private val MAIN6 = Page(
    listOf(
        listOf(
            // u: ù ↖, û ↑, ü ↓; q on the left (qu).
            letter("u", tl = t("ù"), t = t("û"), b = t("ü"), l = t("q"), tr = m("@"), bl = m("#"), br = m("&")),
            // o: ô ↑, œ ↓; w on the left.
            letter("o", t = t("ô"), b = t("œ"), l = t("w"), tl = m("["), tr = m("]"), bl = m("{"), br = m("}")),
            letter("l", r = t("k"), tl = m("*"), t = m("\\"), tr = m("|"), bl = m("<"), br = m(">")),
            letter("d", b = t("g"), tl = m("~"), t = m("^"), tr = m("`"), l = m("_"), r = m("=")),
            // c: ç ↓ (the cedilla sits below the c); x on the left.
            letter("c", b = t("ç"), l = t("x"), tl = m("€"), t = m("$"), tr = m("%"), bl = m("£"), br = m("+")),
            BACKSPACE6,
        ),
        listOf(
            letter("n", l = t("v"), tl = m("°"), t = m("²"), tr = m("³"), bl = m("§"), br = m("×")),
            // a: à ↖, â ↑, æ ↓.
            letter("a", tl = t("à"), t = t("â"), b = t("æ"), l = m("·"), r = m("’")),
            // e: è ↖, ê ↑, é ↗, ë ↓; apostrophe → and hyphen ←.
            letter("e", tl = t("è"), t = t("ê"), tr = t("é"), b = t("ë"), r = t("'"), l = t("-")),
            letter("s", b = t("z"), tl = m("“"), tr = m("”")),
            letter("t", b = t("j"), tl = m("—"), tr = m("–")),
            SHIFT6,
        ),
        listOf(
            letter("p", r = t("b")),
            // i: î ↑, ï ↓; y on the left.
            letter("i", t = t("î"), b = t("ï"), l = t("y")),
            letter("r", l = t("f")),
            letter("h"),
            letter("m", tl = m("µ"), tr = m("‰")),
            ENTER6,
        ),
        listOf(COMMA, SPACE6, PERIOD, MIC_KEY, pageKey6("123")),
    ),
)

private fun digit(d: String, vararg swipes: Pair<Dir, String>): Key {
    val map = linkedMapOf(CENTER to t(d))
    swipes.forEach { (dir, s) -> map[dir] = m(s) }
    return Key(map)
}

private val NUMERIC6 = Page(
    listOf(
        listOf(
            digit("1", TOP_RIGHT to "¹"),
            digit("2", TOP_RIGHT to "²"),
            digit("3", TOP_RIGHT to "³"),
            digit("4", TOP_RIGHT to "¼"),
            digit("5", TOP_RIGHT to "½"),
            BACKSPACE6,
        ),
        listOf(
            digit("6", TOP_RIGHT to "¾"),
            digit("7"),
            digit("8", TOP_RIGHT to "∞"),
            digit("9"),
            digit("0", TOP_RIGHT to "°"),
            SHIFT6,
        ),
        listOf(
            letter("+", t = t("×"), l = t("-"), r = t("÷"), b = t("="), tl = t("±"), tr = t("≠"), bl = t("≤"), br = t("≥")),
            letter("*", l = t("\\"), r = t("|"), b = t("_"), tl = t("<"), tr = t(">"), t = t("^")),
            letter("[", r = t("]"), b = t("{"), br = t("}"), t = t("~")),
            letter("€", l = t("$"), r = t("£"), t = t("%"), b = t("¥"), tr = t("‰")),
            letter("@", l = t("#"), r = t("&"), t = t("`"), b = t("§")),
            ENTER6,
        ),
        listOf(COMMA, SPACE6, PERIOD, MIC_KEY, pageKey6("abc")),
    ),
)

val INKEY_6X4 = Layout(
    id = "inkey-fr-en-6x4",
    name = "Inkey 6×4 (fr+en)",
    main = MAIN6,
    numeric = NUMERIC6,
)

val LAYOUTS = listOf(INKEY_6X4, FRAPPE_FLUIDE)

fun layoutById(id: String?): Layout = LAYOUTS.firstOrNull { it.id == id } ?: INKEY_6X4
