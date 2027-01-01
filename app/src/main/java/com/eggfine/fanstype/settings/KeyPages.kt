package com.eggfine.fanstype.settings

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.dp
import com.eggfine.fanstype.R
import com.eggfine.fanstype.design.Design
import com.eggfine.fanstype.design.cut
import com.eggfine.fanstype.engine.Spelling
import com.eggfine.fanstype.keyboard.Board
import com.eggfine.fanstype.keyboard.Key
import com.eggfine.fanstype.keyboard.KeyAction
import com.eggfine.fanstype.keyboard.KeyboardLayout
import com.eggfine.fanstype.keyboard.labelOfTraditional
import com.eggfine.fanstype.keyboard.nameOf
import com.eggfine.fanstype.keyboard.pictureOf
import com.eggfine.fanstype.keyboard.signBoard
import kotlin.math.roundToInt
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.preference.ArrowPreference
import top.yukonga.miuix.kmp.preference.OverlayDropdownPreference
import top.yukonga.miuix.kmp.preference.SliderPreference
import top.yukonga.miuix.kmp.preference.SwitchPreference
import top.yukonga.miuix.kmp.theme.MiuixTheme

/** What a key can do, as it is called on the pages. */
internal val KeyAction.title
    @StringRes get() = when (this) {
        KeyAction.TEXT -> R.string.action_text
        KeyAction.SPACE -> R.string.space
        KeyAction.BACKSPACE -> R.string.backspace
        KeyAction.ENTER -> R.string.enter
        KeyAction.SHIFT -> R.string.shift
        KeyAction.SYMBOLS -> R.string.symbols
        KeyAction.LETTERS -> R.string.letters
        KeyAction.SWITCH_IME -> R.string.switch_keyboard
        KeyAction.SWITCH_LANGUAGE -> R.string.switch_language
        KeyAction.LEFT -> R.string.cursor_left
        KeyAction.RIGHT -> R.string.cursor_right
        KeyAction.HIDE -> R.string.hide_keyboard
        KeyAction.ONE_HANDED -> R.string.one_handed
        KeyAction.FLOATING -> R.string.floating_keyboard
        KeyAction.SPLIT -> R.string.split_keyboard
        KeyAction.SETTINGS -> R.string.open_settings
        KeyAction.NINE -> R.string.action_nine
        KeyAction.READING -> R.string.action_reading
        KeyAction.SEPARATOR -> R.string.action_separator
        KeyAction.CLEAR -> R.string.action_clear
        KeyAction.DIGITS -> R.string.numbers
        KeyAction.SIGNS -> R.string.all_signs
        KeyAction.EDITING -> R.string.editing
        KeyAction.VOICE -> R.string.action_voice
        else -> nameOf(this)!!
    }

private val Board.title
    @StringRes get() = when (this) {
        Board.LETTERS -> R.string.letters
        Board.NINE_KEYS -> R.string.nine_keys
        Board.FOURTEEN_KEYS -> R.string.fourteen_keys
        Board.STROKE -> R.string.stroke
        Board.ZHUYIN -> R.string.zhuyin
        Board.SYMBOLS -> R.string.symbols
        Board.NUMBER -> R.string.numbers
        Board.PHONE -> R.string.phone
        Board.DATE_TIME -> R.string.date
    }

/** What the usual keys for these show; the others have a picture or a name. */
private fun labelOf(action: KeyAction, board: Board) = when (action) {
    KeyAction.SYMBOLS -> "?123"
    KeyAction.LETTERS -> "ABC"
    KeyAction.DIGITS -> "123"
    KeyAction.NINE -> board.letterKeys.firstOrNull() ?: Spelling.NINE.first()
    KeyAction.TEXT, KeyAction.READING, KeyAction.SEPARATOR -> "，"
    else -> ""
}

/** What the preview shows beside the keys, such as the names of the strokes. */
private fun spellingOf(board: Board) = Spelling.entries.find { it.signBoard == board } ?: Spelling.FULL

