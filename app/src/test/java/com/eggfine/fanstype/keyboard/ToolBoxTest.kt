package com.eggfine.fanstype.keyboard

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ToolBoxTest {
    @Test
    fun rowsThatFitAreAllThere() {
        assertEquals(80, heightOfRow(room = 240, rows = 3, least = 70))
        assertEquals("not too far apart", 105, heightOfRow(room = 900, rows = 3, least = 70))
    }

    @Test
    fun otherwiseTheLastOneIsCutInTheMiddle() {
        for (room in 180..340) {
            val visible = room / heightOfRow(room, rows = 5, least = 70).toFloat()
            assertTrue("$room shows $visible", visible % 1 in 0.25f..0.55f)
        }
    }

    @Test
    fun neverLowerThanWhatIsOnThem() {
        for (room in 1..400) assertTrue(heightOfRow(room, rows = 5, least = 70) >= 70)
    }
}
