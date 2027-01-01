package com.eggfine.fanstype.settings

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class TypedTest {
    @Test
    fun `what comes later is added to its day`() {
        val history = TypedHistory().adding(mapOf(10L to Typed(5, 1, 1000))).adding(mapOf(10L to Typed(1, 0, 500), 11L to Typed(2)))
        assertEquals(mapOf(10L to Typed(6, 1, 1500), 11L to Typed(2)), history.days)
        assertEquals(Typed(8, 1, 1500), history.total)
    }

    @Test
    fun `the last days include those without typing`() {
        val history = TypedHistory(mapOf(1L to Typed(9), 8L to Typed(1), 10L to Typed(2), 11L to Typed(7)))
        assertEquals(listOf(0, 0, 0, 0, 1, 0, 2), history.lastDays(today = 10).map { it.characters }) // tomorrow is not one of them
    }

    @Test
    fun `old days are only kept as a sum`() {
        var history = TypedHistory()
        for (day in 1L..1000L) history = history.adding(mapOf(day to Typed(1, 2, 3)))
        assertEquals((601L..1000L).toSet(), history.days.keys)
        assertEquals(Typed(600, 1200, 1800), history.earlier)
        assertEquals(Typed(1000, 2000, 3000), history.total)
    }

    @Test
    fun `a day in the far future costs no more than one of the others`() {
        val history = TypedHistory((1L..400L).associateWith { Typed(1) }).adding(mapOf(99_999L to Typed(1))).adding(mapOf(400L to Typed(1)))
        assertEquals(400, history.days.size)
        assertEquals(Typed(2), history.days[400L])
        assertEquals(402, history.total.characters)
    }

    @Test
    fun `it is stored as numbers and read again`() {
        val history = TypedHistory(mapOf(20_454L to Typed(120, 4, 61_000), -3L to Typed(1)), earlier = Typed(7, 8, 9))
        assertEquals("- 7 8 9\n20454 120 4 61000\n-3 1 0 0", history.toText())
        assertEquals(history, typedHistoryOf(history.toText()))
        assertEquals(TypedHistory(), typedHistoryOf(null))
        assertEquals(TypedHistory(mapOf(5L to Typed(1, 2, 3))), typedHistoryOf("x\n5 1 2 3\n6 1 2\n7 a 2 3\n"))
    }

    @Test
    fun `the speed is only given when there is enough to tell`() {
        assertEquals(60, Typed(characters = 50, words = 10, millis = 60_000).speed)
        assertNull(Typed(characters = 50, millis = 29_999).speed)
        assertNull(Typed(millis = 90_000).speed)
    }
}
