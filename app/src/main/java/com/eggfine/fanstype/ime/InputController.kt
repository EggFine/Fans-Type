package com.eggfine.fanstype.ime

import com.eggfine.fanstype.engine.EngineKey
import com.eggfine.fanstype.engine.InputEngine

/** What the controller needs from the text field. Implemented by [FansTypeService], and by a fake in tests. */
interface Editor {
    fun commitText(text: String)
    fun setComposingText(text: String)
    fun deleteBackward()
    fun performEnter()
}

/** Connects the engine and the text field. Contains no Android code, so it runs in plain unit tests. */
class InputController(private val engine: InputEngine, private val editor: Editor) {
    private var bypassEngine = false
    private var composing = false

    /** @param bypassEngine true for passwords: what is typed there must never reach an engine that learns words. */
    fun start(bypassEngine: Boolean) {
        this.bypassEngine = bypassEngine
        finish()
    }

    fun finish() {
        composing = false
        engine.reset()
    }

    fun onKey(key: EngineKey) {
        if (!bypassEngine) {
            val output = engine.process(key)
            if (output.commit.isNotEmpty()) {
                // Committing also replaces the composing text.
                editor.commitText(output.commit)
                composing = false
            }
            if (output.composition.isNotEmpty() || composing) {
                editor.setComposingText(output.composition)
                composing = output.composition.isNotEmpty()
            }
            if (output.handled) return
        }
        when (key) {
            is EngineKey.Character -> editor.commitText(key.text)
            EngineKey.Space -> editor.commitText(" ")
            EngineKey.Backspace -> editor.deleteBackward()
            EngineKey.Enter -> editor.performEnter()
        }
    }
}
