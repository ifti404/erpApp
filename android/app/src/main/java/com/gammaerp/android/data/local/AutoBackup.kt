package com.gammaerp.android.data.local

import android.content.ContentValues
import android.content.Context
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import com.gammaerp.android.domain.SHOP_ZONE
import java.io.File
import java.time.LocalDate

/**
 * Once a day the app writes its own JSON backup somewhere the owner can
 * actually reach: the Downloads/GammaERP folder, visible in any Files app.
 * Older Android versions fall back to the app's external folder.
 */
object AutoBackup {

    private const val KEEP = 7

    fun write(context: Context, json: String): String? {
        val name = "gammaerp-" + LocalDate.now(SHOP_ZONE) + ".json"
        return runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val values = ContentValues().apply {
                    put(MediaStore.Downloads.DISPLAY_NAME, name)
                    put(MediaStore.Downloads.MIME_TYPE, "application/json")
                    put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/GammaERP")
                }
                val uri = context.contentResolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                    ?: return@runCatching null
                context.contentResolver.openOutputStream(uri)?.use { out ->
                    out.write(json.toByteArray())
                }
                name
            } else {
                val dir = File(context.getExternalFilesDir(null), "backups").apply { mkdirs() }
                File(dir, name).writeText(json)
                // Keep the folder small: only the newest files stay.
                dir.listFiles()?.sortedByDescending { it.lastModified() }?.drop(KEEP)?.forEach { it.delete() }
                name
            }
        }.getOrNull()
    }
}
