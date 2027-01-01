package com.eggfine.fanstype.ime

import com.eggfine.fanstype.engine.DirectEngine
import com.eggfine.fanstype.engine.EngineKey
import com.eggfine.fanstype.engine.EngineOutput
import com.eggfine.fanstype.engine.InputEngine
import com.eggfine.fanstype.engine.NextWords
import com.eggfine.fanstype.engine.Pin
import java.time.LocalDateTime
import org.junit.Assert.assertEquals
import org.junit.Test

class InputControllerTest {
    private class FakeEditor : Editor {
        var text = ""
        var composing = ""
        var enters = 0
        var candidates = emptyList<String>()
        var readings = emptyList<String>()
        override fun commitText(text: String) { this.text += text; composing = "" }
        override fun setComposingText(text: String) { composing = text }
        override fun finishComposing() { text += composing; composing = "" }
        override fun showCandidates(candidates: List<String>) { this.candidates = candidates }
        var suggestions = emptyList<String>()
        override fun showSuggestions(suggestions: List<String>) { this.suggestions = suggestions }
        override fun replaceBefore(length: Int, text: String) { this.text = this.text.dropLast(length) + text }
        override fun correctBefore(length: Int, text: String) = replaceBefore(length, text)
        override fun textBefore(length: Int) = (text + composing).takeLast(length)
        var after = ""
        override fun textAfter(length: Int) = after.take(length)
        override var hasSelection = false
        override fun showReadings(readings: List<String>) { this.readings = readings }
        override fun deleteBackward() { text = text.dropLast(1) }
        override fun performEnter() { enters++ }
    }

    /** Behaves like a Pinyin engine: letters are composed, and Space turns them into the candidate. */
    private class FakePinyin : InputEngine {
        var typed = ""
        override var composesText = true
        override fun endsWord(key: EngineKey) = key == EngineKey.Space || key is EngineKey.Symbol || key == EngineKey.Character(",") ||
            !composesText && (key == EngineKey.Enter || key == EngineKey.Separator)
        var learns = true
        var learned = 1
        private var isTraditional = false
        private val words get() = if (isTraditional) listOf("妳", "尼") else listOf("你", "尼")
        override fun process(key: EngineKey): EngineOutput {
            when (key) {
                is EngineKey.Character -> {
                    if (key.text == ",") return EngineOutput(handled = false, commit = take())
                    typed += key.text
                }
                is EngineKey.Symbol -> return EngineOutput(handled = false, commit = take())
                is EngineKey.Letters -> typed += key.letters.first().lowercase()
                EngineKey.Separator -> typed += "'"
                EngineKey.Backspace -> if (typed.isEmpty()) return EngineOutput(false) else typed = typed.dropLast(1)
                EngineKey.Space -> return if (typed.isEmpty()) EngineOutput(false) else selectCandidate(0)
                EngineKey.Enter -> {
                    if (typed.isEmpty()) return EngineOutput(false)
                    return EngineOutput(handled = true, commit = typed).also { typed = "" }
                }
            }
            return EngineOutput(
                handled = true, composition = typed, candidates = if (typed.isEmpty()) emptyList() else words,
                readings = if (key is EngineKey.Letters) listOf("m", "n", "o") else emptyList(),
            )
        }

        override fun pickReading(index: Int): EngineOutput {
            typed = typed.dropLast(1) + "mno"[index]
            return EngineOutput(handled = true, composition = typed, candidates = listOf("你", "尼"))
        }

