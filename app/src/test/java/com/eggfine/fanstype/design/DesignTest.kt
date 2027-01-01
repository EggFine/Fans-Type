package com.eggfine.fanstype.design

import com.eggfine.fanstype.keyboard.Board
import com.eggfine.fanstype.keyboard.Key
import com.eggfine.fanstype.keyboard.KeyAction
import com.eggfine.fanstype.keyboard.pictureOf
import com.eggfine.fanstype.keyboard.KeyboardLayout
import org.json.JSONException
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.pow

class DesignTest {
    private fun read(json: String) = designOf(JSONObject(json))

    @Test
    fun everythingComesBackAsItWasStored() {
        val phrase = Key(KeyAction.TEXT, "你好，\"世界\"", 2.5f, listOf("a", "，"), listOf("b"))
        val design = Design(
            light = Theme.SAKURA.light.with(Shade.KEY, 0x123456),
            dark = Theme.GRAPHITE.dark,
            mode = Mode.DARK,
            picture = "picture-1.jpg",
            font = "font-1.ttf",
            tools = listOf(Key(KeyAction.PASTE, ""), phrase),
        ).with(Board.LETTERS, listOf(KeyboardLayout.DIGITS) + KeyboardLayout.Letters.rows).with(Board.SYMBOLS, listOf(listOf(phrase)))
            .with(Board.PHONE, KeyboardLayout.Phone.rows.reversed()).with(Amount.RADIUS, 20).with(Amount.HOLD_DELAY, Amount.HOLD_DELAY.default)
        assertEquals(design, read(design.toJson().toString()))
        assertEquals(Design(), read(Design().toJson().toString()))
    }

    @Test
    fun theUsualKeysAreNotStoredAndComeBackWithoutAny() {
        for (board in Board.entries) {
            val changed = Design().with(board, listOf(KeyboardLayout.DIGITS, emptyList()))
            assertEquals(listOf(KeyboardLayout.DIGITS), changed.rows(board))
            assertEquals("the other pages stay", Board.entries - board, Board.entries.filter { changed.rows(it) == it.usual.rows })
            assertEquals(Design(), changed.with(board, board.usual.rows))
            assertEquals(Design(), changed.with(board, listOf(emptyList())))
        }
    }

    /** Files and settings from the version before the other pages could be changed. */
    @Test
    fun olderDesignsKeepTheirKeys() {
        val design = read("""{"format":"fanstype-design","letters":[[{"action":"TEXT","label":"q"}]],"symbols":[[{"action":"SPACE"}]]}""")
        assertEquals("q", design.rows(Board.LETTERS).single().single().label)
        assertEquals(KeyAction.SPACE, design.rows(Board.SYMBOLS).single().single().action)
        assertEquals(KeyboardLayout.Number.rows, design.rows(Board.NUMBER))
    }

    @Test
    fun amountsStayInTheirRangeAndGoBackToTheDefault() {
        assertEquals(27, Design().with(Amount.RADIUS, 1000)[Amount.RADIUS])
        assertEquals(40, read("""{"format":"fanstype-design","amounts":{"ROW_HEIGHT":1,"RADIUS":-5}}""")[Amount.ROW_HEIGHT])
        val changed = Design().with(Amount.VIBRATION, 90)
        assertTrue(changed.isSet(Amount.VIBRATION))
        assertEquals(Design(), changed.with(Amount.VIBRATION, null))
        assertTrue(Amount.entries.all { it.default in it.range })
    }

