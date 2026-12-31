package com.eggfine.fanstype.keyboard

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Insets
import android.graphics.Paint
import android.util.Log
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.WindowInsets
import com.eggfine.fanstype.R

/**
 * The whole keyboard as one view that draws its own keys. Typing touches several keys at once, and with a single
 * view there is only one place that decides which finger pressed what.
 */
@SuppressLint("ViewConstructor") // Created in code by the service only
class KeyboardView(context: Context) : View(context) {
    /** Receives the key and the text it stands for, with Shift applied. */
    var onKey: (Key, String) -> Unit = { _, _ -> }

    /** Whether the keys type Chinese. Changes what they show; the engine does the rest. */
    var chinese = false
        set(value) {
            if (field != value) invalidate()
            field = value
        }

    private enum class Shift { OFF, ONCE, LOCKED }

    private var layout = KeyboardLayout.Letters
    private var keys = emptyList<PlacedKey>()
    private var shift = Shift.OFF
    private var insets = Insets.NONE

    /** Fingers on the keyboard that have not typed yet, by pointer id. */
    private val pressed = LinkedHashMap<Int, PlacedKey>()

    private val rowHeight = resources.getDimensionPixelSize(R.dimen.keyboard_row_height)
    private val gap = resources.getDimension(R.dimen.keyboard_key_gap)
    private val radius = resources.getDimension(R.dimen.keyboard_key_radius)
    private val letterSize = resources.getDimension(R.dimen.keyboard_letter_size)
    private val labelSize = resources.getDimension(R.dimen.keyboard_label_size)
    private val keyColor = context.getColor(R.color.keyboard_key)
    private val specialKeyColor = context.getColor(R.color.keyboard_key_special)
    private val pressedKeyColor = context.getColor(R.color.keyboard_key_pressed)
    private val keyPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = context.getColor(R.color.keyboard_text)
        textAlign = Paint.Align.CENTER
    }

    private val repeatBackspace = object : Runnable {
        override fun run() {
            val key = pressed.values.firstOrNull { it.key.action == KeyAction.BACKSPACE } ?: return
            send(key.key)
            postDelayed(this, REPEAT_INTERVAL_MS)
        }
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
    }

    private fun placeKeys() {
        if (width == 0) return
        // Beside a cutout in landscape the keys move inwards
        val keysWidth = (width - insets.left - insets.right).toFloat()
        keys = layout.place(keysWidth, (layout.rowCount * rowHeight).toFloat())
            .map { it.copy(left = it.left + insets.left, right = it.right + insets.left) }
        // Positions only, never what is typed. Turned on by `setprop log.tag.FansType DEBUG` for tools/smoke-test.sh.
        if (Log.isLoggable(TAG, Log.DEBUG)) {
            val origin = IntArray(2).also(::getLocationOnScreen)
            for (key in keys) {
                val x = origin[0] + ((key.left + key.right) / 2).toInt()
                val y = origin[1] + ((key.top + key.bottom) / 2).toInt()
                Log.d(TAG, "key ${key.key.action} ${key.key.label} $x $y")
            }
        }
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val height = layout.rowCount * rowHeight + insets.bottom
        setMeasuredDimension(MeasureSpec.getSize(widthMeasureSpec), resolveSize(height, heightMeasureSpec))
    }

    override fun onLayout(changed: Boolean, left: Int, top: Int, right: Int, bottom: Int) = placeKeys()

    /** Apps targeting Android 15 and later draw behind the navigation bar, so the keys have to stay above it. */
    override fun onApplyWindowInsets(windowInsets: WindowInsets): WindowInsets {
        val bars = windowInsets.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout())
        if (bars != insets) {
            insets = bars
            requestLayout()
            invalidate()
        }
        return windowInsets
    }

    /** The window may have handed out its insets before this view was created, for example after a rotation. */
    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        requestApplyInsets()
    }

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
        }
    }

    @SuppressLint("ClickableViewAccessibility") // TalkBack needs a virtual view per key: on the roadmap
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
        performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
        if (key.key.action == KeyAction.BACKSPACE) {
            send(key.key)
            postDelayed(repeatBackspace, REPEAT_DELAY_MS)
        }
    }

    /** A finger that lands slightly off can slide to the right key. Backspace has already acted, so it stays. */
    private fun slide(pointer: Int, x: Float, y: Float) {
        val from = pressed[pointer] ?: return
        val to = keys.keyAt(x, y) ?: return
        if (from.key.action != KeyAction.BACKSPACE && to.key.action != KeyAction.BACKSPACE) pressed[pointer] = to
    }

    private fun release(pointer: Int) {
        val key = pressed.remove(pointer)?.key ?: return
        if (key.action == KeyAction.BACKSPACE) removeCallbacks(repeatBackspace) else send(key)
    }

    private fun releaseAll() = pressed.keys.toList().forEach(::release)

    private fun cancelTouches() {
        pressed.clear()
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
        )
    }
}
