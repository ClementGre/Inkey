package io.github.clementgre.inkey.suggest

import android.content.Context
import android.text.InputType
import android.util.Log
import android.view.inputmethod.EditorInfo
import io.github.clementgre.inkey.ai.Ai
import io.github.clementgre.inkey.core.EmojiWords
import io.github.clementgre.inkey.core.Language
import io.github.clementgre.inkey.core.OfferedEnding
import io.github.clementgre.inkey.core.PendingWord
import io.github.clementgre.inkey.core.QuickMath
import io.github.clementgre.inkey.core.Rewrite
import io.github.clementgre.inkey.core.SentenceEndings
import io.github.clementgre.inkey.core.ShortcutCompletions
import io.github.clementgre.inkey.core.Tokens
import io.github.clementgre.inkey.ime.KeyboardState
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Fills the strip with suggestions at every change: the next three words from the bundled word
 * models, emoji, saved texts and sums. When typing pauses, a language model offers the next few words.
 */
class Suggestions(
    private val context: Context,
    private val state: KeyboardState,
    private val scope: CoroutineScope,
    private val ai: Ai,
) {
    private val store = WordStore.of(context)
    private val pending = PendingWord()
    private val emoji by lazy { context.assets.open("emoji.tsv").bufferedReader().useLines { EmojiWords(it) } }
    private val model by lazy { PhoneModel() }

    /** Whether the last key took text out. */
    var deleting = false

    private var isText = false
    private var wantsWords = false
    private var private = false
    private var words: Job? = null
    private var writing: Job? = null
    private var offered: OfferedEnding? = null

    /** Whether the field holds ordinary text that a language model may read. */
    val mayRewrite get() = wantsWords && !private

    /** Whether text from this field may be sent to an online model: never from passwords or private tabs. */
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
        learnNow(pending.take())
        deleting = false
        isText = info.inputType and InputType.TYPE_MASK_CLASS == InputType.TYPE_CLASS_TEXT && !isPassword(info.inputType)
        wantsWords = isText && !isAddress(info.inputType) && info.inputType and InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS == 0
        private = info.imeOptions and EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING != 0
    }

    fun onFinish() {
        clear()
        val last = pending.take()
        scope.launch { store.edit { last?.let(::learn) } }
    }

    fun clear() {
        words?.cancel()
        writing?.cancel()
        state.suggestions = emptyList()
        state.emojiSuggestions = emptyList()
        state.completion = null
        state.mathAnswer = null
        state.ending = null
        offered = null
    }

    /** The text around the cursor changed. */
    fun onText(before: String, after: String) {
        writing?.cancel()
        words?.cancel()
        // Typing what it says only shortens it.
        state.ending = offered?.rest(before)
        if (state.ending == null) offered = null
        learnNow(pending.changed(before, after, deleting))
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
            val (next, faces) = store.use {
                runCatching {
                    (if (prefs.wordSuggestions) suggest(before) else emptyList()) to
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
            val partial = Tokens.context(before).partial
            val (completions, whole) = store.use { suggest(before, COMPLETIONS) to (partial.isEmpty() || knows(partial.lowercase())) }
            val words = try {
                ai.goOn(before, if (partial.isEmpty()) emptyList() else completions, whole, mayLeavePhone && state.prefs.cloudEndings, state.prefs) {
                    model.askQuietly(it, ENDING_TOKENS)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // Nobody asked for this one: the settings show what went wrong.
                Log.w(TAG, "No sentence ending: ${e.javaClass.simpleName}")
                null
            }
            // Without a better one, what's left of the last stays. A single word may be in the strip already.
            if (words == null || (partial + words.trim(' ', '.')) in state.suggestions) return@launch
            offered = OfferedEnding(before, words)
            state.ending = words
        }
    }

    /** Remembers the word that ends [text] once the next one starts, in fields and apps that allow it. */
    fun learn(text: String) {
        deleting = false
        // After a space or punctuation the word was already counted.
        if (text.lastOrNull()?.isLetter() != true) return
        if (wantsWords && !private && state.prefs.learnWords) learnNow(pending.finished(text))
    }

    private fun learnNow(text: String?) {
        if (text != null) scope.launch { store.use { learn(text) } }
    }

    /** Never suggests [word] again, unless [undoForget] follows. */
    fun forget(word: String) {
        state.suggestions -= word
        state.forgotten = word
        scope.launch { store.edit { learned.forget(word) } }
    }

    fun undoForget(word: String) {
        state.forgotten = null
        scope.launch { store.edit { learned.restore(word) } }
    }

    fun close() = model.close()

    companion object {
        private const val TAG = "InkeySuggest"
        private const val PAUSE_MS = 600L
        private const val COMPLETIONS = 10
        private const val REWRITE_TOKENS = 1024
        private const val ENDING_TOKENS = 40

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
