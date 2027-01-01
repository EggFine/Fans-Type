package com.eggfine.fanstype.ime

import com.eggfine.fanstype.engine.DirectEngine
import com.eggfine.fanstype.engine.EngineKey
import org.junit.Assert.assertEquals
import org.junit.Test

/** What becomes of the words that a finger slides over. */
class GlidedWordTest {
    private val editor = object : Editor {
        var text = ""
        var after = ""
        var suggestions = emptyList<String>()
        override fun commitText(text: String) { this.text += text }
        override fun setComposingText(text: String) = Unit
        override fun finishComposing() = Unit
        override fun deleteBackward() { text = text.dropLast(1) }
        override fun performEnter() { text += "\n" }
        override fun showCandidates(candidates: List<String>) = Unit
        override fun showSuggestions(suggestions: List<String>) { this.suggestions = suggestions }
        override fun showReadings(readings: List<String>) = Unit
        override fun textBefore(length: Int) = text.takeLast(length)
        override fun textAfter(length: Int) = after.take(length)
        override var hasSelection = false
        override fun capitalsBehind(text: String) = if (text.endsWith(". ")) Capitals.FIRST else Capitals.NONE
        override fun replaceBefore(length: Int, text: String) { this.text = this.text.dropLast(length) + text }
        var corrections = 0
        override fun correctBefore(length: Int, text: String) { replaceBefore(length, text).also { corrections++ } }
    }
    private val controller = InputController(DirectEngine, editor).apply { chinese = false }

    private fun glide(vararg words: String, capitals: Capitals = Capitals.NONE) = controller.glide(words.toList(), capitals)
    private fun type(text: String) = text.forEach { controller.onKey(if (it == ' ') EngineKey.Space else EngineKey.Character(it.toString())) }

    @Test
    fun wordsComeWithTheirSpaces() {
        glide("hello", "hell")
        assertEquals("hello ", editor.text)
        glide("world")
        assertEquals("hello world ", editor.text)
        type("!")
        assertEquals("the sign takes the place of the space", "hello world!", editor.text)
        glide("we")
        type("x")
        glide("are")
        assertEquals("hello world! we x are ", editor.text)
        type(" ")
        assertEquals("the space is there already", "hello world! we x are ", editor.text)
        type(" ")
        assertEquals("hello world! we x are  ", editor.text)
        editor.text = "("
        glide("here")
        assertEquals("(here ", editor.text)
    }

    @Test
    fun whatFollowsIsLeftAlone() {
        editor.text = "say"
        editor.after = " again"
        glide("hello", "hell")
        assertEquals("say hello", editor.text)
        controller.selectCandidate(0)
        assertEquals("say hell", editor.text)
        type(" ")
        assertEquals("say hell ", editor.text)
    }

    @Test
    fun anotherGuessTakesThePlaceOfTheWord() {
        editor.text = "oh"
        glide("hello", "hell", "help")
        assertEquals(listOf("hell", "help"), editor.suggestions)
        controller.selectCandidate(1)
        assertEquals("oh help ", editor.text)
        assertEquals("the others stay", listOf("hello", "hell"), editor.suggestions)
        controller.selectCandidate(0)
        type(",")
        assertEquals("oh hello,", editor.text)
        assertEquals(emptyList<String>(), editor.suggestions)
        glide("hello", "hell")
        editor.text = "elsewhere"
        controller.selectCandidate(0)
        assertEquals("the cursor was moved", "elsewhere", editor.text)
    }

    @Test
    fun backspaceTakesTheWholeWordAwayOnce() {
        editor.text = "oh"
        glide("hello", "hell")
        controller.onKey(EngineKey.Backspace)
        assertEquals("oh", editor.text)
        assertEquals(emptyList<String>(), editor.suggestions)
        controller.onKey(EngineKey.Backspace)
        assertEquals("o", editor.text)
        glide("hello", "hell")
        controller.selectCandidate(0)
        controller.onKey(EngineKey.Backspace)
        assertEquals("o", editor.text)
        glide("hello")
        type("x")
        controller.onKey(EngineKey.Backspace)
        controller.onKey(EngineKey.Backspace)
        assertEquals("only right behind it", "o hello", editor.text)
        glide("hello")
        editor.hasSelection = true
        controller.onKey(EngineKey.Backspace)
        assertEquals("what is selected goes", "o hello hello", editor.text)
    }

    @Test
    fun capitals() {
        glide("hello", "I'm", "iPhone", "hell", capitals = Capitals.FIRST)
        assertEquals("Hello ", editor.text)
        assertEquals(listOf("I'm", "iPhone", "Hell"), editor.suggestions)
        glide("don't", "iPhone", capitals = Capitals.ALL)
        assertEquals("Hello DON'T ", editor.text)
        assertEquals(listOf("IPHONE"), editor.suggestions)
        glide("will", "Will", capitals = Capitals.FIRST)
        assertEquals("the same twice", emptyList<String>(), editor.suggestions)
    }

    @Test
    fun aSentenceBeginsBehindTheSpaceThatComesWithTheWord() {
        editor.text = "Hello."
        glide("how", "hot")
        assertEquals("Hello. How ", editor.text)
        assertEquals(listOf("Hot"), editor.suggestions)
        editor.text = "Hello."
        glide("how", capitals = Capitals.ALL)
        assertEquals("Hello. HOW ", editor.text)
        editor.text = "Hello. "
        glide("how")
        assertEquals("the user has turned Shift off", "Hello. how ", editor.text)
    }

    @Test
    fun keepsApartFromTheWordBehindIt() {
        editor.text = "I "
        editor.after = "am"
        glide("really", "rely")
        assertEquals("I really ", editor.text)
        controller.selectCandidate(0)
        assertEquals("I rely ", editor.text)
        assertEquals("still one word", 1, editor.corrections)
        controller.onKey(EngineKey.Backspace)
        assertEquals("I ", editor.text)
        glide("really")
        type(",")
        assertEquals("the word behind it keeps its space", "I really, ", editor.text)
        for ((after, text) in listOf("2 of" to "has ", "\u00e9t\u00e9" to "has ", ", so" to "has", "\u624b\u673a" to "has")) {
            editor.text = ""
            editor.after = after
            glide("has")
            assertEquals(after, text, editor.text)
        }
        editor.text = "caf\u00e9"
        editor.after = ""
        glide("has")
        assertEquals("caf\u00e9 has ", editor.text)
    }

    @Test
    fun anotherGuessLeavesASelectionAlone() {
        glide("hello", "hell")
        editor.hasSelection = true
        controller.selectCandidate(0)
        assertEquals("hello ", editor.text)
        assertEquals(emptyList<String>(), editor.suggestions)
    }

    @Test
    fun goesApartFromChineseOnlyIfWanted() {
        editor.text = "我用"
        glide("phone")
        assertEquals("我用phone ", editor.text)
        editor.text = "我用"
        editor.after = "手机"
        controller.spacesOut = true
        glide("phone", "phones")
        assertEquals("我用 phone ", editor.text)
        controller.onKey(EngineKey.Backspace)
        assertEquals("我用", editor.text)
    }

    @Test
    fun onlyWhereEnglishIsTyped() {
        controller.chinese = true
        glide("hello")
        controller.chinese = false
        controller.start(bypassEngine = true, isPrivate = true)
        glide("hello")
        controller.start(bypassEngine = false)
        glide()
        assertEquals("", editor.text)
    }

    @Test
    fun aCopiedTextOnOfferDoesNotReplaceTheWord() {
        glide("hello", "hell")
        controller.offer("copied")
        controller.selectCandidate(0)
        assertEquals("hello copied", editor.text)
    }
}
