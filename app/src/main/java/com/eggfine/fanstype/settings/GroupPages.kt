package com.eggfine.fanstype.settings

import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.StringRes
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import com.eggfine.fanstype.R
import com.eggfine.fanstype.design.Design
import com.eggfine.fanstype.engine.FuzzyPinyin
import com.eggfine.fanstype.engine.Spelling
import com.eggfine.fanstype.keyboard.signBoard
import top.yukonga.miuix.kmp.basic.BasicComponentDefaults
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.overlay.OverlayBottomSheet
import top.yukonga.miuix.kmp.preference.ArrowPreference
import top.yukonga.miuix.kmp.preference.OverlayDropdownPreference
import top.yukonga.miuix.kmp.preference.SwitchPreference
import top.yukonga.miuix.kmp.theme.MiuixTheme

/** Everything about what the keyboard looks like. */
@Composable
internal fun LookPage(settings: SettingsState, onBack: () -> Unit, onOpen: (Page) -> Unit) = SettingsPage(stringResource(R.string.look), onBack) {
    Group {
        PageRow(R.drawable.ic_page_colors, Tint.PURPLE, stringResource(R.string.colors), stringResource(R.string.colors_summary)) { onOpen(Page.COLORS) }
        PageRow(R.drawable.ic_page_sizes, Tint.BLUE, stringResource(R.string.sizes), stringResource(R.string.sizes_summary)) { onOpen(Page.SIZES) }
        PageRow(R.drawable.ic_page_keys, Tint.GREEN, stringResource(R.string.layout), stringResource(R.string.layout_summary)) { onOpen(Page.KEYS) }
    }
    Group {
        PageRow(R.drawable.ic_page_tools, Tint.ORANGE, stringResource(R.string.tools), stringResource(R.string.tools_short)) { onOpen(Page.TOOLS) }
        PageRow(
            R.drawable.ic_page_footer, Tint.TEAL, stringResource(R.string.footer), stringResource(R.string.footer_summary),
            stringResource(if (settings.design.footer.isOn) R.string.on else R.string.off),
        ) { onOpen(Page.FOOTER) }
        val preferences = settings.current
        val hands = OneHanded.entries.size // in front of the other forms, as none of them is for one hand
        OverlayDropdownPreference(
            listOf(R.string.form_docked, R.string.one_handed_left, R.string.one_handed_right, R.string.form_floating, R.string.form_split).map { stringResource(it) },
            if (preferences.form == Form.DOCKED) preferences.oneHanded.ordinal else hands - 1 + preferences.form.ordinal,
            stringResource(R.string.form), summary = stringResource(R.string.form_summary), startAction = { RowIcon(R.drawable.ic_page_hand, Tint.PINK) },
            onSelectedIndexChange = {
                when (it) {
                    0 -> preferences.form = Form.DOCKED
                    in 1 until hands -> preferences.oneHanded = OneHanded.entries[it]
                    else -> preferences.form = Form.entries[it - hands + 1]
                }
            },
        )
    }
}

/** How letters become words. */
@Composable
internal fun TypingPage(settings: SettingsState, onBack: () -> Unit, onOpen: (Page) -> Unit) = SettingsPage(stringResource(R.string.typing_page), onBack) {
    val preferences = settings.current
    Group {
        OverlayDropdownPreference(
            Spelling.entries.map { stringResource(it.title) }, preferences.spelling.ordinal, stringResource(R.string.spelling),
            onSelectedIndexChange = { preferences.spelling = Spelling.entries[it] },
        )
        if (preferences.spelling == Spelling.CUSTOM) SchemeRow(preferences) { onOpen(Page.SCHEME) }
        val count = preferences.fuzzy.size
        ArrowPreference(
            stringResource(R.string.fuzzy), enabled = preferences.spelling.hasPinyin,
            endActions = { Value(if (count == 0) stringResource(R.string.off) else pluralStringResource(R.plurals.sounds_on, count, count)) },
            onClick = { onOpen(Page.FUZZY) },
        )
        SwitchPreference(
            preferences.traditional, { preferences.traditional = it }, stringResource(R.string.traditional),
            summary = stringResource(R.string.traditional_summary),
        )
        val pins = preferences.pins.size
        ArrowPreference(
            stringResource(R.string.pins), summary = stringResource(R.string.pins_summary),
            endActions = { if (pins > 0) Value(pluralStringResource(R.plurals.pins_count, pins, pins)) },
            onClick = { onOpen(Page.PINS) },
        )
    }
    Group {
        SwitchPreference(
            preferences.suggests, { preferences.suggests = it }, stringResource(R.string.suggestions), summary = stringResource(R.string.suggestions_summary),
        )
        SwitchPreference(preferences.glides, { preferences.glides = it }, stringResource(R.string.glide), summary = stringResource(R.string.glide_summary))
        SwitchPreference(
            preferences.spacesOut, { preferences.spacesOut = it }, stringResource(R.string.space_out), summary = stringResource(R.string.space_out_summary),
        )
    }
    Group(stringResource(R.string.tips)) {
        Tip(R.string.slide_hint)
        // Nine or fourteen keys have no letters of their own to type these
        if (preferences.spelling.letterKeys.isEmpty() && preferences.spelling.signBoard == null && preferences.spelling.hasPinyin) Tip(R.string.dates_hint)
        if (preferences.spelling == Spelling.FULL) Tip(R.string.parts_hint)
        if (preferences.spelling == Spelling.STROKE) Tip(R.string.stroke_hint)
        if (preferences.spelling == Spelling.WUBI) Tip(R.string.wubi_hint)
        if (preferences.spelling == Spelling.ZHUYIN) Tip(R.string.zhuyin_hint)
    }
}

