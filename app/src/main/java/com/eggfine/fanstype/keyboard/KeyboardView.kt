package com.eggfine.fanstype.keyboard

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Insets
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.Typeface
import android.inputmethodservice.InputMethodService
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.accessibility.AccessibilityNodeProvider
import com.eggfine.fanstype.R
import com.eggfine.fanstype.design.Amount
import com.eggfine.fanstype.design.Look
import com.eggfine.fanstype.engine.DoublePinyin
import com.eggfine.fanstype.engine.Spelling
import com.eggfine.fanstype.ime.Capitals
import com.eggfine.fanstype.ime.Glide
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * The whole keyboard as one view that draws its own keys. Typing touches several keys at once, and with a single
 * view there is only one place that decides which finger pressed what.
 */
@SuppressLint("ViewConstructor") // Created in code by the service only
class KeyboardView(context: Context, private val look: Look, private val feedback: Feedback) : View(context) {
    /** Receives the key and the text it stands for, with Shift applied. */
    var onKey: (Key, String) -> Unit = { _, _ -> }

    /** Receives what was picked from a held key, to be typed exactly as it is. */
    var onSymbol: (String) -> Unit = {}

    /**
     * Asked when a finger begins to slide along the space bar. The answer moves the cursor by a number of characters,
     * to the left when negative, or is null when the cursor has to stay.
     */
    var onSlide: () -> ((Int) -> Unit)? = { null }

    /** A finger is on Backspace, which acts right after this and may go on for as long as it is held. */
    var onBackspaceDown: () -> Unit = {}

    /** That finger has slid to the left and lifted there: the text is to be cleared. */
    var onClear: () -> Unit = {}

    /** Asked when a finger goes down: what finds the word if it slides over the letters of one, or null where none is to be written like that. */
    var onGlide: () -> Glide? = { null }

    /** What such a finger may have meant, the likeliest first. */
    var onWords: (List<String>, Capitals) -> Unit = { _, _ -> }

    /** The user has chosen the one of the [readings] at this position. */
    var onReading: (Int) -> Unit = {}

    /** Set while the user arranges the keys: a touch then picks a key, by its position, instead of typing it. */
    var onPick: ((Int) -> Unit)? = null

    /** The position of the key that is being changed, or -1. */
    var picked = -1
        set(value) {
            if (field == value) return
            field = value
            invalidate()
            accessibility.labelsChanged()
        }

    /** Whether the keys type Chinese. Changes what they show; the engine does the rest. */
    var chinese = false
        set(value) = relabel(field != value) { field = value }

    /** Whether Chinese comes in traditional characters, which only the key for that shows. */
    var traditional = false
        set(value) = relabel(field != value) { field = value }

    /** Which sounds the letters stand for, shown below them while they type Chinese. */
    var spelling = Spelling.FULL
        set(value) {
            if (field == value) return
            field = value
            changeLetters()
        }

    /** The user's own scheme, which is in effect with [Spelling.CUSTOM]. */
    var scheme: DoublePinyin? = null
        set(value) {
            if (field == value) return
            field = value
            if (spelling == Spelling.CUSTOM) changeLetters()
        }

    private val sounds get() = (if (spelling == Spelling.CUSTOM) scheme?.sounds else spelling.sounds).orEmpty()

    /** Whether the page of the letters is the one with several letters on a key, nine or fourteen as the [spelling] has it. */
    var nineKeys = false
        set(value) {
            if (field == value) return
            field = value
            changeLetters()
        }

    /** The page with signs that takes the place of the letters, see [signBoard]. */
    var signs: Board? = null
        set(value) {
            if (field == value) return
            field = value
            changeLetters()
        }

    /** Whether the key for other keyboards is left out, as there is a button for that below the keys. */
    var hidesGlobe = false
        set(value) {
            if (field == value) return
            val shown = Board.entries.find { layout === look.layoutOf(it, field) }
            val shownPad = Board.entries.find { pad === look.layoutOf(it, field) }
            val showsLetters = layout === letters
            field = value
            pad = shownPad?.let(::layoutOf)
            changeLetters()
            if (!showsLetters && shown != null) show(layoutOf(shown), isVisitingDigits)
        }

    private fun layoutOf(board: Board) = look.layoutOf(board, hidesGlobe)

    /** Whether the keys are in two halves at the edges, as far as the screen is wide enough. */
    var isSplit = false
        set(value) {
            if (field == value) return
            field = value
            placeKeys()
            invalidate()
            accessibility.keysChanged()
        }

    /** How wide a letter key is then, or 0. */
    private val splitKey get() = if (isSplit && canSplit(context)) splitKeyWidth((width - insets.left - insets.right) / density) * density else 0f

    /** The gap between the halves belongs to no key. */
    internal fun keyAt(x: Float, y: Float) = when (val key = splitKey) {
        0f -> keys.keyAt(x, y)
        else -> keys.keyAt(x.coerceIn(insets.left.toFloat(), maxOf(insets.left, width - insets.right).toFloat()), y, key * SPLIT_REACH)
    }

    /** The syllables to choose from, on the keys for [KeyAction.READING]. */
    var readings = emptyList<String>()
        set(value) = relabel(field != value) {
            field = value
            firstReading = 0
            for ((index, key) in readingKeys.withIndex()) {
                val placed = keys.find { it.key === key } ?: continue
                value.getOrNull(index)?.let { logAsKey("READ $it", placed) }
            }
        }

