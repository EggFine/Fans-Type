package com.eggfine.fanstype.ime

import android.inputmethodservice.InputMethodService
import android.text.InputType
import android.util.Log
import android.view.KeyEvent
import android.view.View
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import com.eggfine.fanstype.R
import com.eggfine.fanstype.engine.DirectEngine
import com.eggfine.fanstype.engine.EngineKey
import com.eggfine.fanstype.engine.RimeEngine
import com.eggfine.fanstype.keyboard.Feedback
import com.eggfine.fanstype.keyboard.InputView
import com.eggfine.fanstype.keyboard.Key
import com.eggfine.fanstype.keyboard.KeyAction
import com.eggfine.fanstype.keyboard.KeyboardView
import com.eggfine.fanstype.settings.Preferences
import java.util.concurrent.Executors

class FansTypeService : InputMethodService(), Editor {
    private val controller = InputController(DirectEngine, this)
    private var inputView: InputView? = null
    private lateinit var preferences: Preferences
    private val engineStarter = Executors.newSingleThreadExecutor()

    /** Counts the starts of the engine: only the last one may be used, as it closes those before it. */
    private var engineStarts = 0
    private var stopObserving = {}

    /** Why there is no Chinese yet, or null when the engine runs. */
    private var engineMessage: Int? = R.string.engine_starting

    /** The kind of field the keyboard was last set up for; null for a new keyboard. */
    private var shownInputType: Int? = null

    override fun onCreate() {
        super.onCreate()
        preferences = Preferences(this)
        stopObserving = preferences.observe { isFuzzy ->
            if (isFuzzy) startEngine() else inputView?.oneHanded = preferences.oneHanded
        }
        startEngine()
    }

    /** Also when the engine runs already: it takes the fuzzy sounds only at its start. */
    private fun startEngine() {
        controller.engine = DirectEngine
        engineMessage = R.string.engine_starting
        showMode()
        val start = ++engineStarts
        engineStarter.execute {
            val engine = runCatching { RimeEngine.open(applicationContext) { preferences.fuzzy } }
                .onFailure { Log.e(KeyboardView.TAG, "The engine does not start", it) }
                .getOrNull()
            mainExecutor.execute {
                if (start != engineStarts) return@execute
                engine?.let { controller.engine = it }
                engineMessage = if (engine == null) R.string.engine_failed else null
                showMode()
            }
        }
    }

    override fun onDestroy() {
        stopObserving()
        engineStarts++
        engineStarter.shutdownNow()
        super.onDestroy()
        controller.engine = DirectEngine
    }

    override fun onCreateInputView(): View {
        shownInputType = null
        val view = InputView(
            this,
            onSelect = controller::selectCandidate,
            onMore = controller::moreCandidates,
            onBackspace = { controller.onKey(EngineKey.Backspace) },
            onOneHanded = { preferences.oneHanded = it },
            feedback = Feedback(this, preferences),
        )
        view.oneHanded = preferences.oneHanded
        view.keyboard.onKey = ::onKey
        view.keyboard.onSymbol = { controller.onKey(EngineKey.Symbol(it)) }
        inputView = view
        showMode()
        return view
    }

    private fun showMode() {
        val message = engineMessage
        inputView?.keyboard?.chinese = controller.usesEngine && message == null
        inputView?.showMessage(if (controller.usesEngine && message != null) getString(message) else "")
    }

    override fun onStartInput(attribute: EditorInfo, restarting: Boolean) {
        super.onStartInput(attribute, restarting)
        controller.start(
            bypassEngine = isPassword(attribute.inputType) || !takesChinese(attribute.inputType),
            isPrivate = attribute.imeOptions and EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING != 0,
        )
        showMode()
    }

    override fun onStartInputView(info: EditorInfo, restarting: Boolean) {
        super.onStartInputView(info, restarting)
        // Some apps restart the input while the user is typing: keep Shift, the symbols and the pressed keys then.
        if (restarting && info.inputType == shownInputType) return
        shownInputType = info.inputType
        val inputClass = info.inputType and InputType.TYPE_MASK_CLASS
        inputView?.keyboard?.reset(
            showSymbols = inputClass == InputType.TYPE_CLASS_NUMBER ||
                inputClass == InputType.TYPE_CLASS_PHONE ||
                inputClass == InputType.TYPE_CLASS_DATETIME,
        )
    }

