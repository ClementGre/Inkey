package io.github.clementgre.inkey.core

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class EndOfSpeechTest {
    @Test fun quietSpeechIsNotSilence() {
        val end = EndOfSpeech(silence = 4f)
        end.onVolume(0.1f, 1f)
        end.onVolume(0.01f, 10f)
        end.onTranscribed(wordEnd = 9.5f, until = 10f)
        assertFalse(end.isOver(10f))
    }

    @Test fun waitsForTheTranscriptionToCatchUp() {
        val end = EndOfSpeech(silence = 4f)
        end.onTranscribed(wordEnd = 2f, until = 3f)
        assertFalse(end.isOver(10f))
        end.onTranscribed(wordEnd = 2f, until = 7f)
        assertTrue(end.isOver(10f))
    }

    @Test fun loudSpeechWithoutWordsIsNotSilence() {
        val end = EndOfSpeech(silence = 4f)
        end.onTranscribed(wordEnd = 2f, until = 9f)
        end.onVolume(0.1f, 9f)
        assertFalse(end.isOver(10f))
    }

    @Test fun aKeyPressStartsThePauseAgain() {
        val end = EndOfSpeech(silence = 8f)
        end.onTranscribed(wordEnd = 2f, until = 12f)
        end.onActivity(9f)
        assertFalse(end.isOver(12f))
        assertTrue(end.isOver(17.5f))
    }

    @Test fun neverOverBeforeTheFirstWord() {
        val end = EndOfSpeech(silence = 4f)
        end.onTranscribed(wordEnd = null, until = 20f)
        assertFalse(end.isOver(20f))
    }

    @Test fun lostWords() {
        assertTrue(lostWords("", "Bonjour"))
        assertTrue(lostWords("Je viens", "Je viens demain avec Marie"))
        assertFalse(lostWords("Je viens demain avec Marie.", "Je viens demain avec marie euh"))
        assertFalse(lostWords("", ""))
    }
}
