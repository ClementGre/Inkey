package io.github.clementgre.inkey.suggest

import android.content.Context
import android.content.ContextWrapper
import app.cash.paparazzi.Paparazzi
import io.github.clementgre.inkey.core.LearnedWords
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class WordStoreTest {
    // For the word models in the app's assets.
    @get:Rule
    val paparazzi = Paparazzi()

    @get:Rule
    val folder = TemporaryFolder()

    @Test fun importedWordsAreWrittenAtOnce() = runBlocking {
        val context = object : ContextWrapper(paparazzi.context) {
            override fun getApplicationContext(): Context = this
            override fun getNoBackupFilesDir(): File = folder.root
        }
        val words = LearnedWords().apply { addByHand("Zorblax"); forget("beurk") }.save()
        val store = WordStore.of(context)
        store.import(words)

        val onDisk = LearnedWords().apply { load(File(folder.root, "learned_words.tsv").readText()) }
        assertEquals(listOf("Zorblax"), onDisk.words().map { it.word })
        assertTrue(onDisk.isForgotten("beurk"))
        assertEquals(words, store.export())
    }
}
