package com.eggfine.fanstype.keyboard

import android.annotation.SuppressLint
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.graphics.Paint
import android.graphics.Path
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import com.eggfine.fanstype.R
import com.eggfine.fanstype.design.Look
import kotlin.math.roundToInt

/** The buttons that the user has put above the keys. They give way to the candidates. */
@SuppressLint("ViewConstructor") // Created in code by InputView only
class ToolBar(context: Context, private val look: Look, onTool: (Key) -> Unit, feedback: Feedback) : LinearLayout(context) {
    private val traditionalButtons = mutableListOf<Pair<View, TextView>>()

    /** Whether Chinese comes in traditional characters, which only the button for that shows. */
    var traditional = false
        set(value) {
            field = value
            for ((button, face) in traditionalButtons) {
                face.text = labelOfTraditional(value)
                button.stateDescription = context.getString(if (value) R.string.shift_on else R.string.shift_off)
            }
        }

    init {
        val size = minOf(resources.getDimensionPixelSize(R.dimen.tool_size), look.barHeight)
        for (key in look.design.tools) {
            val picture = pictureOf(key.action)
            val face = if (picture != null) face(picture) else face(nameOf(key.action)?.let(context::getString) ?: key.label)
            face.background = GradientDrawable().apply {
                cornerRadius = size / 2f
                setColor(look.chip)
                if (look.outlineWidth > 0) setStroke(look.outlineWidth.roundToInt(), look.outline)
            }
            // The whole height can be touched, not only the picture
            val button = FrameLayout(context)
            val isRound = picture != null || key.action == KeyAction.TRADITIONAL
            button.addView(face, FrameLayout.LayoutParams(if (isRound) size else FrameLayout.LayoutParams.MATCH_PARENT, size, Gravity.CENTER))
            val margin = resources.getDimensionPixelSize(R.dimen.tool_margin)
            if (!isRound) button.setPadding(margin, 0, margin, 0)
            button.foreground = RippleDrawable(ColorStateList.valueOf(look.pressed), null, null).apply { radius = size / 2 }
            button.isHapticFeedbackEnabled = false // left to Feedback
            button.contentDescription = nameOf(key.action)?.let(context::getString) ?: key.label
            button.setOnClickListener {
                feedback.press(it, key.action)
                onTool(key)
            }
            if (key.action == KeyAction.TRADITIONAL) traditionalButtons += button to face as TextView
            addView(button, LayoutParams(0, LayoutParams.MATCH_PARENT, 1f))
        }
        traditional = false
    }

    private fun face(picture: Int) = ImageView(context).apply {
        setImageResource(picture)
        imageTintList = ColorStateList.valueOf(look.text)
        scaleType = ImageView.ScaleType.CENTER
    }

    private fun face(label: String) = TextView(context).apply {
        text = label
        gravity = Gravity.CENTER
        isSingleLine = true
        ellipsize = TextUtils.TruncateAt.END
        typeface = look.font
        setTextSize(TypedValue.COMPLEX_UNIT_PX, look.labelSize)
        setTextColor(look.text)
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
    }

    override fun onLayout(changed: Boolean, left: Int, top: Int, right: Int, bottom: Int) {
        super.onLayout(changed, left, top, right, bottom)
        for ((i, key) in look.design.tools.withIndex()) getChildAt(i).logAsKey("TOOL ${if (key.action == KeyAction.TEXT) i else key.action}")
    }
}

/** The background colour, or the picture of the design below a veil of it, with round corners at the top. Reaches behind the navigation bar. */
internal class KeyboardBackground(private val look: Look) : Drawable() {
    private val paint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
    private val part = Rect()
    private val shape = Path()

    override fun onBoundsChange(bounds: Rect) {
        val corner = look.corners.coerceAtMost(minOf(bounds.width(), bounds.height()) / 2f)
        shape.rewind()
        shape.addRoundRect(RectF(bounds), floatArrayOf(corner, corner, corner, corner, 0f, 0f, 0f, 0f), Path.Direction.CW)
    }

    override fun draw(canvas: Canvas) {
        if (look.picture == null) return canvas.drawPath(shape, paint.apply { color = look.background }) // smoother than what is clipped
        canvas.save()
        canvas.clipPath(shape)
        drawPicture(canvas)
        canvas.restore()
    }

    private fun drawPicture(canvas: Canvas) {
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
    override fun getOpacity() = if (look.corners > 0) PixelFormat.TRANSLUCENT else PixelFormat.OPAQUE
}
