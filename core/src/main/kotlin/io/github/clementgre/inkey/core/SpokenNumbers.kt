package io.github.clementgre.inkey.core

/**
 * Writes the numbers, times, dates, percentages and amounts of a dictated text in digits, in French
 * and English: "à quinze heures trente" becomes "à 15h30". A word that may not be a number, like
 * "un", "one" or the French "neuf" (also "new"), or one in a set phrase like "deux ou trois", stays.
 */
object SpokenNumbers {
    fun toDigits(text: String): String {
        val words = WORD.findAll(text).map { Word(it.value, it.range.first, it.range.last + 1) }.toList()
        if (words.isEmpty()) return text
        val out = StringBuilder()
        var copied = 0
        for (sentence in sentences(text, words)) {
            val language = Language.of(text.substring(sentence.first().start, sentence.last().end)) ?: Language.of(text)
            val reader = Reader(text, sentence, english = language == Language.ENGLISH)
            var i = 0
            while (i < sentence.size) {
                val found = reader.read(i)
                if (found == null) {
                    i++
                    continue
                }
                if (found.text != null) {
                    out.append(text, copied, sentence[i].start).append(found.text)
                    copied = sentence[found.end - 1].end
                }
                i = found.end
            }
        }
        return out.append(text, copied, text.length).toString()
    }

    private val WORD = Regex("[ap]\\.m\\.?|\\d+(?:[.,]\\d+)?|\\p{L}+(?:['’]\\p{L}+)*", RegexOption.IGNORE_CASE)

    private class Word(val raw: String, val start: Int, val end: Int) {
        val low = raw.lowercase().replace('’', '\'')
        val digits = raw[0].isDigit()
    }

    private fun sentences(text: String, words: List<Word>): List<List<Word>> {
        val result = mutableListOf(mutableListOf(words[0]))
        for ((a, b) in words.zipWithNext()) {
            if (text.substring(a.end, b.start).any { it in ".?!…\n" }) result += mutableListOf<Word>()
            result.last() += b
        }
        return result
    }

    /** What the words up to [end] become; a null [text] leaves them as they are. */
    private class Found(val text: String?, val end: Int)

    /** A number read from words, or from digits that were already there. */
    private class Num(val value: Long, val end: Int, val written: String? = null, val year: Boolean = false)

    private class Reader(private val text: String, private val words: List<Word>, private val english: Boolean) {
        /** The word at [i], if it follows the one before with only a space or a hyphen between them. */
        private fun next(i: Int): String? {
            if (i !in 1..<words.size) return null
            val gap = text.substring(words[i - 1].end, words[i].start)
            return words[i].low.takeIf { gap == "-" || (gap.isNotEmpty() && gap.isBlank()) }
        }

        private fun previous(i: Int): String? = if (next(i) != null) words[i - 1].low else null

        fun read(i: Int): Found? {
            phrase(i)?.let { return it }
            val word = words[i]
            if (word.digits) {
                val n = Num(word.raw.toDoubleOrNull()?.toLong() ?: word.raw.takeWhile { it.isDigit() }.toLongOrNull() ?: return null, i + 1, word.raw)
                return french(n, i) ?: english(n, i)
            }
            val fr = French.number(i)?.takeUnless { english && word.low == "cent" }
            val en = English.number(i)
            val isEnglish = en != null && (fr == null || en.end > fr.end || (en.end == fr.end && (english || onlyEnglish(en.end))))
            val n = (if (isEnglish) en else fr) ?: return null
            // Part of a longer word, like "deux-pièces".
            if (touchesHyphen(i, n.end)) return Found(null, n.end)
            if (inSmallChoice(i, n)) return Found(null, n.end)
            return (if (isEnglish) english(n, i) else french(n, i))
                ?: series(i, if (isEnglish) English else French)
                ?: plain(n, i, isEnglish)
        }

