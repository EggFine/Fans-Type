package com.eggfine.fanstype.ime

import android.app.KeyguardManager
import android.content.ClipboardManager
import android.content.Intent
import android.graphics.Color
import android.inputmethodservice.InputMethodService
import android.os.Build
import android.os.SystemClock
import android.text.InputType
import android.text.TextUtils
import android.util.Log
import android.view.KeyEvent
import android.view.View
import android.view.WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputConnection
import android.view.inputmethod.InputMethodManager
import com.eggfine.fanstype.R
import com.eggfine.fanstype.design.Look
import com.eggfine.fanstype.engine.DirectEngine
import com.eggfine.fanstype.engine.EngineKey
import com.eggfine.fanstype.engine.NextWords
import com.eggfine.fanstype.engine.Pin
import com.eggfine.fanstype.engine.RimeEngine
import com.eggfine.fanstype.engine.Spelling
import com.eggfine.fanstype.keyboard.EditAction
import com.eggfine.fanstype.keyboard.Feedback
import com.eggfine.fanstype.keyboard.HardwareBar
import com.eggfine.fanstype.keyboard.InputView
import com.eggfine.fanstype.keyboard.Key
import com.eggfine.fanstype.keyboard.KeyAction
import com.eggfine.fanstype.keyboard.KeyboardFrame
import com.eggfine.fanstype.keyboard.KeyboardView
import com.eggfine.fanstype.keyboard.Panel
import com.eggfine.fanstype.keyboard.PanelListener
import com.eggfine.fanstype.keyboard.Picks
import com.eggfine.fanstype.keyboard.canSplit
import com.eggfine.fanstype.keyboard.isPair
import com.eggfine.fanstype.keyboard.signBoard
import com.eggfine.fanstype.settings.Clip
import com.eggfine.fanstype.settings.Form
import com.eggfine.fanstype.settings.OneHanded
import com.eggfine.fanstype.settings.Page
import com.eggfine.fanstype.settings.Preferences
import com.eggfine.fanstype.settings.Setting
import com.eggfine.fanstype.settings.SettingsActivity
import com.eggfine.fanstype.settings.adding
import com.eggfine.fanstype.settings.fresh
import com.eggfine.fanstype.settings.toggling
import java.util.concurrent.Executors
import kotlin.math.abs

class FansTypeService : InputMethodService(), Editor, PanelListener {
    private val controller = InputController(DirectEngine, this)
    private var inputView: InputView? = null

    /** Where [inputView] is, unless the [hardwareBar] takes its place. */
    private var frame: KeyboardFrame? = null
    private var look: Look? = null
    private lateinit var preferences: Preferences
    private val counter = TypingCounter()
    private val engineStarter = Executors.newSingleThreadExecutor()

    private val clipboard by lazy { getSystemService(ClipboardManager::class.java) }
    private val onCopy = ClipboardManager.OnPrimaryClipChangedListener(::keepClip)

    /** Counts the starts of the engine: only the last one may be used, as it closes those before it. */
    private var engineStarts = 0
    private var stopObserving = {}

    /** Offered above the keys until the user has done something with it. */
    private var justCopied: Clip? = null

    @Volatile private var nextWords: NextWords? = null
    @Volatile private var english: English? = null

    /** Null until the user wants to slide over the letters of a word. */
    @Volatile private var glide: Glide? = null

    /** Why there is no Chinese yet, or null when the engine runs. */
    private var engineMessage: Int? = R.string.engine_starting

    /** The kind of field the keyboard was last set up for; null for a new keyboard. */
    private var shownInputType: Int? = null

    /** Where the app says the cursor is; negative when it does not. */
    private var selectionStart = -1
    private var selectionEnd = -1

    /** Since Backspace went down, unless a word was being composed then or the field keeps its text secret. */
    private var clearing: Clearing? = null
    private var wasComposing = false

    /** What a keyboard that is connected to the phone leaves to the screen, while it [isSlim]. It takes the place of [inputView]. */
    private var hardwareBar: HardwareBar? = null
    private val hardwareKeys = HardwareKeys()

    /** The user wants the keys on the screen in spite of that, until they hide them. */
    private var wantsKeys = false
    private var candidates = emptyList<String>()

    /** How many characters in front of the cursor are still being composed. */
    private var composed = 0

    private val goBackToBar = Runnable { showMode() }

    /** What the user has just cleared and can bring back, until they go on with something else. */
    private var cleared: String? = null
    private var clearedAt = 0L

    /** The same when Backspace went down once more: what goes now was in front of it. */
    private var clearedBefore: String? = null