        override fun selectCandidate(index: Int) = EngineOutput(handled = true, commit = take(index))
        override fun isLearned(index: Int) = typed.isNotEmpty() && index == learned
        override fun forget(index: Int): EngineOutput {
            learned = -1
            return EngineOutput(handled = true, composition = typed, candidates = listOf("你", "尼"))
        }
        var pins = emptyList<Pin>()
        override fun pinAt(index: Int) = Pin(typed, words[index])
        override fun setPins(pins: List<Pin>): EngineOutput {
            this.pins = pins
            val first = pins.filter { it.pinyin == typed }.map { it.text }
            return EngineOutput(handled = true, composition = typed, candidates = if (typed.isEmpty()) emptyList() else (first + words).distinct())
        }
        override fun candidates(from: Int, count: Int) = listOf("你", "尼").drop(from)
        override fun reset() { typed = "" }
        override fun setPrivate(isPrivate: Boolean) { learns = !isPrivate }
        override fun setTraditional(isTraditional: Boolean): EngineOutput {
            this.isTraditional = isTraditional
            return EngineOutput(handled = true, composition = typed, candidates = if (typed.isEmpty()) emptyList() else words)
        }
        private fun take(index: Int = 0) = if (typed.isEmpty()) "" else "你尼"[index].toString().also { typed = "" }
    }

    /** Nine keys with many candidates, of which some are learned. Shows the keys as they are. */
    private class FakeNineKeys(private var chinese: List<String> = List(60) { "字$it" }) : InputEngine {
        var typed = ""
        var selected = -1
        var forgotten = -1
        private fun output() = EngineOutput(
            handled = true, composition = typed.lowercase(), candidates = if (typed.isEmpty()) emptyList() else chinese.take(InputEngine.FIRST_CANDIDATES),
            nineKeys = typed, isPinyin = false,
        )
        override fun process(key: EngineKey): EngineOutput {
            when (key) {
                is EngineKey.Letters -> typed += key.letters.first()
                EngineKey.Backspace -> typed = typed.dropLast(1)
                EngineKey.Space -> return selectCandidate(0)
                else -> return EngineOutput(handled = false, commit = if (typed.isEmpty()) "" else chinese[0]).also { typed = "" }
            }
            return output()
        }
        override fun selectCandidate(index: Int): EngineOutput {
            selected = index
            typed = ""
            return EngineOutput(handled = true, commit = chinese[index])
        }
        override fun pickReading(index: Int) = output().copy(nineKeys = "")
        override fun isLearned(index: Int) = index % 2 == 1
        override fun forget(index: Int): EngineOutput {
            forgotten = index
            chinese = chinese - chinese[index]
            return output()
        }
        override fun pinAt(index: Int) = Pin(typed, chinese[index])
        override fun setPins(pins: List<Pin>): EngineOutput {
            chinese = (pins.map { it.text } + chinese).distinct()
            return output()
        }
        override fun candidates(from: Int, count: Int) = chinese.drop(from).take(count)
        override fun reset() { typed = "" }
        override fun setPrivate(isPrivate: Boolean) = Unit
        override fun setTraditional(isTraditional: Boolean) = output()
    }

    private val hello = NineKeyEnglish("gekko 70\nhello 120\n".toByteArray())

    private fun InputController.typeHello() = listOf("GHI", "DEF", "JKL", "JKL", "MNO").forEach { onKey(EngineKey.Letters(it)) }

    private val editor = FakeEditor()

    private fun InputController.type(text: String) = text.forEach { onKey(EngineKey.Character(it.toString())) }

    @Test
    fun withoutAnEngineKeysAreTypedAsTheyAre() {
        val controller = InputController(DirectEngine, editor)
        controller.type("hix")
        controller.onKey(EngineKey.Backspace)
        controller.onKey(EngineKey.Space)
        controller.onKey(EngineKey.Enter)
        assertEquals("hi ", editor.text)
        assertEquals(1, editor.enters)
    }

    @Test
    fun lettersAreComposedUntilACandidateIsChosen() {
        val controller = InputController(FakePinyin(), editor)
        controller.type("ni")
        assertEquals("ni", editor.composing)
        assertEquals("", editor.text)
        controller.onKey(EngineKey.Space)
        assertEquals("", editor.composing)
        assertEquals("你", editor.text)
    }

    @Test
    fun theSwitchToEnglishKeepsLettersButNoStrokes() {
        val engine = FakePinyin()
        val controller = InputController(engine, editor)
        controller.type("ni")
        controller.chinese = false
        assertEquals("ni", editor.text)
        controller.chinese = true
        engine.composesText = false
        controller.type("hs")
        controller.chinese = false
        assertEquals("ni", editor.text + editor.composing)
        assertEquals("", engine.typed)
    }

