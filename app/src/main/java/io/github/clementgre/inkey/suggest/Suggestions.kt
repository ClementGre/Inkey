package io.github.clementgre.inkey.suggest

import android.content.Context
import android.text.InputType
import android.util.Log
import android.view.inputmethod.EditorInfo
import io.github.clementgre.inkey.ai.Ai
import io.github.clementgre.inkey.core.EmojiWords
import io.github.clementgre.inkey.core.Language
import io.github.clementgre.inkey.core.LearnedWords
import io.github.clementgre.inkey.core.NgramModel
import io.github.clementgre.inkey.core.QuickMath
import io.github.clementgre.inkey.core.Rewrite
import io.github.clementgre.inkey.core.SentenceEndings
import io.github.clementgre.inkey.core.ShortcutCompletions
import io.github.clementgre.inkey.core.Tokens
import io.github.clementgre.inkey.core.WordPredictor
import io.github.clementgre.inkey.ime.KeyboardState
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.DataInputStream
import java.io.File
import java.util.Locale
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Fills the strip with suggestions at every change: the next three words from the bundled word
 * models, emoji, saved texts and sums. When typing pauses, a language model offers to finish the sentence.
 */
class Suggestions(
    private val context: Context,
    private val state: KeyboardState,
    private val scope: CoroutineScope,
    private val ai: Ai,
) {
    // One thread at a time: the predictor isn't thread-safe.
    private val worker = Dispatchers.Default.limitedParallelism(1)
    private var predictor: WordPredictor? = null
    private val emoji by lazy { context.assets.open("emoji.tsv").bufferedReader().useLines { EmojiWords(it) } }
    private val model by lazy { PhoneModel() }

    private var isText = false
    private var wantsWords = false
    private var private = false
    private var words: Job? = null
    private var writing: Job? = null

    /** Whether the field holds ordinary text that a language model may read. */
    val mayRewrite get() = wantsWords && !private

    /** Whether text from this field may be sent to Claude: never from passwords or private tabs. */
    val mayLeavePhone get() = isText && !private

    /** The new version of [text], or null when the model has nothing better. Throws when no model answers. */
    suspend fun rewrite(text: String, how: Rewrite): String? {
        val prompt = how.prompt(text)
        val request = Ai.Request(prompt, REWRITE_TOKENS, whole = true, mayLeave = mayLeavePhone, patienceMs = 8_000)
        // Now and then a model translates anyway: a second try is usually right.
        repeat(2) {
            val answer = Rewrite.parse(ai.ask(request, state.prefs) { model.ask(prompt, REWRITE_TOKENS, whole = true) }, text)
            if (answer == null || !Language.changed(text, answer)) return answer
        }
        throw Ai.WrongLanguage()
    }

    fun onStart(info: EditorInfo) {
        clear()
        isText = info.inputType and InputType.TYPE_MASK_CLASS == InputType.TYPE_CLASS_TEXT && !isPassword(info.inputType)
        wantsWords = isText && !isAddress(info.inputType) && info.inputType and InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS == 0
        private = info.imeOptions and EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING != 0
    }

    fun onFinish() {
        clear()
        scope.launch(worker) { save() }
    }

    fun clear() {
        words?.cancel()
        writing?.cancel()
        state.suggestions = emptyList()
        state.emojiSuggestions = emptyList()
        state.completion = null
        state.mathAnswer = null
        state.ending = null
    }

    /** The text around the cursor changed. */
    fun onText(before: String, after: String) {
        writing?.cancel()
        words?.cancel()
        state.ending = null
        // In the middle of a word there's nothing to add.
        if (!isText || after.firstOrNull()?.isLetterOrDigit() == true) {
            clear()
            return
        }
        val prefs = state.prefs
        // Saved texts are useful in address fields too: emails, links.
        state.completion = ShortcutCompletions.match(before, prefs.shortcuts.map { it.trigger to it.expansion })
        state.mathAnswer = QuickMath.answer(before)
        if (!wantsWords) return
        words = scope.launch {
            val (next, faces) = withContext(worker) {
                runCatching {
                    (if (prefs.wordSuggestions) ready().suggest(before) else emptyList()) to
                        (if (prefs.emojiSuggestions) emoji.suggest(before) else emptyList())
                }.onFailure { Log.e(TAG, "Prediction failed", it) }.getOrDefault(emptyList<String>() to emptyList())
            }
            state.typed = Tokens.context(before).partial
            state.suggestions = next
            state.emojiSuggestions = faces
        }
        if (prefs.sentenceEndings && !private && after.isBlank() && SentenceEndings.wanted(before)) finishSentence(before)
    }

    private fun finishSentence(before: String) {
        writing = scope.launch {
            delay(PAUSE_MS)
            val prompt = SentenceEndings.prompt(before)
            val request = Ai.Request(prompt, ENDING_TOKENS, whole = false, mayLeave = mayLeavePhone && state.prefs.cloudEndings, patienceMs = 2_500)
            val answer = try {
                ai.ask(request, state.prefs) { model.askQuietly(prompt, ENDING_TOKENS) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // Nobody asked for this one: the settings show what went wrong.
                Log.w(TAG, "No sentence ending: ${e.javaClass.simpleName}")
                return@launch
            }
            state.ending = SentenceEndings.parse(answer, before)
        }
    }

    /** Remembers the word that ends [text], in fields and apps that allow it. */
    fun learn(text: String) {
        if (wantsWords && !private && state.prefs.learnWords) scope.launch(worker) { ready().learn(text) }
    }

    /** Never suggests [word] again, unless [undoForget] follows. */
    fun forget(word: String) {
        state.suggestions -= word
        state.forgotten = word
        scope.launch(worker) {
            ready().learned.forget(word)
            save()
        }
    }

    fun undoForget(word: String) {
        state.forgotten = null
        scope.launch(worker) {
            ready().learned.restore(word)
            save()
        }
    }

    private fun ready(): WordPredictor {
        val p = predictor ?: run {
            val languages = if (Locale.getDefault().language == "en") listOf("en", "fr") else listOf("fr", "en")
            val learned = LearnedWords()
            file(context).takeIf { it.isFile }?.let { learned.load(it.readText()) }
            WordPredictor(
                languages.map { l -> DataInputStream(context.assets.open("words_$l.bin").buffered()).use(NgramModel::read) },
                learned,
            ).also { predictor = it }
        }
        if (erase.getAndSet(false)) p.learned.clear()
        return p
    }

    private fun save() {
        if (predictor == null) return
        val learned = ready().learned
        if (!learned.changed) return
        runCatching {
            val tmp = File(file(context).path + ".tmp")
            tmp.writeText(learned.save())
            check(tmp.renameTo(file(context)))
        }.onFailure { Log.e(TAG, "Couldn't save the learned words", it) }
    }

    fun close() = model.close()

    companion object {
        private const val TAG = "InkeySuggest"
        private const val PAUSE_MS = 900L
        private const val REWRITE_TOKENS = 1024
        private const val ENDING_TOKENS = 40
        private val erase = AtomicBoolean(false)

        // Kept out of backups: it holds pieces of what was typed.
        private fun file(context: Context) = File(context.noBackupFilesDir, "learned_words.tsv")

        fun eraseLearned(context: Context) {
            erase.set(true)
            file(context).delete()
        }

        private fun isPassword(inputType: Int) = inputType and InputType.TYPE_MASK_VARIATION in setOf(
            InputType.TYPE_TEXT_VARIATION_PASSWORD,
            InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD,
            InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD,
        )

        private fun isAddress(inputType: Int) = inputType and InputType.TYPE_MASK_VARIATION in setOf(
            InputType.TYPE_TEXT_VARIATION_URI,
            InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS,
            InputType.TYPE_TEXT_VARIATION_WEB_EMAIL_ADDRESS,
        )
    }
}
