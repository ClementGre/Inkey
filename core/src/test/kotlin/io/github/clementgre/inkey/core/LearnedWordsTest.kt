package io.github.clementgre.inkey.core

import io.github.clementgre.inkey.core.LearnedWords.Entry
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class LearnedWordsTest {
    private val dictionary = setOf("on", "se", "voit", "chez", "demain")
    private val learned = LearnedWords()

    /** Learns each word of [text] as if it was typed. */
    private fun type(text: String) {
        val words = text.split(' ')
        words.forEachIndexed { i, w ->
            val c = Tokens.context(words.take(i + 1).joinToString(" "))
            learned.add(c.before, c.previous, w, dictionary::contains)
        }
    }

    private fun suggested(before: String?, previous: String?) =
        buildList { learned.score(before, previous, "") { w, _ -> add(w.lowercase()) } }.toSet()

    @Test fun aTypoWaitsAndLeavesNoContext() {
        type("on se voiy demain")
        assertEquals(listOf(Entry("voiy", 1)), learned.waiting())
        assertTrue(learned.words().none { it.word == "voiy" })
        // Only its own line has it.
        assertEquals(listOf("?\tvoiy\t1"), learned.save().lines().filter { "voiy" in it })
    }

    @Test fun anUnknownWordIsLearnedTheThirdTime() {
        repeat(3) { type("on se voit chez Zorblax") }
        assertEquals(emptyList(), learned.waiting())
        assertTrue(Entry("Zorblax", 3) in learned.words())
        assertTrue("zorblax" in suggested("voit", "chez"))
    }

    @Test fun removedWordsAreNotLearnedAgain() {
        repeat(3) { type("chez Zorblax demain") }
        learned.forget("Zorblax")
        repeat(5) { type("chez Zorblax demain") }
        assertEquals(listOf("zorblax"), learned.forgotten())
        assertEquals(listOf("!\tzorblax\t1"), learned.save().lines().filter { "zorblax" in it.lowercase() })
    }

    @Test fun renamingKeepsWhatFollows() {
        repeat(3) { type("chez zorblqx demain") }
        type("chez zorblqx demain")
        learned.rename("zorblqx", "Zorblax")
        assertFalse("zorblqx" in learned.save())
        assertTrue("zorblax" in suggested(null, "chez"))
        assertTrue("demain" in suggested(null, "zorblax"))
        // Typing it in lowercase doesn't undo the capital.
        type("chez zorblax")
        assertTrue(learned.words().any { it.word == "Zorblax" && it.byHand })
    }

    @Test fun savesAndLoadsEverything() {
        repeat(3) { type("chez Zorblax demain") }
        type("on se voiy")
        learned.addByHand("Inkey")
        learned.forget("se")
        val restored = LearnedWords().apply { load(learned.save(), dictionary::contains) }
        assertEquals(learned.words(), restored.words())
        assertEquals(learned.words().size, restored.size)
        assertEquals(learned.waiting(), restored.waiting())
        assertEquals(learned.forgotten(), restored.forgotten())
        assertFalse(restored.changed)
    }

    @Test fun oldFilesLoseTheirTypos() {
        learned.load("!\tbeurk\t1\n\tVoiy\t1\n\tdemain\t1\n\tZorblax\t4\nse\tvoiy\t1\nvoiy\tdemain\t1\nchez\tzorblax\t4\nbroken line\n\tx\tnan", dictionary::contains)
        assertEquals(listOf(Entry("Voiy", 1)), learned.waiting())
        assertEquals(listOf("Zorblax", "demain"), learned.words().map { it.word })
        assertEquals(listOf("beurk"), learned.forgotten())
        assertEquals(1, learned.save().lines().count { "voiy" in it.lowercase() })
        assertTrue("zorblax" in suggested(null, "chez"))
    }

    @Test fun onlyWholeWordsCanBeAdded() {
        listOf("Clément", "peut-être", "aujourd'hui").forEach { assertTrue(LearnedWords.isWord(it), it) }
        listOf("", "deux mots", "3x", "@nom", "fin.", "a\tb").forEach { assertFalse(LearnedWords.isWord(it), it) }
    }

    @Test fun aWordIsLearnedWhenTheNextOneStarts() {
        val pending = PendingWord()
        assertNull(pending.finished("on"))
        assertEquals("on", pending.finished("on se"))
        assertEquals("on se", pending.take())
        assertNull(pending.take())
    }

    @Test fun aWordCorrectedRightAwayIsDropped() {
        val pending = PendingWord()
        pending.finished("on se voiy")
        assertNull(pending.changed("on se voiy", "", deleting = true))
        assertNull(pending.changed("on se voi", "", deleting = true))
        assertNull(pending.finished("on se voit"))
        assertEquals("on se voit", pending.take())
    }

    @Test fun takingTheSpaceBackCountsOnce() {
        val pending = PendingWord()
        pending.finished("on se voit")
        pending.changed("on se voit", "", deleting = true)
        assertNull(pending.finished("on se voit"))
        assertEquals("on se voit", pending.take())
    }

    @Test fun aSentMessageIsLearnedAndADeletedOneIsNot() {
        val pending = PendingWord()
        pending.finished("demain")
        assertEquals("demain", pending.changed("", "", deleting = false))
        pending.finished("demaim")
        assertNull(pending.changed("", "", deleting = true))
        assertNull(pending.take())
    }
}
