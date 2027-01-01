package com.eggfine.fanstype.keyboard

import com.eggfine.fanstype.engine.Spelling
import kotlin.math.abs

enum class KeyAction {
    TEXT, SPACE, BACKSPACE, ENTER, SHIFT, SYMBOLS, LETTERS, SWITCH_IME, SWITCH_LANGUAGE,

    // Not on the usual keyboard, for those who add keys of their own
    LEFT, RIGHT, SELECT_ALL, COPY, CUT, PASTE, UNDO, HIDE, ONE_HANDED, SETTINGS, EMOJI, CLIPBOARD, SIGNS, EDITING, TRADITIONAL, PHRASES, FLOATING, SPLIT,

    /** To another keyboard, for speaking. */
    VOICE,

    /** Everything that has no button of its own above the keys. */
    MORE,

    /** Several letters, of which the engine finds the right one. The label is one of [Spelling.letterKeys]. */
    NINE,

    /** Types its label, but while a word is composed on nine or fourteen keys it offers one of the syllables that the keys may spell. */
    READING,

    /** Types its label, but while a word is composed it ends the syllable. */
    SEPARATOR,

    /** Drops the word that is being composed. */
    CLEAR,

    /** To the large digits. */
    DIGITS;

    /** Whether the label is what the key types, at least sometimes. */
    val typesLabel get() = this == TEXT || this == READING || this == SEPARATOR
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

    /**
     * Fills the area row by row. Rows narrower than the keyboard are centred; in one with too many keys all get narrower.
     * @param splitKey how wide a letter key is when the rows are in two halves at the edges, or 0 when they are whole
     */
    fun place(width: Float, height: Float, splitKey: Float = 0f): List<PlacedKey> {
        if (splitKey > 0) return placeSplit(rows, width, height, splitKey)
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

    /** Space takes the room of the key for other keyboards. */
    fun withoutGlobe(): KeyboardLayout {
        val row = rows.indexOfFirst { row -> row.any { it.action == KeyAction.SWITCH_IME } }
        if (row < 0) return this
        val globe = rows[row].first { it.action == KeyAction.SWITCH_IME }
        val heir = rows[row].firstOrNull { it.action == KeyAction.SPACE } ?: rows[row].firstOrNull { it.action == KeyAction.SYMBOLS } ?: return this
        val keys = (rows[row] - globe).map { if (it === heir) it.copy(weight = it.weight + globe.weight) else it }
        return KeyboardLayout(firstId, rows.mapIndexed { index, old -> if (index == row) keys else old })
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
            ":" to listOf("; ：", "； : ;"), ";" to listOf("；", ";"), "!" to listOf("！", "!"), "?" to listOf("？", "?"),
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
                listOf(Key(KeyAction.SIGNS, "", 1.5f)) + text("*\"':!?_") + Key(KeyAction.BACKSPACE, "⌫", 1.5f),
                bottomRow(Key(KeyAction.LETTERS, "ABC", 1.5f)),
            ),
        )

        private fun held(label: String, action: KeyAction, weight: Float, vararg held: String) =
            Key(action, label, weight, held.toList(), held.toList())

        private val nine = Spelling.NINE.mapIndexed { index, letters ->
            val single = letters.lowercase().map { it.toString() }
            val capitals = if (letters.length == 3) letters.map { it.toString() } else emptyList() // there is no room for more
            held(letters, KeyAction.NINE, 2.2f, "${index + 2}", *(single + capitals).toTypedArray())
        }

