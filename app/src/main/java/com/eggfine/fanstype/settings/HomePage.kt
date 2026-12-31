package com.eggfine.fanstype.settings

import android.content.Intent
import android.provider.Settings
import androidx.annotation.StringRes
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.eggfine.fanstype.R
import com.eggfine.fanstype.design.Design
import com.eggfine.fanstype.engine.FuzzyPinyin
import com.eggfine.fanstype.engine.Spelling
import top.yukonga.miuix.kmp.basic.BasicComponentDefaults
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextField
import top.yukonga.miuix.kmp.overlay.OverlayBottomSheet
import top.yukonga.miuix.kmp.preference.ArrowPreference
import top.yukonga.miuix.kmp.preference.OverlayDropdownPreference
import top.yukonga.miuix.kmp.preference.SwitchPreference
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Composable
internal fun HomePage(settings: SettingsState, setup: Setup, onOpen: (Page) -> Unit) = SettingsPage(stringResource(R.string.app_name), onBack = null) {
    val context = LocalContext.current
    if (!setup.isSelected) {
        Group {
            Note(stringResource(R.string.intro))
            ArrowPreference(
                stringResource(if (setup.isEnabled) R.string.enable_done else R.string.enable),
                onClick = { context.startActivity(Intent(Settings.ACTION_INPUT_METHOD_SETTINGS)) },
            )
            ArrowPreference(stringResource(R.string.select), enabled = setup.isEnabled, onClick = setup::select)
        }
    }
    TextField(
        rememberTextFieldState(), Modifier.fillMaxWidth().padding(top = 12.dp).testTag("try_it"),
        label = stringResource(R.string.try_it), useLabelAsPlaceholder = true,
    )
    // Half of a second keyboard above the real one would only confuse
    if (!isKeyboardOpen()) {
        Spacer(Modifier.height(12.dp))
        KeyboardPreview(settings, spelling = settings.current.spelling, onPick = { onOpen(Page.COLORS) })
    }

    Group(stringResource(R.string.diy)) {
        ArrowPreference(stringResource(R.string.colors), summary = stringResource(R.string.colors_summary), onClick = { onOpen(Page.COLORS) })
        ArrowPreference(stringResource(R.string.sizes), summary = stringResource(R.string.sizes_summary), onClick = { onOpen(Page.SIZES) })
        ArrowPreference(stringResource(R.string.layout), summary = stringResource(R.string.layout_summary), onClick = { onOpen(Page.KEYS) })
        ArrowPreference(stringResource(R.string.tools), summary = stringResource(R.string.tools_summary), onClick = { onOpen(Page.TOOLS) })
        ArrowPreference(stringResource(R.string.feel), summary = stringResource(R.string.feel_summary), onClick = { onOpen(Page.FEEL) })
    }
    Group(stringResource(R.string.share)) { ShareRows(settings) }

    Group(stringResource(R.string.typing)) {
        val preferences = settings.current
        OverlayDropdownPreference(
            Spelling.entries.map { stringResource(it.title) }, preferences.spelling.ordinal, stringResource(R.string.spelling),
            onSelectedIndexChange = { preferences.spelling = Spelling.entries[it] },
        )
        SwitchPreference(
            preferences.traditional, { preferences.traditional = it }, stringResource(R.string.traditional),
            summary = stringResource(R.string.traditional_summary),
        )
        OverlayDropdownPreference(
            listOf(stringResource(R.string.one_handed_off), stringResource(R.string.one_handed_left), stringResource(R.string.one_handed_right)),
            preferences.oneHanded.ordinal, stringResource(R.string.one_handed),
            onSelectedIndexChange = { preferences.oneHanded = OneHanded.entries[it] },
        )
        val count = preferences.fuzzy.size
        ArrowPreference(
            stringResource(R.string.fuzzy),
            endActions = { Value(if (count == 0) stringResource(R.string.off) else pluralStringResource(R.plurals.sounds_on, count, count)) },
            onClick = { onOpen(Page.FUZZY) },
        )
        SwitchPreference(
            preferences.suggests, { preferences.suggests = it }, stringResource(R.string.suggestions), summary = stringResource(R.string.suggestions_summary),
        )
        SwitchPreference(
            preferences.spacesOut, { preferences.spacesOut = it }, stringResource(R.string.space_out), summary = stringResource(R.string.space_out_summary),
        )
        val phrases = preferences.phrases.size
        ArrowPreference(
            stringResource(R.string.phrases), summary = stringResource(R.string.phrases_summary),
            endActions = { if (phrases > 0) Value(pluralStringResource(R.plurals.phrases_count, phrases, phrases)) },
            onClick = { onOpen(Page.PHRASES) },
        )
        ClipsRow(settings)
        LearnedRows(settings)
        Note(stringResource(R.string.slide_hint))
        // Nine keys have no letters of their own to type these
        if (preferences.spelling != Spelling.NINE_KEYS) Note(stringResource(R.string.dates_hint))
        if (preferences.spelling == Spelling.FULL) Note(stringResource(R.string.parts_hint))
    }
    Group {
        ArrowPreference(stringResource(R.string.licenses), onClick = { onOpen(Page.LICENSES) })
    }
}