    /** The field stays connected while the keyboard is hidden, but the system ends the composing text. */
    override fun onFinishInputView(finishingInput: Boolean) {
        controller.finish()
        super.onFinishInputView(finishingInput)
    }

    override fun onFinishInput() {
        super.onFinishInput()
        controller.finish()
    }

    /** Moving the cursor while composing ends the word: the letters stay where they are. */
    override fun onUpdateSelection(
        oldSelStart: Int, oldSelEnd: Int, newSelStart: Int, newSelEnd: Int, candidatesStart: Int, candidatesEnd: Int,
    ) {
        super.onUpdateSelection(oldSelStart, oldSelEnd, newSelStart, newSelEnd, candidatesStart, candidatesEnd)
        if (!controller.composing) return
        val moved = candidatesEnd >= 0 && (newSelStart != candidatesEnd || newSelEnd != candidatesEnd)
        // Without composing text this may be a late report about the previous word, unless the app has emptied the field
        val emptied = candidatesEnd < 0 && newSelEnd == 0 && currentInputConnection?.getTextBeforeCursor(1, 0)?.isEmpty() == true
        if (moved || emptied) controller.finish()
    }

    /** The full-screen editor in landscape hides the app the user is typing into. */
    override fun onEvaluateFullscreenMode() = false

    private fun onKey(key: Key, text: String) {
        when (key.action) {
            KeyAction.TEXT -> controller.onKey(EngineKey.Character(text))
            KeyAction.SPACE -> controller.onKey(EngineKey.Space)
            KeyAction.BACKSPACE -> controller.onKey(EngineKey.Backspace)
            KeyAction.ENTER -> controller.onKey(EngineKey.Enter)
            KeyAction.SWITCH_IME -> getSystemService(InputMethodManager::class.java).showInputMethodPicker()
            KeyAction.SWITCH_LANGUAGE -> {
                controller.chinese = !controller.chinese
                showMode()
            }
            KeyAction.SHIFT, KeyAction.SYMBOLS, KeyAction.LETTERS -> Unit // KeyboardView's own business
        }
    }

    override fun commitText(text: String) {
        currentInputConnection?.commitText(text, 1)
    }

    override fun setComposingText(text: String) {
        currentInputConnection?.setComposingText(text, 1)
    }

    override fun finishComposing() {
        currentInputConnection?.finishComposingText()
    }

    override fun showCandidates(candidates: List<String>) {
        inputView?.showCandidates(candidates)
    }

    /** A key event rather than deleteSurroundingText: it also removes a selection and never splits an emoji. */
    override fun deleteBackward() = sendDownUpKeyEvents(KeyEvent.KEYCODE_DEL)

    override fun performEnter() {
        if (!sendDefaultEditorAction(true)) sendKeyChar('\n')
    }

    /** Fields for numbers and addresses drop or misread Chinese punctuation. */
    private fun takesChinese(inputType: Int) = when (inputType and InputType.TYPE_MASK_CLASS) {
        InputType.TYPE_CLASS_NUMBER, InputType.TYPE_CLASS_PHONE, InputType.TYPE_CLASS_DATETIME -> false
        InputType.TYPE_CLASS_TEXT -> when (inputType and InputType.TYPE_MASK_VARIATION) {
            InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS, InputType.TYPE_TEXT_VARIATION_WEB_EMAIL_ADDRESS -> false
            else -> true
        }
        else -> true
    }

    private fun isPassword(inputType: Int): Boolean {
        val variation = inputType and InputType.TYPE_MASK_VARIATION
        return when (inputType and InputType.TYPE_MASK_CLASS) {
            InputType.TYPE_CLASS_TEXT -> variation == InputType.TYPE_TEXT_VARIATION_PASSWORD ||
                variation == InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD ||
                variation == InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD
            InputType.TYPE_CLASS_NUMBER -> variation == InputType.TYPE_NUMBER_VARIATION_PASSWORD
            else -> false
        }
    }
}
