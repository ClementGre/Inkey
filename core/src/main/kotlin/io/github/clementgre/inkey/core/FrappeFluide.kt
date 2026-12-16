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
 * "Français FrappeFluide (fr+en) v1", a French and English layout.
 *
 * The letter and symbol placement is taken from Thumb-Key
 * (https://github.com/dessalines/thumb-key, FRENFrappeFluideV1.kt), © its contributors,
 * licensed under AGPL-3.0. Control keys and the bottom row are our own.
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
): Key {
    val map = linkedMapOf(CENTER to t(center))
    listOf(TOP_LEFT to tl, TOP to t, TOP_RIGHT to tr, LEFT to l, RIGHT to r, BOTTOM_LEFT to bl, BOTTOM to b, BOTTOM_RIGHT to br)
        .forEach { (d, g) -> if (g != null) map[d] = g }
    return Key(map)
}

private fun icon(action: KeyAction, icon: KeyIcon) = Gesture(action, KeyLabel(icon = icon))

private const val SIDE = 0.72f

private const val NNBSP = " " // narrow no-break space, French typography before ; ! ?
private const val NBSP = " "

val BACKSPACE_KEY = Key(
    gestures = mapOf(
        CENTER to icon(KeyAction.Backspace, KeyIcon.BACKSPACE),
        LEFT to Gesture(KeyAction.DeleteWordBefore, null),
        RIGHT to Gesture(KeyAction.DeleteWordAfter, null),
    ),
    style = KeyStyle.CONTROL,
    weight = SIDE,
    repeatable = true,
)

val ENTER_KEY = Key(
    gestures = mapOf(CENTER to icon(KeyAction.Enter, KeyIcon.ENTER)),
    style = KeyStyle.ACCENT,
    weight = SIDE,
    longPress = KeyAction.NewLine,
)

/** Tap switches page; swipes are the edit actions, as in Thumb-Key. */
private fun pageKey(label: String, action: KeyAction) = Key(
    gestures = mapOf(
        CENTER to Gesture(action, KeyLabel(label)),
        TOP_LEFT to Gesture(KeyAction.SelectAll, null),
        TOP to Gesture(KeyAction.Copy, null),
        TOP_RIGHT to Gesture(KeyAction.Cut, null),
        BOTTOM to Gesture(KeyAction.Paste, null),
        RIGHT to Gesture(KeyAction.Undo, null),
        BOTTOM_RIGHT to Gesture(KeyAction.Redo, null),
    ),
    style = KeyStyle.CONTROL,
    weight = SIDE,
)

/** Tap starts dictation; long-press switches the dictation language (French / English). */
val MIC_KEY = Key(
    gestures = mapOf(CENTER to icon(KeyAction.Mic, KeyIcon.MIC)),
    style = KeyStyle.CONTROL,
    longPress = KeyAction.SwitchDictationLanguage,
)

private fun spaceKey(weight: Float) = Key(
    gestures = mapOf(CENTER to Gesture(KeyAction.Space, KeyLabel("FR · EN"))),
    style = KeyStyle.SPACE,
    weight = weight,
    slide = SlideMode.CURSOR,
)

/** Tap opens the tools panel; long-press jumps straight to Bitwarden; swipe up opens emoji. */
val TOOLS_KEY = Key(
    gestures = mapOf(
        CENTER to icon(KeyAction.Tools, KeyIcon.TOOLS),
        TOP to Gesture(KeyAction.Emoji, null),
    ),
    style = KeyStyle.CONTROL,
    weight = SIDE,
    longPress = KeyAction.OpenBitwarden,
)

private val SHIFT_UP = icon(KeyAction.ShiftUp, KeyIcon.SHIFT)
private val SHIFT_OFF = Gesture(KeyAction.ShiftOff, null)

private val MAIN = Page(
    listOf(
        listOf(
            letter("u", tl = m("<"), t = m("["), tr = m("#"), l = m("^"), r = m("û"), bl = m("ll"), b = t("b"), br = t("qu")),
            letter("n", tl = m("ff"), t = m("̈", "¨"), tr = m("`"), l = m("mm"), r = m("ù"), bl = t("d"), b = t("m"), br = t("f")),
            letter("i", tl = m("@"), t = m("]"), tr = m(">"), l = m("+"), r = m("gh"), bl = t("c"), b = m("î"), br = m("ô")),
            BACKSPACE_KEY,
        ),
        listOf(
            letter("e", tl = m("œ"), t = m("q"), tr = m("ê"), l = m("("), r = m("é"), bl = m(NNBSP, "⍽"), b = t("z"), br = m("è")),
            letter("a", tl = t("k"), t = t("o"), tr = m("â"), l = t("v"), r = t("y"), bl = t("g"), b = t("x"), br = m("à")),
            letter("t", tl = m("ç"), t = SHIFT_UP, tr = m("/"), l = t("h"), r = m(")"), bl = t("p"), b = SHIFT_OFF, br = m(NBSP, "⍽")),
            pageKey("123", KeyAction.ToggleNumeric),
        ),
        listOf(
            letter("r", tl = m("·"), t = t("j"), tr = m("ch"), l = m("“"), r = m("="), bl = m("« ", "«"), b = m("!"), br = m("?")),
            letter("s", tl = m("pp"), t = m("oo"), tr = m("-"), l = m("*"), r = m(":"), bl = m(","), b = m("."), br = m(";")),
            letter("l", tl = m("’"), t = t("w"), tr = m("\""), l = m("'"), r = m("”"), bl = m("…"), b = m("_"), br = m(" »", "»")),
            ENTER_KEY,
        ),
        listOf(MIC_KEY, spaceKey(2f), TOOLS_KEY),
    ),
)

private val NUMERIC = Page(
    listOf(
        listOf(
            letter("7", tl = t("<"), t = t("["), tr = t("#"), l = t("^"), r = t("±"), bl = t("≤"), b = t("¬"), br = t("≥")),
            letter("8", t = t("≈"), tr = t("`"), l = t("×"), bl = t("÷"), br = t("≠")),
            letter("9", tl = t("@"), t = t("]"), tr = t(">"), l = t("+"), r = t("|"), bl = t("~"), b = t("&")),
            BACKSPACE_KEY,
        ),
        listOf(
            letter("4", tl = t("\\"), t = t("²"), tr = t("³"), l = t("("), r = t("₂"), bl = t(NNBSP, "⍽"), b = t("{"), br = t("₃")),
            letter("5", tr = t("¥"), l = t("‰"), r = t("$"), bl = t("%"), b = t("€"), br = t("£")),
            letter("6", tr = t("/"), r = t(")"), b = t("}"), br = t(NBSP, "⍽")),
            pageKey("abc", KeyAction.ToggleNumeric),
        ),
        listOf(
            letter("1", tl = t("·"), t = t("„"), l = t("“"), r = t("="), bl = t("« ", "«"), b = t("!"), br = t("?")),
            letter("2", t = t("°"), tr = t("-"), l = t("*"), r = t(":"), bl = t(","), b = t("."), br = t(";")),
            letter("3", tl = t("’"), tr = t("\""), l = t("'"), r = t("”"), bl = t("…"), b = t("_"), br = t(" »", "»")),
            ENTER_KEY,
        ),
        listOf(MIC_KEY, letter("0"), spaceKey(1f), TOOLS_KEY),
    ),
)

val FRAPPE_FLUIDE = Layout(
    id = "fr-en-frappefluide-v1",
    name = "Français FrappeFluide (fr+en)",
    main = MAIN,
    numeric = NUMERIC,
)
