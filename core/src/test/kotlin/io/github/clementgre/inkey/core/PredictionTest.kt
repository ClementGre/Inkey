package io.github.clementgre.inkey.core

import java.io.DataInputStream
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class PredictionTest {
    private fun model(language: String) =
        DataInputStream(File("../app/src/main/assets/words_$language.bin").inputStream().buffered()).use(NgramModel::read)

    private val predictor = WordPredictor(listOf(model("fr"), model("en")))

    @Test fun splitsContext() {
        assertEquals(Tokens.Context(Tokens.START, "je", "", listOf("je")), Tokens.context("Je "))
        assertEquals(Tokens.Context("que", "j'", "a", listOf("que", "j'")), Tokens.context("Que j’a"))
        assertEquals(Tokens.Context("que", "j'", "", listOf("que", "j'")), Tokens.context("que j'"))
        assertEquals("aujourd'h", Tokens.context("à aujourd'h").partial)
        assertEquals(Tokens.START, Tokens.context("Ok. ").previous)
        assertNull(Tokens.context("Ok, ").previous)
    }

    @Test fun suggestsInBothLanguages() {
        assertTrue("you" in predictor.suggest("How are "), predictor.suggest("How are ").toString())
        val fr = predictor.suggest("Est-ce que tu ")
        assertTrue(fr.any { it in setOf("as", "es", "peux", "veux") }, fr.toString())
        assertEquals(3, predictor.suggest("").size)
    }

    @Test fun finishesWordsWithoutAccents() {
        assertTrue("très" in predictor.suggest("C'est tre"), predictor.suggest("C'est tre").toString())
        assertTrue(predictor.suggest("Il est très").none { it == "très" })
    }

    @Test fun elisionsComeWithTheirWord() {
        val s = predictor.suggest("Je crois que j")
        assertTrue(s.any { it.startsWith("j'") && it.length > 2 }, s.toString())
        assertTrue(s.none { it.endsWith("'") }, s.toString())
    }

    @Test fun nothingRightAfterDigitsOrPunctuation() {
        assertEquals(emptyList(), predictor.suggest("Il est 3"))
        assertEquals(emptyList(), predictor.suggest("Fini."))
    }

    @Test fun learnsNewWordsOnceTheyRepeat() {
        repeat(2) { predictor.learn("On se voit chez Zorblax") }
        assertTrue("Zorblax" !in predictor.suggest("On se voit chez "))
        predictor.learn("On se voit chez Zorblax")
        assertEquals("Zorblax", predictor.suggest("On se voit chez ").first())
        val restored = WordPredictor(listOf(model("fr"))).apply { load(predictor.learned.save()) }
        assertEquals("Zorblax", restored.suggest("On se voit chez ").first())
        predictor.learned.clear()
        assertTrue("Zorblax" !in predictor.suggest("On se voit chez Zor"))
    }

    @Test fun doesNotLearnHandlesOrCodes() {
        repeat(5) { predictor.learn("@zorblax"); predictor.learn("12zorblax") }
        assertEquals(emptyList(), predictor.suggest("zorb"))
    }

    @Test fun forgetsAWord() {
        val word = predictor.suggest("Je ").first()
        predictor.learned.forget(word)
        assertTrue(word !in predictor.suggest("Je "))
        assertTrue(LearnedWords().apply { load(predictor.learned.save()) { true } }.isForgotten(word))
        predictor.learned.restore(word)
        assertEquals(word, predictor.suggest("Je ").first())
    }

    @Test fun matchesCase() {
        assertEquals("Bonjour", matchCase("bonjour", "", ShiftState.ONCE))
        assertEquals("Bonjour", matchCase("bonjour", "Bon", ShiftState.OFF))
        assertEquals("BONJOUR", matchCase("bonjour", "BON", ShiftState.OFF))
        assertEquals("bonjour", matchCase("bonjour", "b", ShiftState.OFF))
    }
}

class SentenceEndingsTest {
    @Test fun readsEndings() {
        assertEquals("demain soir.", SentenceEndings.parse("demain soir.", "On se voit "))
        assertEquals(" demain soir.", SentenceEndings.parse("On se voit demain soir.", "On se voit"))
        assertEquals("our à tous", SentenceEndings.parse("Bonjour à tous", "Bonj"))
        assertEquals(", merci", SentenceEndings.parse(", merci", "Très bien"))
        assertNull(SentenceEndings.parse("  \n", "On se voit"))
    }

    @Test fun endsOnlyStartedSentences() {
        assertTrue(SentenceEndings.wanted("Salut. Je voulais te "))
        assertTrue(!SentenceEndings.wanted("Je voulais te dire. Oui"))
    }
}

class RewriteTest {
    @Test fun keepsTheSpacesAround() = assertEquals(" Je suis là.\n", Rewrite.parse("Je suis là.\n\n", " je sui la\n"))

    @Test fun dropsAddedQuotesOnly() {
        assertEquals("Bonjour", Rewrite.parse("\"Bonjour\"", "bonjour"))
        assertEquals("\"Bonjour\"", Rewrite.parse("\"Bonjour\"", "\"bonjour\""))
        assertNull(Rewrite.parse(" ", "bonjour"))
    }
}

class QuickSuggestionsTest {
    @Test fun solvesSums() {
        mapOf(
            "24*3=" to "72", "Total : 24 × 3 = " to "72", "2+3*4=" to "14", "(2+3)x4=" to "20", "10/4=" to "2.5",
            "2,5*2,5=" to "6,25", "1/3=" to "0.333333", "-3+1=" to "-2", "200*15%=" to "30", "5²=" to "25", "2^10=" to "1024",
            "0.1+0.2=" to "0.3", "100-20-5=" to "75",
        ).forEach { (sum, result) -> assertEquals(result, QuickMath.answer(sum), sum) }
    }

