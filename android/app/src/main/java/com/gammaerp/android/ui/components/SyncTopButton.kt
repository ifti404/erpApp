package com.gammaerp.android.ui.components

import android.widget.Toast
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.gammaerp.android.ui.LocalAppChrome

/**
 * One tap in every top bar sends and receives the shared shop. Before a phone
 * is linked it opens the setup screen instead, so sharing is never more than a
 * tap away.
 */
@Composable
fun SyncTopButton() {
    val chrome = LocalAppChrome.current
    val context = LocalContext.current

    LaunchedEffect(chrome.syncMessage) {
        val message = chrome.syncMessage ?: return@LaunchedEffect
        Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
        chrome.onClearSyncMessage()
    }

    val spin = rememberInfiniteTransition(label = "sync-spin")
    val angle by spin.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(1100, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "sync-angle",
    )

    Box(Modifier.size(36.dp), contentAlignment = Alignment.Center) {
        IconButton(
            onClick = {
                hapticTap(context, chrome.vibrationEnabled)
                if (chrome.syncJoined) chrome.onSyncNow() else chrome.onOpenSync()
            },
            modifier = Modifier.size(36.dp),
        ) {
            Icon(
                Icons.Filled.Sync,
                contentDescription = if (chrome.syncJoined) "Sync now" else "Set up sync",
                modifier = Modifier
                    .size(19.dp)
                    .rotate(if (chrome.syncBusy) angle else 0f),
                tint = if (chrome.syncJoined) {
                    MaterialTheme.colorScheme.onSurfaceVariant
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.55f)
                },
            )
        }
        // A dot means changes are still waiting on this phone.
        if (chrome.syncJoined && chrome.syncPending > 0) {
            Box(
                Modifier
                    .align(Alignment.TopEnd)
                    .size(7.dp)
                    .background(MaterialTheme.colorScheme.tertiary, CircleShape),
            )
        }
    }
}
