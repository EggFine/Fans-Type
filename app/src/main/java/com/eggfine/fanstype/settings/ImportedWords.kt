package com.eggfine.fanstype.settings

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.eggfine.fanstype.R
import com.eggfine.fanstype.engine.ImportedWords
import com.eggfine.fanstype.engine.WordFileException
import com.eggfine.fanstype.engine.WordFileProblem
import com.eggfine.fanstype.engine.WordImport
import com.eggfine.fanstype.engine.WordList
import java.io.IOException
import java.util.concurrent.Executors
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.preference.ArrowPreference
import top.yukonga.miuix.kmp.theme.MiuixTheme

/** The files of words that the user has added, and what became of the last one. */
@Stable
internal class WordsState(private val context: Context, private val preferences: Preferences) {
    /** Null until they are known. */
    var lists by mutableStateOf<List<WordList>?>(null)
        private set
    var isBusy by mutableStateOf(false)
        private set
    var message by mutableStateOf<String?>(null)
        private set

    init {
        worker.execute { showLists() }
    }

    fun add(uri: Uri) = change {
        val input = context.contentResolver.openInputStream(uri) ?: throw IOException("no such file")
        describe(input.use { ImportedWords.add(context, nameOf(uri), it) })
    }

    fun remove(list: WordList) = change {
        ImportedWords.remove(context, list)
        null
    }

    private fun change(slow: () -> String?) {
        if (isBusy) return
        isBusy = true
        message = null
        worker.execute {
            // Any app can stand behind the address, with anything in it
            val result = runCatching(slow)
            showLists()
            context.mainExecutor.execute {
                isBusy = false
                message = result.getOrElse { context.getString(titleOf(it)) }
                // Also when only the last step has failed: the files may be others by then
                if (result.exceptionOrNull() !is WordFileException) preferences.restartEngine()
            }
        }
    }

    private fun showLists() {
        val all = runCatching { ImportedWords.lists(context) }.getOrDefault(emptyList())
        context.mainExecutor.execute { lists = all }
    }

    private fun describe(result: WordImport) = buildString {
        append(
            if (result.leftOut == 0) context.getString(R.string.import_words_taken, result.taken)
            else context.getString(R.string.import_words_taken_some, result.taken, result.leftOut),
        )
        if (result.isCut) append(' ').append(context.getString(R.string.import_words_cut))
    }

    private fun titleOf(failure: Throwable) = when ((failure as? WordFileException)?.problem) {
        WordFileProblem.NO_TEXT -> R.string.import_words_no_text
        WordFileProblem.NO_WORDS -> R.string.import_words_none
        WordFileProblem.FULL -> R.string.import_words_full
        null -> R.string.import_words_failed
    }

    private fun nameOf(uri: Uri): String {
        val name = runCatching {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { if (it.moveToFirst()) it.getString(0) else null }
        }.getOrNull() ?: uri.lastPathSegment?.substringAfterLast('/').orEmpty()
        return listOf(".txt", ".yaml", ".dict", ".scel", ".qcel", ".qpyd", ".bdict").fold(name) { rest, ending -> rest.removeSuffix(ending) }
    }

    private companion object {
        /** Outlives the page: an import goes on when that is closed. */
        val worker = Executors.newSingleThreadExecutor()
    }
}

/** Adding whole files of words, and removing them again. */
@Composable
internal fun WordsPage(settings: SettingsState, onBack: () -> Unit) = SettingsPage(stringResource(R.string.import_words), onBack) {
    val context = LocalContext.current
    val state = remember { WordsState(context.applicationContext, settings.preferences) }
    val import = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { it?.let(state::add) }
    var removed by rememberSaveable { mutableStateOf<String?>(null) }
    Group {
        Note(stringResource(R.string.import_words_intro))
        ArrowPreference(
            stringResource(if (state.isBusy) R.string.import_words_busy else R.string.import_words_add), enabled = !state.isBusy, onClick = { import.launch(arrayOf("*/*")) },
        )
        state.message?.let {
            Text(
                it, Modifier.padding(horizontal = 16.dp).padding(bottom = 14.dp).semantics { liveRegion = LiveRegionMode.Polite }, // or nobody would hear it
                style = MiuixTheme.textStyles.body2,
            )
        }
    }
    val lists = state.lists.orEmpty()
    if (lists.isEmpty()) return@SettingsPage
    Group(stringResource(R.string.import_words_lists)) {
        for (list in lists) {
            BasicComponent(
                title = list.name, summary = pluralStringResource(R.plurals.import_words_count, list.count, list.count),
                endActions = {
                    PageButton(R.drawable.ic_close, stringResource(R.string.remove_phrase, list.name), enabled = !state.isBusy) { removed = list.id }
                },
            )
        }
    }
    Note(stringResource(R.string.import_words_note))
    lists.find { it.id == removed }?.let { list ->
        ConfirmDialog(
            stringResource(R.string.import_words_remove, list.name), stringResource(R.string.import_words_remove_warning), onDismiss = { removed = null },
            onConfirm = {
                removed = null
                state.remove(list)
            },
        )
    }
}
