package io.github.clementgre.inkey.core

/*
 * "Inkey Centre": our own French + English layout, inspired by Thumb-Key's French layouts.
 *
 * - 15 letter keys (5 columns × 3 rows) hold the 15 most frequent letters of French and English
 *   combined, in rows close to AZERTY and QWERTY: R T U I O / A S E N L / D C H M P.
 * - The 11 rarer letters are a swipe up, the easiest way to swipe, or towards the middle of the
 *   keyboard when up is taken. No letter needs a swipe outwards off an edge key.
 * - Some swipes end on the letter that usually comes next: q (left on i) ends on u for "qu", the
 *   apostrophe (right on s) on e for "c'est", j (up on h) on e for "je".
 * - Every letter and accent is a straight swipe; only the rare ë is on a diagonal. Vowels keep
 *   their accents up: é ↑ on e, à ↑ on a.
 * - Digits are a long-press on the top two rows: r 1 … o 5, a 6 … l 0.
 * - Common symbols are on the bottom-row letters; the rest are on the numbers page.
 * - The side column holds backspace, shift (long-press: Greek page) and enter; the bottom row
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
    txt(","), t = sym("?"), b = sym("!"), l = sym(";"), r = sym(":"), tl = sym("…"), bl = sym("–"), br = sym("—"),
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

/** Letter, accent and symbol swipes on one of the 15 tap letters; the side column and bottom row are shared. */
private fun mainPage(top: List<Key>, middle: List<Key>, bottom: List<Key>) = Page(
    listOf(
        top + BACKSPACE6,
        middle + SHIFT6,
        bottom + ENTER6,
        listOf(COMMA6, SPACE6, PERIOD6, MIC6, pageKey6("123")),
    ),
)

private val CENTRE_MAIN = mainPage(
    listOf(
        letter("r", t = txt("w"), l = sym("+"), b = sym("="), r = sym("*"), digit = "1"),
        letter("t", t = txt("y"), digit = "2"),
        letter("u", t = txt("ù"), b = txt("ü"), r = txt("û"), digit = "3"),
        letter("i", t = txt("î"), b = txt("ï"), l = txt("q"), digit = "4"),
        letter("o", t = txt("ô"), b = txt("œ"), r = txt("ö"), tr = sym("°"), digit = "5"),
    ),
    listOf(
        letter("a", r = txt("â"), t = txt("à"), b = txt("æ"), digit = "6"),
        letter("s", t = txt("z"), r = txt("'"), digit = "7"),
        letter("e", t = txt("é"), b = txt("è"), l = txt("-"), r = txt("ê"), br = txt("ë"), digit = "8"),
        letter("n", t = txt("b"), digit = "9"),
        letter("l", t = txt("k"), digit = "0"),
    ),
    listOf(
        letter("d", t = txt("f")),
        letter("c", t = txt("v"), r = txt("x"), b = txt("ç")),
        letter("h", t = txt("j"), r = txt("g"), l = sym("@"), b = sym("#")),
        letter("m", l = sym("&"), t = sym("µ"), r = sym("‰"), b = sym("§")),
        letter("p", r = sym("%"), t = sym("€"), b = sym("$"), l = sym("£")),
    ),
)

val INKEY_CENTRE = Layout(
    id = "inkey-centre-6x4",
    name = "Inkey Centre (fr+en)",
    main = CENTRE_MAIN,
    numeric = NUMERIC6,
)

val LAYOUTS = listOf(INKEY_CENTRE, FRAPPE_FLUIDE)

fun layoutById(id: String?): Layout = LAYOUTS.firstOrNull { it.id == id } ?: INKEY_CENTRE
