package com.eggfine.fanstype.ime

import android.view.KeyEvent
import com.eggfine.fanstype.engine.EngineKey
import com.eggfine.fanstype.engine.Spelling

/**
 * A key of a keyboard that is connected to the phone goes down or up.
 * @property code one of those in [KeyEvent]
 * @property character what it types together with Shift, or null
 * @property hasCommand whether Ctrl, Alt or the Windows key is held, which makes it a shortcut of the app
 * @property hasCtrl whether that is Ctrl alone
 * @property repeat counts while the key is held
 * @property time in milliseconds
 */
internal data class HardwareKey(
    val code: Int, val character: Char? = null, val hasCommand: Boolean = false, val hasCtrl: Boolean = false, val isCapsLocked: Boolean = false,
    val repeat: Int = 0, val time: Long = 0,
)

/**
 * What is being typed when the key arrives.
 * @property takesChinese whether this is a text field that takes Chinese at all
 * @property isChinese whether the user wants that, and the engine is ready for it
 * @property hasTurned whether the user has gone on to other candidates for this word
 * @property isNine whether the engine is there for nine or fourteen keys
 * @property spacesOut whether the last space may be one that the user has not typed
 * @property signs see [hardwareSigns]
 */
internal data class Typing(
    val takesChinese: Boolean = true, val isChinese: Boolean = true, val composing: Boolean = false, val hasCandidates: Boolean = false,
    val hasTurned: Boolean = false, val isNine: Boolean = false, val spacesOut: Boolean = false,
    val signs: Map<Char, String> = emptyMap(),
)

private val ZHUYIN_SIGNS = "1234567890-qwertyuiopasdfghjkl;zxcvbnm,./".zip("ㄅㄉˇˋㄓˊ˙ㄚㄞㄢㄦㄆㄊㄍㄐㄔㄗㄧㄛㄟㄣㄇㄋㄎㄑㄕㄘㄨㄜㄠㄤㄈㄌㄏㄒㄖㄙㄩㄝㄡㄥ") { key, sign -> key to "$sign" }.toMap()
private val STROKE_SIGNS = "hspnzx".zip("一丨丿丶乛＊") { key, sign -> key to "$sign" }.toMap()

/** What the keys type where signs take the place of letters: Zhuyin as it is on the keyboards of Taiwan, and strokes by the first letters of their names. */
internal val Spelling.hardwareSigns
    get() = when (this) {
        Spelling.ZHUYIN -> ZHUYIN_SIGNS
        Spelling.STROKE -> STROKE_SIGNS
        else -> emptyMap()
    }

/** Whether the digits choose a candidate. In Zhuyin they are signs themselves. */
internal val Spelling.choosesByDigit get() = this != Spelling.ZHUYIN

internal sealed interface HardwareAction {
    /** The app gets the key. */
    data object Pass : HardwareAction

    /** The same, but the letters that are being composed end as they are. */
    data object LetGo : HardwareAction

    /** Nobody gets it. */
    data object Swallow : HardwareAction
    data class Type(val key: EngineKey) : HardwareAction

    /** Takes the candidate that is marked. */
    data object Choose : HardwareAction

    /** Takes the candidate with this digit beside it. */
    data class Pick(val digit: Int) : HardwareAction

    /** Marks another candidate. */
    data class Move(val steps: Int) : HardwareAction

    /** Goes on to the candidates that there was no room for, or back. */
    data class Turn(val isForward: Boolean) : HardwareAction
    data object Clear : HardwareAction
    data object SwitchLanguage : HardwareAction
}

/** Decides what the keys of a connected keyboard do, much as Pinyin keyboards for computers have it. Everything else is left to the app. */
internal class HardwareKeys {
    /** What the keys that are down have done, without those that the app got. */
    private val kept = HashMap<Int, HardwareAction>()

    /** When Shift went down, unless another key came after it. */
    private var shiftTime: Long? = null

    fun press(key: HardwareKey, typing: Typing): HardwareAction {
        if (key.code !in SHIFT || key.hasCommand) shiftTime = null else if (key.repeat == 0) shiftTime = key.time
        val last = kept[key.code]
        // Held for too long, the digit of a candidate would be typed behind it
        if (key.repeat > 0 && last != null && !repeats(last)) return HardwareAction.Swallow
        val action = decide(key, typing)
        if (action == HardwareAction.Pass || action == HardwareAction.LetGo) kept -= key.code else kept[key.code] = action
        return action
    }

    /** [HardwareAction.SwitchLanguage] for a tap on Shift, which the app gets as well. */
    fun release(key: HardwareKey, typing: Typing): HardwareAction {
        val time = shiftTime
        shiftTime = null
        if (key.code in SHIFT && time != null && key.time - time < LONGEST_TAP && typing.takesChinese) return HardwareAction.SwitchLanguage
        return if (kept.remove(key.code) != null) HardwareAction.Swallow else HardwareAction.Pass
    }

