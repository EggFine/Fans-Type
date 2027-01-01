package com.eggfine.fanstype.ime

import android.view.KeyEvent
import com.eggfine.fanstype.engine.EngineKey
import com.eggfine.fanstype.engine.Spelling
import org.junit.Assert.assertEquals
import org.junit.Test

class HardwareKeysTest {
    private val keys = HardwareKeys()
    private val idle = Typing()
    private val word = Typing(composing = true, hasCandidates = true)

    private fun press(code: Int, character: Char? = null, typing: Typing = idle) = keys.press(HardwareKey(code, character), typing)
    private fun type(character: Char, typing: Typing = idle) = press(KeyEvent.KEYCODE_UNKNOWN, character, typing)
    private fun typed(text: String) = HardwareAction.Type(EngineKey.Character(text))

    @Test
    fun lettersAndSignsGoToTheEngine() {
        for (character in "nN;,?1\"") assertEquals(typed("$character"), type(character))
        for (character in "n;,?0") assertEquals(typed("$character"), type(character, word))
    }

    @Test
    fun nothingComposedLeavesTheKeyToTheApp() {
        val others = listOf(
            KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_DEL, KeyEvent.KEYCODE_ESCAPE, KeyEvent.KEYCODE_TAB, KeyEvent.KEYCODE_DPAD_LEFT,
            KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_PAGE_DOWN, KeyEvent.KEYCODE_FORWARD_DEL, KeyEvent.KEYCODE_VOLUME_UP, KeyEvent.KEYCODE_BACK,
        )
        for (code in others) assertEquals("$code", HardwareAction.Pass, press(code))
        assertEquals(HardwareAction.Pass, press(KeyEvent.KEYCODE_SPACE, ' '))
        assertEquals("a line break is no sign", HardwareAction.Pass, press(KeyEvent.KEYCODE_ENTER, '\n'))
        assertEquals("another alphabet", HardwareAction.Pass, type('é'))
    }

    @Test
    fun aWordTakesTheKeysAroundTheLetters() {
        assertEquals(HardwareAction.Choose, press(KeyEvent.KEYCODE_SPACE, ' ', word))
        assertEquals(HardwareAction.Type(EngineKey.Enter), press(KeyEvent.KEYCODE_ENTER, '\n', word))
        assertEquals(HardwareAction.Type(EngineKey.Backspace), press(KeyEvent.KEYCODE_DEL, null, word))
        assertEquals(HardwareAction.Clear, press(KeyEvent.KEYCODE_ESCAPE, null, word))
        assertEquals(HardwareAction.Move(1), press(KeyEvent.KEYCODE_DPAD_RIGHT, null, word))
        assertEquals(HardwareAction.Turn(isForward = true), press(KeyEvent.KEYCODE_PAGE_DOWN, null, word))
        assertEquals(HardwareAction.LetGo, press(KeyEvent.KEYCODE_TAB, '\t', word))
        assertEquals(HardwareAction.LetGo, type('é', word))
        assertEquals("the volume has nothing to do with it", HardwareAction.Pass, press(KeyEvent.KEYCODE_VOLUME_UP, null, word))
    }

    @Test
    fun digitsPickACandidate() {
        assertEquals(HardwareAction.Pick(3), type('3', word))
        assertEquals(typed("3"), type('3', word.copy(hasCandidates = false)))
    }

    @Test
    fun commaAndFullStopTurnOnlyOnceTheUserHasTurned() {
        assertEquals(HardwareAction.Turn(isForward = true), type('=', word))
        assertEquals(HardwareAction.Turn(isForward = false), type('-', word))
        assertEquals(typed("."), type('.', word))
        assertEquals(HardwareAction.Turn(isForward = true), type('.', word.copy(hasTurned = true)))
        assertEquals(HardwareAction.Turn(isForward = false), type(',', word.copy(hasTurned = true)))
    }

    @Test
    fun englishAndPasswordsAreLeftAlone() {
        for (typing in listOf(Typing(isChinese = false), Typing(takesChinese = false))) {
            assertEquals(HardwareAction.Pass, type('n', typing))
            assertEquals(HardwareAction.Pass, press(KeyEvent.KEYCODE_SPACE, ' ', typing))
        }
        val space = HardwareKey(KeyEvent.KEYCODE_SPACE, hasCommand = true, hasCtrl = true)
        assertEquals("there is no Chinese to switch to", HardwareAction.Pass, keys.press(space, Typing(takesChinese = false)))
    }

    @Test
    fun shortcutsBelongToTheApp() {
        val copy = HardwareKey(KeyEvent.KEYCODE_C, 'c', hasCommand = true, hasCtrl = true)
        assertEquals(HardwareAction.Pass, keys.press(copy, idle))
        assertEquals(HardwareAction.LetGo, keys.press(copy, word))
        assertEquals(HardwareAction.Pass, keys.release(copy, idle))
        assertEquals("Ctrl alone does not end the word", HardwareAction.Pass, press(KeyEvent.KEYCODE_CTRL_LEFT, null, word))
    }

    @Test
    fun capsLockTypesCapitals() {
        assertEquals(HardwareAction.Pass, keys.press(HardwareKey(KeyEvent.KEYCODE_N, 'N', isCapsLocked = true), idle))
        assertEquals(HardwareAction.LetGo, keys.press(HardwareKey(KeyEvent.KEYCODE_N, 'N', isCapsLocked = true), word))
    }

    @Test
    fun theAppGetsBothHalvesOfAKeyOrNone() {
        val space = HardwareKey(KeyEvent.KEYCODE_SPACE, ' ')
        keys.press(space, word)
        assertEquals(HardwareAction.Swallow, keys.release(space, idle))
        keys.press(space, idle)
        assertEquals(HardwareAction.Pass, keys.release(space, idle))
    }

