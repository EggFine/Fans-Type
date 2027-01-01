package com.eggfine.fanstype.design

import com.eggfine.fanstype.engine.Spelling
import com.eggfine.fanstype.keyboard.Board
import com.eggfine.fanstype.keyboard.Key
import com.eggfine.fanstype.keyboard.KeyAction
import com.eggfine.fanstype.keyboard.nameOf
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

// A design as text: how it is stored, and what the file consists of that users pass on. Such a file may have been
// written by anyone, so everything that is read is brought into the range the keyboard can show.

private const val FORMAT = "fanstype-design"

internal fun Design.toJson(): JSONObject = JSONObject().apply {
    put("format", FORMAT)
    put("version", 4)
    put("mode", mode.name)
    put("light", light.toJson())
    put("dark", dark.toJson())
    put("amounts", JSONObject().also { all -> Amount.entries.filter(::isSet).forEach { all.put(it.name, get(it)) } })
    putOpt("picture", picture)
    putOpt("font", font)
    for (board in Board.entries) if (rows(board) != board.usual.rows) put(board.id, rows(board).toJson())
    // Like the usual keys, so that there can be better ones after an update
    if (tools != Design().tools) put("tools", JSONArray(tools.map(Key::toJson)))
    if (footer != Footer()) put("footer", footer.toJson())
    if (!capitals) put("capitals", false)
}

/** @throws JSONException when this is no design at all. Parts that make no sense are left at their defaults. */
internal fun designOf(json: JSONObject): Design {
    if (json.optString("format") != FORMAT) throw JSONException("not a keyboard design")
    val default = Design()
    val isOld = json.optInt("version") < 4
    var design = Design(
        light = paletteOf(json.optJSONObject("light"), default.light).takeUnless { isOld && it == OLD_LIGHT } ?: default.light,
        dark = paletteOf(json.optJSONObject("dark"), default.dark).takeUnless { isOld && it == OLD_DARK } ?: default.dark,
        mode = Mode.entries.find { it.name == json.optString("mode") } ?: default.mode,
        picture = fileName(json.optString("picture")),
        font = fileName(json.optString("font")),
        tools = toolsOf(json) ?: default.tools,
        footer = footerOf(json.optJSONObject("footer")),
        capitals = json.optBoolean("capitals", default.capitals),
    )
    for (board in Board.entries) rowsOf(json.optJSONArray(board.id), board.letterKeys.ifEmpty { Spelling.NINE })?.let { design = design.with(board, it) }
    val amounts = json.optJSONObject("amounts") ?: JSONObject()
    for (amount in Amount.entries) if (amounts.optInt(amount.name, -1) >= 0) design = design.with(amount, amounts.getInt(amount.name))
    return design
}

/** The usual colours until version 4, which were stored although nobody had chosen them. */
private val OLD_LIGHT = Palette.of(0xE9EBEF, 0xFFFFFF, 0xCDD2DA, 0xA9C7FA, 0x1B1C1F, 0x5F636B, 0x1F5AE0, 0xB9BFC9)
private val OLD_DARK = Palette.of(0x1B1C1F, 0x3A3C42, 0x2A2C31, 0x4A6FB0, 0xF1F2F4, 0xB4B8C0, 0x8AB4FF, 0x55585F)

private fun Footer.toJson() = JSONObject().also {
    it.put("on", isOn)
    it.put("left", left?.name.orEmpty())
    it.put("right", right?.name.orEmpty())
    it.put("slides", slides)
}

private fun footerOf(json: JSONObject?): Footer {
    val default = Footer()
    if (json == null) return default
    // An empty name is the choice to have no button there; one that is not known is no choice
    fun action(name: String, usual: KeyAction?) = json.optString(name, usual?.name.orEmpty()).let { wanted ->
        if (wanted.isEmpty()) null else Footer.CHOICES.find { it.name == wanted } ?: usual
    }
    return Footer(json.optBoolean("on", default.isOn), action("left", default.left), action("right", default.right), json.optBoolean("slides", default.slides))
}

/**
 * In version 1 there were none until the user chose some, so an empty list is no choice there. Version 2 also stored the
 * usual ones, which were those for emoji and the clipboard.
 */