    private fun repeats(action: HardwareAction) = when (action) {
        is HardwareAction.Type -> action.key != EngineKey.Enter
        is HardwareAction.Move, is HardwareAction.Turn -> true
        else -> false
    }

    private fun decide(key: HardwareKey, typing: Typing): HardwareAction {
        if (!typing.takesChinese) return HardwareAction.Pass
        if (key.code == KeyEvent.KEYCODE_SPACE && key.hasCtrl) return HardwareAction.SwitchLanguage
        if (!typing.isChinese || key.code in MODIFIERS) return HardwareAction.Pass
        val leave = if (typing.composing) HardwareAction.LetGo else HardwareAction.Pass
        if (key.hasCommand) return leave
        val sign = if (key.code in NUMBER_PAD) null else typing.signs[key.character]
        if (sign != null && !key.isCapsLocked) return HardwareAction.Type(EngineKey.Character(sign))
        if (typing.composing) whileComposing(key, typing, isSign = sign != null)?.let { return it }
        if (key.code == KeyEvent.KEYCODE_DEL && typing.spacesOut) return HardwareAction.Type(EngineKey.Backspace) // it takes such a space along
        if (key.code == KeyEvent.KEYCODE_SPACE || key.code in LEAVING) return leave
        val character = key.character ?: return HardwareAction.Pass
        return when {
            character !in '!'..'~' -> leave
            key.isCapsLocked && character.isLetter() -> leave
            typing.composing && character == '\'' -> HardwareAction.Type(EngineKey.Separator)
            // The engine has capitals for the names of nine keys
            character.isUpperCase() && typing.isNine -> HardwareAction.Type(EngineKey.Symbol("$character"))
            else -> HardwareAction.Type(EngineKey.Character("$character"))
        }
    }

    /** What a key does to the word and its candidates. Null when it means the same as always. One with a sign of its own never chooses. */
    private fun whileComposing(key: HardwareKey, typing: Typing, isSign: Boolean): HardwareAction? {
        when (key.code) {
            KeyEvent.KEYCODE_SPACE -> return HardwareAction.Choose
            KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_NUMPAD_ENTER -> return HardwareAction.Type(EngineKey.Enter)
            KeyEvent.KEYCODE_DEL -> return HardwareAction.Type(EngineKey.Backspace)
            KeyEvent.KEYCODE_ESCAPE -> return HardwareAction.Clear
            KeyEvent.KEYCODE_DPAD_LEFT -> return HardwareAction.Move(-1)
            KeyEvent.KEYCODE_DPAD_RIGHT -> return HardwareAction.Move(1)
            KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_PAGE_UP -> return HardwareAction.Turn(isForward = false)
            KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_PAGE_DOWN -> return HardwareAction.Turn(isForward = true)
        }
        if (!typing.hasCandidates || isSign) return null
        return when (val character = key.character) {
            in '1'..'9' -> HardwareAction.Pick(character!! - '0')
            '-' -> HardwareAction.Turn(isForward = false)
            '=' -> HardwareAction.Turn(isForward = true)
            // At first they are wanted behind the word more often
            ',' -> if (typing.hasTurned) HardwareAction.Turn(isForward = false) else null
            '.' -> if (typing.hasTurned) HardwareAction.Turn(isForward = true) else null
            else -> null
        }
    }

    private companion object {
        /** In milliseconds. Whoever holds Shift for longer wanted something else, such as to select with the mouse. */
        const val LONGEST_TAP = 500

        val SHIFT = setOf(KeyEvent.KEYCODE_SHIFT_LEFT, KeyEvent.KEYCODE_SHIFT_RIGHT)
        val MODIFIERS = SHIFT + setOf(
            KeyEvent.KEYCODE_CTRL_LEFT, KeyEvent.KEYCODE_CTRL_RIGHT, KeyEvent.KEYCODE_ALT_LEFT, KeyEvent.KEYCODE_ALT_RIGHT,
            KeyEvent.KEYCODE_META_LEFT, KeyEvent.KEYCODE_META_RIGHT, KeyEvent.KEYCODE_CAPS_LOCK, KeyEvent.KEYCODE_NUM_LOCK,
            KeyEvent.KEYCODE_SCROLL_LOCK, KeyEvent.KEYCODE_SYM, KeyEvent.KEYCODE_FUNCTION,
        )

        /** From its 0 to its closing bracket, with all there is between them. */
        val NUMBER_PAD = KeyEvent.KEYCODE_NUMPAD_0..KeyEvent.KEYCODE_NUMPAD_RIGHT_PAREN

        /** They take the cursor away from the word. */
        val LEAVING = setOf(
            KeyEvent.KEYCODE_TAB, KeyEvent.KEYCODE_FORWARD_DEL, KeyEvent.KEYCODE_MOVE_HOME, KeyEvent.KEYCODE_MOVE_END, KeyEvent.KEYCODE_INSERT,
        )
    }
}
