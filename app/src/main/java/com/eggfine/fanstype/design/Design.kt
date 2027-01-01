package com.eggfine.fanstype.design

import com.eggfine.fanstype.keyboard.Board
import com.eggfine.fanstype.keyboard.Key
import com.eggfine.fanstype.keyboard.KeyAction

/** A part of the keyboard that has a colour of its own. */
enum class Shade { BACKGROUND, KEY, SPECIAL, PRESSED, TEXT, HINT, FIRST, OUTLINE }

/** The colours of the keyboard, opaque: how much shines through the keys is [Amount.OPACITY]. */
data class Palette(private val colors: Map<Shade, Int>) {
    operator fun get(shade: Shade) = colors[shade] ?: 0xff808080.toInt()

    fun with(shade: Shade, color: Int) = Palette(colors + (shade to (color or OPAQUE)))

    companion object {
        const val OPAQUE = 0xff shl 24

        /** In the order of [Shade]. */
        fun of(vararg rgb: Int) = Palette(Shade.entries.zip(rgb.toList()) { shade, color -> shade to (color or OPAQUE) }.toMap())
    }
}

/** Everything about the keyboard that is a number. In dp, percent or milliseconds. */
enum class Amount(val range: IntRange, val default: Int) {
    /** How round the corners of a key are. */
    RADIUS(0..27, 8),
    GAP_X(0..8, 3),
    GAP_Y(0..10, 4),
    OUTLINE(0..3, 0),
    OPACITY(0..100, 100),

    /** How much of the background colour lies over the picture. */
    VEIL(0..100, 30),
    ROW_HEIGHT(40..80, 54),
    ROW_HEIGHT_LANDSCAPE(30..60, 40),
    BAR_HEIGHT(36..64, 46),

    /** Free space below the keys, to lift them towards the thumbs. */
    BOTTOM(0..80, 0),

    /** How round the upper corners of the whole keyboard are. */
    CORNERS(0..32, 16),
    LETTER_SIZE(60..150, 100),

    /** Zero hides what a held key offers. */
    HINT_SIZE(0..160, 100),
    CANDIDATE_SIZE(70..160, 100),

    /** These three follow the system until the user moves them. */
    HOLD_DELAY(150..800, 400),
    VIBRATION(5..100, 40),
    VOLUME(5..100, 50),

    /** How far the finger slides along the space bar for each character. */
    SLIDE_STEP(4..30, 10),
}

/**
 * What lies beside the gesture line below the keys, where a phone has nothing but that line: a button at each side, and
 * between them room to slide the cursor.
 * @property left what the button at the left does, one of [CHOICES], or null for none
 * @property slides whether a finger that slides between the buttons moves the cursor
 */
data class Footer(
    val isOn: Boolean = true,
    val left: KeyAction? = KeyAction.SWITCH_IME,
    val right: KeyAction? = KeyAction.CLIPBOARD,
    val slides: Boolean = true,
) {
    companion object {
        /** All of them have a picture. */
        val CHOICES = listOf(
            KeyAction.SWITCH_IME, KeyAction.CLIPBOARD, KeyAction.PHRASES, KeyAction.EMOJI, KeyAction.SIGNS, KeyAction.EDITING, KeyAction.PASTE,
            KeyAction.VOICE, KeyAction.ONE_HANDED, KeyAction.FLOATING, KeyAction.SPLIT, KeyAction.MORE, KeyAction.SETTINGS, KeyAction.HIDE,
        )
    }
}

/** Which of the two palettes is used. */
enum class Mode { SYSTEM, LIGHT, DARK }

/**
 * How the keyboard looks, feels and is laid out: everything the user can make their own.
 * @property amounts only what differs from the default
 * @property picture the file behind the keys, in the folder of [DesignFiles]
 * @property font likewise
 * @property boards the rows of keys on the pages that the user has changed
 * @property tools the buttons above the keys while there are no candidates
 * @property capitals whether the letters are shown as capitals while they type Chinese
 */
