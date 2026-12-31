package com.eggfine.fanstype.settings

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.eggfine.fanstype.R
import com.eggfine.fanstype.design.Footer
import com.eggfine.fanstype.keyboard.KeyAction
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.preference.OverlayDropdownPreference
import top.yukonga.miuix.kmp.theme.MiuixTheme

/** What lies beside the gesture line below the keys. The keyboard has the last word: without that line there is no room for it. */
@Composable
internal fun FooterPage(settings: SettingsState, onBack: () -> Unit) = SettingsPage(stringResource(R.string.footer), onBack) {
    val footer = settings.design.footer
    fun change(new: Footer) = settings.change(settings.design.copy(footer = new))
    Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 12.dp), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        FooterChoice(stringResource(R.string.footer_on), footer.isOn, Modifier.weight(1f), { change(footer.copy(isOn = true)) }) {
            Keys(Modifier.fillMaxWidth().height(82.dp))
            Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp).padding(top = 8.dp), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                Spot(footer.left != null)
                Box(Modifier.width(36.dp).height(3.dp).background(MiuixTheme.colorScheme.onSurface.copy(alpha = 0.35f), CircleShape))
                Spot(footer.right != null)
            }
        }
        FooterChoice(stringResource(R.string.footer_off), !footer.isOn, Modifier.weight(1f), { change(footer.copy(isOn = false)) }) {
            Spacer(Modifier.height(14.dp))
            Keys(Modifier.fillMaxWidth().height(82.dp))
            Box(
                Modifier.padding(top = 7.dp).width(36.dp).height(3.dp).align(Alignment.CenterHorizontally)
                    .background(MiuixTheme.colorScheme.onSurface.copy(alpha = 0.35f), CircleShape),
            )
        }
    }
    val none = stringResource(R.string.nothing)
    val choices = listOf<KeyAction?>(null) + Footer.CHOICES
    val names = choices.map { if (it == null) none else stringResource(it.title) }
    Group(stringResource(R.string.footer_functions)) {
        OverlayDropdownPreference(
            names, choices.indexOf(footer.left), stringResource(R.string.footer_left), enabled = footer.isOn,
            onSelectedIndexChange = { change(footer.copy(left = choices[it])) },
        )
        OverlayDropdownPreference(
            names, choices.indexOf(footer.right), stringResource(R.string.footer_right), enabled = footer.isOn,
            onSelectedIndexChange = { change(footer.copy(right = choices[it])) },
        )
        OverlayDropdownPreference(
            listOf(stringResource(R.string.footer_slides), none), if (footer.slides) 0 else 1, stringResource(R.string.footer_middle), enabled = footer.isOn,
            onSelectedIndexChange = { change(footer.copy(slides = it == 0)) },
        )
    }
    Note(stringResource(R.string.footer_note))
}

/** A picture to choose, with a frame around the chosen one. */
@Composable
private fun FooterChoice(title: String, isChosen: Boolean, modifier: Modifier, onClick: () -> Unit, picture: @Composable ColumnScope.() -> Unit) = Column(
    modifier.selectable(isChosen, interactionSource = null, indication = null, role = Role.RadioButton, onClick = onClick),
    horizontalAlignment = Alignment.CenterHorizontally,
) {
    val colors = MiuixTheme.colorScheme
    Box(Modifier.fillMaxWidth().border(3.dp, if (isChosen) colors.primary else Color.Transparent, RoundedCornerShape(24.dp)).padding(6.dp)) {
        Column(
            Modifier.fillMaxWidth().height(150.dp).clip(RoundedCornerShape(18.dp)).background(colors.surfaceContainer),
            verticalArrangement = Arrangement.Bottom,
        ) {
            Column(Modifier.fillMaxWidth().background(colors.onSurface.copy(alpha = 0.12f)).padding(10.dp), content = picture)
        }
    }
    Text(title, Modifier.padding(top = 8.dp), color = if (isChosen) colors.primary else colors.onSurface, style = MiuixTheme.textStyles.body1)
}

/** Four rows of keys, as far as they can be made out at this size. */
@Composable
private fun Keys(modifier: Modifier) {
    val color = MiuixTheme.colorScheme.surfaceContainer
    Canvas(modifier) {
        val gap = 3.dp.toPx()
        val unit = (size.width + gap) / 10
        val row = (size.height + gap) / 4
        fun key(x: Float, y: Int, width: Float) =
            drawRoundRect(color, Offset(x * unit, y * row), Size(width * unit - gap, row - gap), CornerRadius(2.5.dp.toPx()))
        for (column in 0..9) key(column.toFloat(), 0, 1f)
        for (column in 0..8) key(column + 0.5f, 1, 1f)
        key(0f, 2, 1.5f)
        for (column in 0..6) key(column + 1.5f, 2, 1f)
        key(8.5f, 2, 1.5f)
        key(0f, 3, 1.5f)
        key(1.5f, 3, 1f)
        key(2.5f, 3, 5f)
        key(7.5f, 3, 1f)
        key(8.5f, 3, 1.5f)
    }
}

/** Where there is a button beside the gesture line. */
@Composable
private fun Spot(isThere: Boolean) = Box(
    Modifier.size(14.dp).background(if (isThere) MiuixTheme.colorScheme.primary else Color.Transparent, RoundedCornerShape(5.dp)),
)
