package io.github.clementgre.inkey.ime

import android.Manifest
import android.annotation.SuppressLint
import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Intent
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.graphics.drawable.Icon
import android.inputmethodservice.InputMethodService
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.text.InputType
import android.util.Size
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InlineSuggestionsRequest
import android.view.inputmethod.InlineSuggestionsResponse
import android.widget.Toast
import android.widget.inline.InlinePresentationSpec
import androidx.autofill.inline.UiVersions
import androidx.autofill.inline.common.ImageViewStyle
import androidx.autofill.inline.common.TextViewStyle
import androidx.autofill.inline.common.ViewStyle
import androidx.autofill.inline.v1.InlineSuggestionUi
import androidx.compose.ui.platform.ComposeView
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.lifecycle.setViewTreeViewModelStoreOwner
import androidx.savedstate.SavedStateRegistry
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import io.github.clementgre.inkey.R
import io.github.clementgre.inkey.core.ClipSnippets
import io.github.clementgre.inkey.core.Gesture
import io.github.clementgre.inkey.core.KeyAction
import io.github.clementgre.inkey.core.ShiftState
import io.github.clementgre.inkey.ai.Ai
import io.github.clementgre.inkey.core.DictationCleanup
import io.github.clementgre.inkey.core.DictationEdits
import io.github.clementgre.inkey.core.SpokenNumbers
import io.github.clementgre.inkey.core.Rewrite
import io.github.clementgre.inkey.core.ShortcutCompletions
import io.github.clementgre.inkey.core.AppSite
import io.github.clementgre.inkey.core.FrenchSpacing
import io.github.clementgre.inkey.core.PageKind
import io.github.clementgre.inkey.core.withSkinTones
import io.github.clementgre.inkey.voice.NanoCleanup
import io.github.clementgre.inkey.core.Shortcuts
import io.github.clementgre.inkey.core.TextOps
import io.github.clementgre.inkey.core.Tokens
import io.github.clementgre.inkey.core.layoutById
import io.github.clementgre.inkey.core.matchCase
import io.github.clementgre.inkey.relay.RelayAlias
import io.github.clementgre.inkey.relay.RelayApi
import io.github.clementgre.inkey.relay.RelayStore
import io.github.clementgre.inkey.settings.KeyboardPrefs
import io.github.clementgre.inkey.settings.Prefs
import io.github.clementgre.inkey.settings.SettingsActivity
import io.github.clementgre.inkey.settings.VoiceEngine
import io.github.clementgre.inkey.suggest.Suggestions
import io.github.clementgre.inkey.voice.AndroidDictation
import io.github.clementgre.inkey.voice.DictationEngine
import io.github.clementgre.inkey.voice.DictationListener
import io.github.clementgre.inkey.voice.ParakeetEngine
import io.github.clementgre.inkey.ui.InkeyKeyboard
import io.github.clementgre.inkey.ui.SuggestionHandler
import kotlin.math.abs