/** The user picks a key on the keyboard and changes it below. */
@Composable
internal fun KeysPage(settings: SettingsState, onBack: () -> Unit) {
    val design = settings.design
    var board by rememberSaveable { mutableStateOf(Board.LETTERS) }
    var picked by rememberSaveable { mutableStateOf<Int?>(null) }
    val rows = design.rows(board)

    fun change(new: List<List<Key>>, pick: Int?) {
        settings.change(design.with(board, new))
        picked = pick
    }

    val position = picked?.let { positionOf(rows, it) }
    SettingsPage(
        stringResource(R.string.layout), onBack,
        onReset = { change(board.usual.rows, null) },
        pinned = { KeyboardPreview(settings, board = board, spelling = spellingOf(board), picked = picked ?: -1, onPick = { picked = it.takeUnless { it == picked } }) },
    ) {
        Group {
            Tabs(Board.entries.map { stringResource(it.title) }, board.ordinal) {
                board = Board.entries[it]
                picked = null
            }
            if (board.isPad) Note(stringResource(R.string.pad_hint))
            if (board == Board.NINE_KEYS) Note(stringResource(R.string.nine_hint))
            if (board == Board.FOURTEEN_KEYS) Note(stringResource(R.string.fourteen_hint))
            if (board == Board.STROKE || board == Board.ZHUYIN) Note(stringResource(R.string.signs_hint))
        }
        if (position == null) {
            Group {
                Note(stringResource(R.string.pick_hint))
                if (board == Board.LETTERS) {
                    val hasDigits = rows.first() == KeyboardLayout.DIGITS
                    SwitchPreference(
                        hasDigits, { change(if (it) listOf(KeyboardLayout.DIGITS) + rows else rows.drop(1), null) },
                        stringResource(R.string.digit_row), enabled = hasDigits || rows.size < Design.MAX_ROWS,
                    )
                }
                ArrowPreference(
                    stringResource(R.string.add_row), enabled = rows.size < Design.MAX_ROWS,
                    onClick = { change(rows + listOf(listOf(Key(KeyAction.TEXT, labelOf(KeyAction.TEXT, board)))), rows.sumOf { it.size }) },
                )
            }
        } else {
            val (row, column) = position
            KeyEditor(
                rows[row][column], board,
                onChange = { change(rows.replacing(row) { keys -> keys.replacing(column) { _ -> it } }, picked) },
                canGoLeft = column > 0 || row > 0,
                canGoRight = column < rows[row].lastIndex || row < rows.lastIndex,
                canAdd = rows[row].size < Design.MAX_KEYS_IN_ROW,
                onMove = { step -> rows.moving(row, column, step).let { (moved, at) -> change(moved, at) } },
                onAdd = {
                    val added = rows[row].toMutableList().apply { add(column + 1, Key(KeyAction.TEXT, labelOf(KeyAction.TEXT, board))) }
                    change(rows.replacing(row) { added }, picked!! + 1)
                },
                onRemove = { change(rows.replacing(row) { keys -> keys.filterIndexed { index, _ -> index != column } }, null) },
            )
        }
    }
}

private fun <T> List<T>.replacing(index: Int, new: (T) -> T) = mapIndexed { i, item -> if (i == index) new(item) else item }

/** Row and column of the key at this position, counted through all rows. */
internal fun positionOf(rows: List<List<Key>>, index: Int): Pair<Int, Int>? {
    var left = index
    for ((row, keys) in rows.withIndex()) {
        if (left in keys.indices) return row to left
        left -= keys.size
    }
    return null
}

/** Moves a key by one place, at the edge of a row into the next one, and returns its new position as well. */
internal fun List<List<Key>>.moving(row: Int, column: Int, step: Int): Pair<List<List<Key>>, Int> {
    val rows = map { it.toMutableList() }
    val key = rows[row].removeAt(column)
    var toRow = row
    var toColumn = column + step
    if (toColumn < 0) {
        toRow--
        toColumn = rows[toRow].size
    } else if (toColumn > rows[row].size) {
        toRow++
        toColumn = 0
    }
    if (rows[toRow].size >= Design.MAX_KEYS_IN_ROW) return this to take(row).sumOf { it.size } + column
    rows[toRow].add(toColumn, key)
    // The row it came from may be empty now
    return rows.filter { it.isNotEmpty() } to rows.take(toRow).sumOf { it.size } + toColumn
}

