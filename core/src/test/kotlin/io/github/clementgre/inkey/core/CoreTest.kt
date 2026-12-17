package io.github.clementgre.inkey.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class GesturesTest {
    private fun dir(dx: Float, dy: Float) = Gestures.direction(dx, dy, minDistance = 20f)

    @Test fun smallMovementIsATap() = assertEquals(Dir.CENTER, dir(5f, -10f))

    @Test fun eightDirections() {
        assertEquals(Dir.RIGHT, dir(50f, 0f))
        assertEquals(Dir.TOP_RIGHT, dir(40f, -40f))
        assertEquals(Dir.TOP, dir(0f, -50f))
        assertEquals(Dir.TOP_LEFT, dir(-40f, -40f))
        assertEquals(Dir.LEFT, dir(-50f, 0f))
        assertEquals(Dir.BOTTOM_LEFT, dir(-40f, 40f))
        assertEquals(Dir.BOTTOM, dir(0f, 50f))
        assertEquals(Dir.BOTTOM_RIGHT, dir(40f, 40f))
    }

    @Test fun sectorEdges() {
        // 20° above horizontal is still RIGHT, 25° is TOP_RIGHT.
        assertEquals(Dir.RIGHT, dir(100f, -36f))
        assertEquals(Dir.TOP_RIGHT, dir(100f, -47f))
        // Slightly below horizontal on the left is still LEFT.
        assertEquals(Dir.LEFT, dir(-100f, 10f))
    }
}

class ShiftTest {
    @Test fun cycle() {
        assertEquals(ShiftState.ONCE, ShiftState.OFF.up())
        assertEquals(ShiftState.LOCKED, ShiftState.ONCE.up())
        assertEquals(ShiftState.OFF, ShiftState.ONCE.afterTyping())
        assertEquals(ShiftState.LOCKED, ShiftState.LOCKED.afterTyping())
    }

    @Test fun apply() {
        assertEquals("Qu", ShiftState.ONCE.apply("qu"))
        assertEquals("QU", ShiftState.LOCKED.apply("qu"))
        assertEquals("É", ShiftState.ONCE.apply("é"))
        assertEquals("ç", ShiftState.OFF.apply("ç"))
        assertEquals("?", ShiftState.LOCKED.apply("?"))
        assertEquals("µ", ShiftState.LOCKED.apply("µ"))
    }
}

class TextOpsTest {
    @Test fun wordBefore() {
        assertEquals(5, TextOps.wordLengthBefore("hello"))
        assertEquals(6, TextOps.wordLengthBefore("salut hello "))
        assertEquals(3, TextOps.wordLengthBefore("ça va..."))
        assertEquals(0, TextOps.wordLengthBefore(""))
        assertEquals(4, TextOps.wordLengthBefore("l'été "))
    }

    @Test fun wordAfter() {
        assertEquals(6, TextOps.wordLengthAfter(" monde demain"))
        assertEquals(0, TextOps.wordLengthAfter(""))
    }

    @Test fun doubleSpace() {
        assertTrue(TextOps.shouldDoubleSpacePeriod("Bonjour "))
        assertTrue(TextOps.shouldDoubleSpacePeriod("v2 "))
        assertFalse(TextOps.shouldDoubleSpacePeriod("Bonjour. "))
        assertFalse(TextOps.shouldDoubleSpacePeriod(" "))
        assertFalse(TextOps.shouldDoubleSpacePeriod("Bonjour"))
    }
}

class ClipSnippetsTest {
    private fun kinds(text: String) = ClipSnippets.extract(text).associate { it.kind to it.text }

    @Test fun codeInSms() =
        assertEquals("482913", kinds("Votre code de vérification est 482913. Ne le partagez pas.")[ClipSnippets.Kind.CODE])

    @Test fun urlInText() =
        assertEquals("https://example.com/a?b=1", kinds("Regarde https://example.com/a?b=1, c'est top")[ClipSnippets.Kind.URL])

    @Test fun email() = assertEquals("jean@example.fr", kinds("écris à jean@example.fr stp")[ClipSnippets.Kind.EMAIL])

    @Test fun phone() = assertEquals("+33 6 12 34 56 78", kinds("Appelle-moi au +33 6 12 34 56 78 demain")[ClipSnippets.Kind.PHONE])

    @Test fun wholeTextIsNotRepeated() = assertTrue(ClipSnippets.extract("https://example.com").isEmpty())