    @Test
    fun aHeldKeyRepeatsWhereThatMakesSense() {
        fun hold(code: Int, character: Char?, typing: Typing, later: Typing): HardwareAction {
            keys.press(HardwareKey(code, character), typing)
            return keys.press(HardwareKey(code, character, repeat = 1), later)
        }
        assertEquals("the digit is not typed behind the word", HardwareAction.Swallow, hold(KeyEvent.KEYCODE_1, '1', word, idle))
        assertEquals(HardwareAction.Swallow, hold(KeyEvent.KEYCODE_ENTER, '\n', word, idle))
        assertEquals(HardwareAction.Swallow, hold(KeyEvent.KEYCODE_ESCAPE, null, word, idle))
        assertEquals(HardwareAction.Type(EngineKey.Backspace), hold(KeyEvent.KEYCODE_DEL, null, word, word))
        assertEquals("on with the text", HardwareAction.Pass, hold(KeyEvent.KEYCODE_DEL, null, word, idle))
        assertEquals(HardwareAction.Pass, hold(KeyEvent.KEYCODE_DEL, null, idle, idle))
        assertEquals(typed("n"), hold(KeyEvent.KEYCODE_N, 'n', word, word))
    }

    @Test
    fun aTapOnShiftSwitchesTheLanguage() {
        fun shift(time: Long, repeat: Int = 0) = HardwareKey(KeyEvent.KEYCODE_SHIFT_LEFT, time = time, repeat = repeat)
        assertEquals(HardwareAction.Pass, keys.press(shift(0), idle))
        assertEquals(HardwareAction.SwitchLanguage, keys.release(shift(100), idle))
        assertEquals("only once", HardwareAction.Pass, keys.release(shift(110), idle))

        keys.press(shift(0), idle)
        type('N')
        assertEquals("a capital", HardwareAction.Pass, keys.release(shift(100), idle))

        keys.press(shift(0), idle)
        keys.press(shift(400, repeat = 1), idle)
        assertEquals("held", HardwareAction.Pass, keys.release(shift(900), idle))

        keys.press(shift(0), Typing(takesChinese = false))
        assertEquals(HardwareAction.Pass, keys.release(shift(100), Typing(takesChinese = false)))
        keys.press(shift(0), Typing(isChinese = false))
        assertEquals("and back", HardwareAction.SwitchLanguage, keys.release(shift(100), Typing(isChinese = false)))
        assertEquals(HardwareAction.SwitchLanguage, keys.press(HardwareKey(KeyEvent.KEYCODE_SPACE, hasCommand = true, hasCtrl = true), idle))
    }

    @Test
    fun nineKeysGetTheLettersThemselves() {
        val nine = Typing(isNine = true)
        assertEquals(typed("n"), type('n', nine))
        assertEquals(typed("n"), type('n', nine.copy(composing = true)))
        assertEquals("not the name of a key", HardwareAction.Type(EngineKey.Symbol("N")), type('N', nine))
    }

    @Test
    fun zhuyinAndStrokesHaveTheirSignsOnTheKeys() {
        val zhuyin = word.copy(signs = Spelling.ZHUYIN.hardwareSigns)
        assertEquals("ㄋㄧˇㄏㄠˇ", "su3cl3".map { ((type(it, zhuyin) as HardwareAction.Type).key as EngineKey.Character).text }.joinToString(""))
        for ((character, sign) in mapOf('1' to "ㄅ", '-' to "ㄦ", '/' to "ㄥ", ';' to "ㄤ", '.' to "ㄡ")) assertEquals(typed(sign), type(character, zhuyin))
        assertEquals("the digits beside the letters still choose", HardwareAction.Pick(1), press(KeyEvent.KEYCODE_NUMPAD_1, '1', zhuyin))
        val between = zhuyin.copy(composing = false, hasCandidates = false)
        for ((code, character) in mapOf(KeyEvent.KEYCODE_NUMPAD_DOT to '.', KeyEvent.KEYCODE_NUMPAD_SUBTRACT to '-', KeyEvent.KEYCODE_NUMPAD_DIVIDE to '/')) {
            assertEquals("nor are the others there signs", typed("$character"), press(code, character, between))
        }
        val capsLocked = HardwareKey(KeyEvent.KEYCODE_2, '2', isCapsLocked = true)
        assertEquals("nothing is chosen with Caps Lock either", typed("2"), keys.press(capsLocked, zhuyin))
        assertEquals("not with Ctrl", HardwareAction.LetGo, keys.press(HardwareKey(KeyEvent.KEYCODE_S, 's', hasCommand = true), zhuyin))
        val strokes = word.copy(signs = Spelling.STROKE.hardwareSigns)
        assertEquals(typed("一"), type('h', strokes))
        assertEquals(HardwareAction.Pick(2), type('2', strokes))
        assertEquals(41, Spelling.ZHUYIN.hardwareSigns.size)
        assertEquals(6, Spelling.STROKE.hardwareSigns.size)
        assertEquals(emptyMap<Char, String>(), Spelling.WUBI.hardwareSigns)
    }

    @Test
    fun anApostropheEndsASyllable() {
        assertEquals(HardwareAction.Type(EngineKey.Separator), type('\'', word))
        assertEquals(typed("'"), type('\''))
    }

    @Test
    fun backspaceTakesASpaceAlongThatNobodyTyped() {
        assertEquals(HardwareAction.Type(EngineKey.Backspace), press(KeyEvent.KEYCODE_DEL, null, Typing(spacesOut = true)))
        assertEquals(HardwareAction.Pass, press(KeyEvent.KEYCODE_DEL, null, Typing(isChinese = false, spacesOut = true)))
    }
}
