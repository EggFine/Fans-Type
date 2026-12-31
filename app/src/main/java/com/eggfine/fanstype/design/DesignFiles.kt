package com.eggfine.fanstype.design

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.graphics.Typeface
import android.net.Uri
import android.util.Base64
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.nio.ByteBuffer
import java.util.UUID
import org.json.JSONException
import org.json.JSONObject

/** The picture and the font of a design, copied from what the user has picked. Slow: not for the main thread, except [picture] and [font]. */
class DesignFiles(private val context: Context) {
    private val folder = File(context.filesDir, "design")

    /** @throws IOException when the file cannot be read, is no picture, or a larger one than any camera takes */
    fun addPicture(uri: Uri): String = addPicture(ImageDecoder.createSource(context.contentResolver, uri), PHOTO_PIXELS)

    private fun addPicture(source: ImageDecoder.Source, mostPixels: Int): String {
        val picture = ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
            // Only a JPEG can be decoded in a smaller size, and even that may need three bytes for every pixel. All others
            // take four, outside of what counts as the memory of the app, and a tiny file can claim to be huge.
            val pixels = info.size.width.toLong() * info.size.height
            if (pixels > if (info.mimeType == "image/jpeg") mostPixels * 2 else mostPixels) throw IOException("the picture is too large")
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            decoder.isMutableRequired = false
            // The keyboard is as wide as the screen; a photo is much larger
            val scale = maxOf(info.size.width, info.size.height).toFloat() / PICTURE_SIZE
            if (scale > 1) decoder.setTargetSize((info.size.width / scale).toInt().coerceAtLeast(1), (info.size.height / scale).toInt().coerceAtLeast(1))
        }
        val bytes = ByteArrayOutputStream().also { picture.compress(Bitmap.CompressFormat.JPEG, 88, it) }.toByteArray()
        return add("picture", ".jpg", bytes)
    }

    /** @throws IOException when the file cannot be read or is no font */
    fun addFont(uri: Uri): String {
        val bytes = context.contentResolver.openInputStream(uri)?.use { it.readAtMost(FONT_BYTES) } ?: throw IOException("no such file")
        val name = add("font", ".ttf", bytes)
        if (Typeface.Builder(File(folder, name)).build() != null) return name
        File(folder, name).delete()
        throw IOException("not a font")
    }

    private fun add(kind: String, ending: String, bytes: ByteArray): String {
        val name = "$kind-${UUID.randomUUID()}$ending"
        folder.mkdirs()
        val new = File(folder, "new")
        new.writeBytes(bytes)
        if (!new.renameTo(File(folder, name))) throw IOException("cannot rename $new")
        return name
    }

    /**
     * Deletes the files of [old] that [design] does not use, and what a closed page has left behind some time ago.
     * Any other file may belong to a change that is still on its way.
     */
    fun clean(old: Design, design: Design) {
        val leftBehind = System.currentTimeMillis() - LEFT_BEHIND_MS
        folder.listFiles()
            ?.filter { it.name != design.picture && it.name != design.font }
            ?.filter { it.name == old.picture || it.name == old.font || it.lastModified() < leftBehind }
            ?.forEach(File::delete)
    }

    /**
     * The design as a file for others. Contains the picture, but not the font: whoever made that may not allow it.
     */
    fun export(design: Design): String {
        val json = design.copy(font = null, picture = null).toJson()
        design.picture?.let { File(folder, it) }?.takeIf { it.exists() }
            ?.let { json.put("pictureData", Base64.encodeToString(it.readBytes(), Base64.NO_WRAP)) }
        return json.toString(1)
    }

    /** @throws IOException when this is no design */
    fun import(uri: Uri): Design = try {
        val text = context.contentResolver.openInputStream(uri)?.use { it.readAtMost(DESIGN_BYTES) } ?: throw IOException("no such file")
        val json = JSONObject(text.decodeToString())
        val design = designOf(json).copy(picture = null, font = null)
        val picture = json.optString("pictureData").takeIf { it.isNotEmpty() }?.let { Base64.decode(it, Base64.DEFAULT) }
        if (picture == null) design else design.copy(picture = addPicture(ImageDecoder.createSource(ByteBuffer.wrap(picture)), EXPORTED_PIXELS))
    } catch (e: JSONException) {
        throw IOException(e)
    } catch (e: IllegalArgumentException) { // no Base64
        throw IOException(e)
    }

    fun picture(design: Design): Bitmap? {
        val name = design.picture
        if (name != shownPicture?.first) shownPicture = null // it takes a lot of memory
        if (name == null) return null
        return shownPicture?.second ?: BitmapFactory.decodeFile(File(folder, name).path)?.also { shownPicture = name to it }
    }

    fun font(design: Design): Typeface? = design.font?.let { name ->
        shownFont?.takeIf { it.first == name }?.second
            ?: File(folder, name).takeIf { it.exists() }?.let { Typeface.Builder(it).build() }?.also { shownFont = name to it }
    }

    private fun java.io.InputStream.readAtMost(bytes: Int): ByteArray {
        val read = ByteArrayOutputStream()
        val part = ByteArray(1 shl 16)
        while (true) {
            val count = read(part)
            if (count < 0) return read.toByteArray()
            read.write(part, 0, count)
            if (read.size() > bytes) throw IOException("the file is too large")
        }
    }

    private companion object {
        const val PICTURE_SIZE = 1600
        const val PHOTO_PIXELS = 64_000_000
        const val EXPORTED_PIXELS = 4_000_000
        const val FONT_BYTES = 40 shl 20
        const val DESIGN_BYTES = 12 shl 20
        const val LEFT_BEHIND_MS = 60 * 60 * 1000

        // The settings page draws the keyboard anew for every step of a slider
        var shownPicture: Pair<String, Bitmap>? = null
        var shownFont: Pair<String, Typeface>? = null
    }
}
