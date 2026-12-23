package io.github.clementgre.inkey.core

/*
 * Pages shared by every layout: Greek letters with maths symbols, and emoji families.
 */

// ---------------------------------------------------------------- Greek and maths

/** Greek letters sit where their Latin twin is on the Inkey layout; shift gives capitals. */
private fun greek(
    center: String,
    t: Gesture? = null,
    b: Gesture? = null,
    l: Gesture? = null,
    r: Gesture? = null,
) = keyOf(txt(center), t = t, b = b, l = l, r = r)

private val COMMA_MATH = keyOf(
    txt(","), t = sym("±"), b = sym("×"), l = sym("÷"), r = sym("≈"),
    tl = sym("≠"), tr = sym("≤"), bl = sym("≥"), br = sym("∞"),
    style = KeyStyle.CONTROL,
)

private val PERIOD_MATH = keyOf(
    txt("."), t = sym("√"), b = sym("∑"), l = sym("∫"), r = sym("∂"),
    tl = sym("∇"), tr = sym("→"), bl = sym("⇒"), br = sym("↔"),
    style = KeyStyle.CONTROL,
)

val GREEK_PAGE = Page(
    listOf(
        listOf(
            greek("υ", l = txt("θ")),
            greek("ο", l = txt("ω")),
            greek("λ", r = txt("κ")),
            greek("δ", b = txt("γ")),
            greek("χ", l = txt("ξ")),
            BACKSPACE6,
        ),
        listOf(
            greek("ν", t = sym("°"), b = sym("‰")),
            greek("α"),
            greek("ε"),
            greek("σ", b = txt("ζ"), l = txt("ς")),
            greek("τ", b = txt("ϕ")),
            SHIFT6,
        ),
        listOf(
            greek("π", r = txt("β")),
            greek("ι", l = txt("ψ")),
            greek("ρ", l = txt("φ")),
            greek("η", t = sym("ℏ"), b = sym("Å")),
            greek("μ", t = sym("∈"), b = sym("∀"), l = sym("∃")),
            ENTER6,
        ),
        listOf(COMMA_MATH, SPACE6, PERIOD_MATH, MIC6, pageKey6("abc")),
    ),
)

// ---------------------------------------------------------------- emoji

/** An emoji family: the base emoji on tap, its variants on the swipes ↑ ↓ ← → ↖ ↗ ↙ ↘. */
private fun family(base: String, variants: String, skinTones: Boolean = false): Key {
    val v = variants.split(' ').filter { it.isNotEmpty() }
    val dirs = listOf(Dir.TOP, Dir.BOTTOM, Dir.LEFT, Dir.RIGHT, Dir.TOP_LEFT, Dir.TOP_RIGHT, Dir.BOTTOM_LEFT, Dir.BOTTOM_RIGHT)
    val gestures = linkedMapOf(Dir.CENTER to txt(base))
    v.zip(dirs).forEach { (e, d) -> gestures[d] = txt(e) }
    return Key(gestures, longPress = if (skinTones) KeyAction.SkinTones(base) else null)
}

/** Emoji that take a skin tone, for the long-press on a hand key. */
val SKIN_TONES = listOf("\uD83C\uDFFB", "\uD83C\uDFFC", "\uD83C\uDFFD", "\uD83C\uDFFE", "\uD83C\uDFFF")

/** The emoji with each skin tone: the tone goes right after the base character. */
fun withSkinTones(emoji: String): List<String> {
    val base = emoji.replace("\uFE0F", "")
    return SKIN_TONES.map { base + it }
}

internal val EMOJI_FAMILIES = listOf(
    family("😂", "🤣 😆 😅 😁 😄 😀 😹 😃"),
    family("🙂", "😊 😌 ☺️ 😇 🥲 🙃 😉 🫠"),
    family("😍", "🥰 😘 😗 😚 😙 🤩 😻 💋"),
    family("❤️", "🧡 💛 💚 💙 💜 🖤 🤍 🩷"),
    family("💕", "💖 💗 💓 💞 💘 💝 ❣️ 💔"),
    family("😢", "😭 😞 😔 🥺 😟 😿 ☹️ 😥"),
    family("😮", "😲 😯 🤯 😳 😱 🫢 😵 🙀"),
    family("🥳", "🎉 🎊 🎂 🍾 🥂 🎁 🎈 🍻"),
    family("🤔", "🧐 🤨 😐 😑 🙄 😬 🤫 🤐"),
    family("😎", "😜 😝 😛 🤪 😏 🤓 🤡 😈"),
    family("😡", "😠 🤬 😤 👿 💢 😾 😒 😣"),
    family("😴", "🥱 😪 🤒 🤢 🤮 🤧 😷 🥵"),
    family("👍", "👎 👌 🙏 👏 🙌 🤝 ✌️ 💪", skinTones = true),
    family("👋", "🤙 🤞 🫶 👉 👈 ☝️ 🤷 🤦", skinTones = true),
    family("🔥", "✨ 💯 ⭐ ✅ ❌ ⚡ 💥 👀"),
    family("🍕", "🍔 🍟 🍣 🥐 🍷 ☕ 🍰 🍺"),
    family("🐶", "🐱 🦊 🐻 🐼 🐸 🦄 🐵 🐧"),
    family("☀️", "🌧️ ❄️ 🌈 🌙 🌸 🍀 🌊 ⛅"),
)

private val ALL_EMOJI_KEY = Key(
    mapOf(Dir.CENTER to Gesture(KeyAction.EmojiAll, KeyLabel("all"))),
    style = KeyStyle.CONTROL,
    weight = SIDE6,
)

val EMOJI_PAGE = Page(
    listOf(
        EMOJI_FAMILIES.subList(0, 5) + BACKSPACE6,
        EMOJI_FAMILIES.subList(5, 10) + ALL_EMOJI_KEY,
        EMOJI_FAMILIES.subList(10, 15) + pageKey6("abc", wide = false),
        listOf(EMOJI_FAMILIES[15], EMOJI_FAMILIES[16], spaceBar(2f, label = "", nonBreaking = false), EMOJI_FAMILIES[17], ENTER6),
    ),
)
