package com.eggfine.fanstype.ime

import com.eggfine.fanstype.engine.EngineKey
import com.eggfine.fanstype.engine.EngineOutput
import com.eggfine.fanstype.engine.InputEngine

/** What the controller needs from the text field and the screen. Implemented by [FansTypeService], and by a fake in tests. */
interface Editor {
    fun commitText(text: String)
    fun setComposingText(text: String)

    /** Leaves the composing text in the field as ordinary text. */
    fun finishComposing()
    fun deleteBackward()
    fun performEnter()
    fun showCandidates(candidates: List<String>)

    /** See [EngineOutput.readings]. */
    fun showReadings(readings: List<String>)
}

/** Connects the engine and the text field. Contains no Android code, so it runs in plain unit tests. */
class InputController(engine: InputEngine, private val editor: Editor) {
    var engine = engine
        set(value) {
            finish()
            field = value
            value.setPrivate(isPrivate)
            value.setTraditional(traditional)
        }

    /** Whether the user wants Chinese; otherwise keys are typed as they are. */
    var chinese = true
        set(value) {
            // What is being composed was meant as letters, or the user would have chosen a candidate
            if (!value && composing) apply(engine.process(EngineKey.Enter))
            field = value
        }

    /** Whether Chinese comes in traditional characters. */
    var traditional = false
        set(value) {
            if (field == value) return
            field = value
            val output = engine.setTraditional(value)
            if (composing) apply(output)
        }

    /** Whether keys currently go to the engine. */
    val usesEngine get() = chinese && !bypassEngine

    var composing = false
        private set

    /** Whether the field takes no Chinese, whatever the user wants. */
    var bypassEngine = false
        private set

    /** Whether nothing that is typed may be remembered. */
    var isPrivate = false
        private set

    /**
     * @param bypassEngine true for passwords: what is typed there must never reach an engine that learns words.
     * @param isPrivate true for passwords as well, and when the app asks not to learn, for example in a private browser tab.
     */
    fun start(bypassEngine: Boolean, isPrivate: Boolean = false) {
        finish()
        this.bypassEngine = bypassEngine
        this.isPrivate = isPrivate
        engine.setPrivate(isPrivate)
    }

    fun finish() {
        if (composing) editor.finishComposing()
        composing = false
        engine.reset()
        editor.showCandidates(emptyList())
        editor.showReadings(emptyList())
    }

    /** Drops the word that is being composed. */
    fun clear() {
        if (composing) editor.setComposingText("")
        finish()
    }

    fun onKey(key: EngineKey) {
        if (usesEngine) {
            val output = engine.process(key)
            apply(output)
            if (output.handled) return
        }
        when (key) {
            is EngineKey.Character -> editor.commitText(key.text)
            is EngineKey.Symbol -> editor.commitText(key.text)
            is EngineKey.Letters, EngineKey.Separator -> Unit // mean nothing without the engine
            EngineKey.Space -> editor.commitText(" ")
            EngineKey.Backspace -> editor.deleteBackward()
            EngineKey.Enter -> editor.performEnter()
        }
    }

    fun selectCandidate(index: Int) {
        if (composing) apply(engine.selectCandidate(index))
    }

    fun pickReading(index: Int) {
        if (composing) apply(engine.pickReading(index))
    }

    fun isLearned(index: Int) = composing && engine.isLearned(index)

    /** Only after [isLearned]. The word stays in the list when the dictionary has it as well. */
    fun forgetCandidate(index: Int) {
        if (isLearned(index)) apply(engine.forget(index))
    }

    fun moreCandidates(from: Int, count: Int) = if (composing) engine.candidates(from, count) else emptyList()

    private fun apply(output: EngineOutput) {
        if (output.commit.isNotEmpty()) {
            // Committing also replaces the composing text.
            editor.commitText(output.commit)
            composing = false
        }
        if (output.composition.isNotEmpty() || composing) {
            editor.setComposingText(output.composition)
            composing = output.composition.isNotEmpty()
        }
        editor.showCandidates(output.candidates)
        editor.showReadings(output.readings)
    }
}
