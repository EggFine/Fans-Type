package com.eggfine.fanstype.keyboard

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GliderTest {
    private fun glides(right: Float, up: Float, aside: Float = kotlin.math.abs(right), mayBeSign: Boolean = false) = isGlide(right, up, aside, mayBeSign)

    @Test
    fun aTapThatSlipsIsNoWord() {
        assertFalse(glides(right = 0.5f, up = 0.2f))
        assertFalse(glides(right = -0.6f, up = -0.5f))
        assertTrue("to the next key", glides(right = 1f, up = 0f))
        assertTrue(glides(right = 0f, up = -1f))
    }

    @Test
    fun theSignInTheCornerWinsWhileTheFingerGoesUp() {
        assertFalse("from S to E", glides(right = 0.5f, up = 1f, mayBeSign = true))
        assertFalse(glides(right = 0f, up = 1.3f, mayBeSign = true))
        assertTrue("from F over R to O", glides(right = 1f, up = 1f, aside = 1.5f, mayBeSign = true))
        assertTrue("from S over E to W", glides(right = -0.5f, up = 1f, aside = 1f, mayBeSign = true))
        assertTrue("from B to Y", glides(right = -0.5f, up = 1.9f, mayBeSign = true))
        assertTrue("there is no sign to slide to", glides(right = 0.5f, up = 1f))
    }

    @Test
    fun theSystemLeavesTheEndsOfTheRowsToTheKeys() {
        fun edges(height: Float, most: Float): List<String> {
            val placed = KeyboardLayout.Letters.place(1000f, height)
            val kept = placed.filter { it.key.action == KeyAction.BACKSPACE }
            return edgeLetters(placed, 0f, 1000f, most, kept).map { "${it.key.label} ${it.left.toInt()} ${it.top.toInt()} ${it.right.toInt()} ${it.bottom.toInt()}" }
        }
        assertEquals("with the space beside A and L", listOf("a 0 100 150 200", "q 0 0 100 100", "l 850 100 1000 200", "p 900 0 1000 100"), edges(400f, most = 300f))
        assertEquals("Backspace takes its part", listOf("a 0 200 150 400", "q 0 100 100 200", "l 850 300 1000 400"), edges(800f, most = 300f))
    }

    @Test
    fun allLettersHaveToBeThere() {
        val placed = KeyboardLayout.Letters.place(1080f, 568f)
        val places = letterPlaces(placed)!!
        assertEquals(108f, places.keyWidth, 0.1f)
        assertEquals(142f, places.keyHeight, 0.1f)
        assertEquals("the middle of the A", 108f, places.x[0], 0.1f)
        assertEquals(213f, places.y[0], 0.1f)
        assertNotNull("with digits above", letterPlaces(KeyboardLayout(0, listOf(KeyboardLayout.DIGITS) + KeyboardLayout.Letters.rows).place(1080f, 710f)))
        assertNull(letterPlaces(placed.filter { it.key.label != "x" }))
        assertNull(letterPlaces(KeyboardLayout.NineKeys.place(1080f, 568f)))
        assertNull(letterPlaces(KeyboardLayout.Symbols.place(1080f, 568f)))
    }
}