@Composable
private fun KeyEditor(
    key: Key, board: Board, onChange: (Key) -> Unit, canGoLeft: Boolean, canGoRight: Boolean, canAdd: Boolean,
    onMove: (Int) -> Unit, onAdd: () -> Unit, onRemove: () -> Unit,
) {
    Group {
        KeyRows(key, board, onChange)
        val (least, most) = Design.WIDTHS.start to Design.WIDTHS.endInclusive
        // Steps of a tenth of a letter
        var width by remember(key) { mutableStateOf(key.weight) }
        SliderPreference(
            width, { width = (it * 10).roundToInt() / 10f }, title = stringResource(R.string.key_width),
            valueText = "%.1f".format(width), valueRange = least..most, onValueChangeFinished = { onChange(key.copy(weight = width)) },
        )
    }
    Group {
        BasicComponent(
            title = stringResource(R.string.move_key),
            endActions = {
                PageButton(R.drawable.ic_expand, stringResource(R.string.move_left), rotation = 90f, enabled = canGoLeft) { onMove(-1) }
                PageButton(R.drawable.ic_expand, stringResource(R.string.move_right), rotation = -90f, enabled = canGoRight) { onMove(1) }
            },
        )
        ArrowPreference(stringResource(R.string.add_key), enabled = canAdd, onClick = onAdd)
        ArrowPreference(stringResource(R.string.remove_key), onClick = onRemove)
    }
}

/** What a key types and offers when held. */
@Composable
private fun KeyRows(key: Key, board: Board, onChange: (Key) -> Unit) {
    val hasChinese = board.hasBothLanguages
    var asks by rememberSaveable { mutableStateOf<KeyText?>(null) }
    // Several letters on a key mean nothing on the other pages
    val actions = KeyAction.entries.filter { it != KeyAction.NINE || board.letterKeys.isNotEmpty() || key.action == it }
    OverlayDropdownPreference(
        actions.map { stringResource(it.title) }, actions.indexOf(key.action), stringResource(R.string.key_action),
        onSelectedIndexChange = {
            val action = actions[it]
            // The width stays, but nothing else has a meaning for another action
            if (action != key.action) onChange(Key(action, labelOf(action, board), key.weight))
        },
    )
    if (key.action == KeyAction.NINE) {
        val letterKeys = board.letterKeys.ifEmpty { Spelling.NINE }
        OverlayDropdownPreference(
            letterKeys, letterKeys.indexOf(key.label), stringResource(R.string.key_letters),
            onSelectedIndexChange = { onChange(key.copy(label = letterKeys[it])) },
        )
    }
    if (key.action.typesLabel) ArrowPreference(stringResource(R.string.key_text), summary = key.label, onClick = { asks = KeyText.TAP })
    if (key.action.typesLabel || key.action == KeyAction.NINE || key.action == KeyAction.DIGITS) {
        if (hasChinese) ArrowPreference(
            stringResource(R.string.held_chinese), summary = key.heldInChinese.joinToString(" ").ifEmpty { stringResource(R.string.nothing) },
            onClick = { asks = KeyText.HELD_IN_CHINESE },
        )
        ArrowPreference(
            stringResource(if (hasChinese) R.string.held_english else R.string.held), summary = key.held.joinToString(" ").ifEmpty { stringResource(R.string.nothing) },
            onClick = { asks = KeyText.HELD },
        )
    }
    val asked = asks ?: return
    TextDialog(
        stringResource(if (asked == KeyText.HELD && !hasChinese) R.string.held else asked.title),
        stringResource(if (asked == KeyText.TAP) R.string.key_text_hint else R.string.held_hint),
        when (asked) {
            KeyText.TAP -> key.label
            KeyText.HELD -> key.held.joinToString(" ")
            KeyText.HELD_IN_CHINESE -> key.heldInChinese.joinToString(" ")
        },
        onDismiss = { asks = null },
        isValid = { asked != KeyText.TAP || it.isNotBlank() },
    ) { text ->
        asks = null
        val held = text.split(' ', '\u3000').filter { it.isNotEmpty() }.map { it.cut() }.distinct().take(Design.MAX_HELD)
        onChange(
            when (asked) {
                KeyText.TAP -> key.copy(label = text.cut())
                KeyText.HELD -> key.copy(held = held, heldInChinese = if (hasChinese) key.heldInChinese else held)
                KeyText.HELD_IN_CHINESE -> key.copy(heldInChinese = held)
            },
        )
    }
}