private val Spelling.title
    @StringRes get() = when (this) {
        Spelling.FULL -> R.string.spelling_full
        Spelling.NINE_KEYS -> R.string.spelling_nine
        Spelling.FLYPY -> R.string.spelling_flypy
        Spelling.ZIRANMA -> R.string.spelling_ziranma
        Spelling.MSPY -> R.string.spelling_mspy
        Spelling.SOGOU -> R.string.spelling_sogou
        Spelling.ABC -> R.string.spelling_abc
        Spelling.ZIGUANG -> R.string.spelling_ziguang
        Spelling.JIAJIA -> R.string.spelling_jiajia
    }

@Composable
private fun isKeyboardOpen(): Boolean {
    val keyboard = WindowInsets.ime
    val density = LocalDensity.current
    val isOpen by remember(keyboard, density) { derivedStateOf { keyboard.getBottom(density) > 0 } }
    return isOpen
}

@Composable
private fun Value(text: String) = Text(
    text, Modifier.padding(end = 8.dp), color = MiuixTheme.colorScheme.onSurfaceVariantActions, style = MiuixTheme.textStyles.body2,
)

/** Passing the whole design on, taking over that of someone else, and going back to the beginning. */
@Composable
private fun ShareRows(settings: SettingsState) {
    var asksToReset by rememberSaveable { mutableStateOf(false) }
    var asksForFont by rememberSaveable { mutableStateOf(false) }
    var withFont by rememberSaveable { mutableStateOf(false) }
    val export = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { uri ->
        uri?.let { settings.write(it, withFont) }
    }
    val import = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { it?.let(settings::read) }
    val fileName = stringResource(R.string.export_name)
    fun export(font: Boolean) {
        asksForFont = false
        withFont = font
        export.launch(fileName)
    }
    ArrowPreference(
        stringResource(R.string.export), summary = stringResource(R.string.export_summary),
        onClick = { if (settings.design.font == null) export(font = false) else asksForFont = true },
    )
    // Some file managers give it another type
    ArrowPreference(stringResource(R.string.import_), onClick = { import.launch(arrayOf("*/*")) })
    ArrowPreference(
        stringResource(R.string.reset_all), titleColor = BasicComponentDefaults.titleColor(color = MiuixTheme.colorScheme.error),
        onClick = { asksToReset = true },
    )

    settings.imported?.let { design ->
        ConfirmDialog(
            stringResource(R.string.import_question), stringResource(R.string.import_warning),
            onDismiss = settings::dropImported, onConfirm = settings::takeImported,
        ) {
            // Low enough to leave room for the buttons
            KeyboardPreview(settings, Modifier.padding(bottom = 16.dp), settings.withOwnFont(design), share = 0.35f, onPick = {})
        }
    }
    if (asksForFont) {
        ConfirmDialog(
            stringResource(R.string.export_font), stringResource(R.string.export_font_warning),
            onDismiss = { asksForFont = false }, onConfirm = { export(font = true) },
            no = stringResource(R.string.without_font), yes = stringResource(R.string.with_font), onNo = { export(font = false) },
        )
    }
    if (asksToReset) {
        ConfirmDialog(
            stringResource(R.string.reset_all), stringResource(R.string.reset_warning), onDismiss = { asksToReset = false },
            onConfirm = {
                asksToReset = false
                settings.keepFiles(Design())
            },
        )
    }
}

