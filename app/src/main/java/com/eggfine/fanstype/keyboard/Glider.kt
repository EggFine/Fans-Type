package com.eggfine.fanstype.keyboard

import android.graphics.Canvas
import android.graphics.Paint
import android.os.SystemClock
import android.view.MotionEvent
import com.eggfine.fanstype.design.Look
import com.eggfine.fanstype.ime.Glide
import com.eggfine.fanstype.ime.GlidePath
import com.eggfine.fanstype.ime.LetterPlaces
import kotlin.math.hypot

/** In keys: how far a finger has to be from where it went down. Closer, it may only look for the right key. */
private const val FAR = 0.85f

/** The same for a finger that may be on its way up to the sign in the corner: to the side, and to the row behind the next. */
private const val FAR_ASIDE = 0.75f
private const val FAR_UP = 1.35f

/**
 * Whether a finger that went down on a letter and is over another one now slides over a word. Everything counts in keys.
 * The sign in the corner wins as long as the finger only goes up, by not much more than a row: what goes up from F to R for
 * "from" is no word before it turns to the O. So the few words that lead straight to the key above, like "see", have to be tapped.
 * @param aside how far the points on its way are from each other, to the left and right
 * @param mayBeSign whether it has only gone up so far, from a key with a sign
 */
internal fun isGlide(right: Float, up: Float, aside: Float, mayBeSign: Boolean) =
    if (mayBeSign) aside >= FAR_ASIDE || up >= FAR_UP else hypot(right, up) >= FAR

private fun letterOf(key: Key) = key.label.singleOrNull()?.takeIf { key.action == KeyAction.TEXT && it in 'a'..'z' }

/** Where the letters are, or null when some are not among these keys. */
internal fun letterPlaces(keys: List<PlacedKey>): LetterPlaces? {
    val placed = keys.filter { letterOf(it.key) != null }.distinctBy { it.key.label }.sortedBy { it.key.label }
    if (placed.size < 'z' - 'a' + 1) return null
    fun middle(sizes: List<Float>) = sizes.sorted()[sizes.size / 2]
    return LetterPlaces(
        FloatArray(placed.size) { (placed[it].left + placed[it].right) / 2 }, FloatArray(placed.size) { (placed[it].top + placed[it].bottom) / 2 },
        middle(placed.map { it.right - it.left }), middle(placed.map { it.bottom - it.top }),
    )
}

/**
 * The letters at both ends of their rows, each with the space beside it: a word may begin there. The lower rows come first,
 * as there is a limit to what can be kept from the system.
 * @param most how high they may be together at each edge, with what is [kept] there already
 */
internal fun edgeLetters(keys: List<PlacedKey>, left: Float, right: Float, most: Float, kept: List<PlacedKey>): List<PlacedKey> {
    val rows = keys.groupBy { it.top }.values.sortedByDescending { it.first().top }
    return listOf(true, false).flatMap { isLeft ->
        var room = most - kept.filter { (it.left + it.right < left + right) == isLeft }.map { it.bottom - it.top }.sum()
        rows.map { row -> if (isLeft) row.minBy { it.left } else row.maxBy { it.right } }.filter { letterOf(it.key) != null }.mapNotNull { key ->
            val top = maxOf(key.top, key.bottom - room)
            if (top >= key.bottom) return@mapNotNull null
            room -= key.bottom - top
            if (isLeft) key.copy(left = left, top = top) else key.copy(top = top, right = right)
        }
    }
}

/** Follows the finger that went down last, in case it slides over the letters of a word, and draws the trail behind it then. */
internal class Glider(look: Look, density: Float) {
    private val path = GlidePath()
    private var pointer = MotionEvent.INVALID_POINTER_ID
    private var glide: Glide? = null
    private var start: PlacedKey? = null
    private var keys = emptyList<PlacedKey>()
    private var places: LetterPlaces? = null

    // In pixels
    private var farthestLeft = 0f
    private var farthestRight = 0f

    /** Whether the finger is sliding over a word. */
    var isOn = false
        private set

