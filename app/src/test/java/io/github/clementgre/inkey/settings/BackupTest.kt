package io.github.clementgre.inkey.settings

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Test
import java.time.LocalDate

class BackupTest {
    private val day = LocalDate.of(2026, 12, 23)
    private val settings = mapOf(
        "keyHeightDp" to 60,
        "haptics" to false,
        "layoutId" to "nope",
        "shortcuts" to """[{"t":"@@","e":"me@example.com\nÀ bientôt","r":false}]""",
    )
    private val words = "\tParis\t4\nà\tparis\t3\n!\tteh\t1\n"

    private fun saved(settings: Map<String, Any> = this.settings, words: String = this.words) =
        Backup.parse(Backup(day, settings, words).toJson("1.0"))

    @Test fun comesBackAsSaved() {
        val back = saved()
        assertEquals(day, back.savedOn)
        assertEquals(settings, back.settings)
        assertEquals(words, back.learnedWords)
        assertEquals("your settings, 1 text shortcut and 1 learned word", back.contents())
        assertEquals("", saved(words = "").learnedWords)
    }

    @Test fun restoresOverTheCurrentSettings() {
        val p = saved().prefs(mapOf("haptics" to true, "minSwipeDp" to 20))
        assertEquals(60, p.keyHeightDp)
        assertFalse(p.haptics)
        assertEquals(listOf(Shortcut("@@", "me@example.com\nÀ bientôt", false)), p.shortcuts)
        assertEquals("missing in the file, kept", 20, p.minSwipeDp)
        assertEquals("unknown layout", KeyboardPrefs().layoutId, p.layoutId)
    }

    @Test fun wrongValuesNeverBreakTheKeyboard() {
        val p = saved(mapOf("keyHeightDp" to 9000, "haptics" to "yes", "longPressMs" to 0, "shortcuts" to "[1", "fromTheFuture" to 3)).prefs(emptyMap<String, Any>())
        assertEquals(KeyboardPrefs.MAX_KEY_HEIGHT, p.keyHeightDp)
        assertEquals(KeyboardPrefs().haptics, p.haptics)
        assertEquals(KeyboardPrefs.LONG_PRESS_RANGE.first, p.longPressMs)
        assertEquals(emptyList<Shortcut>(), p.shortcuts)
    }

    @Test fun refusesOtherFiles() {
        for (other in listOf("", "hello", "[]", "{}", """{"app":"inkey"}""", """{"app":"inkey","format":2,"savedOn":"2026-12-23","settings":{}}""")) {
            assertThrows(other, Backup.Unreadable::class.java) { Backup.parse(other) }
        }
    }
}
