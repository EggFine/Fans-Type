package com.eggfine.fanstype.keyboard

import com.eggfine.fanstype.engine.Spelling
import kotlin.math.abs

enum class KeyAction {
    TEXT, SPACE, BACKSPACE, ENTER, SHIFT, SYMBOLS, LETTERS, SWITCH_IME, SWITCH_LANGUAGE,

    // Not on the usual keyboard, for those who add keys of their own
    LEFT, RIGHT, SELECT_ALL, COPY, CUT, PASTE, UNDO, HIDE, ONE_HANDED, SETTINGS,
}

/**
 * @property label what the key types, and what it shows as far as it has no picture or name
 * @property weight width in units of one letter key; a full row is [KeyboardLayout.COLUMNS] units wide.
 * @property held what a long press offers, typed exactly as shown. The first is also shown in the corner of the key.
 * @property heldInChinese the same while the keys type Chinese
 */
data class Key(
    val action: KeyAction,
    val label: String,
    val weight: Float = 1f,
    val held: List<String> = emptyList(),
    val heldInChinese: List<String> = held,
)

data class PlacedKey(val key: Key, val left: Float, val top: Float, val right: Float, val bottom: Float)

/** @property firstId what a screen reader knows the first key by. Never the same for two layouts, as it remembers the keys. */
class KeyboardLayout(internal val firstId: Int, val rows: List<List<Key>>) {
    val rowCount get() = rows.size

    /** Fills the area row by row. Rows narrower than the keyboard are centred; in one with too many keys all get narrower. */
    fun place(width: Float, height: Float): List<PlacedKey> {
        val rowHeight = height / rows.size
        return rows.flatMapIndexed { row, keys ->
            val units = keys.sumOf { it.weight.toDouble() }.toFloat()
            val unit = width / maxOf(COLUMNS.toFloat(), units)
            var x = (width - units * unit) / 2
            keys.map { key ->
                val left = x
                x += key.weight * unit
                PlacedKey(key, left, row * rowHeight, x, (row + 1) * rowHeight)
            }
        }
    }

    /** With a key for the semicolon behind the L, unless the user has put one somewhere. */
    fun withSemicolon(): KeyboardLayout {
        if (rows.any { row -> row.any { it.isText(SEMICOLON) } }) return this
        val row = rows.indexOfFirst { row -> row.any { it.isText("l") } }.coerceAtLeast(0)
        val column = rows[row].indexOfFirst { it.isText("l") }.let { if (it < 0) rows[row].size else it + 1 }
        return KeyboardLayout(firstId, rows.mapIndexed { index, keys -> if (index == row) keys.take(column) + text(SEMICOLON) + keys.drop(column) else keys })
    }

    private fun Key.isText(text: String) = action == KeyAction.TEXT && label == text

