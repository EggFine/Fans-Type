package com.eggfine.fanstype.keyboard

import android.annotation.SuppressLint
import android.content.Context
import android.content.res.ColorStateList
import android.content.res.Configuration
import android.graphics.Insets
import android.inputmethodservice.InputMethodService
import android.provider.Settings
import android.util.Log
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowInsets
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.ImageButton
import android.widget.LinearLayout
import androidx.annotation.DrawableRes
import com.eggfine.fanstype.R
import com.eggfine.fanstype.design.Look
import com.eggfine.fanstype.engine.Pin
import com.eggfine.fanstype.settings.OneHanded
import com.eggfine.fanstype.settings.Page
import com.eggfine.fanstype.settings.Preferences

/** Everything the service shows: the candidate bar above the keys, and what covers both: the panel with all candidates, or the [Panels]. */
@SuppressLint("ViewConstructor") // Created in code by the service only
class InputView(
    context: Context,
    private val look: Look,
    private val preferences: Preferences,
    /** The user chose the candidate at this position. */
    onSelect: (Int) -> Unit,
    /** Asked for candidates beyond those shown: from which position on, and how many. */
    onMore: (Int, Int) -> List<String>,
    /** Whether the user can make the engine forget the candidate at this position, and the wish to do so. */
    private val isLearned: (Int) -> Boolean,
    private val onForget: (Int) -> Unit,
    /** The user would rather see the buttons than what could come next. */
    onDropSuggestions: () -> Unit,
    onBackspace: () -> Unit,
    /** The user moved the keys to the other side, or back to the full width. */
    onOneHanded: (OneHanded) -> Unit,
    onPanel: PanelListener,
    /** The user pressed one of the [com.eggfine.fanstype.design.Design.tools]. */
    onTool: (Key) -> Unit,
    private val feedback: Feedback,
    /** Where a finger that slides below the keys moves the cursor, like [KeyboardView.onSlide]. */
    onSlide: () -> ((Int) -> Unit)? = { null },
    /** The user wants to change more than there is room for here. */
    onPage: (Page) -> Unit = {},
    /** How the candidate at this position is fixed to the first place, or would be: null for what is no word. And the wish to change that. */
    private val pinAt: (Int) -> Pin? = { null },
    private val onPin: (Pin) -> Unit = {},
) : FrameLayout(context) {
    val keyboard = KeyboardView(context, look, feedback)

    /** Keeps the keys near one thumb. Only upright: sideways, a phone takes two hands. */
    var oneHanded = OneHanded.OFF
        set(value) {
            if (value == field) return
            field = value
            applyInsets()
        }

    /** Whether the keyboard is apart from the edges of the screen, on the card of a [KeyboardFrame]. Nothing is in its way there. */
    var floats = false
        set(value) {
            if (value == field) return
            field = value
            applyInsets()
        }

    /** Whether Chinese comes in traditional characters. */
    var traditional = false
        set(value) {
            field = value
            keyboard.traditional = value
            tools.traditional = value
        }

    internal val bar = CandidateBar(context, look, onSelect, ::askAbout, onMore, feedback)
    private val panel = CandidatePanel(context, look, onSelect, ::askAbout, onMore, onBackspace, onCollapse = ::showKeys, feedback)
    private val panels = lazy { Panels(context, look, preferences, onPanel, onBackspace, onCollapse = ::showKeys, feedback) }

    private val toolBox = lazy { ToolBox(context, look, preferences, onTool, onPage, onCollapse = ::showKeys, feedback) }

    /** What has covered the keys so far, and what does so now. */
    private val covers = arrayListOf<View>(panel)
    private var cover: View? = null
    private val askBar = AskBar(context, look, feedback) { covered ->
        val importance = if (covered) IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS else IMPORTANT_FOR_ACCESSIBILITY_AUTO
        for (view in listOf(barRow, panel)) view.importantForAccessibility = importance
    }
    private val tools = ToolBar(context, look, onTool, feedback)
    private val expand =
        panelButton(context, look, R.drawable.ic_expand, R.string.show_all_candidates, feedback) { showAllCandidates() }

    private val dropSuggestions =
        panelButton(context, look, R.drawable.ic_close, R.string.drop_suggestions, feedback) { onDropSuggestions() }

    /** Beside the keys while they are at one side. */
    private val strip = LinearLayout(context)
    private val otherSide = panelButton(context, look, R.drawable.ic_other_side, R.string.other_side, feedback) {
        onOneHanded(if (oneHanded == OneHanded.LEFT) OneHanded.RIGHT else OneHanded.LEFT)
    }
    private val bothHands =
        panelButton(context, look, R.drawable.ic_full_width, R.string.full_width, feedback) { onOneHanded(OneHanded.OFF) }
    private val footer = FooterBar(context, look, onSlide, onTool, feedback)
    private var systemInsets = Insets.NONE
    private var hasGestureLine = false
    private val cardPadding = resources.getDimensionPixelSize(R.dimen.float_padding) // its corners are round
    private var wasLaidOut = false
    private val isUpright = resources.configuration.orientation == Configuration.ORIENTATION_PORTRAIT
    private val stripWidth = if (isUpright) (resources.displayMetrics.widthPixels * STRIP_SHARE).toInt() else 0

    /** What lies below the keys: the footer, or only the system's own bar. */
    private var bottomInset = 0
    private val barRow = LinearLayout(context)
    private val main = LinearLayout(context)
    private var candidates = emptyList<String>()
    private var suggestions = emptyList<String>()

    init {
        val barHeight = look.barHeight
        background = KeyboardBackground(look)
        // The keys of a connected keyboard go to the app. Without this, Android can mark a part of the keyboard in grey as what they go to.
        descendantFocusability = FOCUS_BLOCK_DESCENDANTS
        barRow.addView(tools, LinearLayout.LayoutParams(0, barHeight, 1f))
        barRow.addView(bar, LinearLayout.LayoutParams(0, barHeight, 1f))
        barRow.addView(expand, barHeight, barHeight)
        barRow.addView(dropSuggestions, barHeight, barHeight)
        main.orientation = LinearLayout.VERTICAL
        main.clipChildren = false // what a held key offers is drawn above it, for the first row over the bar
        main.addView(barRow, LinearLayout.LayoutParams.MATCH_PARENT, barHeight)
        main.addView(keyboard, LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
        addView(main, LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT)
        addView(panel)
        panel.visibility = GONE
        addView(askBar, LayoutParams.MATCH_PARENT, barHeight)
        strip.orientation = LinearLayout.VERTICAL
        strip.gravity = Gravity.CENTER
        strip.isClickable = true // or the nearest key would take the touch
        strip.addView(otherSide, barHeight, barHeight)
        strip.addView(bothHands, barHeight, barHeight)
        addView(strip)
        addView(footer, LayoutParams(LayoutParams.MATCH_PARENT, 0, Gravity.BOTTOM))
        showCandidates(emptyList())
        // The window learns what is below the keys only after the first layout. If the keyboard grew then, while it is coming
        // up, Android 14 now and then would leave it where it was, with the last row behind the navigation bar.
        if (context is InputMethodService) {
            val screen = context.getSystemService(WindowManager::class.java).currentWindowMetrics.windowInsets
            // With gestures the system may keep more room below a keyboard than the screen says, or leave it to the footer
            val (last, hadLine) = if (isUpright) preferences.spaceBelow else 0 to false
            systemInsets = Insets.of(0, 0, 0, maxOf(screen.getInsetsIgnoringVisibility(IN_THE_WAY).bottom, last))
            hasGestureLine = hadLine || hasFreeGestureLine(context, WindowInsets.CONSUMED)
        }
        applyInsets()
    }

    /** @param message shown while there are no candidates */
    fun showMessage(message: String) {
        if (message.isNotEmpty()) suggestions = emptyList()
        bar.message = message
        if (candidates.isEmpty()) showBar() // or they would begin again with the first one
    }

    fun showCandidates(candidates: List<String>) {
        this.candidates = candidates
        if (candidates.isNotEmpty()) suggestions = emptyList()
        askBar.hide() // the positions have changed
        showBar()
        when {
            cover != panel -> Unit
            candidates.isEmpty() -> showKeys()
            else -> panel.show(candidates)
        }
    }

    /** In the row of the candidates while there are none, but Space does not choose one. */
    fun showSuggestions(suggestions: List<String>) {
        if (suggestions == this.suggestions) return
        this.suggestions = suggestions
        showBar()
    }

    /** The candidates, or else the suggestions, or else the message or the buttons. */
    private fun showBar() {
        val suggests = candidates.isEmpty() && suggestions.isNotEmpty()
        bar.show(if (suggests) suggestions else candidates, hasFirst = !suggests)
        val showsTools = candidates.isEmpty() && !suggests && bar.message.isEmpty() && tools.childCount > 0
        tools.visibility = if (showsTools) VISIBLE else GONE
        bar.visibility = if (showsTools) GONE else VISIBLE
        expand.visibility = if (candidates.isEmpty()) GONE else VISIBLE
        dropSuggestions.visibility = if (suggests) VISIBLE else GONE
    }

    /** What to do with a candidate that is held. Returns whether there is anything. */
    private fun askAbout(index: Int, word: String): Boolean {
        val pin = pinAt(index)
        val forget = if (isLearned(index)) fun() = onForget(index) else null
        when {
            pin != null -> askBar.offerToPin(pin, isPinned = pin in preferences.pins, { onPin(pin) }, forget)
            forget != null -> askBar.askToForget(word, forget)
            else -> return false
        }
        return true
    }

    /** Offers to undo that [count] characters were cleared, until the next candidates or [hideOffer]. */
    fun offerBack(count: Int, onAnswer: (Boolean) -> Unit) = askBar.offerBack(count, onAnswer)

    fun hideOffer() = askBar.hide()

    private fun showAllCandidates() {
        panel.show(candidates)
        coverKeys(panel)
    }

    fun showToolBox() {
        toolBox.value.show()
        coverKeys(toolBox.value)
    }

    fun show(panel: Panel) {
        panels.value.show(panel)
        coverKeys(panels.value)
    }

    /** The user has copied something, or deleted all of it in the settings, maybe while they are on screen. */
    fun clipsChanged() {
        if (panels.isInitialized() && cover == panels.value) panels.value.clipsChanged()
    }

    private fun coverKeys(view: View) {
        showKeys()
        if (view !in covers) {
            covers += view
            addView(view, indexOfChild(panel))
            applyInsets()
        }
        cover = view
        view.visibility = VISIBLE
        main.visibility = INVISIBLE // it keeps its size, which the cover takes
    }

    fun showKeys() {
        cover?.visibility = GONE
        cover = null
        main.visibility = VISIBLE
    }

    /** A cover takes the size of what is below. */
    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        measureChild(main, widthMeasureSpec, heightMeasureSpec)
        setMeasuredDimension(main.measuredWidth, main.measuredHeight)
        measureChild(askBar, widthMeasureSpec, heightMeasureSpec)
        for (view in covers) {
            view.measure(
                MeasureSpec.makeMeasureSpec(measuredWidth, MeasureSpec.EXACTLY),
                MeasureSpec.makeMeasureSpec(measuredHeight, MeasureSpec.EXACTLY),
            )
        }
        strip.measure(
            MeasureSpec.makeMeasureSpec(stripWidth, MeasureSpec.EXACTLY),
            MeasureSpec.makeMeasureSpec(measuredHeight - bottomInset, MeasureSpec.EXACTLY),
        )
        measureChild(footer, widthMeasureSpec, heightMeasureSpec)
    }

    override fun onLayout(changed: Boolean, left: Int, top: Int, right: Int, bottom: Int) {
        super.onLayout(changed, left, top, right, bottom)
        if (expand.visibility == VISIBLE) expand.logAsKey("EXPAND")
        if (dropSuggestions.visibility == VISIBLE) dropSuggestions.logAsKey("NO_SUGGESTIONS")
        if (strip.visibility == VISIBLE) bothHands.logAsKey("FULL_WIDTH")
        if (!wasLaidOut) {
            wasLaidOut = true
            post(::requestApplyInsets) // now they are right
        }
    }

    /**
     * The keyboard is drawn behind the navigation bar as well, so the keys have to stay above it, and beside a cutout in
     * landscape.
     */
    override fun onApplyWindowInsets(windowInsets: WindowInsets): WindowInsets {
        val before = systemInsets
        val insets = windowInsets.getInsets(IN_THE_WAY)
        if (wasLaidOut || insets.bottom >= before.bottom) {
            systemInsets = insets
            hasGestureLine = hasFreeGestureLine(context, windowInsets)
        } else {
            systemInsets = Insets.max(insets, before) // a window without a height has nothing in the way
        }
        if (wasLaidOut && isUpright && isShown && (context as? InputMethodService)?.isInputViewShown == true) {
            val space = insets.bottom to hasGestureLine
            if (space != preferences.spaceBelow) preferences.spaceBelow = space
        }
        applyInsets()
        // Android 14 says so only after it has decided how high the window is, and keeps to that until something else changes
        if (systemInsets != before) post(keyboard::requestLayout)
        return windowInsets
    }

    /** The window may have handed out its insets before this view was created, for example after a rotation. */
    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        requestApplyInsets()
    }

    @SuppressLint("RtlHardcoded") // the left hand is on the left in every language
    private fun applyInsets() {
        val side = if (isUpright && !floats) oneHanded else OneHanded.OFF
        val systemInsets = if (floats) Insets.of(cardPadding, 0, cardPadding, 0) else systemInsets
        val left = systemInsets.left + if (side == OneHanded.RIGHT) stripWidth else 0
        val right = systemInsets.right + if (side == OneHanded.LEFT) stripWidth else 0
        val showsFooter = hasGestureLine && isUpright && !floats && look.design.footer.isOn
        bottomInset = if (showsFooter) FooterBar.heightFor(context, systemInsets.bottom) else systemInsets.bottom
        footer.visibility = if (showsFooter) VISIBLE else GONE
        footer.layoutParams = LayoutParams(LayoutParams.MATCH_PARENT, bottomInset, Gravity.BOTTOM)
        keyboard.hidesGlobe = showsFooter && footer.switchesKeyboard
        barRow.setPadding(left, 0, right, 0)
        for (view in covers) view.setPadding(left, 0, right, bottomInset + look.bottom)
        askBar.setPadding(left, 0, right, 0)
        keyboard.insets = Insets.of(left, 0, right, bottomInset)
        strip.visibility = if (side == OneHanded.OFF) GONE else VISIBLE
        val gravity = if (side == OneHanded.RIGHT) Gravity.LEFT else Gravity.RIGHT
        strip.layoutParams = LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT, gravity)
        otherSide.rotation = if (side == OneHanded.RIGHT) 0f else 180f
    }

    private companion object {
        /** The part of the width that the keys leave free for one hand. */
        const val STRIP_SHARE = 0.18f

        val IN_THE_WAY = WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout()
    }
}

