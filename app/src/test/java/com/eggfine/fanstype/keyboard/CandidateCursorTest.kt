package com.eggfine.fanstype.keyboard

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CandidateCursorTest {
    private val cursor = CandidateCursor()
    private fun isAt(first: Int, marked: Int) = assertEquals(first to marked, cursor.first to cursor.marked)

    @Test
    fun turnsByAsManyAsThereIsRoomFor() {
        cursor.turn(isForward = true, count = 12, shown = 5)
        isAt(5, 5)
        cursor.turn(isForward = true, count = 12, shown = 4)
        isAt(9, 9)
        cursor.turn(isForward = true, count = 12, shown = 3)
        isAt(9, 9) // there are no more
        cursor.turn(isForward = false, count = 12, shown = 3)
        isAt(5, 5)
        cursor.turn(isForward = false, count = 12, shown = 4)
        cursor.turn(isForward = false, count = 12, shown = 5)
        isAt(0, 0)
        assertTrue(cursor.hasTurned)
        cursor.reset()
        assertFalse(cursor.hasTurned)
    }

    @Test
    fun movesFromOneToTheNext() {
        cursor.move(-1, count = 4, shown = 3)
        isAt(0, 0)
        cursor.move(1, count = 4, shown = 3)
        cursor.move(1, count = 4, shown = 3)
        isAt(0, 2)
        cursor.move(1, count = 4, shown = 3)
        isAt(3, 3)
        cursor.move(1, count = 4, shown = 1)
        isAt(3, 3)
        cursor.move(-1, count = 4, shown = 1)
        isAt(0, 2)
    }
}
