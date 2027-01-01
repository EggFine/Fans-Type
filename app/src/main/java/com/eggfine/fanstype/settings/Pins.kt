package com.eggfine.fanstype.settings

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.eggfine.fanstype.R
import com.eggfine.fanstype.engine.Pin
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import top.yukonga.miuix.kmp.basic.BasicComponent

@JvmName("pinsToJson")
internal fun List<Pin>.toJson() = JSONArray(map { JSONObject().put("pinyin", it.pinyin).put("text", it.text) }).toString()

/** What the engine could never have offered is left out. */
internal fun pinsOf(json: String?): List<Pin> = try {
    val all = JSONArray(json ?: "[]")
    (0 until all.length()).mapNotNull { index ->
        val pin = all.optJSONObject(index)?.let { Pin(it.optString("pinyin"), it.optString("text")) }
        pin?.takeIf { it.pinyin.isNotBlank() && it.pinyin.all(::isInPinyin) && it.text.isNotBlank() && it.text.none(Char::isISOControl) }
    }
} catch (_: JSONException) {
    emptyList()
}

private fun isInPinyin(character: Char) = character in 'a'..'z' || character in 'A'..'Z' || character == ' '

/** Fixes a word in front of those that are fixed already, or undoes it. */
internal fun List<Pin>.toggling(pin: Pin) = if (pin in this) this - pin else listOf(pin) + this

/** The words that the user has fixed to the first place while typing, to undo that. */
@Composable
internal fun PinsPage(settings: SettingsState, onBack: () -> Unit) = SettingsPage(stringResource(R.string.pins), onBack) {
    val pins = settings.current.pins
    Group { Note(stringResource(R.string.pins_intro)) }
    if (pins.isNotEmpty()) {
        Group {
            for (pin in pins) {
                BasicComponent(
                    title = pin.text, summary = pin.pinyin,
                    endActions = { PageButton(R.drawable.ic_close, stringResource(R.string.unpin_word, pin.text)) { settings.preferences.pins = pins - pin } },
                )
            }
        }
    }
}