class InkeyImeService :
    InputMethodService(),
    LifecycleOwner,
    ViewModelStoreOwner,
    SavedStateRegistryOwner {

    // Compose needs these owners on its view tree; an input method service has none by default.
    private val lifecycleRegistry = LifecycleRegistry(this)
    private val savedStateController = SavedStateRegistryController.create(this)
    override val lifecycle: Lifecycle get() = lifecycleRegistry
    override val viewModelStore = ViewModelStore()
    override val savedStateRegistry: SavedStateRegistry get() = savedStateController.savedStateRegistry

    val state = KeyboardState()

    private lateinit var clipboard: ClipboardManager
    private lateinit var history: ClipboardHistory
    private lateinit var relayStore: RelayStore
    private val main = Handler(Looper.getMainLooper())

    private val androidDictation by lazy { AndroidDictation(this) }
    private val parakeet by lazy { ParakeetEngine(this) }
    private var dictation: DictationEngine? = null

    /** A key pressed while dictating: it runs once the dictated text is in. */
    private var afterDictation: KeyAction? = null
    private var dictationPrefix = ""
    private var dictationEdits = DictationEdits()

    /** Everything the engine heard so far, with the words removed since. */
    private var dictationHeard = ""
    private var wordRemovedAt = 0L
    private var dictationCapitalize = false

    /** What French spacing just typed (space + punctuation), so one backspace can undo the space. */
    private var autoSpaced: String? = null
    private val nano by lazy { NanoCleanup(this) }
    private val ai by lazy { Ai(this) }
    private val suggestions by lazy { Suggestions(this, state, lifecycleScope, ai) }

    /** The word just picked from the strip and the space added after it: punctuation takes that space back. */
    private var picked: String? = null
    private var lastSpaceAt = 0L
    private var dismissedClipAt = 0L

    private val siteBridge by lazy { SiteBridge(this) }
    private val clipListener = ClipboardManager.OnPrimaryClipChangedListener { refreshClip(fromListener = true) }
    private val prefsListener = SharedPreferences.OnSharedPreferenceChangeListener { _, _ ->
        state.prefs = Prefs.load(this)
        state.layout = layoutById(state.prefs.layoutId)
        if (state.prefs.firefoxBridge) siteBridge.start() else siteBridge.stop()
    }

    override fun onCreate() {
        super.onCreate()
        savedStateController.performAttach()
        savedStateController.performRestore(null)
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_CREATE)
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_RESUME)

        state.prefs = Prefs.load(this)
        Prefs.of(this).registerOnSharedPreferenceChangeListener(prefsListener)
        clipboard = getSystemService(ClipboardManager::class.java)
        clipboard.addPrimaryClipChangedListener(clipListener)
        history = ClipboardHistory(this)
        state.clipHistory = history.items
        relayStore = RelayStore(this)
        state.recentEmoji = emojiPrefs.getString("recent", null)?.split('\n')?.filter { it.isNotEmpty() }.orEmpty()
        if (state.prefs.firefoxBridge) siteBridge.start()
        ai.finishDownload(lifecycleScope)
    }

    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        if (level >= TRIM_MEMORY_BACKGROUND) ai.releaseIfIdle()
    }

    override fun onDestroy() {
        clipboard.removePrimaryClipChangedListener(clipListener)
        siteBridge.stop()
        Prefs.of(this).unregisterOnSharedPreferenceChangeListener(prefsListener)
        dictation?.release()
        if (state.prefs.voiceEngine == VoiceEngine.PARAKEET) parakeet.release()
        nano.close()
        suggestions.close()
        ai.close()
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_DESTROY)
        viewModelStore.clear()
        super.onDestroy()
    }

    override fun onCreateInputView(): View {
        window.window?.decorView?.let { decor ->
            decor.setViewTreeLifecycleOwner(this)
            decor.setViewTreeViewModelStoreOwner(this)
            decor.setViewTreeSavedStateRegistryOwner(this)
        }
        return ComposeView(this).apply {
            setViewTreeLifecycleOwner(this@InkeyImeService)
            setViewTreeViewModelStoreOwner(this@InkeyImeService)
            setViewTreeSavedStateRegistryOwner(this@InkeyImeService)
            setContent { InkeyKeyboard(state, this@InkeyImeService) }
            // Samsung draws its keyboard buttons (hide, switch) over the bottom of the keyboard
            // window. Measure them so the keys stay above.
            ViewCompat.setOnApplyWindowInsetsListener(this) { _, insets ->
                updateNavInset(insets)
                insets
            }
        }
    }

    private fun updateNavInset(insets: WindowInsetsCompat?) {
        val i = insets ?: window.window?.decorView?.rootWindowInsets?.let { WindowInsetsCompat.toWindowInsetsCompat(it) } ?: return
        val bottom = maxOf(
            i.getInsets(WindowInsetsCompat.Type.navigationBars()).bottom,
            i.getInsets(WindowInsetsCompat.Type.tappableElement()).bottom,
        )
        state.navInsetPx = bottom
    }

    // Never take over the whole screen in landscape: the app's own field stays visible.
    override fun onEvaluateFullscreenMode() = false

    override fun onStartInputView(info: EditorInfo, restarting: Boolean) {
        super.onStartInputView(info, restarting)
        state.prefs = Prefs.load(this)
        state.layout = layoutById(state.prefs.layoutId)
        state.panel = Panel.KEYS
        val cls = info.inputType and InputType.TYPE_MASK_CLASS
        val numeric = cls == InputType.TYPE_CLASS_NUMBER || cls == InputType.TYPE_CLASS_PHONE ||
            cls == InputType.TYPE_CLASS_DATETIME
        state.page = if (numeric) PageKind.NUMERIC else PageKind.MAIN
        state.skinTones = null
        autoSpaced = null
        state.isPasswordField = isPassword(info)
        state.enterAction = enterActionOf(info)
        if (state.shift == ShiftState.LOCKED) state.shift = ShiftState.OFF
        state.relay = null
        updateAutoShift()
        refreshClip(fromListener = false)
        picked = null
        if (!restarting) state.typedSinceClip = false
        suggestions.onStart(info)
        ai.keepReady(state.prefs)
        updateSelected(info.initialSelEnd - info.initialSelStart)
        updateSuggestions()
        window.window?.decorView?.post { updateNavInset(null) }
        if (state.prefs.voiceEngine == VoiceEngine.PARAKEET) parakeet.warmUp()
    }

    override fun onFinishInputView(finishingInput: Boolean) {
        super.onFinishInputView(finishingInput)
        if (dictation != null) stopDictation(keepText = true)
        state.dictation = DictationStatus.Idle
        state.inline = emptyList()
        state.relay = null
        suggestions.onFinish()
        updateSelected(0)
    }

    override fun onUpdateSelection(
        oldSelStart: Int,
        oldSelEnd: Int,
        newSelStart: Int,
        newSelEnd: Int,
        candidatesStart: Int,
        candidatesEnd: Int,
    ) {
        super.onUpdateSelection(oldSelStart, oldSelEnd, newSelStart, newSelEnd, candidatesStart, candidatesEnd)
        updateAutoShift()
        updateSelected(newSelEnd - newSelStart)
        updateSuggestions()
    }

    // ---------------------------------------------------------------- suggestions

    private fun updateSuggestions() {
        // Dictated words land in the field several times over before they settle.
        if (dictation != null) return
        // A word picked now would replace the selection.
        if (state.selected) {
            suggestions.clear()
            return
        }
        val ic = currentInputConnection ?: return
        suggestions.onText(textBefore(), ic.getTextAfterCursor(16, 0)?.toString().orEmpty())
    }

    // ---------------------------------------------------------------- rewriting the selection

    private var rewriting: Job? = null

    private fun updateSelected(length: Int) {
        val selection = length != 0
        val offered = selection && state.prefs.rewriteButtons && suggestions.mayRewrite
        if (offered && !state.selected) ai.warmUp(suggestions.mayLeavePhone)
        // Long selections hold several words: no need to ask the app for them each time a handle moves.
        if (offered) {
            val text = if (abs(length) > 40) null else currentInputConnection?.getSelectedText(0)?.toString()
            state.rewrites = text?.let(Rewrite::offered) ?: Rewrite.entries
        }
        state.selected = offered
        if (!selection) cancelRewrite()
    }

    /** Asks a language model for a new version of the selected text and puts it in its place, with an undo. */
    fun rewriteSelection(how: Rewrite) {
        if (rewriting?.isActive == true) return
        val original = currentInputConnection?.getSelectedText(0)?.toString()
        if (original.isNullOrBlank()) {
            state.notice = "This app doesn't share the selected text"
            return
        }
        if (original.length > Rewrite.MAX_LENGTH) {
            state.notice = "Too long to rewrite, select less text"
            return
        }
        state.rewriting = true
        rewriting = lifecycleScope.launch {
            val result = try {
                suggestions.rewrite(original, how)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                state.notice = Ai.describe(e)
                return@launch
            } finally {
                state.rewriting = false
            }
            val ic = currentInputConnection ?: return@launch
            when {
                result == null || result == original -> state.notice = "Nothing to change"
                ic.getSelectedText(0)?.toString() != original -> state.notice = "The selection changed, nothing was replaced"
                else -> {
                    ic.commitText(result, 1)
                    state.cleanup = Cleanup(original, result, System.currentTimeMillis(), undoMs = 15_000)
                }
            }
        }
    }

    fun cancelRewrite() {
        rewriting?.cancel()
    }

    private fun textBefore() = currentInputConnection?.getTextBeforeCursor(SUGGESTION_CONTEXT, 0)?.toString().orEmpty()

    /** Types a word from the strip in place of the letters already typed, and a space. */
    private fun pickSuggestion(word: String) {
        val ic = currentInputConnection ?: return
        val before = textBefore()
        val partial = Tokens.context(before).partial
        val text = matchCase(word, partial, state.shift)
        val space = if (ic.getTextAfterCursor(1, 0)?.firstOrNull()?.isWhitespace() == true) "" else " "
        ic.beginBatchEdit()
        ic.deleteSurroundingText(partial.length, 0)
        ic.commitText(text + space, 1)
        ic.endBatchEdit()
        state.shift = state.shift.afterTyping()
        picked = if (space.isEmpty()) null else "$text "
        autoSpaced = null
        lastSpaceAt = 0
        // The strip's own word, not its capitals: a sentence start isn't a name.
        suggestions.learn(before.dropLast(partial.length) + word)
    }

    /** Types a sentence ending or the result of a sum from the strip. */
    private fun pickPhrase(text: String) {
        picked = null
        commitText(text)
        state.shift = state.shift.afterTyping()
    }

    /** Types a saved text in place of its shortcut, or of its beginning. */
    private fun pickCompletion(completion: ShortcutCompletions.Completion) {
        val ic = currentInputConnection ?: return
        picked = null
        ic.beginBatchEdit()
        ic.deleteSurroundingText(completion.typed, 0)
        ic.commitText(completion.text, 1)
        ic.endBatchEdit()
    }

    /** Types an emoji after the word it goes with. */
    private fun pickEmoji(emoji: String) {
        picked = null
        val last = textBefore().lastOrNull()
        commitText(if (last == null || last.isWhitespace()) emoji else " $emoji")
        rememberEmoji(emoji)
    }

    val pickHandler = object : SuggestionHandler {
        override fun onWord(word: String) = pickSuggestion(word)
        override fun onForget(word: String) = suggestions.forget(word)
        override fun onPhrase(text: String) = pickPhrase(text)
        override fun onCompletion(completion: ShortcutCompletions.Completion) = pickCompletion(completion)
        override fun onEmoji(emoji: String) = pickEmoji(emoji)
    }

    fun undoForget(word: String) {
        suggestions.undoForget(word)
        updateSuggestions()
    }

    // ---------------------------------------------------------------- typing

    fun onGesture(gesture: Gesture) = perform(gesture.action)

    fun perform(action: KeyAction) {
        // Any key while dictating ends the dictation first, then does what the key does.
        if (action != KeyAction.Mic && action != KeyAction.SwitchDictationLanguage && dictation != null) {
            val deletes = action == KeyAction.Backspace || action == KeyAction.DeleteWordBefore
            if (deletes && state.dictation is DictationStatus.Listening) {
                removeDictatedWord()
                return
            }
            afterDictation = action
            dictation?.finish()
            return
        }
        if (state.relay != null && relayKey(action)) return
        if (action != KeyAction.Backspace) autoSpaced = null
        if (action is KeyAction.Text || action == KeyAction.Space) state.typedSinceClip = true
        val afterPick = picked
        picked = null
        if (afterPick != null && takesSpaceBack(action) && textBefore().endsWith(afterPick)) {
            // The space is already there: the space bar has nothing to add, and "," goes against the word.
            if (action == KeyAction.Space) return
            currentInputConnection?.deleteSurroundingText(1, 0)
        }
        suggestions.deleting = action == KeyAction.Backspace || action == KeyAction.DeleteWordBefore ||
            action == KeyAction.DeleteWordAfter || action == KeyAction.Cut || action == KeyAction.Undo
        val ic = currentInputConnection
        when (action) {
            is KeyAction.Text -> typeText(action.text)
            KeyAction.Space -> typeSpace()
            KeyAction.Backspace -> {
                if (undoAutoSpacing()) return
                val selected = ic?.getSelectedText(0)
                if (!selected.isNullOrEmpty()) ic.commitText("", 1) else sendDownUpKeyEvents(KeyEvent.KEYCODE_DEL)
            }
            KeyAction.DeleteWordBefore -> ic?.getTextBeforeCursor(128, 0)?.let { ic.deleteSurroundingText(TextOps.wordLengthBefore(it), 0) }
            KeyAction.DeleteWordAfter -> ic?.getTextAfterCursor(128, 0)?.let { ic.deleteSurroundingText(0, TextOps.wordLengthAfter(it)) }
            KeyAction.Enter -> pressEnter()
            KeyAction.NewLine -> ic?.commitText("\n", 1)
            KeyAction.ShiftUp -> state.shift = state.shift.up()
            KeyAction.ShiftOff -> state.shift = ShiftState.OFF
            KeyAction.ShiftCycle -> state.shift = state.shift.cycle()
            KeyAction.ToggleNumeric -> showPage(if (state.page == PageKind.MAIN) PageKind.NUMERIC else PageKind.MAIN)
            KeyAction.CursorLeft -> moveCursor(-1)
            KeyAction.CursorRight -> moveCursor(1)
            KeyAction.SelectAll -> ic?.performContextMenuAction(android.R.id.selectAll)
            KeyAction.Copy -> ic?.performContextMenuAction(android.R.id.copy)
            KeyAction.Cut -> ic?.performContextMenuAction(android.R.id.cut)
            KeyAction.Paste -> ic?.performContextMenuAction(android.R.id.paste)
            KeyAction.Undo -> sendCtrl(KeyEvent.KEYCODE_Z)
            KeyAction.Redo -> sendCtrl(KeyEvent.KEYCODE_Z, shift = true)
            KeyAction.Mic -> toggleDictation()
            KeyAction.SwitchDictationLanguage -> switchDictationLanguage()
            KeyAction.Emoji -> showPage(if (state.page == PageKind.EMOJI) PageKind.MAIN else PageKind.EMOJI)
            KeyAction.EmojiAll -> state.panel = Panel.EMOJI_ALL
            KeyAction.Greek -> showPage(if (state.page == PageKind.GREEK) PageKind.MAIN else PageKind.GREEK)
            KeyAction.Clipboard -> state.panel = if (state.panel == Panel.CLIPBOARD) Panel.KEYS else Panel.CLIPBOARD
            is KeyAction.SkinTones -> state.skinTones = withSkinTones(action.emoji)
            KeyAction.OpenBitwarden -> openBitwarden()
            KeyAction.Settings -> openSettings()
        }
    }

    private fun takesSpaceBack(action: KeyAction) = when (action) {
        KeyAction.Space -> true
        is KeyAction.Text -> action.text in setOf(".", ",", ")", "…") ||
            // French puts a space before these; with French spacing on, typeText adds the right one.
            state.prefs.frenchSpacing && action.text in setOf("?", "!", ":", ";")
        else -> false
    }

    fun commitText(text: String) {
        currentInputConnection?.commitText(text, 1)
    }

    private fun showPage(page: PageKind) {
        state.page = page
        state.panel = Panel.KEYS
        state.skinTones = null
    }

    /** Types a key's text: shift applied, French spacing added, emoji remembered. */
    private fun typeText(raw: String) {
        val ic = currentInputConnection ?: return
        val text = state.shift.apply(raw)
        if (text.length == 1 && !text[0].isLetterOrDigit() && text[0] !in "'’-_@/") suggestions.learn(textBefore())
        state.shift = state.shift.afterTyping()
        if (state.page == PageKind.EMOJI || state.panel == Panel.EMOJI_ALL) rememberEmoji(raw)
        val edit = if (state.prefs.frenchSpacing) FrenchSpacing.edit(ic.getTextBeforeCursor(64, 0)?.toString().orEmpty(), text) else null
        if (edit == null) {
            ic.commitText(text, 1)
            return
        }
        ic.beginBatchEdit()
        if (edit.delete > 0) ic.deleteSurroundingText(edit.delete, 0)
        ic.commitText(edit.text, 1)
        ic.endBatchEdit()
        autoSpaced = edit.text
    }

    /** Backspace right after an automatic French space takes the space out, keeping the punctuation. */
    private fun undoAutoSpacing(): Boolean {
        val spaced = autoSpaced ?: return false
        autoSpaced = null
        val ic = currentInputConnection ?: return false
        if (ic.getTextBeforeCursor(spaced.length, 0)?.toString() != spaced) return false
        ic.beginBatchEdit()
        ic.deleteSurroundingText(spaced.length, 0)
        ic.commitText(spaced.drop(1), 1)
        ic.endBatchEdit()
        return true
    }

    // ---------------------------------------------------------------- emoji

    private val emojiPrefs by lazy { getSharedPreferences("inkey_emoji", MODE_PRIVATE) }

    private fun rememberEmoji(emoji: String) {
        val recent = (listOf(emoji) + state.recentEmoji.filter { it != emoji }).take(RECENT_EMOJI)
        state.recentEmoji = recent
        emojiPrefs.edit().putString("recent", recent.joinToString("\n")).apply()
    }

    /** Types an emoji picked from the strip (recents or skin tones). */
    fun typeEmoji(emoji: String) {
        commitText(emoji)
        rememberEmoji(emoji)
        state.skinTones = null
    }

    /** Moves the cursor by [steps] characters (negative = left), from sliding on the space bar. */
    fun moveCursor(steps: Int) {
        val code = if (steps < 0) KeyEvent.KEYCODE_DPAD_LEFT else KeyEvent.KEYCODE_DPAD_RIGHT
        repeat(abs(steps)) { sendDownUpKeyEvents(code) }
    }

    private fun typeSpace() {
        val ic = currentInputConnection ?: return
        val now = SystemClock.uptimeMillis()
        val shortcuts = state.prefs.shortcutMap
        if (shortcuts.isNotEmpty()) {
            val word = ic.getTextBeforeCursor(64, 0) ?: ""
            Shortcuts.match(word, shortcuts)?.let { m ->
                ic.beginBatchEdit()
                ic.deleteSurroundingText(m.triggerLength, 0)
                ic.commitText(m.expansion + " ", 1)
                ic.endBatchEdit()
                lastSpaceAt = 0
                return
            }
        }
        val before = textBefore()
        suggestions.learn(before)
        if (state.prefs.doubleSpacePeriod && now - lastSpaceAt < 450 && TextOps.shouldDoubleSpacePeriod(before)) {
            ic.beginBatchEdit()
            ic.deleteSurroundingText(1, 0)
            ic.commitText(". ", 1)
            ic.endBatchEdit()
            lastSpaceAt = 0
        } else {
            ic.commitText(" ", 1)
            lastSpaceAt = now
        }
    }

    private fun pressEnter() {
        val ic = currentInputConnection ?: return
        suggestions.learn(textBefore())
        if (state.enterAction == EditorInfo.IME_ACTION_NONE) {
            sendKeyChar('\n')
        } else {
            ic.performEditorAction(state.enterAction)
        }
    }

    private fun sendCtrl(code: Int, shift: Boolean = false) {
        val ic = currentInputConnection ?: return
        val meta = KeyEvent.META_CTRL_ON or (if (shift) KeyEvent.META_SHIFT_ON else 0)
        val t = SystemClock.uptimeMillis()
        ic.sendKeyEvent(KeyEvent(t, t, KeyEvent.ACTION_DOWN, code, 0, meta))
        ic.sendKeyEvent(KeyEvent(t, t, KeyEvent.ACTION_UP, code, 0, meta))
    }

    /** Capitalises the next letter at the start of a sentence, when the field asks for it. */
    private fun updateAutoShift() {
        if (!state.prefs.autoCapitalize || state.shift == ShiftState.LOCKED) return
        val info = currentInputEditorInfo ?: return
        val caps = currentInputConnection?.getCursorCapsMode(info.inputType) ?: 0
        state.shift = if (caps != 0) ShiftState.ONCE else ShiftState.OFF
    }

    private fun isPassword(info: EditorInfo): Boolean {
        val variation = info.inputType and InputType.TYPE_MASK_VARIATION
        val cls = info.inputType and InputType.TYPE_MASK_CLASS
        return (cls == InputType.TYPE_CLASS_TEXT && variation in setOf(
            InputType.TYPE_TEXT_VARIATION_PASSWORD,
            InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD,
            InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD,
        )) || (cls == InputType.TYPE_CLASS_NUMBER && variation == InputType.TYPE_NUMBER_VARIATION_PASSWORD)
    }

    private fun enterActionOf(info: EditorInfo): Int {
        if (info.imeOptions and EditorInfo.IME_FLAG_NO_ENTER_ACTION != 0) return EditorInfo.IME_ACTION_NONE
        return when (val action = info.imeOptions and EditorInfo.IME_MASK_ACTION) {
            EditorInfo.IME_ACTION_UNSPECIFIED -> EditorInfo.IME_ACTION_NONE
            else -> action
        }
    }

    // ---------------------------------------------------------------- clipboard

    private fun refreshClip(fromListener: Boolean) {
        if (!state.prefs.clipboardChip) {
            state.clip = null
            return
        }
        val clip = try {
            clipboard.primaryClip
        } catch (_: SecurityException) {
            null
        } ?: return
        val desc = clip.description
        val copiedAt = desc.timestamp
        if (copiedAt <= dismissedClipAt) return
        if (!fromListener && System.currentTimeMillis() - copiedAt > CLIP_CHIP_MS) {
            state.clip = null
            return
        }
        val text = clip.getItemAt(0)?.coerceToText(this)?.toString()?.takeIf { it.isNotBlank() } ?: return
        val extras = desc.extras
        val sensitive = extras?.getBoolean(ClipDescription.EXTRA_IS_SENSITIVE) == true ||
            extras?.getBoolean("android.content.extra.IS_SENSITIVE") == true
        if (fromListener && !sensitive) {
            history.add(text)
            state.clipHistory = history.items
        }
        state.typedSinceClip = false
        state.clip = ClipChip(
            text = text,
            sensitive = sensitive,
            copiedAt = if (fromListener) System.currentTimeMillis() else copiedAt,
            snippets = if (sensitive) emptyList() else ClipSnippets.extract(text),
        )
    }

    fun pasteClip(text: String) {
        commitText(text)
        dismissClip()
    }

    fun dismissClip() {
        // Remember which copy was dismissed (by the clipboard's own timestamp) so it doesn't come back.
        dismissedClipAt = clipboard.primaryClipDescription?.timestamp ?: dismissedClipAt
        state.clip = null
    }

    // ---------------------------------------------------------------- Bitwarden inline autofill

    // The builders' setters are inherited from a base class marked restricted; calling them is the
    // documented way to style inline suggestions (see the androidx.autofill samples).
    @SuppressLint("RestrictedApi")
    override fun onCreateInlineSuggestionsRequest(uiExtras: Bundle): InlineSuggestionsRequest {
        val d = resources.displayMetrics.density
        val height = (CHIP_HEIGHT_DP * d).toInt()
        val pad = (14 * d).toInt()
        val chipBg = Icon.createWithResource(this, R.drawable.chip_bg)
        val style = InlineSuggestionUi.newStyleBuilder()
            .setSingleIconChipStyle(ViewStyle.Builder().setBackground(chipBg).setPadding(pad / 2, 0, pad / 2, 0).build())
            .setChipStyle(ViewStyle.Builder().setBackground(chipBg).setPadding(pad, 0, pad, 0).build())
            .setStartIconStyle(ImageViewStyle.Builder().setLayoutMargin(0, 0, (6 * d).toInt(), 0).build())
            .setTitleStyle(
                TextViewStyle.Builder().setLayoutMargin(0, 0, (4 * d).toInt(), 0)
                    .setTextColor(0xFFFFFFFF.toInt()).setTextSize(14f).build(),
            )
            .setSubtitleStyle(
                TextViewStyle.Builder().setLayoutMargin(0, 0, (4 * d).toInt(), 0)
                    .setTextColor(0xFF9A9AA2.toInt()).setTextSize(12f).build(),
            )
            .setEndIconStyle(ImageViewStyle.Builder().setLayoutMargin(0, 0, 0, 0).build())
            .build()
        val styles = UiVersions.newStylesBuilder().addStyle(style).build()
        val maxWidth = resources.displayMetrics.widthPixels
        val spec = InlinePresentationSpec.Builder(Size((48 * d).toInt(), height), Size(maxWidth, height))
            .setStyle(styles)
            .build()
        return InlineSuggestionsRequest.Builder(listOf(spec))
            .setMaxSuggestionCount(6)
            .build()
    }

    override fun onInlineSuggestionsResponse(response: InlineSuggestionsResponse): Boolean {
        val suggestions = response.inlineSuggestions
        if (suggestions.isEmpty()) {
            state.inline = emptyList()
            return true
        }
        val height = (CHIP_HEIGHT_DP * resources.displayMetrics.density).toInt()
        val views = arrayOfNulls<InlineChip>(suggestions.size)
        var pending = suggestions.size
        suggestions.forEachIndexed { i, s ->
            s.inflate(this, Size(ViewGroup.LayoutParams.WRAP_CONTENT, height), mainExecutor) { view ->
                if (view != null) views[i] = InlineChip(view, s.info.isPinned)
                if (--pending == 0) {
                    // Pinned chips (usually the service's own icon) go last, like Gboard.
                    state.inline = views.filterNotNull().sortedBy { it.pinned }
                }
            }
        }
        return true
    }

    // ---------------------------------------------------------------- tools

    fun openBitwarden() {
        val intent = BITWARDEN_PACKAGES.firstNotNullOfOrNull { packageManager.getLaunchIntentForPackage(it) }
        if (intent == null) {
            Toast.makeText(this, "Bitwarden isn't installed", Toast.LENGTH_SHORT).show()
            return
        }
        startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }

    fun openSettings(requestMic: Boolean = false) {
        startActivity(
            Intent(this, SettingsActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                .putExtra(SettingsActivity.EXTRA_REQUEST_MIC, requestMic),
        )
    }

    fun hideKeyboard() = requestHideSelf(0)

    // ---------------------------------------------------------------- clipboard history

    fun pasteFromHistory(item: ClipItem) {
        commitText(item.text)
        state.panel = Panel.KEYS
    }

    fun togglePin(item: ClipItem) {
        history.togglePin(item)
        state.clipHistory = history.items
    }

    fun removeFromHistory(item: ClipItem) {
        history.remove(item)
        state.clipHistory = history.items
    }

    fun clearHistory() {
        history.clearUnpinned()
        state.clipHistory = history.items
    }

    // ---------------------------------------------------------------- Firefox Relay

    fun toggleRelay() {
        if (state.relay != null) {
            state.relay = null
            return
        }
        state.panel = Panel.KEYS
        val pkg = currentInputEditorInfo?.packageName
        val site = if (pkg in AppSite.firefoxes) AppSite.fromHost(siteBridge.recentHost()) else AppSite.guess(pkg)
        if (!relayStore.hasKey) {
            state.relay = RelayBar(site = site, message = "Add your Relay API key in Inkey settings")
            return
        }
        state.relay = RelayBar(site = site, aliases = relayStore.cached, busy = true)
        lifecycleScope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching { RelayApi.list(relayStore.apiKey ?: error("The saved key can't be read; enter it again")) }
            }
            val bar = state.relay ?: return@launch
            result.onSuccess {
                relayStore.cached = it
                state.relay = bar.copy(aliases = it, busy = false)
            }.onFailure {
                state.relay = bar.copy(busy = false, message = it.message ?: "Relay is unreachable")
            }
        }
    }

    /** Typing goes to the Relay search while its bar is open. Returns true when the key was used. */
    private fun relayKey(action: KeyAction): Boolean {
        val bar = state.relay ?: return false
        when (action) {
            is KeyAction.Text -> state.relay = bar.copy(query = bar.query + action.text, message = null)
            KeyAction.Space -> state.relay = bar.copy(query = "${bar.query} ")
            KeyAction.Backspace -> state.relay = bar.copy(query = bar.query.dropLast(1))
            KeyAction.DeleteWordBefore -> state.relay = bar.copy(query = "")
            KeyAction.Enter -> relayResults(bar).firstOrNull()?.let { pickAlias(it) } ?: createAlias()
            else -> return false
        }
        if (action is KeyAction.Text) state.shift = state.shift.afterTyping()
        return true
    }

    /** Aliases to show: matching the search, or this app's site first, then the rest by newest. */
    fun relayResults(bar: RelayBar): List<RelayAlias> {
        val q = bar.query.trim().lowercase()
        val all = bar.aliases.filter { it.enabled }.sortedByDescending { it.id }
        return if (q.isNotEmpty()) {
            all.filter { it.address.lowercase().contains(q) || it.matches(q) }
        } else {
            val site = bar.site
            if (site == null) all else all.filter { it.matches(site) } + all.filterNot { it.matches(site) }
        }
    }

    fun pickAlias(alias: RelayAlias) {
        state.relay = null
        commitText(alias.address)
    }

    /** Creates a new alias labelled with the search text, or the app's site. */
    fun createAlias() {
        val bar = state.relay ?: return
        val label = bar.query.trim().ifEmpty { bar.site ?: "" }
        if (label.isEmpty()) {
            state.relay = bar.copy(message = "Type the site name first")
            return
        }
        state.relay = bar.copy(busy = true, message = null)
        lifecycleScope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching { RelayApi.create(relayStore.apiKey ?: error("No Relay key"), label) }
            }
            result.onSuccess { alias ->
                relayStore.cached = listOf(alias) + relayStore.cached
                pickAlias(alias)
                state.notice = "New alias for $label"
            }.onFailure {
                state.relay = state.relay?.copy(busy = false, message = it.message ?: "Relay is unreachable")
            }
        }
    }

    fun closeRelay() {
        state.relay = null
    }

    // ---------------------------------------------------------------- dictation

    private val dictationListener = object : DictationListener {
        override fun onListening(level: Float) = main.post { if (dictation != null) state.dictation = DictationStatus.Listening(level) }.let {}
        override fun onPartial(text: String) = main.post { showPartial(text) }.let {}
        override fun onTranscribing() = main.post { state.dictation = DictationStatus.Transcribing }.let {}
        override fun onFinal(text: String) = main.post { commitDictation(text) }.let {}
        override fun onError(message: String) = main.post {
            currentInputConnection?.finishComposingText()
            dictation = null
            state.dictation = DictationStatus.Error(message)
            runAfterDictation()
        }.let {}
    }

    fun toggleDictation() {
        val active = dictation
        when {
            active != null -> active.finish() // Listening: stop. Transcribing: nothing to do.
            ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED ->
                openSettings(requestMic = true)
            else -> startDictation()
        }
    }

    private fun startDictation() {
        val ic = currentInputConnection ?: return
        state.relay = null
        dictationPrefix = prefixAtCursor()
        dictationEdits = DictationEdits()
        dictationHeard = ""
        dictationCapitalize = state.shift != ShiftState.OFF
        afterDictation = null
        val engine = if (state.prefs.voiceEngine == VoiceEngine.PARAKEET) parakeet else androidDictation
        dictation = engine
        engine.start(state.prefs.dictationLanguage, dictationListener)
        if (state.prefs.nanoCleanup) ai.warmUp(suggestions.mayLeavePhone)
    }

    private fun prefixAtCursor(): String {
        val before = currentInputConnection?.getTextBeforeCursor(2, 0)?.toString().orEmpty()
        return if (before.isNotEmpty() && !before.last().isWhitespace()) " " else ""
    }

    /** Backspace while talking: takes the last word out and keeps listening. */
    private fun removeDictatedWord() {
        val now = SystemClock.elapsedRealtime()
        // A held key repeats far too fast for whole words.
        if (now - wordRemovedAt < WORD_REPEAT_MS) return
        wordRemovedAt = now
        val ic = currentInputConnection ?: return
        dictation?.stayAwake()
        if (dictationEdits.removeLastWord(dictationHeard, ::digits)) {
            ic.setComposingText(shape(dictationHeard), 1)
            return
        }
        // Every dictated word is gone: go on with the text that was there before.
        ic.beginBatchEdit()
        ic.setComposingText("", 1)
        ic.getTextBeforeCursor(128, 0)?.let { ic.deleteSurroundingText(TextOps.wordLengthBefore(it), 0) }
        ic.endBatchEdit()
        dictationPrefix = prefixAtCursor()
    }

    private fun digits(text: String) = if (state.prefs.dictationDigits) SpokenNumbers.toDigits(text) else text

    /** The same for live and final text, so that nothing changes form when the dictation stops. */
    private fun shape(text: String): String = placed(dictationEdits.apply(text, ::digits))

    private fun placed(t: String): String {
        if (t.isEmpty()) return ""
        return dictationPrefix + if (dictationCapitalize) t.replaceFirstChar { it.titlecase() } else t
    }

    /** Live words go into the field as underlined "composing" text, replaced by the final text. */
    private fun showPartial(text: String) {
        if (dictation == null) return
        dictationHeard = text
        currentInputConnection?.setComposingText(shape(text), 1)
    }

    private fun commitDictation(raw: String) {
        val ic = currentInputConnection
        val text = shape(raw)
        if (text.isEmpty()) {
            // Nothing better came: keep the live words that are in the field, if any. When backspace
            // removed them all, there are none.
            ic?.finishComposingText()
        } else {
            ic?.commitText(text, 1)
            if (state.shift == ShiftState.ONCE) state.shift = ShiftState.OFF
        }
        dictation = null
        state.dictation = DictationStatus.Idle
        updateSuggestions()
        runAfterDictation()
        if (text.isNotBlank() && state.prefs.nanoCleanup) cleanUp(text, spoken = placed(dictationEdits.apply(raw)).trimStart())
    }

    /**
     * Second pass with a language model: the raw text is already in the field; if it's still right
     * before the cursor when the cleaned version arrives, swap it, and offer "Original" to undo.
     * The model gets the words as [spoken] and writes the digits itself, so that it can do better than
     * the rules behind the [text] in the field.
     */
    private fun cleanUp(text: String, spoken: String) {
        val body = text.trimStart()
        if (spoken.split(Regex("\\s+")).size > NanoCleanup.MAX_WORDS) return
        val prefix = text.dropLast(body.length)
        state.notice = "Cleaning up…"
        lifecycleScope.launch {
            val started = SystemClock.elapsedRealtime()
            val result = runCatching { cleaned(body, spoken) }
            val ms = SystemClock.elapsedRealtime() - started
            result.onFailure {
                state.notice = Ai.describe(it)
                return@launch
            }
            val cleaned = prefix + result.getOrThrow().trim()
            if (cleaned == text) {
                state.notice = "Nothing to fix (${ms} ms)"
                return@launch
            }
            val ic = currentInputConnection ?: return@launch
            if (ic.getTextBeforeCursor(text.length, 0)?.toString() != text) {
                state.notice = "Text changed meanwhile, cleanup skipped"
                return@launch
            }
            ic.beginBatchEdit()
            ic.deleteSurroundingText(text.length, 0)
            ic.commitText(cleaned, 1)
            ic.endBatchEdit()
            state.notice = null
            state.cleanup = Cleanup(original = text, cleaned = cleaned, at = System.currentTimeMillis())
        }
    }

    private suspend fun cleaned(shown: String, spoken: String): String {
        val prompt = DictationCleanup.prompt(spoken, state.prefs.dictationDigits)
        val request = Ai.Request(prompt, CLEANUP_TOKENS, whole = true, mayLeave = suggestions.mayLeavePhone, patienceMs = 6_000)
        // Gemini Nano has a mode made for dictations, and answers with the text itself. It takes no
        // instructions, so it gets the digits already written.
        val answer = ai.ask(request, state.prefs) { nano.clean(shown, state.prefs.dictationLanguage) }
        val clean = DictationCleanup.parse(answer, spoken) ?: return shown
        // A small model may ignore the instruction: don't let the digits turn back into words.
        return if (shown.any { it.isDigit() } && clean.none { it.isDigit() }) digits(clean) else clean
    }

    /** Puts the raw dictation back in place of the cleaned-up one. */
    fun restoreOriginal() {
        val c = state.cleanup ?: return
        state.cleanup = null
        val ic = currentInputConnection ?: return
        if (ic.getTextBeforeCursor(c.cleaned.length, 0)?.toString() != c.cleaned) return
        ic.beginBatchEdit()
        ic.deleteSurroundingText(c.cleaned.length, 0)
        ic.commitText(c.original, 1)
        ic.endBatchEdit()
    }

    private fun runAfterDictation() {
        val next = afterDictation ?: return
        afterDictation = null
        perform(next)
    }

    fun cancelDictation() = stopDictation(keepText = false)

    private fun stopDictation(keepText: Boolean) {
        dictation?.cancel()
        dictation = null
        afterDictation = null
        currentInputConnection?.let {
            if (!keepText) it.setComposingText("", 1)
            it.finishComposingText()
        }
        state.dictation = DictationStatus.Idle
    }

    private fun switchDictationLanguage() {
        if (state.prefs.voiceEngine == VoiceEngine.PARAKEET) {
            state.notice = "Parakeet detects the language by itself"
            return
        }
        val langs = KeyboardPrefs.DICTATION_LANGUAGES
        val i = langs.indexOfFirst { it.first == state.prefs.dictationLanguage }
        val next = langs[(i + 1) % langs.size]
        val prefs = state.prefs.copy(dictationLanguage = next.first)
        Prefs.save(this, prefs)
        state.prefs = prefs
        state.notice = "Dictation: ${next.second}"
    }

    companion object {
        private const val WORD_REPEAT_MS = 150L
        const val CLEANUP_TOKENS = 512
        const val RECENT_EMOJI = 8
        private const val SUGGESTION_CONTEXT = 300
        const val CHIP_HEIGHT_DP = 34
        const val CLIP_CHIP_MS = 60_000L
        val BITWARDEN_PACKAGES = listOf("com.x8bit.bitwarden", "com.x8bit.bitwarden.beta")
    }
}
