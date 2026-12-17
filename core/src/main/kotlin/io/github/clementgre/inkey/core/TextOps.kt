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

/** Text shortcuts: a trigger typed before a space expands, e.g. "@@" → your email. */
object Shortcuts {
    data class Match(val triggerLength: Int, val expansion: String)

    /**
     * The shortcut whose trigger ends the text before the cursor, as a whole word
     * (preceded by whitespace or the start of the field). Longest trigger wins.
     */
    fun match(before: CharSequence, shortcuts: Map<String, String>): Match? =
        shortcuts.entries
            .filter { (trigger, _) -> trigger.isNotEmpty() && before.endsWith(trigger) }
            .filter { (trigger, _) ->
                val start = before.length - trigger.length
                start == 0 || before[start - 1].isWhitespace()
            }
            .maxByOrNull { it.key.length }
            ?.let { Match(it.key.length, it.value) }
}

/** Guesses a site name from an app's package, for Relay alias labels: com.netflix.mediaclient → netflix. */
object AppSite {
    private val noise = setOf(
        "com", "org", "net", "fr", "io", "de", "uk", "co", "app", "apps", "android", "mobile", "client",
        "mediaclient", "main", "prod", "release", "lite", "the", "www", "debug", "beta",
    )

    /** Browsers: the page's site can't be known from the package. */
    val browsers = setOf(
        "org.mozilla.firefox", "org.mozilla.firefox_beta", "org.mozilla.fenix", "com.android.chrome",
        "com.chrome.beta", "com.sec.android.app.sbrowser", "com.brave.browser", "com.microsoft.emmx",
        "com.opera.browser", "com.vivaldi.browser", "com.duckduckgo.mobile.android",
    )

    /** Firefox builds the Inkey extension runs in. */
    val firefoxes = setOf(
        "org.mozilla.firefox", "org.mozilla.firefox_beta", "org.mozilla.fenix", "org.mozilla.fennec_fdroid",
        "io.github.forkmaintainers.iceraven",
    )

    /** Site name from a web host: accounts.google.com → google, bbc.co.uk → bbc. */
    fun fromHost(host: String?): String? {
        val labels = host?.lowercase()?.trim('.')?.split('.')?.filter { it.isNotEmpty() } ?: return null
        if (labels.size < 2) return labels.firstOrNull()
        val second = labels[labels.size - 2]
        val countrySecondLevel = labels.size >= 3 && labels.last().length == 2 &&
            second in setOf("co", "com", "org", "net", "gov", "ac", "gouv")
        return if (countrySecondLevel) labels[labels.size - 3] else second
    }

    fun guess(packageName: String?): String? {
        if (packageName == null || packageName in browsers) return null
        return packageName.split('.').map { it.lowercase() }.filter { it !in noise && it.length > 1 }
            .firstOrNull()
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

/** French typography: a no-break space before : and a narrow one before ; ! ? */
object FrenchSpacing {
    /** Replace the last [delete] characters before the cursor with [text]. */
    data class Edit(val delete: Int, val text: String)

    private val schemes = setOf("http", "https", "mailto", "ftp", "file", "tel", "sms")

    /** How to type [typed] after [before] with French spacing, or null to type it as is. */
    fun edit(before: String, typed: String): Edit? {
        val space = when (typed) {
            ";", "!", "?" -> NNBSP
            ":" -> NBSP
            else -> return null
        }
        val trimmed = before.removeSuffix(" ")
        val word = trimmed.takeLastWhile { !it.isWhitespace() }
        // Links, addresses and schemes keep their punctuation tight: https:, example.com/?q
        if (word.lowercase() in schemes || word.any { it == '/' || it == '.' || it == '@' }) return null
        if (trimmed.lastOrNull()?.isLetter() != true) return null
        return Edit(before.length - trimmed.length, space + typed)
    }
}
