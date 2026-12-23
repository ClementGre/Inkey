package io.github.clementgre.inkey.core

/** The language of a text, told from its most common small words. Enough to keep a language model from switching. */
enum class Language(val label: String, words: String, private val letters: String) {
    FRENCH(
        "French",
        "je tu il elle on nous vous ils elles le la les un une des du de et est es suis sont ai as a avez ont que qui quoi pour pas ne " +
            "dans sur avec ce cet cette ça ca c j t d l n s qu mon ma mes ton ta tes son sa ses votre vos notre nos mais ou où donc " +
            "car si plus très tres bien merci bonjour salut demain oui non peux peut veux au aux en y me te se lui leur être faire fait stp",
        "éèêàùçœëïûî",
    ),
    ENGLISH(
        "English",
        "i you he she it we they the a an of to and is are am was were be been have has had do does did that this these those for not " +
            "in on with my your his her its our their but or so if at by from as can could will would should just about what when " +
            "where who how thanks hello hi please yes no me him them us get got there here i'm don't it's",
        "",
    ),
    SPANISH(
        "Spanish",
        "yo tú él ella nosotros ellos el la los las un una de del y es son soy está estoy que quien para por no en con mi tu su pero " +
            "o si más muy bien gracias hola mañana sí se me te lo le al como cuando donde este esta esto hay ser hacer",
        "ñ¿¡áíóú",
    ),
    GERMAN(
        "German",
        "ich du er sie es wir ihr der die das ein eine einen dem den des und ist sind bin war haben hat habe dass für nicht in auf mit " +
            "mein dein sein aber oder wenn sehr gut danke hallo morgen ja nein zu von im am bitte kann noch auch wie was wo",
        "äöüß",
    ),
    ITALIAN(
        "Italian",
        "io tu lui lei noi voi loro il lo la i gli le un una di del della e è sono sei ho hai ha che chi per non in con mio tuo suo ma " +
            "o se più molto bene grazie ciao domani sì si mi ti ci al come quando dove questo questa anche",
        "ìò",
    ),
    PORTUGUESE(
        "Portuguese",
        "eu tu ele ela nós eles o a os as um uma de do da e é são sou está estou que quem para por não em no na com meu seu mas ou se " +
            "mais muito bem obrigado obrigada olá amanhã sim me te ao como quando onde este esta isso você",
        "ãõ",
    ),
    ;

    private val words = words.split(' ').toSet()

    private fun score(tokens: List<String>, text: String): Double =
        tokens.count { it in words } + 0.5 * text.count { it in letters }

    companion object {
        private val SPLIT = Regex("[^\\p{L}]+")

        /** Null when the text is too short, or could be in several languages. */
        fun of(text: String): Language? {
            val lower = text.lowercase()
            val tokens = lower.split(SPLIT).filter { it.isNotEmpty() }
            val ranked = entries.map { it to it.score(tokens, lower) }.sortedByDescending { it.second }
            val (best, score) = ranked[0]
            return best.takeIf { score >= 2 && score >= ranked[1].second * 1.2 }
        }

        /** Whether [answer] is clearly in another language than [original]. */
        fun changed(original: String, answer: String): Boolean {
            val before = of(original) ?: return false
            val after = of(answer) ?: return false
            return before != after
        }
    }
}
