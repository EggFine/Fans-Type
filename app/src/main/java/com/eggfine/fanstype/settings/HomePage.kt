package com.eggfine.fanstype.settings

import android.content.Intent
import android.provider.Settings
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.eggfine.fanstype.R
import com.eggfine.fanstype.design.Mode
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextField
import top.yukonga.miuix.kmp.preference.ArrowPreference
import top.yukonga.miuix.kmp.theme.MiuixTheme

/** The way to all other pages, and what is wanted most: turning the keyboard on, trying it, and another look for it. */
@Composable
internal fun HomePage(settings: SettingsState, setup: Setup, onOpen: (Page) -> Unit) = SettingsPage(stringResource(R.string.app_name), onBack = null) {
    if (!setup.isSelected) SetupSteps(setup)
    Spacer(Modifier.height(12.dp))
    // Half of a second keyboard above the real one would only confuse
    if (!isKeyboardOpen()) {
        val mode = settings.design.mode
        val isDark = mode == Mode.DARK || mode == Mode.SYSTEM && isSystemInDarkTheme()
        Card(Modifier.fillMaxWidth()) {
            KeyboardPreview(settings, spelling = settings.current.spelling, onPick = { onOpen(Page.COLORS) })
            ThemeDots(settings, isDark, Modifier.padding(vertical = 8.dp))
        }
        Spacer(Modifier.height(12.dp))
    }
    TextField(
        rememberTextFieldState(), Modifier.fillMaxWidth().testTag("try_it"), label = stringResource(R.string.try_it), useLabelAsPlaceholder = true,
    )
    Group {
        PageRow(R.drawable.ic_page_look, Tint.PURPLE, stringResource(R.string.look), stringResource(R.string.look_summary)) { onOpen(Page.LOOK) }
        PageRow(R.drawable.ic_page_typing, Tint.BLUE, stringResource(R.string.typing_page), stringResource(R.string.typing_summary)) { onOpen(Page.TYPING) }
        PageRow(R.drawable.ic_page_feel, Tint.ORANGE, stringResource(R.string.feel), stringResource(R.string.feel_summary)) { onOpen(Page.FEEL) }
        PageRow(R.drawable.ic_page_clips, Tint.GREEN, stringResource(R.string.clips_page), stringResource(R.string.clips_page_summary)) { onOpen(Page.CLIPS) }
    }
    Group {
        PageRow(R.drawable.ic_page_backup, Tint.TEAL, stringResource(R.string.backup), stringResource(R.string.backup_summary)) { onOpen(Page.BACKUP) }
        PageRow(R.drawable.ic_page_typed, Tint.PINK, stringResource(R.string.typed), stringResource(R.string.typed_summary)) { onOpen(Page.TYPED) }
        PageRow(R.drawable.ic_page_about, Tint.GREY, stringResource(R.string.about)) { onOpen(Page.ABOUT) }
    }
}

/** What has to be done before the keyboard can be used, until it is. */
@Composable
private fun SetupSteps(setup: Setup) = Group {
    val context = LocalContext.current
    Text(
        stringResource(R.string.setup), Modifier.padding(horizontal = 16.dp).padding(top = 16.dp),
        style = MiuixTheme.textStyles.title4, fontWeight = FontWeight.Medium,
    )
    Text(
        stringResource(R.string.setup_intro), Modifier.padding(horizontal = 16.dp).padding(top = 4.dp, bottom = 4.dp),
        color = MiuixTheme.colorScheme.onSurfaceVariantSummary, style = MiuixTheme.textStyles.footnote1,
    )
    ArrowPreference(
        stringResource(R.string.setup_enable), summary = stringResource(if (setup.isEnabled) R.string.setup_enabled else R.string.setup_enable_summary),
        startAction = { Step(1, isDone = setup.isEnabled, isNext = !setup.isEnabled) },
        onClick = { context.startActivity(Intent(Settings.ACTION_INPUT_METHOD_SETTINGS)) },
    )
    ArrowPreference(
        stringResource(R.string.setup_select), summary = stringResource(R.string.setup_select_summary), enabled = setup.isEnabled,
        startAction = { Step(2, isDone = false, isNext = setup.isEnabled) }, onClick = setup::select,
    )
}

/** The number of a step, or a tick. The one to do next stands out. */
@Composable
private fun Step(number: Int, isDone: Boolean, isNext: Boolean) {
    val colors = MiuixTheme.colorScheme
    val background = if (isDone) Tint.GREEN else if (isNext) colors.primary else colors.secondaryContainer
    Box(Modifier.padding(end = 6.dp).size(28.dp).background(background, CircleShape), contentAlignment = Alignment.Center) {
        if (isDone) {
            Icon(painterResource(R.drawable.ic_page_check), null, Modifier.size(18.dp), tint = Color.White)
        } else {
            Text("$number", color = if (isNext) colors.onPrimary else colors.onSecondaryContainer, style = MiuixTheme.textStyles.body2)
        }
    }
}

@Composable
private fun isKeyboardOpen(): Boolean {
    val keyboard = WindowInsets.ime
    val density = LocalDensity.current
    val isOpen by remember(keyboard, density) { derivedStateOf { keyboard.getBottom(density) > 0 } }
    return isOpen
}
