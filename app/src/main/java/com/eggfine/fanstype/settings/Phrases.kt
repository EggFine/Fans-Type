package com.eggfine.fanstype.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import com.eggfine.fanstype.R
import com.eggfine.fanstype.design.Design
import com.eggfine.fanstype.engine.Phrase
import com.eggfine.fanstype.engine.Spelling
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.TextField
import top.yukonga.miuix.kmp.overlay.OverlayDialog
import top.yukonga.miuix.kmp.preference.ArrowPreference

private const val LONGEST_SHORTCUT = 12

internal fun List<Phrase>.toJson() = JSONArray(map { JSONObject().put("shortcut", it.shortcut).put("text", it.text) }).toString()

/** What is no phrase is left out. */
internal fun phrasesOf(json: String?): List<Phrase> = try {
    val all = JSONArray(json ?: "[]")
    (0 until all.length()).mapNotNull { index ->
        val phrase = all.optJSONObject(index) ?: return@mapNotNull null
        phraseOf(phrase.optString("shortcut"), phrase.optString("text"))
    }
} catch (_: JSONException) {
    emptyList()
}

/**
 * Null when this is nothing the engine could offer, or longer than allowed: it would come out without its end. A keyboard may show spaces between the letters while they are typed,
 * so these do not count.
 */
internal fun phraseOf(shortcut: String, text: String): Phrase? {
    val letters = shortcut.filterNot(Char::isWhitespace).lowercase()
    if (letters.length !in 1..LONGEST_SHORTCUT || letters.any { it !in 'a'..'z' }) return null
    return if (text.isBlank() || text.length > Design.MAX_TEXT) null else Phrase(letters, text)
}

/** What the user types often: a few letters bring the whole text. */
@Composable
internal fun PhrasesPage(settings: SettingsState, onBack: () -> Unit) = SettingsPage(stringResource(R.string.phrases), onBack) {
    val phrases = settings.current.phrases
    // The position of the one in the dialog, behind the last one for a new phrase
    var edited by rememberSaveable { mutableStateOf<Int?>(null) }
    Group {
        Note(stringResource(R.string.phrases_intro))
        when (settings.current.spelling) {
            Spelling.STROKE -> Note(stringResource(R.string.phrases_strokes))
            Spelling.ZHUYIN -> Note(stringResource(R.string.phrases_zhuyin))
            else -> Unit
        }
        ArrowPreference(stringResource(R.string.add_phrase), onClick = { edited = phrases.size })
    }
    if (phrases.isNotEmpty()) {
        Group {
            phrases.forEachIndexed { index, phrase ->
                BasicComponent(
                    title = phrase.text, summary = phrase.shortcut, onClick = { edited = index },
                    endActions = { PageButton(R.drawable.ic_close, stringResource(R.string.remove_phrase, phrase.text)) { settings.preferences.phrases = phrases - phrase } },
                )
            }
        }
    }
    edited?.let { index ->
        PhraseDialog(phrases.getOrNull(index), onDismiss = { edited = null }) { phrase ->
            edited = null
            settings.preferences.phrases = (phrases.take(index) + phrase + phrases.drop(index + 1)).distinct()
        }
    }
}

@Composable
private fun PhraseDialog(phrase: Phrase?, onDismiss: () -> Unit, onPhrase: (Phrase) -> Unit) {
    var text by rememberSaveable(stateSaver = TextFieldValue.Saver) { mutableStateOf(atEnd(phrase?.text)) }
    var shortcut by rememberSaveable(stateSaver = TextFieldValue.Saver) { mutableStateOf(atEnd(phrase?.shortcut)) }
    val focus = remember { FocusRequester() }
    val new = phraseOf(shortcut.text, text.text)
    OverlayDialog(true, title = stringResource(if (phrase == null) R.string.add_phrase else R.string.change_phrase), onDismissRequest = onDismiss) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            TextField(
                text, { text = it }, Modifier.fillMaxWidth().focusRequester(focus).testTag("phrase_text"),
                label = stringResource(R.string.phrase_text), singleLine = true,
            )
            TextField(
                shortcut, { shortcut = it }, Modifier.fillMaxWidth().testTag("phrase_shortcut"),
                label = stringResource(R.string.phrase_shortcut), singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email), // the letters themselves, no Chinese
            )
            Buttons(stringResource(R.string.cancel), stringResource(R.string.ok), onDismiss, { new?.let(onPhrase) }, isEnabled = new != null)
        }
        LaunchedEffect(Unit) { focus.requestFocus() }
    }
}

private fun atEnd(text: String?) = TextFieldValue(text.orEmpty(), TextRange(text.orEmpty().length))
