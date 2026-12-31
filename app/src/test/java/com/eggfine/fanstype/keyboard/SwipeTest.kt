package com.eggfine.fanstype.keyboard

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SwipeTest {
    private fun swipesUp(right: Float, up: Float, wasUp: Boolean = false) = isSwipeUp(right, up, distance = 40f, wasUp)

    @Test
    fun aTapThatSlipsIsNoSwipe() {
        assertFalse(swipesUp(right = 0f, up = 39f))
        assertFalse(swipesUp(right = 0f, up = -80f))
        assertTrue(swipesUp(right = 0f, up = 40f))
    }

    @Test
    fun aFingerOnItsWayToAKeyAtTheSideIsNoSwipe() {
        assertTrue(swipesUp(right = 20f, up = 60f))
        assertTrue(swipesUp(right = -20f, up = 60f))
        assertFalse(swipesUp(right = 60f, up = 60f))
        assertFalse(isGoingUp(right = -60f, up = 60f))
        assertFalse(isGoingUp(right = 0f, up = 0f))
    }

    @Test
    fun onlySlidingBackEndsASwipe() {
        assertTrue(swipesUp(right = 60f, up = 60f, wasUp = true))
        assertFalse(swipesUp(right = 0f, up = 30f, wasUp = true))
    }

    @Test
    fun lowKeysNeedMoreOfTheirHeight() {
        assertEquals(64.8f, swipeUpDistance(keyHeight = 162f, density = 3f), 0.01f)
        assertEquals(48f, swipeUpDistance(keyHeight = 90f, density = 3f), 0.01f)
    }

    @Test
    fun clearingTakesOneAndAHalfKeys() = assertEquals(162f, clearDistance(keysWidth = 1080f), 0.01f)
}
