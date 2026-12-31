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
import java.io.IOException
import java.util.concurrent.Executors

/** What the pages show and change. */
@Stable
internal class SettingsState(private val context: Context, val preferences: Preferences) {
    private val files = DesignFiles(context)
    private val worker = Executors.newSingleThreadExecutor()

    /** As it is drawn on the page. While a finger moves a slider this is ahead of what is stored. */
    var design by mutableStateOf(preferences.design)
        private set

    /** Counts the changes to everything but the design, so that the pages read the preferences again. */
    var changes by mutableIntStateOf(0)
        private set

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

    fun addPicture(uri: Uri) = work(R.string.no_picture, { files.addPicture(uri) }) { keepFiles(design.copy(picture = it)) }

    fun addFont(uri: Uri) = work(R.string.no_font, { files.addFont(uri) }) { keepFiles(design.copy(font = it)) }

    fun read(uri: Uri, onRead: (Design) -> Unit) = work(R.string.no_design, { files.import(uri) }, onRead)

    fun write(uri: Uri) {
        val design = design
        work(R.string.not_exported, {
            val text = files.export(design)
            context.contentResolver.openOutputStream(uri, "wt")?.use { it.write(text.encodeToByteArray()) } ?: throw IOException("cannot write")
        }) { say(R.string.exported) }
    }

    /** Changes to a design with other files, and deletes those that belonged only to the old one. */
    fun keepFiles(design: Design) {
        change(design)
        worker.execute { files.keepOnly(design) }
    }

    private fun <T> work(@StringRes failure: Int, slow: () -> T, onDone: (T) -> Unit) = worker.execute {
        // Any app can stand behind the address, with anything in it: too little memory for a picture counts as unreadable
        val result = try {
            Result.success(slow())
        } catch (e: Exception) {
            Result.failure(e)
        } catch (e: OutOfMemoryError) {
            Result.failure(e)
        }
        context.mainExecutor.execute { result.fold(onDone) { say(failure) } }
    }

    private fun say(@StringRes message: Int) = Toast.makeText(context, message, Toast.LENGTH_LONG).show()

    fun close() = worker.shutdown()
}

@Composable
internal fun rememberSettings(preferences: Preferences): SettingsState {
    val context = LocalContext.current
    val state = remember { SettingsState(context, preferences) }
    DisposableEffect(state) {
        val stopObserving = state.observe()
        onDispose {
            stopObserving()
            state.close()
        }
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
