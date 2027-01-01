package com.eggfine.fanstype.settings

import android.content.Context
import android.content.res.Configuration
import android.view.WindowInsets as ViewInsets
import android.widget.FrameLayout
import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.eggfine.fanstype.R
import com.eggfine.fanstype.design.Amount
import com.eggfine.fanstype.design.Design
import com.eggfine.fanstype.design.Look
import com.eggfine.fanstype.engine.DoublePinyin
import com.eggfine.fanstype.engine.Spelling
import com.eggfine.fanstype.keyboard.Board
import com.eggfine.fanstype.keyboard.EditAction
import com.eggfine.fanstype.keyboard.Feedback
import com.eggfine.fanstype.keyboard.InputView
import com.eggfine.fanstype.keyboard.PanelListener
import com.eggfine.fanstype.keyboard.Picks
import com.eggfine.fanstype.keyboard.signBoard
import kotlin.math.roundToInt
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.MiuixScrollBehavior
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.basic.SmallTopAppBar
import top.yukonga.miuix.kmp.basic.TabRowWithContour
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.basic.TextField
import top.yukonga.miuix.kmp.basic.TopAppBar
import top.yukonga.miuix.kmp.overlay.OverlayDialog
import top.yukonga.miuix.kmp.preference.ArrowPreference
import top.yukonga.miuix.kmp.preference.SliderPreference
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * A page that scrolls below its title, and behind the gesture line at the bottom. Dialogs belong inside [content]: the page draws them.
 * @param onBack null on the first page
 * @param pinned stays in view while the rest scrolls: above it, or beside it on a wide screen. There is no room for a large title then.
 */
@Composable
internal fun SettingsPage(
    title: String,
    onBack: (() -> Unit)?,
    onReset: (() -> Unit)? = null,
    pinned: (@Composable () -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val isWide = LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE
    val hasLargeTitle = pinned == null && !isWide
    val scrollBehavior = if (hasLargeTitle) MiuixScrollBehavior() else null
    val navigationIcon = @Composable {
        if (onBack != null) {
            PageButton(R.drawable.ic_page_back, stringResource(R.string.back), onClick = onBack)
        }
    }
    // Shows behind the round corners of the keyboard, for which the page itself ends higher
    Box(Modifier.fillMaxSize().background(MiuixTheme.colorScheme.surface)) {
        Scaffold(
            Modifier.imePadding(),
            topBar = {
                if (scrollBehavior != null) {
                    TopAppBar(title, navigationIcon = navigationIcon, scrollBehavior = scrollBehavior)
                } else {
                    SmallTopAppBar(
                        title, navigationIcon = navigationIcon,
                        actions = {
                            if (onReset != null) TextButton(
                                stringResource(R.string.reset), onReset, Modifier.padding(end = 12.dp), minHeight = 32.dp, cornerRadius = 16.dp,
                                insideMargin = PaddingValues(horizontal = 12.dp, vertical = 6.dp), textStyle = MiuixTheme.textStyles.footnote1,
                            )
                        },
                    )
                }
            },
        ) { bars ->
            val direction = LocalLayoutDirection.current
            val page = @Composable { modifier: Modifier ->
                Column(
                    modifier
                        // Only together with a title that shrinks: it takes every drag for itself until a title says how far it can
                        .then(if (scrollBehavior != null) Modifier.nestedScroll(scrollBehavior.nestedScrollConnection) else Modifier)
                        .verticalScroll(rememberScrollState())
                        .testTag(if (onBack == null) "first_page" else "page") // for tools/smoke-test.sh
                        .padding(horizontal = 12.dp),
                ) {
                    content()
                    Spacer(Modifier.height(24.dp + bars.calculateBottomPadding()))
                }
            }
            // The bar below is left to the page, which scrolls behind it
            val sides = Modifier.padding(bars.calculateStartPadding(direction), bars.calculateTopPadding(), bars.calculateEndPadding(direction))
            if (pinned != null && isWide) {
                Row(sides) {
                    Box(Modifier.weight(1f).padding(start = 12.dp)) { pinned() }
                    page(Modifier.weight(1f).fillMaxHeight())
                }
            } else {
                Column(sides) {
                    if (pinned != null) Box(Modifier.padding(horizontal = 12.dp).padding(bottom = 4.dp)) { pinned() }
                    page(Modifier.fillMaxSize())
                }
            }
        }
    }
}

/** A row with a picture that leads to another page. */
@Composable
internal fun PageRow(icon: Int, tint: Color, title: String, summary: String? = null, value: String? = null, onClick: () -> Unit) = ArrowPreference(
    title, summary = summary, startAction = { RowIcon(icon, tint) }, endActions = { if (value != null) Value(value) }, onClick = onClick,
)

/** The picture in front of a row, white on its own colour. */
@Composable
internal fun RowIcon(icon: Int, tint: Color) = Box(
    Modifier.padding(end = 6.dp).size(34.dp).background(tint, RoundedCornerShape(10.dp)), contentAlignment = Alignment.Center,
) {
    Icon(painterResource(icon), null, Modifier.size(21.dp), tint = Color.White)
}

/** What is chosen, at the end of the row that leads to the choice. */
@Composable
internal fun Value(text: String) = Text(
    text, Modifier.padding(end = 8.dp), color = MiuixTheme.colorScheme.onSurfaceVariantActions, style = MiuixTheme.textStyles.body2,
)

/** The colours behind the pictures of the rows. White is readable on all of them. */
internal object Tint {
    val BLUE = Color(0xFF3B82F6)
    val PURPLE = Color(0xFF7C5CF5)
    val ORANGE = Color(0xFFF08A24)
    val GREEN = Color(0xFF26A869)
    val TEAL = Color(0xFF1199AE)
    val PINK = Color(0xFFE5588A)
    val GREY = Color(0xFF7F8896)
}

/** A card with rows. */
@Composable
internal fun Group(title: String? = null, content: @Composable ColumnScope.() -> Unit) {
    if (title != null) SmallTitle(title, Modifier.padding(top = 8.dp), insideMargin = PaddingValues(16.dp, 8.dp)) else Spacer(Modifier.height(12.dp))
    Card(Modifier.fillMaxWidth(), content = content)
}

@Composable
internal fun Note(text: String) = Text(
    text, Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
    color = MiuixTheme.colorScheme.onSurfaceVariantSummary, style = MiuixTheme.textStyles.footnote1,
)

@Composable
internal fun PageButton(
    icon: Int, description: String, modifier: Modifier = Modifier, rotation: Float = 0f, enabled: Boolean = true, onClick: () -> Unit,
) = IconButton(onClick, modifier, enabled) {
    val color = MiuixTheme.colorScheme.onSurface
    Icon(painterResource(icon), description, Modifier.rotate(rotation), tint = if (enabled) color else color.copy(alpha = 0.25f))
}

/** A choice between the sides of a page. On a card, or its frame would have the colour of the page. */
@Composable
internal fun Tabs(titles: List<String>, selected: Int, onSelect: (Int) -> Unit) = TabRowWithContour(
    titles, selected, onSelect, Modifier.fillMaxWidth().padding(12.dp), minWidth = 48.dp, maxWidth = 600.dp,
)

/** Two buttons side by side, the second one being the usual choice. */
@Composable
internal fun Buttons(first: String, second: String, onFirst: () -> Unit, onSecond: () -> Unit, modifier: Modifier = Modifier, isEnabled: Boolean = true) =
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        TextButton(first, onFirst, Modifier.weight(1f))
        TextButton(second, onSecond, Modifier.weight(1f), enabled = isEnabled, colors = ButtonDefaults.textButtonColorsPrimary())
    }

