package io.github.clementgre.inkey.core

/*
 * "Inkey 6×4": our own French + English layout, inspired by Thumb-Key's French layouts.
 *
 * - 15 letter keys (5 columns × 3 rows) hold the 15 most frequent letters of French and English
 *   combined: e a s i t n r o u l d c m p h. The most frequent sit in the middle row.
 * - The 11 rarer letters are straight swipes on a key they often go with: q beside u, b beside p...
 * - Every letter and every common accent is a straight swipe; diagonals only hold rare characters
 *   (ê ë on e, ° on o). é, the most used French accent, is a swipe up on e.
 * - Digits are a long-press on the top two rows: u 1 … c 5, n 6 … t 0.
 * - Common symbols are straight swipes on the bottom-row letters; the rest are on the numbers page.
 * - A narrower side column holds backspace, shift (long-press: Greek page) and enter; the bottom row
 *   has comma, space, period, mic and the 123 key. Comma and period carry the punctuation.
 */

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
    digit: String? = null,
) = keyOf(
    txt(center), tl, t, tr, l, r, bl, b, br,
    longPress = digit?.let { KeyAction.Text(it) },
    longPressLabel = digit,
)

internal val COMMA6 = keyOf(
    txt(","), t = sym("?"), tr = sym("!"), l = sym(";"), r = sym(":"), b = sym("…"), bl = sym("–"), br = sym("—"),
    style = KeyStyle.CONTROL,
)

private val PERIOD6 = keyOf(
    txt("."),
    t = sym("\""),
    tl = sym("("),
    tr = sym(")"),
    l = sym("«$NBSP", "«"),
    r = sym("$NBSP»", "»"),
    b = sym("/"),
    bl = sym("“"),
    br = sym("”"),
    style = KeyStyle.CONTROL,
)

private val MAIN6 = Page(
    listOf(
        listOf(
            letter("u", t = txt("ù"), b = txt("ü"), l = txt("q"), r = txt("û"), digit = "1"),
            letter("o", t = txt("ô"), b = txt("œ"), l = txt("w"), r = txt("ö"), tr = sym("°"), digit = "2"),
            letter("l", r = txt("k"), digit = "3"),
            letter("d", b = txt("g"), digit = "4"),
            letter("c", b = txt("ç"), l = txt("x"), digit = "5"),
            BACKSPACE6,
        ),
        listOf(
            letter("n", l = txt("v"), digit = "6"),
            letter("a", t = txt("à"), b = txt("æ"), l = txt("â"), digit = "7"),
            // é ↑ and è ↓ (the two common ones), hyphen ← and apostrophe →; the rare ê and ë on diagonals.
            letter("e", t = txt("é"), b = txt("è"), l = txt("-"), r = txt("'"), tr = txt("ê"), br = txt("ë"), digit = "8"),
            letter("s", b = txt("z"), digit = "9"),
            letter("t", b = txt("j"), digit = "0"),
            SHIFT6,
        ),
        listOf(
            letter("p", r = txt("b"), t = sym("€"), b = sym("$"), l = sym("£")),
            letter("i", t = txt("î"), b = txt("ï"), l = txt("y")),
            letter("r", l = txt("f"), t = sym("+"), b = sym("="), r = sym("*")),
            letter("h", t = sym("@"), b = sym("#"), l = sym("&"), r = sym("%")),
            letter("m", t = sym("µ"), r = sym("‰"), b = sym("§")),
            ENTER6,
        ),
        listOf(COMMA6, SPACE6, PERIOD6, MIC6, pageKey6("123")),
    ),
)

/** A digit: ↑ superscript, ↓ subscript, ← 1/d, → (d−1)/d; diagonals hold symbols and extra fractions. */
private fun digit(
    d: String,
    sup: String,
    sub: String,
    l: String? = null,
    r: String? = null,
    tl: String? = null,
    tr: String? = null,
    bl: String? = null,
    br: String? = null,
) = keyOf(
    txt(d),
    t = sym(sup), b = sym(sub),
    l = l?.let(::sym), r = r?.let(::sym),
    tl = tl?.let(::sym), tr = tr?.let(::sym), bl = bl?.let(::sym), br = br?.let(::sym),
)