        /** "six" is in both languages: in "six thirty", the next word tells. */
        private fun onlyEnglish(i: Int) = next(i) != null && English.number(i) != null && French.number(i) == null

        private fun touchesHyphen(from: Int, end: Int) =
            text.getOrNull(words[from].start - 1) == '-' || (text.getOrNull(words[end - 1].end) == '-' && end < words.size)

        /** "deux ou trois", "one or two": a rough number, not a count. */
        private fun inSmallChoice(i: Int, n: Num): Boolean {
            if (n.value >= 10) return false
            val or = setOf("ou", "or")
            fun small(at: Int) = at in words.indices && (French.UNITS[words[at].low] ?: English.UNITS[words[at].low]) != null
            return (next(n.end) in or && next(n.end + 1) != null && small(n.end + 1) && (numberAt(n.end + 1)?.value ?: 10) < 10) ||
                (i >= 2 && previous(i) in or && next(i - 1) != null && small(i - 2))
        }

        private fun numberAt(i: Int): Num? = listOfNotNull(French.number(i), English.number(i)).maxByOrNull { it.end }

        /** Phrases that don't start with a number. */
        private fun phrase(i: Int): Found? {
            val low = words[i].low
            if ((low == "midi" || low == "minuit")) {
                val hour = if (low == "midi") 12L else 0L
                val (minutes, end) = frenchMinutes(i + 1) ?: return null
                return Found(frenchTime(hour, minutes), end)
            }
            if ((low == "premier" || low == "1er") && next(i + 1) in FRENCH_MONTHS) return Found("1er", i + 1)
            val at = if (low == "a" && next(i + 1) == "quarter") i + 1 else i
            if (words[at].low == "half" || words[at].low == "quarter") {
                val side = next(at + 1)
                val hour = next(at + 2)?.let { English.number(at + 2) }?.takeIf { it.value in 1..12 } ?: return null
                return when {
                    side == "past" -> Found("${hour.value}:${if (words[at].low == "half") 30 else 15}", hour.end)
                    side == "to" && words[at].low == "quarter" -> Found("${if (hour.value == 1L) 12 else hour.value - 1}:45", hour.end)
                    else -> null
                }
            }
            val ordinal = English.ordinal(i) ?: return null
            val dated = previous(i) in ENGLISH_MONTHS || (next(ordinal.end) == "of" && next(ordinal.end + 1) in ENGLISH_MONTHS) ||
                (previous(i) == "the" && i >= 2 && previous(i - 1) in ENGLISH_MONTHS)
            return if (dated) Found("${ordinal.value}${suffix(ordinal.value)}", ordinal.end) else null
        }

        private fun suffix(n: Long) = when {
            n in 11..13 -> "th"
            n % 10 == 1L -> "st"
            n % 10 == 2L -> "nd"
            n % 10 == 3L -> "rd"
            else -> "th"
        }

        // ------------------------------------------------------------ French units

        private fun french(n: Num, i: Int): Found? {
            val after = next(n.end)
            if (after == "heure" || after == "heures") {
                if (n.written?.any { !it.isDigit() } == true) return null
                val minutes = if (n.value <= 24) frenchMinutes(n.end + 1) else null
                // "dans une heure" is not a time.
                if (minutes == null) return if (n.value == 1L) null else Found("${n.value}h", n.end + 1)
                return Found(frenchTime(n.value, minutes.first), minutes.second)
            }
            if (after in FRENCH_MONTHS && n.value in 2..31) return Found("${n.value}", n.end)
            val (number, end) = decimal(n, "virgule", ",", French) ?: decimal(n, "point", ".", French) ?: (n.french() to n.end)
            val unit = next(end)
            return when {
                unit == "pour" && next(end + 1) == "cent" -> Found("$number %", end + 2)
                unit == "pourcent" || unit == "pourcents" -> Found("$number %", end + 1)
                unit == "euro" || unit == "euros" && !english -> {
                    val and = next(end + 1) == "et"
                    val from = if (and) end + 2 else end + 1
                    val cents = if (number.all { it.isDigit() } && next(from) != null) French.number(from)?.takeIf { it.value in 10..99 } else null
                    if (cents == null || (and && next(cents.end) != "centimes")) return Found("$number €", end + 1)
                    val last = if (next(cents.end) == "centimes") cents.end + 1 else cents.end
                    Found("$number,${cents.value} €", last)
                }
                end != n.end -> Found(number, end)
                else -> null
            }
        }

