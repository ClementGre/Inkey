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
import io.github.clementgre.inkey.core.TextOps
import io.github.clementgre.inkey.core.layoutById
import io.github.clementgre.inkey.settings.KeyboardPrefs
import io.github.clementgre.inkey.settings.Prefs
import io.github.clementgre.inkey.settings.SettingsActivity
import io.github.clementgre.inkey.ui.InkeyKeyboard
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
    private lateinit var dictation: Dictation
    private var lastSpaceAt = 0L
    private var dismissedClipAt = 0L

    private val clipListener = ClipboardManager.OnPrimaryClipChangedListener { refreshClip(fromListener = true) }
    private val prefsListener = SharedPreferences.OnSharedPreferenceChangeListener { _, _ ->
        state.prefs = Prefs.load(this)
        state.layout = layoutById(state.prefs.layoutId)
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
        dictation = Dictation(this, onUpdate = { state.dictation = it }, onFinal = ::commitDictation)
    }

    override fun onDestroy() {
        clipboard.removePrimaryClipChangedListener(clipListener)
        Prefs.of(this).unregisterOnSharedPreferenceChangeListener(prefsListener)
        dictation.stop()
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
        }
    }

    // Never take over the whole screen in landscape: the app's own field stays visible.
    override fun onEvaluateFullscreenMode() = false

    override fun onStartInputView(info: EditorInfo, restarting: Boolean) {
        super.onStartInputView(info, restarting)
        state.prefs = Prefs.load(this)
        state.layout = layoutById(state.prefs.layoutId)
        state.panel = Panel.KEYS
        val cls = info.inputType and InputType.TYPE_MASK_CLASS
        state.numeric = cls == InputType.TYPE_CLASS_NUMBER || cls == InputType.TYPE_CLASS_PHONE ||
            cls == InputType.TYPE_CLASS_DATETIME
        state.isPasswordField = isPassword(info)
        state.enterAction = enterActionOf(info)
        if (state.shift == ShiftState.LOCKED) state.shift = ShiftState.OFF
        updateAutoShift()
        refreshClip(fromListener = false)
    }

    override fun onFinishInputView(finishingInput: Boolean) {
        super.onFinishInputView(finishingInput)
        if (dictation.isActive) dictation.stop()
        state.dictation = DictationStatus.Idle
        state.inline = emptyList()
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
    }

    // ---------------------------------------------------------------- typing

    fun onGesture(gesture: Gesture) = perform(gesture.action)

    fun perform(action: KeyAction) {
        val ic = currentInputConnection
        when (action) {
            is KeyAction.Text -> {
                ic?.commitText(state.shift.apply(action.text), 1)
                state.shift = state.shift.afterTyping()
            }
            KeyAction.Space -> typeSpace()
            KeyAction.Backspace -> {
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
            KeyAction.ToggleNumeric -> state.numeric = !state.numeric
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
            KeyAction.Tools -> state.panel = if (state.panel == Panel.TOOLS) Panel.KEYS else Panel.TOOLS
            KeyAction.Emoji -> state.panel = if (state.panel == Panel.EMOJI) Panel.KEYS else Panel.EMOJI
            KeyAction.OpenBitwarden -> openBitwarden()
            KeyAction.Settings -> openSettings()
        }
    }

    fun commitText(text: String) {
        currentInputConnection?.commitText(text, 1)
    }

    /** Moves the cursor by [steps] characters (negative = left), from sliding on the space bar. */
    fun moveCursor(steps: Int) {
        val code = if (steps < 0) KeyEvent.KEYCODE_DPAD_LEFT else KeyEvent.KEYCODE_DPAD_RIGHT
        repeat(abs(steps)) { sendDownUpKeyEvents(code) }
    }

    private fun typeSpace() {
        val ic = currentInputConnection ?: return
        val now = SystemClock.uptimeMillis()
        val before = ic.getTextBeforeCursor(2, 0) ?: ""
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

    // ---------------------------------------------------------------- dictation

    fun toggleDictation() {
        when {
            dictation.isActive -> dictation.finish()
            ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED ->
                openSettings(requestMic = true)
            else -> dictation.start(state.prefs.dictationLanguage)
        }
    }

    fun cancelDictation() {
        dictation.stop()
        state.dictation = DictationStatus.Idle
    }

    private fun switchDictationLanguage() {
        val langs = KeyboardPrefs.DICTATION_LANGUAGES
        val i = langs.indexOfFirst { it.first == state.prefs.dictationLanguage }
        val next = langs[(i + 1) % langs.size]
        val prefs = state.prefs.copy(dictationLanguage = next.first)
        Prefs.save(this, prefs)
        state.prefs = prefs
        state.notice = "Dictation: ${next.second}"
    }

    private fun commitDictation(raw: String) {
        val ic = currentInputConnection ?: return
        val before = ic.getTextBeforeCursor(2, 0)?.toString().orEmpty()
        val atSentenceStart = state.shift != ShiftState.OFF
        var text = raw.trim()
        if (atSentenceStart) text = text.replaceFirstChar { it.titlecase() }
        val needsSpace = before.isNotEmpty() && !before.last().isWhitespace() && before.last() != '\n'
        ic.commitText((if (needsSpace) " " else "") + text, 1)
        if (state.shift == ShiftState.ONCE) state.shift = ShiftState.OFF
    }

    companion object {
        const val CHIP_HEIGHT_DP = 34
        const val CLIP_CHIP_MS = 60_000L
        val BITWARDEN_PACKAGES = listOf("com.x8bit.bitwarden", "com.x8bit.bitwarden.beta")
    }
}