    @Test
    fun strokesAreNeverLeftInTheField() {
        val engine = FakePinyin().apply { composesText = false }
        val controller = InputController(engine, editor)
        controller.type("hs")
        controller.finish()
        assertEquals("another panel, for example", "", editor.text + editor.composing)
        controller.type("hs")
        controller.start(bypassEngine = false)
        assertEquals("another field is not touched", "hs", editor.text + editor.composing)
        assertEquals("", engine.typed)
    }

    @Test
    fun aKeyThatEndsTheWordTakesTheMarkedCandidate() {
        val engine = FakePinyin()
        val controller = InputController(engine, editor)
        controller.type("n")
        controller.onKey(EngineKey.Character("i"), marked = 1)
        assertEquals("this one does not", "ni", editor.composing)
        controller.onKey(EngineKey.Character(","), marked = 1)
        assertEquals("尼,", editor.text)
        controller.type("ni")
        controller.onKey(EngineKey.Symbol("N"), marked = 1)
        assertEquals("尼,尼N", editor.text)
        controller.type("ni")
        controller.onKey(EngineKey.Enter, marked = 1)
        assertEquals("the letters themselves", "尼,尼Nni", editor.text)
        engine.composesText = false
        controller.type("hs")
        controller.onKey(EngineKey.Enter, marked = 1)
        assertEquals("尼,尼Nni尼", editor.text)
        assertEquals("the app does not get it as well", 0, editor.enters)
        controller.onKey(EngineKey.Character(","), marked = 1)
        assertEquals("nothing is marked any more", "尼,尼Nni尼,", editor.text)
        controller.type("hs")
        controller.onKey(EngineKey.Separator, marked = 1)
        assertEquals("the quotation mark is typed as well", "尼,尼Nni尼,尼'", editor.text + editor.composing)
    }

    @Test
    fun aReadingIsPickedForNineKeys() {
        val controller = InputController(FakePinyin(), editor)
        controller.pickReading(1)
        controller.onKey(EngineKey.Letters("MNO"))
        assertEquals(listOf("m", "n", "o"), editor.readings)
        controller.pickReading(1)
        assertEquals("n", editor.composing)
        assertEquals("nothing left to pick", emptyList<String>(), editor.readings)
        controller.onKey(EngineKey.Letters("MNO"))
        controller.clear()
        assertEquals("", editor.text + editor.composing)
        assertEquals(emptyList<String>(), editor.readings + editor.candidates)
    }

    @Test
    fun nineKeysTypeNothingWithoutAnEngine() {
        val controller = InputController(DirectEngine, editor)
        controller.onKey(EngineKey.Letters("MNO"))
        controller.onKey(EngineKey.Separator)
        assertEquals("", editor.text)
    }

    @Test
    fun deletingTheLastComposedLetterClearsItFromTheField() {
        val controller = InputController(FakePinyin(), editor)
        controller.type("n")
        controller.onKey(EngineKey.Backspace)
        assertEquals("", editor.composing)
        controller.type("x")
        controller.onKey(EngineKey.Space)
        controller.onKey(EngineKey.Backspace)
        assertEquals("", editor.text)
    }

    @Test
    fun aKeyThatEndsTheWordIsStillTyped() {
        val controller = InputController(FakePinyin(), editor)
        controller.type("ni,")
        assertEquals("你,", editor.text)
    }

    @Test
    fun aHeldKeyFinishesTheWordAndTypesItsSymbol() {
        val controller = InputController(FakePinyin(), editor)
        controller.type("ni")
        controller.onKey(EngineKey.Symbol("、"))
        controller.onKey(EngineKey.Symbol("1"))
        assertEquals("你、1", editor.text)
        assertEquals("", editor.composing)
        controller.chinese = false
        controller.onKey(EngineKey.Symbol("@"))
        assertEquals("你、1@", editor.text)
    }

