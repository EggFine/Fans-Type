package com.eggfine.fanstype.keyboard

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.drawable.GradientDrawable
import android.view.View
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import com.eggfine.fanstype.R
import com.eggfine.fanstype.design.Look
import com.eggfine.fanstype.settings.Preferences
import kotlin.math.roundToInt

/** What can take the place of the bar and the keys, in the order of the tabs that lead from one to the other. */
enum class Panel(@param:StringRes val title: Int, @param:DrawableRes val picture: Int) {
    EMOJI(R.string.key_emoji, R.drawable.ic_emoji),
    KAOMOJI(R.string.kaomoji, R.drawable.ic_kaomoji),
    SIGNS(R.string.key_signs, R.drawable.ic_signs),
    CLIPS(R.string.key_clipboard, R.drawable.ic_clipboard),
    PHRASES(R.string.key_phrases, R.drawable.ic_phrases),
    EDITING(R.string.key_editing, R.drawable.ic_editing),
}

/** What the user does on the [Panels]. */
interface PanelListener {
    fun onPick(picks: Picks, text: String)

    /** The user wants to paste this text, copied before or a phrase of their own. */
    fun onPaste(text: String)
    fun onEdit(action: EditAction, selects: Boolean)
    fun onAddPhrase()
}

/** Everything but the candidates that covers the bar and the keys: one panel at a time, below the tabs for all of them. */
@SuppressLint("ViewConstructor") // Created in code by InputView only
class Panels(
    context: Context,
    private val look: Look,
    private val preferences: Preferences,
    private val listener: PanelListener,
    onBackspace: () -> Unit,
    onCollapse: () -> Unit,
    private val feedback: Feedback,
) : LinearLayout(context) {
    private val tabs = LinearLayout(context)
    private val tabRow = HorizontalScrollView(context)
    private val content = FrameLayout(context)
    private val views = HashMap<Panel, View>()
    private var shown: Panel? = null

    init {
        for (panel in Panel.entries) {
            val tab = panelButton(context, look, panel.picture, panel.title, feedback) { show(panel) }
            tab.isHapticFeedbackEnabled = false // left to Feedback
            tabs.addView(tab, LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.MATCH_PARENT, 1f))
        }
        tabRow.isHorizontalScrollBarEnabled = false
        tabRow.isFillViewport = true
        tabRow.addView(tabs, LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.MATCH_PARENT))
        val column = LinearLayout(context)
        column.orientation = VERTICAL
        column.addView(tabRow, LayoutParams.MATCH_PARENT, look.barHeight)
        column.addView(content, LayoutParams(LayoutParams.MATCH_PARENT, 0, 1f))
        addView(column, LayoutParams(0, LayoutParams.MATCH_PARENT, 1f))
        addView(sideButtons(context, look, feedback, onBackspace, onCollapse), look.barHeight, LayoutParams.MATCH_PARENT)
    }

    override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
        super.onLayout(changed, l, t, r, b)
        for (panel in Panel.entries) tabs.getChildAt(panel.ordinal).logAsKey("PAGE $panel")
    }

    fun show(panel: Panel) {
        val view = views.getOrPut(panel) { create(panel).also(content::addView) }
        shown?.let { views.getValue(it).visibility = GONE }
        shown = panel
        view.visibility = VISIBLE
        tabs.select(panel.ordinal, look)
        tabRow.reveal(tabs.getChildAt(panel.ordinal))
        when (view) {
            is PickPanel -> view.show()
            is ClipPanel -> view.open()
            is PhrasePanel -> view.open()
            is EditPanel -> view.show()
        }
    }

    /** The user has copied something, or deleted all of it in the settings, maybe while they are on screen. */
    fun clipsChanged() {
        if (shown == Panel.CLIPS) (views.getValue(Panel.CLIPS) as ClipPanel).show()
    }

    private fun create(panel: Panel): View = when (panel) {
        Panel.EMOJI -> picksOf(Picks.EMOJI) { preferences.recentEmoji }
        Panel.KAOMOJI -> picksOf(Picks.KAOMOJI) { preferences.recentKaomoji }
        Panel.SIGNS -> picksOf(Picks.SIGNS) { preferences.recentSigns }
        Panel.CLIPS -> ClipPanel(context, look, preferences, listener::onPaste, feedback)
        Panel.PHRASES -> PhrasePanel(context, look, preferences, listener::onPaste, listener::onAddPhrase, feedback)
        Panel.EDITING -> EditPanel(context, look, listener::onEdit, feedback)
    }

    private fun picksOf(picks: Picks, recent: () -> List<String>) =
        PickPanel(context, look, picks, recent, { listener.onPick(picks, it) }, feedback)
}

/** What a button on a panel looks like: a key, without the space around it. */
internal fun Look.keyShape(color: Int = key) = GradientDrawable().apply {
    cornerRadius = radius
    setColor(color)
    if (outlineWidth > 0) setStroke(outlineWidth.roundToInt(), outline)
}