    /** The position of the reading on the first of the keys for them, as there may be more than keys. */
    private var firstReading = 0
    private var readingKeys = emptyList<Key>()

    /** What Enter does in this field, such as "Search". Null when it starts a new line. */
    var enterLabel: String? = null
        set(value) = relabel(field != value) { field = value }

    /** Whether a word is being composed. Enter then only finishes the word, so it does not promise more. */
    var composing = false
        set(value) = relabel(field != value && (enterLabel != null || nineKeys)) { field = value }

    private enum class Shift { OFF, ONCE, LOCKED }

    /**
     * What a held key offers, in a row above it. The first is over the key and the others go to the side with more room,
     * in [direction]. The finger picks one by how far it moves, from where it was when the popup opened: by [step] for each.
     */
    private class Popup(
        val key: PlacedKey, val options: List<String>, val direction: Int, val startX: Float, val cellWidth: Float, val step: Float,
    ) {
        var selected = 0
    }

    private var letters = look.layoutOf(Board.LETTERS)
    private var layout = letters

    /** The pad of a field that takes only digits. From the letters, the way to the symbols then leads back to it. */
    private var pad: KeyboardLayout? = null

    /** Whether the digits were brought up by a key. The way back is then where the way to the symbols is otherwise. */
    private var isVisitingDigits = false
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
    private var slideY = 0f
    private var mayScroll = false

    /** Where the finger went down, and whether it is still on that key and may go up to the sign in its corner. */
    private var startX = 0f
    private var startY = 0f
    private var maySwipeUp = false

    /** What the finger has gone up to, or null. Lifted there, it types that instead of the key. */
    private var swipedTo: String? = null

    /** Whether the finger has gone far enough to the left of Backspace to clear the text. */
    private var isClearing = false
    private var hasMovedReadings = false
    private var hasMovedCursor = false