/** A slider for a number of the design. Moves the preview at once, and the keyboard when the finger is lifted. */
@Composable
internal fun AmountRow(settings: SettingsState, amount: Amount, @StringRes title: Int, unit: String, @StringRes unset: Int? = null, enabled: Boolean = true) {
    val design = settings.design
    val range = amount.range.first.toFloat()..amount.range.last.toFloat()
    SliderPreference(
        design[amount].toFloat(),
        { settings.preview(settings.design.with(amount, it.roundToInt())) },
        title = stringResource(title),
        valueText = if (unset != null && !design.isSet(amount)) stringResource(unset) else "${design[amount]}$unit",
        enabled = enabled,
        valueRange = range,
        onValueChangeFinished = settings::keepPreview,
    )
}

/** Asks for a line of text. Only the finished text is stored, as every change builds the keyboard anew that is typing it. */
@Composable
internal fun TextDialog(title: String, summary: String?, text: String, onDismiss: () -> Unit, isValid: (String) -> Boolean = { true }, onText: (String) -> Unit) {
    var value by remember { mutableStateOf(TextFieldValue(text, TextRange(0, text.length))) }
    val focus = remember { FocusRequester() }
    OverlayDialog(true, title = title, summary = summary, onDismissRequest = onDismiss) {
        Column {
            TextField(value, { value = it }, Modifier.fillMaxWidth().focusRequester(focus).testTag("text"), singleLine = true)
            Spacer(Modifier.height(16.dp))
            Buttons(stringResource(R.string.cancel), stringResource(R.string.ok), onDismiss, { onText(value.text) }, isEnabled = isValid(value.text))
        }
        LaunchedEffect(Unit) { focus.requestFocus() }
    }
}

@Composable
internal fun ConfirmDialog(
    title: String, summary: String, onDismiss: () -> Unit, onConfirm: () -> Unit,
    no: String = stringResource(R.string.cancel), yes: String = stringResource(R.string.ok), onNo: () -> Unit = onDismiss,
    content: @Composable () -> Unit = {},
) =
    OverlayDialog(true, title = title, summary = summary, onDismissRequest = onDismiss) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            content()
            Buttons(no, yes, onNo, onConfirm)
        }
    }

