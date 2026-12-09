package com.gammaerp.android.data.local

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import java.io.File
import java.util.UUID

/**
 * Product photos are kept as small JPEGs in the app's own folder and the row
 * stores only the file name.
 *
 * A `content://` pointer from the document picker was the old approach and it was
 * broken twice over: it only resolves on the phone that picked it, so the other
 * phone could never show the picture, and it stops resolving entirely when the
 * picker's permission is dropped. A owned file name can be uploaded, downloaded
 * and opened by either phone.
 */
object ShopFiles {
    private const val PHOTO_DIR = "photos"
    private const val MAX_SIDE = 1600
    private const val QUALITY = 82

    fun photo(context: Context, name: String): File = File(File(context.filesDir, PHOTO_DIR).apply { mkdirs() }, name)

    fun exists(context: Context, name: String): Boolean = name.isNotBlank() && photo(context, name).isFile

    /** A name this app minted, so legacy `content://` values can be told apart. */
    fun isManaged(name: String): Boolean =
        name.startsWith("img-") && !name.contains("/") && !name.contains(":")

    fun managedNames(imageUri: String): List<String> =
        imageUri.split(',').map { it.trim() }.filter { isManaged(it) }

    /** Copies a picked picture into the shop folder, downscaled, and returns its name. */
    fun importPhoto(context: Context, uri: Uri): String {
        val original = decode(context, uri) ?: throw java.io.IOException("That picture could not be opened.")
        val scaled = downscale(original, MAX_SIDE)
        val name = "img-" + UUID.randomUUID().toString().replace("-", "").take(12) + ".jpg"
        photo(context, name).outputStream().use { scaled.compress(Bitmap.CompressFormat.JPEG, QUALITY, it) }
        if (scaled !== original) scaled.recycle()
        original.recycle()
        return name
    }

    /** Writes a file that arrived from the other phone. */
    fun writeBytes(context: Context, name: String, bytes: ByteArray) {
        if (!isManaged(name)) return
        val target = photo(context, name)
        target.outputStream().use { it.write(bytes) }
    }

    fun readBytes(context: Context, name: String): ByteArray? {
        val file = photo(context, name)
        return if (file.isFile) runCatching { file.readBytes() }.getOrNull() else null
    }

    fun delete(context: Context, name: String) {
        if (isManaged(name)) runCatching { photo(context, name).delete() }
    }

    private fun decode(context: Context, uri: Uri): Bitmap? = runCatching {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
        var sample = 1
        while (bounds.outWidth / (sample * 2) >= MAX_SIDE || bounds.outHeight / (sample * 2) >= MAX_SIDE) sample *= 2
        val options = BitmapFactory.Options().apply { inSampleSize = sample }
        context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, options) }
    }.getOrNull()

    private fun downscale(bitmap: Bitmap, maxSide: Int): Bitmap {
        val longest = maxOf(bitmap.width, bitmap.height)
        if (longest <= maxSide) return bitmap
        val ratio = maxSide.toFloat() / longest
        return Bitmap.createScaledBitmap(
            bitmap,
            (bitmap.width * ratio).toInt().coerceAtLeast(1),
            (bitmap.height * ratio).toInt().coerceAtLeast(1),
            true,
        )
    }
}