    override fun onCreate() {
        super.onCreate()
        preferences = Preferences(this)
        stopObserving = preferences.observe { setting ->
            when (setting) {
                Setting.ENGINE -> startEngine()
                Setting.DESIGN -> redesign()
                Setting.OTHER -> {
                    showTraditional()
                    controller.pins = preferences.pins
                    changeSuggester()
                    if (preferences.glides && glide == null) engineStarter.execute(::prepareGlide)
                    showSpaces(currentInputEditorInfo)
                    inputView?.oneHanded = preferences.oneHanded
                    frame?.form = preferences.form
                    showNavigationBar()
                    inputView?.clipsChanged()
                    inputView?.keyboard?.keepEdges()
                }
            }
        }
        clipboard.addPrimaryClipChangedListener(onCopy)
        showTraditional()
        controller.pins = preferences.pins
        showSpaces(currentInputEditorInfo)
        startEngine()
    }

    /** Also when the engine runs already: it takes the [Preferences.engineChoices] only at its start. */
    private fun startEngine() {
        controller.engine = DirectEngine
        engineMessage = R.string.engine_starting
        showMode()
        val start = ++engineStarts
        val letterKeys = preferences.spelling.letterKeys
        if (controller.english?.keys != letterKeys) controller.english = null
        engineStarter.execute {
            val engine = runCatching { RimeEngine.open(applicationContext, preferences.traditional) { preferences.engineChoices } }
                .onFailure { Log.e(KeyboardView.TAG, "The engine does not start", it) }
                .getOrNull()
            // Read once. The suggestions can do without, and offer dates and sums
            nextWords = nextWords ?: runCatching { NextWords.load(applicationContext) }.getOrNull()
            english = english ?: runCatching { English.load(applicationContext) }.getOrNull()
            mainExecutor.execute {
                if (start != engineStarts) return@execute
                changeSuggester(isLoaded = true)
                engine?.let { controller.engine = it }
                engineMessage = if (engine == null) R.string.engine_failed else null
                showMode()
            }
            // Chinese does not wait for these
            if (letterKeys.isNotEmpty() && controller.english == null) {
                val words = english?.onKeys(letterKeys)
                mainExecutor.execute { if (start == engineStarts) controller.english = words }
            }
            if (preferences.glides) prepareGlide()
        }
    }

    /** Not for the main thread. */
    private fun prepareGlide() {
        glide = glide ?: english?.forGlide()
        mainExecutor.execute { inputView?.keyboard?.keepEdges() }
    }

    /** @param isLoaded whether there are more words to suggest than before */
    private fun changeSuggester(isLoaded: Boolean = false) {
        if (isLoaded || preferences.suggests != (controller.suggester != null)) controller.suggester = if (preferences.suggests) Suggester(nextWords, english) else null
    }

    override fun onDestroy() {
        clipboard.removePrimaryClipChangedListener(onCopy)
        stopObserving()
        engineStarts++
        engineStarter.shutdownNow()
        super.onDestroy()
        controller.engine = DirectEngine
    }

    override fun onCreateInputView(): View {
        shownInputType = null
        val design = preferences.design
        val look = Look(this, design)
        val view = InputView(
            this,
            look,
            preferences,
            onSelect = ::select,
            onMore = controller::moreCandidates,
            isLearned = controller::isLearned,
            onForget = ::forget,
            onDropSuggestions = {
                justCopied = null
                controller.dropSuggestions()
            },
            onBackspace = { controller.onKey(EngineKey.Backspace) },
            onOneHanded = { preferences.oneHanded = it },
            onPanel = this,
            onTool = { onKey(it, it.label) },
            feedback = Feedback(this, preferences, design),
            onSlide = ::slideCursor,
            onPage = ::openSettings,
            pinAt = controller::pinAt,
            onPin = ::pin,
        )
        view.oneHanded = preferences.oneHanded
        view.traditional = preferences.traditional
        view.keyboard.onKey = ::onKey
        view.keyboard.onSymbol = ::typeSymbol
        view.keyboard.onSlide = ::slideCursor
        view.keyboard.onGlide = {
            glide?.takeIf { preferences.glides && !controller.chinese && !controller.bypassEngine && takesWords(currentInputEditorInfo?.inputType ?: 0) }
        }
        view.keyboard.onWords = ::typeWord
        view.keyboard.onReading = controller::pickReading
        view.keyboard.onBackspaceDown = ::prepareToClear
        view.keyboard.onClear = ::clearText
        inputView = view
        hardwareBar = if (isSlim()) createBar(look) else null
        frame = if (hardwareBar == null) KeyboardFrame(this, look, preferences, view, Feedback(this, preferences, design)) else null
        frame?.form = preferences.form
        this.look = look
        blendNavigationBar()
        showMode()
        if (candidates.isNotEmpty()) showCandidates(candidates) // typed before there was a view for them
        return hardwareBar ?: frame!!
    }

    /** A floating keyboard covers nothing: the app keeps its size, and the touches beside the card. */
    override fun onComputeInsets(outInsets: Insets) {
        super.onComputeInsets(outInsets)
        val card = frame?.takeIf { it.isShown }?.cardInWindow() ?: return
        outInsets.contentTopInsets = window.window!!.decorView.height
        outInsets.visibleTopInsets = outInsets.contentTopInsets
        outInsets.touchableInsets = Insets.TOUCHABLE_INSETS_REGION
        outInsets.touchableRegion.set(card)
    }

