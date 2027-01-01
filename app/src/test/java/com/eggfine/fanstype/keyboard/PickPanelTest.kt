package com.eggfine.fanstype.keyboard

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PickPanelTest {
    private fun groupsOf(picks: Picks) = picks.groupsOf(File("src/main/assets/${picks.file}").readText())

    @Test
    fun everyTabHasAGroupAndNothingIsThereTwice() {
        for (picks in Picks.entries) {
            val groups = groupsOf(picks)
            assertEquals("$picks", picks.tabs.size, groups.size)
            for (group in groups) {
                val all = group.flatten()
                assertTrue(all.isNotEmpty() && all.none { it.isBlank() || it != it.trim() })
                assertEquals("$picks: ${all.groupBy { it }.filter { it.value.size > 1 }.keys}", all.toSet().size, all.size)
            }
        }
    }

    @Test
    fun theEmojiAreInTheOrderOfTheTabs() {
        val groups = groupsOf(Picks.EMOJI)
        assertEquals(listOf("😀", "👋", "🐵", "🍇", "🌍", "🎃", "👓", "🏧", "🏁"), groups.map { it.first().first() })
        val all = groups.flatten().flatten()
        assertEquals("none is there twice", all.size, all.toSet().size)
    }

    @Test
    fun onlyPeopleHaveColoursOfSkin() {
        val groups = groupsOf(Picks.EMOJI)
        assertEquals(listOf("👋", "👋🏻", "👋🏼", "👋🏽", "👋🏾", "👋🏿"), groups[1].first())
        assertTrue(groups.filterIndexed { index, _ -> index != 1 }.flatten().all { it.size == 1 })
    }

    @Test
    fun theOtherGroupsAreInTheOrderOfTheTabs() {
        assertEquals(listOf("，", ",", "+", "°", "①", "←", "★", "α", "а", "あ", "ā", "ㄅ", "─", "丶"), groupsOf(Picks.SIGNS).map { it.first().single() })
        val faces = groupsOf(Picks.KAOMOJI)
        assertTrue("many to choose from", faces.sumOf { it.size } >= 80)
        assertEquals("a face may have spaces", "( ´ ▽ ` )ﾉ", faces[0].flatten().find { "´ ▽" in it })
    }

    @Test
    fun theCursorGoesBetweenTheSignsOfAPair() {
        val pairs = groupsOf(Picks.SIGNS).flatten().flatten().filter(::isPair)
        assertTrue(pairs.containsAll(listOf("“”", "（）", "《》", "()", "\"\"")))
        for (text in listOf("……", "——", "，", "(", "“” ‘", "")) assertFalse(text, isPair(text))
    }
}
