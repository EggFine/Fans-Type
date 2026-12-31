package com.eggfine.fanstype.ime

import org.junit.Assert.assertEquals
import org.junit.Test

class CursorSlideTest {
    @Test
    fun stepsAreCharactersInBothDirections() {
        assertEquals(-2, lengthOfSteps("你好世界", -2))
        assertEquals(3, lengthOfSteps("abcd", 3))
        assertEquals(0, lengthOfSteps("", -1))
        assertEquals(0, lengthOfSteps("", 1))
    }

    @Test
    fun theEndOfTheTextStopsTheCursor() {
        assertEquals(-2, lengthOfSteps("ab", -5))
        assertEquals(2, lengthOfSteps("ab", 5))
    }

    @Test
    fun anEmojiIsOneStep() {
        assertEquals(-2, lengthOfSteps("好👌", -1))
        assertEquals(-3, lengthOfSteps("好👌", -2))
        assertEquals(2, lengthOfSteps("👌好", 1))
        assertEquals("a skin tone belongs to its emoji", 4, lengthOfSteps("👍🏽好", 1))
    }
}
