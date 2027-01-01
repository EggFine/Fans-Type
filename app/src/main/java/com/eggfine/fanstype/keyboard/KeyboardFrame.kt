package com.eggfine.fanstype.keyboard

import android.annotation.SuppressLint
import android.content.Context
import android.content.res.Configuration
import android.graphics.Insets
import android.graphics.Rect
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup
import android.view.WindowInsets
import android.view.WindowManager
import android.widget.FrameLayout
import com.eggfine.fanstype.R
import com.eggfine.fanstype.design.Look
import com.eggfine.fanstype.settings.Form
import com.eggfine.fanstype.settings.Preferences
import java.text.NumberFormat
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Puts the [input] in its place: along the bottom of the screen, or on a card that floats over the app. The window then
 * covers the screen from the first layout on, and [cardInWindow] is the only part of it that takes touches.
 */
@SuppressLint("ViewConstructor") // Created in code by the service only
class KeyboardFrame(
    context: Context, private val look: Look, private val preferences: Preferences, private val input: InputView, feedback: Feedback,
) : ViewGroup(context) {
    var form = Form.DOCKED
        set(value) {
            input.keyboard.isSplit = value == Form.SPLIT
            if (field == value) return
            field = value
            input.floats = floats
            card.dress()
            requestLayout()
        }
    private val floats get() = form == Form.FLOATING

    private val density = resources.displayMetrics.density
    private val isUpright = resources.configuration.orientation == Configuration.ORIENTATION_PORTRAIT
    private val margin = resources.getDimensionPixelSize(R.dimen.float_margin)
    private val handleHeight = resources.getDimensionPixelSize(R.dimen.float_handle_height)
    private val handle = Handle(feedback)
    private val card = Card()

    /** At the edges of the window. The top of the window is below the status bar, the other sides are those of the screen. */
    private var inTheWay = context.getSystemService(WindowManager::class.java).currentWindowMetrics.windowInsets
        .getInsetsIgnoringVisibility(IN_THE_WAY).let { Insets.of(it.left, 0, it.right, it.bottom) }

    /** Where the card may be. */
    private val room = Rect()

    /** How wide the user has made the card, or 0 for as wide as usual. */
    private var chosenWidth = preferences.floatWidth(isUpright) * density

    init {
        // The keys of a connected keyboard go to the app. Without this, Android can mark a part of the keyboard in grey as what they go to.
        descendantFocusability = FOCUS_BLOCK_DESCENDANTS
        addView(card)
    }

    /** What the user can touch, or null while the keyboard does not float. */
    fun cardInWindow(): Rect? {
        if (!floats) return null
        val (x, y) = IntArray(2).also(::getLocationInWindow)
        val left = x + card.translationX.roundToInt()
        val top = y + card.translationY.roundToInt()
        return Rect(left, top, left + card.width, top + card.height)
    }

    override fun onApplyWindowInsets(insets: WindowInsets): WindowInsets {
        val before = inTheWay
        // A window without a height has nothing in the way. InputView asks again after the first layout.
        inTheWay = insets.getInsets(IN_THE_WAY).let { if (isLaidOut) it else Insets.max(it, before) }
        if (floats && inTheWay != before) post(::requestLayout)
        return insets
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        if (!floats) {
            card.measure(widthMeasureSpec, heightMeasureSpec)
            return setMeasuredDimension(card.measuredWidth, card.measuredHeight)
        }
        val width = MeasureSpec.getSize(widthMeasureSpec)
        val height = MeasureSpec.getSize(heightMeasureSpec)
        room.set(inTheWay.left + margin, inTheWay.top + margin, width - inTheWay.right - margin, height - inTheWay.bottom - margin)
        card.measure(MeasureSpec.makeMeasureSpec(room.width(), MeasureSpec.AT_MOST), MeasureSpec.makeMeasureSpec(room.height(), MeasureSpec.AT_MOST))
        setMeasuredDimension(width, height)
    }

    override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
        val isDragged = floats && handle.isDragged
        if (!isDragged) { // before the keys are laid out, which log where they are
            val (x, y) = if (floats) preferences.floatsAt(isUpright) else 0f to 0f
            card.translationX = if (floats) startOf(x, room.left, room.right, card.measuredWidth).toFloat() else 0f
            card.translationY = if (floats) startOf(y, room.top, room.bottom, card.measuredHeight).toFloat() else 0f
        }
        card.layout(0, 0, card.measuredWidth, card.measuredHeight)
        if (isDragged) return moveTo(card.translationX, card.translationY)
        if (floats) handle.log()
    }

    private fun moveTo(x: Float, y: Float) {
        card.translationX = x.coerceIn(room.left.toFloat(), maxOf(room.left, room.right - card.width).toFloat())
        card.translationY = y.coerceIn(room.top.toFloat(), maxOf(room.top, room.bottom - card.height).toFloat())
    }

    /** As parts of the room, so that it is at the same edge when the screen gets another size. */
    private fun keepPlace() {
        val (x, y) = preferences.floatsAt(isUpright)
        // A card that fills the room is at no side. Made smaller, it goes back to the one where it was.
        fun share(start: Float, from: Int, to: Int, size: Int, last: Float) = if (to - from - size < LITTLE * density) last else shareOf(start, from, to, size)
        preferences.keepFloatsAt(
            isUpright, share(card.translationX, room.left, room.right, card.width, x) to share(card.translationY, room.top, room.bottom, card.height, y),
        )
        input.keyboard.requestLayout() // the system asks anew which part takes touches
    }

    /** The scale for a card that is to be [chosen] wide, as the keys were last laid out. */
    private fun scaleFor(chosen: Float) = floatScale(
        input.measuredWidth, input.measuredHeight, room.width(), room.height() - handleHeight, (WIDEST * density).toInt(), isUpright, chosen, NARROWEST * density,
    )

    /** It stays at the part of the room where it is, so it grows to where there is room. */
    private fun resize(width: Float) {
        chosenWidth = if (width > 0) widthFor(width) else 0f
        card.requestLayout()
    }

    private fun widthFor(chosen: Float) = input.measuredWidth * scaleFor(chosen)

    private fun keepSize() {
        preferences.keepFloatWidth(isUpright, chosenWidth / density)
        input.keyboard.requestLayout() // as in keepPlace
    }

    /** The keyboard, and while it floats the handle below it. It is laid out like on a phone and then drawn in another size, with everything on it. */
    private inner class Card : ViewGroup(context) {
        init {
            addView(input)
            addView(handle)
            dress()
        }

        fun dress() {
            handle.visibility = if (floats) VISIBLE else GONE
            clipToOutline = floats
            elevation = if (floats) resources.getDimension(R.dimen.float_elevation) else 0f
            val radius = maxOf(resources.getDimension(R.dimen.float_radius), look.corners)
            background = if (floats) GradientDrawable().apply { cornerRadius = radius; setColor(look.background) } else null
            foreground = if (!floats) null else GradientDrawable().apply {
                cornerRadius = radius
                setStroke(maxOf(1, density.roundToInt()), look.text and 0xffffff or EDGE)
            }
            input.pivotX = 0f
            input.pivotY = 0f
            if (!floats) scale(1f)
        }

        private fun scale(scale: Float) {
            input.scaleX = scale
            input.scaleY = scale
        }

        override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
            if (!floats) {
                input.measure(widthMeasureSpec, heightMeasureSpec)
                return setMeasuredDimension(input.measuredWidth, input.measuredHeight)
            }
            val width = minOf(room.width(), (PHONE * density).toInt())
            input.measure(MeasureSpec.makeMeasureSpec(width, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED))
            val scale = scaleFor(chosenWidth)
            scale(scale)
            val shown = (width * scale).roundToInt()
            handle.measure(MeasureSpec.makeMeasureSpec(shown, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(handleHeight, MeasureSpec.EXACTLY))
            setMeasuredDimension(shown, (input.measuredHeight * scale).roundToInt() + handleHeight)
        }

        override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
            input.layout(0, 0, input.measuredWidth, input.measuredHeight)
            if (floats) handle.layout(0, b - t - handleHeight, r - l, b - t)
        }
    }

    /** The bar that moves the card, with a button for its size and one that brings the keyboard back to the bottom of the screen. */
    private inner class Handle(feedback: Feedback) : FrameLayout(context) {
        private val dock = panelButton(context, look, R.drawable.ic_dock, R.string.dock, feedback) { preferences.form = Form.DOCKED }
        private val size = panelButton(context, look, R.drawable.ic_size, R.string.resize_keyboard, feedback, onClick = ::nextSize).apply { setOnTouchListener(Resizing()) }
        var isDragged = false
            private set
        private var fromX = 0f
        private var fromY = 0f

        init {
            val grip = View(context)
            grip.background = GradientDrawable().apply {
                cornerRadius = GRIP_HEIGHT * density
                setColor(look.hint)
            }
            addView(grip, LayoutParams((GRIP_WIDTH * density).toInt(), (GRIP_HEIGHT * density).toInt(), Gravity.CENTER))
            val buttonWidth = resources.getDimensionPixelSize(R.dimen.footer_button_size)
            @SuppressLint("RtlHardcoded") // like the keys above them
            addView(size, LayoutParams(buttonWidth, LayoutParams.MATCH_PARENT, Gravity.LEFT))
            @SuppressLint("RtlHardcoded")
            addView(dock, LayoutParams(buttonWidth, LayoutParams.MATCH_PARENT, Gravity.RIGHT))
            contentDescription = context.getString(R.string.move_keyboard)
            isClickable = true
        }

        fun log() {
            logAsKey("HANDLE")
            dock.logAsKey("DOCK")
            size.logAsKey("RESIZE")
        }

        /** For a tap, and for a screen reader: the next larger size, and the smallest one after the largest. */
        private fun nextSize() {
            val usual = widthFor(0f)
            val sizes = SIZES.map { widthFor(usual * it) }
            val next = sizes.find { it > card.width + 1 } ?: sizes.first()
            resize(if (abs(next - usual) < 1) 0f else next) // the usual size goes on following the screen
            keepSize()
        }

        override fun onLayout(changed: Boolean, left: Int, top: Int, right: Int, bottom: Int) {
            super.onLayout(changed, left, top, right, bottom)
            size.stateDescription = NumberFormat.getPercentInstance().format(card.measuredWidth / widthFor(0f))
            // Close to the edge, making the keyboard smaller is the same movement as going back
            size.systemGestureExclusionRects = listOf(Rect(0, 0, size.width, size.height))
        }

        @SuppressLint("ClickableViewAccessibility") // see performClick
        override fun onTouchEvent(event: MotionEvent): Boolean {
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    isDragged = true
                    fromX = event.rawX - card.translationX
                    fromY = event.rawY - card.translationY
                }
                MotionEvent.ACTION_MOVE -> moveTo(event.rawX - fromX, event.rawY - fromY)
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    isDragged = false
                    keepPlace()
                }
            }
            return true
        }

        /** Only a screen reader clicks it, as a finger drags: to the other end of the screen. */
        override fun performClick(): Boolean {
            super.performClick()
            val isLow = shareOf(card.translationY, room.top, room.bottom, card.height) > 0.5f
            moveTo(card.translationX, if (isLow) 0f else room.bottom.toFloat())
            keepPlace()
            return true
        }
    }

    /** Drags the left edge of the card. The button below the finger stays one that can be tapped. */
    private inner class Resizing : View.OnTouchListener {
        private val slop = ViewConfiguration.get(context).scaledTouchSlop
        private var isDragged = false
        private var finger = 0
        private var fromX = 0f
        private var fromWidth = 0

        /** How much wider the card gets for each pixel. The other edge moves as well, unless the card is at the right. */
        private var growth = 1f

        @SuppressLint("ClickableViewAccessibility") // a click is left to the button
        override fun onTouch(button: View, event: MotionEvent): Boolean {
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    isDragged = false
                    finger = event.getPointerId(0)
                    fromX = event.rawX
                }
                MotionEvent.ACTION_MOVE -> {
                    val index = event.findPointerIndex(finger)
                    if (index < 0) return isDragged // only a second finger is left
                    val x = event.getRawX(index)
                    if (!isDragged && abs(x - fromX) > slop) {
                        isDragged = true
                        fromX += if (x > fromX) slop else -slop
                        fromWidth = card.width
                        growth = 1 / preferences.floatsAt(isUpright).first.coerceAtLeast(0.5f)
                        MotionEvent.obtain(event).apply { action = MotionEvent.ACTION_CANCEL }.also(button::onTouchEvent).recycle()
                    }
                    if (isDragged) resize(maxOf(1f, fromWidth + (fromX - x) * growth))
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> if (isDragged) keepSize()
            }
            return isDragged
        }
    }

    private companion object {
        // In dp: how wide the keys are laid out at most, how wide the card is usually shown at most, and the least a user can choose.
        const val PHONE = 411
        const val WIDEST = 360
        const val NARROWEST = 240f

        /** What a tap goes through, as parts of the usual size. */
        val SIZES = listOf(0.8f, 1f, 1.2f)

        /** Less room than this to move the card is none. */
        const val LITTLE = 16
        const val GRIP_WIDTH = 44
        const val GRIP_HEIGHT = 4

        /** How strong the line around the card is. */
        const val EDGE = 0x33 shl 24

        /** The gesture to go home begins a little above the edge, where the handle would not get the finger. */
        val IN_THE_WAY = WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout() or WindowInsets.Type.mandatorySystemGestures()
    }
}

