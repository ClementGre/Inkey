package io.github.clementgre.inkey.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class SpeechSegmentsTest {
    private val long = "je voulais te dire que la réunion de demain est annulée"

    @Test fun aShortLastResultKeepsTheLongLiveText() {
        val s = SpeechSegments()
        s.onPartial(long, 200)
        s.onFinal("est annulée")
        assertEquals(long, s.text)
    }

    @Test fun anEmptyLastResultKeepsTheLiveText() {
        for (result in listOf(null, "", " ")) {
            val s = SpeechSegments()
            s.onPartial(long, 200)
            s.onFinal(result)
            assertEquals(long, s.text)
        }
    }

    @Test fun aBetterLastResultReplacesTheLiveText() {
        val s = SpeechSegments()
        s.onPartial(long, 200)
        s.onFinal("Je voulais te dire que la réunion de demain est annulée.")
        assertEquals("Je voulais te dire que la réunion de demain est annulée.", s.text)
    }

    @Test fun startingAgainAfterAPauseAddsAPiece() {
        val s = SpeechSegments()
        s.onPartial(long, 200)
        s.onPartial("on", 1500)
        assertEquals("$long on", s.text)
        s.onPartial("on se voit lundi", 200)
        s.onFinal("On se voit lundi.")
        assertEquals("$long On se voit lundi.", s.text)
    }

    @Test fun startingAgainWithTheSameWordLosesNothing() {
        val s = SpeechSegments()
        s.onPartial(long, 200)
        s.onPartial("je", 1500)
        assertEquals(long, s.text)
        s.onFinal("je")
        assertEquals(long, s.text)
    }

    @Test fun correctionsOfTheFirstWordsAreNotPieces() {
        val s = SpeechSegments()
        s.onPartial("et de", 200)
        s.onPartial("elle", 200)
        s.onPartial("elle vient", 200)
        assertEquals("elle vient", s.text)
    }

    @Test fun segmentsAddUp() {
        val s = SpeechSegments()
        s.onPartial("bonjour marie", 200)
        s.onSegment("Bonjour Marie.")
        s.onPartial("tu vas bien", 200)
        s.onSegment("Tu vas bien ?")
        s.onFinal(null)
        assertEquals("Bonjour Marie. Tu vas bien ?", s.text)
    }

    @Test fun aLastResultWithEverythingIsNotAddedTwice() {
        val s = SpeechSegments()
        s.onSegment("bonjour marie")
        s.onPartial("tu vas bien", 200)
        s.onFinal("Bonjour Marie, tu vas bien ?")
        assertEquals("Bonjour Marie, tu vas bien ?", s.text)
    }
}

class DictationEditsTest {
    @Test fun nothingRemovedChangesNothing() = assertEquals("on se voit demain", DictationEdits().apply("on se voit demain"))

    @Test fun goesOnAfterARemoval() {
        val e = DictationEdits()
        assertTrue(e.removeLastWord("on se voit demain"))
        assertEquals("on se voit", e.apply("on se voit demain"))
        assertEquals("on se voit lundi matin", e.apply("on se voit demain lundi matin"))
    }

    @Test fun removesSeveralWordsAndThenNewOnes() {
        val e = DictationEdits()
        e.removeLastWord("on se voit demain")
        e.removeLastWord("on se voit demain")
        assertEquals("on se", e.apply("on se voit demain"))
        e.removeLastWord("on se voit demain retrouve lundi")
        assertEquals("on se retrouve mardi", e.apply("on se voit demain retrouve lundi mardi"))
    }

    @Test fun laterCorrectionsDontBringWordsBack() {
        val e = DictationEdits()
        e.removeLastWord("on se voit de main")
        assertEquals("on se voit de lundi", e.apply("On se voit demain, lundi"))
        val cut = DictationEdits()
        cut.removeLastWord("on se voit de")
        assertEquals("on se voit lundi", cut.apply("on se voit demain lundi"))
    }

    @Test fun aNumberInDigitsGoesAtOnce() {
        val e = DictationEdits()
        val spoken = "on se voit à quinze heures trente"
        e.removeLastWord(spoken, SpokenNumbers::toDigits)
        assertEquals("on se voit à", e.apply(spoken, SpokenNumbers::toDigits))
        assertEquals("on se voit à 16h", e.apply("$spoken seize heures", SpokenNumbers::toDigits))
    }

    @Test fun punctuationGoesWithItsWord() {
        val e = DictationEdits()
        e.removeLastWord("Tu viens demain ?")
        assertEquals("Tu viens", e.apply("Tu viens demain ?"))
    }

    @Test fun tellsWhenNothingIsLeft() {
        val e = DictationEdits()
        assertTrue(e.removeLastWord("bonjour"))
        assertEquals("", e.apply("bonjour"))
        assertFalse(e.removeLastWord("bonjour"))
        assertEquals("salut", e.apply("bonjour salut"))
    }

    @Test fun aShorterFinalTextKeepsWhatWasLeft() {
        val e = DictationEdits()
        e.removeLastWord("on se voit demain matin")
        assertEquals("on se voit demain", e.apply("on se"))
    }
}
