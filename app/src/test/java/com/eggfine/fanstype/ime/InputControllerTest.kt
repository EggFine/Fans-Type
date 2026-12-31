package com.eggfine.fanstype.ime

import com.eggfine.fanstype.engine.DirectEngine
import com.eggfine.fanstype.engine.EngineKey
import com.eggfine.fanstype.engine.EngineOutput
import com.eggfine.fanstype.engine.InputEngine
import org.junit.Assert.assertEquals
import org.junit.Test

class InputControllerTest {
    private class FakeEditor : Editor {
        var text = ""
        var composing = ""
        var enters = 0
        override fun commitText(text: String) { this.text += text; composing = "" }
        override fun setComposingText(text: String) { composing = text }
        override fun deleteBackward() { text = text.dropLast(1) }
        override fun performEnter() { enters++ }
    }

    /** Behaves like a Pinyin engine: letters are composed, and Space turns them into the candidate. */
    private class FakePinyin : InputEngine {
        var typed = ""
        override fun process(key: EngineKey): EngineOutput {
            when (key) {
                is EngineKey.Character -> {
                    if (key.text == ",") return EngineOutput(handled = false, commit = take())
                    typed += key.text
                }
                EngineKey.Backspace -> if (typed.isEmpty()) return EngineOutput(false) else typed = typed.dropLast(1)
                EngineKey.Space -> return if (typed.isEmpty()) EngineOutput(false) else selectCandidate(0)
                EngineKey.Enter -> return EngineOutput(handled = false, composition = typed)
            }
            return EngineOutput(handled = true, composition = typed)
        }

        override fun selectCandidate(index: Int) = EngineOutput(handled = true, commit = take())
        override fun reset() { typed = "" }
        private fun take() = if (typed.isEmpty()) "" else "你".also { typed = "" }
    }

    private val editor = FakeEditor()

    private fun InputController.type(text: String) = text.forEach { onKey(EngineKey.Character(it.toString())) }

    @Test
    fun withoutAnEngineKeysAreTypedAsTheyAre() {
        val controller = InputController(DirectEngine, editor)
        controller.type("hix")
        controller.onKey(EngineKey.Backspace)
        controller.onKey(EngineKey.Space)
        controller.onKey(EngineKey.Enter)
        assertEquals("hi ", editor.text)
        assertEquals(1, editor.enters)
    }

    @Test
    fun lettersAreComposedUntilACandidateIsChosen() {
        val controller = InputController(FakePinyin(), editor)
        controller.type("ni")
        assertEquals("ni", editor.composing)
        assertEquals("", editor.text)
        controller.onKey(EngineKey.Space)
        assertEquals("", editor.composing)
        assertEquals("你", editor.text)
    }

    @Test
    fun deletingTheLastComposedLetterClearsItFromTheField() {
        val controller = InputController(FakePinyin(), editor)
        controller.type("n")
        controller.onKey(EngineKey.Backspace)
        assertEquals("", editor.composing)
        controller.type("x")
        controller.onKey(EngineKey.Space)
        controller.onKey(EngineKey.Backspace)
        assertEquals("", editor.text)
    }

    @Test
    fun aKeyThatEndsTheWordIsStillTyped() {
        val controller = InputController(FakePinyin(), editor)
        controller.type("ni,")
        assertEquals("你,", editor.text)
    }

    @Test
    fun aKeyTheEngineIgnoresLeavesTheCompositionAlone() {
        val controller = InputController(FakePinyin(), editor)
        controller.type("ni")
        controller.onKey(EngineKey.Enter)
        assertEquals("ni", editor.composing)
        assertEquals(1, editor.enters)
    }

    @Test
    fun passwordsNeverReachTheEngine() {
        val engine = FakePinyin()
        val controller = InputController(engine, editor)
        controller.start(bypassEngine = true)
        controller.type("ni")
        assertEquals("ni", editor.text)
        assertEquals("", engine.typed)
    }

    @Test
    fun aNewFieldStartsEmpty() {
        val controller = InputController(FakePinyin(), editor)
        controller.type("n")
        controller.start(bypassEngine = false)
        controller.type("i")
        assertEquals("i", editor.composing)
    }
}