    private val keysHeight get() = look.heightOf(layout)
    private val gapX = look.gapX
    private val gapY = look.gapY
    private val radius = look.radius
    private val letterSize = look.letterSize
    private val labelSize = look.labelSize
    private val labelMargin = resources.getDimension(R.dimen.keyboard_label_margin)
    private val hintInset = resources.getDimension(R.dimen.keyboard_hint_inset)
    private val popupHeight = minOf(resources.getDimension(R.dimen.keyboard_popup_height), look.barHeight.toFloat()) // it has no more room
    private val popupGap = resources.getDimension(R.dimen.keyboard_popup_gap)
    private val popupRadius = minOf(radius, popupHeight / 3)
    private val popupCellWidth = resources.getDimension(R.dimen.keyboard_popup_cell_width)
    private val slideStep = look.slideStep
    private val density = resources.displayMetrics.density
    private val glider = Glider(look, density)
    private val holdDelay =
        if (look.design.isSet(Amount.HOLD_DELAY)) look.design[Amount.HOLD_DELAY] else ViewConfiguration.getLongPressTimeout()
    private val keyPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val outlinePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = look.outline
        style = Paint.Style.STROKE
        strokeWidth = look.outlineWidth
    }
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = look.text
        typeface = look.font ?: Typeface.DEFAULT
        textAlign = Paint.Align.CENTER
    }
    private val hintPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = look.hint
        typeface = look.font ?: Typeface.DEFAULT
        textSize = look.hintSize
        textAlign = Paint.Align.RIGHT
    }
    private val signBounds = Rect()
    private val soundPaint = Paint(hintPaint).apply { textAlign = Paint.Align.CENTER }
    private val popupPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = look.popup
        setShadowLayer(2 * popupGap, 0f, popupGap / 2, context.getColor(R.color.keyboard_shadow))
    }

    private val iconSize = resources.getDimensionPixelSize(R.dimen.keyboard_icon_size)
    private val backspaceIcon = icon(R.drawable.ic_backspace)
    private val enterIcon = icon(R.drawable.ic_enter)
    private val globeIcon = icon(R.drawable.ic_globe)
    private val shiftIcons = listOf(R.drawable.ic_shift, R.drawable.ic_shift_on, R.drawable.ic_shift_locked).map(::icon)

    private fun icon(id: Int) = context.getDrawable(id)!!.mutate().apply { setTint(look.text) }

    private val repeatBackspace = object : Runnable {
        override fun run() {
            val key = pressed.values.firstOrNull { it.key.action == KeyAction.BACKSPACE } ?: return
            send(key.key)
            postDelayed(this, REPEAT_INTERVAL_MS)
        }
    }

    private val openPopup = Runnable {
        val key = pressed[holding] ?: return@Runnable
        val options = heldOf(key.key)
        val direction = if (holdingX < width / 2) 1 else -1
        // The finger cannot leave the screen, so with many wide cells it goes on to the next one sooner
        val room = if (direction > 0) width - holdingX else holdingX
        val cellWidth = cellWidthFor(options)
        val step = minOf(cellWidth, room / maxOf(1, options.lastIndex)).coerceAtLeast(1f)
        popup = Popup(key, options, direction, holdingX, cellWidth, step).also {
            for (i in it.options.indices) {
                logAsKey("HELD $i", (holdingX + i * it.direction * it.step).toInt(), ((key.top + key.bottom) / 2).toInt())
            }
        }
        enlarged = null
        feedback.hold(this)
        invalidate()
    }

    init {
        contentDescription = context.getString(R.string.keyboard)
    }

    /** @param pad the large digits, for a field that takes nothing else */
    fun reset(pad: Board?) {
        cancelTouches()
        setShift(Shift.OFF)
        declined = false
        this.pad = pad?.let(::layoutOf)
        show(this.pad ?: letters)
    }

    /** The semicolon stays in English, or the keys beside it would move with every switch. */
    private fun changeLetters() {
        val old = letters
        letters = when {
            nineKeys -> layoutOf(if (spelling == Spelling.FOURTEEN_KEYS) Board.FOURTEEN_KEYS else Board.NINE_KEYS)
            signs != null -> layoutOf(signs!!)
            Spelling.SEMICOLON in sounds -> layoutOf(Board.LETTERS).withSemicolon()
            else -> layoutOf(Board.LETTERS)
        }
        if (layout === old) show(letters) else invalidate()
    }

    /** For the page on which the user arranges the keys. */
    fun showPage(board: Board) = show(layoutOf(board))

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

    private fun show(newLayout: KeyboardLayout, visitsDigits: Boolean = false) {
        layout = newLayout
        isVisitingDigits = visitsDigits
        readingKeys = newLayout.rows.flatten().filter { it.action == KeyAction.READING }
        if (height != 0 && height != wantedHeight) requestLayout()
        placeKeys()
        invalidate()
        accessibility.keysChanged()
    }

    private fun logAsKey(name: String, key: PlacedKey) =
        logAsKey(name, ((key.left + key.right) / 2).toInt(), ((key.top + key.bottom) / 2).toInt())

    private fun placeKeys() {
        if (width == 0) return
        // Beside a cutout in landscape the keys move inwards
        val keysWidth = (width - insets.left - insets.right).toFloat()
        keys = layout.place(keysWidth, keysHeight.toFloat(), splitKey)
            .map { it.copy(left = it.left + insets.left, right = it.right + insets.left) }
        for (key in keys) {
            logAsKey("${key.key.action} ${key.key.label}", key)
        }
        keepEdges()
    }

    /**
     * At the edge of the screen a finger sliding from Backspace or over a word would otherwise mean the system's Back.
     * To be called when [onGlide] may have another answer than before.
     */
    fun keepEdges() {
        if (context !is InputMethodService) return
        val backspaces = if (feedback.swipesToClear) keys.filter { it.key.action == KeyAction.BACKSPACE } else emptyList()
        val glides = !chinese && onGlide() != null && letterPlaces(keys) != null
        val letters = if (glides) edgeLetters(keys, insets.left.toFloat(), (width - insets.right).toFloat(), MOST_KEPT * density, backspaces) else emptyList()
        systemGestureExclusionRects = (backspaces + letters).map { Rect(it.left.toInt(), it.top.toInt(), it.right.toInt(), it.bottom.toInt()) }
    }

    /** The height of the keys when this view was last laid out. */
    private var shownKeysHeight = 0

    /**
     * How much higher the page is that a key has just brought up. The view grows at the top, but until it is laid out
     * again touches still count from the old one.
     */
    private val newRows get() = keysHeight - shownKeysHeight

    private val wantedHeight get() = keysHeight + look.bottom + insets.bottom

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) =
        setMeasuredDimension(MeasureSpec.getSize(widthMeasureSpec), resolveSize(wantedHeight, heightMeasureSpec))

    override fun onLayout(changed: Boolean, left: Int, top: Int, right: Int, bottom: Int) {
        shownKeysHeight = keysHeight
        placeKeys()
    }

    override fun onDraw(canvas: Canvas) {
        for (placed in keys) {
            val key = placed.key
            val isPressed = pressed.values.any { it === placed } || (key.action == KeyAction.SHIFT && shift != Shift.OFF)
            val isAccented = key.action == KeyAction.ENTER && enterLabel != null && !composing
            if (look.hasEdge && !isPressed) drawEdge(canvas, placed)
            keyPaint.color = when {
                isPressed || keys.getOrNull(picked) === placed -> look.pressed
                isAccented -> look.first
                key.action in LIGHT_KEYS -> look.key
                else -> look.special
            }
            drawKey(canvas, placed, 0f, keyPaint)
            if (look.outlineWidth > 0) drawKey(canvas, placed, look.outlineWidth / 2, outlinePaint)
            val centre = (placed.left + placed.right) / 2
            val icon = iconOf(key)
            if (icon != null) {
                val left = (centre - iconSize / 2f).roundToInt()
                val top = ((placed.top + placed.bottom - iconSize) / 2).roundToInt()
                icon.setBounds(left, top, left + iconSize, top + iconSize)
                icon.draw(canvas)
            } else {
                val label = faceOf(key)
                val isLetter = label.length == 1 && key.action == KeyAction.TEXT
                textPaint.color = if (isAccented && !isPressed) look.onFirst else look.text
                if (showsSounds(key)) {
                    // The letter moves out of the way, also of what is in the corner
                    val height = placed.bottom - placed.top - 2 * gapY(placed)
                    val left = centre - (placed.right - placed.left - 2 * gapX(placed)) * SOUNDS_LETTER_X
                    val bottom = placed.bottom - gapY(placed) - height * soundsShare
                    if (isSign(key)) drawSign(canvas, label, centre, (placed.top + gapY(placed) + bottom) / 2)
                    else drawLabel(canvas, label, left, placed.top, bottom, labelWidth(placed) * SOUNDS_LETTER_WIDTH, letterSize * SOUNDS_LETTER_SIZE)
                    drawSounds(canvas, placed, centre, height)
                } else if (isSign(key)) {
                    drawSign(canvas, label, centre, (placed.top + placed.bottom) / 2)
                } else if (key.action == KeyAction.SPACE && moveCursor == null) {
                    drawSpace(canvas, placed, centre)
                } else if (key.action == KeyAction.SWITCH_LANGUAGE) {
                    drawLanguages(canvas, placed, centre)
                } else {
                    // Below the sign, where there is one
                    val top = placed.top + if (look.hintSize > 0 && cornerOf(key) != null) look.hintSize * SIGN_ROOM else 0f
                    drawLabel(canvas, label, centre, top, placed.bottom, labelWidth(placed), if (isLetter) letterSize else labelSize)
                }
                textPaint.color = look.text
            }
            // A phrase would run over the key; what it is shows when the key is held
            if (look.hintSize > 0) cornerOf(key)?.let {
                if (!showsSounds(key)) {
                    soundPaint.textSize = look.hintSize
                    return@let canvas.drawText(it, centre, placed.top + gapY(placed) + hintInset / 2 - soundPaint.ascent(), soundPaint)
                }
                // Inside the corner, which cannot be rounder than a half circle
                val corner = minOf(radius, (placed.right - placed.left) / 2 - gapX(placed), (placed.bottom - placed.top) / 2 - gapY(placed))
                val x = placed.right - gapX(placed) - maxOf(hintInset, corner * CORNER_X)
                hintPaint.textSize = look.hintSize
                val top = placed.top + gapY(placed) + maxOf(0f, corner * CORNER_Y - hintInset / 2) - hintPaint.ascent()
                // Beside a letter that has moved up there is no room for a dash of double width
                val room = (placed.right - placed.left) * SOUNDS_CORNER_WIDTH
                hintPaint.textSize *= minOf(1f, room / hintPaint.measureText(it).coerceAtLeast(1f))
                canvas.drawText(it, x, top, hintPaint)
            }
        }
        enlarged?.let { drawEnlarged(canvas, it) }
        popup?.let { drawPopup(canvas, it) }
        if (glider.draw(canvas, width, height)) postInvalidateOnAnimation()
    }

    private fun cornerOf(key: Key): String? {
        val position = readingOf(key)
        return when {
            position == null -> signOf(key)
            // There are more in this direction
            key === readingKeys.first() && firstReading > 0 -> "▴"
            key === readingKeys.last() && position < readings.lastIndex -> "▾"
            else -> null
        }
    }

    /** What a finger types that goes up from the key: the first of what it offers when held. */
    private fun signOf(key: Key) = heldOf(key).firstOrNull()?.takeIf { it.length <= 2 }

    /** The position of the reading that the key offers at the moment. */
    private fun readingOf(key: Key): Int? {
        if (key.action != KeyAction.READING || readings.isEmpty()) return null
        val index = readingKeys.indexOfFirst { it === key }
        return (firstReading + index).takeIf { index >= 0 && it in readings.indices }
    }

    /** The user may want more space than a narrow or low key has. */
    private fun gapX(key: PlacedKey) = minOf(gapX, (key.right - key.left) / 4)

    private fun gapY(key: PlacedKey) = minOf(gapY, (key.bottom - key.top) / 4)

    private fun labelWidth(key: PlacedKey): Float {
        val visible = key.right - key.left - 2 * gapX(key)
        return visible - minOf(labelMargin, visible / 4)
    }

    private fun drawKey(canvas: Canvas, key: PlacedKey, inset: Float, paint: Paint) {
        val x = gapX(key) + inset
        val y = gapY(key) + inset
        canvas.drawRoundRect(key.left + x, key.top + y, key.right - x, key.bottom - y, radius - inset, radius - inset, paint)
    }

    private fun drawEdge(canvas: Canvas, key: PlacedKey) {
        keyPaint.color = look.edge
        val x = gapX(key)
        val y = gapY(key)
        canvas.drawRoundRect(key.left + x, key.top + y + density, key.right - x, key.bottom - y + density, radius, radius, keyPaint)
    }

    /** What the space bar would be without a word on it: a hint which language the keys type. */
    private fun drawSpace(canvas: Canvas, key: PlacedKey, centre: Float) {
        val name = when {
            !chinese -> R.string.space_english
            nineKeys -> if (spelling == Spelling.FOURTEEN_KEYS) R.string.space_fourteen else R.string.space_nine
            spelling == Spelling.STROKE -> R.string.stroke
            spelling == Spelling.WUBI -> R.string.space_wubi
            spelling == Spelling.ZHUYIN -> R.string.zhuyin
            spelling == Spelling.FULL -> R.string.space_pinyin
            else -> R.string.space_double
        }
        textPaint.color = look.hint
        drawLabel(canvas, context.getString(name), centre, key.top, key.bottom, labelWidth(key), labelSize * SPACE_SIZE)
    }

    /** The language in use, and behind it the other one, smaller. */
    private fun drawLanguages(canvas: Canvas, key: PlacedKey, centre: Float) {
        val shift = minOf(labelSize * LANGUAGE_SHIFT, (key.right - key.left) / 5)
        drawLabel(canvas, if (chinese) "中" else "英", centre - shift, key.top - shift, key.bottom - shift, labelWidth(key), labelSize * LANGUAGE_SIZE)
        textPaint.color = look.hint
        drawLabel(canvas, if (chinese) "英" else "中", centre + shift * 1.5f, key.top + shift, key.bottom + shift, labelWidth(key), labelSize * OTHER_LANGUAGE_SIZE)
    }

    /** Also a letter that has none of its own, or it would not be in line with the others. */
    private fun showsSounds(key: Key) = chinese && look.hintSize > 0 && sounds.isNotEmpty() &&
        key.action == KeyAction.TEXT && (key.label in sounds || key.label.singleOrNull() in 'a'..'z')

    /** Of the height of a key. Less where no key has two lines. */
    private val soundsShare get() = if (sounds.values.any { it.size > 1 }) SOUNDS_SHARE else SOUND_SHARE

    /** A stroke or a tone, which is small in its font and not in the middle of a line. */
    private fun isSign(key: Key) = signs != null && key.action == KeyAction.TEXT && nameOfSign(key.label) != null

    private fun drawSign(canvas: Canvas, sign: String, x: Float, y: Float) {
        textPaint.textSize = letterSize * if (sign.single() in TONES) TONE_SIZE else SIGN_SIZE
        textPaint.getTextBounds(sign, 0, sign.length, signBounds)
        canvas.drawText(sign, x + textPaint.measureText(sign) / 2 - signBounds.exactCenterX(), y - signBounds.exactCenterY(), textPaint)
    }

    /** What the key stands for in double Pinyin, at its lower edge: two sounds below each other where it is high enough. */
    private fun drawSounds(canvas: Canvas, key: PlacedKey, centre: Float, height: Float) {
        val sounds = sounds[key.key.label] ?: return
        val room = height * soundsShare
        val isHighEnough = room / 2 >= look.hintSize * LEAST_LINE
        val lines = if (isHighEnough) sounds else listOf(sounds.joinToString(" "))
        val size = minOf(look.hintSize, if (isHighEnough) room / 2 else room)
        val width = (key.right - key.left - 2 * gapX(key)) * SOUNDS_WIDTH
        val bottom = key.bottom - gapY(key) - height * SOUNDS_MARGIN
        lines.forEachIndexed { index, sound ->
            soundPaint.textSize = size
            soundPaint.textSize *= minOf(1f, width / soundPaint.measureText(sound).coerceAtLeast(1f))
            canvas.drawText(sound, centre, bottom - (lines.lastIndex - index) * size - soundPaint.descent() / 2, soundPaint)
        }
    }

    /** Smaller than [size] when it would not fit into [width], such as a dash of double width or a long name for Enter. */
    private fun drawLabel(canvas: Canvas, label: String, centre: Float, top: Float, bottom: Float, width: Float, size: Float) {
        textPaint.textSize = size
        textPaint.textSize *= minOf(1f, width / textPaint.measureText(label).coerceAtLeast(1f))
        canvas.drawText(label, centre, (top + bottom - textPaint.ascent() - textPaint.descent()) / 2, textPaint)
    }

    /** Above the key like a popup, and like it partly outside this view for the first row. */
    private fun drawEnlarged(canvas: Canvas, key: PlacedKey) {
        val half = maxOf(popupCellWidth, key.right - key.left) / 2
        val centre = ((key.left + key.right) / 2).coerceIn(half, maxOf(half, width - half))
        val top = key.top - popupHeight
        canvas.drawRoundRect(centre - half, top + popupGap, centre + half, key.top + popupGap, popupRadius, popupRadius, popupPaint)
        drawLabel(canvas, enlargedLabel, centre, top + popupGap, key.top + popupGap, 2 * half - 4 * popupGap, letterSize * ENLARGED)
    }

    /** Above the key, so partly outside this view when the key is in the first row: [InputView] does not clip it. */
    private fun drawPopup(canvas: Canvas, popup: Popup) {
        val span = popup.options.size * popup.cellWidth
        val centre = (popup.key.left + popup.key.right) / 2
        val start = if (popup.direction > 0) centre - popup.cellWidth / 2 else centre + popup.cellWidth / 2 - span
        val left = start.coerceIn(0f, maxOf(0f, width - span))
        val top = popup.key.top - popupHeight
        canvas.drawRoundRect(left, top + popupGap, left + span, top + popupHeight - popupGap, popupRadius, popupRadius, popupPaint)
        for ((index, option) in popup.options.withIndex()) {
            val cell = if (popup.direction > 0) index else popup.options.lastIndex - index
            val cellLeft = left + cell * popup.cellWidth
            if (index == popup.selected) {
                keyPaint.color = look.pressed
                canvas.drawRoundRect(cellLeft, top + popupGap, cellLeft + popup.cellWidth, top + popupHeight - popupGap, popupRadius, popupRadius, keyPaint)
            }
            drawLabel(canvas, option, cellLeft + popup.cellWidth / 2, top, top + popupHeight, popup.cellWidth - 4 * popupGap, if (isPhrase(option)) labelSize else letterSize)
        }
    }

    private fun isPhrase(option: String) = option.length > 2

    /** Wide enough to read the phrases among them, as far as the screen allows. */
    private fun cellWidthFor(options: List<String>): Float {
        textPaint.textSize = labelSize
        val widest = options.filter(::isPhrase).maxOfOrNull(textPaint::measureText) ?: return popupCellWidth
        return (widest + 4 * popupGap).coerceIn(popupCellWidth, maxOf(popupCellWidth, width.toFloat() / options.size))
    }

    internal fun heldOf(key: Key) = when {
        readingOf(key) != null -> emptyList()
        chinese -> key.heldInChinese
        else -> key.held
    }

    override fun getAccessibilityNodeProvider(): AccessibilityNodeProvider = accessibility

    override fun dispatchHoverEvent(event: MotionEvent) = accessibility.hover(event) || super.dispatchHoverEvent(event)

    /** What a screen reader says for a key. Punctuation speaks for itself. */
    internal fun describe(key: Key): String = when (key.action) {
        KeyAction.TEXT -> nameOfSign(key.label)?.takeIf { signs != null }?.let(context::getString) ?: labelOf(key)
        KeyAction.NINE, KeyAction.READING, KeyAction.SEPARATOR, KeyAction.CLEAR -> labelOf(key)
        KeyAction.DIGITS -> context.getString(R.string.numbers)
        KeyAction.SPACE -> context.getString(R.string.space)
        KeyAction.BACKSPACE -> context.getString(R.string.backspace)
        KeyAction.ENTER -> enterLabel?.takeUnless { composing } ?: context.getString(R.string.enter)
        KeyAction.SHIFT -> context.getString(R.string.shift)
        KeyAction.SYMBOLS -> context.getString(if (isVisitingDigits) R.string.letters else R.string.symbols)
        KeyAction.LETTERS -> context.getString(R.string.letters)
        KeyAction.SWITCH_IME -> context.getString(R.string.switch_keyboard)
        KeyAction.SWITCH_LANGUAGE -> context.getString(R.string.switch_language)
        else -> context.getString(nameOf(key.action)!!)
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
        KeyAction.TRADITIONAL -> context.getString(if (traditional) R.string.shift_on else R.string.shift_off)
        else -> null
    }

    /** Presses a key for someone who does not touch it, such as a screen reader. */
    internal fun type(key: Key) {
        onPick?.let { return it(keys.indexOfFirst { placed -> placed.key === key }) }
        feedback.press(this, key.action)
        // A double tap is too fast for someone who has to find the key first: three states in turn
        if (key.action == KeyAction.SHIFT) setShift(Shift.entries[(shift.ordinal + 1) % Shift.entries.size]) else send(key)
        invalidate()
    }

    @SuppressLint("ClickableViewAccessibility") // KeyAccessibility clicks the keys
    override fun onTouchEvent(event: MotionEvent): Boolean {
        val index = event.actionIndex
        onPick?.let { pick ->
            if (event.actionMasked == MotionEvent.ACTION_UP) keys.keyAt(event.x, event.y)?.let { pick(keys.indexOf(it)) }
            return true
        }
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN, MotionEvent.ACTION_POINTER_DOWN -> {
                isClearing = false // too much to lose by a slip of two thumbs
                // Fast typists press the next key before lifting the last: type in the order of pressing.
                releaseAll()
                slideY = event.getY(index)
                mayScroll = true
                press(event.getPointerId(index), event.getX(index), event.getY(index) + newRows) // not before the last key is released
            }

            MotionEvent.ACTION_MOVE -> if (!glides(event)) for (i in 0 until event.pointerCount) {
                slide(event.getPointerId(i), event.getX(i), event.getY(i) + newRows)
            }

            MotionEvent.ACTION_UP, MotionEvent.ACTION_POINTER_UP -> release(event.getPointerId(index))
            MotionEvent.ACTION_CANCEL -> cancelTouches()
        }
        invalidate()
        return true
    }

    private fun press(pointer: Int, x: Float, y: Float) {
        val key = keyAt(x, y) ?: return
        pressed[pointer] = key
        startX = x
        startY = y
        maySwipeUp = feedback.swipesUp
        glider.press(pointer, x, y, key, keys, if (chinese || key.key.action != KeyAction.TEXT) null else onGlide())
        hold(pointer, x)
        feedback.press(this, key.key.action)
        if (key.key.action == KeyAction.BACKSPACE) {
            if (feedback.swipesToClear) onBackspaceDown()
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
            enlargedLabel = faceOf(key)
        } else {
            enlarged = null
        }
        if (heldOf(key).isNotEmpty()) postDelayed(openPopup, holdDelay.toLong())
    }

    /** A finger that lands slightly off can slide to the right key. Backspace has already acted, so it stays. */
    private fun slide(pointer: Int, x: Float, y: Float) {
        val open = popup
        if (open != null) {
            if (pointer != holding) return
            open.selected = ((x - open.startX) * open.direction / open.step).roundToInt().coerceIn(open.options.indices)
            return
        }
        val from = pressed[pointer] ?: return
        if (from.key.action == KeyAction.BACKSPACE) {
            if (pointer == holding) slideToClear(x)
            return
        }
        if (from.key.action == KeyAction.SPACE && pointer == holding && slideCursor(x)) return
        if (from.key.action == KeyAction.READING && pointer == holding && mayScroll && slideReadings(from, y - newRows)) return
        if (pointer == holding && maySwipeUp && slideUp(from, x, y)) return
        val to = keyAt(x, y) ?: return
        if (to.key.action == KeyAction.BACKSPACE) return
        pressed[pointer] = to
        if (pointer != holding) return
        if (to === from) {
            holdingX = x
            return
        }
        mayScroll = false // it is on its way to the right key
        maySwipeUp = false
        hold(pointer, x)
    }

    /** Returns whether the finger slides over the letters of a word. Once it does, it is on no key any more. */
    private fun glides(event: MotionEvent): Boolean {
        val index = event.findPointerIndex(holding)
        if (index < 0 || popup != null || moveCursor != null) return false // one that slid on to the space bar stays with the cursor
        val isSign = swipedTo != null || isGoingUp(event.getX(index) - startX, startY - event.getY(index) - newRows) && pressed[holding]?.let { signOf(it.key) } != null
        if (!glider.follow(event, index, newRows, mayBeSign = maySwipeUp && isSign)) return false
        if (pressed.remove(holding) == null) return true
        swipedTo = null
        enlarged = null
        removeCallbacks(shrink)
        removeCallbacks(openPopup)
        return true
    }

    /** Writes the word, as far as there is one. */
    private fun endGlide() {
        val words = glider.end()
        if (words.isEmpty()) return
        val capitals = when (shift) {
            Shift.OFF -> Capitals.NONE
            Shift.ONCE -> Capitals.FIRST
            Shift.LOCKED -> Capitals.ALL
        }
        shiftTappedAt = 0
        if (shift == Shift.ONCE) setShift(Shift.OFF) // as for a single letter
        onWords(words, capitals)
    }

    /** Returns whether the finger stays on its key, as it does while it goes up to the sign in the corner. */
    private fun slideUp(key: PlacedKey, x: Float, y: Float): Boolean {
        val sign = signOf(key.key) ?: return false
        val right = x - startX
        val up = startY - y
        val isUp = isSwipeUp(right, up, swipeUpDistance(key.bottom - key.top, density), wasUp = swipedTo != null)
        if (isUp && swipedTo == null) {
            swipedTo = sign
            removeCallbacks(openPopup)
            removeCallbacks(shrink)
            enlarged = key
            enlargedLabel = sign
            feedback.step(this)
        } else if (!isUp && swipedTo != null) {
            swipedTo = null
            hold(holding, x)
        }
        if (!isUp && !isGoingUp(right, up)) return false
        holdingX = x
        return true
    }

    /** Backspace has already acted, so the finger never leaves it for another key. Sliding back changes the user's mind. */
    private fun slideToClear(x: Float) {
        val clears = feedback.swipesToClear && startX - x >= clearDistance(if (splitKey > 0) splitKey * KeyboardLayout.COLUMNS else (width - insets.left - insets.right).toFloat())
        if (clears == isClearing) return
        isClearing = clears
        removeCallbacks(repeatBackspace) // for good: the finger is no longer on the key
        feedback.step(this)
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

    /** Brings up the other readings. Returns whether the finger stays on its key, as it does where there are others. */
    private fun slideReadings(key: PlacedKey, y: Float): Boolean {
        val most = readings.size - readingKeys.size
        if (readings.isEmpty() || most <= 0) return hasMovedReadings
        val step = (key.bottom - key.top) / 2
        val steps = ((slideY - y) / step).toInt()
        if (steps == 0) return true
        slideY -= steps * step
        hasMovedReadings = true
        removeCallbacks(openPopup)
        val first = (firstReading + steps).coerceIn(0, most)
        if (first != firstReading) feedback.step(this)
        relabel(first != firstReading) { firstReading = first }
        return true
    }

    private fun release(pointer: Int) {
        if (glider.isFollowing(pointer)) return endGlide()
        val key = pressed.remove(pointer)?.key ?: return
        if (pointer == holding) {
            if (enlarged != null) postDelayed(shrink, SHRINK_DELAY_MS)
            removeCallbacks(openPopup)
            val slid = moveCursor != null && hasMovedCursor
            moveCursor = null
            val scrolled = hasMovedReadings
            hasMovedReadings = false
            if (slid || scrolled) return
            val open = popup
            popup = null
            if (open != null) return onSymbol(open.options[open.selected])
            val sign = swipedTo
            swipedTo = null
            if (sign != null) return onSymbol(sign)
        }
        if (key.action != KeyAction.BACKSPACE) return send(key)
        removeCallbacks(repeatBackspace)
        if (isClearing) onClear()
        isClearing = false
    }

    private fun releaseAll() {
        if (glider.isOn) endGlide()
        pressed.keys.toList().forEach(::release)
    }

    private fun cancelTouches() {
        glider.cancel()
        pressed.clear()
        popup = null
        enlarged = null
        moveCursor = null
        hasMovedReadings = false
        swipedTo = null
        isClearing = false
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
            KeyAction.SYMBOLS -> show(if (isVisitingDigits) letters else pad?.takeIf { layout === letters } ?: layoutOf(Board.SYMBOLS))
            KeyAction.LETTERS -> show(letters)
            KeyAction.DIGITS -> show(pad ?: layoutOf(Board.NUMBER), visitsDigits = pad == null)
            else -> {
                readingOf(key)?.let { return onReading(it) }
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
        KeyAction.BACKSPACE -> if (isClearing) null else backspaceIcon
        KeyAction.ENTER -> if (enterLabel == null || composing) enterIcon else null
        KeyAction.SWITCH_IME -> globeIcon
        else -> null
    }

    /** What is drawn on the key. Pinyin needs no capitals, so for Chinese they are there only because they are easier to read. */
    private fun faceOf(key: Key): String {
        val label = labelOf(key)
        val isLetter = chinese && look.design.capitals && key.action == KeyAction.TEXT && label.singleOrNull() in 'a'..'z'
        return if (isLetter) label.uppercase() else label
    }

    private fun labelOf(key: Key) = when {
        key.action == KeyAction.ENTER -> enterLabel ?: key.label
        key.action == KeyAction.SPACE && moveCursor != null -> "←  →"
        key.action == KeyAction.BACKSPACE && isClearing -> context.getString(R.string.clear_text)
        key.action == KeyAction.SWITCH_LANGUAGE -> if (chinese) "中" else "英"
        key.action == KeyAction.TRADITIONAL -> labelOfTraditional(traditional)
        key.action == KeyAction.SYMBOLS && isVisitingDigits -> context.getString(R.string.back)
        key.action == KeyAction.CLEAR -> context.getString(R.string.key_clear)
        key.action == KeyAction.SEPARATOR && composing -> context.getString(R.string.key_separator)
        readingOf(key) != null -> readings[readingOf(key)!!]
        nameOf(key.action) != null -> context.getString(nameOf(key.action)!!)
        key.action.typesLabel && chinese -> CHINESE_PUNCTUATION[key.label] ?: textOf(key)
        else -> textOf(key)
    }

    private fun textOf(key: Key) =
        if (key.action == KeyAction.TEXT && key.label.length == 1 && shift != Shift.OFF) key.label.uppercase() else key.label

    override fun onDetachedFromWindow() {
        cancelTouches()
        super.onDetachedFromWindow()
    }

    companion object {
        const val TAG = "FansType"
        internal const val REPEAT_DELAY_MS = 400L
        internal const val REPEAT_INTERVAL_MS = 50L

        /** In dp, for each edge of the screen. The system does not leave more to an app. */
        private const val MOST_KEPT = 200

        /** A quick tap would otherwise be over before the enlarged key is seen. */
        private const val SHRINK_DELAY_MS = 70L

        /** A point on a round corner, as parts of its radius. */
        private const val CORNER_X = 0.45f
        private const val CORNER_Y = 0.165f

        // Of a key: the lower part that shows its sounds, the space below them, and the width they may take
        private const val SOUNDS_SHARE = 0.42f
        private const val SOUND_SHARE = 0.3f
        private const val SOUNDS_MARGIN = 0.04f
        private const val SOUNDS_WIDTH = 0.92f

        // Compared with a letter
        private const val SIGN_SIZE = 1.15f
        private const val TONE_SIZE = 1.8f

        /** How far a letter moves down for the sign above it, compared with the size of that. */
        private const val SIGN_ROOM = 0.75f

        // Compared with the names on keys
        private const val SPACE_SIZE = 0.8f
        private const val LANGUAGE_SIZE = 1.05f
        private const val OTHER_LANGUAGE_SIZE = 0.7f
        private const val LANGUAGE_SHIFT = 0.3f

        /** Of a key that shows its sounds: the part of its width for what is in the corner. */
        private const val SOUNDS_CORNER_WIDTH = 0.3f

        /** How far the letter above the sounds is from the middle, as a part of the width of the key. */
        private const val SOUNDS_LETTER_X = 0.16f
        private const val SOUNDS_LETTER_SIZE = 0.9f
        private const val SOUNDS_LETTER_WIDTH = 0.52f

        /** Two lines smaller than this part of the usual size cannot be read. */
        private const val LEAST_LINE = 0.75f

        /** The size of an enlarged letter compared with that on the key. */
        private const val ENLARGED = 1.4f

        private val LIGHT_KEYS = setOf(KeyAction.TEXT, KeyAction.SPACE, KeyAction.NINE, KeyAction.SEPARATOR)

        /** What the engine makes of these keys. */
        private val CHINESE_PUNCTUATION = mapOf(
            "," to "，", "." to "。", "?" to "？", "!" to "！", ":" to "：", ";" to "；", "(" to "（", ")" to "）", "$" to "¥",
            "_" to "——", "\"" to "“”", "'" to "‘’",
        )
    }
}

/** What is written on a key that has no picture, does not type, and is not on the usual keyboard. Null for all others. */
internal fun nameOf(action: KeyAction): Int? = when (action) {
    KeyAction.LEFT -> R.string.key_left
    KeyAction.RIGHT -> R.string.key_right
    KeyAction.SELECT_ALL -> R.string.key_select_all
    KeyAction.COPY -> R.string.key_copy
    KeyAction.CUT -> R.string.key_cut
    KeyAction.PASTE -> R.string.key_paste
    KeyAction.UNDO -> R.string.key_undo
    KeyAction.HIDE -> R.string.key_hide
    KeyAction.ONE_HANDED -> R.string.key_one_handed
    KeyAction.FLOATING -> R.string.key_floating
    KeyAction.SPLIT -> R.string.key_split
    KeyAction.SETTINGS -> R.string.key_settings
    KeyAction.EMOJI -> R.string.key_emoji
    KeyAction.CLIPBOARD -> R.string.key_clipboard
    KeyAction.SIGNS -> R.string.key_signs
    KeyAction.EDITING -> R.string.key_editing
    KeyAction.TRADITIONAL -> R.string.traditional
    KeyAction.PHRASES -> R.string.key_phrases
    KeyAction.VOICE -> R.string.key_voice
    KeyAction.MORE -> R.string.key_more
    else -> null
}

/** Which characters are typed at the moment, as the key between 中 and 英 does it. */
internal fun labelOfTraditional(isOn: Boolean) = if (isOn) "繁" else "简"