    private fun createBar(look: Look) = HardwareBar(
        this,
        look,
        preferences,
        onSelect = ::select,
        onHold = { index, word ->
            val pin = controller.pinAt(index)
            askAbout(word, pin, isPinned = pin in preferences.pins, ::pin, if (controller.isLearned(index)) fun() = forget(index) else null)
        },
        onMore = controller::moreCandidates,
        onSwitchLanguage = ::switchLanguage,
        onKeys = {
            wantsKeys = true
            redesign()
        },
        feedback = Feedback(this, preferences, look.design),
    )

    /** Whether a keyboard is connected and the system is not to show another one beside it. Asked each time, as it may come and go. */
    private fun isSlim() = !super.onEvaluateInputViewShown() && !wantsKeys

    /** There is always something to show: if not the keys, then the bar with the candidates. */
    override fun onEvaluateInputViewShown(): Boolean {
        super.onEvaluateInputViewShown()
        return true
    }

    override fun onShowInputRequested(flags: Int, configChange: Boolean) =
        super.onShowInputRequested(flags, configChange) || isSlim() || wantsKeys

    override fun onWindowHidden() {
        super.onWindowHidden()
        wantsKeys = false
    }

    private fun select(index: Int) {
        val isCopied = justCopied != null && !controller.composing
        justCopied = null // it is either this, or not wanted
        if (isCopied) uncounted { controller.selectCandidate(index) } else controller.selectCandidate(index)
    }

    /** It would cover the candidate that the keys mark. */
    private fun hideQuestion() {
        hardwareBar?.hideQuestion() ?: inputView?.hideOffer()
    }

    private fun pin(pin: Pin) {
        preferences.pins = preferences.pins.toggling(pin)
    }

    /** A word that stayed first would not look forgotten. */
    private fun forget(index: Int) {
        val pin = controller.pinAt(index)?.takeIf { it in controller.pins }
        controller.forgetCandidate(index)
        if (pin != null) preferences.pins -= pin
    }

    /**
     * The keyboard reaches behind the navigation bar, as it always does from Android 15 on. Before, the system would keep
     * that space to itself without telling [InputView], which could not put its own buttons there.
     * By default there is also a grey veil over the bar, or a colour of its own.
     */
    private fun blendNavigationBar() {
        val window = window.window ?: return
        window.setDecorFitsSystemWindows(false)
        window.isNavigationBarContrastEnforced = false
        @Suppress("DEPRECATION") // from Android 15 on it is always transparent
        window.navigationBarColor = Color.TRANSPARENT
        showNavigationBar()
    }

    /** Its buttons are seen on the keyboard, or on the app while the keyboard floats. Most apps are dark when the system is. */
    private fun showNavigationBar() {
        val look = look ?: return
        val isLight = if (frame?.form == Form.FLOATING) !resources.configuration.isNightModeActive else look.isBackgroundLight
        window.window?.insetsController?.setSystemBarsAppearance(if (isLight) APPEARANCE_LIGHT_NAVIGATION_BARS else 0, APPEARANCE_LIGHT_NAVIGATION_BARS)
    }

    /** The keyboard may be open while the user changes it, as the settings have a field to try it. */
    private fun redesign() {
        if (inputView == null) return
        dropCleared()
        controller.finish()
        setInputView(onCreateInputView())
        if (isInputViewShown) currentInputEditorInfo?.let { onStartInputView(it, false) }
    }

    /** Never in an address, which would no longer be one. */
    private fun showSpaces(field: EditorInfo?) {
        controller.spacesOut = preferences.spacesOut && !(field != null && isWebAddress(field.inputType))
    }

    private fun showTraditional() {
        controller.traditional = preferences.traditional
        inputView?.traditional = preferences.traditional
    }

    private fun showMode() {
        val message = engineMessage
        inputView?.keyboard?.scheme = preferences.scheme
        inputView?.keyboard?.spelling = preferences.spelling
        // Also before the engine is there, or the keys would change under the first finger. Without it at all, letters are needed.
        inputView?.keyboard?.nineKeys = preferences.spelling.letterKeys.isNotEmpty() && controller.usesEngine && message != R.string.engine_failed
        inputView?.keyboard?.signs = preferences.spelling.signBoard?.takeIf { controller.usesEngine && message != R.string.engine_failed }
        inputView?.keyboard?.chinese = controller.usesEngine && message == null
        showMessage(if (controller.usesEngine && message != null) getString(message) else "")
        hardwareBar?.bar?.numbered = preferences.spelling.choosesByDigit
        hardwareBar?.showLanguage(controller.usesEngine, takesChinese = !controller.bypassEngine)
        inputView?.keyboard?.keepEdges()
    }

