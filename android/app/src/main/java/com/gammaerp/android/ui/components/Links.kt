package com.gammaerp.android.ui.components

import android.content.Context
import android.content.Intent
import android.net.Uri

/** Launches an external app (WhatsApp, dialer). Returns false when nothing can handle it. */
fun openExternal(context: Context, url: String): Boolean {
    val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    return runCatching {
        context.startActivity(intent)
        true
    }.getOrDefault(false)
}