    @Test
    fun enterTypesTheLettersAndOnlyThenActsOnTheField() {
        val controller = InputController(FakePinyin(), editor)
        controller.type("ni")
        controller.onKey(EngineKey.Enter)
        assertEquals("ni", editor.text)
        assertEquals(0, editor.enters)
        controller.onKey(EngineKey.Enter)
        assertEquals(1, editor.enters)
    }

    @Test
    fun aChosenCandidateIsTypedAndTheOthersDisappear() {
        val controller = InputController(FakePinyin(), editor)
        controller.type("ni")
        assertEquals(listOf("你", "尼"), editor.candidates)
        controller.selectCandidate(1)
        assertEquals("尼", editor.text)
        assertEquals(emptyList<String>(), editor.candidates)
        controller.selectCandidate(0) // a second tap while the row is being emptied
        assertEquals("尼", editor.text)
    }

    @Test
    fun aWordComesFirstAsSoonAsItIsPinned() {
        val controller = InputController(FakePinyin(), editor)
        assertEquals("nothing is offered yet", null, controller.pinAt(1))
        controller.type("ni")
        val pin = controller.pinAt(1)!!
        assertEquals(Pin("ni", "尼"), pin)
        controller.pins = listOf(pin)
        assertEquals(listOf("尼", "你"), editor.candidates)
        assertEquals("the word goes on", "ni", editor.composing)
        controller.pins = emptyList()
        assertEquals(listOf("你", "尼"), editor.candidates)
        controller.finish()
        controller.pins = listOf(pin)
        assertEquals("nothing is shown for it", emptyList<String>(), editor.candidates)
    }

    @Test
    fun anotherEngineGetsThePinsAsWell() {
        val controller = InputController(DirectEngine, editor)
        controller.pins = listOf(Pin("ni", "尼"))
        val engine = FakePinyin()
        controller.engine = engine
        assertEquals(listOf(Pin("ni", "尼")), engine.pins)
    }

    @Test
    fun inAPrivateFieldNoWordIsPinnedButOneCanBeLetGo() {
        val controller = InputController(FakePinyin(), editor)
        controller.pins = listOf(Pin("ni", "尼"))
        controller.start(bypassEngine = false, isPrivate = true)
        controller.type("ni")
        assertEquals(null, controller.pinAt(0))
        assertEquals(Pin("ni", "尼"), controller.pinAt(1))
    }

    @Test
    fun onlyALearnedWordCanBeForgottenAndTheWordGoesOn() {
        val engine = FakePinyin()
        val controller = InputController(engine, editor)
        assertEquals("nothing is offered yet", false, controller.isLearned(1))
        controller.type("ni")
        controller.forgetCandidate(0)
        assertEquals(1, engine.learned)
        assertEquals(true, controller.isLearned(1))
        controller.forgetCandidate(1)
        assertEquals(false, controller.isLearned(1))
        assertEquals("ni", editor.composing)
        controller.selectCandidate(0)
        assertEquals("你", editor.text)
    }

    @Test
    fun switchingToEnglishKeepsTheLettersAndSkipsTheEngine() {
        val engine = FakePinyin()
        val controller = InputController(engine, editor)
        controller.type("ni")
        controller.chinese = false
        controller.type("x ")
        assertEquals("nix ", editor.text)
        assertEquals("", engine.typed)
        controller.chinese = true
        controller.type("ni")
        assertEquals("ni", editor.composing)
    }

    @Test
    fun aMovedCursorLeavesTheLettersInTheField() {
        val controller = InputController(FakePinyin(), editor)
        controller.type("ni")
        controller.finish()
        assertEquals("ni", editor.text)
        assertEquals(emptyList<String>(), editor.candidates)
    }

    @Test
    fun anEngineThatStartsLaterKnowsThatTheFieldIsPrivate() {
        val controller = InputController(DirectEngine, editor)
        controller.start(bypassEngine = false, isPrivate = true)
        val engine = FakePinyin()
        controller.engine = engine
        assertEquals(false, engine.learns)
        controller.start(bypassEngine = false)
        assertEquals(true, engine.learns)
    }

