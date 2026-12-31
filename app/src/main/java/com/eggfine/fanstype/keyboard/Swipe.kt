package com.eggfine.fanstype.keyboard

import kotlin.math.abs

/** Of the height of a key: how far up the finger has to go. A tap also slips a little. */
private const val UP_SHARE = 0.4f

/** The same where the keys are low, in dp. */
private const val LEAST_UP = 16

/** How far the finger may go to the side on its way up, compared with how far it goes up: about 37 degrees. */
private const val UP_SLOPE = 0.75f

/** In widths of a letter key. */
private const val CLEAR_DISTANCE = 1.5f

/** How far up a finger has to slide on a key of this height to type the sign in its corner. */
internal fun swipeUpDistance(keyHeight: Float, density: Float) = maxOf(keyHeight * UP_SHARE, LEAST_UP * density)

/** How far to the left of Backspace a finger has to slide to clear the text, where all keys together are [keysWidth] wide. */
internal fun clearDistance(keysWidth: Float) = keysWidth / KeyboardLayout.COLUMNS * CLEAR_DISTANCE

/** Whether a finger that has moved this far is on its way up, and not to a key at the side. */
internal fun isGoingUp(right: Float, up: Float) = up > 0 && abs(right) <= up * UP_SLOPE

/**
 * Whether a finger that has moved this far types the sign in the corner.
 * @param wasUp whether it did so a moment ago: it may then drift to the side, and only sliding back changes that
 */
internal fun isSwipeUp(right: Float, up: Float, distance: Float, wasUp: Boolean) = up >= distance && (wasUp || isGoingUp(right, up))