/** Taking what the keyboard has learned to another phone, or keeping it safe. The system does not, as it is personal. */
@Composable
private fun LearnedRows(settings: SettingsState) {
    val export = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { it?.let(settings::writeLearned) }
    val import = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { it?.let(settings::readLearned) }
    val fileName = stringResource(R.string.learned_name)
    ArrowPreference(
        stringResource(R.string.export_learned), summary = stringResource(R.string.export_learned_summary), onClick = { export.launch(fileName) },
    )
    ArrowPreference(
        stringResource(R.string.import_learned), summary = stringResource(R.string.import_learned_summary),
        onClick = { import.launch(arrayOf("*/*")) },
    )
    settings.learned?.let { learned ->
        ConfirmDialog(
            stringResource(R.string.learned_question),
            stringResource(R.string.learned_contents, learned.wordCount, learned.phrases.size),
            onDismiss = settings::dropLearned, onConfirm = settings::takeLearned,
        )
    }
}

@Composable
private fun ClipsRow(settings: SettingsState) {
    val preferences = settings.current
    var asks by rememberSaveable { mutableStateOf(false) }
    SwitchPreference(
        preferences.keepsClips, { on -> if (on || preferences.clips.isEmpty()) preferences.keepsClips = on else asks = true },
        stringResource(R.string.clips), summary = stringResource(R.string.clips_summary),
    )
    if (asks) {
        ConfirmDialog(
            stringResource(R.string.clips_turn_off), stringResource(R.string.clips_turn_off_warning), onDismiss = { asks = false },
            onConfirm = {
                asks = false
                preferences.keepsClips = false
            },
        )
    }
}

@Composable
internal fun FuzzyPage(settings: SettingsState, onBack: () -> Unit) = SettingsPage(stringResource(R.string.fuzzy), onBack) {
    Group {
        val preferences = settings.current
        Note(stringResource(R.string.fuzzy_intro))
        for (sound in FuzzyPinyin.entries) SwitchPreference(preferences.isFuzzy(sound), { preferences.setFuzzy(sound, it) }, sound.label)
    }
}

/** The files engine/native/build.sh collects from what it compiles, and those of the libraries of this app. */
@Composable
internal fun LicensesPage(onBack: () -> Unit) {
    val assets = LocalResources.current.assets
    var shown by rememberSaveable { mutableStateOf<String?>(null) }
    val files = remember { assets.list("licenses").orEmpty().sorted() }
    SettingsPage(stringResource(R.string.licenses), onBack) {
        Group {
            Note(stringResource(R.string.licenses_intro))
            for (file in files) ArrowPreference(file.removeSuffix(".txt"), onClick = { shown = file })
        }
        shown?.let { file ->
            OverlayBottomSheet(true, title = file.removeSuffix(".txt"), onDismissRequest = { shown = null }) {
                val paragraphs = remember(file) { assets.open("licenses/$file").bufferedReader().use { it.readText() }.split(Regex("\n\\s*\n")) }
                LazyColumn(Modifier.fillMaxWidth()) {
                    items(paragraphs) { Text(it, Modifier.padding(bottom = 12.dp), style = MiuixTheme.textStyles.footnote1) }
                }
            }
        }
    }
}
