package com.eggfine.fanstype.ime

import android.view.inputmethod.InputMethodInfo
import android.view.inputmethod.InputMethodManager
import android.view.inputmethod.InputMethodSubtype

/** Another keyboard that turns speech into text, and which of its ways of typing that is. */
internal data class VoiceInput(val id: String, val subtype: InputMethodSubtype)

/**
 * The voice input among the keyboards that the user has turned on, or null. The one that the system would take comes first.
 * @param own the name of this app, which has none
 */
internal fun findVoiceInput(manager: InputMethodManager, own: String): VoiceInput? {
    fun voiceOf(method: InputMethodInfo, subtypes: List<InputMethodSubtype>) =
        subtypes.find { it.mode == VOICE }?.takeIf { method.packageName != own }?.let { VoiceInput(method.id, it) }
    val enabled = manager.enabledInputMethodList
    val shortcut = runCatching { manager.shortcutInputMethodsAndSubtypes }.getOrNull().orEmpty().filterKeys { method -> enabled.any { it.id == method.id } }
    return shortcut.firstNotNullOfOrNull { (method, subtypes) -> voiceOf(method, subtypes) }
        ?: enabled.firstNotNullOfOrNull { voiceOf(it, manager.getEnabledInputMethodSubtypeList(it, true)) }
}

/** What all voice inputs call their mode. */
private const val VOICE = "voice"