    @Test
    fun traditionalCharactersComeAtOnceAndStay() {
        val controller = InputController(FakePinyin(), editor)
        controller.traditional = true
        assertEquals("nothing is typed yet", "", editor.composing + editor.candidates.joinToString(""))
        controller.traditional = false
        controller.type("ni")
        controller.traditional = true
        assertEquals("ni", editor.composing)
        assertEquals(listOf("妳", "尼"), editor.candidates)
        controller.engine = FakePinyin() // it starts again after some changes in the settings
        controller.type("ni")
        assertEquals(listOf("妳", "尼"), editor.candidates)
        controller.traditional = false
        assertEquals(listOf("你", "尼"), editor.candidates)
    }

    @Test
    fun passwordsNeverReachTheEngine() {
        val engine = FakePinyin()
        val controller = InputController(engine, editor)
        controller.start(bypassEngine = true)
        controller.type("ni")
        assertEquals("ni", editor.text)
        assertEquals("", engine.typed)
    }

    @Test
    fun aSpaceGoesBetweenChineseAndLetters() {
        val controller = InputController(FakePinyin(), editor)
        fun type(letters: String, last: EngineKey) = controller.type(letters).also { controller.onKey(last) }
        type("ni", EngineKey.Space)
        type("ok", EngineKey.Enter)
        assertEquals("not unless the user wants it", "你ok", editor.text)
        controller.spacesOut = true
        type("ni", EngineKey.Space)
        controller.onKey(EngineKey.Symbol("3"))
        controller.onKey(EngineKey.Symbol("0"))
        controller.type("ni")
        controller.selectCandidate(0)
        assertEquals("你ok 你 30 你", editor.text)
        controller.onKey(EngineKey.Symbol("，"))
        controller.chinese = false
        controller.type("hi")
        assertEquals("你ok 你 30 你，hi", editor.text)
        controller.onKey(EngineKey.Space)
        controller.chinese = true
        type("ni", EngineKey.Space)
        assertEquals("there is one already", "你ok 你 30 你，hi 你", editor.text)
    }

    @Test
    fun aSpaceThatWasDeletedStaysAway() {
        val controller = InputController(FakePinyin(), editor)
        controller.spacesOut = true
        editor.text = "你 "
        controller.onKey(EngineKey.Backspace)
        controller.onKey(EngineKey.Symbol("A"))
        assertEquals("你A", editor.text)
        controller.onKey(EngineKey.Backspace)
        controller.onKey(EngineKey.Symbol("B"))
        assertEquals("only right after that", "你 B", editor.text)
        controller.onKey(EngineKey.Backspace)
        assertEquals("it goes with the last letter", "你", editor.text)
        editor.text = "我 C"
        controller.onKey(EngineKey.Backspace)
        assertEquals("the user's own space stays", "我 ", editor.text)
        editor.text = "𠮷"
        controller.onKey(EngineKey.Symbol("1"))
        assertEquals("a rare character counts as well", "𠮷 1", editor.text)
        controller.start(bypassEngine = true)
        editor.text = "你"
        controller.onKey(EngineKey.Symbol("a"))
        assertEquals("not in an address or a password", "你a", editor.text)
    }

    @Test
    fun aMistakeInEnglishLeavesNoSpaceBehind() {
        val controller = suggesting()
        controller.spacesOut = true
        editor.text = "我"
        controller.chinese = false
        controller.type("hel")
        assertEquals("我 hel", editor.text)
        repeat(3) { controller.onKey(EngineKey.Backspace) }
        assertEquals("我", editor.text)
        controller.type("h")
        editor.hasSelection = true
        controller.onKey(EngineKey.Backspace)
        assertEquals("what is selected goes, and nothing else", "我 ", editor.text)
        editor.hasSelection = false
        controller.finish()
        editor.text = ""
        editor.after = "你"
        controller.type("hel")
        controller.selectCandidate(0)
        assertEquals("in front of Chinese as well", "help ", editor.text)
    }

