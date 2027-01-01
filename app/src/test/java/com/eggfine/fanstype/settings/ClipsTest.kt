package com.eggfine.fanstype.settings

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ClipsTest {
    private val hour = 60 * 60 * 1000L

    @Test
    fun aTextIsThereOnceAndTheLatestIsFirst() {
        val clips = emptyList<Clip>().adding("a", 1).adding("b", 2).adding("a", 3)
        assertEquals(listOf(Clip("a", 3), Clip("b", 2)), clips)
        assertEquals("a pinned one stays pinned", listOf(Clip("b", 4, isPinned = true), Clip("a", 3)), clips.map { it.copy(isPinned = it.text == "b") }.adding("b", 4))
    }

    @Test
    fun blankAndVeryLongTextsAreNotKept() {
        assertTrue(emptyList<Clip>().adding(" \n", 1).adding("x".repeat(100_000), 2).isEmpty())
    }

    @Test
    fun onlyPinnedOnesOutliveTheDay() {
        val clips = listOf(Clip("new", 20 * hour), Clip("old", 0), Clip("pinned", 0, isPinned = true), Clip("from the future", 90 * hour))
        assertEquals(listOf("new", "pinned"), clips.fresh(25 * hour).map { it.text })
    }

    @Test
    fun pinnedOnesTakeNoRoomFromTheOthers() {
        val clips = (1..50L).fold(listOf(Clip("pinned", 0, isPinned = true))) { all, time -> all.adding("$time", time) }
        assertEquals(31, clips.size)
        assertEquals(listOf("50", "21", "pinned"), listOf(clips.first(), clips[29], clips.last()).map { it.text })
    }

    @Test
    fun theyAreReadAsTheyWereWritten() {
        val clips = listOf(Clip("两行\n\"text\" 👋", 5, isPinned = true), Clip("b", 6))
        assertEquals(clips, clipsOf(clips.toJson()))
        assertEquals(emptyList<Clip>(), clipsOf(null))
        assertEquals(emptyList<Clip>(), clipsOf("[{\"text\":1}"))
    }

    @Test
    fun filtersAreOfferedForALongListWithDifferentThings() {
        val plain = (1..5L).map { Clip("第${it}条", it) }
        assertEquals("nothing to tell apart", emptyList<ClipFilter>(), plain.filters())
        val mixed = plain + Clip("https://example.com", 6) + Clip("验证码 482913", 7)
        assertEquals(listOf(ClipFilter.ALL, ClipFilter.LINKS, ClipFilter.NUMBERS), mixed.filters())
        assertEquals("a short list needs none", emptyList<ClipFilter>(), mixed.takeLast(4).filters())
        assertEquals(listOf("验证码 482913"), mixed.filter(ClipFilter.NUMBERS.matches).map { it.text })
        assertEquals("one that would leave all is of no use", emptyList<ClipFilter>(), plain.map { it.copy(isPinned = true) }.filters())
        assertEquals(listOf(ClipFilter.ALL, ClipFilter.PINNED), (plain + Clip("pinned", 0, isPinned = true)).filters())
    }
}
