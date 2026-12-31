package com.eggfine.fanstype.keyboard

import org.junit.Assert.assertEquals
import org.junit.Test

class CandidatePanelTest {
    @Test
    fun rowsAreFilledInOrder() {
        assertEquals(listOf(0..2, 3..3, 4..4), packRows(listOf(2, 2, 2, 5, 3), columns = 6))
    }

    @Test
    fun aFullRowEndsWithoutAnEmptyOne() {
        assertEquals(listOf(0..1, 2..2), packRows(listOf(3, 3, 6), columns = 6))
        assertEquals(emptyList<IntRange>(), packRows(emptyList(), columns = 6))
    }
}