/**
 * Whether there is nothing but the gesture line below the keys. With buttons to navigate the bar is higher, and some
 * phones have the system's own buttons for the keyboard beside the line, which Android reports as a caption bar.
 */
private fun hasFreeGestureLine(context: Context, insets: WindowInsets): Boolean {
    if (insets.getInsets(WindowInsets.Type.captionBar()).bottom > 0 || hasButtonsOfHyperOs()) return false
    val line = insets.getInsets(WindowInsets.Type.navigationBars()).bottom
    return usesGesturesOnHyperOs(context) || line > 0 && line <= HIGHEST_LINE * context.resources.displayMetrics.density
}

/** HyperOS has such buttons itself, but only for the few keyboards made for it, unless someone has changed the system. */
@SuppressLint("PrivateApi")
private fun hasButtonsOfHyperOs() = runCatching {
    Class.forName("android.inputmethodservice.InputMethodServiceInjector").getMethod("isCanShowMiuiBottom").invoke(null) == true
}.getOrDefault(false)

/** HyperOS says so itself, also where the user has hidden the line. */
private fun usesGesturesOnHyperOs(context: Context) = runCatching { Settings.Global.getInt(context.contentResolver, "force_fsg_nav_bar", 0) != 0 }.getOrDefault(false)

/** In dp. The bar with buttons has 48. */
private const val HIGHEST_LINE = 36

