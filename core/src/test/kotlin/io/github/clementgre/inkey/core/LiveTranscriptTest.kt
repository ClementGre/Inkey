package io.github.clementgre.inkey.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class LiveTranscriptTest {
    /** Words of 0.4 s; "|" is a pause of 2 s. */
    private fun spoken(text: String): List<SpokenWord> {
        var time = 0f
        return text.split(' ').mapNotNull { word ->
            if (word == "|") {
                time += 2f
                null
            } else {
                SpokenWord(word, time, time + 0.4f).also { time += 0.4f }
            }
        }
    }

    private fun LiveTranscript.hear(text: String): Float? =
        spoken(text).let { words -> update(words, words.last().end) { from, to -> (from + to) / 2 } }

    private val LiveTranscript.locked get() = textWith(emptyList())

    @Test fun locksASentenceOnceTheNextWordsConfirmIt() {
        val t = LiveTranscript()
        assertNull(t.hear("Je viens demain. Tu peux"))
        assertNull(t.hear("Je viens demain. Tu peux me"))
        assertEquals(1.2f, assertNotNull(t.hear("Je viens demain. Tu peux me chercher")), 0.01f)
        assertEquals("Je viens demain.", t.locked)
        assertEquals("Je viens demain. Tu peux me chercher ?", t.textWith(spoken("Tu peux me chercher ?")))
    }

    @Test fun aPauseLocksNothing() {
        val t = LiveTranscript()
        t.hear("Je voulais te dire que. | |")
        t.hear("Je voulais te dire que | | finalement je ne viens")
        assertNull(t.hear("Je voulais te dire que | | finalement je ne viens pas demain"))
        assertEquals("", t.locked)
    }

    @Test fun oneTranscriptionIsNotEnough() {
        val t = LiveTranscript()
        t.hear("Je viens demain si tu peux me chercher")
        assertNull(t.hear("Je viens demain. Si tu peux me chercher"))
        assertNotNull(t.hear("Je viens demain. Si tu peux me chercher"))
    }

    @Test fun abbreviationsNumbersAndHesitationsDontEndASentence() {
        for (text in listOf("Demande à M. Martin de venir demain matin", "It costs 3. five or six euros more", "Je pense que... Marie va venir demain matin", "Ask Dr. Smith about it before you leave")) {
            val t = LiveTranscript()
            t.hear(text)
            assertNull(t.hear(text), text)
        }
    }

    @Test fun locksTheLastConfirmedSentence() {
        val t = LiveTranscript()
        val text = "Bonjour Paul. Je viens demain. Tu peux me chercher"
        t.hear(text)
        t.hear(text)
        assertEquals("Bonjour Paul. Je viens demain.", t.locked)
    }

    @Test fun longSpeechWithoutASentenceEndIsLockedAtAPause() {
        val t = LiveTranscript()
        val text = (1..25).joinToString(" ") { "avant$it" } + " | " + (1..25).joinToString(" ") { "après$it" }
        t.hear(text)
        assertNotNull(t.hear(text))
        assertTrue(t.locked.endsWith("avant25"))
        assertEquals("${t.locked} après1 après2", t.textWith(spoken("Après1 après2")))
    }

    @Test fun longSpeechIsLockedEvenWhenTranscriptionsDisagree() {
        val t = LiveTranscript()
        t.hear((1..80).joinToString(" ") { "un$it" })
        assertNotNull(t.hear((1..80).joinToString(" ") { "deux$it" }))
    }

    @Test fun joinsPiecesOfWords() {
        val words = SpokenWord.join(listOf(" pl", "ut", "ôt", " ?", " Ou", "i", "."), List(7) { it * 1f }, List(7) { 0.5f })
        assertEquals(listOf(SpokenWord("plutôt ?", 0f, 2.5f), SpokenWord("Oui.", 4f, 5.5f)), words)
    }

    @Test fun cutsWhereItIsQuiet() {
        val audio = FloatArray(16_000) { if (it in 8_000..9_600) 0f else 0.5f }
        assertTrue(quietestPoint(audio, 16_000, 0f, 1f) in 0.5f..0.6f)
    }
}
