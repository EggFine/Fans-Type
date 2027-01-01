package com.eggfine.fanstype.keyboard

import com.eggfine.fanstype.R
import com.eggfine.fanstype.engine.Spelling

// The pages for ways of typing Chinese that have signs of their own instead of letters

private fun text(label: String, weight: Float, vararg held: String) = Key(KeyAction.TEXT, label, weight, held.toList())

/** The five strokes, and one for any of them, on large keys. */
internal val StrokeKeys = KeyboardLayout(
    firstId = 700,
    listOf(
        listOf(text("、", 1.5f, "；"), text("一", 2.2f, "1"), text("丨", 2.2f, "2"), text("丿", 2.2f, "3"), Key(KeyAction.BACKSPACE, "⌫", 1.9f)),
        listOf(text(":", 1.5f, "……"), text("丶", 2.2f, "4"), text("乛", 2.2f, "5"), text("＊", 2.2f, "6"), Key(KeyAction.CLEAR, "", 1.9f)),
        listOf(text("!", 1.5f, "~"), text(",", 2.2f, "7"), text(".", 2.2f, "8"), text("?", 2.2f, "9"), Key(KeyAction.DIGITS, "123", 1.9f, listOf("0"))),
        listOf(
            Key(KeyAction.SYMBOLS, "?123", 1.5f), Key(KeyAction.SWITCH_IME, "🌐", 1.2f), Key(KeyAction.SWITCH_LANGUAGE, "中", 1.2f),
            Key(KeyAction.SPACE, "", 4.2f), Key(KeyAction.ENTER, "⏎", 1.9f),
        ),
    ),
)

internal const val TONES = "ˊˇˋ˙"

private fun signs(row: String) = row.map { text(it.toString(), 1f) }

/** Zhuyin as it is on the keyboards of Taiwan, in eleven columns. */
internal val ZhuyinKeys = KeyboardLayout(
    firstId = 800,
    listOf(
        signs("ㄅㄉˇˋㄓˊ˙ㄚㄞㄢㄦ"),
        signs("ㄆㄊㄍㄐㄔㄗㄧㄛㄟㄣ") + text(",", 1f, "、", "；", "："),
        signs("ㄇㄋㄎㄑㄕㄘㄨㄜㄠㄤ") + text(".", 1f, "？", "！", "……"),
        signs("ㄈㄌㄏㄒㄖㄙㄩㄝㄡㄥ") + Key(KeyAction.BACKSPACE, "⌫"),
        listOf(
            Key(KeyAction.SYMBOLS, "?123", 1.6f), Key(KeyAction.SWITCH_IME, "🌐", 1.2f), Key(KeyAction.SWITCH_LANGUAGE, "中", 1.2f),
            Key(KeyAction.SPACE, "", 5f), Key(KeyAction.ENTER, "⏎", 2f),
        ),
    ),
)

/** The page that takes the place of the letters while Chinese is typed. Null for the letters, and for nine keys, which have a switch of their own. */
internal val Spelling.signBoard
    get() = when (this) {
        Spelling.STROKE -> Board.STROKE
        Spelling.ZHUYIN -> Board.ZHUYIN
        else -> null
    }

/** What a screen reader says for a sign that it may not know. */
internal fun nameOfSign(sign: String): Int? = when (sign) {
    "一" -> R.string.stroke_across
    "丨" -> R.string.stroke_down
    "丿" -> R.string.stroke_left
    "丶" -> R.string.stroke_dot
    "乛" -> R.string.stroke_turn
    "＊" -> R.string.stroke_any
    "ˊ" -> R.string.tone_second
    "ˇ" -> R.string.tone_third
    "ˋ" -> R.string.tone_fourth
    "˙" -> R.string.tone_light
    else -> null
}