data class Design(
    val light: Palette = Theme.entries.first().light,
    val dark: Palette = Theme.entries.first().dark,
    val mode: Mode = Mode.SYSTEM,
    private val amounts: Map<Amount, Int> = emptyMap(),
    val picture: String? = null,
    val font: String? = null,
    private val boards: Map<Board, List<List<Key>>> = emptyMap(),
    val tools: List<Key> =
        listOf(KeyAction.MORE, KeyAction.EMOJI, KeyAction.SIGNS, KeyAction.CLIPBOARD, KeyAction.EDITING, KeyAction.HIDE).map { Key(it, "") },
    val footer: Footer = Footer(),
    val capitals: Boolean = true,
) {
    operator fun get(amount: Amount) = amounts[amount] ?: amount.default

    fun isSet(amount: Amount) = amount in amounts

    /** @param value null for the default */
    fun with(amount: Amount, value: Int?) =
        copy(amounts = if (value == null) amounts - amount else amounts + (amount to value.coerceIn(amount.range)))

    fun rows(board: Board) = boards[board] ?: board.usual.rows

    /**
     * Without any key the usual ones come back. Those are not stored, so that they can still get better with an update.
     */
    fun with(board: Board, rows: List<List<Key>>): Design {
        val kept = rows.filter { it.isNotEmpty() }
        return copy(boards = if (kept.isEmpty() || kept == board.usual.rows) boards - board else boards + (board to kept))
    }

    /** The colours of [theme], and the outline that one of them needs to tell the keys from the background. A thin outline goes with that theme. */
    fun with(theme: Theme): Design {
        val colored = copy(light = theme.light, dark = theme.dark)
        val cameWithOutline = (light == Theme.CONTRAST.light || dark == Theme.CONTRAST.dark) && get(Amount.OUTLINE) == 1
        return when {
            theme == Theme.CONTRAST -> colored.with(Amount.OUTLINE, maxOf(1, get(Amount.OUTLINE)))
            cameWithOutline -> colored.with(Amount.OUTLINE, null)
            else -> colored
        }
    }

    companion object {
        const val MAX_ROWS = 7
        const val MAX_KEYS_IN_ROW = 14
        const val MAX_TOOLS = 8

        /** What fits above a held key on a narrow screen. */
        const val MAX_HELD = 7
        const val MAX_TEXT = 100
        val WIDTHS = 0.5f..8f
    }
}

/** Colours to start from. */
enum class Theme(val light: Palette, val dark: Palette) {
    // In both: background, keys, special keys, pressed, text, hint, first candidate, outline
    PLAIN(
        Palette.of(0xE2E4EA, 0xFFFFFF, 0xF1F2F6, 0xBFD3FB, 0x17181C, 0x666A73, 0x1F5AE0, 0xB9BFC9),
        Palette.of(0x16171A, 0x36383E, 0x26282D, 0x4A6FB0, 0xF3F4F6, 0xA9ADB6, 0x8AB4FF, 0x55585F),
    ),
    SEA(
        Palette.of(0xDCEAF2, 0xF8FCFE, 0xBBD5E3, 0x8CC5E3, 0x12303F, 0x47697B, 0x006A94, 0x9DBFD0),
        Palette.of(0x10212B, 0x25404F, 0x1A303C, 0x2F7698, 0xE4F2F9, 0x9FBECD, 0x72CBF2, 0x3D6073),
    ),
    MINT(
        Palette.of(0xDDEEE5, 0xF9FEFB, 0xBADBCA, 0x8FD0AE, 0x123226, 0x476B5B, 0x00704A, 0x9BC5B0),
        Palette.of(0x11231C, 0x274439, 0x1B332A, 0x2E7D5B, 0xE3F5EC, 0x9EC2B2, 0x73D9AB, 0x3F6656),
    ),
    SAKURA(
        Palette.of(0xFBE6EB, 0xFFFBFC, 0xF3C9D4, 0xF3A3B8, 0x45202B, 0x85566A, 0xB72E58, 0xE2A9B8),
        Palette.of(0x2A171D, 0x4C2D37, 0x39212A, 0x994560, 0xFCE8ED, 0xD0A8B4, 0xFF9DB8, 0x70444F),
    ),
    CARAMEL(
        Palette.of(0xF3E8DA, 0xFFFCF7, 0xE3CFB4, 0xE5B777, 0x3B2A17, 0x755E43, 0x94530A, 0xCFB591),
        Palette.of(0x241B12, 0x453626, 0x33271B, 0x8F6126, 0xF9EEDF, 0xCBB395, 0xF4B968, 0x66513A),
    ),
    LAVENDER(
        Palette.of(0xE9E5F6, 0xFDFCFF, 0xD0C8EC, 0xB5A3EC, 0x28213F, 0x625A7E, 0x5E3FC4, 0xB4A9DA),
        Palette.of(0x1C1829, 0x38314F, 0x29243B, 0x6551AE, 0xEFEBFB, 0xB6AED0, 0xBCA8FF, 0x564D75),
    ),
    GRAPHITE(
        Palette.of(0xD6D8DB, 0xF2F3F4, 0xB6BABF, 0x8D939B, 0x16181A, 0x4F545A, 0x33383D, 0x969BA2),
        Palette.of(0x000000, 0x1C1D1F, 0x101113, 0x4A4D52, 0xF5F5F6, 0xA6A9AE, 0xFFFFFF, 0x3A3C40),
    ),
    CONTRAST(
        Palette.of(0xFFFFFF, 0xFFFFFF, 0xE3E3E3, 0xFFD400, 0x000000, 0x000000, 0x0000C8, 0x000000),
        Palette.of(0x000000, 0x000000, 0x262626, 0x8A6D00, 0xFFFFFF, 0xFFFFFF, 0xFFE14D, 0xFFFFFF),
    ),
}