internal fun panelButton(
    context: Context, look: Look, icon: Int, description: Int, feedback: Feedback, action: KeyAction = KeyAction.TEXT, onClick: () -> Unit,
) = ImageButton(context).apply {
    setImageResource(icon)
    imageTintList = ColorStateList.valueOf(look.text)
    contentDescription = context.getString(description)
    background = context.selectableBackground()
    setOnClickListener {
        feedback.press(it, action)
        onClick()
    }
}

/** At the right of what covers the keys: back to them, and Backspace. */
internal fun sideButtons(
    context: Context, look: Look, feedback: Feedback, onBackspace: () -> Unit, onCollapse: () -> Unit, @DrawableRes picture: Int = R.drawable.ic_close,
) = LinearLayout(context).apply {
    orientation = LinearLayout.VERTICAL
    val collapse = panelButton(context, look, picture, R.string.hide_all_candidates, feedback, onClick = onCollapse)
    addView(collapse, look.barHeight, look.barHeight)
    val backspace = panelButton(context, look, R.drawable.ic_backspace, R.string.backspace, feedback) {}
    backspace.actsWhileHeld({ feedback.press(it, KeyAction.BACKSPACE) }, onBackspace)
    addView(backspace, look.barHeight, look.barHeight)
    addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ -> if (isShown) logAsKey("KEYS", y = look.barHeight / 2) }
}

