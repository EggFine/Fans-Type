package com.eggfine.fanstype.settings

import android.content.Intent
import android.content.res.Configuration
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
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.tappableElement
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTagsAsResourceId
import androidx.compose.ui.unit.LayoutDirection
import com.eggfine.fanstype.engine.RimeEngine
import kotlin.concurrent.thread
import top.yukonga.miuix.kmp.theme.ColorSchemeMode
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.theme.ThemeController

/** The app itself: how to turn the keyboard on, and everything that can be made different about it. */
class SettingsActivity : ComponentActivity() {
    private val setup by lazy { Setup(this) }

    /** The page that the keyboard asks for, until it is shown. */
    private var wanted by mutableStateOf<Page?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Before the first frame, which would otherwise have a bar of its own colour below
        drawBehindBars(resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES)
        val preferences = Preferences(this)
        if (savedInstanceState == null) wanted = pageOf(intent)
        setContent {
            val isDark = isSystemInDarkTheme()
            LaunchedEffect(isDark) { drawBehindBars(isDark) }
            // Buttons to navigate would stand in the middle of the text without a veil. The gesture line needs none.
            val bars = WindowInsets.tappableElement
            val density = LocalDensity.current
            val hasButtons = bars.getBottom(density) + bars.getLeft(density, LayoutDirection.Ltr) + bars.getRight(density, LayoutDirection.Ltr) > 0
            LaunchedEffect(isDark, hasButtons) { window.isNavigationBarContrastEnforced = hasButtons }
            MiuixTheme(remember { ThemeController(ColorSchemeMode.System) }) {
                Pages(rememberSettings(preferences), setup, wanted, onShown = { wanted = null })
            }
        }
        // While the user is still reading, so that Chinese works from the first word on
        if (savedInstanceState == null) thread { runCatching { RimeEngine.prepare(applicationContext) } }
    }

    /** The pages reach to the edges of the screen, below the gesture line as well. */
    private fun drawBehindBars(isDark: Boolean) {
        val bars = if (isDark) SystemBarStyle.dark(0) else SystemBarStyle.light(0, 0)
        enableEdgeToEdge(bars, bars)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        wanted = pageOf(intent)
    }

    private fun pageOf(intent: Intent) = Page.entries.find { it.name == intent.getStringExtra(PAGE) }

    /** The keyboard picker is a dialog: closing it returns the focus without resuming the activity. */
    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) setup.check()
    }

    companion object {
        /** The name of a [Page] to begin with. */
        const val PAGE = "page"
    }
}

enum class Page {
    HOME, LOOK, COLORS, SIZES, KEYS, TOOLS, FOOTER, TYPING, SCHEME, FUZZY, PINS, FEEL, CLIPS, PHRASES, BACKUP, WORDS, TYPED, ABOUT, LICENSES;

    /** The page that has the way to this one, and to which Back returns. */
    val parent: Page?
        get() = when (this) {
            HOME -> null
            COLORS, SIZES, KEYS, TOOLS, FOOTER -> LOOK
            SCHEME, FUZZY, PINS -> TYPING
            PHRASES -> CLIPS
            WORDS -> BACKUP
            LICENSES -> ABOUT
            LOOK, TYPING, FEEL, CLIPS, BACKUP, TYPED, ABOUT -> HOME
        }

    internal val depth: Int get() = parent?.let { it.depth + 1 } ?: 0
}

@Composable
internal fun Pages(settings: SettingsState, setup: Setup, wanted: Page? = null, onShown: () -> Unit = {}) {
    var page by rememberSaveable { mutableStateOf(wanted ?: Page.HOME) }
    LaunchedEffect(wanted) {
        page = wanted ?: return@LaunchedEffect
        onShown()
    }
    val states = rememberSaveableStateHolder()
    BackHandler(page != Page.HOME) { page = page.parent ?: Page.HOME }
    AnimatedContent(
        page,
        Modifier.semantics { testTagsAsResourceId = true }, // for tools/smoke-test.sh
        transitionSpec = {
            val forward = if (targetState.depth < initialState.depth) -1 else 1
            (slideInHorizontally { it / 4 * forward } + fadeIn()) togetherWith (slideOutHorizontally { -it / 4 * forward } + fadeOut())
        },
        label = "page",
    ) { shown ->
        states.SaveableStateProvider(shown) {
            val back = { page = shown.parent ?: Page.HOME }
            val open = { next: Page -> page = next }
            when (shown) {
                Page.HOME -> HomePage(settings, setup, open)
                Page.LOOK -> LookPage(settings, back, open)
                Page.COLORS -> ColorsPage(settings, back)
                Page.SIZES -> SizesPage(settings, back)
                Page.KEYS -> KeysPage(settings, back)
                Page.TOOLS -> ToolsPage(settings, back)
                Page.FOOTER -> FooterPage(settings, back)
                Page.TYPING -> TypingPage(settings, back, open)
                Page.FEEL -> FeelPage(settings, back)
                Page.SCHEME -> SchemePage(settings, back)
                Page.FUZZY -> FuzzyPage(settings, back)
                Page.PINS -> PinsPage(settings, back)
                Page.CLIPS -> ClipsPage(settings, back, open)
                Page.PHRASES -> PhrasesPage(settings, back)
                Page.BACKUP -> BackupPage(settings, back, open)
                Page.WORDS -> WordsPage(settings, back)
                Page.TYPED -> TypedPage(settings, back)
                Page.ABOUT -> AboutPage(back, open)
                Page.LICENSES -> LicensesPage(back)
            }
        }
    }
}