/** Of the width, for a keyboard that floats on a phone held upright. */
private const val SHARE_UPRIGHT = 0.8f

/** Above this, the keys of a tablet are larger than a finger needs. */
private const val LARGEST = 1.4f

/**
 * How much smaller or larger a floating keyboard is shown than it is laid out, so that it always fits into the room.
 * It is [chosen] wide, but at least [narrowest], or as wide as usual for 0.
 */
internal fun floatScale(
    width: Int, height: Int, roomWidth: Int, roomHeight: Int, widest: Int, isUpright: Boolean, chosen: Float = 0f, narrowest: Float = 0f,
): Float {
    val usual = minOf(widest.toFloat(), if (isUpright) roomWidth * SHARE_UPRIGHT else roomWidth.toFloat())
    val shown = minOf(if (chosen > 0) maxOf(chosen, narrowest) else usual, roomWidth.toFloat())
    return minOf(LARGEST, shown / maxOf(1, width), roomHeight.coerceAtLeast(1).toFloat() / maxOf(1, height))
}

/** Where something begins that is fully between [from] and [to]: at one end for a [share] of 0, and at the other for 1. */
internal fun startOf(share: Float, from: Int, to: Int, size: Int) = from + (share.coerceIn(0f, 1f) * maxOf(0, to - from - size)).roundToInt()

/** The reverse of [startOf]. */
internal fun shareOf(start: Float, from: Int, to: Int, size: Int) = if (to - from <= size) 0.5f else ((start - from) / (to - from - size)).coerceIn(0f, 1f)
