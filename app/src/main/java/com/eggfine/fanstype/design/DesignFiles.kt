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
import java.io.InputStream
import java.io.OutputStream
import java.nio.ByteBuffer
import java.util.UUID
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
import org.json.JSONException
import org.json.JSONObject

/** The picture and the font of a design, copied from what the user has picked. Slow: not for the main thread, except [picture] and [font]. */
class DesignFiles(private val context: Context) {
    private val folder = File(context.filesDir, "design")

    /** @throws IOException when the file cannot be read, is no picture, or has too many pixels */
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
        // It says nothing else when the storage is full
        return add("picture", ".jpg") { if (!picture.compress(Bitmap.CompressFormat.JPEG, 88, it)) throw IOException("cannot write the picture") }
    }

    /** @throws IOException when the file cannot be read or is no font */
    fun addFont(uri: Uri): String = open(uri).use(::addFont)

    private fun addFont(input: InputStream): String {
        val name = add("font", ".ttf") { input.copyAtMost(FONT_BYTES, it) }
        if (Typeface.Builder(File(folder, name)).build() != null) return name
        File(folder, name).delete()
        throw IOException("not a font")
    }

    private fun open(uri: Uri) = context.contentResolver.openInputStream(uri) ?: throw IOException("no such file")

    private fun add(kind: String, ending: String, write: (OutputStream) -> Unit): String {
        val name = "$kind-${UUID.randomUUID()}$ending"
        folder.mkdirs()
        val new = File(folder, "new")
        try {
            new.outputStream().use(write)
            if (!new.renameTo(File(folder, name))) throw IOException("cannot rename $new")
        } finally {
            new.delete() // still there only after a failure
        }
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

    /** Writes a zip file for others, with the design and what belongs to it. */
    fun export(design: Design, withFont: Boolean, output: OutputStream) = ZipOutputStream(output).use { zip ->
        zip.putNextEntry(ZipEntry(DESIGN))
        zip.write(design.copy(font = null, picture = null).toJson().toString(1).encodeToByteArray())
        for ((entry, name) in listOf(PICTURE to design.picture, FONT to design.font.takeIf { withFont })) {
            val file = name?.let { File(folder, it) }?.takeIf { it.exists() } ?: continue
            zip.putNextEntry(ZipEntry(entry))
            file.inputStream().use { it.copyTo(zip) }
        }
    }

    /**
     * @return a design whose [Design.font] is null when the file has none
     * @throws IOException when this is no design
     */
    fun import(uri: Uri): Design = try {
        open(uri).buffered().use { input ->
            input.mark(2)
            val isZip = input.read() == 'P'.code && input.read() == 'K'.code
            input.reset()
            if (isZip) import(ZipInputStream(input)) else importText(input.readAtMost(TEXT_BYTES))
        }
    } catch (e: JSONException) {
        throw IOException(e)
    } catch (e: IllegalArgumentException) { // no Base64, or a strange name in the zip file
        throw IOException(e)
    }

    /** The first version of the app wrote only text, with the picture inside. */
    private fun importText(text: ByteArray): Design {
        val json = JSONObject(text.decodeToString())
        val picture = json.optString("pictureData").takeIf { it.isNotEmpty() }?.let { Base64.decode(it, Base64.DEFAULT) }
        return designOf(json).copy(picture = picture?.let(::addPicture), font = null)
    }

    private fun import(zip: ZipInputStream): Design {
        var design: Design? = null
        var picture: String? = null
        var font: String? = null
        // The sizes in the file may be wrong, and what is not known here has to be read as well to get past it
        try {
            repeat(MOST_ENTRIES) {
                val name = zip.nextEntry?.name ?: return@repeat
                when {
                    name == DESIGN -> design = designOf(JSONObject(zip.readAtMost(TEXT_BYTES).decodeToString()))
                    name == PICTURE && picture == null -> picture = addPicture(zip.readAtMost(PICTURE_BYTES))
                    name == FONT && font == null -> font = addFont(zip)
                    else -> zip.copyAtMost(FONT_BYTES, null)
                }
            }
            return design?.copy(picture = picture, font = font) ?: throw IOException("no design in the file")
        } catch (e: Throwable) {
            listOfNotNull(picture, font).forEach { File(folder, it).delete() }
            throw e
        }
    }

    private fun addPicture(bytes: ByteArray) = addPicture(ImageDecoder.createSource(ByteBuffer.wrap(bytes)), EXPORTED_PIXELS)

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

    private fun InputStream.readAtMost(bytes: Int) = ByteArrayOutputStream().also { copyAtMost(bytes, it) }.toByteArray()

    private fun InputStream.copyAtMost(bytes: Int, output: OutputStream?) {
        val part = ByteArray(1 shl 16)
        var left = bytes
        while (true) {
            val count = read(part)
            if (count < 0) return
            left -= count
            if (left < 0) throw IOException("the file is too large")
            output?.write(part, 0, count)
        }
    }

    private companion object {
        const val PICTURE_SIZE = 1600
        const val PHOTO_PIXELS = 64_000_000
        const val EXPORTED_PIXELS = 4_000_000
        const val FONT_BYTES = 40 shl 20
        const val TEXT_BYTES = 12 shl 20
        const val PICTURE_BYTES = 8 shl 20

        // The names in the zip file
        const val DESIGN = "design.json"
        const val PICTURE = "picture.jpg"
        const val FONT = "font.ttf"
        const val MOST_ENTRIES = 10
        const val LEFT_BEHIND_MS = 60 * 60 * 1000

        // The settings page draws the keyboard anew for every step of a slider
        var shownPicture: Pair<String, Bitmap>? = null
        var shownFont: Pair<String, Typeface>? = null
    }
}
