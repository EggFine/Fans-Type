package com.eggfine.fanstype.engine

import org.junit.Assert.assertEquals
import org.junit.Test

class TypedKeysTest {
    private val typed = TypedKeys()

    private fun type(vararg letters: String) = letters.forEach { typed.add(EngineKey.Letters(it)) }

    @Test
    fun theKeysOfAWord() {
        type("GHI", "DEF", "JKL", "WXYZ")
        typed.add(EngineKey.Backspace)
        type("JKL", "MNO")
        assertEquals("GDJJM", typed.keys)
        typed.clear()
        type("ABC")
        assertEquals("A", typed.keys)
    }

    @Test
    fun noneOnceItIsSurelyPinyin() {
        type("GHI")
        typed.add(EngineKey.Separator)
        type("ABC")
        assertEquals("a syllable was ended", "", typed.keys)
        typed.clear()
        type("GHI", "ABC")
        typed.choose()
        type("ABC")
        assertEquals("a character or a reading was chosen", "", typed.keys)
        typed.clear()
        type("ABC")
        assertEquals("only for this word", "A", typed.keys)
    }
}
