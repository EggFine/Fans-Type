package com.eggfine.fanstype.keyboard

import android.annotation.SuppressLint
import android.content.Context
import android.content.res.ColorStateList
import android.content.res.Configuration
import android.graphics.drawable.GradientDrawable
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.GridLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import com.eggfine.fanstype.R
import com.eggfine.fanstype.design.Design
import com.eggfine.fanstype.design.Look
import com.eggfine.fanstype.design.Mode
import com.eggfine.fanstype.design.isDark
import com.eggfine.fanstype.engine.Spelling
import com.eggfine.fanstype.settings.Form
import com.eggfine.fanstype.settings.Page
import com.eggfine.fanstype.settings.Preferences

/** Everything the keyboard can do that is not above the keys: what opens something, and switches for the settings needed while typing. */
@SuppressLint("ViewConstructor") // Created in code by InputView only
class ToolBox(
    context: Context,
    private val look: Look,
    private val preferences: Preferences,
    private val onTool: (Key) -> Unit,
    private val onPage: (Page) -> Unit,
    private val onCollapse: () -> Unit,
    private val feedback: Feedback,
) : LinearLayout(context) {
    /**
     * @property icon the picture, unless there is a [sign] instead
     * @property isOn whether it is in effect, or null for what is no switch
     */
    private class Tool(
        val name: String, @param:StringRes val title: Int, @param:DrawableRes val icon: Int = 0, val sign: String = "",
        val isOn: (() -> Boolean)? = null, val action: () -> Unit,
    )

    /** Worked out each time, as some depend on what was chosen elsewhere since. */
    private fun tools(): List<Tool> = buildList {
        for (action in listOf(KeyAction.PHRASES, KeyAction.CLIPBOARD, KeyAction.EDITING, KeyAction.ONE_HANDED, KeyAction.VOICE)) {
            add(Tool(action.name, nameOf(action)!!, pictureOf(action)!!) { onTool(Key(action, "")) })
        }
        for ((action, form) in listOf(KeyAction.FLOATING to Form.FLOATING, KeyAction.SPLIT to Form.SPLIT)) {
            if (form == Form.SPLIT && !canSplit(context)) continue
            add(
                Tool(action.name, nameOf(action)!!, pictureOf(action)!!, isOn = { preferences.form == form }) {
                    onTool(Key(action, ""))
                    onCollapse()
                },
            )
        }
        val hasFewKeys = preferences.spelling.letterKeys.isNotEmpty()
        if (preferences.spelling == Spelling.FULL || hasFewKeys) {
            val other = if (hasFewKeys) Spelling.FULL else preferences.fewKeys
            val (title, sign) = when (other) {
                Spelling.FULL -> R.string.box_all_keys to "26"
                Spelling.FOURTEEN_KEYS -> R.string.fourteen_keys to "14"
                else -> R.string.box_nine_keys to "9"
            }
            add(
                Tool("NINE", title, sign = sign) {
                    preferences.spelling = other
                    onCollapse()
                },
            )
        }
        add(Tool("TRADITIONAL", R.string.box_traditional, sign = "繁", isOn = { preferences.traditional }) { preferences.traditional = !preferences.traditional })
        add(
            Tool("DARK", R.string.box_dark, R.drawable.ic_night, isOn = { preferences.design.isDark(context) }) {
                val design = preferences.design
                val wanted = if (design.isDark(context)) Mode.LIGHT else Mode.DARK
                // Back to what the system shows means to follow it again, or the keyboard would stay light at night
                val system = design.copy(mode = Mode.SYSTEM)
                preferences.design = if (system.isDark(context) == (wanted == Mode.DARK)) system else design.copy(mode = wanted)
            },
        )
        val rows = look.design.rows(Board.LETTERS)
        val hasDigits = rows.first() == KeyboardLayout.DIGITS
        if (hasDigits || rows.size < Design.MAX_ROWS) {
            add(
                Tool("DIGIT_ROW", R.string.box_digits, sign = "123", isOn = { hasDigits }) {
                    preferences.design = preferences.design.with(Board.LETTERS, if (hasDigits) rows.drop(1) else listOf(KeyboardLayout.DIGITS) + rows)
                },
            )
        }
        add(Tool("SUGGEST", R.string.box_suggestions, R.drawable.ic_suggest, isOn = { preferences.suggests }) { preferences.suggests = !preferences.suggests })
        add(Tool("GLIDE", R.string.box_glide, R.drawable.ic_glide, isOn = { preferences.glides }) { preferences.glides = !preferences.glides })
        add(Tool("SPACES", R.string.box_spaces, sign = "中A", isOn = { preferences.spacesOut }) { preferences.spacesOut = !preferences.spacesOut })
        add(Tool("VIBRATE", R.string.box_vibrate, R.drawable.ic_vibrate, isOn = { preferences.vibrate }) { preferences.vibrate = !preferences.vibrate })
        add(Tool("SOUND", R.string.box_sound, R.drawable.ic_sound, isOn = { preferences.sound }) { preferences.sound = !preferences.sound })
        add(Tool("COLORS", R.string.box_colors, R.drawable.ic_colors) { onPage(Page.COLORS) })
        add(Tool("SIZES", R.string.box_sizes, R.drawable.ic_size) { onPage(Page.SIZES) })
        add(Tool("TOOLS", R.string.box_tools, R.drawable.ic_buttons) { onPage(Page.TOOLS) })
        add(Tool("SETTINGS", R.string.box_settings, R.drawable.ic_settings) { onTool(Key(KeyAction.SETTINGS, "")) })
    }

    private var tiles = emptyList<Tile>()

    /** What a tile needs for its picture in full size and its name. */
    private var leastHeight = 1
    private val chipSize = resources.getDimensionPixelSize(R.dimen.box_chip_size)
    private val leastChipSize = resources.getDimensionPixelSize(R.dimen.box_chip_least_size)
    private val scroll = ScrollView(context)
    private val grid = GridLayout(context)

    init {
        orientation = VERTICAL
        val top = LinearLayout(context)
        val title = text(look.labelSize, look.text)
        title.setText(R.string.box_title)
        title.gravity = Gravity.CENTER_VERTICAL
        title.setPadding(resources.getDimensionPixelSize(R.dimen.candidate_padding) * 3 / 2, 0, 0, 0)
        top.addView(title, LayoutParams(0, LayoutParams.MATCH_PARENT, 1f))
        val collapse = panelButton(context, look, R.drawable.ic_close, R.string.hide_all_candidates, feedback, onClick = onCollapse)
        top.addView(collapse, look.barHeight, look.barHeight)
        top.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ -> if (isShown) collapse.logAsKey("KEYS") }
        addView(top, LayoutParams.MATCH_PARENT, look.barHeight)

        scroll.isVerticalScrollBarEnabled = false
        scroll.isVerticalFadingEdgeEnabled = true
        scroll.setFadingEdgeLength(resources.getDimensionPixelSize(R.dimen.box_fade))
        scroll.addView(grid, LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT)
        addView(scroll, LayoutParams(LayoutParams.MATCH_PARENT, 0, 1f))
    }

    fun show() {
        scroll.scrollTo(0, 0)
        tiles = tools().map(::Tile)
        tiles.first().measure(MeasureSpec.UNSPECIFIED, MeasureSpec.UNSPECIFIED)
        leastHeight = tiles.first().measuredHeight
        grid.removeAllViews()
        val isWide = resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE && preferences.form != Form.FLOATING
        grid.columnCount = if (isWide) COLUMNS_LANDSCAPE else COLUMNS
        // The last row is as wide as the others
        val empty = List((grid.columnCount - tiles.size % grid.columnCount) % grid.columnCount) { View(context) }
        for (view in tiles + empty) {
            grid.addView(view, GridLayout.LayoutParams(GridLayout.spec(GridLayout.UNDEFINED), GridLayout.spec(GridLayout.UNDEFINED, 1f)).apply { width = 0 })
        }
    }

    /** Rows that do not fit end in the middle of a picture, so that everyone sees that there are more. */
    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val room = MeasureSpec.getSize(heightMeasureSpec) - look.barHeight - paddingTop - paddingBottom
        val rows = (tiles.size + grid.columnCount - 1) / grid.columnCount
        // On a low keyboard the pictures get smaller, or there would be room for a single row
        val height = heightOfRow(room, rows, leastHeight - chipSize + leastChipSize)
        val size = (height - leastHeight + chipSize).coerceIn(leastChipSize, chipSize)
        for (tile in tiles) tile.resize(height, size)
        super.onMeasure(widthMeasureSpec, heightMeasureSpec)
    }

    override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
        super.onLayout(changed, l, t, r, b)
        for (tile in tiles) tile.logAsKey("BOX ${tile.tool.name}")
    }

    private fun text(size: Float, color: Int) = TextView(context).apply {
        setTextSize(TypedValue.COMPLEX_UNIT_PX, size)
        setTextColor(color)
        typeface = look.font
        isSingleLine = true
        ellipsize = TextUtils.TruncateAt.END
    }

    private inner class Tile(val tool: Tool) : LinearLayout(context) {
        private val chip = FrameLayout(context)
        private val picture = ImageView(context)
        private val sign = text(look.labelSize, look.text)

        init {
            orientation = VERTICAL
            gravity = Gravity.CENTER
            val gap = resources.getDimensionPixelSize(R.dimen.box_gap)
            setPadding(0, gap, 0, gap)
            val icon = resources.getDimensionPixelSize(R.dimen.keyboard_icon_size)
            if (tool.icon != 0) picture.setImageResource(tool.icon) else sign.text = tool.sign
            chip.addView(if (tool.icon != 0) picture else sign, FrameLayout.LayoutParams(if (tool.icon != 0) icon else -2, if (tool.icon != 0) icon else -2, Gravity.CENTER))
            addView(chip, chipSize, chipSize)
            val name = text(look.labelSize * NAME_SIZE, look.text)
            name.setText(tool.title)
            name.gravity = Gravity.CENTER
            name.setPadding(0, gap / 2, 0, 0)
            addView(name, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
            contentDescription = context.getString(tool.title)
            sign.importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
            name.importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
            setOnClickListener {
                feedback.press(it)
                tool.action()
                update()
            }
            update()
        }

        fun resize(height: Int, size: Int) {
            if (minimumHeight != height) minimumHeight = height
            if (chip.layoutParams.height != size) chip.layoutParams = LayoutParams(size, size)
        }

        fun update() {
            val isOn = tool.isOn?.invoke()
            val color = if (isOn == true) look.onFirst else look.text
            chip.background = GradientDrawable().apply {
                cornerRadius = resources.getDimension(R.dimen.box_chip_radius)
                setColor(if (isOn == true) look.first else look.key)
                if (look.outlineWidth > 0) setStroke(look.outlineWidth.toInt().coerceAtLeast(1), look.outline)
            }
            picture.imageTintList = ColorStateList.valueOf(color)
            sign.setTextColor(color)
            stateDescription = isOn?.let { context.getString(if (it) R.string.shift_on else R.string.shift_off) }
        }
    }

    private companion object {
        const val COLUMNS = 4
        const val COLUMNS_LANDSCAPE = 8

        /** Compared with the names on keys. */
        const val NAME_SIZE = 0.8f
    }
}

/**
 * How high the rows of the box are: all of them fit, or the last one that can be seen is cut in the middle.
 * @param least what a row needs
 */
internal fun heightOfRow(room: Int, rows: Int, least: Int): Int {
    if (rows * least <= room) return minOf(room / maxOf(rows, 1), least * 3 / 2)
    val whole = (room / least.toFloat() - LEAST_CUT).toInt().coerceAtLeast(0)
    return maxOf((room / (whole + CUT)).toInt(), least)
}

/** The part of the last row that can be seen: half of its picture, or a little less if another row fits then. */
private const val CUT = 0.4f
private const val LEAST_CUT = 0.3f