    @Test fun yearIsNotACode() = assertTrue(kinds("On se voit en 2027 pour le projet")[ClipSnippets.Kind.CODE] == null)
}

abstract class LayoutContract(private val layout: Layout) {
    @Test fun everyRowIsTheSameWidth() {
        for (page in listOf(layout.main, layout.numeric)) {
            val widths = page.rows.map { row -> row.sumOf { it.weight.toDouble() } }
            widths.forEach { assertEquals(widths.first(), it, 0.001) }
        }
    }

    @Test fun allLettersReachable() {
        val texts = layout.main.rows.flatten().flatMap { it.gestures.values }
            .mapNotNull { (it.action as? KeyAction.Text)?.text }.toSet()
        ('a'..'z').forEach { assertTrue(it.toString() in texts, "missing $it") }
        listOf("é", "è", "ê", "à", "â", "ç", "ù", "û", "î", "ô", "œ", "'", "-").forEach { assertTrue(it in texts, "missing $it") }
    }

    @Test fun noDuplicateGesturesOnAPage() {
        for (page in listOf(layout.main, layout.numeric)) {
            val texts = page.rows.flatten().flatMap { it.gestures.values }
                .mapNotNull { (it.action as? KeyAction.Text)?.text }
            assertEquals(texts.size, texts.toSet().size, "duplicates: ${texts.groupBy { it }.filter { it.value.size > 1 }.keys}")
        }
    }

    @Test fun shiftCanBeReached() {
        val actions = layout.main.rows.flatten().flatMap { it.gestures.values }.map { it.action }
        assertTrue(actions.any { it == KeyAction.ShiftUp || it == KeyAction.ShiftCycle })
    }
}

class Inkey6x4Test : LayoutContract(INKEY_6X4) {
    @Test fun fifteenLetterKeysInFiveColumns() {
        val letterRows = INKEY_6X4.main.rows.take(3)
        letterRows.forEach { row -> assertEquals(5, row.count { it.style == KeyStyle.LETTER }) }
        assertEquals(6, letterRows.first().size)
    }

    @Test fun accentsFollowTheirShape() {
        fun on(center: String, dir: Dir) = INKEY_6X4.main.rows.flatten()
            .first { (it.center?.action as? KeyAction.Text)?.text == center }.gestures[dir]?.action
        assertEquals(KeyAction.Text("é"), on("e", Dir.TOP_RIGHT))
        assertEquals(KeyAction.Text("è"), on("e", Dir.TOP_LEFT))
        assertEquals(KeyAction.Text("ê"), on("e", Dir.TOP))
        assertEquals(KeyAction.Text("à"), on("a", Dir.TOP_LEFT))
        assertEquals(KeyAction.Text("ç"), on("c", Dir.BOTTOM))
    }
}

class FrappeFluideTest : LayoutContract(FRAPPE_FLUIDE)

class KeyFallbackTest {
    @Test fun diagonalFallsBackToHorizontal() {
        assertEquals(KeyAction.DeleteWordBefore, BACKSPACE_KEY.resolve(Dir.TOP_LEFT)?.action)
        assertEquals(null, BACKSPACE_KEY.resolve(Dir.TOP))
    }
}

class ShortcutsTest {
    private val map = mapOf("@@" to "me@example.com", "brb" to "be right back", "@" to "at")

    @Test fun expandsWholeWord() {
        assertEquals(Shortcuts.Match(2, "me@example.com"), Shortcuts.match("écris à @@", map))
        assertEquals(Shortcuts.Match(3, "be right back"), Shortcuts.match("brb", map))
    }

    @Test fun ignoresInsideAWord() = assertEquals(null, Shortcuts.match("abrb", map))

    @Test fun longestTriggerWins() = assertEquals(2, Shortcuts.match("x @@", map)?.triggerLength)
}

class AppSiteTest {
    @Test fun guesses() {
        assertEquals("netflix", AppSite.guess("com.netflix.mediaclient"))
        assertEquals("leboncoin", AppSite.guess("fr.leboncoin"))
        assertEquals(null, AppSite.guess("org.mozilla.firefox"))
    }

    @Test fun hosts() {
        assertEquals("google", AppSite.fromHost("accounts.google.com"))
        assertEquals("bbc", AppSite.fromHost("www.bbc.co.uk"))
        assertEquals("impots", AppSite.fromHost("www.impots.gouv.fr"))
        assertEquals("github", AppSite.fromHost("github.com"))
        assertEquals("localhost", AppSite.fromHost("localhost"))
    }
}