    companion object {
        const val COLUMNS = 10
        private const val SEMICOLON = Spelling.SEMICOLON

        /** What the keys offer when held, separated by spaces. A second string is for Chinese. */
        private val HELD = mapOf(
            "q" to listOf("1"), "w" to listOf("2"), "e" to listOf("3"), "r" to listOf("4"), "t" to listOf("5"),
            "y" to listOf("6"), "u" to listOf("7"), "i" to listOf("8"), "o" to listOf("9"), "p" to listOf("0"),
            "a" to listOf("@"), "s" to listOf("#"), "d" to listOf("$ € £ ¥", "¥ $ € £"), "f" to listOf("_ %", "—— _ %"),
            "g" to listOf("&"), "h" to listOf("- ~", "- ～ ~"), "j" to listOf("+ ="),
            "k" to listOf("( [ { <", "（ 《 【 「 ("), "l" to listOf(") ] } >", "） 》 】 」 )"),
            "z" to listOf("*"), "x" to listOf("\"", "“ ” \""), "c" to listOf("'", "‘ ’ '"), "v" to listOf(":", "： :"),
            "b" to listOf(";", "； ;"), "n" to listOf("!", "！ !"), "m" to listOf("?", "？ ?"),
            "," to listOf("' \" ; :", "、 ； ： ,"), "." to listOf("? ! …", "？ ！ …… · ."),
            "$" to listOf("€ £ ¥", "$ € £"), "%" to listOf("‰ °"), "-" to listOf("– — ~"), "+" to listOf("= × ÷ ±"),
            "(" to listOf("[ { <", "《 【 「 ( [ { <"), ")" to listOf("] } >", "》 】 」 ) ] } >"),
            "/" to listOf("\\ |"), "*" to listOf("· ^"), "\"" to listOf("“ ”", "“ ” \""), "'" to listOf("‘ ’ `", "‘ ’ ' `"),
            ":" to listOf("：", ":"), ";" to listOf("；", ";"), "!" to listOf("！", "!"), "?" to listOf("？", "?"),
            "_" to listOf("——", "_"),
        ).mapValues { (_, held) -> held.map { it.split(' ') } }

        private fun text(characters: String) = characters.map { character ->
            val label = character.toString()
            val held = HELD[label].orEmpty()
            Key(
                KeyAction.TEXT, label,
                held = held.firstOrNull().orEmpty(),
                heldInChinese = held.lastOrNull().orEmpty(),
            )
        }

        private fun bottomRow(toggle: Key) = listOf(
            toggle,
            Key(KeyAction.SWITCH_IME, "🌐"),
            Key(KeyAction.SWITCH_LANGUAGE, "中"),
            text(",").single(),
            Key(KeyAction.SPACE, "", 3f),
            text(".").single(),
            Key(KeyAction.ENTER, "⏎", 1.5f),
        )

        /** The digits as keys of their own, for a row above the letters. */
        val DIGITS = text("1234567890").map { it.copy(held = emptyList(), heldInChinese = emptyList()) }

        val Letters = KeyboardLayout(
            firstId = 0,
            listOf(
                text("qwertyuiop"),
                text("asdfghjkl"),
                listOf(Key(KeyAction.SHIFT, "⇧", 1.5f)) + text("zxcvbnm") + Key(KeyAction.BACKSPACE, "⌫", 1.5f),
                bottomRow(Key(KeyAction.SYMBOLS, "?123", 1.5f)),
            ),
        )

        val Symbols = KeyboardLayout(
            firstId = 100,
            listOf(
                text("1234567890"),
                text("@#$%&-+()/"),
                text("*\"':;!?_") + Key(KeyAction.BACKSPACE, "⌫", 2f),
                bottomRow(Key(KeyAction.LETTERS, "ABC", 1.5f)),
            ),
        )

        /**
         * Large digits for fields that take nothing else.
         * @param signs the keys below Backspace and the one beside 0
         */
        private fun digits(firstId: Int, vararg signs: Key): KeyboardLayout {
            fun row(digits: String) = digits.map { Key(KeyAction.TEXT, it.toString(), 2.6f) }
            return KeyboardLayout(
                firstId,
                listOf(
                    row("123") + Key(KeyAction.BACKSPACE, "⌫", 2.2f),
                    row("456") + signs[0].copy(weight = 2.2f),
                    row("789") + signs[1].copy(weight = 2.2f),
                    listOf(
                        Key(KeyAction.SYMBOLS, "?123", 1.4f),
                        Key(KeyAction.SWITCH_IME, "🌐", 1.2f),
                        row("0").single(),
                        signs[2].copy(weight = 2.6f),
                        Key(KeyAction.ENTER, "⏎", 2.2f),
                    ),
                ),
            )
        }

        private fun sign(label: String, vararg held: String) = Key(KeyAction.TEXT, label, held = held.toList())

        val Number = digits(200, sign("-", "+"), sign(","), sign("."))
        val Phone = digits(300, sign("*", ",", ";"), sign("#"), sign("+", "-", "(", ")"))
        val DateTime = digits(400, sign("-"), sign("/", "."), sign(":"))
    }
}

/** The pages of keys, each of which the user can arrange. The last three belong to fields that take nothing but digits and signs. */
enum class Board(val usual: KeyboardLayout) {
    LETTERS(KeyboardLayout.Letters),
    SYMBOLS(KeyboardLayout.Symbols),
    NUMBER(KeyboardLayout.Number),
    PHONE(KeyboardLayout.Phone),
    DATE_TIME(KeyboardLayout.DateTime);

    val isPad get() = this != LETTERS && this != SYMBOLS
}

/** The key under a touch. Gaps and the edges beside a short row belong to the nearest key, so no touch is lost. */
fun List<PlacedKey>.keyAt(x: Float, y: Float): PlacedKey? {
    val rowTop = map { it.top }.distinct().let { tops -> tops.lastOrNull { it <= y } ?: tops.firstOrNull() }
    return filter { it.top == rowTop }.minByOrNull { key ->
        if (x in key.left..key.right) 0f else minOf(abs(x - key.left), abs(x - key.right))
    }
}
