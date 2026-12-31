package com.eggfine.fanstype.settings

import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

/**
 * A text that the user has copied.
 * @property time when that was, in milliseconds since 1970
 */
data class Clip(val text: String, val time: Long, val isPinned: Boolean = false)

private const val MOST_CLIPS = 30
private const val LONGEST_CLIP = 10_000
private const val KEPT_FOR = 24 * 60 * 60 * 1000L

/** The latest first. A text that is there already moves to the front. */
internal fun List<Clip>.adding(text: String, now: Long): List<Clip> {
    if (text.isBlank() || text.length > LONGEST_CLIP) return fresh(now)
    val isPinned = any { it.text == text && it.isPinned }
    return (listOf(Clip(text, now, isPinned)) + filter { it.text != text }).fresh(now)
}

/** Without those that have been there for a day. Pinned ones stay. A clock that was set back does not keep the others for longer. */
internal fun List<Clip>.fresh(now: Long): List<Clip> {
    var others = 0
    return filter { it.isPinned || now - it.time in 0 until KEPT_FOR && others++ < MOST_CLIPS }
}

internal fun List<Clip>.toJson() =
    JSONArray(map { JSONObject().put("text", it.text).put("time", it.time).put("pinned", it.isPinned) }).toString()

internal fun clipsOf(json: String?): List<Clip> = try {
    val all = JSONArray(json ?: "[]")
    (0 until all.length()).map { all.getJSONObject(it) }.map { Clip(it.getString("text"), it.getLong("time"), it.getBoolean("pinned")) }
} catch (_: JSONException) {
    emptyList()
}
