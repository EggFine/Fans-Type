package com.eggfine.fanstype.keyboard

import kotlin.math.abs

enum class KeyAction { TEXT, SPACE, BACKSPACE, ENTER, SHIFT, SYMBOLS, LETTERS, SWITCH_IME, SWITCH_LANGUAGE }

/**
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

class KeyboardLayout(private val rows: List<List<Key>>) {
    val rowCount get() = rows.size

    /** Fills the area row by row. Rows narrower than the keyboard are centred. */
    fun place(width: Float, height: Float): List<PlacedKey> {
        val unit = width / COLUMNS
        val rowHeight = height / rows.size
        return rows.flatMapIndexed { row, keys ->
            var x = (width - keys.sumOf { it.weight.toDouble() }.toFloat() * unit) / 2
            keys.map { key ->
                val left = x
                x += key.weight * unit
                PlacedKey(key, left, row * rowHeight, x, (row + 1) * rowHeight)
            }
        }
    }

    companion object {
        const val COLUMNS = 10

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

        val Letters = KeyboardLayout(
            listOf(
                text("qwertyuiop"),
                text("asdfghjkl"),
                listOf(Key(KeyAction.SHIFT, "⇧", 1.5f)) + text("zxcvbnm") + Key(KeyAction.BACKSPACE, "⌫", 1.5f),
                bottomRow(Key(KeyAction.SYMBOLS, "?123", 1.5f)),
            ),
        )

        val Symbols = KeyboardLayout(
            listOf(
                text("1234567890"),
                text("@#$%&-+()/"),
                text("*\"':;!?_") + Key(KeyAction.BACKSPACE, "⌫", 2f),
                bottomRow(Key(KeyAction.LETTERS, "ABC", 1.5f)),
            ),
        )
    }
}

/** The key under a touch. Gaps and the edges beside a short row belong to the nearest key, so no touch is lost. */
fun List<PlacedKey>.keyAt(x: Float, y: Float): PlacedKey? {
    val rowTop = map { it.top }.distinct().let { tops -> tops.lastOrNull { it <= y } ?: tops.firstOrNull() }
    return filter { it.top == rowTop }.minByOrNull { key ->
        if (x in key.left..key.right) 0f else minOf(abs(x - key.left), abs(x - key.right))
    }
}
