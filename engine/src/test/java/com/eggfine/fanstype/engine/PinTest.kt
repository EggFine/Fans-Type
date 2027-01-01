package com.eggfine.fanstype.engine

import org.junit.Assert.assertEquals
import org.junit.Test

class PinTest {
    @Test
    fun bothPartsEndWithAZeroByte() {
        assertEquals("shi shi\u0000史诗\u0000fa\u0000髮\u0000", pinBytes(listOf(Pin("shi shi", "史诗"), Pin("fa", "髮"))).decodeToString())
        assertEquals(0, pinBytes(emptyList()).size)
    }
}