    @Test fun leavesTheRestAlone() {
        listOf("24*3", "x=", "12=", "1/0=", "a = ", "https://a.b/?c-2=", "2**3=", "9^99999=", "=", "(2+3=").forEach { assertNull(QuickMath.answer(it), it) }
    }

    @Test fun suggestsEmoji() {
        val emoji = File("../app/src/main/assets/emoji.tsv").useLines { EmojiWords(it) }
        assertEquals("🎂", emoji.suggest("Joyeux anniversaire").first())
        assertEquals("🎂", emoji.suggest("Joyeux anniversaire ").first())
        assertEquals("🍕", emoji.suggest("deux pizzas").first())
        assertEquals("❤️", emoji.suggest("mon cœur ").first())
        assertEquals(emptyList(), emoji.suggest("Je suis "))
        assertEquals(emptyList(), emoji.suggest("pizza. "))
    }

    @Test fun completesSavedTexts() {
        val saved = listOf("adr" to "12 rue des Lilas, Lyon", "" to "clement@example.com")
        assertEquals(ShortcutCompletions.Completion(3, "12 rue des Lilas, Lyon"), ShortcutCompletions.match("J'habite adr", saved))
        assertEquals(ShortcutCompletions.Completion(4, "clement@example.com"), ShortcutCompletions.match("Clém", saved))
        assertNull(ShortcutCompletions.match("cl", saved))
        assertNull(ShortcutCompletions.match("adr ", saved))
        assertNull(ShortcutCompletions.match("clement@example.com", saved))
    }

    @Test fun cleansUpDictations() {
        assertEquals("On se voit demain à midi.", DictationCleanup.parse("\"On se voit demain à midi.\"\n", "euh on se voit demain a midi"))
        assertNull(DictationCleanup.parse("Bien sûr ! Voici le texte corrigé, avec quelques explications sur les changements.", "on se voit demain"))
        assertNull(DictationCleanup.parse(" ", "on se voit demain"))
        assertTrue("digits" in DictationCleanup.prompt("à quinze heures", digits = true))
        assertTrue("digits" !in DictationCleanup.prompt("à quinze heures", digits = false))
    }

    @Test fun tellsLanguages() {
        mapOf(
            "salut jean, jai pas recu le document que tu devait menvoyer hier" to Language.FRENCH,
            "je peux pas venir ce soir desole" to Language.FRENCH,
            "Le meeting est décalé à jeudi, je t'envoie le link du call" to Language.FRENCH,
            "Hey Jean, I haven't gotten that doc you were supposed to send" to Language.ENGLISH,
            "Hola, no puedo ir a la fiesta de mañana" to Language.SPANISH,
            "Ich kann heute leider nicht kommen, es ist zu viel" to Language.GERMAN,
            "Ciao, non posso venire perché sono al lavoro" to Language.ITALIAN,
            "Olá, não posso ir à festa porque estou doente" to Language.PORTUGUESE,
            "ok" to null, "Slack 14h" to null,
        ).forEach { (text, language) -> assertEquals(language, Language.of(text), text) }
        assertTrue(Language.changed("on se voit demain à la gare", "See you at the station tomorrow, it will be fun"))
        assertFalse(Language.changed("on se voit demain à la gare", "Rendez-vous demain à la gare, je suis content"))
    }

    @Test fun rewritesInTheLanguageOfTheText() {
        for (how in Rewrite.entries) {
            assertTrue("en français" in how.prompt("on se voit demain à la gare"))
            assertTrue("must be in English" in how.prompt("see you at the station when you are there"))
            assertTrue("same language" in how.prompt("Slack 14h Zoom"))
        }
        assertNull(DictationCleanup.parse("I'll see you at the station.", "on se voit demain à la gare"))
        assertNull(SentenceEndings.parse("you are going to be there with me", "Je voulais te dire que tu es"))
    }

    @Test fun countsUsage() {
        val log = UsageLog.load(null).add(100, 1, 2000).add(100, 1, 1000).add(103, 1, 5000)
        assertEquals(UsageLog.Usage(2, 3000), log.on(100))
        assertEquals(UsageLog.Usage(3, 8000), UsageLog.load(log.save()).lastWeek(103))
        assertEquals(UsageLog.Usage(1, 5000), log.lastWeek(107))
        assertEquals(UsageLog.Usage(1, 5000), log.add(108, 0, 0).lastWeek(108))
        // An hour at 5 W out of 20 Wh.
        assertEquals(25.0, UsageLog.Usage(1, 3_600_000).batteryPercent(20.0), 0.001)
        assertEquals(UsageLog.Usage(), UsageLog.load("junk;1,2").lastWeek(1))
    }

    @Test fun fixesSingleWords() {
        for (word in listOf("SAVA !", "jai", " tomorow ")) {
            assertEquals(listOf(Rewrite.FIX), Rewrite.offered(word), word)
            assertTrue(Rewrite.FIX.prompt(word).endsWith("\n${word.trim()} =>"), word)
        }
        assertEquals(Rewrite.entries, Rewrite.offered("ça va ?"))
        assertEquals("ça va", Rewrite.parse("sava => ça va", "sava"))
        assertEquals("Ça va !", Rewrite.parse("Ça va !", "SAVA !"))
        assertTrue("Ne change rien d'autre" in Rewrite.FIX.prompt("on se voit demain à la gare"))
    }
}
