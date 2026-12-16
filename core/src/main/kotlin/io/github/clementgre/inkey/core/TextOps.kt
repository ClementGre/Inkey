package io.github.clementgre.inkey.core

object TextOps {
    /** Characters to delete so the word before the cursor goes, along with the spaces after it. */
    fun wordLengthBefore(before: CharSequence): Int {
        var i = before.length
        while (i > 0 && before[i - 1].isWhitespace()) i--
        if (i > 0 && !before[i - 1].isLetterOrDigit()) {
            // A run of punctuation counts as one "word".
            while (i > 0 && !before[i - 1].isLetterOrDigit() && !before[i - 1].isWhitespace()) i--
        } else {
            while (i > 0 && before[i - 1].isLetterOrDigit()) i--
        }
        return before.length - i
    }

    /** Characters to delete so the word after the cursor goes, along with the spaces before it. */
    fun wordLengthAfter(after: CharSequence): Int {
        var i = 0
        while (i < after.length && after[i].isWhitespace()) i++
        if (i < after.length && !after[i].isLetterOrDigit()) {
            while (i < after.length && !after[i].isLetterOrDigit() && !after[i].isWhitespace()) i++
        } else {
            while (i < after.length && after[i].isLetterOrDigit()) i++
        }
        return i
    }

    /**
     * Whether a second quick space should turn "word " into "word. ".
     * Only after a letter or digit, so "...  " and empty fields are left alone.
     */
    fun shouldDoubleSpacePeriod(before: CharSequence): Boolean {
        if (before.length < 2 || before[before.length - 1] != ' ') return false
        return before[before.length - 2].isLetterOrDigit()
    }
}

/** Parts worth pasting on their own from a copied text, like Gboard's smart clipboard. */
object ClipSnippets {
    enum class Kind { CODE, URL, EMAIL, PHONE }

    data class Snippet(val kind: Kind, val text: String)

    private val url = Regex("""https?://[^\s<>"']+""")
    private val email = Regex("""[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\.[A-Za-z]{2,}""")
    private val phone = Regex("""(?<![\d\w])(?:\+\d{1,3}[ .]?)?(?:\(?\d{1,4}\)?[ .-]?){2,5}\d{2,4}(?![\d\w])""")
    private val code = Regex("""(?<![\d\w-])\d{4,8}(?![\d\w-])""")
    private val codeHint = Regex("""(?i)\b(code|otp|pin|verification|vérification|v[eé]rif|one[- ]time|2fa|mfa|login|connexion)\b""")

    /** At most one snippet of each kind, and none that equals the whole text. */
    fun extract(text: String): List<Snippet> {
        val trimmed = text.trim()
        val found = mutableListOf<Snippet>()
        url.find(trimmed)?.let { found += Snippet(Kind.URL, it.value.trimEnd('.', ',', ')', ';')) }
        email.find(trimmed)?.let { m ->
            if (found.none { it.text.contains(m.value) }) found += Snippet(Kind.EMAIL, m.value)
        }
        // A one-time code: a 4–8 digit number in a short text, or near a word like "code".
        val codeMatch = code.find(trimmed)
        if (codeMatch != null && (trimmed.length <= 12 || codeHint.containsMatchIn(trimmed))) {
            found += Snippet(Kind.CODE, codeMatch.value)
        } else {
            phone.find(trimmed)?.let { m ->
                val digits = m.value.count { it.isDigit() }
                if (digits in 8..15 && found.none { it.text.contains(m.value.trim()) }) {
                    found += Snippet(Kind.PHONE, m.value.trim())
                }
            }
        }
        return found.filter { it.text != trimmed }
    }
}
