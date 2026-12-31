package com.eggfine.fanstype.settings

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.eggfine.fanstype.R
import com.eggfine.fanstype.design.Amount
import com.eggfine.fanstype.design.Design
import com.eggfine.fanstype.design.Mode
import com.eggfine.fanstype.design.Palette
import com.eggfine.fanstype.design.Shade
import com.eggfine.fanstype.design.Theme
import top.yukonga.miuix.kmp.basic.HsvHueSlider
import top.yukonga.miuix.kmp.basic.HsvSaturationSlider
import top.yukonga.miuix.kmp.basic.HsvValueSlider
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextField
import top.yukonga.miuix.kmp.overlay.OverlayDialog
import top.yukonga.miuix.kmp.preference.ArrowPreference
import top.yukonga.miuix.kmp.preference.OverlayDropdownPreference
import top.yukonga.miuix.kmp.preference.SwitchPreference
import top.yukonga.miuix.kmp.theme.MiuixTheme

internal val Theme.title
    @StringRes get() = when (this) {
        Theme.PLAIN -> R.string.theme_plain
        Theme.SEA -> R.string.theme_sea
        Theme.MINT -> R.string.theme_mint
        Theme.SAKURA -> R.string.theme_sakura
        Theme.CARAMEL -> R.string.theme_caramel
        Theme.LAVENDER -> R.string.theme_lavender
        Theme.GRAPHITE -> R.string.theme_graphite
        Theme.CONTRAST -> R.string.theme_contrast
    }

private val Shade.title
    @StringRes get() = when (this) {
        Shade.BACKGROUND -> R.string.shade_background
        Shade.KEY -> R.string.shade_key
        Shade.SPECIAL -> R.string.shade_special
        Shade.PRESSED -> R.string.shade_pressed
        Shade.TEXT -> R.string.shade_text
        Shade.HINT -> R.string.shade_hint
        Shade.FIRST -> R.string.shade_first
        Shade.OUTLINE -> R.string.shade_outline
    }

private fun Design.palette(isDark: Boolean) = if (isDark) dark else light

private fun Design.with(palette: Palette, isDark: Boolean) = if (isDark) copy(dark = palette) else copy(light = palette)

@Composable
internal fun ColorsPage(settings: SettingsState, onBack: () -> Unit) {
    val design = settings.design
    val startsDark = design.mode == Mode.DARK || design.mode == Mode.SYSTEM && isSystemInDarkTheme()
    var isDark by rememberSaveable { mutableStateOf(startsDark) }
    var edited by rememberSaveable { mutableStateOf<Shade?>(null) }
    SettingsPage(
        stringResource(R.string.colors), onBack,
        onReset = {
            settings.keepFiles(design.with(Theme.PLAIN).copy(mode = Mode.SYSTEM, picture = null).with(Amount.OPACITY, null).with(Amount.VEIL, null))
        },
        pinned = { KeyboardPreview(settings, isDark = isDark) },
    ) {
        Group {
            Tabs(listOf(stringResource(R.string.light), stringResource(R.string.dark)), if (isDark) 1 else 0) { isDark = it == 1 }
            ThemeDots(settings, isDark, Modifier.padding(bottom = 12.dp))
        }
        Group(stringResource(if (isDark) R.string.dark_colors else R.string.light_colors)) {
            for (shade in Shade.entries) {
                if (shade == Shade.OUTLINE && design[Amount.OUTLINE] == 0) continue
                ArrowPreference(
                    stringResource(shade.title),
                    endActions = {
                        Box(
                            Modifier.padding(end = 8.dp).size(26.dp).background(Color(design.palette(isDark)[shade]), CircleShape)
                                .border(1.dp, MiuixTheme.colorScheme.dividerLine, CircleShape),
                        )
                    },
                    onClick = { edited = shade },
                )
            }
        }
        Group(stringResource(R.string.background)) {
            val pick = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { it?.let(settings::addPicture) }
            ArrowPreference(
                stringResource(if (design.picture == null) R.string.add_picture else R.string.change_picture),
                onClick = { pick.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
            )
            if (design.picture != null) {
                ArrowPreference(stringResource(R.string.remove_picture), onClick = { settings.keepFiles(design.copy(picture = null)) })
                AmountRow(settings, Amount.VEIL, R.string.veil, "%")
            }
            AmountRow(settings, Amount.OPACITY, R.string.opacity, "%")
        }
        Group {
            OverlayDropdownPreference(
                listOf(stringResource(R.string.mode_system), stringResource(R.string.mode_light), stringResource(R.string.mode_dark)),
                design.mode.ordinal, stringResource(R.string.mode),
                onSelectedIndexChange = {
                    val mode = Mode.entries[it]
                    settings.change(design.copy(mode = mode))
                    if (mode != Mode.SYSTEM) isDark = mode == Mode.DARK
                },
            )
        }
        edited?.let { shade ->
            ColorDialog(
                stringResource(shade.title), design.palette(isDark)[shade],
                onColor = { settings.preview(settings.design.with(settings.design.palette(isDark).with(shade, it), isDark)) },
                onCancel = {
                    settings.preview(settings.preferences.design)
                    edited = null
                },
                onDone = {
                    settings.keepPreview()
                    edited = null
                },
            )
        }
    }
}

@Composable
internal fun ThemeDots(settings: SettingsState, isDark: Boolean, modifier: Modifier = Modifier) {
    val design = settings.design
    Row(modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 8.dp)) {
        for (theme in Theme.entries) {
            ThemeDot(theme, isDark, design.light == theme.light && design.dark == theme.dark) { settings.change(design.with(theme)) }
        }
    }
}

