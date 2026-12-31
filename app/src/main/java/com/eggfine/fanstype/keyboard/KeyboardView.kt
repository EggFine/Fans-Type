package com.eggfine.fanstype.keyboard

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Insets
import android.graphics.Paint
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.accessibility.AccessibilityNodeProvider
import com.eggfine.fanstype.R
import kotlin.math.roundToInt

/**
 * The whole keyboard as one view that draws its own keys. Typing touches several keys at once, and with a single
 * view there is only one place that decides which finger pressed what.
 */
@SuppressLint("ViewConstructor") // Created in code by the service only
class KeyboardView(context: Context, private val feedback: Feedback) : View(context) {
    /** Receives the key and the text it stands for, with Shift applied. */
    var onKey: (Key, String) -> Unit = { _, _ -> }

    /** Receives what was picked from a held key, to be typed exactly as it is. */
    var onSymbol: (String) -> Unit = {}

    /** Whether the keys type Chinese. Changes what they show; the engine does the rest. */
    var chinese = false
        set(value) {
            if (field == value) return
            field = value
            invalidate()
            accessibility.labelsChanged()
        }

    private enum class Shift { OFF, ONCE, LOCKED }

    /**
     * What a held key offers, in a row above it. The first is over the key and the others go to the side with more room,
     * in [direction]. The finger picks one by how far it moves, from where it was when the popup opened.
     */
    private class Popup(val key: PlacedKey, val options: List<String>, val direction: Int, val startX: Float) {
        var selected = 0
    }

    private var layout = KeyboardLayout.Letters
    internal var keys = emptyList<PlacedKey>()
        private set

    /** What a screen reader knows the first of [keys] by. Never the same for two layouts, as it remembers the keys. */
    internal val firstKeyId get() = if (layout === KeyboardLayout.Symbols) 100 else 0
    private var shift = Shift.OFF

    /** The space around the keys: a cutout, the navigation bar, or the side that one hand does not reach. */
    var insets: Insets = Insets.NONE
        set(value) {
            if (field == value) return
            field = value
            requestLayout()
        }

    private val accessibility = KeyAccessibility(this)

    /** Fingers on the keyboard that have not typed yet, by pointer id. */
    private val pressed = LinkedHashMap<Int, PlacedKey>()

    /** The finger that went down last: the only one that can hold a key, since the next finger types the keys before it. */
    private var holding = MotionEvent.INVALID_POINTER_ID
    private var holdingX = 0f
    private var popup: Popup? = null