        /** Full Pinyin on nine keys, for large thumbs. The keys at the left offer the syllables to choose from. */
        val NineKeys = KeyboardLayout(
            firstId = 500,
            listOf(
                listOf(
                    held(",", KeyAction.READING, 1.5f, "、", "；", "：", ","), held("@", KeyAction.SEPARATOR, 2.2f, "1", "'", "#", "/", "_"),
                    nine[0], nine[1], Key(KeyAction.BACKSPACE, "⌫", 1.9f),
                ),
                listOf(held(".", KeyAction.READING, 1.5f, "……", "·", "."), nine[2], nine[3], nine[4], Key(KeyAction.CLEAR, "", 1.9f)),
                listOf(held("?", KeyAction.READING, 1.5f, "！", "?", "!"), nine[5], nine[6], nine[7], held("123", KeyAction.DIGITS, 1.9f, "0")),
                listOf(
                    Key(KeyAction.SYMBOLS, "?123", 1.5f), Key(KeyAction.SWITCH_IME, "🌐", 1.2f), Key(KeyAction.SWITCH_LANGUAGE, "中", 1.2f),
                    Key(KeyAction.SPACE, "", 4.2f), Key(KeyAction.ENTER, "⏎", 1.9f),
                ),
            ),
        )

        /** The signs of both letters in the corner, and then the letters themselves. */
        private val fourteen = Spelling.FOURTEEN.map { letters ->
            val single = letters.lowercase().map { it.toString() }
            val signs = single.mapNotNull { HELD.getValue(it).last().firstOrNull() }
            held(letters, KeyAction.NINE, 1.7f, *(signs + single + letters.map { it.toString() }).toTypedArray())
        }

        /** Full Pinyin on fourteen keys: the letters are where everyone knows them, but the keys are wider. */
        val FourteenKeys = KeyboardLayout(
            firstId = 900,
            listOf(
                listOf(held(",", KeyAction.READING, 1.5f, "、", "；", "：", ",")) + fourteen.subList(0, 5),
                listOf(held(".", KeyAction.READING, 1.5f, "……", "·", ".")) + fourteen.subList(5, 10),
                listOf(held("?", KeyAction.READING, 1.5f, "！", "?", "!")) + fourteen.subList(10, 14) + Key(KeyAction.BACKSPACE, "⌫", 1.7f),
                listOf(
                    Key(KeyAction.SYMBOLS, "?123", 1.5f), Key(KeyAction.SWITCH_IME, "🌐", 1.2f), Key(KeyAction.SWITCH_LANGUAGE, "中", 1.2f),
                    Key(KeyAction.SPACE, "", 2.9f), held("@", KeyAction.SEPARATOR, 1.5f, "'", "#", "/", "_"), Key(KeyAction.ENTER, "⏎", 1.7f),
                ),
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
    NINE_KEYS(KeyboardLayout.NineKeys),
    FOURTEEN_KEYS(KeyboardLayout.FourteenKeys),
    STROKE(StrokeKeys),
    ZHUYIN(ZhuyinKeys),
    SYMBOLS(KeyboardLayout.Symbols),
    NUMBER(KeyboardLayout.Number),
    PHONE(KeyboardLayout.Phone),
    DATE_TIME(KeyboardLayout.DateTime);

    val isPad get() = this == NUMBER || this == PHONE || this == DATE_TIME

    /** What the keys for several letters can have on this page. */
    val letterKeys get() = when (this) {
        NINE_KEYS -> Spelling.NINE
        FOURTEEN_KEYS -> Spelling.FOURTEEN
        else -> emptyList()
    }

    /** Whether the page is there both for Chinese and for English, with other signs for each. */
    val hasBothLanguages get() = this == LETTERS || this == SYMBOLS

    /** Also with a row of digits above them, which has a switch of its own. The usual symbols begin with the same row. */
    fun isUsual(rows: List<List<Key>>) = rows == usual.rows || rows == listOf(KeyboardLayout.DIGITS) + usual.rows
}

/**
 * The key under a touch. Gaps and the edges beside a short row belong to the nearest key, so no touch is lost.
 * @param reach how far away that may be: less where the keys are in two halves, with room between them
 */
fun List<PlacedKey>.keyAt(x: Float, y: Float, reach: Float = Float.MAX_VALUE): PlacedKey? {
    val rowTop = map { it.top }.distinct().let { tops -> tops.lastOrNull { it <= y } ?: tops.firstOrNull() }
    fun distanceTo(key: PlacedKey) = if (x in key.left..key.right) 0f else minOf(abs(x - key.left), abs(x - key.right))
    return filter { it.top == rowTop }.minByOrNull(::distanceTo)?.takeIf { distanceTo(it) <= reach }
}