/** Acts at once, and again and again for as long as it is held, like Backspace on the keys. A screen reader makes it act once. */
@SuppressLint("ClickableViewAccessibility") // the listener for clicks does the same
internal fun View.actsWhileHeld(onPress: (View) -> Unit, action: () -> Unit) {
    val again = object : Runnable {
        override fun run() {
            if (!isPressed || !isShown) return
            action()
            postDelayed(this, KeyboardView.REPEAT_INTERVAL_MS)
        }
    }
    setOnClickListener {
        onPress(it)
        action()
    }
    setOnTouchListener { _, event ->
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                isPressed = true
                onPress(this)
                action()
                postDelayed(again, KeyboardView.REPEAT_DELAY_MS)
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                isPressed = false
                removeCallbacks(again)
            }
        }
        true
    }
}

internal fun Context.selectableBackground() =
    obtainStyledAttributes(intArrayOf(android.R.attr.selectableItemBackground)).run { getDrawable(0).also { recycle() } }

/**
 * Tells tools/smoke-test.sh where to tap. Positions only, never what is typed. Turned on by
 * `setprop log.tag.FansType DEBUG`.
 */
internal fun View.logAsKey(name: String, x: Int = width / 2, y: Int = height / 2) {
    if (context !is InputMethodService || !Log.isLoggable(KeyboardView.TAG, Log.DEBUG)) return // not the pictures in the settings
    val origin = IntArray(2).also(::getLocationOnScreen)
    val scale = generateSequence<View>(this) { it.parent as? View }.fold(1f) { scale, view -> scale * view.scaleX } // a floating keyboard is smaller
    Log.d(KeyboardView.TAG, "key $name ${origin[0] + (x * scale).toInt()} ${origin[1] + (y * scale).toInt()}")
}