        /** The minutes said after an hour (negative before it, like "moins le quart"), and where they end. */
        private fun frenchMinutes(i: Int): Pair<Long, Int>? = when (val low = next(i)) {
            "et" -> when (next(i + 1)) {
                "demi", "demie" -> 30L to i + 2
                "quart" -> 15L to i + 2
                else -> null
            }
            "moins" ->
                if (next(i + 1) == "le" && next(i + 2) == "quart") {
                    -15L to i + 3
                } else {
                    next(i + 1)?.let { French.number(i + 1) }?.takeIf { it.value in setOf(5L, 10L, 20L, 25L) }?.let { -it.value to it.end }
                }
            null -> null
            else -> {
                val zero = low == "zéro" && next(i + 1) != null
                val m = if (zero) French.number(i + 1)?.takeIf { it.value in 1..9 }?.let { return it.value to it.end } else if (words[i].digits) words[i].raw.toLongOrNull()?.let { Num(it, i + 1) } else French.number(i)
                when {
                    m == null || m.value !in 1..59 -> null
                    next(m.end) == "minute" || next(m.end) == "minutes" -> m.value to m.end + 1
                    // "à trois heures deux personnes": not minutes.
                    m.value < 10 && m.value != 5L -> null
                    else -> m.value to m.end
                }
            }
        }

        private fun frenchTime(hour: Long, minutes: Long): String {
            val total = Math.floorMod(hour * 60 + minutes, 24 * 60L)
            return "${if (hour == 24L && minutes > 0) 24 else total / 60}h${(total % 60).toString().padStart(2, '0')}"
        }

        // ------------------------------------------------------------ English units

        private fun english(n: Num, i: Int): Found? {
            val after = next(n.end)
            if (n.value in 1..12 && n.written == null) {
                if (after == "o'clock" || after in AM_PM) return Found("${n.value}", n.end)
                val zero = after == "oh" || after == "o"
                val from = if (zero) n.end + 1 else n.end
                val m = next(from)?.let { English.number(from) }?.takeIf { it.value in (if (zero) 1L..9L else 10L..59L) }
                if (m != null && (next(m.end) in AM_PM || previous(i) in BEFORE_TIME)) {
                    return Found("${n.value}:${m.value.toString().padStart(2, '0')}", m.end)
                }
            }
            if (previous(i) in ENGLISH_MONTHS && n.value in 2..31) return Found("${n.value}", n.end)
            val (number, end) = decimal(n, "point", ".", English) ?: (n.english() to n.end)
            val unit = next(end)
            return when {
                unit == "percent" -> Found("$number%", end + 1)
                unit == "per" && next(end + 1) == "cent" -> Found("$number%", end + 2)
                unit == "dollars" || unit == "euros" || (unit == "dollar" && n.value == 1L && end == n.end) -> {
                    val sign = if (unit == "euros") "€" else "$"
                    val from = if (next(end + 1) == "and") end + 2 else end + 1
                    val cents = next(from)?.let { English.number(from) }?.takeIf { it.value in 1..99 && next(it.end) in setOf("cent", "cents") }
                    if (cents == null) Found("$sign$number", end + 1) else Found("$sign$number.${cents.value.toString().padStart(2, '0')}", cents.end + 1)
                }
                end != n.end -> Found(number, end)
                else -> null
            }
        }

        // ------------------------------------------------------------ numbers alone