private val PERIOD_NUM = keyOf(
    txt("."), t = sym("\""), l = sym("«$NBSP", "«"), r = sym("$NBSP»", "»"), b = sym("/"),
    style = KeyStyle.CONTROL,
)


private val NUMERIC6 = Page(
    listOf(
        listOf(
            digit("1", "¹", "₁", tl = "@", tr = "#"),
            digit("2", "²", "₂", l = "½", tl = "&", tr = "%"),
            digit("3", "³", "₃", l = "⅓", r = "⅔", tl = "€", tr = "$"),
            digit("4", "⁴", "₄", l = "¼", r = "¾", tl = "£", tr = "¥"),
            digit("5", "⁵", "₅", l = "⅕", r = "⅘", bl = "⅖", br = "⅗", tl = "`", tr = "§"),
            BACKSPACE6,
        ),
        listOf(
            digit("6", "⁶", "₆", l = "⅙", r = "⅚", tl = "*"),
            digit("7", "⁷", "₇", l = "⅐", tl = "\\", tr = "|"),
            digit("8", "⁸", "₈", l = "⅛", r = "⅞", bl = "⅜", br = "⅝", tl = "∞"),
            digit("9", "⁹", "₉", l = "⅑", tl = "^", tr = "~"),
            digit("0", "⁰", "₀", l = "⅒", tl = "°", tr = "‰"),
            SHIFT6,
        ),
        listOf(
            keyOf(txt("+"), t = sym("⁺"), b = sym("₊"), l = sym("×"), r = sym("÷"), tl = sym("±")),
            keyOf(txt("-"), t = sym("⁻"), b = sym("₋"), l = sym("_"), r = sym("−")),
            keyOf(txt("="), t = sym("⁼"), b = sym("₌"), l = sym("≤"), r = sym("≥"), tl = sym("≈"), tr = sym("≠")),
            keyOf(txt("("), t = sym("⁽"), b = sym("₍"), l = sym("["), r = sym("{"), tl = sym("<")),
            keyOf(txt(")"), t = sym("⁾"), b = sym("₎"), l = sym("]"), r = sym("}"), tr = sym(">")),
            ENTER6,
        ),
        listOf(COMMA6, spaceBar(2f), PERIOD_NUM, MIC6, pageKey6("abc")),
    ),
)

val INKEY_6X4 = Layout(
    id = "inkey-fr-en-6x4",
    name = "Inkey 6×4 (fr+en)",
    main = MAIN6,
    numeric = NUMERIC6,
)

/*
 * Two layouts to compare with the one above. Both put the same 15 letters on tap, in rows close to
 * AZERTY and QWERTY: R T U I O / A S E N L / D C H M P. Only the swipes for the other 11 letters differ.
 * Accents, symbols and digits stay on the same letters as in Inkey 6×4 wherever they still fit.
 */

/** Letter, accent and symbol swipes on one of the 15 tap letters; the side column and bottom row are shared. */
private fun mainPage(top: List<Key>, middle: List<Key>, bottom: List<Key>) = Page(
    listOf(
        top + BACKSPACE6,
        middle + SHIFT6,
        bottom + ENTER6,
        listOf(COMMA6, SPACE6, PERIOD6, MIC6, pageKey6("123")),
    ),
)

/**
 * "Familiar": each rarer letter is a side swipe towards where it sits next to that letter on both
 * AZERTY and QWERTY (g ← h → j, x ← c → v...). q, w and z, which move between the two, are left swipes.
 */