@Composable
private fun ThemeDot(theme: Theme, isDark: Boolean, isSelected: Boolean, onClick: () -> Unit) {
    val palette = if (isDark) theme.dark else theme.light
    Column(
        Modifier.clip(MiuixCorner).clickable(role = Role.RadioButton, onClick = onClick).semantics { selected = isSelected }
            .padding(horizontal = 9.dp, vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        val ring = if (isSelected) MiuixTheme.colorScheme.primary else MiuixTheme.colorScheme.dividerLine
        Box(
            Modifier.size(46.dp).border(if (isSelected) 2.5.dp else 1.dp, ring, CircleShape).padding(5.dp)
                .background(Color(palette[Shade.BACKGROUND]), CircleShape).border(1.dp, MiuixTheme.colorScheme.dividerLine, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Box(Modifier.size(20.dp).background(Color(palette[Shade.KEY]), CircleShape), contentAlignment = Alignment.Center) {
                Box(Modifier.size(10.dp).background(Color(palette[Shade.FIRST]), CircleShape))
            }
        }
        Text(stringResource(theme.title), style = MiuixTheme.textStyles.footnote1)
    }
}

private val MiuixCorner = androidx.compose.foundation.shape.RoundedCornerShape(12.dp)

/** Three sliders and the code of the colour. The keyboard behind the dialog shows the colour at once. */
@Composable
private fun ColorDialog(title: String, color: Int, onColor: (Int) -> Unit, onCancel: () -> Unit, onDone: () -> Unit) {
    // Kept apart from the colour: black and grey have no hue to read back
    val hsv = remember { FloatArray(3).also { android.graphics.Color.colorToHSV(color, it) } }
    var hue by remember { mutableStateOf(hsv[0]) }
    var saturation by remember { mutableStateOf(hsv[1]) }
    var brightness by remember { mutableStateOf(hsv[2]) }
    var code by remember { mutableStateOf(codeOf(color)) }
    fun moved() {
        val new = Color.hsv(hue.coerceIn(0f, 360f), saturation, brightness).toArgb()
        code = codeOf(new)
        onColor(new)
    }
    OverlayDialog(true, title = title, enableWindowDim = false, onDismissRequest = onCancel) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            HsvHueSlider(hue, { hue = it * 360; moved() })
            HsvSaturationSlider(hue, saturation, { saturation = it; moved() })
            HsvValueSlider(hue, saturation, brightness, { brightness = it; moved() })
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Box(Modifier.size(44.dp).background(Color(color), CircleShape).border(1.dp, MiuixTheme.colorScheme.dividerLine, CircleShape))
                TextField(
                    code,
                    { text ->
                        code = text.take(7)
                        text.removePrefix("#").takeIf { it.length == 6 }?.toIntOrNull(16)?.let { rgb ->
                            val new = FloatArray(3).also { android.graphics.Color.colorToHSV(rgb, it) }
                            hue = new[0]
                            saturation = new[1]
                            brightness = new[2]
                            onColor(rgb)
                        }
                    },
                    Modifier.weight(1f), label = stringResource(R.string.color_code), singleLine = true,
                )
            }
            Buttons(stringResource(R.string.cancel), stringResource(R.string.ok), onCancel, onDone)
        }
    }
}

private fun codeOf(color: Int) = "#%06X".format(color and 0xffffff)

