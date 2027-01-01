package com.eggfine.fanstype.keyboard

import android.content.Context
import kotlin.math.abs

/**
 * Whether the keys can be in two halves, in dp of the width of the screen. From 600 on a letter key is at least as wide
 * as on a phone held upright, with a gap of two keys or more. That is a tablet, an unfolded phone, or one held sideways.
 */
private const val LEAST_WIDTH = 600

/** How wide a letter key is then: of the whole width, and at most in dp, or the thumbs would not reach the inner ones. */
private const val KEY_SHARE = 0.075f
private const val WIDEST_KEY = 60f

// In units of one letter key
private const val USUAL_HALF = KeyboardLayout.COLUMNS / 2f
private const val WIDEST_HALF = 6f
private const val LEAST_SPACE = 1.5f
private const val MARGIN = 0.5f

/** How far beside a key a touch still counts for it. */
internal const val SPLIT_REACH = 0.6f

internal fun canSplit(context: Context) = context.resources.configuration.screenWidthDp >= LEAST_WIDTH

/** The width of a letter key in dp, where the keys have [width] dp to themselves. */
internal fun splitKeyWidth(width: Float) = minOf(width * KEY_SHARE, WIDEST_KEY)

/**
 * The same keys as on the whole keyboard, one half at each edge. Columns stay columns: where a row is too long for a
 * thumb, that half of all rows gets narrower.
 * @param keyWidth the width of a letter key
 */
internal fun placeSplit(rows: List<List<Key>>, width: Float, height: Float, keyWidth: Float): List<PlacedKey> {
    val rowHeight = height / rows.size
    val halves = rows.map(::splitRow)
    val margins = rows.map { ((KeyboardLayout.COLUMNS - it.units) / 2).coerceIn(0f, MARGIN) }
    fun unitOf(half: (Pair<List<Key>, List<Key>>) -> List<Key>) =
        keyWidth * minOf(1f, WIDEST_HALF / halves.zip(margins).maxOf { (keys, margin) -> margin + half(keys).units })
    val leftUnit = unitOf { it.first }
    val rightUnit = unitOf { it.second }
    return halves.flatMapIndexed { row, (left, right) ->
        fun place(keys: List<Key>, start: Float, unit: Float): List<PlacedKey> {
            var x = start
            return keys.map { key ->
                val from = x
                x += key.weight * unit
                PlacedKey(key, from, row * rowHeight, x, (row + 1) * rowHeight)
            }
        }
        place(left, margins[row] * leftUnit, leftUnit) + place(right, width - (margins[row] + right.units) * rightUnit, rightUnit)
    }
}

/** Cuts a row near its middle, or at Space, which both halves get. The large digits stay together. */
internal fun splitRow(keys: List<Key>): Pair<List<Key>, List<Key>> {
    val space = keys.singleOrNull { it.action == KeyAction.SPACE }
    if (space != null) {
        val before = keys.takeWhile { it !== space }
        val after = keys.drop(before.size + 1)
        fun beside(others: List<Key>) = space.copy(weight = maxOf(USUAL_HALF - others.units, LEAST_SPACE))
        if (maxOf(before.units, after.units) + LEAST_SPACE <= WIDEST_HALF) return before + beside(before) to listOf(beside(after)) + after
    }
    val middle = keys.units / 2
    val isPad = keys.count(::isDigit) in 2..3
    // Of two places that are equally near the later one, as the left hand also types G and V
    val cut = (keys.size - 1 downTo 1).filterNot { isPad && isDigit(keys[it - 1]) && isDigit(keys[it]) }
        .minByOrNull { abs(keys.take(it).units - middle) } ?: keys.size
    val left = keys.take(cut)
    val right = keys.drop(cut)
    fun List<Key>.hasSpace() = any { it.action == KeyAction.SPACE }
    return when {
        left.hasSpace() == right.hasSpace() -> left to right
        left.hasSpace() -> left to listOf(Key(KeyAction.SPACE, "", LEAST_SPACE)) + right
        else -> left + Key(KeyAction.SPACE, "", LEAST_SPACE) to right
    }
}

private fun isDigit(key: Key) = key.action == KeyAction.TEXT && key.label.singleOrNull()?.isDigit() == true

private val List<Key>.units get() = sumOf { it.weight.toDouble() }.toFloat()
