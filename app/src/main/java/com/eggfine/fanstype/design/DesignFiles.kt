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
import java.util.UUID
import org.json.JSONException
import org.json.JSONObject

/** The picture and the font of a design, copied from what the user has picked. Slow: not for the main thread, except [picture] and [font]. */
class DesignFiles(private val context: Context) {
    private val folder = File(context.filesDir, "design")

    /** @throws IOException when the file cannot be read or is no picture */
    fun addPicture(uri: Uri): String = addPicture(ImageDecoder.createSource(context.contentResolver, uri))

    private fun addPicture(source: ImageDecoder.Source): String {
        val picture = ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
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

    /** Deletes what no design needs any more. */
    fun keepOnly(design: Design) {
        folder.listFiles()?.filter { it.name != design.picture && it.name != design.font }?.forEach(File::delete)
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
        if (picture == null) design else design.copy(picture = addPicture(ImageDecoder.createSource(java.nio.ByteBuffer.wrap(picture))))
    } catch (e: JSONException) {
        throw IOException(e)
    } catch (e: IllegalArgumentException) { // no Base64
        throw IOException(e)
    }

    fun picture(design: Design): Bitmap? = design.picture?.let { name ->
        shownPicture?.takeIf { it.first == name }?.second
            ?: BitmapFactory.decodeFile(File(folder, name).path)?.also { shownPicture = name to it }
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
        const val FONT_BYTES = 40 shl 20
        const val DESIGN_BYTES = 12 shl 20

        // The settings page draws the keyboard anew for every step of a slider
        var shownPicture: Pair<String, Bitmap>? = null
        var shownFont: Pair<String, Typeface>? = null
    }
}
