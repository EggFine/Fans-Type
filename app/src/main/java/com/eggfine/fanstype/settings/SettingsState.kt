package com.eggfine.fanstype.settings

import android.content.ComponentName
import android.content.Context
import android.net.Uri
import android.provider.Settings
import android.view.inputmethod.InputMethodManager
import android.widget.Toast
import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import com.eggfine.fanstype.R
import com.eggfine.fanstype.design.Design
import com.eggfine.fanstype.design.DesignFiles
import com.eggfine.fanstype.engine.RimeEngine
import java.io.IOException
import java.util.concurrent.Executors

/** What the pages show and change. */
@Stable
internal class SettingsState(private val context: Context, val preferences: Preferences) {
    private val files = DesignFiles(context)

    /** As it is drawn on the page. While a finger moves a slider this is ahead of what is stored. */
    var design by mutableStateOf(preferences.design)
        private set

    /** Counts the changes to everything but the design. */
    private var changes by mutableIntStateOf(0)

    /** A design from a file, until the user has decided whether to take it. */
    var imported by mutableStateOf<Design?>(null)
        private set

    /** What the keyboard has learned on this or another phone, from a file, until the user has decided whether to add it. */
    var learned by mutableStateOf<Learned?>(null)
        private set

    /** The preferences for a page to show: it is drawn again after a change. */
    val current: Preferences get() = changes.let { preferences }

    init {
        worker.execute { preferences.design.let { files.clean(it, it) } } // what an earlier page has left behind
    }

    /** Shows a design without keeping it yet. The keyboard is only built anew once the finger is lifted. */
    fun preview(design: Design) {
        this.design = design
    }

    fun change(design: Design) {
        this.design = design
        if (design != preferences.design) preferences.design = design
    }

    fun keepPreview() = change(design)

    fun observe(): () -> Unit = preferences.observe { setting ->
        if (setting == Setting.DESIGN) design = preferences.design else changes++
    }

    fun addPicture(uri: Uri) = work(R.string.no_picture, { files.addPicture(uri) }) { keepFiles(preferences.design.copy(picture = it)) }

    fun addFont(uri: Uri) = work(R.string.no_font, { files.addFont(uri) }) { keepFiles(preferences.design.copy(font = it)) }

    fun read(uri: Uri) = work(R.string.no_design, { files.import(uri) }) {
        dropImported()
        imported = it
    }

    /** Not every file has a font: the one in use stays then. */
    fun withOwnFont(design: Design) = design.copy(font = design.font ?: this.design.font)

    fun takeImported() {
        val design = imported ?: return
        imported = null
        keepFiles(withOwnFont(design))
    }

    fun dropImported() {
        val design = imported ?: return
        imported = null
        worker.execute { files.clean(design, preferences.design) }
    }

    fun write(uri: Uri, withFont: Boolean) {
        val design = design
        work(R.string.not_exported, { outputTo(uri).use { files.export(design, withFont, it) } }) { say(R.string.exported) }
    }

    fun writeLearned(uri: Uri) {
        val phrases = preferences.phrases
        val pins = preferences.pins
        work(R.string.not_exported, {
            val learned = Learned(RimeEngine.exportWords(context) { preferences.engineChoices }, phrases, pins)
            outputTo(uri).use(learned::writeTo) // empties the file, so only now
        }) { say(R.string.exported) }
    }

    private fun outputTo(uri: Uri) = context.contentResolver.openOutputStream(uri, "wt") ?: throw IOException("cannot write")

    fun readLearned(uri: Uri) = work(R.string.no_learned, {
        context.contentResolver.openInputStream(uri)?.use(::learnedFrom) ?: throw IOException("no such file")
    }) { learned = it }

    fun takeLearned() {
        val learned = learned ?: return
        if (isMerging) return // the question stays until the file before this one is done
        isMerging = true
        dropLearned()
        work(R.string.learned_not_added, { RimeEngine.importWords(context, learned.words) }, onFailure = { isMerging = false }) {
            preferences.addImported(learned.phrases, learned.pins) // the keyboard lets go of its engine before this returns
            // Without a keyboard in use nobody else would open the engine, which takes the words in
            work(R.string.engine_failed, { RimeEngine.takeImports(context) { preferences.engineChoices } }, onFailure = { isMerging = false }) {
                isMerging = false
                say(R.string.learned_added)
            }
        }
    }

    fun dropLearned() {
        learned = null
    }

    /** Changes to a design with other files, and deletes those that belonged only to the old one. */
    fun keepFiles(design: Design) {
        val old = preferences.design
        change(design)
        worker.execute { files.clean(old, preferences.design) }
    }

    private fun <T> work(@StringRes failure: Int, slow: () -> T, onFailure: () -> Unit = {}, onDone: (T) -> Unit) = worker.execute {
        // Any app can stand behind the address, with anything in it. What takes too much memory or is nested too deeply
        // counts as unreadable: an error would end the process, and with it the keyboard.
        val result = runCatching(slow)
        context.mainExecutor.execute {
            result.fold(onDone) {
                onFailure()
                say(failure)
            }
        }
    }

    private fun say(@StringRes message: Int) = Toast.makeText(context, message, Toast.LENGTH_LONG).show()

    private companion object {
        /** Outlives the page: a picture may still be on its way when that is closed. */
        val worker = Executors.newSingleThreadExecutor()

        /** For the main thread. A second import could close the engine that the keyboard has just been given for the first. */
        var isMerging = false
    }
}

@Composable
internal fun rememberSettings(preferences: Preferences): SettingsState {
    val context = LocalContext.current
    val state = remember { SettingsState(context, preferences) }
    DisposableEffect(state) {
        val stopObserving = state.observe()
        onDispose { stopObserving() }
    }
    return state
}

/** The two steps Android requires before a new keyboard can be used. */
@Stable
internal class Setup(private val context: Context) {
    var isEnabled by mutableStateOf(false)
        private set
    var isSelected by mutableStateOf(false)
        private set

    init {
        check()
    }

    fun check() {
        isEnabled = context.getSystemService(InputMethodManager::class.java).enabledInputMethodList.any { it.packageName == context.packageName }
        val current = Settings.Secure.getString(context.contentResolver, Settings.Secure.DEFAULT_INPUT_METHOD)
        isSelected = isEnabled && current?.let(ComponentName::unflattenFromString)?.packageName == context.packageName
    }

    fun select() = context.getSystemService(InputMethodManager::class.java).showInputMethodPicker()
}
