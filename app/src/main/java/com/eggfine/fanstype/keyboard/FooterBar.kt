package com.eggfine.fanstype.keyboard

import android.annotation.SuppressLint
import android.content.Context
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.widget.FrameLayout
import android.widget.ImageButton
import com.eggfine.fanstype.R
import com.eggfine.fanstype.design.Look

/** The buttons at both sides of the gesture line, which has the place below the keys to itself otherwise. */
@SuppressLint("ViewConstructor") // Created in code by InputView only
class FooterBar(
    context: Context,
    private val look: Look,
    /** Like [KeyboardView.onSlide]. */
    private val onSlide: () -> ((Int) -> Unit)?,
    onTool: (Key) -> Unit,
    private val feedback: Feedback,
) : FrameLayout(context) {
    private val footer = look.design.footer
    private val left = footer.left?.let { button(it, onTool) }
    private val right = footer.right?.let { button(it, onTool) }

    private var moveCursor: ((Int) -> Unit)? = null
    private var slideX = 0f
    private var finger = MotionEvent.INVALID_POINTER_ID

    init {
        val size = resources.getDimensionPixelSize(R.dimen.footer_button_size)
        val margin = resources.getDimensionPixelSize(R.dimen.footer_button_margin) // the corners of the screen are round
        @SuppressLint("RtlHardcoded") // the user has chosen what is at the left
        left?.let { addView(it, LayoutParams(size, size, Gravity.LEFT or Gravity.CENTER_VERTICAL).apply { leftMargin = margin }) }
        @SuppressLint("RtlHardcoded")
        right?.let { addView(it, LayoutParams(size, size, Gravity.RIGHT or Gravity.CENTER_VERTICAL).apply { rightMargin = margin }) }
    }

    /** Whether the system's list of keyboards can be opened here, so that no key is needed for it. */
    val switchesKeyboard get() = footer.left == KeyAction.SWITCH_IME || footer.right == KeyAction.SWITCH_IME

    private fun button(action: KeyAction, onTool: (Key) -> Unit): ImageButton {
        val title = if (action == KeyAction.SWITCH_IME) R.string.switch_keyboard else nameOf(action)!!
        return panelButton(context, look, pictureOf(action)!!, title, feedback, action) { onTool(Key(action, "")) }
    }

    override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
        super.onLayout(changed, l, t, r, b)
        left?.logAsKey("FOOT LEFT")
        right?.logAsKey("FOOT RIGHT")
    }

    /** Between the buttons a finger moves the cursor. A tap there does nothing, and does not reach the nearest key. */
    @SuppressLint("ClickableViewAccessibility") // there are arrows to press on the panel for editing
    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                finger = event.getPointerId(0)
                slideX = event.x
            }
            // Only the first finger, also when another one stays longer
            MotionEvent.ACTION_MOVE -> event.findPointerIndex(finger).let { if (footer.slides && it >= 0) slide(event.getX(it)) }
            // The next finger may get the same number
            MotionEvent.ACTION_POINTER_UP -> if (event.getPointerId(event.actionIndex) == finger) letGo()
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> letGo()
        }
        return true
    }

    private fun letGo() {
        finger = MotionEvent.INVALID_POINTER_ID
        moveCursor = null
    }

    private fun slide(x: Float) {
        val steps = ((x - slideX) / look.slideStep).toInt()
        if (steps == 0) return
        val move = moveCursor
        if (move == null) {
            // The next step counts: this may still become the system's own gesture
            moveCursor = onSlide() ?: return
            slideX = x
        } else {
            slideX += steps * look.slideStep
            move(steps)
        }
        feedback.step(this)
    }

    override fun onVisibilityChanged(changedView: View, visibility: Int) {
        super.onVisibilityChanged(changedView, visibility)
        if (visibility != VISIBLE) letGo()
    }

    companion object {
        /** The place below the keys, of which the system keeps [line] for its gesture line. */
        fun heightFor(context: Context, line: Int) = maxOf(context.resources.getDimensionPixelSize(R.dimen.footer_height), line)
    }
}
