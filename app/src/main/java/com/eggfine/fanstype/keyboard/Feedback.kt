package com.eggfine.fanstype.keyboard

import android.content.Context
import android.media.AudioManager
import android.os.VibrationEffect
import android.os.Vibrator
import android.view.HapticFeedbackConstants
import android.view.View
import com.eggfine.fanstype.design.Amount
import com.eggfine.fanstype.design.Design
import com.eggfine.fanstype.settings.Preferences

/** What a key press feels and sounds like, as far as the user wants it. */
class Feedback(context: Context, private val preferences: Preferences, private val design: Design) {
    private val audio = context.getSystemService(AudioManager::class.java)
    private val vibrator = context.getSystemService(Vibrator::class.java)

    fun press(view: View, action: KeyAction = KeyAction.TEXT) {
        vibrate(view, HapticFeedbackConstants.KEYBOARD_TAP)
        if (!preferences.sound) return
        val effect = when (action) {
            KeyAction.BACKSPACE -> AudioManager.FX_KEYPRESS_DELETE
            KeyAction.ENTER -> AudioManager.FX_KEYPRESS_RETURN
            KeyAction.SPACE -> AudioManager.FX_KEYPRESS_SPACEBAR
            else -> AudioManager.FX_KEYPRESS_STANDARD
        }
        audio.playSoundEffect(effect, if (design.isSet(Amount.VOLUME)) loudness(design[Amount.VOLUME]) else SYSTEM_VOLUME)
    }

    fun hold(view: View) {
        vibrate(view, HapticFeedbackConstants.LONG_PRESS)
    }

    /** The cursor went on by a character. */
    fun step(view: View) {
        vibrate(view, HapticFeedbackConstants.TEXT_HANDLE_MOVE)
    }

    /** Also for views that must not vibrate by themselves, because Android would do that without asking for the setting here. */
    private fun vibrate(view: View, effect: Int) {
        if (!preferences.vibrate) return
        if (design.isSet(Amount.VIBRATION) && vibrator.hasVibrator()) return vibrate(design[Amount.VIBRATION], effect)
        view.performHapticFeedback(effect, HapticFeedbackConstants.FLAG_IGNORE_VIEW_SETTING)
    }

    private fun vibrate(percent: Int, effect: Int) {
        val milliseconds = when (effect) {
            HapticFeedbackConstants.LONG_PRESS -> 30L
            HapticFeedbackConstants.TEXT_HANDLE_MOVE -> 6L
            else -> 14L
        }
        // A motor that knows only on and off feels stronger the longer it runs
        val vibration = if (vibrator.hasAmplitudeControl()) {
            VibrationEffect.createOneShot(milliseconds, (percent * 255 / 100).coerceIn(1, 255))
        } else {
            VibrationEffect.createOneShot((milliseconds * percent / 50).coerceAtLeast(2), VibrationEffect.DEFAULT_AMPLITUDE)
        }
        vibrator.vibrate(vibration)
    }

    /** Half the way on the slider should sound half as loud, not barely quieter. */
    private fun loudness(percent: Int) = (percent / 100f).let { it * it }

    /** Whether to show a pressed key enlarged above the finger. */
    val enlarges get() = preferences.enlarge

    /** Whether a finger that goes up from a key types the sign in its corner, and one that goes left from Backspace clears the text. */
    val swipesUp get() = preferences.swipeUp
    val swipesToClear get() = preferences.swipeToClear

    private companion object {
        /** With a volume the sound is played even when the system has its own touch sounds turned off. */
        const val SYSTEM_VOLUME = -1f
    }
}