@Composable
private fun Tip(@StringRes text: Int) = Row(Modifier.padding(horizontal = 16.dp, vertical = 10.dp)) {
    Box(Modifier.padding(top = 7.dp, end = 10.dp).size(5.dp).background(MiuixTheme.colorScheme.primary, CircleShape))
    Text(stringResource(text), color = MiuixTheme.colorScheme.onSurfaceVariantSummary, style = MiuixTheme.textStyles.body2)
}

internal val Spelling.title
    @StringRes get() = when (this) {
        Spelling.FULL -> R.string.spelling_full
        Spelling.NINE_KEYS -> R.string.spelling_nine
        Spelling.FOURTEEN_KEYS -> R.string.spelling_fourteen
        Spelling.FLYPY -> R.string.spelling_flypy
        Spelling.ZIRANMA -> R.string.spelling_ziranma
        Spelling.MSPY -> R.string.spelling_mspy
        Spelling.SOGOU -> R.string.spelling_sogou
        Spelling.ABC -> R.string.spelling_abc
        Spelling.ZIGUANG -> R.string.spelling_ziguang
        Spelling.JIAJIA -> R.string.spelling_jiajia
        Spelling.CUSTOM -> R.string.spelling_custom
        Spelling.STROKE -> R.string.stroke
        Spelling.WUBI -> R.string.spelling_wubi
        Spelling.ZHUYIN -> R.string.zhuyin
    }

/** What can be pasted again and again: copied before, or written by the user. */
@Composable
internal fun ClipsPage(settings: SettingsState, onBack: () -> Unit, onOpen: (Page) -> Unit) = SettingsPage(stringResource(R.string.clips_page), onBack) {
    Group {
        ClipsRow(settings)
        val phrases = settings.current.phrases.size
        ArrowPreference(
            stringResource(R.string.phrases), summary = stringResource(R.string.phrases_summary),
            endActions = { if (phrases > 0) Value(pluralStringResource(R.plurals.phrases_count, phrases, phrases)) },
            onClick = { onOpen(Page.PHRASES) },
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

/** What a new phone needs from this one, and the way back to the beginning. */
@Composable
internal fun BackupPage(settings: SettingsState, onBack: () -> Unit, onOpen: (Page) -> Unit) = SettingsPage(stringResource(R.string.backup), onBack) {
    Group(stringResource(R.string.share)) { ShareRows(settings) }
    Group(stringResource(R.string.learned_group)) { LearnedRows(settings) }
    Group {
        ArrowPreference(stringResource(R.string.import_words), summary = stringResource(R.string.import_words_summary), onClick = { onOpen(Page.WORDS) })
    }
    Group { ResetRow(settings) }
}

/** Passing the whole design on, and taking over that of someone else. */
@Composable
private fun ShareRows(settings: SettingsState) {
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
}

/** Going back to the beginning. */
@Composable
private fun ResetRow(settings: SettingsState) {
    var asksToReset by rememberSaveable { mutableStateOf(false) }
    ArrowPreference(
        stringResource(R.string.reset_all), titleColor = BasicComponentDefaults.titleColor(color = MiuixTheme.colorScheme.error),
        onClick = { asksToReset = true },
    )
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
            stringResource(R.string.learned_contents, learned.wordCount, learned.phrases.size, learned.pins.size),
            onDismiss = settings::dropLearned, onConfirm = settings::takeLearned,
        )
    }
}

@Composable
internal fun AboutPage(onBack: () -> Unit, onOpen: (Page) -> Unit) = SettingsPage(stringResource(R.string.about), onBack) {
    val context = LocalContext.current
    val version = remember { context.packageManager.getPackageInfo(context.packageName, 0).versionName.orEmpty() }
    Column(Modifier.fillMaxWidth().padding(vertical = 28.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.size(84.dp).clip(RoundedCornerShape(24.dp)).background(colorResource(R.color.icon_background)), contentAlignment = Alignment.Center) {
            // The launcher shows no more than the middle of it either
            Image(painterResource(R.drawable.ic_launcher_foreground), null, Modifier.requiredSize(126.dp))
        }
        Text(stringResource(R.string.app_name), Modifier.padding(top = 14.dp), style = MiuixTheme.textStyles.title3, fontWeight = FontWeight.Medium)
        Text(
            stringResource(R.string.version, version), Modifier.padding(top = 4.dp),
            color = MiuixTheme.colorScheme.onSurfaceVariantSummary, style = MiuixTheme.textStyles.footnote1,
        )
    }
    Group {
        PageRow(R.drawable.ic_page_code, Tint.GREY, stringResource(R.string.source), stringResource(R.string.source_summary)) {
            // There may be no browser
            runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, SOURCE.toUri())) }
        }
        PageRow(R.drawable.ic_page_about, Tint.BLUE, stringResource(R.string.licenses)) { onOpen(Page.LICENSES) }
    }
    Note(stringResource(R.string.about_private))
}

private const val SOURCE = "https://github.com/EggFine/Fans-Type"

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