        private fun decimal(n: Num, mark: String, sign: String, grammar: Grammar): Pair<String, Int>? {
            if (next(n.end) != mark || n.written != null) return null
            val decimals = StringBuilder()
            var at = n.end + 1
            while (next(at) != null) {
                val d = grammar.number(at) ?: break
                if (d.value > 999 || (decimals.isNotEmpty() && decimals.any { it != '0' } && d.value > 9)) break
                decimals.append(d.value)
                at = d.end
            }
            return if (decimals.isEmpty()) null else "${n.value}$sign$decimals" to at
        }

        /** Numbers said one after the other: a phone number or a code. */
        private fun series(i: Int, grammar: Grammar): Found? {
            val parts = mutableListOf<String>()
            var at = i
            while (at == i || next(at) != null) {
                val n = grammar.number(at) ?: break
                val zeroed = if (n.value == 0L && next(n.end) != null) grammar.number(n.end)?.takeIf { it.value in 0..9 } else null
                parts += if (zeroed != null) "0${zeroed.value}" else "${n.value}"
                at = (zeroed ?: n).end
            }
            return when {
                parts.size == 1 -> if (parts[0].length == 2 && parts[0][0] == '0') Found(parts[0], at) else null
                // Two in a row, like "deux trois" or "three thirty": unclear.
                parts.size == 2 -> Found(null, at)
                grammar == English && parts.size >= 4 && parts.all { it.length == 1 || it[0] == '0' } -> Found(parts.joinToString(""), at)
                else -> Found(parts.joinToString(" "), at)
            }
        }

        private fun plain(n: Num, i: Int, isEnglish: Boolean): Found {
            val keep = Found(null, n.end)
            val after = next(n.end)
            val single = n.end == i + 1
            val counted = after in COUNTED
            // A capital inside a sentence is a name, like "rue des Quatre Vents".
            if (i > 0 && words[i].raw[0].isUpperCase()) return keep
            val labelled = n.value == 1L && previous(i) in LABELS
            if ((n.value < 2 && !labelled) || after in FRACTIONS) return keep
            // "two and a half", "deux et demi"
            if (n.value < 10 && ((after == "and" && next(n.end + 1) == "a") || (after == "et" && next(n.end + 1) in setOf("demi", "demie")))) return keep
            if (single && words[i].low == "neuf" && !counted) return keep
            // "mille singeries", "cent fois": just many.
            if (single && words[i].low in setOf("cent", "mille") && (!counted || after == "fois")) return keep
            if (n.value == 2L && after == "points") return keep
            if (n.value == 4L && after in setOf("pattes", "quatre")) return keep
            if (n.value in 2..4 && !counted && previous(i) in TOGETHER) return keep
            return Found(if (isEnglish) n.english() else n.french(), n.end)
        }

        private fun Num.french() = written ?: grouped('\u202F')

        private fun Num.english() = written ?: grouped(',')

        private fun Num.grouped(separator: Char): String =
            if (value < 10_000) "$value" else "$value".reversed().chunked(3).joinToString("$separator").reversed()

        // ------------------------------------------------------------ grammars

        private abstract inner class Grammar(val units: Map<String, Long>) {
            abstract fun number(i: Int): Num?

            /** The number at [i] only if it follows the word before it. */
            protected fun following(i: Int, read: (Int) -> Num?): Num? = if (next(i) != null) read(i) else null

            protected fun low(i: Int) = words.getOrNull(i)?.low
        }

        private val French = object : FrenchGrammar() {}
        private val English = object : EnglishGrammar() {}

