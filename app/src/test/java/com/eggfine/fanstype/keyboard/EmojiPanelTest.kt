package com.eggfine.fanstype.keyboard

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class EmojiPanelTest {
    private val groups = emojiGroups(File("src/main/assets/emoji.txt").readText())

    @Test
    fun theListHasEveryGroupInOrder() {
        assertEquals(listOf("😀", "👋", "🐵", "🍇", "🌍", "🎃", "👓", "🏧", "🏁"), groups.map { it.first().first() })
        val all = groups.flatten().flatten()
        assertEquals("none is there twice", all.size, all.toSet().size)
        assertTrue(all.none { it.isBlank() })
    }

    @Test
    fun onlyPeopleHaveColoursOfSkin() {
        assertEquals(listOf("👋", "👋🏻", "👋🏼", "👋🏽", "👋🏾", "👋🏿"), groups[1].first())
        assertTrue(groups.filterIndexed { index, _ -> index != 1 }.flatten().all { it.size == 1 })
    }
}