    /** For a moment, in the place of the buttons or the hint. */
    private fun tell(message: Int) {
        (hardwareBar ?: inputView)?.run {
            removeCallbacks(goBackToBar)
            postDelayed(goBackToBar, MESSAGE_FOR)
        }
        showMessage(getString(message))
    }

    private fun showMessage(text: String) {
        inputView?.showMessage(text)
        hardwareBar?.showMessage(text)
    }

    override fun onStartInput(attribute: EditorInfo, restarting: Boolean) {
        super.onStartInput(attribute, restarting)
        if (!restarting) counter.endWord() // some apps do that after every key
        selectionStart = attribute.initialSelStart
        selectionEnd = attribute.initialSelEnd
        showSpaces(attribute)
        controller.start(
            bypassEngine = !takesChinese(attribute.inputType),
            isPrivate = isPassword(attribute.inputType) || attribute.imeOptions and EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING != 0,
        )
        showMode()
    }

    override fun onStartInputView(info: EditorInfo, restarting: Boolean) {
        super.onStartInputView(info, restarting)
        if (inputView != null && isSlim() != (hardwareBar != null)) setInputView(onCreateInputView())
        inputView?.keyboard?.enterLabel = enterLabel(info.imeOptions)?.let(::getString)
        // Some apps restart the input while the user is typing: keep Shift, the symbols and the pressed keys then.
        // The text may be another, though: some empty the field that way after sending a message.
        if (restarting && info.inputType == shownInputType) {
            inputView?.keyboard?.suggestShift(false) // what the user made of the last suggestion belongs to the old text
            offerCopied()
            // The app may do so because the field is empty now. Later on it may be another field.
            if (cleared != null && selectionEnd <= 0 && SystemClock.uptimeMillis() - clearedAt < RESTARTS_WITHIN) offerBack() else dropCleared()
            return suggestShift()
        }
        dropCleared()
        shownInputType = info.inputType
        inputView?.showKeys()
        inputView?.keyboard?.reset(padFor(info.inputType))
        suggestShift()
        offerCopied()
    }

    /** A capital where the field asks for one, but only in English: Pinyin has none. */
    private fun suggestShift() {
        val inputType = currentInputEditorInfo?.inputType ?: return
        val on = !controller.usesEngine && wantsCapitals(inputType) && currentInputConnection?.getCursorCapsMode(inputType).let { it != null && it != 0 }
        inputView?.keyboard?.suggestShift(on)
    }

    private fun slideCursor(): ((Int) -> Unit)? {
        if (controller.composing) return null
        val connection = currentInputConnection ?: return null
        val (start, end) = selectionIn(connection) ?: return null
        controller.dropSuggestions() // they are for the old place
        return CursorSlide(connection, minOf(start, end), maxOf(start, end))::move
    }