    @Test
    fun aFileFromElsewhereCannotBreakTheKeyboard() {
        assertThrows(JSONException::class.java) { read("""{"letters":[]}""") }
        val design = read(
            """{"format":"fanstype-design","mode":"PINK","light":{"KEY":"red","TEXT":"#010203"},"dark":7,"picture":"../../secret",
            "tools":[{"action":"FLY"},{"action":"TEXT","label":""},{"action":"COPY"},null,3],
            "letters":[[],[{"action":"TEXT","label":"q","width":-3,"held":["1","1","",2]},{"action":"SPACE","width":1e99}],5],"symbols":[[]]}""",
        )
        assertEquals(Mode.SYSTEM, design.mode)
        assertEquals(Theme.PLAIN.light.with(Shade.TEXT, 0x010203), design.light)
        assertEquals(Theme.PLAIN.dark, design.dark)
        assertNull(design.picture)
        assertEquals(listOf(KeyAction.COPY), design.tools.map { it.action })
        val row = design.rows(Board.LETTERS).single()
        assertEquals(listOf("1", "2"), row.first().held)
        assertEquals(listOf(Design.WIDTHS.start, Design.WIDTHS.endInclusive), row.map { it.weight })
        assertEquals("no key at all", KeyboardLayout.Symbols.rows, design.rows(Board.SYMBOLS))
    }

    @Test
    fun aFileCannotHaveMoreKeysThanAScreenReaderCanTellApart() {
        val row = List(30) { """{"action":"TEXT","label":"x"}""" }.joinToString(",", "[", "]")
        val letters = read("""{"format":"fanstype-design","letters":${List(30) { row }}}""").rows(Board.LETTERS)
        assertEquals(Design.MAX_ROWS, letters.size)
        assertTrue(letters.all { it.size == Design.MAX_KEYS_IN_ROW })
        for ((board, next) in Board.entries.sortedBy { it.usual.firstId }.zipWithNext()) {
            assertTrue(Design.MAX_ROWS * Design.MAX_KEYS_IN_ROW <= next.usual.firstId - board.usual.firstId)
        }
    }

    @Test
    fun theUsualButtonsComeBackOnlyWhereTheUserHasChosenNone() {
        assertEquals("stored before there were any", Design().tools, read("""{"format":"fanstype-design","version":1,"tools":[]}""").tools)
        assertEquals(emptyList<Key>(), read(Design(tools = emptyList()).toJson().toString()).tools)
        // Version 2 stored the usual ones as well, so whoever had changed only a colour would never get the new ones
        val old = """"tools":[{"action":"EMOJI"},{"action":"CLIPBOARD"}]"""
        assertEquals(Design().tools, read("""{"format":"fanstype-design","version":2,$old}""").tools)
        assertEquals("chosen since", listOf(KeyAction.EMOJI, KeyAction.CLIPBOARD), read("""{"format":"fanstype-design","version":3,$old}""").tools.map { it.action })
        assertFalse("the usual ones are not stored", Design().toJson().has("tools"))
    }

    @Test
    fun aLongPhraseIsCutButNeverInTheMiddleOfAnEmoji() {
        val phrase = "x".repeat(Design.MAX_TEXT - 1) + "👋👋"
        val key = read("""{"format":"fanstype-design","tools":[{"action":"TEXT","label":"$phrase"}]}""").tools.single()
        assertFalse(key.label.last().isHighSurrogate())
    }

    @Test
    fun theOutlineOfAThemeGoesWithIt() {
        val contrast = Design().with(Theme.CONTRAST)
        assertEquals(1, contrast[Amount.OUTLINE])
        assertEquals(Design(), contrast.with(Theme.PLAIN))
        assertEquals("also after another colour", Design(), contrast.copy(light = contrast.light.with(Shade.KEY, 0xEEEEEE)).with(Theme.PLAIN))
        val own = Design().with(Amount.OUTLINE, 2)
        assertEquals("what the user has chosen stays", own, own.with(Theme.CONTRAST).with(Theme.PLAIN))
    }

    @Test
    fun allRowsFitOnTheScreenAndCanBeHit() {
        assertEquals("as wanted", listOf(216, 216), PageHeights(rowHeight = 54, letterRows = 4, room = 370, least = 36).run { listOf(of(4), of(5)) })
        assertEquals("not beyond the screen", 270, PageHeights(rowHeight = 80, letterRows = 7, room = 270, least = 36).of(7))
        val oneRow = PageHeights(rowHeight = 54, letterRows = 1, room = 370, least = 36)
        assertEquals("the digits of a PIN need more than a single row of letters", listOf(54, 144), listOf(oneRow.of(1), oneRow.of(4)))
        assertTrue("some height even in a tiny window", PageHeights(rowHeight = 54, letterRows = 4, room = -20, least = 36).of(4) > 0)
    }

