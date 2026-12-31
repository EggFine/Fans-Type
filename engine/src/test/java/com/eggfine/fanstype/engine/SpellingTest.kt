package com.eggfine.fanstype.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SpellingTest {
    private val sounds = ("zh ch sh ai ei ao ou an en ang eng ong ia ie iao iu ian in iang ing iong ua uo uai ui uan un uang ue").split(' ')
    private val double = Spelling.entries - Spelling.FULL

    @Test
    fun everySoundHasOneKeyInDoublePinyin() {
        for (scheme in double) {
            val shown = scheme.sounds.values.flatten() - "ü"
            assertEquals(scheme.name, sounds.sorted(), shown.sorted())
        }
    }

    @Test
    fun aKeyHasRoomForItsSounds() {
        for (scheme in double) assertTrue(scheme.name, scheme.sounds.all { (key, sounds) -> key.length == 1 && sounds.size in 1..2 })
    }

    @Test
    fun fullPinyinShowsNothing() = assertTrue(Spelling.FULL.sounds.isEmpty() && !Spelling.FULL.needsSemicolon)
}