        private abstract inner class FrenchGrammar : Grammar(FRENCH_UNITS) {
            val UNITS get() = units

            private fun below100(i: Int): Num? {
                val low = low(i) ?: return null
                if (low == "quatre" && next(i + 1).let { it == "vingt" || it == "vingts" }) {
                    val rest = following(i + 2, ::below20)?.takeIf { it.value > 0 }
                    return Num(80 + (rest?.value ?: 0), rest?.end ?: (i + 2))
                }
                val tens = FRENCH_TENS[low] ?: return below20(i)
                if (next(i + 1) == "et" && (next(i + 2) == "un" || next(i + 2) == "une")) return Num(tens + 1, i + 3)
                if (next(i + 1) == "et" && tens == 60L && next(i + 2) == "onze") return Num(71, i + 3)
                val rest = following(i + 1, ::below20)?.takeIf { it.value in 1..(if (tens == 60L) 19 else 9) }
                return Num(tens + (rest?.value ?: 0), rest?.end ?: (i + 1))
            }

            private fun below20(i: Int): Num? {
                val n = units[low(i)] ?: return null
                if (n == 10L) next(i + 1)?.let { units[it] }?.takeIf { it in 7..9 }?.let { return Num(10 + it, i + 2) }
                return Num(n, i + 1)
            }

            private fun below1000(i: Int): Num? {
                val first = if (low(i) == "cent") Num(1, i) else below100(i) ?: return null
                val cent = if (first.end == i) i else first.end
                val isCent = if (cent == i) true else next(cent).let { it == "cent" || it == "cents" } && (first.value in 2..9 || first.value in 11..19)
                // "vingt pour cent" has no "cent" here, since "pour" stands between them.
                if (!isCent) return first
                val rest = following(cent + 1, ::below100)?.takeIf { it.value > 0 }
                return Num(first.value * 100 + (rest?.value ?: 0), rest?.end ?: (cent + 1))
            }

            private fun belowMillion(i: Int): Num? {
                val first = if (low(i) == "mille") Num(1, i) else below1000(i) ?: return null
                val mille = first.end
                if (mille != i && (next(mille) != "mille" || first.value < 2)) return first
                val rest = following(mille + 1, ::below1000)?.takeIf { it.value > 0 }
                return Num(first.value * 1000 + (rest?.value ?: 0), rest?.end ?: (mille + 1))
            }

            override fun number(i: Int): Num? = withMillions(belowMillion(i), setOf("million", "millions"), ::belowMillion)
        }

        private abstract inner class EnglishGrammar : Grammar(ENGLISH_UNITS) {
            val UNITS get() = units

            private fun below100(i: Int): Num? {
                val low = low(i) ?: return null
                val tens = ENGLISH_TENS[low] ?: return units[low]?.let { Num(it, i + 1) }
                val rest = next(i + 1)?.let { units[it] }?.takeIf { it in 1..9 }
                return Num(tens + (rest ?: 0), if (rest == null) i + 1 else i + 2)
            }

            private fun rest(i: Int, read: (Int) -> Num?): Num? =
                (if (next(i) == "and") following(i + 1, read) else following(i, read))?.takeIf { it.value > 0 }

            private fun below1000(i: Int): Num? {
                val a = low(i) == "a" && next(i + 1) == "hundred"
                val first = if (a) Num(1, i + 1) else below100(i) ?: return null
                if (next(first.end) != "hundred" || first.value == 0L) return first
                val rest = rest(first.end + 1, ::below100)
                // "a hundred people" is not a count.
                if (a && rest == null && next(first.end + 1) !in setOf("percent", "dollars", "euros", "thousand")) return null
                return Num(first.value * 100 + (rest?.value ?: 0), rest?.end ?: (first.end + 1))
            }

            private fun belowMillion(i: Int): Num? {
                val a = low(i) == "a" && next(i + 1) == "thousand"
                val first = if (a) Num(1, i + 1) else below1000(i) ?: return null
                if (next(first.end) != "thousand" || first.value == 0L) return first
                val rest = rest(first.end + 1, ::below1000)
                if (a && rest == null) return null
                return Num(first.value * 1000 + (rest?.value ?: 0), rest?.end ?: (first.end + 1))
            }

            override fun number(i: Int): Num? {
                val first = below100(i)
                // "twenty twenty-six", "nineteen ninety"
                if (first != null && first.value in 17..20) {
                    val second = following(first.end, ::below100)?.takeIf { it.value >= 10 }
                    if (second != null && following(second.end, ::below100) == null) return Num(first.value * 100 + second.value, second.end, year = true)
                }
                return withMillions(belowMillion(i), setOf("million"), ::belowMillion)
            }

            fun ordinal(i: Int): Num? {
                val low = low(i) ?: return null
                ENGLISH_ORDINALS[low]?.let { return Num(it, i + 1) }
                val tens = ENGLISH_TENS[low]?.takeIf { it <= 30 } ?: return null
                val unit = next(i + 1)?.let { ENGLISH_ORDINALS[it] }?.takeIf { it in 1..9 } ?: return null
                return Num(tens + unit, i + 2)
            }
        }

