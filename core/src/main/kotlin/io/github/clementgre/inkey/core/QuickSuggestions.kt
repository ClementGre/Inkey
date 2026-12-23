package io.github.clementgre.inkey.core

import java.math.BigDecimal
import java.math.MathContext
import java.math.RoundingMode

/** Works out a sum that ends the text with "=", like "24*3=". */
object QuickMath {
    private val sum = Regex("""[\d.,+\-−*×x/÷^²³%() ]+=\s*$""", RegexOption.IGNORE_CASE)
    private val operator = Regex("""[\d)%²³]\s*[+\-−*×x/÷^]|[²³%]""", RegexOption.IGNORE_CASE)

    /** The result to type after [textBefore], or null when it doesn't end with a sum. */
    fun answer(textBefore: CharSequence): String? {
        val text = Tokens.normalise(textBefore).substringAfterLast('\n')
        val typed = sum.find(text)?.value ?: return null
        val expression = typed.substringBeforeLast('=').trim()
        if (!operator.containsMatchIn(expression)) return null
        // The tail of a word or link isn't a sum: "max = ", "?a-2=".
        val before = text.dropLast(typed.length).lastOrNull()
        if (before != null && typed[0] != ' ' && !before.isWhitespace() && before !in ":(") return null
        val value = runCatching { Parser(expression.lowercase().replace(',', '.')).parse() }.getOrNull() ?: return null
        val rounded = value.setScale(DECIMALS, RoundingMode.HALF_UP).stripTrailingZeros()
        if (rounded.signum() == 0 && value.signum() != 0 || rounded.precision() - rounded.scale() > MAX_DIGITS) return null
        val plain = rounded.toPlainString()
        return if (',' in expression) plain.replace('.', ',') else plain
    }

    /** Usual precedence: + and −, then × and ÷, then a leading minus, then powers and %. */
    private class Parser(source: String) {
        private val s = source.filterNot { it == ' ' }
        private var i = 0

        fun parse(): BigDecimal = add().also { require(i == s.length) }

        private fun take(options: String): Char? = s.getOrNull(i)?.takeIf { it in options }?.also { i++ }

        private fun add(): BigDecimal {
            var left = multiply()
            while (true) {
                left = when (take("+-−")) {
                    null -> return left
                    '+' -> left.add(multiply(), PRECISION)
                    else -> left.subtract(multiply(), PRECISION)
                }
            }
        }

        private fun multiply(): BigDecimal {
            var left = signed()
            while (true) {
                left = when (take("*×x/÷")) {
                    null -> return left
                    '/', '÷' -> left.divide(signed(), PRECISION)
                    else -> left.multiply(signed(), PRECISION)
                }
            }
        }

        private fun signed(): BigDecimal = if (take("-−") != null) signed().negate() else power()

        private fun power(): BigDecimal {
            var base = number()
            while (true) {
                base = when (take("²³%^")) {
                    null -> return base
                    '²' -> base.pow(2, PRECISION)
                    '³' -> base.pow(3, PRECISION)
                    '%' -> base.divide(BigDecimal(100), PRECISION)
                    else -> {
                        val exponent = signed().intValueExact()
                        require(exponent in -MAX_POWER..MAX_POWER)
                        return base.pow(exponent, PRECISION)
                    }
                }
            }
        }

        private fun number(): BigDecimal {
            if (take("(") != null) return add().also { require(take(")") != null) }
            val start = i
            while (i < s.length && (s[i].isDigit() || s[i] == '.')) i++
            return BigDecimal(s.substring(start, i))
        }
    }

    private const val DECIMALS = 6
    private const val MAX_DIGITS = 15
    private const val MAX_POWER = 99
    private val PRECISION = MathContext.DECIMAL64
}

/** Emoji for a word, read from a file made by tools/build_emoji.py. */
class EmojiWords(lines: Sequence<String>) {
    private val emoji = lines.mapNotNull { l -> l.split('\t').takeIf { it.size == 2 }?.let { it[0] to it[1].split(' ') } }.toMap()

    /** Emoji for the word being typed, or the one just finished. */
    fun suggest(textBefore: CharSequence): List<String> {
        val c = Tokens.context(textBefore)
        val word = Tokens.fold(c.partial.ifEmpty { c.previous ?: return emptyList() })
        return emoji[word] ?: emoji[word.removeSuffix("s")] ?: emoji[word.removeSuffix("x")] ?: emptyList()
    }
}

/** Text shortcuts offered in the strip, as completions. */
object ShortcutCompletions {
    /** Replace the last [typed] characters before the cursor with [text]. */
    data class Completion(val typed: Int, val text: String)

    private const val MIN_START = 3

    /**
     * The saved text whose trigger was just typed, or whose own beginning was. [shortcuts] are
     * trigger and text pairs; the trigger may be empty.
     */
    fun match(textBefore: CharSequence, shortcuts: List<Pair<String, String>>): Completion? {
        val typed = Tokens.normalise(textBefore).takeLastWhile { !it.isWhitespace() }
        if (typed.isEmpty()) return null
        val start = Tokens.fold(typed)
        val found = shortcuts.firstOrNull { it.first.equals(typed, ignoreCase = true) }
            ?: shortcuts.firstOrNull { typed.length >= MIN_START && it.second.length > typed.length && Tokens.fold(it.second).startsWith(start) }
        return found?.second?.takeIf { it.isNotBlank() && it != typed }?.let { Completion(typed.length, it) }
    }
}
