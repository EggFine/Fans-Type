package com.eggfine.fanstype.settings

import com.eggfine.fanstype.engine.Pin
import org.junit.Assert.assertEquals
import org.junit.Test

class PinsTest {
    private val epic = Pin("shi shi", "史诗")
    private val hair = Pin("fa", "髮")

    @Test
    fun pinsComeBackAsTheyWereStored() {
        val pins = listOf(epic, hair, Pin("hello", "hello"))
        assertEquals(pins, pinsOf(pins.toJson()))
        assertEquals("nothing stored yet", emptyList<Pin>(), pinsOf(null))
        assertEquals("not readable", emptyList<Pin>(), pinsOf("{"))
    }

    @Test
    fun whatCannotBeTypedIsLeftOut() {
        val json = """[1,null,{"text":"a"},{"pinyin":"a"},{"pinyin":" ","text":"a"},{"pinyin":"a1","text":"a"},{"pinyin":"a","text":"b\u0000c"},{"pinyin":"fa","text":"髮"}]"""
        assertEquals(listOf(hair), pinsOf(json))
    }

    @Test
    fun theLatestPinComesFirstUntilItIsUndone() {
        assertEquals(listOf(hair, epic), listOf(epic).toggling(hair))
        assertEquals(listOf(epic), listOf(hair, epic).toggling(hair))
    }
}