        /** "trois millions cinq cent mille" is one number; "trois millions" alone reads better as "3 millions". */
        private fun withMillions(first: Num?, names: Set<String>, read: (Int) -> Num?): Num? {
            if (first == null || next(first.end) !in names || next(first.end + 1) == null) return first
            val rest = read(first.end + 1)?.takeIf { it.value > 0 } ?: return first
            return Num(first.value * 1_000_000 + rest.value, rest.end)
        }
    }

    private fun numbers(from: Long, words: String) = words.split(' ').withIndex().associate { (i, w) -> w to from + i }

    private val FRENCH_UNITS =
        numbers(0, "zéro un deux trois quatre cinq six sept huit neuf dix onze douze treize quatorze quinze seize") + ("une" to 1L)
    private val FRENCH_TENS = mapOf(
        "vingt" to 20L, "trente" to 30L, "quarante" to 40L, "cinquante" to 50L, "soixante" to 60L,
        "septante" to 70L, "huitante" to 80L, "nonante" to 90L,
    )
    private val ENGLISH_UNITS = numbers(
        0,
        "zero one two three four five six seven eight nine ten eleven twelve thirteen fourteen fifteen sixteen seventeen eighteen nineteen",
    )
    private val ENGLISH_TENS = mapOf(
        "twenty" to 20L, "thirty" to 30L, "forty" to 40L, "fifty" to 50L, "sixty" to 60L, "seventy" to 70L, "eighty" to 80L, "ninety" to 90L,
    )
    private val ENGLISH_ORDINALS = numbers(
        1,
        "first second third fourth fifth sixth seventh eighth ninth tenth eleventh twelfth thirteenth fourteenth fifteenth sixteenth " +
            "seventeenth eighteenth nineteenth twentieth",
    ) + ("thirtieth" to 30L)

    private fun set(words: String) = words.split(' ').toSet()

    private val FRENCH_MONTHS = set("janvier février mars avril mai juin juillet août aout septembre octobre novembre décembre")
    private val ENGLISH_MONTHS = set("january february march april may june july august september october november december")
    private val AM_PM = set("am pm a.m p.m a.m. p.m.")
    private val BEFORE_TIME = set("at by until till around before after from since")

    /** "tous les deux", "à deux", "the two of us": people or things together, unless something counted follows. */
    private val TOGETHER = set("les ces mes tes ses nos vos leurs des en à nous vous eux elles entre sur tous toutes the these those us you them in of")
    private val LABELS = set("numéro version page chapitre étape niveau number chapter step level")
    private val FRACTIONS = set("tiers quart quarts cinquième cinquièmes sixième sixièmes dixième dixièmes third thirds quarter quarters fifth fifths halves")
    private val COUNTED = set(
        "an ans année années mois semaine semaines jour jours minute minutes seconde secondes mètre mètres kilomètre kilomètres " +
            "centimètre centimètres millimètre millimètres kilo kilos gramme grammes litre litres degré degrés personne personnes " +
            "fois page pages million millions milliard milliards " +
            "year years month months week weeks day days hour hours second seconds meter meters metre metres mile miles kilometers " +
            "kilometres kilograms grams liters litres degrees people times billion inches feet pounds",
    )
}
