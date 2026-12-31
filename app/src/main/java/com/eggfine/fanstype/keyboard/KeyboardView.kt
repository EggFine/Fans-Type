package com.eggfine.fanstype.keyboard

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Insets
import android.graphics.Paint
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.accessibility.AccessibilityNodeProvider
import com.eggfine.fanstype.R
import kotlin.math.abs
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

    /**
     * Asked when a finger begins to slide along the space bar. The answer moves the cursor by a number of characters,
     * to the left when negative, or is null when the cursor has to stay.
     */
    var onSlide: () -> ((Int) -> Unit)? = { null }

    /** Whether the keys type Chinese. Changes what they show; the engine does the rest. */
    var chinese = false
        set(value) = relabel(field != value) { field = value }

    /** What Enter does in this field, such as "Search". Null when it starts a new line. */
    var enterLabel: String? = null
        set(value) = relabel(field != value) { field = value }

    /** Whether a word is being composed. Enter then only finishes the word, so it does not promise more. */
    var composing = false
        set(value) = relabel(field != value && enterLabel != null) { field = value }

    private enum class Shift { OFF, ONCE, LOCKED }

    /**
     * What a held key offers, in a row above it. The first is over the key and the others go to the side with more room,
     * in [direction]. The finger picks one by how far it moves, from where it was when the popup opened.
     */
    private class Popup(val key: PlacedKey, val options: List<String>, val direction: Int, val startX: Float) {
        var selected = 0
    }

    private var layout = KeyboardLayout.Letters

    /** The pad of a field that takes only digits. From the letters, the way to the symbols then leads back to it. */
    private var pad: KeyboardLayout? = null
    internal var keys = emptyList<PlacedKey>()
        private set

    internal val firstKeyId get() = layout.firstId
    private var shift = Shift.OFF

    /** Whether Shift is on because the text asked for a capital, and not the user. */
    private var suggested = false

    /** Whether the user has turned such a Shift off. It stays off until the text asks anew. */
    private var declined = false
    private var shiftTappedAt = 0L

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

    /** The key shown enlarged above the finger that covers it, for a moment longer than it is pressed. */
    private var enlarged: PlacedKey? = null
    private var enlargedLabel = "" // as it was when pressed: Shift may be off again
    private val shrink = Runnable {
        enlarged = null
        invalidate()
    }

    /** Set while a finger slides along the space bar, with the place where the cursor last moved. */
    private var moveCursor: ((Int) -> Unit)? = null
    private var slideX = 0f
    private var hasMovedCursor = false

    private val rowHeight = resources.getDimensionPixelSize(R.dimen.keyboard_row_height)
    private val gap = resources.getDimension(R.dimen.keyboard_key_gap)
    private val radius = resources.getDimension(R.dimen.keyboard_key_radius)
    private val letterSize = resources.getDimension(R.dimen.keyboard_letter_size)
    private val labelSize = resources.getDimension(R.dimen.keyboard_label_size)
    private val hintSize = resources.getDimension(R.dimen.keyboard_hint_size)
    private val hintInset = resources.getDimension(R.dimen.keyboard_hint_inset)
    private val popupHeight = resources.getDimension(R.dimen.candidate_bar_height)
    private val popupCellWidth = resources.getDimension(R.dimen.keyboard_popup_cell_width)
    private val slideStep = resources.getDimension(R.dimen.keyboard_slide_step)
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

    private val iconSize = resources.getDimensionPixelSize(R.dimen.keyboard_icon_size)
    private val backspaceIcon = context.getDrawable(R.drawable.ic_backspace)!!
    private val enterIcon = context.getDrawable(R.drawable.ic_enter)!!
    private val globeIcon = context.getDrawable(R.drawable.ic_globe)!!
    private val shiftIcons =
        listOf(R.drawable.ic_shift, R.drawable.ic_shift_on, R.drawable.ic_shift_locked).map { context.getDrawable(it)!! }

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
        enlarged = null
        feedback.hold(this)
        invalidate()
    }

    init {
        setBackgroundColor(context.getColor(R.color.keyboard_background))
        contentDescription = context.getString(R.string.keyboard)
    }

    fun reset(layout: KeyboardLayout) {
        cancelTouches()
        setShift(Shift.OFF)
        declined = false
        pad = layout.takeUnless { it === KeyboardLayout.Letters }
        show(layout)
    }

    /** Turns Shift on where the text needs a capital, and off again behind it, unless the user has decided otherwise. */
    fun suggestShift(on: Boolean) {
        if (!on) declined = false
        when {
            on && shift == Shift.OFF && !declined -> setShift(Shift.ONCE)
            !on && suggested && shift == Shift.ONCE -> setShift(Shift.OFF)
            else -> return
        }
        suggested = on
    }

    private inline fun relabel(changes: Boolean, change: () -> Unit) {
        change()
        if (!changes) return
        invalidate()
        accessibility.labelsChanged()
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
            val centre = (placed.left + placed.right) / 2
            val icon = iconOf(key)
            if (icon != null) {
                val left = (centre - iconSize / 2f).roundToInt()
                val top = ((placed.top + placed.bottom - iconSize) / 2).roundToInt()
                icon.setBounds(left, top, left + iconSize, top + iconSize)
                icon.draw(canvas)
            } else {
                val label = labelOf(key)
                val isLetter = label.length == 1 && key.action == KeyAction.TEXT
                drawLabel(canvas, label, centre, placed.top, placed.bottom, placed.right - placed.left, if (isLetter) letterSize else labelSize)
            }
            heldOf(key).firstOrNull()?.let {
                canvas.drawText(it, placed.right - gap - hintInset, placed.top + gap - hintPaint.ascent(), hintPaint)
            }
        }
        enlarged?.let { drawEnlarged(canvas, it) }
        popup?.let { drawPopup(canvas, it) }
    }

    /** Smaller than [size] when it would not fit, such as a dash of double width or a long name for Enter. */
    private fun drawLabel(canvas: Canvas, label: String, centre: Float, top: Float, bottom: Float, width: Float, size: Float) {
        textPaint.textSize = size
        textPaint.textSize *= minOf(1f, (width - 4 * gap) / textPaint.measureText(label).coerceAtLeast(1f))
        canvas.drawText(label, centre, (top + bottom - textPaint.ascent() - textPaint.descent()) / 2, textPaint)
    }

    /** Above the key like a popup, and like it partly outside this view for the first row. */
    private fun drawEnlarged(canvas: Canvas, key: PlacedKey) {
        val half = maxOf(popupCellWidth, key.right - key.left) / 2
        val centre = ((key.left + key.right) / 2).coerceIn(half, maxOf(half, width - half))
        val top = key.top - popupHeight
        canvas.drawRoundRect(centre - half, top + gap, centre + half, key.top + gap, radius, radius, popupPaint)
        drawLabel(canvas, enlargedLabel, centre, top + gap, key.top + gap, 2 * half, letterSize * ENLARGED)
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
            drawLabel(canvas, option, cellLeft + popupCellWidth / 2, top, top + popupHeight, popupCellWidth, letterSize)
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
        KeyAction.ENTER -> enterLabel?.takeUnless { composing } ?: context.getString(R.string.enter)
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
        // A double tap is too fast for someone who has to find the key first: three states in turn
        if (key.action == KeyAction.SHIFT) setShift(Shift.entries[(shift.ordinal + 1) % Shift.entries.size]) else send(key)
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
        slideX = x
        removeCallbacks(openPopup)
        val placed = pressed[pointer] ?: return
        val key = placed.key
        // Keys that are wider than a finger can be seen anyway
        if (feedback.enlarges && key.action == KeyAction.TEXT && key.weight <= 1f) {
            removeCallbacks(shrink)
            enlarged = placed
            enlargedLabel = labelOf(key)
        } else {
            enlarged = null
        }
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
        if (from.key.action == KeyAction.SPACE && pointer == holding && slideCursor(x)) return
        val to = keys.keyAt(x, y) ?: return
        if (from.key.action == KeyAction.BACKSPACE || to.key.action == KeyAction.BACKSPACE) return
        pressed[pointer] = to
        if (pointer != holding) return
        if (to !== from) hold(pointer, x) else holdingX = x
    }

    /** Returns whether the finger has begun to slide along the space bar. */
    private fun slideCursor(x: Float): Boolean {
        val steps = ((x - slideX) / slideStep).toInt()
        if (moveCursor == null) {
            if (steps == 0) return false
            moveCursor = onSlide() ?: return false
            slideX = x // the next step counts: a quick tap that slips a little is still a space
            hasMovedCursor = false
            feedback.step(this)
            return true
        }
        if (steps != 0) {
            slideX += steps * slideStep
            hasMovedCursor = true
            moveCursor?.invoke(steps)
            feedback.step(this)
        }
        return true
    }

    private fun release(pointer: Int) {
        val key = pressed.remove(pointer)?.key ?: return
        if (pointer == holding) {
            if (enlarged != null) postDelayed(shrink, SHRINK_DELAY_MS)
            removeCallbacks(openPopup)
            val slid = moveCursor != null && hasMovedCursor
            moveCursor = null
            if (slid) return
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
        enlarged = null
        moveCursor = null
        shiftTappedAt = 0
        removeCallbacks(shrink)
        removeCallbacks(openPopup)
        removeCallbacks(repeatBackspace)
    }

    private fun send(key: Key) {
        if (key.action != KeyAction.SHIFT) shiftTappedAt = 0 // two taps with a key between them are no double tap
        when (key.action) {
            KeyAction.SHIFT -> {
                val now = SystemClock.uptimeMillis()
                val isDoubleTap = now - shiftTappedAt < ViewConfiguration.getDoubleTapTimeout()
                shiftTappedAt = if (isDoubleTap) 0 else now
                declined = suggested && !isDoubleTap
                setShift(if (isDoubleTap) Shift.LOCKED else if (shift == Shift.OFF) Shift.ONCE else Shift.OFF)
            }
            KeyAction.SYMBOLS -> show(pad?.takeIf { layout === KeyboardLayout.Letters } ?: KeyboardLayout.Symbols)
            KeyAction.LETTERS -> show(KeyboardLayout.Letters)
            else -> {
                val text = textOf(key)
                // Before the key is typed, as the text behind it may need a capital again
                if (key.action == KeyAction.TEXT && shift == Shift.ONCE) setShift(Shift.OFF)
                onKey(key, text)
            }
        }
    }

    private fun setShift(value: Shift) {
        suggested = false
        relabel(shift != value) { shift = value }
    }

    private fun iconOf(key: Key) = when (key.action) {
        KeyAction.SHIFT -> shiftIcons[shift.ordinal]
        KeyAction.BACKSPACE -> backspaceIcon
        KeyAction.ENTER -> if (enterLabel == null || composing) enterIcon else null
        KeyAction.SWITCH_IME -> globeIcon
        else -> null
    }

    private fun labelOf(key: Key) = when {
        key.action == KeyAction.ENTER -> enterLabel ?: key.label
        key.action == KeyAction.SPACE && moveCursor != null -> "←  →"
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

        /** A quick tap would otherwise be over before the enlarged key is seen. */
        private const val SHRINK_DELAY_MS = 70L

        /** The size of an enlarged letter compared with that on the key. */
        private const val ENLARGED = 1.4f

        /** What the engine makes of these keys. */
        private val CHINESE_PUNCTUATION = mapOf(
            "," to "，", "." to "。", "?" to "？", "!" to "！", ":" to "：", ";" to "；", "(" to "（", ")" to "）", "$" to "¥",
            "_" to "——", "\"" to "“”", "'" to "‘’",
        )
    }
}
