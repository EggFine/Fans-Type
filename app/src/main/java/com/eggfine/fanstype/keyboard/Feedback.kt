package com.eggfine.fanstype.keyboard

import android.content.Context
import android.media.AudioManager
import android.view.HapticFeedbackConstants
import android.view.View
import com.eggfine.fanstype.settings.Preferences

/** What a key press feels and sounds like, as far as the user wants it. */
class Feedback(context: Context, private val preferences: Preferences) {
    private val audio = context.getSystemService(AudioManager::class.java)

    fun press(view: View, action: KeyAction = KeyAction.TEXT) {
        vibrate(view, HapticFeedbackConstants.KEYBOARD_TAP)
        if (!preferences.sound) return
        val effect = when (action) {
            KeyAction.BACKSPACE -> AudioManager.FX_KEYPRESS_DELETE
            KeyAction.ENTER -> AudioManager.FX_KEYPRESS_RETURN
            KeyAction.SPACE -> AudioManager.FX_KEYPRESS_SPACEBAR
            else -> AudioManager.FX_KEYPRESS_STANDARD
        }
        audio.playSoundEffect(effect, SYSTEM_VOLUME)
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
        if (preferences.vibrate) view.performHapticFeedback(effect, HapticFeedbackConstants.FLAG_IGNORE_VIEW_SETTING)
    }

    /** Whether to show a pressed key enlarged above the finger. */
    val enlarges get() = preferences.enlarge

    private companion object {
        /** With a volume the sound is played even when the system has its own touch sounds turned off. */
        const val SYSTEM_VOLUME = -1f
    }
}