    /** Where the user began to select, and where the selection went from there: maybe to the left. Null when the app does not say. */
    private fun selectionIn(connection: InputConnection): Pair<Int, Int>? {
        var start = selectionStart
        var end = selectionEnd
        // What was reported may be older than the last key, so ask where that is possible
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            connection.getSurroundingText(1, 1, 0)?.takeIf { it.offset >= 0 }?.let {
                val isBackwards = selectionStart > selectionEnd // here the lower one always comes first
                start = it.offset + if (isBackwards) it.selectionEnd else it.selectionStart
                end = it.offset + if (isBackwards) it.selectionStart else it.selectionEnd
            }
        }
        return if (start < 0 || end < 0) null else start to end
    }

    /** The field stays connected while the keyboard is hidden, but the system ends the composing text. */
    override fun onFinishInputView(finishingInput: Boolean) {
        dropCleared()
        clearing = null
        clearedBefore = null
        controller.finish()
        inputView?.showKeys()
        dropOldClips()
        counter.take().let { if (it.isNotEmpty()) preferences.typed = preferences.typed.adding(it) }
        super.onFinishInputView(finishingInput)
    }

    override fun onFinishInput() {
        super.onFinishInput()
        controller.start(bypassEngine = false) // nothing private is left
    }

    /** Moving the cursor while composing ends the word: the letters stay where they are. */
    override fun onUpdateSelection(
        oldSelStart: Int, oldSelEnd: Int, newSelStart: Int, newSelEnd: Int, candidatesStart: Int, candidatesEnd: Int,
    ) {
        super.onUpdateSelection(oldSelStart, oldSelEnd, newSelStart, newSelEnd, candidatesStart, candidatesEnd)
        selectionStart = newSelStart
        selectionEnd = newSelEnd
        if (oldSelStart == 0 && newSelStart > 0) dropCleared() // it would come back in another place
        suggestShift()
        if (!controller.composing) {
            if (newSelEnd == 0 && oldSelEnd > 0) { // some apps empty the field after sending a message
                controller.dropSuggestions()
                offerCopied() // it may have been cut out of there
            }
            return
        }
        val moved = candidatesEnd >= 0 && (newSelStart != candidatesEnd || newSelEnd != candidatesEnd)
        // Without composing text this may be a late report about the previous word, unless the app has emptied the field
        val emptied = candidatesEnd < 0 && newSelEnd == 0 && currentInputConnection?.getTextBeforeCursor(1, 0)?.isEmpty() == true
        // The app has ended the word itself, and the next key would take the place of what the user has selected since
        val selected = candidatesEnd < 0 && newSelStart != newSelEnd && !currentInputConnection?.getSelectedText(0).isNullOrEmpty()
        when {
            moved -> leaveWord(candidatesStart, candidatesEnd)
            emptied -> controller.finish()
            selected -> controller.finish(isThere = false)
        }
    }

    /** What is taken away with the word, such as strokes, takes the cursor along. It goes back to where the user has put it. */
    private fun leaveWord(start: Int, end: Int) {
        if (controller.engine.composesText) return controller.finish()
        val connection = currentInputConnection
        val (from, to) = listOf(selectionStart, selectionEnd).map { it - (it.coerceIn(start, end) - start) }
        connection?.beginBatchEdit()
        controller.finish()
        connection?.setSelection(from, to)
        connection?.endBatchEdit()
    }

    /** The full-screen editor in landscape hides the app the user is typing into. */
    override fun onEvaluateFullscreenMode() = false

    private fun onKey(key: Key, text: String) {
        inputView?.bar?.numbered = false
        if (key.action.typesLabel) justCopied = null
        // Backspace once too often changes nothing
        val staysCleared = cleared != null && key.action == KeyAction.BACKSPACE && currentInputConnection?.getTextBeforeCursor(1, 0)?.isEmpty() == true
        if (!staysCleared) dropCleared()
        when (key.action) {
            KeyAction.TEXT -> controller.onKey(EngineKey.Character(text))
            KeyAction.SPACE -> controller.onKey(EngineKey.Space)
            KeyAction.BACKSPACE -> controller.onKey(EngineKey.Backspace)
            KeyAction.ENTER -> controller.onKey(EngineKey.Enter)
            KeyAction.SWITCH_IME -> getSystemService(InputMethodManager::class.java).showInputMethodPicker()
            KeyAction.SWITCH_LANGUAGE -> switchLanguage()
            KeyAction.NINE -> controller.onKey(EngineKey.Letters(text))
            KeyAction.READING -> controller.onKey(EngineKey.Character(text)) // there was no reading in its place
            KeyAction.SEPARATOR -> controller.onKey(if (controller.composing) EngineKey.Separator else EngineKey.Character(text))
            KeyAction.CLEAR -> controller.clear()
            KeyAction.SHIFT, KeyAction.SYMBOLS, KeyAction.LETTERS, KeyAction.DIGITS -> Unit // KeyboardView's own business
            KeyAction.LEFT -> moveCursor(-1)
            KeyAction.RIGHT -> moveCursor(1)
            KeyAction.SELECT_ALL -> edit(android.R.id.selectAll)
            KeyAction.COPY -> edit(android.R.id.copy)
            KeyAction.CUT -> edit(android.R.id.cut)
            KeyAction.PASTE -> edit(android.R.id.paste)
            KeyAction.UNDO -> edit(android.R.id.undo)
            KeyAction.HIDE -> requestHideSelf(0)
            KeyAction.EMOJI -> showPanel(Panel.EMOJI)
            KeyAction.CLIPBOARD -> showPanel(Panel.CLIPS)
            KeyAction.SIGNS -> showPanel(Panel.SIGNS)
            KeyAction.EDITING -> showPanel(Panel.EDITING)
            KeyAction.PHRASES -> showPanel(Panel.PHRASES)
            KeyAction.VOICE -> switchToVoice()
            KeyAction.MORE -> showToolBox()
            KeyAction.TRADITIONAL -> preferences.traditional = !preferences.traditional
            KeyAction.ONE_HANDED ->
                preferences.oneHanded = if (preferences.oneHanded == OneHanded.OFF) OneHanded.RIGHT else OneHanded.OFF
            KeyAction.FLOATING -> preferences.form = if (preferences.form == Form.FLOATING) Form.DOCKED else Form.FLOATING
            KeyAction.SPLIT ->
                if (canSplit(this)) preferences.form = if (preferences.form == Form.SPLIT) Form.DOCKED else Form.SPLIT
                else tell(R.string.too_narrow_to_split)
            KeyAction.SETTINGS -> openSettings()
        }
        if (staysCleared) offerBack() // it goes with the candidates
        suggestShift()
    }

    private fun typeSymbol(text: String) {
        justCopied = null
        dropCleared()
        controller.onKey(EngineKey.Symbol(text))
        suggestShift()
    }

    private fun typeWord(guesses: List<String>, capitals: Capitals) {
        justCopied = null
        dropCleared()
        controller.glide(guesses, capitalsFor(currentInputEditorInfo?.inputType ?: 0, capitals))
        suggestShift()
    }

    private fun showPanel(panel: Panel) {
        controller.finish()
        inputView?.show(panel)
    }

    private fun showToolBox() {
        controller.finish()
        inputView?.showToolBox()
    }

    /** @param page null for the one that was open last */
    private fun openSettings(page: Page? = null) {
        requestHideSelf(0)
        startActivity(Intent(this, SettingsActivity::class.java).addFlags(OPEN_ONCE).putExtra(SettingsActivity.PAGE, page?.name))
    }

    override fun onPick(picks: Picks, text: String) {
        if (picks == Picks.SIGNS && isPair(text)) {
            typeSymbol(text.take(1))
            currentInputConnection?.commitText(text.drop(1), 0) // leaves the cursor in front of it
        } else {
            typeSymbol(text)
        }
        if (controller.isPrivate) return
        when (picks) {
            Picks.EMOJI -> preferences.recentEmoji = listOf(text) + (preferences.recentEmoji - text)
            Picks.KAOMOJI -> preferences.recentKaomoji = listOf(text) + (preferences.recentKaomoji - text)
            Picks.SIGNS -> preferences.recentSigns = listOf(text) + (preferences.recentSigns - text)
        }
    }

    /** Before Backspace deletes something, as that belongs to what may be cleared. */
    private fun prepareToClear() {
        wasComposing = controller.composing
        clearing = null
        clearedBefore = cleared
        val connection = currentInputConnection ?: return
        if (wasComposing || isSecret()) return
        val hasSelection = selectionStart != selectionEnd && abs(selectionStart - selectionEnd) <= Clearing.MOST
        clearing = Clearing(connection, if (hasSelection) connection.getSelectedText(0) else null)
    }

    /** A word that is being composed goes first, alone. */
    private fun clearText() {
        if (wasComposing) return controller.clear()
        controller.dropSuggestions()
        if (isSecret()) {
            currentInputConnection?.deleteSurroundingText(Clearing.MOST, 0)
            return
        }
        val text = currentInputConnection?.let { clearing?.clear(it) }.orEmpty() + clearedBefore.orEmpty()
        clearing = null
        clearedBefore = null
        if (text.isNotEmpty()) {
            cleared = text
            clearedAt = SystemClock.uptimeMillis()
            offerBack()
        }
        suggestShift()
    }

    private fun isSecret() = currentInputEditorInfo?.let { isPassword(it.inputType) } != false

    private fun offerBack() {
        val text = cleared ?: return
        inputView?.offerBack(countCharacters(text)) { isWanted ->
            cleared = null
            if (isWanted) uncounted { commitText(text) }
            suggestShift()
        }
    }

    private fun dropCleared() {
        if (cleared == null) return
        cleared = null
        inputView?.hideOffer()
    }

    override fun onPaste(text: String) {
        uncounted { typeSymbol(text) }
        inputView?.showKeys()
    }

    override fun onAddPhrase() = openSettings(Page.PHRASES)

    /** The system tells the chosen keyboard whenever something is copied. */
    private fun keepClip() {
        justCopied = null // whatever comes instead of it
        if (!preferences.keepsClips && !preferences.suggests || controller.isPrivate) return // also what is copied out of a password field
        val clip = runCatching { clipboard.primaryClip }.getOrNull() ?: return
        if (clip.description.extras?.getBoolean(IS_SENSITIVE) == true) return
        val text = clip.getItemAt(0).text?.toString() ?: return // a picture or a file
        if (preferences.keepsClips) {
            preferences.clips = preferences.clips.adding(text, System.currentTimeMillis())
            inputView?.clipsChanged()
        }
        if (text.isNotBlank() && text.length <= LONGEST_OFFER) justCopied = Clip(text, System.currentTimeMillis())
        if (isInputViewShown) offerCopied()
    }

    /** Most of the time what was just copied is about to be pasted. Not on the lock screen, where anyone could read it. */
    private fun offerCopied() {
        val clip = justCopied?.takeIf { System.currentTimeMillis() - it.time in 0 until OFFERED_FOR } ?: return
        if (!preferences.suggests || controller.isPrivate || getSystemService(KeyguardManager::class.java).isKeyguardLocked) return
        controller.offer(clip.text)
    }

    private fun dropOldClips() {
        val clips = preferences.clips
        val fresh = clips.fresh(System.currentTimeMillis())
        if (fresh != clips) preferences.clips = fresh
    }

    private fun moveCursor(steps: Int) {
        controller.finish()
        slideCursor()?.invoke(steps)
    }

    override fun onEdit(action: EditAction, selects: Boolean) {
        dropCleared()
        controller.finish()
        val connection = currentInputConnection ?: return
        val arrows = CursorKeys(connection, selects)
        when (action) {
            EditAction.LEFT -> if (selects) arrows.press(KeyEvent.KEYCODE_DPAD_LEFT) else moveCursor(-1)
            EditAction.RIGHT -> if (selects) arrows.press(KeyEvent.KEYCODE_DPAD_RIGHT) else moveCursor(1)
            EditAction.UP -> arrows.up()
            EditAction.DOWN -> arrows.down()
            EditAction.LINE_START -> arrows.press(KeyEvent.KEYCODE_MOVE_HOME)
            EditAction.LINE_END -> arrows.press(KeyEvent.KEYCODE_MOVE_END)
            // There is no key for these that every app knows
            EditAction.TEXT_START -> selectionIn(connection)?.let { (start, _) -> connection.setSelection(0, if (selects) start else 0) } // some want the lower one first
            EditAction.TEXT_END -> selectionIn(connection)?.let { (start, end) ->
                val last = maxOf(start, end) + (connection.getTextAfterCursor(LONGEST_TEXT, 0)?.length ?: 0)
                connection.setSelection(if (selects) start else last, last)
            }
            EditAction.SELECT -> Unit // the panel's own business
            EditAction.SELECT_ALL -> edit(android.R.id.selectAll)
            EditAction.COPY -> edit(android.R.id.copy)
            EditAction.CUT -> edit(android.R.id.cut)
            EditAction.PASTE -> edit(android.R.id.paste)
            EditAction.UNDO -> edit(android.R.id.undo)
            EditAction.REDO -> edit(android.R.id.redo)
        }
    }

    /** What the menu of the text field does as well. A word that is being composed stays as it is. */
    private fun edit(menuItem: Int) {
        if (menuItem == android.R.id.paste) justCopied = null // need not be offered any more
        controller.finish()
        currentInputConnection?.performContextMenuAction(menuItem)
    }

    /** In a field that takes no Chinese the choice would only show in the next one, as a surprise. */
    private fun switchLanguage() {
        if (controller.bypassEngine) {
            tell(R.string.letters_only)
            return
        }
        controller.chinese = !controller.chinese
        showMode()
    }

    /** Every key that types or deletes something ends up in one of the functions below. Nothing is counted in private fields. */
    private fun count(text: String) {
        if (!preferences.countsTyping || controller.isPrivate) return
        // The cursor may have moved away from the word
        if (counter.isInWord && text.firstOrNull()?.isLetter() == true) {
            val before = currentInputConnection?.getTextBeforeCursor(composed + 1, 0)?.dropLast(composed)
            if (before != null && before.lastOrNull()?.let { it.isLetter() || it == '\'' } != true) counter.endWord()
        }
        counter.type(text, SystemClock.uptimeMillis())
    }

    /** For a text that is there already, such as a copied one. */
    private fun uncounted(type: () -> Unit) {
        counter.isPaused = true
        type()
        counter.isPaused = false
    }

    /** The keyboard with voice input has its own button to come back. */
    private fun switchToVoice() {
        controller.finish()
        val isPassword = currentInputEditorInfo?.let { isPassword(it.inputType) } == true
        val voice = if (isPassword) null else findVoiceInput(getSystemService(InputMethodManager::class.java), packageName)
        if (voice != null && runCatching { switchInputMethod(voice.id, voice.subtype) }.isSuccess) return
        inputView?.showKeys()
        tell(if (isPassword) R.string.voice_secret else R.string.no_voice)
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent): Boolean = typeOnHardware(event) || super.onKeyDown(keyCode, event)

    override fun onKeyUp(keyCode: Int, event: KeyEvent): Boolean {
        val action = hardwareKeys.release(hardwareKey(event), typing())
        if (action == HardwareAction.SwitchLanguage) switchOnHardware()
        return action == HardwareAction.Swallow || super.onKeyUp(keyCode, event)
    }

    /** A key of a keyboard that is connected to the phone. Returns whether the app must not get it. */
    private fun typeOnHardware(event: KeyEvent): Boolean {
        val action = hardwareKeys.press(hardwareKey(event), typing())
        val bar = hardwareBar?.bar ?: inputView?.bar
        if (action != HardwareAction.Pass) inputView?.bar?.numbered = preferences.spelling.choosesByDigit
        when (action) {
            HardwareAction.Pass -> {
                // Most of them change the text or move the cursor
                if (!KeyEvent.isModifierKey(event.keyCode) && !event.isSystem && !controller.composing) {
                    dropCleared()
                    controller.dropSuggestions()
                }
                return false
            }
            HardwareAction.LetGo -> {
                controller.finish()
                return false
            }
            HardwareAction.Swallow -> Unit
            is HardwareAction.Type -> {
                justCopied = null
                dropCleared()
                inputView?.showKeys() // a panel would hide the candidates
                controller.onKey(action.key, marked = if (candidates.isEmpty() || bar == null) 0 else bar.marked)
            }
            HardwareAction.Choose -> if (candidates.isEmpty() || bar == null || bar.marked == 0) controller.onKey(EngineKey.Space) else controller.selectCandidate(bar.marked)
            is HardwareAction.Pick -> bar?.withDigit(action.digit)?.let(controller::selectCandidate)
            is HardwareAction.Move -> {
                hideQuestion()
                bar?.move(action.steps)
            }
            is HardwareAction.Turn -> {
                hideQuestion()
                bar?.turn(action.isForward)
            }
            HardwareAction.Clear -> controller.clear()
            HardwareAction.SwitchLanguage -> switchOnHardware()
        }
        // The app has not asked for it when the field was reached with the Tab key, for example
        if (controller.composing && !isInputViewShown) requestShowSelf(0)
        return true
    }

    private fun switchOnHardware() {
        switchLanguage()
        suggestShift()
    }

    private fun hardwareKey(event: KeyEvent) = HardwareKey(
        event.keyCode,
        event.unicodeChar.takeIf { it > 0 }?.toChar(), // negative for an accent that waits for its letter
        hasCommand = event.isCtrlPressed || event.isAltPressed || event.isMetaPressed,
        hasCtrl = event.isCtrlPressed && !event.isAltPressed && !event.isMetaPressed,
        isCapsLocked = event.isCapsLockOn,
        repeat = event.repeatCount,
        time = event.eventTime,
    )

    private fun typing() = Typing(
        // Without a type it is no text field but a game or a terminal, for example, which wants the keys themselves
        takesChinese = !controller.bypassEngine && currentInputConnection != null && currentInputEditorInfo.let { it != null && it.inputType != InputType.TYPE_NULL },
        isChinese = controller.chinese && engineMessage == null,
        composing = controller.composing,
        hasCandidates = candidates.isNotEmpty(),
        hasTurned = (hardwareBar?.bar ?: inputView?.bar)?.hasTurned == true,
        isNine = preferences.spelling.letterKeys.isNotEmpty(),
        spacesOut = controller.spacesOut,
        signs = preferences.spelling.hardwareSigns,
    )

    override fun commitText(text: String) {
        count(text)
        composed = 0
        currentInputConnection?.commitText(text, 1)
    }

    override fun setComposingText(text: String) {
        count("")
        composed = text.length
        currentInputConnection?.setComposingText(text, 1)
    }

    override fun finishComposing() {
        composed = 0
        currentInputConnection?.finishComposingText()
    }

    override fun showCandidates(candidates: List<String>) {
        this.candidates = candidates
        inputView?.showCandidates(candidates)
        hardwareBar?.showCandidates(candidates)
        inputView?.keyboard?.composing = controller.composing
    }

    override fun showSuggestions(suggestions: List<String>) {
        inputView?.showSuggestions(suggestions)
        hardwareBar?.showSuggestions(suggestions)
    }

    override fun capitalsBehind(text: String): Capitals {
        val inputType = currentInputEditorInfo?.inputType ?: return Capitals.NONE
        // Where all letters are to be capitals Shift is on, unless the user has turned it off
        if (!wantsCapitals(inputType) || inputType and InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS != 0) return Capitals.NONE
        return if (TextUtils.getCapsMode(text, text.length, inputType) != 0) Capitals.FIRST else Capitals.NONE
    }

    override fun replaceBefore(length: Int, text: String) {
        count(text)
        replace(length, text)
    }

    override fun correctBefore(length: Int, text: String) {
        count("")
        replace(length, text)
    }

    private fun replace(length: Int, text: String) {
        val connection = currentInputConnection ?: return
        connection.beginBatchEdit()
        connection.deleteSurroundingText(length, 0)
        connection.commitText(text, 1)
        connection.endBatchEdit()
    }

    override fun textBefore(length: Int) = currentInputConnection?.getTextBeforeCursor(length, 0)?.toString().orEmpty()

    override fun textAfter(length: Int) = currentInputConnection?.getTextAfterCursor(length, 0)?.toString().orEmpty()

    override val hasSelection get() = selectionStart != selectionEnd

    override fun showReadings(readings: List<String>) {
        inputView?.keyboard?.readings = readings
    }

    /** A key event rather than deleteSurroundingText: it also removes a selection and never splits an emoji. */
    override fun deleteBackward() {
        count("")
        sendDownUpKeyEvents(KeyEvent.KEYCODE_DEL)
    }

    override fun performEnter() {
        count("")
        counter.endWord()
        if (!sendDefaultEditorAction(true)) sendKeyChar('\n')
    }

    private companion object {
        /** ClipDescription.EXTRA_IS_SENSITIVE, which some apps set before Android 13 as well: for passwords and the like. */
        const val IS_SENSITIVE = "android.content.extra.IS_SENSITIVE"
        const val LONGEST_OFFER = 1000
        const val OFFERED_FOR = 2 * 60 * 1000L
        const val RESTARTS_WITHIN = 2000L
        const val MESSAGE_FOR = 4000L

        /** More would be too much to ask the app for at once. */
        const val LONGEST_TEXT = 100_000

        /** The settings may be open already. */
        const val OPEN_ONCE = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
    }
}
