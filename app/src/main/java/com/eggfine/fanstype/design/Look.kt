package com.eggfine.fanstype.design

import android.content.Context
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Typeface
import com.eggfine.fanstype.R
import com.eggfine.fanstype.keyboard.Board
import com.eggfine.fanstype.keyboard.KeyboardLayout
import kotlin.math.roundToInt

/** A [Design] worked out for the screen as it is now: colours as they are drawn, and sizes in pixels. */
class Look(context: Context, val design: Design, isDark: Boolean = design.isDark(context)) {
    private val palette = if (isDark) design.dark else design.light
    private val density = context.resources.displayMetrics.density
    private val isLandscape = context.resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE

    val picture: Bitmap? = DesignFiles(context).picture(design)
    val font: Typeface? = DesignFiles(context).font(design)

    val background = palette[Shade.BACKGROUND]
    val key = translucent(palette[Shade.KEY])
    val special = translucent(palette[Shade.SPECIAL])
    val pressed = palette[Shade.PRESSED]
    val text = palette[Shade.TEXT]
    val hint = palette[Shade.HINT]
    val first = palette[Shade.FIRST]
    val outline = palette[Shade.OUTLINE]

    /** Shown above other keys, so nothing may shine through. */
    val popup = palette[Shade.KEY]

    /** The background colour over the picture. */
    val veil = background and 0xffffff or (design[Amount.VEIL] * 255 / 100 shl 24)

    /** The bar below the keys has black buttons on a light keyboard, whatever the system's own colours are. */
    val isBackgroundLight = Color.luminance(background) > 0.4f

    // Lower sideways, where the keyboard would leave no room for the text
    val barHeight = (px(Amount.BAR_HEIGHT) * if (isLandscape) LANDSCAPE_BAR else 1f).roundToInt()
    val bottom = if (isLandscape) 0 else px(Amount.BOTTOM)
    val gapX = design[Amount.GAP_X] * density
    val gapY = design[Amount.GAP_Y] * density
    val radius = design[Amount.RADIUS] * density
    val outlineWidth = design[Amount.OUTLINE] * density
    val slideStep = design[Amount.SLIDE_STEP] * density
    val letterSize = scaled(context, R.dimen.keyboard_letter_size, Amount.LETTER_SIZE)
    val labelSize = scaled(context, R.dimen.keyboard_label_size, Amount.LETTER_SIZE)
    val hintSize = scaled(context, R.dimen.keyboard_hint_size, Amount.HINT_SIZE)
    val candidateSize = scaled(context, R.dimen.candidate_text_size, Amount.CANDIDATE_SIZE)

    private val layouts = Board.entries.associateWith { KeyboardLayout(it.usual.firstId, design.rows(it)) }

    /** Seven high rows would push the last ones off the screen, and the text with them. */
    private val pages = PageHeights(
        rowHeight = px(if (isLandscape) Amount.ROW_HEIGHT_LANDSCAPE else Amount.ROW_HEIGHT),
        letterRows = design.rows(Board.LETTERS).size,
        room = (context.resources.configuration.screenHeightDp * density * if (isLandscape) MOST_LANDSCAPE else MOST).toInt() - barHeight - bottom,
        least = (LEAST_ROW * density).roundToInt(),
    )

    /** The same object every time. */
    fun layoutOf(board: Board) = layouts.getValue(board)

    fun heightOf(page: KeyboardLayout) = pages.of(page.rowCount)

    private fun px(amount: Amount) = (design[amount] * density).roundToInt()

    private fun scaled(context: Context, size: Int, amount: Amount) = context.resources.getDimension(size) * design[amount] / 100

    private fun translucent(color: Int) = color and 0xffffff or (design[Amount.OPACITY] * 255 / 100 shl 24)

    private companion object {
        const val LANDSCAPE_BAR = 38f / 46

        /** How much of the screen the keyboard may take, without the navigation bar below it. */
        const val MOST = 0.65f
        const val MOST_LANDSCAPE = 0.75f

        /** In dp. A finger does not hit lower rows. */
        const val LEAST_ROW = 36
    }
}

/**
 * The heights of the pages of keys, in pixels.
 * @param rowHeight as the user wants it
 * @param room what the screen has for the keys
 * @param least what a row should have on every page
 */
internal class PageHeights(rowHeight: Int, letterRows: Int, room: Int, least: Int) {
    private val most = maxOf(room, letterRows * least / 2)
    private val letters = minOf(letterRows * rowHeight, most)
    private val lowestRow = minOf(least, rowHeight)

    /** That of the letters, so that the text above does not jump. Higher only for a page whose rows would get too low. */
    fun of(rowCount: Int) = maxOf(letters, minOf(rowCount * lowestRow, most))
}

fun Design.isDark(context: Context) = when (mode) {
    Mode.LIGHT -> false
    Mode.DARK -> true
    Mode.SYSTEM -> context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES
}
