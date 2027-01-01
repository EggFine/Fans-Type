package com.eggfine.fanstype.keyboard

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.drawable.Drawable
import android.graphics.Paint
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.widget.LinearLayout
import android.widget.TextView
import com.eggfine.fanstype.R
import com.eggfine.fanstype.design.Look
import kotlin.math.roundToInt

/** The buttons that the user has put above the keys. They give way to the candidates. */
@SuppressLint("ViewConstructor") // Created in code by InputView only
class ToolBar(context: Context, look: Look, onTool: (Key) -> Unit, feedback: Feedback) : LinearLayout(context) {
    private val traditionalButtons = mutableListOf<TextView>()

    /** Whether Chinese comes in traditional characters, which only the button for that shows. */
    var traditional = false
        set(value) {
            field = value
            for (button in traditionalButtons) {
                button.text = labelOfTraditional(value)
                button.stateDescription = context.getString(if (value) R.string.shift_on else R.string.shift_off)
            }
        }

    init {
        for (key in look.design.tools) {
            val button = TextView(context)
            button.text = nameOf(key.action)?.let(context::getString) ?: key.label
            button.gravity = Gravity.CENTER
            button.isSingleLine = true
            button.ellipsize = TextUtils.TruncateAt.END
            button.typeface = look.font
            button.setTextSize(TypedValue.COMPLEX_UNIT_PX, look.labelSize)
            button.setTextColor(look.text)
            button.background = context.selectableBackground()
            button.setOnClickListener {
                feedback.press(it, key.action)
                onTool(key)
            }
            if (key.action == KeyAction.TRADITIONAL) {
                button.contentDescription = context.getString(R.string.traditional)
                traditionalButtons += button
            }
            addView(button, LayoutParams(0, LayoutParams.MATCH_PARENT, 1f))
        }
        traditional = false
    }

    override fun onLayout(changed: Boolean, left: Int, top: Int, right: Int, bottom: Int) {
        super.onLayout(changed, left, top, right, bottom)
        for (i in 0 until childCount) getChildAt(i).logAsKey("TOOL $i")
    }
}

/** The background colour, or the picture of the design below a veil of it. Reaches behind the navigation bar. */
internal class KeyboardBackground(private val look: Look) : Drawable() {
    private val paint = Paint(Paint.FILTER_BITMAP_FLAG)
    private val part = Rect()

    override fun draw(canvas: Canvas) {
        val picture = look.picture ?: return canvas.drawRect(bounds, paint.apply { color = look.background })
        // The middle of the picture in the shape of the keyboard
        val scale = maxOf(bounds.width().toFloat() / picture.width, bounds.height().toFloat() / picture.height)
        val width = (bounds.width() / scale).roundToInt()
        val height = (bounds.height() / scale).roundToInt()
        val left = (picture.width - width) / 2
        val top = (picture.height - height) / 2
        part.set(left, top, left + width, top + height)
        paint.color = look.background
        canvas.drawBitmap(picture, part, bounds, paint)
        canvas.drawRect(bounds, paint.apply { color = look.veil })
    }

    override fun setAlpha(alpha: Int) = Unit

    override fun setColorFilter(filter: ColorFilter?) = Unit

    @Deprecated("Deprecated in Java")
    override fun getOpacity() = PixelFormat.OPAQUE
}