    @Test
    fun theButtonsBelowTheKeysAreKept() {
        assertFalse("the usual ones are not stored", Design().toJson().has("footer"))
        val own = Design(footer = Footer(isOn = false, left = null, right = KeyAction.EMOJI, slides = false), capitals = false)
        assertEquals(own, read(own.toJson().toString()))
        val odd = read("""{"format":"fanstype-design","footer":{"left":"FLY","right":"ENTER"}}""")
        assertEquals("what cannot be there is no choice", Footer(), odd.footer)
        for (action in Footer.CHOICES) assertTrue("$action has a picture", pictureOf(action) != null)
    }

    @Test
    fun theUsualColoursOfOldVersionsWereNoChoice() {
        fun stored(version: Int, background: String) = read(
            """{"format":"fanstype-design","version":$version,"light":{"BACKGROUND":"$background","KEY":"#FFFFFF","SPECIAL":"#CDD2DA","PRESSED":"#A9C7FA",
            "TEXT":"#1B1C1F","HINT":"#5F636B","FIRST":"#1F5AE0","OUTLINE":"#B9BFC9"}}""",
        ).light
        assertEquals(Design().light, stored(3, "#E9EBEF"))
        assertEquals("one of them was changed", 0xFFE9EBEE.toInt(), stored(3, "#E9EBEE")[Shade.BACKGROUND])
        assertEquals("chosen since", 0xFFE9EBEF.toInt(), stored(4, "#E9EBEF")[Shade.BACKGROUND])
    }

    @Test
    fun everyThemeCanBeRead() {
        for (theme in Theme.entries) for ((name, palette) in listOf("light" to theme.light, "dark" to theme.dark)) {
            // Pressed only for a moment, so that may be harder to read
            for ((key, least) in listOf(Shade.KEY to 4.5, Shade.SPECIAL to 4.5, Shade.PRESSED to 4.0)) {
                val contrast = contrast(palette[Shade.TEXT], palette[key])
                assertTrue("$theme $name: text on $key $contrast", contrast >= least)
            }
            assertTrue("$theme $name: hint ${contrast(palette[Shade.HINT], palette[Shade.KEY])}", contrast(palette[Shade.HINT], palette[Shade.KEY]) >= 4.5)
            for (shade in listOf(Shade.FIRST, Shade.TEXT)) {
                assertTrue("$theme $name: $shade", contrast(palette[shade], palette[Shade.BACKGROUND]) >= 4.5)
            }
        }
    }

    /** As the guidelines for accessible web pages define it. */
    private fun contrast(a: Int, b: Int): Double {
        fun light(color: Int) = listOf(16 to 0.2126, 8 to 0.7152, 0 to 0.0722).sumOf { (shift, share) ->
            val part = (color shr shift and 0xff) / 255.0
            share * if (part <= 0.04045) part / 12.92 else ((part + 0.055) / 1.055).pow(2.4)
        }
        val (dark, bright) = listOf(light(a), light(b)).sorted()
        return (bright + 0.05) / (dark + 0.05)
    }

    @Test
    fun aKeyForNineKeysNeedsLettersTheEngineKnows() {
        fun key(action: String, label: String) = """{"action":"$action","label":"$label"}"""
        val row = "[${key("NINE", "ABC")},${key("NINE", "QW")},${key("NINE", "AB")},${key("NINE", "")},${key("READING", "")},${key("READING", "、")},${key("CLEAR", "")}]"
        val keys = read("""{"format":"fanstype-design","nineKeys":[$row]}""").rows(Board.NINE_KEYS).single()
        assertEquals(listOf("ABC", "、", ""), keys.map { it.label })
        assertEquals(listOf("QW"), read("""{"format":"fanstype-design","fourteenKeys":[[${key("NINE", "QW")},${key("NINE", "ABC")},${key("NINE", "WE")}]]}""").rows(Board.FOURTEEN_KEYS).single().map { it.label })
    }
}