private enum class KeyText(@param:StringRes val title: Int) { TAP(R.string.key_text), HELD(R.string.held_english), HELD_IN_CHINESE(R.string.held_chinese) }

/** The buttons above the keys while there are no candidates. */
@Composable
internal fun ToolsPage(settings: SettingsState, onBack: () -> Unit) {
    val design = settings.design
    val tools = design.tools
    var asksForPhrase by rememberSaveable { mutableStateOf(false) }
    fun change(new: List<Key>) = settings.change(design.copy(tools = new))
    SettingsPage(
        stringResource(R.string.tools), onBack, onReset = { change(Design().tools) },
        pinned = { KeyboardPreview(settings, words = emptyList()) },
    ) {
        Group(stringResource(R.string.tools_shown)) {
            if (tools.isEmpty()) Note(stringResource(R.string.no_tools))
            tools.forEachIndexed { index, tool ->
                val name = if (tool.action == KeyAction.TEXT) tool.label else stringResource(tool.action.title)
                BasicComponent(
                    title = name,
                    startAction = { ToolPicture(tool.action) },
                    endActions = {
                        PageButton(R.drawable.ic_expand, stringResource(R.string.move_left), rotation = 180f, enabled = index > 0) { change(tools.swapping(index, index - 1)) }
                        PageButton(R.drawable.ic_expand, stringResource(R.string.move_right), enabled = index < tools.lastIndex) { change(tools.swapping(index, index + 1)) }
                        PageButton(R.drawable.ic_close, stringResource(R.string.remove)) { change(tools - tool) }
                    },
                )
            }
        }
        val isFull = tools.size >= Design.MAX_TOOLS
        Group(stringResource(R.string.tools_available)) {
            for (action in TOOLS) {
                if (tools.any { it.action == action }) continue
                ArrowPreference(
                    stringResource(action.title), startAction = { ToolPicture(action, !isFull) }, enabled = !isFull, onClick = { change(tools + Key(action, "")) },
                )
            }
            ArrowPreference(stringResource(R.string.phrase), summary = stringResource(R.string.phrase_summary), enabled = !isFull, onClick = { asksForPhrase = true })
        }
        if (asksForPhrase) {
            TextDialog(stringResource(R.string.phrase), null, "", { asksForPhrase = false }, String::isNotBlank) { text ->
                asksForPhrase = false
                val phrase = Key(KeyAction.TEXT, text.cut())
                if (phrase !in tools) change(tools + phrase)
            }
        }
    }
}

/** What the button shows, or an empty place of the same width for one with a phrase on it. */
@Composable
private fun ToolPicture(action: KeyAction, enabled: Boolean = true) = Box(Modifier.padding(end = 14.dp).size(24.dp), contentAlignment = Alignment.Center) {
    val color = MiuixTheme.colorScheme.onSurface.let { if (enabled) it else it.copy(alpha = 0.3f) }
    val picture = pictureOf(action)
    if (picture != null) Icon(painterResource(picture), null, tint = color)
    if (action == KeyAction.TRADITIONAL) Text(labelOfTraditional(true), Modifier.clearAndSetSemantics {}, color = color, style = MiuixTheme.textStyles.body1)
}

private fun <T> List<T>.swapping(a: Int, b: Int) = toMutableList().also { it[a] = this[b]; it[b] = this[a] }

private val TOOLS = listOf(
    KeyAction.MORE, KeyAction.EMOJI, KeyAction.SIGNS, KeyAction.CLIPBOARD, KeyAction.PHRASES, KeyAction.EDITING, KeyAction.VOICE, KeyAction.SELECT_ALL, KeyAction.COPY, KeyAction.CUT, KeyAction.PASTE, KeyAction.UNDO, KeyAction.LEFT, KeyAction.RIGHT, KeyAction.TRADITIONAL, KeyAction.ONE_HANDED,
    KeyAction.FLOATING, KeyAction.SPLIT,
    KeyAction.SETTINGS, KeyAction.HIDE,
)