    @Test
    fun aWordIsNotCompletedInsideAnother() {
        val controller = suggesting()
        controller.chinese = false
        controller.type("he")
        editor.text = "the"
        controller.selectCandidate(0)
        assertEquals("the", editor.text)
    }

    @Test
    fun aNewFieldStartsEmpty() {
        val controller = InputController(FakePinyin(), editor)
        controller.type("n")
        controller.start(bypassEngine = false)
        controller.type("i")
        assertEquals("i", editor.composing)
    }

    private fun suggesting(vararg lines: String) = InputController(FakePinyin(), editor).apply {
        suggester = Suggester(NextWords(lines.joinToString("\n", postfix = "\n").encodeToByteArray()), English("hello 120\nhelp 130\nHelsinki 80\n".encodeToByteArray())) { LocalDateTime.of(2026, 12, 31, 9, 5) }
    }

    @Test
    fun offersWhatMayFollowAndGoesOnFromThere() {
        val controller = suggesting("你\t们\t好", "你们\t好", "好\t的")
        controller.type("ni")
        assertEquals(emptyList<String>(), editor.suggestions)
        controller.onKey(EngineKey.Space)
        assertEquals(listOf("们", "好"), editor.suggestions)
        controller.selectCandidate(0)
        assertEquals("你们", editor.text)
        assertEquals(listOf("好"), editor.suggestions)
        controller.selectCandidate(0)
        controller.selectCandidate(7) // there is none
        assertEquals("你们好", editor.text)
    }

    @Test
    fun suggestionsGoAwayWithTheNextKey() {
        val controller = suggesting("你\t好")
        for (key in listOf(EngineKey.Character("n"), EngineKey.Space, EngineKey.Backspace, EngineKey.Enter, EngineKey.Symbol("1"))) {
            controller.type("n")
            controller.selectCandidate(0)
            assertEquals(listOf("好"), editor.suggestions)
            controller.onKey(key)
            assertEquals("$key", emptyList<String>(), editor.suggestions)
            controller.finish()
        }
    }

    @Test
    fun offersNothingInEnglishOrWhenTurnedOff() {
        val controller = suggesting("你\t好")
        controller.chinese = false
        controller.onKey(EngineKey.Symbol("你"))
        assertEquals(emptyList<String>(), editor.suggestions)
        controller.chinese = true
        controller.onKey(EngineKey.Symbol("你"))
        assertEquals(listOf("好"), editor.suggestions)
        controller.suggester = null
        assertEquals(emptyList<String>(), editor.suggestions)
        controller.onKey(EngineKey.Symbol("你"))
        assertEquals(emptyList<String>(), editor.suggestions)
    }

    @Test
    fun offersTheResultOfASumButNotInAPassword() {
        val controller = suggesting()
        editor.text = "12*3"
        controller.onKey(EngineKey.Symbol("="))
        controller.selectCandidate(0)
        assertEquals("12*3=36", editor.text)
        controller.start(bypassEngine = true, isPrivate = true)
        controller.onKey(EngineKey.Symbol("="))
        assertEquals(emptyList<String>(), editor.suggestions)
    }

    @Test
    fun offersNoSimplifiedWordsBehindTraditionalOnes() {
        val controller = suggesting("今天\t气", "你\t好")
        controller.traditional = true
        controller.onKey(EngineKey.Symbol("你"))
        assertEquals(emptyList<String>(), editor.suggestions)
        controller.onKey(EngineKey.Symbol("現在"))
        assertEquals(listOf("09:05", "9點05分"), editor.suggestions)
        editor.text = "20000"
        controller.onKey(EngineKey.Symbol("="))
        assertEquals(listOf("貳萬元整", "二萬"), editor.suggestions)
        controller.traditional = false
        assertEquals("they were for the other characters", emptyList<String>(), editor.suggestions)
        controller.onKey(EngineKey.Symbol("今天"))
        assertEquals("气", editor.suggestions.first())
    }