private val FAMILIAR_MAIN = mainPage(
    listOf(
        letter("r", l = txt("w"), t = sym("+"), b = sym("="), r = sym("*"), digit = "1"),
        letter("t", r = txt("y"), digit = "2"),
        letter("u", t = txt("ù"), b = txt("ü"), r = txt("û"), digit = "3"),
        letter("i", t = txt("î"), b = txt("ï"), digit = "4"),
        letter("o", t = txt("ô"), b = txt("œ"), r = txt("ö"), tr = sym("°"), digit = "5"),
    ),
    listOf(
        letter("a", l = txt("q"), t = txt("à"), b = txt("æ"), r = txt("â"), digit = "6"),
        letter("s", l = txt("z"), digit = "7"),
        letter("e", t = txt("é"), b = txt("è"), l = txt("-"), r = txt("'"), tr = txt("ê"), br = txt("ë"), digit = "8"),
        letter("n", l = txt("b"), digit = "9"),
        letter("l", l = txt("k"), digit = "0"),
    ),
    listOf(
        letter("d", r = txt("f")),
        letter("c", l = txt("x"), r = txt("v"), b = txt("ç")),
        letter("h", l = txt("g"), r = txt("j"), t = sym("@"), b = sym("#")),
        letter("m", l = sym("&"), t = sym("µ"), r = sym("‰"), b = sym("§")),
        letter("p", r = sym("%"), t = sym("€"), b = sym("$"), l = sym("£")),
    ),
)

/**
 * "Centre": the same letters as Familiar, but each rarer letter is a swipe up, the easiest way to
 * swipe, or towards the middle of the keyboard when up is taken. No letter needs a swipe outwards
 * off an edge key. Vowels keep their accents up (à stays up on a, so q goes right, towards the middle).
 */
private val CENTRE_MAIN = mainPage(
    listOf(
        letter("r", t = txt("w"), l = sym("+"), b = sym("="), r = sym("*"), digit = "1"),
        letter("t", t = txt("y"), digit = "2"),
        letter("u", t = txt("ù"), b = txt("ü"), r = txt("û"), digit = "3"),
        letter("i", t = txt("î"), b = txt("ï"), digit = "4"),
        letter("o", t = txt("ô"), b = txt("œ"), r = txt("ö"), tr = sym("°"), digit = "5"),
    ),
    listOf(
        letter("a", r = txt("q"), t = txt("à"), b = txt("æ"), l = txt("â"), digit = "6"),
        letter("s", t = txt("z"), digit = "7"),
        letter("e", t = txt("é"), b = txt("è"), l = txt("-"), r = txt("'"), tr = txt("ê"), br = txt("ë"), digit = "8"),
        letter("n", t = txt("b"), digit = "9"),
        letter("l", t = txt("k"), digit = "0"),
    ),
    listOf(
        letter("d", t = txt("f")),
        letter("c", t = txt("v"), r = txt("x"), b = txt("ç")),
        letter("h", t = txt("g"), r = txt("j"), l = sym("@"), b = sym("#")),
        letter("m", l = sym("&"), t = sym("µ"), r = sym("‰"), b = sym("§")),
        letter("p", r = sym("%"), t = sym("€"), b = sym("$"), l = sym("£")),
    ),
)

val INKEY_FAMILIAR = Layout(
    id = "inkey-familiar-6x4",
    name = "Inkey Familiar: side swipes (fr+en)",
    main = FAMILIAR_MAIN,
    numeric = NUMERIC6,
)

val INKEY_CENTRE = Layout(
    id = "inkey-centre-6x4",
    name = "Inkey Centre: swipes up or inwards (fr+en)",
    main = CENTRE_MAIN,
    numeric = NUMERIC6,
)

val LAYOUTS = listOf(INKEY_6X4, INKEY_FAMILIAR, INKEY_CENTRE, FRAPPE_FLUIDE)

fun layoutById(id: String?): Layout = LAYOUTS.firstOrNull { it.id == id } ?: INKEY_6X4
