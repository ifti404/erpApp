package com.gammaerp.android.data.local

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.OpenableColumns
import androidx.core.content.FileProvider
import java.io.File
import java.util.UUID

/**
 * Payment proofs (a bank screenshot or a PDF receipt) are kept as files in the
 * app's private folder; a purchase or expense only stores the file name, so the
 * money tables stay small and a proof can be replaced without touching them.
 */
object ProofFiles {
    private const val DIRECTORY = "proofs"
    private const val MAX_BYTES = 8L * 1024 * 1024

    private fun directory(context: Context): File = File(context.filesDir, DIRECTORY).apply { mkdirs() }

    fun file(context: Context, name: String): File = File(directory(context), name)

    fun exists(context: Context, name: String): Boolean =
        name.isNotBlank() && file(context, name).isFile

    /** A record may hold several proofs; the column stores their names with commas. */
    fun names(value: String): List<String> =
        value.split(',').map { it.trim() }.filter { it.isNotBlank() }

    /** Opens the first proof of a record. */
    fun openFirst(context: Context, value: String): Boolean =
        names(value).any { open(context, it) }

    fun summary(value: String): String {
        val count = names(value).size
        return when {
            count == 0 -> ""
            count == 1 -> "View payment proof"
            else -> "View $count payment proofs"
        }
    }

    /** Copies the picked document into the app folder and returns its new file name. */
    fun import(context: Context, uri: Uri): String {
        val mime = context.contentResolver.getType(uri).orEmpty()
        val extension = when {
            mime.contains("pdf") -> "pdf"
            mime == "image/png" -> "png"
            mime.startsWith("image/") -> mime.substringAfter('/').take(5).ifBlank { "jpg" }
            else -> displayName(context, uri).substringAfterLast('.', "").take(5).ifBlank { "dat" }
        }
        val name = "proof-" + UUID.randomUUID().toString().take(8) + "." + extension
        val target = file(context, name)
        context.contentResolver.openInputStream(uri)?.use { input ->
            target.outputStream().use { output -> input.copyTo(output) }
        } ?: throw java.io.IOException("That file could not be opened.")
        if (target.length() > MAX_BYTES) {
            target.delete()
            throw java.io.IOException("That proof is larger than 8 MB. Pick a smaller file.")
        }
        return name
    }

    /** Reads a proof for upload to the shop's shared files. */
    fun bytes(context: Context, name: String): ByteArray? {
        val source = file(context, name)
        return if (source.isFile) runCatching { source.readBytes() }.getOrNull() else null
    }

    /** Writes a proof that arrived from the other phone. */
    fun writeBytes(context: Context, name: String, bytes: ByteArray) {
        if (name.isBlank() || name.contains('/') || name.contains(':')) return
        file(context, name).outputStream().use { it.write(bytes) }
    }

    fun delete(context: Context, name: String) {
        if (name.isBlank()) return
        runCatching { file(context, name).delete() }
    }

    /** Opens the proof in whatever app handles its type. False when nothing can. */
    fun open(context: Context, name: String): Boolean {
        if (!exists(context, name)) return false
        val uri = runCatching {
            FileProvider.getUriForFile(context, context.packageName + ".fileprovider", file(context, name))
        }.getOrNull() ?: return false
        val mime = if (name.endsWith(".pdf", ignoreCase = true)) "application/pdf" else "image/*"
        val intent = Intent(Intent.ACTION_VIEW)
            .setDataAndType(uri, mime)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return runCatching {
            context.startActivity(intent)
            true
        }.getOrDefault(false)
    }

    private fun displayName(context: Context, uri: Uri): String = runCatching {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
            ?.use { cursor -> if (cursor.moveToFirst()) cursor.getString(0).orEmpty() else "" }
            .orEmpty()
    }.getOrDefault("")
}