/**
 * The keyboard itself, as the design makes it.
 * @param isDark which colours to show, or null for those in use now
 * @param board which page of keys to show
 * @param words candidates to show; without them the bar has room for the tools
 * @param share how much of the height of the screen it may take: a high keyboard is shown smaller then
 * @param spelling not for a page that picks a key: it may add one
 * @param onPick called with the position of the touched key. Without it the keys can be pressed, but type nothing.
 */
@Composable
internal fun KeyboardPreview(
    settings: SettingsState,
    modifier: Modifier = Modifier,
    design: Design = settings.design,
    isDark: Boolean? = null,
    board: Board = Board.LETTERS,
    words: List<String> = if (board.isPad) emptyList() else SAMPLE,
    picked: Int = -1,
    share: Float = 0.5f,
    spelling: Spelling = Spelling.FULL,
    onPick: ((Int) -> Unit)? = null,
) {
    val configuration = LocalConfiguration.current // its colours and sizes depend on it
    val highest = with(LocalDensity.current) { (configuration.screenHeightDp.dp * share).roundToPx() }
    Box(modifier.fillMaxWidth(), contentAlignment = Alignment.TopCenter) {
        AndroidView(
            ::PreviewFrame, Modifier.clip(RoundedCornerShape(16.dp)),
            update = {
                it.highest = highest
                it.show(settings.preferences, design, isDark, words, board, picked, spelling, settings.current.scheme, onPick, Configuration(configuration))
            },
        )
    }
}

private val SAMPLE = listOf("你好", "👋", "拟好", "你", "尼", "泥", "逆", "拟")

/** None of them can be opened in a picture of the keyboard. */
private object NoPanels : PanelListener {
    override fun onPick(picks: Picks, text: String) = Unit
    override fun onPaste(text: String) = Unit
    override fun onEdit(action: EditAction, selects: Boolean) = Unit
    override fun onAddPhrase() = Unit
}

private class PreviewFrame(context: Context) : FrameLayout(context) {
    private var shown: List<Any?>? = null

    /** In pixels. */
    var highest = Int.MAX_VALUE
        set(value) {
            if (field != value) requestLayout()
            field = value
        }

    fun show(
        preferences: Preferences, design: Design, isDark: Boolean?, words: List<String>, board: Board, picked: Int,
        spelling: Spelling, scheme: DoublePinyin, onPick: ((Int) -> Unit)?, configuration: Configuration,
    ) {
        val wanted = listOf(design, isDark, words, board, configuration)
        if (wanted != shown) {
            shown = wanted
            val look = if (isDark == null) Look(context, design) else Look(context, design, isDark)
            val input = InputView(
                context, look, preferences, onSelect = {}, onMore = { _, _ -> emptyList() }, isLearned = { false }, onForget = {},
                onDropSuggestions = {}, onBackspace = {}, onOneHanded = {}, NoPanels, onTool = {}, Feedback(context, preferences, design),
            )
            input.keyboard.chinese = !board.isPad
            input.keyboard.showPage(board)
            input.showCandidates(words)
            removeAllViews()
            addView(input, LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT)
        }
        val input = getChildAt(0) as InputView
        input.traditional = preferences.traditional
        val keyboard = input.keyboard
        keyboard.picked = picked
        keyboard.scheme = scheme
        keyboard.spelling = spelling
        keyboard.nineKeys = spelling.letterKeys.isNotEmpty()
        keyboard.signs = spelling.signBoard
        keyboard.onPick = onPick
    }

    /** Shrinks the keyboard here and not in Compose, which would pass on touches as if it had its full size. */
    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val keyboard = getChildAt(0) ?: return super.onMeasure(widthMeasureSpec, heightMeasureSpec)
        val width = MeasureSpec.getSize(widthMeasureSpec)
        keyboard.measure(MeasureSpec.makeMeasureSpec(width, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED))
        val scale = minOf(1f, highest.toFloat() / keyboard.measuredHeight.coerceAtLeast(1))
        keyboard.pivotX = 0f
        keyboard.pivotY = 0f
        keyboard.scaleX = scale
        keyboard.scaleY = scale
        setMeasuredDimension((width * scale).roundToInt(), (keyboard.measuredHeight * scale).roundToInt())
    }

    override fun onLayout(changed: Boolean, left: Int, top: Int, right: Int, bottom: Int) {
        getChildAt(0)?.run { layout(0, 0, measuredWidth, measuredHeight) }
    }

    /** The keys make room for the navigation bar, which is not below them here. */
    override fun dispatchApplyWindowInsets(insets: ViewInsets): ViewInsets = insets
}