@Composable
internal fun SizesPage(settings: SettingsState, onBack: () -> Unit) = SettingsPage(
    stringResource(R.string.sizes), onBack,
    onReset = {
        settings.keepFiles(
            listOf(
                Amount.RADIUS, Amount.GAP_X, Amount.GAP_Y, Amount.OUTLINE, Amount.ROW_HEIGHT, Amount.ROW_HEIGHT_LANDSCAPE, Amount.BAR_HEIGHT,
                Amount.BOTTOM, Amount.CORNERS, Amount.LETTER_SIZE, Amount.HINT_SIZE, Amount.CANDIDATE_SIZE,
            ).fold(settings.design.copy(font = null, capitals = true)) { design, amount -> design.with(amount, null) },
        )
    },
    pinned = { KeyboardPreview(settings) },
) {
    Group(stringResource(R.string.shape)) {
        AmountRow(settings, Amount.RADIUS, R.string.radius, "")
        AmountRow(settings, Amount.GAP_X, R.string.gap_x, "")
        AmountRow(settings, Amount.GAP_Y, R.string.gap_y, "")
        AmountRow(settings, Amount.OUTLINE, R.string.outline, "")
        AmountRow(settings, Amount.CORNERS, R.string.corners, "")
    }
    Group(stringResource(R.string.height)) {
        AmountRow(settings, Amount.ROW_HEIGHT, R.string.row_height, "")
        AmountRow(settings, Amount.ROW_HEIGHT_LANDSCAPE, R.string.row_height_landscape, "")
        AmountRow(settings, Amount.BAR_HEIGHT, R.string.bar_height, "")
        AmountRow(settings, Amount.BOTTOM, R.string.bottom, "")
    }
    Group(stringResource(R.string.text)) {
        SwitchPreference(settings.design.capitals, { settings.change(settings.design.copy(capitals = it)) }, stringResource(R.string.capitals))
        AmountRow(settings, Amount.LETTER_SIZE, R.string.letter_size, "%")
        AmountRow(settings, Amount.HINT_SIZE, R.string.hint_size, "%")
        AmountRow(settings, Amount.CANDIDATE_SIZE, R.string.candidate_size, "%")
        val pick = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { it?.let(settings::addFont) }
        ArrowPreference(
            stringResource(if (settings.design.font == null) R.string.add_font else R.string.change_font),
            summary = stringResource(R.string.font_summary), onClick = { pick.launch(arrayOf("*/*")) },
        )
        if (settings.design.font != null) {
            ArrowPreference(stringResource(R.string.remove_font), onClick = { settings.keepFiles(settings.design.copy(font = null)) })
        }
    }
}

@Composable
internal fun FeelPage(settings: SettingsState, onBack: () -> Unit) = SettingsPage(
    stringResource(R.string.feel), onBack,
    onReset = {
        val preferences = settings.preferences
        preferences.vibrate = true
        preferences.sound = false
        preferences.enlarge = true
        preferences.swipeUp = true
        preferences.swipeToClear = true
        settings.change(
            listOf(Amount.VIBRATION, Amount.VOLUME, Amount.HOLD_DELAY, Amount.SLIDE_STEP).fold(settings.design) { design, amount -> design.with(amount, null) },
        )
    },
    pinned = { KeyboardPreview(settings) },
) {
    Group {
        val preferences = settings.current
        Note(stringResource(R.string.feel_hint))
        SwitchPreference(preferences.vibrate, { preferences.vibrate = it }, stringResource(R.string.vibrate))
        AmountRow(settings, Amount.VIBRATION, R.string.vibration, "%", R.string.as_system, preferences.vibrate)
        SwitchPreference(preferences.sound, { preferences.sound = it }, stringResource(R.string.sound))
        AmountRow(settings, Amount.VOLUME, R.string.volume, "%", R.string.as_system, preferences.sound)
    }
    Group {
        val preferences = settings.current
        SwitchPreference(preferences.enlarge, { preferences.enlarge = it }, stringResource(R.string.enlarge))
        SwitchPreference(preferences.swipeUp, { preferences.swipeUp = it }, stringResource(R.string.swipe_up), summary = stringResource(R.string.swipe_up_hint))
        SwitchPreference(
            preferences.swipeToClear, { preferences.swipeToClear = it }, stringResource(R.string.swipe_to_clear),
            summary = stringResource(R.string.swipe_to_clear_hint),
        )
        AmountRow(settings, Amount.HOLD_DELAY, R.string.hold_delay, " ms", R.string.as_system)
        AmountRow(settings, Amount.SLIDE_STEP, R.string.slide_step, "")
    }
}