    @Test
    fun offersACopiedTextOnlyWhileNothingIsComposed() {
        val controller = suggesting()
        controller.offer("copied")
        assertEquals(listOf("copied"), editor.suggestions)
        controller.type("n")
        assertEquals(emptyList<String>(), editor.suggestions)
        controller.offer("copied")
        assertEquals(emptyList<String>(), editor.suggestions)
        controller.clear()
        controller.offer("copied")
        controller.selectCandidate(0)
        assertEquals("copied", editor.text)
    }

    @Test
    fun completesAnEnglishWord() {
        val controller = suggesting()
        controller.chinese = false
        controller.type("He")
        assertEquals(listOf("Help", "Hello", "Helsinki"), editor.suggestions)
        controller.type("lx")
        assertEquals("a mistake", listOf("Help"), editor.suggestions)
        controller.onKey(EngineKey.Backspace)
        controller.selectCandidate(1)
        assertEquals("Hello ", editor.text)
        controller.type(",")
        controller.onKey(EngineKey.Space)
        controller.type("hel")
        assertEquals("Hello, hel", editor.text)
        controller.onKey(EngineKey.Space)
        assertEquals(emptyList<String>(), editor.suggestions)
        controller.type(".")
        assertEquals("only its own space goes away", "Hello, hel .", editor.text)
    }

    @Test
    fun completesTheWordInFrontOfTheCursorOnly() {
        val controller = suggesting()
        controller.chinese = false
        editor.text = "say hel"
        controller.type("p")
        assertEquals(emptyList<String>(), editor.suggestions)
        controller.onKey(EngineKey.Backspace)
        assertEquals(listOf("help", "hello", "Helsinki"), editor.suggestions)
        editor.text = "elsewhere"
        controller.selectCandidate(0)
        assertEquals("the cursor was moved", "elsewhere", editor.text)
        controller.start(bypassEngine = true)
        controller.type("hel")
        assertEquals("an address is no English", emptyList<String>(), editor.suggestions)
    }

    @Test
    fun followsACursorThatWasMovedByATap() {
        val controller = suggesting()
        controller.chinese = false
        controller.type("wor")
        editor.text = "say he"
        controller.type("l")
        assertEquals(listOf("help", "hello", "Helsinki"), editor.suggestions)
        controller.selectCandidate(1)
        assertEquals("say hello ", editor.text)
        editor.text = "foo "
        controller.type(",")
        assertEquals("another space stays", "foo ,", editor.text)
    }

    @Test
    fun leavesWhatFollowsTheWordAlone() {
        val controller = suggesting()
        controller.chinese = false
        editor.after = "o"
        controller.type("hel")
        assertEquals("in the middle of a word", emptyList<String>(), editor.suggestions)
        controller.finish()
        editor.text = ""
        editor.after = " world"
        controller.type("hel")
        controller.selectCandidate(0)
        assertEquals("there is a space already", "help", editor.text)
    }

    @Test
    fun signsFromHeldKeysCountAsWellInEnglish() {
        val controller = suggesting()
        controller.chinese = false
        controller.type("hel")
        controller.selectCandidate(0)
        controller.onKey(EngineKey.Symbol("?"))
        assertEquals("help?", editor.text)
        controller.onKey(EngineKey.Space)
        controller.type("he")
        controller.onKey(EngineKey.Symbol("l"))
        assertEquals(listOf("help", "hello", "Helsinki"), editor.suggestions)
    }

    @Test
    fun whatWasTypedBeforeCountsForTheNextWord() {
        val controller = suggesting("你\t好", "你你\t们")
        repeat(2) {
            controller.type("n")
            controller.onKey(EngineKey.Space)
        }
        assertEquals(listOf("们", "好"), editor.suggestions)
        controller.chinese = false
        assertEquals("they were for Chinese", emptyList<String>(), editor.suggestions)
    }