    private val rowHeight = resources.getDimensionPixelSize(R.dimen.keyboard_row_height)
    private val gap = resources.getDimension(R.dimen.keyboard_key_gap)
    private val radius = resources.getDimension(R.dimen.keyboard_key_radius)
    private val letterSize = resources.getDimension(R.dimen.keyboard_letter_size)
    private val labelSize = resources.getDimension(R.dimen.keyboard_label_size)
    private val hintSize = resources.getDimension(R.dimen.keyboard_hint_size)
    private val hintInset = resources.getDimension(R.dimen.keyboard_hint_inset)
    private val popupHeight = resources.getDimension(R.dimen.candidate_bar_height)
    private val popupCellWidth = resources.getDimension(R.dimen.keyboard_popup_cell_width)
    private val keyColor = context.getColor(R.color.keyboard_key)
    private val specialKeyColor = context.getColor(R.color.keyboard_key_special)
    private val pressedKeyColor = context.getColor(R.color.keyboard_key_pressed)
    private val keyPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = context.getColor(R.color.keyboard_text)
        textAlign = Paint.Align.CENTER
    }
    private val hintPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = context.getColor(R.color.keyboard_hint)
        textSize = hintSize
        textAlign = Paint.Align.RIGHT
    }
    private val popupPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = keyColor
        setShadowLayer(2 * gap, 0f, gap / 2, context.getColor(R.color.keyboard_shadow))
    }

    private val repeatBackspace = object : Runnable {
        override fun run() {
            val key = pressed.values.firstOrNull { it.key.action == KeyAction.BACKSPACE } ?: return
            send(key.key)
            postDelayed(this, REPEAT_INTERVAL_MS)
        }
    }

    private val openPopup = Runnable {
        val key = pressed[holding] ?: return@Runnable
        val centre = (key.left + key.right) / 2
        popup = Popup(key, heldOf(key.key), if (centre < width / 2) 1 else -1, holdingX).also {
            for (i in it.options.indices) {
                logAsKey("HELD $i", (holdingX + i * it.direction * popupCellWidth).toInt(), ((key.top + key.bottom) / 2).toInt())
            }
        }
        feedback.hold(this)
        invalidate()
    }

    init {
        setBackgroundColor(context.getColor(R.color.keyboard_background))
        contentDescription = context.getString(R.string.keyboard)
    }

    fun reset(showSymbols: Boolean) {
        cancelTouches()
        shift = Shift.OFF
        show(if (showSymbols) KeyboardLayout.Symbols else KeyboardLayout.Letters)
    }

    private fun show(newLayout: KeyboardLayout) {
        layout = newLayout
        placeKeys()
        invalidate()
        accessibility.keysChanged()
    }

    private fun placeKeys() {
        if (width == 0) return
        // Beside a cutout in landscape the keys move inwards
        val keysWidth = (width - insets.left - insets.right).toFloat()
        keys = layout.place(keysWidth, (layout.rowCount * rowHeight).toFloat())
            .map { it.copy(left = it.left + insets.left, right = it.right + insets.left) }
        for (key in keys) {
            logAsKey(
                "${key.key.action} ${key.key.label}",
                ((key.left + key.right) / 2).toInt(), ((key.top + key.bottom) / 2).toInt(),
            )
        }
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val height = layout.rowCount * rowHeight + insets.bottom
        setMeasuredDimension(MeasureSpec.getSize(widthMeasureSpec), resolveSize(height, heightMeasureSpec))
    }

    override fun onLayout(changed: Boolean, left: Int, top: Int, right: Int, bottom: Int) = placeKeys()

    override fun onDraw(canvas: Canvas) {
        for (placed in keys) {
            val key = placed.key
            val isPressed = pressed.values.any { it === placed } || (key.action == KeyAction.SHIFT && shift != Shift.OFF)
            keyPaint.color = when {
                isPressed -> pressedKeyColor
                key.action == KeyAction.TEXT || key.action == KeyAction.SPACE -> keyColor
                else -> specialKeyColor
            }
            canvas.drawRoundRect(
                placed.left + gap, placed.top + gap, placed.right - gap, placed.bottom - gap, radius, radius, keyPaint,
            )
            val label = labelOf(key)
            textPaint.textSize =
                if (label.length > 1 || key.action == KeyAction.SWITCH_LANGUAGE) labelSize else letterSize
            val baseline = (placed.top + placed.bottom - textPaint.ascent() - textPaint.descent()) / 2
            canvas.drawText(label, (placed.left + placed.right) / 2, baseline, textPaint)
            heldOf(key).firstOrNull()?.let {
                canvas.drawText(it, placed.right - gap - hintInset, placed.top + gap - hintPaint.ascent(), hintPaint)
            }
        }
        popup?.let { drawPopup(canvas, it) }
    }

    /** Above the key, so partly outside this view when the key is in the first row: [InputView] does not clip it. */
    private fun drawPopup(canvas: Canvas, popup: Popup) {
        val span = popup.options.size * popupCellWidth
        val centre = (popup.key.left + popup.key.right) / 2
        val start = if (popup.direction > 0) centre - popupCellWidth / 2 else centre + popupCellWidth / 2 - span
        val left = start.coerceIn(0f, maxOf(0f, width - span))
        val top = popup.key.top - popupHeight
        canvas.drawRoundRect(left, top + gap, left + span, top + popupHeight - gap, radius, radius, popupPaint)
        for ((index, option) in popup.options.withIndex()) {
            val cell = if (popup.direction > 0) index else popup.options.lastIndex - index
            val cellLeft = left + cell * popupCellWidth
            if (index == popup.selected) {
                keyPaint.color = pressedKeyColor
                canvas.drawRoundRect(cellLeft, top + gap, cellLeft + popupCellWidth, top + popupHeight - gap, radius, radius, keyPaint)
            }
            textPaint.textSize = letterSize
            // A dash or an ellipsis of double width
            textPaint.textSize *= minOf(1f, (popupCellWidth - 2 * gap) / textPaint.measureText(option))
            val baseline = top + (popupHeight - textPaint.ascent() - textPaint.descent()) / 2
            canvas.drawText(option, cellLeft + popupCellWidth / 2, baseline, textPaint)
        }
    }

    internal fun heldOf(key: Key) = if (chinese) key.heldInChinese else key.held

    override fun getAccessibilityNodeProvider(): AccessibilityNodeProvider = accessibility

    override fun dispatchHoverEvent(event: MotionEvent) = accessibility.hover(event) || super.dispatchHoverEvent(event)

    /** What a screen reader says for a key. Punctuation speaks for itself. */
    internal fun describe(key: Key): String = when (key.action) {
        KeyAction.TEXT -> labelOf(key)
        KeyAction.SPACE -> context.getString(R.string.space)
        KeyAction.BACKSPACE -> context.getString(R.string.backspace)
        KeyAction.ENTER -> context.getString(R.string.enter)
        KeyAction.SHIFT -> context.getString(R.string.shift)
        KeyAction.SYMBOLS -> context.getString(R.string.symbols)
        KeyAction.LETTERS -> context.getString(R.string.letters)
        KeyAction.SWITCH_IME -> context.getString(R.string.switch_keyboard)
        KeyAction.SWITCH_LANGUAGE -> context.getString(R.string.switch_language)
    }

    /** What a screen reader says after the key while it is in effect, and again when that changes. */
    internal fun describeState(key: Key): String? = when (key.action) {
        KeyAction.SHIFT -> context.getString(
            when (shift) {
                Shift.OFF -> R.string.shift_off
                Shift.ONCE -> R.string.shift_on
                Shift.LOCKED -> R.string.shift_locked
            },
        )
        KeyAction.SWITCH_LANGUAGE -> context.getString(if (chinese) R.string.chinese else R.string.english)
        else -> null
    }

    /** Presses a key for someone who does not touch it, such as a screen reader. */
    internal fun type(key: Key) {
        feedback.press(this, key.action)
        send(key)
        invalidate()
    }

    @SuppressLint("ClickableViewAccessibility") // KeyAccessibility clicks the keys
    override fun onTouchEvent(event: MotionEvent): Boolean {
        val index = event.actionIndex
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN, MotionEvent.ACTION_POINTER_DOWN -> {
                // Fast typists press the next key before lifting the last: type in the order of pressing.
                releaseAll()
                press(event.getPointerId(index), event.getX(index), event.getY(index))
            }

            MotionEvent.ACTION_MOVE -> for (i in 0 until event.pointerCount) {
                slide(event.getPointerId(i), event.getX(i), event.getY(i))
            }

            MotionEvent.ACTION_UP, MotionEvent.ACTION_POINTER_UP -> release(event.getPointerId(index))
            MotionEvent.ACTION_CANCEL -> cancelTouches()
        }
        invalidate()
        return true
    }

    private fun press(pointer: Int, x: Float, y: Float) {
        val key = keys.keyAt(x, y) ?: return
        pressed[pointer] = key
        hold(pointer, x)
        feedback.press(this, key.key.action)
        if (key.key.action == KeyAction.BACKSPACE) {
            send(key.key)
            postDelayed(repeatBackspace, REPEAT_DELAY_MS)
        }
    }

    /** Starts the wait for a long press. */
    private fun hold(pointer: Int, x: Float) {
        holding = pointer
        holdingX = x
        removeCallbacks(openPopup)
        val key = pressed[pointer]?.key ?: return
        if (heldOf(key).isNotEmpty()) postDelayed(openPopup, ViewConfiguration.getLongPressTimeout().toLong())
    }

    /** A finger that lands slightly off can slide to the right key. Backspace has already acted, so it stays. */
    private fun slide(pointer: Int, x: Float, y: Float) {
        val open = popup
        if (open != null) {
            if (pointer != holding) return
            open.selected = ((x - open.startX) * open.direction / popupCellWidth).roundToInt().coerceIn(open.options.indices)
            return
        }
        val from = pressed[pointer] ?: return
        val to = keys.keyAt(x, y) ?: return
        if (from.key.action == KeyAction.BACKSPACE || to.key.action == KeyAction.BACKSPACE) return
        pressed[pointer] = to
        if (pointer != holding) return
        if (to !== from) hold(pointer, x) else holdingX = x
    }

    private fun release(pointer: Int) {
        val key = pressed.remove(pointer)?.key ?: return
        if (pointer == holding) {
            removeCallbacks(openPopup)
            val open = popup
            popup = null
            if (open != null) return onSymbol(open.options[open.selected])
        }
        if (key.action == KeyAction.BACKSPACE) removeCallbacks(repeatBackspace) else send(key)
    }

    private fun releaseAll() = pressed.keys.toList().forEach(::release)

    private fun cancelTouches() {
        pressed.clear()
        popup = null
        removeCallbacks(openPopup)
        removeCallbacks(repeatBackspace)
    }

    private fun send(key: Key) {
        when (key.action) {
            KeyAction.SHIFT -> shift = Shift.entries[(shift.ordinal + 1) % Shift.entries.size]
            KeyAction.SYMBOLS -> show(KeyboardLayout.Symbols)
            KeyAction.LETTERS -> show(KeyboardLayout.Letters)
            else -> {
                onKey(key, textOf(key))
                if (key.action == KeyAction.TEXT && shift == Shift.ONCE) shift = Shift.OFF
            }
        }
    }

    private fun labelOf(key: Key) = when {
        key.action == KeyAction.SHIFT && shift == Shift.LOCKED -> "⇪"
        key.action == KeyAction.SWITCH_LANGUAGE -> if (chinese) "中" else "英"
        key.action == KeyAction.TEXT && chinese -> CHINESE_PUNCTUATION[key.label] ?: textOf(key)
        else -> textOf(key)
    }

    private fun textOf(key: Key) =
        if (key.action == KeyAction.TEXT && shift != Shift.OFF) key.label.uppercase() else key.label

    override fun onDetachedFromWindow() {
        cancelTouches()
        super.onDetachedFromWindow()
    }

    companion object {
        const val TAG = "FansType"
        private const val REPEAT_DELAY_MS = 400L
        private const val REPEAT_INTERVAL_MS = 50L

        /** What the engine makes of these keys. */
        private val CHINESE_PUNCTUATION = mapOf(
            "," to "，", "." to "。", "?" to "？", "!" to "！", ":" to "：", ";" to "；", "(" to "（", ")" to "）", "$" to "¥",
            "_" to "——", "\"" to "“”", "'" to "‘’",
        )
    }
}