    /** The last points, one after the other in a circle, and when the finger was there. */
    private val trailX = FloatArray(TRAIL)
    private val trailY = FloatArray(TRAIL)
    private val trailTimes = LongArray(TRAIL)
    private var trailSize = 0
    private var endedAt = 0L
    private val trailWidth = TRAIL_WIDTH * density
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = look.first
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }

    /** @param glide what finds the word, or null when this finger writes none */
    fun press(pointer: Int, x: Float, y: Float, key: PlacedKey, keys: List<PlacedKey>, glide: Glide?) {
        this.pointer = MotionEvent.INVALID_POINTER_ID
        if (glide == null || letterOf(key.key) == null) return
        if (keys !== this.keys) places = letterPlaces(keys)
        this.keys = keys
        if (places == null) return
        this.pointer = pointer
        this.glide = glide
        start = key
        farthestLeft = x
        farthestRight = x
        path.clear()
        trailSize = 0
        add(x, y, SystemClock.uptimeMillis())
    }

    /**
     * To be called for every movement. Nothing is allocated here.
     * @param index that of the finger that went down last
     * @param down how much lower the keys are than the touches say
     * @param mayBeSign see [isGlide]
     * @return whether the finger is sliding over a word
     */
    fun follow(event: MotionEvent, index: Int, down: Int, mayBeSign: Boolean): Boolean {
        if (event.getPointerId(index) != pointer) return false
        val now = SystemClock.uptimeMillis()
        for (i in 0 until event.historySize) add(event.getHistoricalX(index, i), event.getHistoricalY(index, i) + down, now)
        val x = event.getX(index)
        val y = event.getY(index) + down
        add(x, y, now)
        val places = places ?: return false
        // With two fingers on the keys someone types fast
        if (!isOn && event.pointerCount == 1 && isOverAnotherLetter(x, y)) {
            val aside = (farthestRight - farthestLeft) / places.keyWidth
            isOn = isGlide((x - path.x[0]) / places.keyWidth, (path.y[0] - y) / places.keyHeight, aside, mayBeSign)
        }
        return isOn
    }

    private fun add(x: Float, y: Float, now: Long) {
        path.add(x, y)
        farthestLeft = minOf(farthestLeft, x)
        farthestRight = maxOf(farthestRight, x)
        val at = trailSize++ % TRAIL
        trailX[at] = x
        trailY[at] = y
        trailTimes[at] = now
    }

    private fun isOverAnotherLetter(x: Float, y: Float): Boolean {
        for (i in keys.indices) {
            val key = keys[i]
            if (x >= key.left && x < key.right && y >= key.top && y < key.bottom) return key !== start && letterOf(key.key) != null
        }
        return false
    }

    fun isFollowing(pointer: Int) = isOn && pointer == this.pointer

    /** The finger is no longer on the keys: the words that it may have meant. */
    fun end(): List<String> {
        val words = places?.let { glide?.words(path, it) }.orEmpty()
        cancel()
        return words
    }

    fun cancel() {
        if (isOn) endedAt = SystemClock.uptimeMillis()
        isOn = false
        pointer = MotionEvent.INVALID_POINTER_ID
        glide = null
    }

    /** Returns whether something is left to fade. The trail is thin where the finger was a moment ago. */
    fun draw(canvas: Canvas, width: Int, height: Int): Boolean {
        if (!isOn && pointer != MotionEvent.INVALID_POINTER_ID) return false // these points are of a finger that taps
        val now = SystemClock.uptimeMillis()
        val strength = if (isOn) 1f else 1f - (now - endedAt) / FADES_FOR
        if (endedAt == 0L && !isOn || strength <= 0f || trailSize < 2) return false
        // All of it at once, or it would be darker where its parts overlap
        val layer = canvas.saveLayerAlpha(0f, -trailWidth, width.toFloat(), height.toFloat(), (strength * OPACITY).toInt())
        var isVisible = false
        for (i in maxOf(1, trailSize - TRAIL + 1) until trailSize) {
            val share = 1f - (now - trailTimes[i % TRAIL]) / LASTS_FOR
            if (share <= 0f) continue
            isVisible = true
            paint.strokeWidth = trailWidth * share
            canvas.drawLine(trailX[(i - 1) % TRAIL], trailY[(i - 1) % TRAIL], trailX[i % TRAIL], trailY[i % TRAIL], paint)
        }
        canvas.restoreToCount(layer)
        return isVisible
    }

    private companion object {
        /** More points than come in while the trail lasts, also on a fast screen. */
        const val TRAIL = 128
        const val LASTS_FOR = 350f
        const val FADES_FOR = 180f
        const val OPACITY = 190

        /** In dp, at the finger. */
        const val TRAIL_WIDTH = 7
    }
}