    @Test
    fun anEnglishWordOnNineKeysIsTypedAndNotLearned() {
        val engine = FakeNineKeys()
        val controller = InputController(engine, editor).apply { english = hello }
        controller.typeHello()
        assertEquals(listOf("字0", "hello", "gekko", "字1"), editor.candidates.take(4))
        controller.selectCandidate(1)
        assertEquals("hello", editor.text)
        assertEquals("", editor.composing + engine.typed)
        assertEquals("the engine did not choose anything", -1, engine.selected)
        assertEquals(emptyList<String>(), editor.candidates + editor.readings)
        assertEquals(false, controller.composing)
    }

    @Test
    fun theOthersKeepTheirPlaceInTheEngine() {
        val engine = FakeNineKeys()
        val controller = InputController(engine, editor).apply { english = hello }
        for (index in listOf(0, 3, 20, 25)) {
            controller.typeHello()
            val shown = editor.candidates[index]
            editor.text = ""
            controller.selectCandidate(index)
            assertEquals(shown, editor.text)
            assertEquals(if (index == 0) 0 else index - 2, engine.selected)
        }
        controller.typeHello()
        controller.onKey(EngineKey.Space)
        assertEquals("字23字0", editor.text)
    }

    @Test
    fun moreCandidatesGoOnWhereTheFirstOnesEnd() {
        val controller = InputController(FakeNineKeys(), editor).apply { english = hello }
        controller.typeHello()
        val all = editor.candidates.toMutableList()
        while (true) all += controller.moreCandidates(all.size, 24).ifEmpty { break }
        assertEquals(List(60) { "字$it" }, all - listOf("hello", "gekko"))
        assertEquals(62, all.size)
        controller.selectCandidate(all.indexOf("字57"))
        assertEquals("字57", editor.text)
    }

    @Test
    fun forgettingFindsTheRightWordBehindAnEnglishOne() {
        val engine = FakeNineKeys()
        val controller = InputController(engine, editor).apply { english = hello }
        controller.typeHello()
        assertEquals(listOf(false, false, false, true, false, true), (0..5).map(controller::isLearned))
        controller.forgetCandidate(1)
        assertEquals("nothing is known about an English word", -1, engine.forgotten)
        controller.forgetCandidate(3)
        assertEquals(1, engine.forgotten)
        assertEquals(listOf("字0", "hello", "gekko", "字2"), editor.candidates.take(4))
    }

    @Test
    fun pinningFindsTheRightWordBehindAnEnglishOne() {
        val controller = InputController(FakeNineKeys(), editor).apply { english = hello }
        controller.typeHello()
        assertEquals("an English word stays where it is", null, controller.pinAt(1))
        val pin = controller.pinAt(4)!!
        assertEquals(editor.candidates[4], pin.text)
        controller.pins = listOf(pin)
        assertEquals(listOf("字2", "hello", "gekko", "字0", "字1", "字3"), editor.candidates.take(6))
        controller.selectCandidate(0)
        assertEquals("字2", editor.text)
    }

    @Test
    fun withoutChineseTheSpaceBarAndSignsTakeTheEnglishWord() {
        val controller = InputController(FakeNineKeys(emptyList()), editor).apply { english = hello }
        controller.typeHello()
        assertEquals(listOf("hello", "gekko"), editor.candidates)
        controller.onKey(EngineKey.Space)
        assertEquals("hello", editor.text)
        controller.typeHello()
        controller.onKey(EngineKey.Symbol("！"))
        assertEquals("hellohello！", editor.text)
    }

    @Test
    fun aReadingTakesTheEnglishWordsAway() {
        val controller = InputController(FakeNineKeys(), editor).apply { english = hello }
        controller.typeHello()
        controller.pickReading(0)
        assertEquals(listOf("字0", "字1"), editor.candidates.take(2))
        assertEquals(true, controller.isLearned(1))
    }

    @Test
    fun spacesGoAroundAnEnglishWordOnNineKeys() {
        val controller = InputController(FakeNineKeys(), editor).apply { english = hello; spacesOut = true }
        controller.commitChinese()
        controller.typeHello()
        controller.selectCandidate(1)
        controller.commitChinese()
        assertEquals("好 hello 好", editor.text)
    }

    private fun InputController.commitChinese() = onKey(EngineKey.Symbol("好"))
}
