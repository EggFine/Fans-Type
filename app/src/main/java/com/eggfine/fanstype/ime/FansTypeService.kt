package com.eggfine.fanstype.ime

import android.inputmethodservice.InputMethodService
import android.text.InputType
import android.view.KeyEvent
import android.view.View
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import com.eggfine.fanstype.engine.DirectEngine
import com.eggfine.fanstype.engine.EngineKey
import com.eggfine.fanstype.keyboard.Key
import com.eggfine.fanstype.keyboard.KeyAction
import com.eggfine.fanstype.keyboard.KeyboardView

class FansTypeService : InputMethodService(), Editor {
    private val controller = InputController(DirectEngine, this)
    private var keyboard: KeyboardView? = null

    /** The kind of field the keyboard was last set up for; null for a new keyboard. */
    private var shownInputType: Int? = null

    override fun onCreateInputView(): View =
        KeyboardView(this).also {
            it.onKey = ::onKey
            keyboard = it
            shownInputType = null
        }

    override fun onStartInput(attribute: EditorInfo, restarting: Boolean) {
        super.onStartInput(attribute, restarting)
        controller.start(bypassEngine = isPassword(attribute.inputType))
    }

    override fun onStartInputView(info: EditorInfo, restarting: Boolean) {
        super.onStartInputView(info, restarting)
        // Some apps restart the input while the user is typing: keep Shift, the symbols and the pressed keys then.
        if (restarting && info.inputType == shownInputType) return
        shownInputType = info.inputType
        val inputClass = info.inputType and InputType.TYPE_MASK_CLASS
        keyboard?.reset(
            showSymbols = inputClass == InputType.TYPE_CLASS_NUMBER ||
                inputClass == InputType.TYPE_CLASS_PHONE ||
                inputClass == InputType.TYPE_CLASS_DATETIME,
        )
    }

    override fun onFinishInput() {
        super.onFinishInput()
        controller.finish()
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
            KeyAction.SHIFT, KeyAction.SYMBOLS, KeyAction.LETTERS -> Unit // KeyboardView's own business
        }
    }

    override fun commitText(text: String) {
        currentInputConnection?.commitText(text, 1)
    }

    override fun setComposingText(text: String) {
        currentInputConnection?.setComposingText(text, 1)
    }

    /** A key event rather than deleteSurroundingText: it also removes a selection and never splits an emoji. */
    override fun deleteBackward() = sendDownUpKeyEvents(KeyEvent.KEYCODE_DEL)

    override fun performEnter() {
        if (!sendDefaultEditorAction(true)) sendKeyChar('\n')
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