private fun toolsOf(json: JSONObject): List<Key>? {
    val tools = keysOf(json.optJSONArray("tools") ?: return null, Design.MAX_TOOLS).filter { it.action == KeyAction.TEXT || nameOf(it.action) != null }
    val version = json.optInt("version")
    val isNoChoice = tools.isEmpty() && version < 2 || tools.map { it.action } == listOf(KeyAction.EMOJI, KeyAction.CLIPBOARD) && version < 3
    return tools.takeUnless { isNoChoice }
}

/** What the rows of a page are stored under. */
private val Board.id
    get() = when (this) {
        Board.LETTERS -> "letters"
        Board.NINE_KEYS -> "nineKeys"
        Board.FOURTEEN_KEYS -> "fourteenKeys"
        Board.STROKE -> "stroke"
        Board.ZHUYIN -> "zhuyin"
        Board.SYMBOLS -> "symbols"
        Board.NUMBER -> "number"
        Board.PHONE -> "phone"
        Board.DATE_TIME -> "dateTime"
    }

/** A name without a path, or a file could point anywhere. */
private fun fileName(name: String) = name.takeIf { it.matches(Regex("[A-Za-z0-9-]+(\\.[a-z]+)?")) }

private fun Palette.toJson() = JSONObject().also { all ->
    for (shade in Shade.entries) all.put(shade.name, "#%06X".format(get(shade) and 0xffffff))
}

private fun paletteOf(json: JSONObject?, default: Palette) = Shade.entries.fold(default) { palette, shade ->
    val rgb = json?.optString(shade.name)?.removePrefix("#")?.takeIf { it.length == 6 }?.toIntOrNull(16)
    if (rgb == null) palette else palette.with(shade, rgb)
}

private fun List<List<Key>>.toJson() = JSONArray(map { row -> JSONArray(row.map(Key::toJson)) })

private fun Key.toJson() = JSONObject().also {
    it.put("action", action.name)
    it.put("label", label)
    it.put("width", weight.toDouble())
    if (held.isNotEmpty()) it.put("held", JSONArray(held))
    if (heldInChinese != held) it.put("heldInChinese", JSONArray(heldInChinese))
}

/** @param letterKeys what a key with several letters can have on this page */
private fun rowsOf(json: JSONArray?, letterKeys: List<String>): List<List<Key>>? = json
    ?.objects { optJSONArray(it) }
    ?.map { row -> keysOf(row, Design.MAX_KEYS_IN_ROW).filter { it.action != KeyAction.NINE || it.label in letterKeys } }
    ?.filter { it.isNotEmpty() }
    ?.take(Design.MAX_ROWS)
    ?.takeIf { it.isNotEmpty() }

private fun keysOf(json: JSONArray?, most: Int) = json?.objects { optJSONObject(it) }?.mapNotNull(::keyOf)?.take(most).orEmpty()

private fun keyOf(json: JSONObject): Key? {
    val action = KeyAction.entries.find { it.name == json.optString("action") } ?: return null
    val label = json.optString("label").cut()
    if (action.typesLabel && label.isEmpty() || action == KeyAction.NINE && label !in Spelling.NINE && label !in Spelling.FOURTEEN) return null
    val width = json.optDouble("width", 1.0).takeIf { it.isFinite() } ?: 1.0
    val held = heldOf(json.optJSONArray("held")).orEmpty()
    return Key(action, label, width.toFloat().coerceIn(Design.WIDTHS), held, heldOf(json.optJSONArray("heldInChinese")) ?: held)
}

/** As long as a key can type at most, but never the half of an emoji. */
internal fun String.cut() = if (length <= Design.MAX_TEXT) this else take(Design.MAX_TEXT).let { if (it.last().isHighSurrogate()) it.dropLast(1) else it }

private fun heldOf(json: JSONArray?) = json?.objects { optString(it) }
    ?.filter { it.isNotEmpty() }?.map { it.cut() }?.distinct()?.take(Design.MAX_HELD)

private inline fun <T : Any> JSONArray.objects(read: JSONArray.(Int) -> T?): List<T> = (0 until length()).mapNotNull { read(it) }
