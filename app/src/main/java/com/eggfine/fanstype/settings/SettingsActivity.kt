package com.eggfine.fanstype.settings

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTagsAsResourceId
import com.eggfine.fanstype.engine.RimeEngine
import kotlin.concurrent.thread
import top.yukonga.miuix.kmp.theme.ColorSchemeMode
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.theme.ThemeController

/** The app itself: how to turn the keyboard on, and everything that can be made different about it. */
class SettingsActivity : ComponentActivity() {
    private val setup by lazy { Setup(this) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val preferences = Preferences(this)
        setContent {
            val isDark = isSystemInDarkTheme()
            LaunchedEffect(isDark) {
                val bars = if (isDark) SystemBarStyle.dark(0) else SystemBarStyle.light(0, 0)
                enableEdgeToEdge(bars, bars)
            }
            MiuixTheme(remember { ThemeController(ColorSchemeMode.System) }) {
                Pages(rememberSettings(preferences), setup)
            }
        }
        // While the user is still reading, so that Chinese works from the first word on
        if (savedInstanceState == null) thread { runCatching { RimeEngine.prepare(applicationContext) } }
    }

    /** The keyboard picker is a dialog: closing it returns the focus without resuming the activity. */
    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) setup.check()
    }
}

enum class Page { HOME, COLORS, SIZES, KEYS, TOOLS, FEEL, FUZZY, PHRASES, LICENSES }

/** The pages lie one level below the first one. */
@Composable
internal fun Pages(settings: SettingsState, setup: Setup) {
    var page by rememberSaveable { mutableStateOf(Page.HOME) }
    val states = rememberSaveableStateHolder()
    BackHandler(page != Page.HOME) { page = Page.HOME }
    AnimatedContent(
        page,
        Modifier.semantics { testTagsAsResourceId = true }, // for tools/smoke-test.sh
        transitionSpec = {
            val forward = if (targetState == Page.HOME) -1 else 1
            (slideInHorizontally { it / 4 * forward } + fadeIn()) togetherWith (slideOutHorizontally { -it / 4 * forward } + fadeOut())
        },
        label = "page",
    ) { shown ->
        states.SaveableStateProvider(shown) {
            val back = { page = Page.HOME }
            when (shown) {
                Page.HOME -> HomePage(settings, setup, onOpen = { page = it })
                Page.COLORS -> ColorsPage(settings, back)
                Page.SIZES -> SizesPage(settings, back)
                Page.KEYS -> KeysPage(settings, back)
                Page.TOOLS -> ToolsPage(settings, back)
                Page.FEEL -> FeelPage(settings, back)
                Page.FUZZY -> FuzzyPage(settings, back)
                Page.PHRASES -> PhrasesPage(settings, back)
                Page.LICENSES -> LicensesPage(back)
            }
        }
    }
}
